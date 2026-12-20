import type { LoadedPage, TaskBlock, Workspace } from './workspace'
import { plainLinks } from '../format/links'
import { parseEventLine } from '../format/eventLine'

/**
 * What a page is called, and where it sits.
 *
 * A top-level page names itself in its frontmatter (`title:`). Anything nested does not: a task's
 * name is the title on its line in the parent page — the line is what gets edited when it is
 * renamed, and `PageMapper` on Android overwrites a nested page's title from that line for the same
 * reason. Reading `doc.title` for a task page is why every task opened as "Untitled".
 */

export interface Line {
  /** The page the line is on. */
  page: LoadedPage
  index: number
  task: TaskBlock
}

const lineCache = new WeakMap<Map<string, LoadedPage>, Map<string, Line>>()

/** Every task line in the workspace, by the id of the page it points at. */
export function lines(ws: Workspace): Map<string, Line> {
  const held = lineCache.get(ws.pages)
  if (held) return held
  const out = new Map<string, Line>()
  for (const page of ws.byPath.values()) {
    page.doc.blocks.forEach((b, index) => {
      if (b.kind !== 'task' || !b.id) return
      const seen = out.get(b.id)
      // A line on the page's own `parent:` wins over a stray copy elsewhere.
      const own = ws.pages.get(b.id)?.doc.parent === page.id
      if (!seen || own) out.set(b.id, { page, index, task: b })
    })
  }
  lineCache.set(ws.pages, out)
  return out
}

/** The line that names [pageId], if one does. */
export function lineOf(ws: Workspace, pageId: string): Line | undefined {
  return lines(ws).get(pageId)
}

/**
 * The page's name as stored: its line's title (links still in it), else its own frontmatter title,
 * else an event line's title. Empty when it truly has none — the caller says "Untitled".
 */
export function rawTitle(ws: Workspace, page: LoadedPage): string {
  const line = lineOf(ws, page.id)
  if (line) return line.task.title
  if (page.doc.title) return page.doc.title
  const parent = page.doc.parent ? ws.pages.get(page.doc.parent) : undefined
  for (const b of parent?.doc.blocks ?? []) {
    if (b.kind !== 'prose') continue
    const e = parseEventLine(b.text)
    if (e?.id === page.id) return e.title
  }
  return ''
}

/** The name as words — links reduced to what they say — or "Untitled". */
export function nameOf(ws: Workspace, page: LoadedPage | undefined): string {
  if (!page) return 'Untitled'
  return plainLinks(rawTitle(ws, page), (id) => linkName(ws, id)).trim() || 'Untitled'
}

/** What a link to [id] reads as now ('' when it has no name), or null when there is no such page. */
export function linkName(ws: Workspace, id: string): string | null {
  const page = ws.pages.get(id)
  if (!page) {
    const line = lineOf(ws, id)
    return line ? plainLinks(line.task.title).trim() : null
  }
  // One level of links inside a linked title, never recursion: a title linking back to itself
  // must not loop.
  return plainLinks(rawTitle(ws, page)).trim()
}

/** The page above [page]: its `parent:`, or the page its line is on. */
export function parentOf(ws: Workspace, page: LoadedPage): LoadedPage | undefined {
  return (page.doc.parent ? ws.pages.get(page.doc.parent) : undefined) ?? lineOf(ws, page.id)?.page
}

/** Ancestors, root first and parent last. Empty for a top-level page. */
export function ancestors(ws: Workspace, page: LoadedPage): LoadedPage[] {
  const out: LoadedPage[] = []
  const seen = new Set([page.id])
  let p = parentOf(ws, page)
  while (p && !seen.has(p.id) && out.length < 32) {
    out.unshift(p)
    seen.add(p.id)
    p = parentOf(ws, p)
  }
  return out
}

/**
 * A task's page, to open: its file when it has one, else a page not yet written — the phone opens
 * every task as a page (`Routes.node`) whether or not anything has been written into it, and the
 * file appears with the first thing written there. Nothing is written by opening.
 *
 * The new page's frontmatter is what the phone gives a task page: its id, `type: task`, and the
 * page its line is on as `parent:`. Undefined when no task line carries [id].
 */
export function taskPageOf(ws: Workspace, id: string, now: Date = new Date()): LoadedPage | undefined {
  const held = ws.pages.get(id)
  if (held) return held
  const line = lineOf(ws, id)
  const path = `pages/${id}.md`
  if (!line || !/^[A-Za-z0-9-]+$/.test(id) || ws.byPath.has(path)) return undefined
  return {
    id, path, sha: '',
    doc: { id, type: 'task', parent: line.page.id, modifiedAt: now.toISOString(), unknownKeys: {}, blocks: [] },
  }
}
