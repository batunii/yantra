import type { Method } from './deviceFlow'

/**
 * The sign-in this browser holds, in IndexedDB.
 *
 * **The trade-off, plainly.** Any script running on this page's origin can read IndexedDB — so a
 * cross-site-scripting bug, or a malicious dependency, could read the token. A browser has no
 * keychain a page can use instead. What keeps the risk small:
 *  - a strict Content-Security-Policy (index.html): no inline script, no third-party script, and
 *    network access only to GitHub's API and our relay;
 *  - no third-party code at runtime beyond React and a QR encoder, both bundled at build time;
 *  - a GitHub App token lasts 8 hours and is renewed, so a stolen one expires; a pasted token can
 *    be fine-grained to the workspace repositories only;
 *  - "Sign out" deletes it, and revoking it on GitHub kills it everywhere.
 * IndexedDB over localStorage because it is not shared with synchronous code paths and can hold the
 * whole record atomically; it is not more secret.
 *
 * Every project page on `<user>.github.io` shares one origin, so the Pages site should be the only
 * Pages project that runs scripts on that account — or use a custom domain. See the security notes
 * in docs/laptop-strategy.md.
 */
export interface Credential {
  token: string
  login: string
  /** How it was obtained: `device` came from the device flow and may renew; `pasted` never does. */
  source: 'device' | 'pasted'
  method?: Method
  refreshToken?: string
  /** Epoch ms. Absent means it does not lapse, or we were not told. */
  expiresAt?: number
}

const DB = 'yantra'
const STORE = 'kv'
const KEY = 'credential'
const LEGACY_TOKEN = 'yantra.token'

function open(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB, 1)
    req.onupgradeneeded = () => { req.result.createObjectStore(STORE) }
    req.onsuccess = () => resolve(req.result)
    req.onerror = () => reject(req.error)
  })
}

async function tx<T>(mode: IDBTransactionMode, run: (s: IDBObjectStore) => IDBRequest): Promise<T> {
  const db = await open()
  try {
    return await new Promise<T>((resolve, reject) => {
      const t = db.transaction(STORE, mode)
      const req = run(t.objectStore(STORE))
      t.oncomplete = () => resolve(req.result as T)
      t.onerror = () => reject(t.error)
      t.onabort = () => reject(t.error)
    })
  } finally {
    db.close()
  }
}

/** The stored credential, moving an old localStorage token over on the way. */
export async function loadCredential(): Promise<Credential | null> {
  try {
    const held = await tx<Credential | undefined>('readonly', (s) => s.get(KEY))
    if (held) return held
  } catch {
    return null
  }
  // The pasted-token screen used to keep the token in localStorage. Move it, then remove it, so
  // there is one copy rather than two. The login is filled in on first use.
  try {
    const legacy = localStorage.getItem(LEGACY_TOKEN)
    if (legacy) {
      const c: Credential = { token: legacy, login: '', source: 'pasted' }
      await saveCredential(c)
      localStorage.removeItem(LEGACY_TOKEN)
      return c
    }
  } catch { /* private mode */ }
  return null
}

export async function saveCredential(c: Credential): Promise<void> {
  await tx('readwrite', (s) => s.put(c, KEY))
}

export async function clearCredential(): Promise<void> {
  try { await tx('readwrite', (s) => s.delete(KEY)) } catch { /* nothing to clear */ }
  try { localStorage.removeItem(LEGACY_TOKEN) } catch { /* private mode */ }
}
