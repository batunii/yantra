import { createContext, useContext, useMemo, useRef, useSyncExternalStore } from 'react'
import type { ReactNode } from 'react'
import type { Backend } from '../backend'
import { LiveWorkspace } from '../workspace/live'

/** One workspace added on this laptop. Also what the focus host reads its log through. */
export interface SpaceRef {
  /** The backend's label: `owner/name` for GitHub. Also the focus log's workspace key. */
  key: string
  /** Its name as the phone sent it; the manifest's once read when absent. */
  name?: string
  /** A label-palette name ("Moss"): the workspace's hue, as on the phone. */
  color?: string
  backend: Backend
  /** The repository's owner — with the signed-in login, decides whether "You" is said. */
  owner?: string
}

interface Ctx {
  spaces: SpaceRef[]
  live: (key: string) => LiveWorkspace | null
  /** Changes whenever any workspace does, so a reader re-renders. */
  version: number
}

const WorkspacesCtx = createContext<Ctx | null>(null)

/**
 * Every added workspace, each read once and kept: the one loading path the sidebar, the open page,
 * the calendar and Focus stats all read through. Nothing is read here; whoever is on screen asks,
 * in the order it wants (see `Shell`: the open workspace first, the rest after).
 */
export function WorkspacesHost({ spaces, children }: { spaces: SpaceRef[]; children: ReactNode }) {
  // Kept across renders by key and backend, so a workspace re-listed is not re-read.
  const held = useRef(new Map<string, LiveWorkspace>())
  const registry = useMemo(() => {
    const next = new Map<string, LiveWorkspace>()
    for (const s of spaces) {
      const was = held.current.get(s.key)
      next.set(s.key, was && was.backend === s.backend ? was : new LiveWorkspace(s.key, s.backend))
    }
    held.current = next
    return next
  }, [spaces])

  const subscribe = useMemo(() => (fn: () => void) => {
    const offs = [...registry.values()].map((l) => l.subscribe(fn))
    return () => offs.forEach((off) => off())
  }, [registry])
  // A sum of counters that only grow: it moves whenever any one of them does.
  const version = useSyncExternalStore(subscribe, () => {
    let v = 0
    registry.forEach((l) => { v += l.version })
    return v
  })

  const ctx = useMemo<Ctx>(() => ({ spaces, live: (key) => registry.get(key) ?? null, version }), [spaces, registry, version])
  return <WorkspacesCtx.Provider value={ctx}>{children}</WorkspacesCtx.Provider>
}

export function useWorkspaces(): Ctx {
  const ctx = useContext(WorkspacesCtx)
  if (!ctx) throw new Error('useWorkspaces outside WorkspacesHost')
  return ctx
}

/** The host, or null outside one (a view drawn on its own, as in a test). */
export function useWorkspacesMaybe(): Ctx | null {
  return useContext(WorkspacesCtx)
}
