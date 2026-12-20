import { allTasks } from './workspace'
import type { TaskBlock, Workspace } from './workspace'

/** One task a `[[` could point at. */
export interface LinkTarget { id: string; title: string; done: boolean }

/** How many the picker offers (`searchLinkTargets`' limit). */
export const LINK_LIMIT = 12

/**
 * Somewhere a half-typed `[[` could point — `NodeDao.searchLinkTargets`, rule for rule.
 *
 * **Tasks only.** A list carries an id too, but a link to a view or a container is not a sentence
 * anyone means, and every list under a half-typed name buried the tasks that were the point; a
 * paragraph's id is positional and would drift. Tasks with a title, containing what was typed (any
 * case, as SQLite's LIKE is), ranked: those that *start* with it first, then open before done, then
 * shorter titles, then alphabetically without case. Twelve at most.
 *
 * [exclude] is the page being written on (a page never offers itself) and the task whose own title
 * is being typed (a line that links to itself says nothing, and it always matches).
 */
export function linkTargets(ws: Workspace, query: string, exclude: Iterable<string> = []): LinkTarget[] {
  const q = query.trim().toLowerCase()
  const skip = new Set(exclude)
  const seen = new Set<string>()
  const found: TaskBlock[] = []
  for (const { task } of allTasks(ws)) {
    if (!task.id || !task.title || skip.has(task.id) || seen.has(task.id)) continue
    if (!task.title.toLowerCase().includes(q)) continue
    seen.add(task.id)
    found.push(task)
  }
  const rank = (t: TaskBlock) => (t.title.toLowerCase().startsWith(q) ? 0 : 1)
  const done = (t: TaskBlock) => (t.status === 'done' ? 1 : 0)
  return found
    .sort((a, b) =>
      rank(a) - rank(b)
      || done(a) - done(b)
      || a.title.length - b.title.length
      || (a.title.toLowerCase() < b.title.toLowerCase() ? -1 : a.title.toLowerCase() > b.title.toLowerCase() ? 1 : 0))
    .slice(0, LINK_LIMIT)
    .map((t) => ({ id: t.id, title: t.title, done: t.status === 'done' }))
}

/**
 * What the picker says when it has nothing to offer (`LinkSuggestions`). Plainly, rather than an
 * offer to make something: a link that names nothing has nowhere to point.
 */
export function noLinkTargets(query: string): string {
  return query.trim() === '' ? 'Type to find a task or list to link' : `Nothing called “${query}” to link to`
}
