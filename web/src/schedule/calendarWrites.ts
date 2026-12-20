import type { PageDoc } from '../format/pageDoc'
import type { BlockRef, CalendarHooks } from '../calendar/hooks'
import { DEFAULT_BLOCK_MINUTES } from '../calendar/hooks'
import { startOfDay } from '../calendar/event'
import type { TaskRef } from '../calendar/model'
import type { LoadedPage, Workspace } from '../workspace/workspace'
import { deviceId } from '../workspace/workspace'
import { parentOf } from '../workspace/names'
import { filesOwnedBy } from '../workspace/owned'
import { scheduledDue, withTaskPatched, withoutDueTime } from './schedule'
import { indexOf } from './drag'
import { sittingLine, withEventAdded, withEventRemoved, withEventShifted } from './eventWrite'

/**
 * What the laptop calendar writes — the phone's calendar, gesture for gesture (`CalendarViewModel`).
 *
 * **A task put on an hour is a sitting, not a due date.** Each block is one instance of the task —
 * time given to it — written as its own event line `@ <start>/PT1H ^<id> for:<task> remind:0`
 * beside the task (`createSitting`). The task's line is not touched; dropping it twice makes two.
 *
 * **A block moved keeps its length; a block stretched from its foot keeps its start** (`spanTo`).
 * An event or a sitting changes its own line. A task drawn on the timeline because it is due at an
 * hour moves its due — that block *is* the due — keeping its reminders.
 *
 * The phone has no drop onto a day with no hour, and no laptop equivalent is invented: the calendar
 * is told not to accept one (`dayDrops: false`). A click on an empty hour with nothing lifted opens
 * the phone's "What is this time for?" event sheet, which the laptop does not have yet, so `onSlot`
 * stays off; a lifted tray task placed by a click is a sitting, as a drop is.
 */

type Apply = (pageId: string, change: (doc: PageDoc) => PageDoc, message: string) => Promise<void>
/** Removes whole files: what a deleted block owned, in the workspace holding [pageId]. */
export type Drop = (paths: string[], message: string, pageId: string) => Promise<void>
/**
 * The workspace holding [pageId] — the one a write about that page goes to. The calendar spans
 * every workspace; each write lands in the one the block or task belongs to.
 */
export type WorkspaceOf = (pageId: string) => Workspace | null

/**
 * [drop] takes a deleted event's own files away after its line, as `removeBlock` does: the line
 * first, then the page and what it owns (`filesOwnedBy`), so a failure between the two leaves an
 * orphaned page rather than a line pointing at nothing. Without it, only the line goes.
 */
export function calendarWrites(apply: Apply, ws: WorkspaceOf, drop?: Drop): CalendarHooks {
  const run = (pageId: string, change: (d: PageDoc) => PageDoc, message: string) => { void apply(pageId, change, message).catch(() => {}) }
  return {
    dayDrops: false,
    onDropTask: (task, day, minute) => {
      const w = ws(task.pageId)
      if (minute === null || !w || task.taskId === '') return
      const home = sittingPage(w, task)
      if (!home) return
      const line = sittingLine(crypto.randomUUID(), task.taskId, startOfDay(day) + minute * 60, DEFAULT_BLOCK_MINUTES)
      run(home.id, (d) => withEventAdded(d, line, task.taskId, new Date(), deviceId()), `Plan ${titleOf(w, task)}`)
    },
    onDropBlock: (block, day, minute) => {
      const by = ((dayIndex(day) - dayIndex(block.day)) * 1440 + minute - block.startMinute) * 60
      if (by === 0) return
      if (block.kind === 'task') {
        moveTask(run, block, day, minute, block.endMinute - block.startMinute)
      } else {
        run(block.pageId, (d) => withEventShifted(d, block.index, block.id, by, by, new Date(), deviceId()), 'Move')
      }
    },
    onRemoveBlock: (block) => {
      const w = ws(block.pageId)
      if (block.kind === 'task') {
        const ref = { pageId: block.pageId, index: block.index, taskId: block.id }
        run(block.pageId, (d) => {
          const i = indexOf(d, ref)
          return i < 0 ? d : withTaskPatched(d, i, withoutDueTime, new Date(), deviceId())
        }, `Remove time ${w ? titleOf(w, ref) : 'task'}`)
        return
      }
      // An event's "Delete" and a sitting's "Remove time" are one call on the phone
      // (`CalendarViewModel.delete` → `removeBlock`), and both take the block's page with it.
      const message = block.kind === 'sitting' ? 'Remove time' : 'Delete event'
      const owned = w && block.id ? filesOwnedBy(w, block.id) : []
      // Only when the line really went: a line that is no longer that event is not guessed at, and
      // neither are its files.
      let removed = false
      void apply(block.pageId, (d) => {
        const next = withEventRemoved(d, block.index, block.id, new Date(), deviceId())
        removed = next !== d
        return next
      }, message)
        .then(() => (removed && drop && owned.length > 0 ? drop(owned, message, block.pageId) : undefined))
        .catch(() => {})
    },
    onResizeBlock: (block, endMinute) => {
      const by = (endMinute - block.endMinute) * 60
      if (by === 0 || endMinute <= block.startMinute) return
      if (block.kind === 'task') {
        moveTask(run, block, block.day, block.startMinute, endMinute - block.startMinute)
      } else {
        run(block.pageId, (d) => withEventShifted(d, block.index, block.id, 0, by, new Date(), deviceId()), 'Resize')
      }
    },
  }
}

/** A due task's block put at [day]/[minute] for [lengthMin] — `spanTo` on a task. */
function moveTask(
  run: (pageId: string, change: (d: PageDoc) => PageDoc, message: string) => void,
  block: BlockRef, day: string, minute: number, lengthMin: number,
) {
  const ref = { pageId: block.pageId, index: block.index, taskId: block.id }
  run(block.pageId, (d) => {
    const i = indexOf(d, ref)
    if (i < 0) return d
    return withTaskPatched(d, i, (t) => t.due ? { ...t, due: scheduledDue(t.due, { day, minute, lengthMin }) } : t, new Date(), deviceId())
  }, 'Move')
}

/**
 * Where a task's sittings are written: the list it lives in, climbing past any task it is nested
 * under, or the Inbox when it is in none (`CalendarViewModel.pageOf`).
 */
export function sittingPage(ws: Workspace, task: TaskRef): LoadedPage | undefined {
  let p = ws.pages.get(task.pageId)
  for (let hops = 0; p && hops < 16; hops++) {
    if (p.doc.type === 'list') return p
    p = parentOf(ws, p)
  }
  for (const page of ws.pages.values()) if (page.doc.systemKey === 'inbox') return page
  return undefined
}

function titleOf(ws: Workspace, ref: TaskRef): string {
  const b = ws.pages.get(ref.pageId)?.doc.blocks[ref.index]
  return (b?.kind === 'task' && b.title) || 'task'
}

function dayIndex(day: string): number {
  return Math.round(startOfDay(day) / 86_400)
}
