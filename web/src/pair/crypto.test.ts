import { describe, expect, it } from 'vitest'
import { b64url, confirmationCode, newLaptopKey, newSessionId, openParcel, sealParcel, unb64url } from './crypto'
import type { Bytes, LaptopKey } from './crypto'
import { parseBundle, qrText } from './payload'
import vectorJson from '../../../conformance/pair/vector.json'

const enc = (s: string) => new TextEncoder().encode(s) as Bytes

/** The shared vector: a test-only laptop key, and an envelope sealed by the Kotlin side. */
const vector = vectorJson as unknown as {
  sid: string
  laptopPrivateJwk: JsonWebKey
  laptopPublic: string
  code: string
  plaintext: string
  envelope: string | null
}

async function vectorKey(): Promise<LaptopKey> {
  const privateKey = await crypto.subtle.importKey('jwk', vector.laptopPrivateJwk, { name: 'ECDH', namedCurve: 'P-256' }, false, ['deriveBits'])
  return { privateKey, publicRaw: unb64url(vector.laptopPublic) }
}

describe('pairing crypto', () => {
  it('round-trips a parcel', async () => {
    const key = await newLaptopKey()
    const sid = newSessionId()
    expect(sid).toMatch(/^[A-Za-z0-9_-]{22}$/)
    expect(key.publicRaw.length).toBe(65)
    const sealed = await sealParcel(key.publicRaw, sid, enc('hello, laptop'))
    expect(new TextDecoder().decode(await openParcel(key, sid, sealed))).toBe('hello, laptop')
  })

  it('refuses a parcel sealed for another session', async () => {
    const key = await newLaptopKey()
    const sealed = await sealParcel(key.publicRaw, newSessionId(), enc('x'))
    await expect(openParcel(key, newSessionId(), sealed)).rejects.toThrow()
  })

  it('refuses a parcel sealed for another laptop', async () => {
    const mine = await newLaptopKey()
    const theirs = await newLaptopKey()
    const sid = newSessionId()
    const sealed = await sealParcel(theirs.publicRaw, sid, enc('x'))
    await expect(openParcel(mine, sid, sealed)).rejects.toThrow()
  })

  it('refuses a tampered parcel', async () => {
    const key = await newLaptopKey()
    const sid = newSessionId()
    const env = JSON.parse(new TextDecoder().decode(await sealParcel(key.publicRaw, sid, enc('pay me')))) as { ct: string }
    const ct = unb64url(env.ct)
    ct[0] = ct[0]! ^ 1
    env.ct = b64url(ct)
    await expect(openParcel(key, sid, enc(JSON.stringify(env)))).rejects.toThrow()
  })

  it('derives the confirmation code Kotlin derives', async () => {
    expect(await confirmationCode(unb64url(vector.laptopPublic))).toBe(vector.code)
  })

  it('opens an envelope sealed by the Android code', async () => {
    expect(vector.envelope, 'run PairCryptoTest with YANTRA_WRITE_FIXTURES=1 to write it').toBeTruthy()
    const plain = await openParcel(await vectorKey(), vector.sid, enc(vector.envelope!))
    expect(new TextDecoder().decode(plain)).toBe(vector.plaintext)
    const bundle = parseBundle(plain)
    expect(bundle.workspaces.map((w) => w.slug)).toEqual(['octocat/yantra-tasks', 'octo-org/plans'])
    expect(bundle.settings).toEqual({ theme: 'DARK', accent: 'RANI' })
  })

  it('writes a QR link the phone can parse', () => {
    const text = qrText({ relay: 'https://yantra-relay.example.workers.dev', sid: vector.sid, publicKey: vector.laptopPublic, userCode: 'WDJB-MJHT' })
    expect(text.startsWith('yantra://pair?v=1&r=https%3A%2F%2Fyantra-relay')).toBe(true)
    const q = new URL(text).searchParams
    expect(q.get('k')).toBe(vector.laptopPublic)
    expect(q.get('u')).toBe('WDJB-MJHT')
  })
})
