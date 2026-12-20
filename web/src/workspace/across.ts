import type { TaskStatus } from '../format/pageDoc'
import type { LiveWorkspace } from './live'
import { withTaskStatus } from './workspace'
import type { Source, TaskBlock } from './workspace'

/**
 * Acting on a row a view gathered from several workspaces (a smart list): the write goes to the
 * workspace the task lives in, never to the one the view's own file is in.
 */

/**
 * Which workspace holds [pageId]: [here] first, when it does, else the first added workspace that
 * does. Page ids are random per page, so between workspaces they do not collide (`worldOf` rests on
 * the same); null while no workspace read so far has it.
 */
export function ownerOfPage(sources: Source[], here: string, pageId: string): string | null {
  if (sources.find((s) => s.key === here)?.ws?.pages.has(pageId)) return here
  return sources.find((s) => s.ws?.pages.has(pageId))?.key ?? null
}

/**
 * Ticks (or reopens) [task], on [pageId] in workspace [space], through that workspace's own queue
 * — one edit to one file, in the repository the task came from. Null when that workspace, page or
 * line is not there to edit.
 */
export function toggleWhereItLives(
  liveOf: (key: string) => LiveWorkspace | null,
  space: string,
  pageId: string,
  task: TaskBlock,
  to: TaskStatus,
  now: Date,
  device: string,
): Promise<void> | null {
  const live = liveOf(space)
  const page = live?.ws?.pages.get(pageId)
  if (!live || !page) return null
  // By identity first (the line as drawn), then by id: an edit may have replaced the block object.
  let index = page.doc.blocks.indexOf(task)
  if (index < 0 && task.id) index = page.doc.blocks.findIndex((b) => b.kind === 'task' && b.id === task.id)
  if (index < 0) return null
  const title = task.title || 'a task'
  return live.edit(pageId, (d) => withTaskStatus(d, index, to, now, device), `${to === 'done' ? 'Complete' : 'Reopen'} ${title}`)
}
