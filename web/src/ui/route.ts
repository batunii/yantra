import { useCallback, useEffect, useState } from 'react'

/**
 * Which page is open, kept in the URL's hash so it survives a reload, can be linked to, and — the
 * point — sits in the browser's history. Opening a page is a new history entry, so Back, Forward,
 * the mouse's side buttons and Alt+← all walk the pages you visited, as the system back gesture
 * walks the phone's back stack. A hash route because the app is served as static files on GitHub
 * Pages under a sub-path, where a real path would 404 on reload.
 *
 * A page belongs to one workspace, and the hash says which: `#<workspace>/<page>`, each part
 * URI-encoded (so the workspace's own `owner/name` slash is `%2F` and the one bare `/` is the
 * separator). The calendar and Focus stats span every workspace and belong to none: `#@calendar`,
 * `#@stats`. A bare `#<page>` — the shape before workspaces were in the hash — still opens; the
 * shell finds which workspace holds that page.
 */

export interface Route {
  /** The workspace the open page belongs to; null for a global screen or an old-style hash. */
  ws: string | null
  /** The open page, or null before anything is chosen. */
  id: string | null
  /** The hash this entry was opened from, when it was opened from one in this tab. */
  from: string | null
}

/** The hash (without `#`) for a page in a workspace, or for a global screen when [ws] is null. */
export function hashOf(ws: string | null, id: string): string {
  // `@` is left as it is, so the global screens read `#@calendar` and `#@stats` as they always have.
  const enc = (s: string) => encodeURIComponent(s).replace(/%40/g, '@')
  return ws ? `${enc(ws)}/${enc(id)}` : enc(id)
}

/** A hash (without `#`) read back into a workspace and a page. */
export function parseHash(hash: string): { ws: string | null; id: string | null } {
  if (!hash) return { ws: null, id: null }
  const slash = hash.indexOf('/')
  if (slash < 0) return { ws: null, id: decodeURIComponent(hash) || null }
  return { ws: decodeURIComponent(hash.slice(0, slash)) || null, id: decodeURIComponent(hash.slice(slash + 1)) || null }
}

const read = (): Route => ({
  ...parseHash(location.hash.slice(1)),
  from: (history.state as { from?: string } | null)?.from ?? null,
})

/**
 * Every `useRoute` in the tab sees the same route. The shell picks the workspace from it and the
 * page view inside picks the page; a push made by either has to reach both, and `pushState` fires
 * no event of its own.
 */
const listeners = new Set<() => void>()
const tell = () => listeners.forEach((l) => l())

export function useRoute() {
  const [route, setRoute] = useState<Route>(read)

  useEffect(() => {
    const sync = () => setRoute(read())
    listeners.add(sync)
    window.addEventListener('popstate', sync)
    window.addEventListener('hashchange', sync)
    sync()
    return () => {
      listeners.delete(sync)
      window.removeEventListener('popstate', sync)
      window.removeEventListener('hashchange', sync)
    }
  }, [])

  /**
   * Open [id] in workspace [ws] as a new history entry; [ws] null is a global screen. Opening the
   * page already open does nothing.
   */
  const open = useCallback((ws: string | null, id: string) => {
    const now = location.hash.slice(1)
    const next = hashOf(ws, id)
    if (now === next) return
    history.pushState({ from: now || null }, '', '#' + next)
    tell()
  }, [])

  /** Show [id] in [ws] without adding an entry — the page a bare URL lands on. */
  const settle = useCallback((ws: string | null, id: string) => {
    history.replaceState(history.state, '', '#' + hashOf(ws, id))
    tell()
  }, [])

  /**
   * Up to [parent] in [ws]: back through history when that is where this page was opened from, so
   * Back and the in-page back key agree; otherwise a new entry, as following a link up would be.
   */
  const up = useCallback((ws: string | null, parent: string) => {
    if (read().from === hashOf(ws, parent)) history.back()
    else open(ws, parent)
  }, [open])

  return { route, open, settle, up }
}
