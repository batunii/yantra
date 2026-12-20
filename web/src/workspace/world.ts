import type { LoadedPage, Workspace } from './workspace'
import { lineOf } from './names'
import { paletteColour } from './rowFacts'

/**
 * Every added workspace at once: the sidebar's shape (the phone's Lists side of Home) and the one
 * workspace the global calendar reads.
 */

/** One added workspace, as far as it has been read. */
export interface Space {
  key: string
  /** Its name in the registry (from the phone), else its manifest's once read. */
  name: string
  /** A label-palette name ("Moss"), as the phone stores a workspace's colour. */
  color?: string
  /** Null until read. */
  ws: Workspace | null
}

export interface Placed { space: string; page: LoadedPage }
export type Entry =
  | { kind: 'list'; page: LoadedPage }
  | { kind: 'group'; page: LoadedPage; kids: LoadedPage[] }

export interface Section {
  space: string
  /** The workspace's name, or "Lists" while there is only one workspace. */
  name: string
  /** Its hue, only when there is more than one workspace to tell apart. */
  color?: string
  /** Null while the workspace is still being read. */
  entries: Entry[] | null
}

export interface SidebarShape {
  views: Placed[]
  pinned: Placed[]
  sections: Section[]
}

/**
 * Whether a list sits at the top. Absence is the old rule — every ungrouped smart list was pinned
 * — exactly as `PageMapper` reads it, so files from before pinning keep their place.
 */
export function isPinned(page: LoadedPage): boolean {
  const v = page.doc.unknownKeys.pinned
  if (v === 'true') return true
  if (v === 'false') return false
  return page.doc.type === 'smart_list' && !page.doc.parent
}

const isListLike = (p: LoadedPage) => p.doc.type === 'list' || p.doc.type === 'smart_list'

/**
 * The phone's Lists side (`HomeScreen`), for every workspace on this laptop:
 *
 * - **Views** first, with no heading: the first workspace's Inbox (where capture lands), Today,
 *   then every other smart list. Another workspace's Inbox stays in that workspace's section.
 * - **Pinned**: lists pinned to the top, said once, not repeated in their workspace.
 * - One **section per workspace**, in registry order, headed by its name in its hue — or one
 *   section called "Lists" when there is only one workspace and the split would say nothing. Lists
 *   and groups share one order; a group holds its lists.
 *
 * The phone orders a repository's top level by rank, which its import regenerates from nothing a
 * file says, so the laptop keeps its own stable order: Inbox, then by name. A group's lists are in
 * the order their lines stand on the group's page, which *is* in the file.
 */
export function sidebarShape(spaces: Space[]): SidebarShape {
  const all: Placed[] = []
  for (const s of spaces) {
    if (!s.ws) continue
    for (const page of ordered(s.ws)) all.push({ space: s.key, page })
  }
  const inbox = all.find((p) => p.space === spaces[0]?.key && p.page.doc.systemKey === 'inbox')
    ?? all.find((p) => p.page.doc.systemKey === 'inbox')
  const today = all.find((p) => p.page.doc.systemKey === 'today')
  const views = [
    ...(inbox ? [inbox] : []),
    ...(today ? [today] : []),
    ...all.filter((p) => p.page.doc.type === 'smart_list' && p !== today),
  ]
  const viewed = new Set(views.map((v) => v.page))
  const pinned = all.filter((p) => !viewed.has(p.page) && isPinned(p.page))
  const shown = (p: LoadedPage) => !viewed.has(p) && !isPinned(p)

  const many = spaces.length > 1
  const sections: Section[] = spaces.map((s) => {
    const head = { space: s.key, name: many ? s.name : 'Lists', ...(many && s.color ? { color: s.color } : {}) }
    if (!s.ws) return { ...head, entries: null }
    const ws = s.ws
    const entries: Entry[] = []
    for (const page of ordered(ws)) {
      if (page.doc.parent) continue
      if (page.doc.type === 'group') {
        entries.push({ kind: 'group', page, kids: kidsOf(ws, page).filter(shown) })
      } else if (shown(page)) {
        entries.push({ kind: 'list', page })
      }
    }
    return { ...head, entries }
  })
  return { views, pinned, sections }
}

/** A workspace's lists, smart lists and groups: Inbox first, then by name. */
function ordered(ws: Workspace): LoadedPage[] {
  const out = [...ws.pages.values()].filter((p) => isListLike(p) || p.doc.type === 'group')
  return out.sort((a, b) => {
    if (a.doc.systemKey === 'inbox') return -1
    if (b.doc.systemKey === 'inbox') return 1
    return (a.doc.title ?? '').localeCompare(b.doc.title ?? '')
  })
}

/** A group's lists, in the order of their lines on its page; any without a line after, by name. */
export function kidsOf(ws: Workspace, group: LoadedPage): LoadedPage[] {
  const kids = [...ws.pages.values()].filter((p) => p.doc.parent === group.id && isListLike(p))
  const at = (p: LoadedPage) => {
    const line = lineOf(ws, p.id)
    return line && line.page.id === group.id ? line.index : Number.MAX_SAFE_INTEGER
  }
  return kids.sort((a, b) => at(a) - at(b) || (a.doc.title ?? '').localeCompare(b.doc.title ?? ''))
}

/** Every read workspace as one, for the calendar: which workspace a page is in, and its hue. */
export interface World extends Workspace {
  /** Page id → the key of the workspace holding it. */
  owner: Map<string, string>
  /**
   * Page id → its workspace's stored palette colour — the block's spine (`workspaceTint`). Empty
   * while only one workspace is added: then there is nothing for the spine to tell apart.
   */
  spine: Map<string, number>
}

const worlds = new WeakMap<object, { inputs: Array<Workspace | null>; world: World }>()

/**
 * The read workspaces as one. Page ids are random per page, so they do not collide between
 * workspaces; where one somehow does, the earlier workspace keeps it. Paths are prefixed with the
 * workspace so two `pages/x.md` stay two. Remembered while its inputs are the same objects, so the
 * calendar's own caches (keyed on `pages`) hold across renders.
 */
export function worldOf(spaces: Space[], cacheKey: object): World {
  const inputs = spaces.map((s) => s.ws)
  const held = worlds.get(cacheKey)
  if (held && held.inputs.length === inputs.length && held.inputs.every((w, i) => w === inputs[i])) return held.world

  const pages = new Map<string, LoadedPage>()
  const byPath = new Map<string, LoadedPage>()
  const smartLists: Workspace['smartLists'] = new Map()
  const labels = new Map<string, number>()
  const owner = new Map<string, string>()
  const spine = new Map<string, number>()
  const many = spaces.length > 1
  for (const s of spaces) {
    const ws = s.ws
    if (!ws) continue
    const tint = many ? paletteColour(s.color) : undefined
    for (const [id, page] of ws.pages) {
      if (owner.has(id)) continue
      pages.set(id, page)
      owner.set(id, s.key)
      if (tint !== undefined) spine.set(id, tint)
    }
    for (const [path, page] of ws.byPath) byPath.set(`${s.key}:${path}`, page)
    for (const [id, def] of ws.smartLists) if (!smartLists.has(id)) smartLists.set(id, def)
    for (const [name, c] of ws.labels ?? []) if (!labels.has(name)) labels.set(name, c)
  }
  const world: World = { name: 'Calendar', pages, byPath, smartLists, labels, owner, spine }
  worlds.set(cacheKey, { inputs, world })
  return world
}
