import { useCallback, useEffect, useState } from 'react'

/**
 * Which page is open, kept in the URL's hash (`#<id>`) so it survives a reload, can be linked to,
 * and — the point — sits in the browser's history. Opening a page is a new history entry, so Back,
 * Forward, the mouse's side buttons and Alt+← all walk the pages you visited, as the system back
 * gesture walks the phone's back stack. A hash route because the app is served as static files on
 * GitHub Pages under a sub-path, where a real path would 404 on reload.
 */

export interface Route {
  /** The open page, or null before anything is chosen. */
  id: string | null
  /** The page this entry was opened from, when it was opened from one in this tab. */
  from: string | null
}

const read = (): Route => ({
  id: decodeURIComponent(location.hash.slice(1)) || null,
  from: (history.state as { from?: string } | null)?.from ?? null,
})

export function useRoute() {
  const [route, setRoute] = useState<Route>(read)

  useEffect(() => {
    const sync = () => setRoute(read())
    window.addEventListener('popstate', sync)
    window.addEventListener('hashchange', sync)
    return () => {
      window.removeEventListener('popstate', sync)
      window.removeEventListener('hashchange', sync)
    }
  }, [])

  /** Open [id] as a new history entry. Opening the page already open does nothing. */
  const open = useCallback((id: string) => {
    const now = read()
    if (now.id === id) return
    history.pushState({ from: now.id }, '', '#' + encodeURIComponent(id))
    setRoute({ id, from: now.id })
  }, [])

  /** Show [id] without adding an entry — the page a bare URL lands on. */
  const settle = useCallback((id: string) => {
    history.replaceState(history.state, '', '#' + encodeURIComponent(id))
    setRoute(read())
  }, [])

  /**
   * Up to [parent]: back through history when that is where this page was opened from, so Back
   * and the in-page back key agree; otherwise a new entry, as following a link up would be.
   */
  const up = useCallback((parent: string) => {
    if (read().from === parent) history.back()
    else open(parent)
  }, [open])

  return { route, open, settle, up }
}
