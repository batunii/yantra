/**
 * Pairing crypto: how the phone hands this browser its workspace list without the relay being able
 * to read it.
 *
 * The laptop makes a throwaway P-256 key pair and shows the public half in the QR code. The phone
 * makes its own throwaway pair, agrees a shared secret with ECDH, stretches it with HKDF-SHA256 into
 * an AES-256-GCM key, and seals the bundle. The relay sees only the sealed envelope; the private key
 * never leaves this tab (it is created non-extractable) and is forgotten when pairing ends.
 *
 * **The Android side is `ui/pair/PairCrypto.kt`, and the two must agree byte for byte** on every
 * constant below. `conformance/pair/vector.json` holds an envelope sealed by the Kotlin code, which
 * `crypto.test.ts` opens here.
 */

export const PAIR_VERSION = 1
const HKDF_INFO = 'yantra-pair v1'
const AAD_PREFIX = 'yantra-pair v1|'
const CODE_LABEL = 'yantra-pair code v1'

/** Bytes backed by a plain ArrayBuffer, which is what WebCrypto's types accept. */
export type Bytes = Uint8Array<ArrayBuffer>

const utf8 = (s: string): Bytes => new TextEncoder().encode(s) as Bytes

export function b64url(bytes: Bytes): string {
  let bin = ''
  for (const b of bytes) bin += String.fromCharCode(b)
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

export function unb64url(s: string): Bytes {
  if (!/^[A-Za-z0-9_-]*$/.test(s)) throw new Error('not base64url')
  const bin = atob(s.replace(/-/g, '+').replace(/_/g, '/') + '='.repeat((4 - (s.length % 4)) % 4))
  const out = new Uint8Array(bin.length)
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i)
  return out
}

function concat(...parts: Bytes[]): Bytes {
  const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0))
  let at = 0
  for (const p of parts) { out.set(p, at); at += p.length }
  return out
}

/** 128 random bits, base64url: 22 characters. The relay refuses anything else. */
export function newSessionId(): string {
  return b64url(crypto.getRandomValues(new Uint8Array(16)))
}

export interface LaptopKey {
  privateKey: CryptoKey
  /** The uncompressed point, 65 bytes starting 0x04 — what goes in the QR code. */
  publicRaw: Bytes
}

const EC = { name: 'ECDH', namedCurve: 'P-256' } as const

export async function newLaptopKey(): Promise<LaptopKey> {
  // Non-extractable: no script on this page, ours included, can read the private half out.
  const pair = await crypto.subtle.generateKey(EC, false, ['deriveBits']) as CryptoKeyPair
  const publicRaw = new Uint8Array(await crypto.subtle.exportKey('raw', pair.publicKey))
  return { privateKey: pair.privateKey, publicRaw }
}

/**
 * The six digits both screens show, so the person can see that the phone is talking to *this*
 * laptop and not to a QR code somebody else put in front of it.
 *
 * SHA-256 over a label and the laptop's public key; the first four bytes as an unsigned big-endian
 * number, mod one million, zero-padded, split 3+3.
 */
export async function confirmationCode(publicRaw: Bytes): Promise<string> {
  const h = new Uint8Array(await crypto.subtle.digest('SHA-256', concat(utf8(CODE_LABEL), publicRaw)))
  const n = ((h[0]! << 24) >>> 0) + (h[1]! << 16) + (h[2]! << 8) + h[3]!
  const s = String(n % 1_000_000).padStart(6, '0')
  return `${s.slice(0, 3)} ${s.slice(3)}`
}

/** What travels through the relay. JSON, every binary field base64url. */
export interface Envelope {
  v: number
  /** The phone's throwaway public key, uncompressed. */
  epk: string
  /** The 12-byte AES-GCM nonce. */
  n: string
  /** Ciphertext with the 16-byte tag on the end, as WebCrypto and javax.crypto both produce it. */
  ct: string
}

async function aesKey(ourPrivate: CryptoKey, theirPublicRaw: Bytes, laptopRaw: Bytes, phoneRaw: Bytes, sid: string): Promise<CryptoKey> {
  const theirs = await crypto.subtle.importKey('raw', theirPublicRaw, EC, false, [])
  const shared = await crypto.subtle.deriveBits({ name: 'ECDH', public: theirs }, ourPrivate, 256)
  const ikm = await crypto.subtle.importKey('raw', shared, 'HKDF', false, ['deriveKey'])
  return crypto.subtle.deriveKey(
    { name: 'HKDF', hash: 'SHA-256', salt: utf8(sid), info: concat(utf8(HKDF_INFO), laptopRaw, phoneRaw) },
    ikm,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt'],
  )
}

/**
 * Opens what the phone sealed. Throws if anything at all is wrong — a different key, a different
 * session, a flipped bit — because GCM authenticates the whole envelope and the session id with it.
 */
export async function openParcel(key: LaptopKey, sid: string, envelope: Bytes): Promise<Bytes> {
  const e = JSON.parse(new TextDecoder().decode(envelope)) as Envelope
  if (e.v !== PAIR_VERSION) throw new Error(`unsupported pairing version ${e.v}`)
  const phoneRaw = unb64url(e.epk)
  const k = await aesKey(key.privateKey, phoneRaw, key.publicRaw, phoneRaw, sid)
  const plain = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: unb64url(e.n), additionalData: utf8(AAD_PREFIX + sid), tagLength: 128 },
    k,
    unb64url(e.ct),
  )
  return new Uint8Array(plain)
}

/**
 * The phone's half, in TypeScript: used by the tests and by `scripts/fake-phone.ts` to exercise a
 * pairing end to end without a phone. The app itself only ever opens.
 */
export async function sealParcel(laptopPublicRaw: Bytes, sid: string, plaintext: Bytes): Promise<Bytes> {
  const phone = await crypto.subtle.generateKey(EC, true, ['deriveBits']) as CryptoKeyPair
  const phoneRaw = new Uint8Array(await crypto.subtle.exportKey('raw', phone.publicKey))
  const k = await aesKey(phone.privateKey, laptopPublicRaw, laptopPublicRaw, phoneRaw, sid)
  const nonce = crypto.getRandomValues(new Uint8Array(12))
  const ct = new Uint8Array(await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv: nonce, additionalData: utf8(AAD_PREFIX + sid), tagLength: 128 },
    k,
    plaintext,
  ))
  const env: Envelope = { v: PAIR_VERSION, epk: b64url(phoneRaw), n: b64url(nonce), ct: b64url(ct) }
  return utf8(JSON.stringify(env))
}
