import type { LoadedPage, TaskBlock, Workspace } from '../workspace/workspace'
import { plainLinks } from '../format/links'
import { addDays } from '../format/rowMeta'
import { paletteColour } from '../workspace/rowFacts'
import { parentOf } from '../workspace/names'
import { dayOf, localSecondsOf, parseDuration, parseEvent, startOfDay } from './event'
import type { EventLine, LocalSeconds } from './event'

/**
 * What the calendar draws, read out of a workspace — the laptop's `CalendarBucketer`,
 * `TimelineLayout` and `RailBuckets` (app/…/ui/calendar). Pure: everything here is a function of
 * its arguments, so the off-by-ones (a multi-day event on every day it covers, an all-day event's
 * exclusive end, a block ending at midnight) are tested rather than eyeballed.
 *
 * Times are the naive local clock of `event.ts` — seconds on a wall clock with no zone — because
 * that is what the phone draws: an event at the time its line says, a task at the local time its
 * instant falls on here.
 */

/** Where a task line is, so a later edit can address it. */
export interface TaskRef {
  /** The page whose blocks hold the line. */
  pageId: string
  index: number
  /** The task's own id (its child page). Empty for a line that has never been given one. */
  taskId: string
}

export type DayItem = EventItem | TaskItem

export interface EventItem {
  kind: 'event'
  /** Unique on a day: the event's id, or its place in the file when it has none. */
  key: string
  /** `^id`. Empty when the line has none. */
  id: string
  /** The page the line is on. */
  pageId: string
  index: number
  title: string
  start: LocalSeconds
  end: LocalSeconds
  allDay: boolean
  location?: string
  repeating: boolean
  /** A sitting: the task this time is for. */
  forTask?: string
  /** Off a calendar this app only reads (`ext:`): somebody else's to change, so never deleted here. */
  external?: boolean
  /** For a sitting, whether its task is finished — it draws as spent. */
  done: boolean
  /** The block's colour, a stored palette value: its `col:`, or a sitting's list colour. */
  tint?: number
  /**
   * The workspace the block is in, as a stored palette colour — drawn as its spine. Absent while
   * one workspace is drawn: then the spine says what kind of block it is, as before.
   */
  workspaceTint?: number
  sortKey: number
}

export interface TaskItem {
  kind: 'task'
  key: string
  ref: TaskRef
  task: TaskBlock
  title: string
  at: LocalSeconds
  hasTime: boolean
  done: boolean
  /** Minutes blocked out for it, or undefined for a moment. */
  durationMin?: number
  sortKey: number
}

/** A task waiting for a time — the rail's row. */
export interface RailTask {
  key: string
  ref: TaskRef
  task: TaskBlock
  title: string
  due?: LocalSeconds
  deadline?: LocalSeconds
  /** How many sittings it has. */
  sittings: number
}

/** Everything the calendar needs from a workspace, gathered once per load. */
export interface CalendarSource {
  /** [spine]: the stored colour of the workspace the line is in, when more than one is drawn. */
  events: Array<{ line: EventLine; pageId: string; index: number; spine?: number }>
  tasks: Array<{ ref: TaskRef; task: TaskBlock; listColour?: number }>
}

const sourceCache = new WeakMap<Map<string, LoadedPage>, CalendarSource>()

/** Every event line and task line in [ws], in a stable (path, line) order. */
export function calendarSource(ws: Workspace & { spine?: Map<string, number> }): CalendarSource {
  const held = sourceCache.get(ws.pages)
  if (held) return held
  const out: CalendarSource = { events: [], tasks: [] }
  for (const path of [...ws.byPath.keys()].sort()) {
    const page = ws.byPath.get(path)!
    let colour: number | undefined | null = null
    page.doc.blocks.forEach((b, index) => {
      if (b.kind === 'prose' && b.text.startsWith('@ ')) {
        const line = parseEvent(b.text)
        const spine = ws.spine?.get(page.id)
        if (line) out.events.push({ line, pageId: page.id, index, ...(spine !== undefined ? { spine } : {}) })
      } else if (b.kind === 'task') {
        if (colour === null) colour = listColourOf(ws, page)
        out.tasks.push({ ref: { pageId: page.id, index, taskId: b.id }, task: b, ...(colour !== undefined ? { listColour: colour } : {}) })
      }
    })
  }
  sourceCache.set(ws.pages, out)
  return out
}

/** The colour of the list a page belongs to: itself if it is one, else the nearest list above. */
function listColourOf(ws: Workspace, page: LoadedPage): number | undefined {
  let p: LoadedPage | undefined = page
  for (let hops = 0; p && hops < 32; hops++) {
    if (p.doc.type === 'list') return paletteColour(p.doc.unknownKeys.color)
    p = parentOf(ws, p)
  }
  return undefined
}

/** A title as a person reads it: `[[Call Bob|^9f1e…]]` collapses to "Call Bob". */
const shown = (title: string | undefined) => plainLinks(title ?? '').trim()

/** When a task is due, on the local clock, and whether that has an hour. */
export function dueOf(task: TaskBlock): { at: LocalSeconds; hasTime: boolean; durationMin?: number } | null {
  const v = task.due?.value
  if (!v) return null
  if (v.kind === 'allDay') return { at: startOfDay(v.date), hasTime: false }
  const d = new Date(v.instant)
  if (Number.isNaN(d.getTime())) return null
  const length = task.due?.duration ? parseDuration(task.due.duration) : null
  return length !== null && length > 0
    ? { at: localSecondsOf(d), hasTime: true, durationMin: Math.round(length / 60) }
    : { at: localSecondsOf(d), hasTime: true }
}

/** Ascending, with infinities equal to themselves (a plain subtraction gives NaN there). */
const cmp = (a: number, b: number) => (a < b ? -1 : a > b ? 1 : 0)

const keyOf = (ref: TaskRef) => ref.taskId || `${ref.pageId}#${ref.index}`

/** What lands on each day in [from, toExclusive), sorted all-day first, then by the clock. */
export function bucket(src: CalendarSource, from: string, toExclusive: string): Map<string, DayItem[]> {
  const out = new Map<string, DayItem[]>()
  const put = (day: string, item: DayItem) => {
    const list = out.get(day)
    if (list) list.push(item)
    else out.set(day, [item])
  }
  const tasksById = new Map<string, { task: TaskBlock; listColour?: number }>()
  for (const t of src.tasks) if (t.ref.taskId && !tasksById.has(t.ref.taskId)) tasksById.set(t.ref.taskId, t)

  for (const { line: e, pageId, index, spine } of src.events) {
    // A cancelled occurrence is an absence, not an entry.
    if (e.cancelled) continue
    // The exclusive end: a one-day all-day event ends at the next midnight, and an hour ending at
    // exactly midnight belongs to the day it started.
    const lastDay = e.end === e.start ? dayOf(e.start)
      : e.end % 86_400 === 0 ? addDays(dayOf(e.end), -1)
      : dayOf(e.end)
    const sat = e.forTask ? tasksById.get(e.forTask) : undefined
    // A sitting has no words of its own: it draws with its task's, and wears its task's list.
    const title = (e.forTask ? shown(sat?.task.title) || shown(e.title) : shown(e.title)) || 'Event'
    const tint = paletteColour(e.color) ?? (e.forTask ? sat?.listColour : undefined)
    for (let day = dayOf(e.start); day <= lastDay; day = addDays(day, 1)) {
      if (day < from) continue
      if (day >= toExclusive) break
      put(day, {
        kind: 'event',
        key: e.id || `${pageId}#${index}`,
        id: e.id, pageId, index, title,
        start: e.start, end: e.end, allDay: e.allDay,
        ...(e.location ? { location: e.location } : {}),
        repeating: e.rrule !== undefined,
        ...(e.forTask ? { forTask: e.forTask } : {}),
        ...(e.external ? { external: true } : {}),
        done: sat?.task.status === 'done',
        ...(tint !== undefined ? { tint } : {}),
        ...(spine !== undefined ? { workspaceTint: spine } : {}),
        sortKey: e.allDay ? -Infinity : e.start % 86_400,
      })
    }
  }

  for (const { ref, task } of src.tasks) {
    const due = dueOf(task)
    if (!due) continue
    const day = dayOf(due.at)
    if (day < from || day >= toExclusive) continue
    put(day, {
      kind: 'task',
      key: keyOf(ref),
      ref, task,
      title: shown(task.title) || 'Untitled',
      at: due.at,
      hasTime: due.hasTime,
      done: task.status === 'done',
      ...(due.durationMin !== undefined ? { durationMin: due.durationMin } : {}),
      // A task due "on the day" sorts after everything timed: today is weaker than today at three.
      sortKey: due.hasTime ? due.at % 86_400 : Infinity,
    })
  }

  for (const items of out.values()) {
    items.sort((a, b) => cmp(a.sortKey, b.sortKey) || a.title.localeCompare(b.title))
  }
  return out
}

/**
 * A task with time set aside for it that day is said once, as that time — `withoutSatTasks`. A
 * list of the day would otherwise read "20:30 Write it, until 21:30" and then "Write it" again.
 */
export function withoutSatTasks(items: DayItem[]): DayItem[] {
  const sat = new Set(items.flatMap((i) => (i.kind === 'event' && !i.allDay && i.forTask ? [i.forTask] : [])))
  return sat.size === 0 ? items : items.filter((i) => !(i.kind === 'task' && i.ref.taskId && sat.has(i.ref.taskId)))
}

// ---- TimelineLayout ----

export const MINUTES_IN_DAY = 24 * 60
/** Nothing shorter is drawn thinner: a five-minute block still has to be something you can hit. */
export const MIN_BLOCK_MINUTES = 20

/** One block on a day, once overlaps are resolved: column `column` of `columns` across. */
export interface TimedBlock {
  item: DayItem
  startMinute: number
  endMinute: number
  column: number
  columns: number
}

export interface TimelineDay {
  /** All-day events only. A task with no hour is in the tray, not up here. */
  allDay: DayItem[]
  blocks: TimedBlock[]
}

/**
 * A day's items as blocks that do not sit on top of each other. Overlaps share the width, decided
 * per **cluster** of mutually-overlapping blocks (not per pair), and within one a block takes the
 * first column whose last block has finished — so the columns are as few as the busiest moment.
 */
export function layoutDay(items: DayItem[], day: string): TimelineDay {
  const allDay: DayItem[] = []
  const timed: Array<[DayItem, number, number]> = []
  for (const item of items) {
    const span = spanOf(item, day)
    if (span === null) {
      if (item.kind !== 'task') allDay.push(item)
    } else timed.push([item, span[0], span[1]])
  }
  // Start first, then longest, so the earliest thing takes the left column.
  timed.sort((a, b) => (a[1] - b[1]) || ((b[2] - b[1]) - (a[2] - a[1])))

  const blocks: TimedBlock[] = []
  let i = 0
  while (i < timed.length) {
    let clusterEnd = timed[i]![2]
    let j = i + 1
    while (j < timed.length && timed[j]![1] < clusterEnd) {
      clusterEnd = Math.max(clusterEnd, timed[j]![2])
      j++
    }
    const columnEnds: number[] = []
    const placed: Array<[[DayItem, number, number], number]> = []
    for (const entry of timed.slice(i, j)) {
      let col = columnEnds.findIndex((end) => end <= entry[1])
      if (col < 0) { columnEnds.push(entry[2]); col = columnEnds.length - 1 } else columnEnds[col] = entry[2]
      placed.push([entry, col])
    }
    for (const [[item, start, end], column] of placed) {
      blocks.push({ item, startMinute: start, endMinute: end, column, columns: columnEnds.length })
    }
    i = j
  }
  return { allDay, blocks }
}

/**
 * The minutes of [day] an item covers, or null for the bar. Cross-day things go in the bar — a block
 * that began yesterday has no honest top edge today — and a thing with no length is given
 * [MIN_BLOCK_MINUTES], so a task due at 14:00 is still a mark at 14:00.
 */
function spanOf(item: DayItem, day: string): [number, number] | null {
  let start: number, end: number
  if (item.kind === 'event') {
    if (item.allDay) return null
    start = item.start; end = item.end
  } else {
    if (!item.hasTime) return null
    start = item.at; end = item.at + (item.durationMin ?? 0) * 60
  }
  if (dayOf(start) !== day) return null
  const endDay = dayOf(end)
  const endsMidnightTonight = endDay === addDays(day, 1) && end % 86_400 === 0
  if (endDay > day && !endsMidnightTonight) return null
  const from = Math.floor((start % 86_400) / 60)
  const rawTo = endsMidnightTonight ? MINUTES_IN_DAY : Math.floor((end % 86_400) / 60)
  return [from, Math.min(Math.max(rawTo, from + MIN_BLOCK_MINUTES), MINUTES_IN_DAY)]
}

// ---- days ----

/** Monday = 0 … Sunday = 6. */
export function weekdayIndex(day: string): number {
  return (new Date(day + 'T00:00:00Z').getUTCDay() + 6) % 7
}

/**
 * The [count] days on screen beside [day]. Seven snaps to the Monday of its week (a week has
 * edges); fewer does not — three days is a window you push along, and anchoring it to Monday would
 * throw the chosen day to the far side of the screen.
 */
export function spanDays(day: string, count: number): string[] {
  const first = count >= 7 ? addDays(day, -weekdayIndex(day)) : day
  return Array.from({ length: count }, (_, i) => addDays(first, i))
}

/** The six-week grid a month is drawn on: the Monday on or before the 1st, then 42 days. */
export function monthGrid(day: string): string[] {
  const first = day.slice(0, 8) + '01'
  const monday = addDays(first, -weekdayIndex(first))
  return Array.from({ length: 42 }, (_, i) => addDays(monday, i))
}

// ---- the rail ----

export type RailBucket = 'day' | 'today' | 'soon' | 'undated' | 'other'
/** The chips, in order. `day` is never a chip of its own: it is folded into the first. */
export const RAIL_CHIPS: RailBucket[] = ['today', 'soon', 'undated', 'other']
export const RAIL_LABEL: Record<RailBucket, string> = { day: 'Day', today: 'Today', soon: 'Soon', undated: 'Undated', other: 'Other' }
/** How far ahead a deadline still counts as Soon. */
export const SOON_DAYS = 3

/** Every unfinished, named task, with its dates and how many sittings it has. */
export function railTasks(src: CalendarSource): RailTask[] {
  const sittings = new Map<string, number>()
  for (const { line } of src.events) if (line.forTask) sittings.set(line.forTask, (sittings.get(line.forTask) ?? 0) + 1)
  const out: RailTask[] = []
  for (const { ref, task } of src.tasks) {
    if (task.status === 'done') continue
    const title = shown(task.title)
    if (!title) continue
    const due = dueOf(task)
    const deadline = task.deadline ? startOfDay(task.deadline.slice(0, 10)) : undefined
    out.push({
      key: keyOf(ref), ref, task, title,
      ...(due ? { due: due.at } : {}),
      ...(deadline !== undefined ? { deadline } : {}),
      sittings: ref.taskId ? sittings.get(ref.taskId) ?? 0 : 0,
    })
  }
  return out
}

/**
 * Which shelf a task is on. Today beats soon, soon beats everything else, so a task is on one
 * shelf only. Overdue is Other, not Today: "due last Tuesday" is not a claim about today.
 */
export function bucketOf(task: RailTask, today: string, planning?: string): RailBucket {
  const due = task.due !== undefined ? dayOf(task.due) : undefined
  const deadline = task.deadline !== undefined ? dayOf(task.deadline) : undefined
  if (due === today) return 'today'
  if (planning && planning !== today && due === planning) return 'day'
  if (deadline !== undefined && deadline >= today && deadline <= addDays(today, SOON_DAYS)) return 'soon'
  if (due === undefined && deadline === undefined) return 'undated'
  return 'other'
}

/**
 * Every shelf, in order, empty ones too (so the chips do not move about). Another day than today
 * on screen adds its own shelf, `day`. Soonest first, then by title.
 */
export function railShelves(tasks: RailTask[], today: string, planning?: string): Map<RailBucket, RailTask[]> {
  const shelves = new Map<RailBucket, RailTask[]>()
  if (planning && planning !== today) shelves.set('day', [])
  for (const b of RAIL_CHIPS) shelves.set(b, [])
  for (const t of tasks) shelves.get(bucketOf(t, today, planning))?.push(t)
  for (const list of shelves.values()) {
    list.sort((a, b) => cmp(a.due ?? a.deadline ?? Infinity, b.due ?? b.deadline ?? Infinity) || a.title.toLowerCase().localeCompare(b.title.toLowerCase()))
  }
  return shelves
}
