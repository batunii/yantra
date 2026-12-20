import { describe, expect, it, vi } from 'vitest'
import { DeviceAuth } from './deviceFlow'
import { MARGIN_MS, TokenKeeper } from './renewal'
import type { Credential } from './credentials'

/** Fake credentials and a fake relay. No real token appears anywhere in these tests. */
function memory(initial: Credential | null) {
  let held = initial
  return {
    get held() { return held },
    load: async () => held,
    save: async (c: Credential) => { held = c },
    clear: async () => { held = null },
  }
}

const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status })

function relay(answer: () => Response | Promise<Response>) {
  const fetchFn = vi.fn(async () => answer())
  return { auth: new DeviceAuth('https://relay.test', fetchFn as unknown as typeof fetch), fetchFn }
}

const NOW = 1_700_000_000_000
const base: Credential = {
  token: 'old-token', login: 'octocat', source: 'device', method: 'Restricted',
  refreshToken: 'old-refresh', expiresAt: NOW + 60_000,
}

describe('TokenKeeper — TokenRenewal’s outcomes', () => {
  it('does nothing for a token that never lapses', async () => {
    const store = memory({ token: 't', login: 'o', source: 'pasted' })
    const { auth, fetchFn } = relay(() => json(200, {}))
    expect(await new TokenKeeper(store, auth, () => NOW).renewIfNeeded()).toBe('NothingToDo')
    expect(fetchFn).not.toHaveBeenCalled()
  })

  it('leaves a token alone until it is nearly due', async () => {
    const store = memory({ ...base, expiresAt: NOW + MARGIN_MS + 1000 })
    const { auth, fetchFn } = relay(() => json(200, {}))
    expect(await new TokenKeeper(store, auth, () => NOW).renewIfNeeded()).toBe('StillGood')
    expect(fetchFn).not.toHaveBeenCalled()
  })

  it('renews, and stores the rotated refresh token in place of the spent one', async () => {
    const store = memory(base)
    const { auth } = relay(() => json(200, { access_token: 'new-token', refresh_token: 'new-refresh', expires_in: 28800 }))
    expect(await new TokenKeeper(store, auth, () => NOW).renewIfNeeded()).toBe('Renewed')
    expect(store.held).toMatchObject({ token: 'new-token', refreshToken: 'new-refresh', expiresAt: NOW + 28_800_000, login: 'octocat' })
  })

  it('changes nothing when it could not ask — a tunnel signs nobody out', async () => {
    const store = memory(base)
    const { auth } = relay(() => { throw new TypeError('Failed to fetch') })
    expect(await new TokenKeeper(store, auth, () => NOW).renewIfNeeded()).toBe('CouldNotAsk')
    expect(store.held).toEqual(base)
  })

  it('treats a relay that cannot reach GitHub as offline, not as a refusal', async () => {
    const store = memory(base)
    const { auth } = relay(() => json(502, { error: 'relay_upstream_unreachable' }))
    expect(await new TokenKeeper(store, auth, () => NOW).renewIfNeeded()).toBe('CouldNotAsk')
    expect(store.held).toEqual(base)
  })

  it('clears a credential GitHub refuses', async () => {
    const store = memory(base)
    const { auth } = relay(() => json(200, { error: 'bad_refresh_token', error_description: 'The refresh token passed is incorrect or expired.' }))
    expect(await new TokenKeeper(store, auth, () => NOW).renewIfNeeded()).toBe('NeedsSignIn')
    expect(store.held).toBeNull()
  })

  it('shares one renewal between callers, so a rotated refresh token is spent once', async () => {
    const store = memory(base)
    let calls = 0
    const { auth } = relay(async () => { calls++; await new Promise((r) => setTimeout(r, 5)); return json(200, { access_token: 'n', refresh_token: 'r2', expires_in: 100 }) })
    const keeper = new TokenKeeper(store, auth, () => NOW)
    const results = await Promise.all([keeper.renewIfNeeded(), keeper.renewIfNeeded(), keeper.token()])
    expect(results.slice(0, 2)).toEqual(['Renewed', 'Renewed'])
    expect(calls).toBe(1)
  })
})

describe('DeviceAuth — GitHubDeviceAuth’s answers', () => {
  const code = { deviceCode: 'd', userCode: 'ABCD-1234', verificationUri: 'https://github.com/login/device', intervalSecs: 5, expiresInSecs: 900, method: 'Full' as const }

  it('reads pending, slow_down and refusals apart', async () => {
    expect(await relay(() => json(200, { error: 'authorization_pending' })).auth.poll(code)).toEqual({ kind: 'pending' })
    expect(await relay(() => json(200, { error: 'slow_down', interval: 10 })).auth.poll(code)).toEqual({ kind: 'slowDown', intervalSecs: 10 })
    expect((await relay(() => json(200, { error: 'access_denied' })).auth.poll(code)).kind).toBe('failed')
    expect((await relay(() => json(429, 'slow down')).auth.poll(code)).kind).toBe('offline')
  })

  it('sends no scope for the GitHub App and repo for the OAuth app', async () => {
    const { auth, fetchFn } = relay(() => json(200, { device_code: 'd', user_code: 'U', interval: 0 }))
    const started = await auth.start('Restricted')
    expect(started.kind === 'ok' && started.code.intervalSecs).toBe(1)
    expect((fetchFn.mock.calls[0] as unknown as [string, RequestInit])[1].body).toBe('client_id=Iv23lijaR2qLqzo9ALWw')
    await auth.start('Full')
    expect((fetchFn.mock.calls[1] as unknown as [string, RequestInit])[1].body).toBe('client_id=Ov23liWz2CApMbchpQOg&scope=repo')
  })
})
