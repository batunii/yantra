import { parseEvent } from '../calendar/event'
import type { EventLine, LocalSeconds } from '../calendar/event'
import type { Block, PageDoc } from '../format/pageDoc'

/**
 * Writing event lines — the half of `PageCodec.renderEvent` the calendar needs: a **sitting** made
 * by dropping a task on an hour, and a block moved or stretched on the timeline.
 *
 * The web codec keeps an event line as prose holding its text, so an edit here rewrites that text.
 * It is rewritten the way Kotlin rewrites an edited event (`editEvent` clears `raw`): the whole
 * line rendered canonically, in `renderEvent`'s fixed order. A line nobody touched is never
 * re-rendered — the codec writes it back byte for byte.
 */

const DAY = 86_400

// ---- rendering ----

/** `PageCodec.renderEvent`. */
export function renderEvent(e: EventLine): string {
  let s = '@ ' + renderWhen(e)
  if (e.title !== '') s += ' ' + e.title
  if (e.id !== '') s += ' ^' + e.id
  if (e.rrule !== undefined) s += ' rrule:' + e.rrule
  if (e.forTask !== undefined) s += ' for:' + e.forTask
  if (e.series) {
    s += ' series:' + e.series.id
    if (e.series.original !== undefined && e.series.original !== e.start) s += '@' + renderLocal(e.series.original)
  }
  if (e.cancelled) s += ' cancelled'
  if (e.location !== undefined) s += ' loc:' + encodeValue(e.location)
  if (e.color !== undefined) s += ' col:' + e.color
  if (e.external) {
    s += ' ext:' + encodeValue(e.external.uid)
    if (e.external.occurrence !== undefined) s += '@' + renderLocal(e.external.occurrence)
  }
  if (e.author !== undefined) s += ' by:' + encodeValue(e.author)
  if (e.reminderMin !== undefined) s += ' remind:' + e.reminderMin
  if (e.priority !== undefined) s += ' !' + e.priority
  for (const l of e.labels) s += ' #' + l
  for (const a of e.attendees) s += ' @' + a
  return s
}

/** `renderWhen`: a duration rather than an end, an all-day span's last day inclusive. */
function renderWhen(e: EventLine): string {
  const zone = e.zone ? `[${e.zone}]` : ''
  if (e.allDay) {
    const head = dateOf(e.start)
    const last = dateOf(e.end - DAY)
    return last <= head ? head + zone : `${head}${zone}/${last}`
  }
  const head = renderLocal(e.start) + zone
  if (e.end === e.start) return head
  return `${head}/${durationString(e.end - e.start)}`
}

/** `LocalDateTime.toString` with zero seconds dropped: `2026-09-11T14:00`, `…T14:00:30`, `…T14:00:00.123`. */
export function renderLocal(t: LocalSeconds): string {
  const whole = Math.floor(t)
  const nanos = Math.round((t - whole) * 1e9)
  const day = Math.floor(whole / DAY)
  const rest = whole - day * DAY
  const p = (n: number) => String(n).padStart(2, '0')
  let s = `${dateOf(day * DAY)}T${p(Math.floor(rest / 3600))}:${p(Math.floor((rest % 3600) / 60))}`
  const sec = rest % 60
  if (sec === 0 && nanos === 0) return s
  s += ':' + p(sec)
  if (nanos !== 0) {
    const n = String(nanos).padStart(9, '0')
    s += '.' + (n.endsWith('000000') ? n.slice(0, 3) : n.endsWith('000') ? n.slice(0, 6) : n)
  }
  return s
}

function dateOf(t: LocalSeconds): string {
  const d = new Date(Math.floor(t / DAY) * DAY * 1000)
  const y = d.getUTCFullYear()
  const ys = y > 9999 ? '+' + y : y < 0 ? '-' + String(-y).padStart(4, '0') : String(y).padStart(4, '0')
  return `${ys}-${String(d.getUTCMonth() + 1).padStart(2, '0')}-${String(d.getUTCDate()).padStart(2, '0')}`
}

/** `java.time.Duration.toString` for whole and fractional seconds: `PT1H`, `PT1H30M`, `PT45S`. */
export function durationString(seconds: number): string {
  if (seconds === 0) return 'PT0S'
  const neg = seconds < 0
  const abs = Math.abs(seconds)
  const h = Math.floor(abs / 3600)
  const m = Math.floor((abs % 3600) / 60)
  const sec = abs - h * 3600 - m * 60
  const sign = neg ? '-' : ''
  let s = 'PT'
  if (h) s += sign + h + 'H'
  if (m) s += sign + m + 'M'
  if (sec) s += sign + (Number.isInteger(sec) ? String(sec) : String(Number(sec.toFixed(9)))) + 'S'
  return s
}

function encodeValue(raw: string): string {
  return raw.includes(' ') || raw.includes('%') ? raw.replace(/%/g, '%25').replace(/ /g, '%20') : raw
}

// ---- writes ----

const stamp = (doc: PageDoc, blocks: Block[], now: Date, device: string): PageDoc =>
  ({ ...doc, blocks, modifiedAt: now.toISOString(), device })

/** A sitting's line: `@ <start>/<length> ^<id> for:<task> remind:0` — `createSitting`. */
export function sittingLine(id: string, taskId: string, start: LocalSeconds, lengthMin: number): string {
  return renderEvent({
    id, title: '', start, end: start + lengthMin * 60, allDay: false,
    forTask: taskId,
    // At the time, not before it: a sitting is not an appointment you travel to.
    reminderMin: 0,
    cancelled: false, labels: [], attendees: [],
  })
}

/**
 * [line] added to [doc] as an event block, straight after the task line [afterTaskId] when the page
 * holds it and at the end otherwise — `WorkspaceWriter.addEvent`. Flush left, as Android writes it.
 */
export function withEventAdded(doc: PageDoc, line: string, afterTaskId: string | undefined, now: Date, device: string): PageDoc {
  const block: Block = { kind: 'prose', text: line, indent: 0 }
  const at = afterTaskId ? doc.blocks.findIndex((b) => b.kind === 'task' && b.id === afterTaskId) : -1
  const blocks = [...doc.blocks]
  if (at >= 0) blocks.splice(at + 1, 0, block)
  else blocks.push(block)
  return stamp(doc, blocks, now, device)
}

/** Where an event line is now: [index] if it is still that event, else the line carrying [id]. */
export function eventIndex(doc: PageDoc, index: number, id: string): number {
  const ok = (b: Block | undefined) => {
    if (b?.kind !== 'prose') return false
    const e = parseEvent(b.text)
    return !!e && (id === '' || e.id === id)
  }
  if (ok(doc.blocks[index])) return index
  if (id === '') return -1
  return doc.blocks.findIndex((b) => b.kind === 'prose' && parseEvent(b.text)?.id === id)
}

/**
 * The event at [index] with its start moved by [startBy] seconds and its end by [endBy] — a block
 * dragged (both the same: the length is kept) or stretched from its foot (the end alone). `spanTo`.
 * An end is never let fall before the start.
 */
export function withEventShifted(
  doc: PageDoc, index: number, id: string, startBy: number, endBy: number, now: Date, device: string,
): PageDoc {
  const i = eventIndex(doc, index, id)
  if (i < 0) return doc
  const b = doc.blocks[i]!
  if (b.kind !== 'prose') return doc
  const e = parseEvent(b.text)
  if (!e || e.allDay || (startBy === 0 && endBy === 0)) return doc
  const start = e.start + startBy
  const moved: EventLine = { ...e, start, end: Math.max(e.end + endBy, start) }
  const blocks = [...doc.blocks]
  blocks[i] = { kind: 'prose', text: renderEvent(moved), indent: b.indent }
  return stamp(doc, blocks, now, device)
}

/**
 * The event at [index] taken off its page — a sitting's "Remove time", an event's "Delete"
 * (`removeBlock`). Only that line goes: every other line, and the task a sitting was for, is
 * written back as it was. A line that is no longer that event (the file moved on) is left alone.
 */
export function withEventRemoved(doc: PageDoc, index: number, id: string, now: Date, device: string): PageDoc {
  const i = eventIndex(doc, index, id)
  if (i < 0) return doc
  const blocks = [...doc.blocks]
  blocks.splice(i, 1)
  return stamp(doc, blocks, now, device)
}
