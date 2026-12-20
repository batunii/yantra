/**
 * Page texts kept in IndexedDB by blob sha, so opening a workspace again reads only the tree and
 * whatever changed since — not every page, every time.
 *
 * A blob sha names its bytes forever, so nothing here can go stale; the only upkeep is dropping
 * what a repository no longer holds ([prune]), and dropping everything on sign-out ([clearBlobs]),
 * because the texts are somebody's private pages and the cache must not outlive their sign-in.
 *
 * Every failure falls through to the network: private browsing, a full disk, a blocked database —
 * the cache is a speed-up, never a dependency.
 */

const DB = 'yantra-cache'
const STORE = 'blobs'

let opened: Promise<IDBDatabase | null> | null = null

function db(): Promise<IDBDatabase | null> {
  if (opened) return opened
  opened = new Promise((resolve) => {
    try {
      if (typeof indexedDB === 'undefined') return resolve(null)
      const req = indexedDB.open(DB, 1)
      req.onupgradeneeded = () => req.result.createObjectStore(STORE)
      req.onsuccess = () => resolve(req.result)
      req.onerror = () => resolve(null)
      req.onblocked = () => resolve(null)
    } catch {
      resolve(null)
    }
  })
  return opened
}

function request<T>(mode: IDBTransactionMode, run: (s: IDBObjectStore) => IDBRequest<T>): Promise<T | undefined> {
  return db().then((d) => new Promise<T | undefined>((resolve) => {
    if (!d) return resolve(undefined)
    try {
      const r = run(d.transaction(STORE, mode).objectStore(STORE))
      r.onsuccess = () => resolve(r.result)
      r.onerror = () => resolve(undefined)
    } catch {
      resolve(undefined)
    }
  }))
}

const key = (scope: string, sha: string) => `${scope}@${sha}`

/** The text for [sha] in [scope] (a repository), from the cache or else from [fetch]. */
export async function cachedText(scope: string, sha: string, fetch: () => Promise<string>): Promise<string> {
  const held = await request<string>('readonly', (s) => s.get(key(scope, sha)) as IDBRequest<string>)
  if (typeof held === 'string') return held
  const text = await fetch()
  void request('readwrite', (s) => s.put(text, key(scope, sha)))
  return text
}

/** Remember a text this tab wrote, so the next load does not fetch it back. */
export function rememberText(scope: string, sha: string, text: string): void {
  void request('readwrite', (s) => s.put(text, key(scope, sha)))
}

/** Forget every blob of [scope] that is not in [keep]. */
export async function prune(scope: string, keep: Set<string>): Promise<void> {
  const keys = await request<IDBValidKey[]>('readonly', (s) => s.getAllKeys())
  for (const k of keys ?? []) {
    const s = String(k)
    if (s.startsWith(scope + '@') && !keep.has(s.slice(scope.length + 1))) {
      void request('readwrite', (st) => st.delete(k))
    }
  }
}

/** Everything, gone — on sign-out. */
export function clearBlobs(): Promise<unknown> {
  return request('readwrite', (s) => s.clear())
}
