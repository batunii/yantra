import type { PageDoc } from '../format/pageDoc'
import { TASK_DRAG_TYPE } from '../calendar/hooks'

/**
 * A task being carried — from a row's grip to the calendar.
 *
 * The contract between the rows (which start the drag) and the calendar (which takes the drop):
 * the row writes a `TaskRef` under [TASK_MIME] (the calendar's `TASK_DRAG_TYPE`), and a drop on an
 * hour becomes a sitting for that task (`calendarWrites.ts`). Nothing else needs to be shared.
 *
 * Also written as `text/plain`, the task's title, so dropping onto anything else is harmless.
 */
export const TASK_MIME = TASK_DRAG_TYPE

/** Where a task line is (the calendar's `TaskRef`). */
export interface TaskRef {
  pageId: string
  index: number
  /** The task's own id, checked before writing so a stale index cannot schedule the wrong line. */
  taskId: string
}

export function writeTaskDrag(dt: DataTransfer, ref: TaskRef, title = ''): void {
  dt.setData(TASK_MIME, JSON.stringify(ref))
  if (title) dt.setData('text/plain', title)
  // The rows allow a move (reordering); a copy lets a calendar that asks for one take it too.
  dt.effectAllowed = 'copyMove'
}

/** Whether a drag over something is carrying a task — readable during `dragover`, unlike the data. */
export function carriesTask(dt: DataTransfer | null): boolean {
  return !!dt && Array.from(dt.types).includes(TASK_MIME)
}

export function readTaskDrag(dt: DataTransfer | null): TaskRef | null {
  if (!dt) return null
  try {
    const v = JSON.parse(dt.getData(TASK_MIME)) as Partial<TaskRef>
    if (typeof v.pageId === 'string' && typeof v.index === 'number' && typeof v.taskId === 'string') {
      return { pageId: v.pageId, index: v.index, taskId: v.taskId }
    }
  } catch { /* not ours */ }
  return null
}

/**
 * The index a ref points at in [doc] now: its own index when the line there is still that task,
 * otherwise wherever that task id has moved to. -1 when it is gone.
 */
export function indexOf(doc: PageDoc, ref: TaskRef): number {
  const at = doc.blocks[ref.index]
  if (at?.kind === 'task' && (ref.taskId === '' || at.id === ref.taskId)) return ref.index
  if (ref.taskId === '') return -1
  return doc.blocks.findIndex((b) => b.kind === 'task' && b.id === ref.taskId)
}
