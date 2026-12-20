import type { DayItem, TaskRef } from './model'

/**
 * Where scheduling plugs into the calendar. The calendar only reads and places; every write — a
 * task given a date or a time, a sitting made, a block moved — belongs to whoever passes these.
 *
 * Every hook is optional, and **its absence is what keeps the calendar read-only**: a lane accepts
 * a drop only while `onDropTask` / `onDropBlock` is set, an empty hour is clickable only while
 * `onSlot` or `onDropTask` is, and a tray row arms (lifts, as on the phone) only while `onDropTask`
 * is — otherwise a click on it opens the task.
 *
 * Days are local ISO dates (`2026-12-20`); minutes are minutes past that day's midnight, already
 * snapped to the quarter hour. A `minute` of null means the day itself, with no hour: something
 * dropped on a day's heading or on the all-day bar.
 */
export interface CalendarHooks {
  /** A click on a free hour with nothing lifted. */
  onSlot?: (day: string, minute: number) => void
  /**
   * A task put on the calendar: dragged from the tray (or anything else carrying
   * [TASK_DRAG_TYPE]) and dropped, or lifted from the tray with a click and then placed with a
   * click on an hour. The drop is centred the way the phone centres it: the hour under the pointer
   * is the middle of a default hour-long block, so `minute` is its start.
   */
  onDropTask?: (task: TaskRef, day: string, minute: number | null) => void
  /** A block on the timeline dragged to another time or day. Not offered for all-day events. */
  onDropBlock?: (block: BlockRef, day: string, minute: number) => void
  /** A block's foot dragged to [endMinute] on its own day (quarter-hour snapped): its new length. */
  onResizeBlock?: (block: BlockRef, endMinute: number) => void
  /**
   * A block taken off the calendar (its menu, or Delete on it). A sitting's time is given back and
   * an event deleted — their own lines removed; a task due at an hour keeps its day and loses the
   * hour. Absent, blocks offer no removal.
   */
  onRemoveBlock?: (block: BlockRef) => void
  /**
   * Whether a task may be dropped on a day with no hour (its heading, the all-day bar), which
   * `onDropTask` then receives as `minute: null`. Default true; the phone has no such drop, so the
   * laptop's scheduling turns it off.
   */
  dayDrops?: boolean
}

/** A block being carried, as [BLOCK_DRAG_TYPE] holds it. */
export interface BlockRef {
  kind: DayItem['kind'] | 'sitting'
  /** The line to edit: the page holding it and its index there. */
  pageId: string
  index: number
  /** The event's `^id`, or the task's id. */
  id: string
  startMinute: number
  endMinute: number
  /** The day it was on when the drag began. */
  day: string
}

/** The drag payload of a task row: a JSON [TaskRef]. */
export const TASK_DRAG_TYPE = 'application/x-yantra-task'
/** The drag payload of a timeline block: a JSON [BlockRef]. */
export const BLOCK_DRAG_TYPE = 'application/x-yantra-block'

/** What a placement lands on when nobody said how long — `SITTING_LENGTH`. */
export const DEFAULT_BLOCK_MINUTES = 60
/** Everything on a timeline lands on a quarter hour. */
export const SNAP_MINUTES = 15

/** The quarter hour a click at [y] px down a lane means. */
export function minuteAtClick(y: number, hourPx: number): number {
  const raw = Math.floor((y / hourPx) * 60)
  return clampMinute(Math.floor(raw / SNAP_MINUTES) * SNAP_MINUTES, 0)
}

/** Where a block dropped at [y] starts: centred on the pointer, snapped, kept inside the day. */
export function minuteAtDrop(y: number, hourPx: number, length = DEFAULT_BLOCK_MINUTES): number {
  const raw = Math.floor((y / hourPx) * 60) - Math.floor(length / 2)
  return clampMinute(Math.floor(raw / SNAP_MINUTES) * SNAP_MINUTES, length)
}

function clampMinute(m: number, length: number): number {
  return Math.min(Math.max(m, 0), 24 * 60 - Math.max(length, SNAP_MINUTES))
}
