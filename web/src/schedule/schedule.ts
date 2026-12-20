import { parseBlock } from '../format/pageCodec'
import type { Block, DueSpec, PageDoc } from '../format/pageDoc'
import { addDays, parseCapture } from './captureParse'
import type { CaptureOptions, Captured } from './captureParse'

/**
 * When a task is due, and the writes that change it — the laptop's half of the phone's Due sheet,
 * Deadline sheet, priority menu, capture and calendar drag.
 *
 * Everything here is a pure function from a page to a page. Each clears `raw` on exactly the one
 * task line it changed, so the codec writes every other line of the file back byte for byte, and
 * the changed one in the order `PageCodec.kt` writes it.
 *
 * **Local in, instant out.** A day and an o'clock are read in the zone this browser is in, as the
 * phone reads them in its own (`ZoneId.systemDefault()`), and a timed due is stored as the UTC
 * instant Java's `Instant.toString()` writes: `2026-09-11T14:00:00Z`, seconds always, no millis.
 */

export type TaskBlock = Extract<Block, { kind: 'task' }>

/** Reminder offsets, minutes before the due moment (`DueSheet.kt`). */
export const REMIND_ON_TIME = 0
/** 09:00 on the day, for an all-day task: nine hours *after* its midnight. */
export const REMIND_ON_THE_DAY = -540

/** The reminders a timed due offers, then the one an all-day due does — the Due sheet's menu. */
export const TIMED_REMINDERS = [REMIND_ON_TIME, 30, 60, 1440]
export const ALL_DAY_REMINDERS = [REMIND_ON_THE_DAY]

export const PRIORITIES = ['High', 'Medium', 'Low'] as const

/** Where a task is put: a day, and optionally a minute of it and how long. */
export interface When {
  /** ISO local date. */
  day: string
  /** Minutes after local midnight. Absent: all day. */
  minute?: number
  /** How long it is blocked out for, in minutes. Only meaningful with a minute. */
  lengthMin?: number
}

// ---- instants ----

/** Java's `Instant.toString()`: seconds always, a fraction only when there is one. */
export function instantString(ms: number): string {
  const iso = new Date(ms).toISOString()
  return iso.endsWith('.000Z') ? iso.slice(0, -5) + 'Z' : iso
}

/** A local day and minute as an instant, in this browser's zone. */
export function localInstant(day: string, minute: number): string {
  const [y, m, d] = day.split('-').map(Number) as [number, number, number]
  return instantString(new Date(y, m - 1, d, Math.floor(minute / 60), minute % 60).getTime())
}

/** A due read where you are: its local day, and its minute when it has one. */
export function dueParts(due: DueSpec | undefined): When | null {
  if (!due) return null
  if (due.value.kind === 'allDay') return { day: due.value.date }
  const t = new Date(due.value.instant)
  if (Number.isNaN(t.getTime())) return null
  const p = (n: number) => String(n).padStart(2, '0')
  const out: When = {
    day: `${t.getFullYear()}-${p(t.getMonth() + 1)}-${p(t.getDate())}`,
    minute: t.getHours() * 60 + t.getMinutes(),
  }
  const len = due.duration ? durationMinutes(due.duration) : undefined
  if (len !== undefined) out.lengthMin = len
  return out
}

/** Kotlin's `Duration.ofMinutes(n).toString()`: `PT1H`, `PT30M`, `PT1H30M`, `PT25H`. */
export function durationString(minutes: number): string {
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  return 'PT' + (h > 0 ? `${h}H` : '') + (m > 0 || h === 0 ? `${m}M` : '')
}

/** Whole minutes in an ISO duration as the codec accepts it, or undefined. */
export function durationMinutes(iso: string): number | undefined {
  const m = /^P(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?)?$/.exec(iso)
  if (!m) return undefined
  const total = Number(m[1] ?? 0) * 1440 + Number(m[2] ?? 0) * 60 + Number(m[3] ?? 0) + Number(m[4] ?? 0) / 60
  return Math.round(total)
}

/** `DueSpec.reminders`: distinct, largest first. */
export function normaliseReminders(offsets: Iterable<number>): number[] {
  return [...new Set(offsets)].sort((a, b) => b - a)
}

/** All of a due's reminders, as one list. */
export function remindersOf(due: DueSpec | undefined): number[] {
  if (!due || due.reminderMin === undefined) return []
  return [due.reminderMin, ...(due.moreReminders ?? [])]
}

/**
 * The due a day, an optional time, reminders and a length make — `Repos.dueSpec`. A length on an
 * all-day due is dropped, because the file refuses one (`due:2026-08-26/PT1H` does not parse).
 */
export function dueSpecOf(when: When, reminders: number[] = []): DueSpec {
  const spec: DueSpec = when.minute === undefined
    ? { value: { kind: 'allDay', date: when.day } }
    : { value: { kind: 'at', instant: localInstant(when.day, when.minute) } }
  const r = normaliseReminders(reminders)
  if (r.length > 0) spec.reminderMin = r[0]
  if (r.length > 1) spec.moreReminders = r.slice(1)
  if (when.minute !== undefined && when.lengthMin !== undefined && when.lengthMin > 0) {
    spec.duration = durationString(when.lengthMin)
  }
  return spec
}

/**
 * The reminders a due should keep when its time is given or taken away (`DueSheet.giveTime`, the
 * clear-time key). A fresh time starts at "On time"; an all-day offset goes with the all-day-ness it
 * belonged to; an offset measured from a time cannot outlive the time.
 */
export function remindersFor(had: number[], wasTimed: boolean, timed: boolean): number[] {
  if (timed && !wasTimed) {
    const kept = had.filter((r) => r !== REMIND_ON_THE_DAY)
    return kept.length === 0 ? [REMIND_ON_TIME] : kept
  }
  if (!timed && wasTimed) return had.filter((r) => r === REMIND_ON_THE_DAY)
  return had
}

// ---- writes ----

const stamp = (doc: PageDoc, blocks: Block[], now: Date, device: string): PageDoc =>
  ({ ...doc, blocks, modifiedAt: now.toISOString(), device })

/** One task line changed by [change]. Returns [doc] itself when the task came back unchanged. */
export function withTaskPatched(
  doc: PageDoc, index: number, change: (t: TaskBlock) => TaskBlock, now: Date, device: string,
): PageDoc {
  const b = doc.blocks[index]
  if (!b || b.kind !== 'task') throw new Error(`block ${index} is not a task`)
  const next = change(b)
  if (next === b) return doc
  const blocks = [...doc.blocks]
  blocks[index] = { ...next, raw: undefined }
  return stamp(doc, blocks, now, device)
}

/**
 * A due's hour taken away, its day kept — a task off the timeline and onto its day (the Due
 * sheet's clear-time key). Reminders measured from the hour go with it. Unchanged when it has no hour.
 */
export const withoutDueTime = (t: TaskBlock): TaskBlock => {
  const had = dueParts(t.due)
  if (!t.due || !had || had.minute === undefined) return t
  return { ...t, due: dueSpecOf({ day: had.day }, remindersFor(remindersOf(t.due), true, false)) }
}

/** Due set, or cleared with undefined. */
export const setDue = (due: DueSpec | undefined) => (t: TaskBlock): TaskBlock => ({ ...t, due })
/** Deadline set (an ISO day), or cleared. */
export const setDeadline = (day: string | undefined) => (t: TaskBlock): TaskBlock => ({ ...t, deadline: day })
/** Priority set (High, Medium, Low), or cleared. */
export const setPriority = (p: string | undefined) => (t: TaskBlock): TaskBlock => ({ ...t, priority: p })

/**
 * Putting a task somewhere on the calendar: what a drop onto a day or an hour means.
 *
 * Follows the phone's `spanTo`/`movedTo`: a task that already had a timed due keeps its reminders
 * and is moved, taking the new length when one is given and keeping its old one when not. An
 * all-day due dropped onto an hour becomes timed — putting it at half past two *is* saying it has a
 * time now. A task with no due gets one, with "On time" as the Due sheet would start it. Dropped on
 * a day with no hour, it becomes an all-day due, and any length goes (the file has no all-day span).
 */
export function scheduleTask(
  doc: PageDoc, index: number, when: When, now: Date, device: string, fallbackLength?: number,
): PageDoc {
  return withTaskPatched(doc, index, (t) => ({ ...t, due: scheduledDue(t.due, when, fallbackLength) }), now, device)
}

/**
 * [fallbackLength] is how long a task that had no length is blocked out for when it lands on an
 * hour — the calendar's drop shows an hour-long block, and the task should draw as what was shown.
 */
export function scheduledDue(had: DueSpec | undefined, when: When, fallbackLength?: number): DueSpec {
  const old = dueParts(had)
  const wasTimed = old?.minute !== undefined
  const timed = when.minute !== undefined
  const reminders = had ? remindersFor(remindersOf(had), wasTimed, timed) : timed ? [REMIND_ON_TIME] : []
  // Kept as a Duration is kept on the phone: re-spelt canonically (`PT90M` → `PT1H30M`), as
  // Kotlin's `Duration.toString` does when `movedTo` writes it back.
  const keptLength = timed && wasTimed ? old?.lengthMin : undefined
  const lengthMin = when.lengthMin ?? keptLength ?? (timed ? fallbackLength : undefined)
  const spec = dueSpecOf({ ...when, lengthMin }, reminders)
  return spec
}

// ---- capture ----

/**
 * A typed line as the task the phone would make of it: the capture grammar first (`tomorrow 3pm`,
 * `#home`, `!high`, `@who`), then what is left through the page codec's own token scan, so the file
 * tokens the laptop has always accepted (`due:2026-09-30`) keep working.
 *
 * A typed time gets "On time", exactly as `Repos.applyCaptured` gives it: the same promise as a time
 * picked in the Due sheet. A list named with `~` is not on the line — the caller routes by it.
 */
export function capturedTask(typed: string, opts: CaptureOptions, id: string): { task: TaskBlock; captured: Captured } {
  const captured = parseCapture(typed.trim(), opts)
  const parsed = parseBlock(`- [ ] ${captured.title}`)
  if (parsed.kind !== 'task') throw new Error('capture did not produce a task')
  const task: TaskBlock = { ...parsed, id, raw: undefined }
  if (captured.date !== undefined) {
    task.due = dueSpecOf(
      { day: captured.date, minute: captured.time },
      captured.time !== undefined ? [REMIND_ON_TIME] : [],
    )
  }
  if (captured.priority) task.priority = captured.priority
  if (captured.assignee) task.assignee = captured.assignee
  for (const l of captured.labels) {
    const word = l.replace(/[[\]]/g, '').trim()
    if (word && !task.labels.some((x) => x.toLowerCase() === word.toLowerCase())) task.labels = [...task.labels, word]
  }
  return { task, captured }
}

/** [typed] appended to [doc] as a captured task. */
export function withCapturedTask(
  doc: PageDoc, typed: string, opts: CaptureOptions, now: Date, device: string, id: string = crypto.randomUUID(),
): { doc: PageDoc; id: string; captured: Captured } {
  const { task, captured } = capturedTask(typed, opts, id)
  return { doc: stamp(doc, [...doc.blocks, task], now, device), id, captured }
}

/** Today and now, read where you are — what capture is parsed against. */
export function captureClock(at: Date = new Date()): { today: string; now: number } {
  const p = (n: number) => String(n).padStart(2, '0')
  return {
    today: `${at.getFullYear()}-${p(at.getMonth() + 1)}-${p(at.getDate())}`,
    now: at.getHours() * 60 + at.getMinutes(),
  }
}

export { addDays }
