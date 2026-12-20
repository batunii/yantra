import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import worker, { PairSlot, RateLimit } from '../src/index'
import type { Env } from '../src/index'
import { MAX_PARCEL_BYTES, RATE_LIMIT, SLOT_TTL_MS, checkProxy, corsHeaders, parseOrigins, validSessionId } from '../src/policy'

/** An in-memory stand-in for a Durable Object's storage, with the alarm recorded rather than run. */
class FakeStorage {
  map = new Map<string, unknown>()
  alarm: number | null = null
  async get<T>(k: string) { return this.map.get(k) as T | undefined }
  async put(k: string, v: unknown) { this.map.set(k, v) }
  async delete(k: string) { return this.map.delete(k) }
  async deleteAll() { this.map.clear() }
  async setAlarm(t: number) { this.alarm = t }
}

/** A namespace that keeps one instance per name, as Cloudflare does. */
function namespace<T extends { fetch(r: Request): Promise<Response> }>(make: (s: FakeStorage) => T) {
  const objects = new Map<string, { obj: T; storage: FakeStorage }>()
  return {
    objects,
    idFromName: (name: string) => name,
    get: (id: string) => {
      let entry = objects.get(id)
      if (!entry) {
        const storage = new FakeStorage()
        entry = { obj: make(storage), storage }
        objects.set(id, entry)
      }
      const obj = entry.obj
      return { fetch: (input: string, init?: RequestInit) => obj.fetch(new Request(input, init)) }
    },
  }
}

let now = 1_000_000
const SID = 'AAAAAAAAAAAAAAAAAAAAAA'
const PAGES = 'https://batunii.github.io'

function makeEnv() {
  const slots = namespace((s) => new PairSlot({ storage: s } as unknown as DurableObjectState))
  const limits = namespace(() => new RateLimit())
  const env = {
    ALLOWED_ORIGINS: `${PAGES},http://localhost:5173`,
    SLOTS: slots as unknown as DurableObjectNamespace,
    LIMITS: limits as unknown as DurableObjectNamespace,
  } satisfies Env
  return { env, slots }
}

function call(env: Env, path: string, init: RequestInit & { origin?: string | null; ip?: string } = {}) {
  const headers = new Headers(init.headers)
  if (init.origin !== null) headers.set('Origin', init.origin ?? PAGES)
  headers.set('CF-Connecting-IP', init.ip ?? '203.0.113.7')
  return worker.fetch(new Request('https://relay.test' + path, { ...init, headers }), env)
}

beforeEach(() => {
  now = 1_000_000
  PairSlot.now = () => now
  RateLimit.now = () => now
})
afterEach(() => vi.unstubAllGlobals())

describe('pairing mailbox', () => {
  it('hands a parcel over once, then refuses the id', async () => {
    const { env } = makeEnv()
    const put = await call(env, `/v1/pair/${SID}`, { method: 'POST', body: 'sealed', origin: null })
    expect(put.status).toBe(201)

    const first = await call(env, `/v1/pair/${SID}`)
    expect(first.status).toBe(200)
    expect(await first.text()).toBe('sealed')

    const second = await call(env, `/v1/pair/${SID}`)
    expect(second.status).toBe(410)
    // And nobody can drop a fresh parcel into a finished session.
    const again = await call(env, `/v1/pair/${SID}`, { method: 'POST', body: 'evil', origin: null })
    expect(again.status).toBe(409)
  })

  it('refuses a second parcel while the first is waiting', async () => {
    const { env } = makeEnv()
    await call(env, `/v1/pair/${SID}`, { method: 'POST', body: 'one', origin: null })
    const two = await call(env, `/v1/pair/${SID}`, { method: 'POST', body: 'two', origin: null })
    expect(two.status).toBe(409)
    expect(await (await call(env, `/v1/pair/${SID}`)).text()).toBe('one')
  })

  it('lets an unread parcel expire', async () => {
    const { env, slots } = makeEnv()
    await call(env, `/v1/pair/${SID}`, { method: 'POST', body: 'late', origin: null })
    const { storage, obj } = slots.objects.get(SID)!
    expect(storage.alarm).toBe(now + SLOT_TTL_MS)

    now += SLOT_TTL_MS + 1
    // Read after the deadline but before the alarm ran: still nothing.
    const res = await call(env, `/v1/pair/${SID}`)
    expect(res.status).toBe(204)

    await call(env, `/v1/pair/${SID}`, { method: 'POST', body: 'late2', origin: null })
    now += SLOT_TTL_MS + 1
    await obj.alarm()
    expect(storage.map.has('parcel')).toBe(false)
  })

  it('answers a waiting laptop the moment the phone posts', async () => {
    const { env } = makeEnv()
    const waiting = call(env, `/v1/pair/${SID}?wait=5000`)
    await new Promise((r) => setTimeout(r, 10))
    const put = await call(env, `/v1/pair/${SID}`, { method: 'POST', body: 'now', origin: null })
    expect(put.status).toBe(201)
    const got = await waiting
    expect(got.status).toBe(200)
    expect(await got.text()).toBe('now')
    expect((await call(env, `/v1/pair/${SID}`)).status).toBe(410)
  })

  it('times a wait out with 204', async () => {
    const { env } = makeEnv()
    const res = await call(env, `/v1/pair/${SID}?wait=20`)
    expect(res.status).toBe(204)
  })

  it('caps the parcel size', async () => {
    const { env } = makeEnv()
    const big = new Uint8Array(MAX_PARCEL_BYTES + 1)
    const res = await call(env, `/v1/pair/${SID}`, { method: 'POST', body: big, origin: null })
    expect(res.status).toBe(413)
    const ok = await call(env, `/v1/pair/${SID}`, { method: 'POST', body: new Uint8Array(MAX_PARCEL_BYTES), origin: null })
    expect(ok.status).toBe(201)
  })

  it('refuses session ids that are not 128 random bits', async () => {
    const { env } = makeEnv()
    expect((await call(env, '/v1/pair/hello')).status).toBe(400)
    expect(validSessionId(SID)).toBe(true)
    expect(validSessionId(SID + 'A')).toBe(false)
    expect(validSessionId('AAAAAAAAAAAAAAAAAAAA/A')).toBe(false)
  })
})

describe('CORS', () => {
  it('allows only the configured origins, never a wildcard', async () => {
    const { env } = makeEnv()
    const pre = await call(env, `/v1/pair/${SID}`, { method: 'OPTIONS' })
    expect(pre.status).toBe(204)
    expect(pre.headers.get('Access-Control-Allow-Origin')).toBe(PAGES)

    const local = await call(env, `/v1/pair/${SID}`, { method: 'OPTIONS', origin: 'http://localhost:5173' })
    expect(local.headers.get('Access-Control-Allow-Origin')).toBe('http://localhost:5173')

    const evil = await call(env, `/v1/pair/${SID}`, { origin: 'https://evil.example' })
    expect(evil.status).toBe(403)
    expect(evil.headers.get('Access-Control-Allow-Origin')).toBeNull()

    // An exact match, not a prefix: a look-alike host is refused. (Every project page under
    // batunii.github.io shares one origin, which CORS cannot tell apart — see the security notes.)
    expect(corsHeaders('https://batunii.github.io.evil.example', parseOrigins(PAGES))).toBeNull()
  })

  it('gives a non-browser caller no CORS headers and no refusal', async () => {
    const { env } = makeEnv()
    const res = await call(env, `/v1/pair/${SID}`, { origin: null })
    expect(res.status).toBe(204)
    expect(res.headers.get('Access-Control-Allow-Origin')).toBeNull()
    expect(res.headers.get('Cache-Control')).toBe('no-store')
  })
})

describe('rate limit', () => {
  it('slows one IP down without touching another', async () => {
    const { env } = makeEnv()
    for (let i = 0; i < RATE_LIMIT; i++) {
      expect((await call(env, '/nowhere', { ip: '198.51.100.1' })).status).toBe(404)
    }
    const over = await call(env, '/nowhere', { ip: '198.51.100.1' })
    expect(over.status).toBe(429)
    expect(over.headers.get('Retry-After')).toBeTruthy()
    expect((await call(env, '/nowhere', { ip: '198.51.100.2' })).status).toBe(404)
    now += 60_001
    expect((await call(env, '/nowhere', { ip: '198.51.100.1' })).status).toBe(404)
  })
})

describe('GitHub sign-in proxy', () => {
  const FORM = { 'Content-Type': 'application/x-www-form-urlencoded' }

  it('forwards a device-code request for a known client, rebuilt from allowed fields', async () => {
    const { env } = makeEnv()
    const upstream = vi.fn(async (_url: string, _init: RequestInit) =>
      new Response('{"device_code":"d","user_code":"ABCD-1234","interval":5}', { status: 200 }))
    vi.stubGlobal('fetch', upstream)
    const res = await call(env, '/v1/github/device/code', {
      method: 'POST', headers: FORM, body: 'client_id=Ov23liWz2CApMbchpQOg&scope=repo',
    })
    expect(res.status).toBe(200)
    expect(res.headers.get('Access-Control-Allow-Origin')).toBe(PAGES)
    expect(await res.json()).toMatchObject({ user_code: 'ABCD-1234' })
    const [url, init] = upstream.mock.calls[0]!
    expect(url).toBe('https://github.com/login/device/code')
    expect(init.body).toBe('client_id=Ov23liWz2CApMbchpQOg&scope=repo')
  })

  it('passes GitHub refusals through with their status', async () => {
    const { env } = makeEnv()
    vi.stubGlobal('fetch', async () => new Response('{"error":"authorization_pending"}', { status: 400 }))
    const res = await call(env, '/v1/github/token', {
      method: 'POST', headers: FORM,
      body: 'client_id=Ov23liWz2CApMbchpQOg&device_code=d&grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Adevice_code',
    })
    expect(res.status).toBe(400)
    expect(await res.json()).toEqual({ error: 'authorization_pending' })
  })

  it('refuses unknown clients, secrets and other grants before reaching GitHub', async () => {
    const { env } = makeEnv()
    const upstream = vi.fn()
    vi.stubGlobal('fetch', upstream)
    const bad = [
      'client_id=someone-else',
      'client_id=Ov23liWz2CApMbchpQOg&client_secret=x&grant_type=refresh_token&refresh_token=r',
      'client_id=Ov23liWz2CApMbchpQOg&grant_type=authorization_code&code=c',
      'client_id=Ov23liWz2CApMbchpQOg&grant_type=refresh_token',
    ]
    for (const body of bad) {
      const res = await call(env, '/v1/github/token', { method: 'POST', headers: FORM, body })
      expect(res.status).toBeGreaterThanOrEqual(400)
    }
    expect(upstream).not.toHaveBeenCalled()
    expect(checkProxy('deviceCode', 'application/json', '{"client_id":"Iv23lijaR2qLqzo9ALWw"}').ok).toBe(true)
    expect(checkProxy('deviceCode', 'application/json', '{"client_id":"Iv23lijaR2qLqzo9ALWw","scope":"admin:org"}').ok).toBe(false)
  })

  it('allows only the two endpoints', async () => {
    const { env } = makeEnv()
    expect((await call(env, '/v1/github/user', { method: 'POST' })).status).toBe(404)
    expect((await call(env, '/v1/github/token', { method: 'GET' })).status).toBe(405)
  })
})
