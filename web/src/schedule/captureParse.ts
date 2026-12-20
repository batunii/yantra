/**
 * Reading dates, times, labels and priority out of ordinary typing — `CaptureParse.kt`, ported.
 *
 * "buy milk tomorrow 6pm #home !high" is one line and four decisions. The grammar is fixed and
 * deterministic: it either matches or it does not, it cannot invent a date, and when it does nothing
 * the text is simply the title.
 *
 * The phone's two rules hold here too. **Nothing is consumed silently**: every match comes back with
 * where it was, so the field can tint it while it is still on screen. **A token is never the whole
 * title**: "Today" typed alone is a task called Today, not an empty task due today.
 *
 * Positions are UTF-16 offsets, as Kotlin's are, and a span's `end` is exclusive — the conformance
 * fixtures write them as `date:9-14`.
 *
 * Where this disagrees with `CaptureParse.kt`, this is wrong; `conformance/capture/cases.json` is
 * what decides.
 */

export type CaptureKind = 'date' | 'time' | 'label' | 'priority' | 'list' | 'assignee' | 'link'

export interface CaptureSpan { start: number; end: number; kind: CaptureKind }

export interface Captured {
  title: string
  /** ISO local date, `2026-09-10`. */
  date?: string
  /** Minutes after midnight. */
  time?: number
  labels: string[]
  /** Canonical: High, Medium or Low. */
  priority?: string
  /** A login from `people`, as spelled there. */
  assignee?: string
  /** A list this line names. A routing instruction, never written to the line. */
  list?: string
  /** True when [list] is not one of the `lists` given. */
  listIsNew: boolean
  spans: CaptureSpan[]
}

export interface CaptureOptions {
  /** Today, as an ISO local date. */
  today: string
  /** Minutes after midnight now: a time with no day means the next time it is that o'clock. */
  now: number
  lists?: string[]
  people?: string[]
  /** Typed name, lowercased, to node id — turns `[[Call Bob]]` into a real link. */
  links?: Record<string, string>
  /**
   * Whether `~ Name` may name a list that does not exist yet. The phone makes one; a caller that
   * cannot (the laptop does not create lists) passes false, and the words stay in the title rather
   * than vanishing into a list nobody will make.
   */
  newLists?: boolean
}

export function hasAnything(c: Captured): boolean {
  return c.date !== undefined || c.time !== undefined || c.labels.length > 0 || c.priority !== undefined ||
    c.list !== undefined || c.assignee !== undefined || c.spans.some((s) => s.kind === 'link')
}

export const LIST_MARK = '~'

const PRIORITIES = ['High', 'Medium', 'Low']
const LABEL = /(?<=^|\s)#([\p{L}\p{N}_-]{1,40})/gu
const PRIORITY = /(?<=^|\s)!(\p{L}{1,10})/giu
/** `6pm`, `6:30pm`, `18:30`, `9 am`. Bare `18` is not a time — it is far more often a number. */
const TIME = /(?<=^|\s)(\d{1,2})(?::(\d{2}))?\s?(am|pm)(?=$|\s)|(?<=^|\s)(\d{1,2}):(\d{2})(?=$|\s)/gi
const ISO_DATE = /(?<=^|\s)(\d{4})-(\d{2})-(\d{2})(?=$|\s)/g
/** `26/8`, `26/08/2026`, `26.8`. Day first. */
const NUMERIC_DATE = /(?<=^|\s)(\d{1,2})[/.](\d{1,2})(?:[/.](\d{2,4}))?(?=$|\s)/g
const DAY_MONTH = /(?<=^|\s)(\d{1,2})(?:st|nd|rd|th)?\s+([a-z]{3,9})(?=$|\s)/gi
const MONTH_DAY = /(?<=^|\s)([a-z]{3,9})\s+(\d{1,2})(?:st|nd|rd|th)?(?=$|\s)/gi
const NEXT_WEEKDAY = /(?<=^|\s)next\s+([a-z]{3,9})(?=$|\s)/gi
const WEEKDAY = /(?<=^|\s)([a-z]{3,9})(?=$|\s)/gi
const ASSIGNEE = /(?<=^|\s)@([A-Za-z0-9][A-Za-z0-9-]{0,38})(?=$|\s)/g
const LINK_DRAFT = /\[\[([^[\]|\n]+)]]/g

const MONTHS = ['january', 'february', 'march', 'april', 'may', 'june',
  'july', 'august', 'september', 'october', 'november', 'december']
/** Monday first, as `DayOfWeek.entries`. */
const WEEKDAYS = ['monday', 'tuesday', 'wednesday', 'thursday', 'friday', 'saturday', 'sunday']

const isSpace = (ch: string | undefined) => ch !== undefined && /\s/.test(ch)

/** The names inside every unresolved `[[…]]` on this line. */
export function linkNames(input: string): string[] {
  const out: string[] = []
  for (const m of input.matchAll(LINK_DRAFT)) {
    const n = m[1]!.trim()
    if (n && !out.includes(n)) out.push(n)
  }
  return out
}

export function parseCapture(input: string, opts: CaptureOptions): Captured {
  const { today, now } = opts
  const lists = opts.lists ?? []
  const people = opts.people ?? []
  const links = opts.links ?? {}
  const spans: CaptureSpan[] = []
  const rewrites = new Map<number, string>()
  let date: string | undefined
  let time: number | undefined
  let priority: string | undefined
  let assignee: string | undefined
  const labels: string[] = []

  // Links first: a resolved one puts brackets and an id into the title.
  for (const m of input.matchAll(LINK_DRAFT)) {
    const id = links[m[1]!.trim().toLowerCase()]
    if (id === undefined) continue
    spans.push({ start: m.index!, end: m.index! + m[0].length, kind: 'link' })
    rewrites.set(m.index!, encodeLink(m[1]!.trim(), id))
  }

  for (const m of input.matchAll(ASSIGNEE)) {
    if (assignee !== undefined) break
    const login = people.find((p) => p.toLowerCase() === m[1]!.toLowerCase())
    if (login === undefined) continue
    assignee = login
    spans.push({ start: m.index!, end: m.index! + m[0].length, kind: 'assignee' })
  }

  let list: string | undefined
  let listIsNew = false
  const known = matchKnownList(input, lists)
  if (known) {
    list = known.name
    spans.push({ start: known.start, end: known.end, kind: 'list' })
  }

  for (const m of input.matchAll(LABEL)) {
    labels.push(m[1]!)
    spans.push({ start: m.index!, end: m.index! + m[0].length, kind: 'label' })
  }

  const p = firstMeaning(PRIORITY, input, () => true, (m) =>
    PRIORITIES.find((x) => x.toLowerCase() === m[1]!.toLowerCase()) ?? shorthandPriority(m[1]!))
  if (p) {
    priority = p.value
    spans.push({ ...p.range, kind: 'priority' })
  }

  const t = firstMeaning(TIME, input, () => true, parseTime)
  if (t) {
    time = t.value
    spans.push({ ...t.range, kind: 'time' })
  }

  const d = findDate(input, today, spans)
  if (d) {
    date = d.value
    spans.push({ ...d.range, kind: 'date' })
  }

  // A time with no day means the next time it is that o'clock.
  if (date === undefined && time !== undefined) date = time > now ? today : addDays(today, 1)

  // Only now, once the other tokens have claimed their characters: `~ Errands tomorrow` keeps
  // its date a date.
  if (list === undefined && opts.newLists !== false) {
    const fresh = newListAt(input, spans)
    if (fresh) {
      list = fresh.name
      listIsNew = true
      spans.push({ start: fresh.start, end: fresh.end, kind: 'list' })
    }
  }

  const title = strip(input, spans, rewrites)
  // Everything was a modifier and nothing was a task. Then it was never a modifier.
  if (title.trim() === '') return { title: input.trim(), labels: [], listIsNew: false, spans: [] }

  const out: Captured = { title, labels, listIsNew, spans: [...spans].sort((a, b) => a.start - b.start) }
  if (date !== undefined) out.date = date
  if (time !== undefined) out.time = time
  if (priority !== undefined) out.priority = priority
  if (assignee !== undefined) out.assignee = assignee
  if (list !== undefined) out.list = list
  return out
}

function encodeLink(label: string, id: string): string {
  const safe = label.replace(/[[\]|\n]/g, ' ').replace(/\s+/g, ' ').trim()
  return `[[${safe || 'Untitled'}|^${id}]]`
}

/** Spacing and case thrown away: "Work trips", "work trips" and "worktrips" are one list. */
function normalise(name: string): string {
  return name.toLowerCase().replace(/\s/g, '')
}

/** Every list mark at the start of the line or after a space, with the first non-space after it. */
function* eachMark(input: string): Generator<{ mark: number; from: number }> {
  let at = 0
  for (;;) {
    const mark = input.indexOf(LIST_MARK, at)
    if (mark < 0) return
    at = mark + 1
    if (mark > 0 && !isSpace(input[mark - 1])) continue
    let from = mark + 1
    while (from < input.length && isSpace(input[from])) from++
    if (from < input.length) yield { mark, from }
  }
}

/** The longest known list this line names, mark included. */
function matchKnownList(input: string, lists: string[]): { name: string; start: number; end: number } | null {
  const known = lists.filter((l) => l.trim() !== '').map((l) => ({ name: l, norm: normalise(l) }))
    // Stable, like Kotlin's sortedByDescending.
    .map((k, i) => ({ ...k, i })).sort((a, b) => b.norm.length - a.norm.length || a.i - b.i)
  if (known.length === 0) return null
  for (const { mark, from } of eachMark(input)) {
    for (const { name, norm } of known) {
      const end = matchFrom(input, from, norm)
      if (end !== null) {
        const closed = end < input.length && input[end] === LIST_MARK
        return { name, start: mark, end: closed ? end + 1 : end }
      }
    }
  }
  return null
}

function matchFrom(input: string, from: number, norm: string): number | null {
  let p = from
  let k = 0
  while (p < input.length && k < norm.length) {
    const ch = input[p]!
    if (isSpace(ch)) { p++; continue }
    if (ch.toLowerCase() !== norm[k]) return null
    p++; k++
  }
  if (k !== norm.length) return null
  return p === input.length || isSpace(input[p]) || input[p] === LIST_MARK ? p : null
}

/** A list this workspace does not have yet: the mark, and everything after it nothing else claimed. */
function newListAt(input: string, claimed: CaptureSpan[]): { name: string; start: number; end: number } | null {
  for (const { mark, from } of eachMark(input)) {
    let end = input.length
    for (const r of claimed) if (r.start >= from && r.start < end) end = r.start
    const c = input.indexOf(LIST_MARK, from)
    const close = c >= from && c < end ? c : null
    const name = input.substring(from, close ?? end).trimEnd()
    if (name === '' || !/\p{L}/u.test(name[0]!)) continue
    const last = close !== null ? close : from + name.length - 1
    return { name, start: mark, end: last + 1 }
  }
  return null
}

/** The `~…` being typed, for offering lists: the span to replace and the partial name. */
export function listDraft(input: string): { start: number; end: number; typed: string } | null {
  let found: { start: number; end: number; typed: string } | null = null
  let at = 0
  for (;;) {
    const mark = input.indexOf(LIST_MARK, at)
    if (mark < 0) return found
    at = mark + 1
    if (mark > 0 && !isSpace(input[mark - 1])) continue
    const rest = input.substring(mark + 1)
    found = rest.includes(LIST_MARK) ? null : { start: mark, end: input.length, typed: rest.trimStart() }
  }
}

function shorthandPriority(word: string): string | undefined {
  switch (word.toLowerCase()) {
    case 'h': case 'hi': case 'urgent': return 'High'
    case 'm': case 'med': return 'Medium'
    case 'l': case 'lo': return 'Low'
    default: return undefined
  }
}

function parseTime(m: RegExpMatchArray): number | undefined {
  if (m[3] !== undefined) {
    // 12-hour. 12am is midnight and 12pm is noon, which the obvious arithmetic gets wrong.
    const raw = Number(m[1])
    if (raw < 1 || raw > 12) return undefined
    const hour = m[3].toLowerCase() === 'am' ? (raw === 12 ? 0 : raw) : (raw === 12 ? 12 : raw + 12)
    const min = m[2] === undefined ? 0 : Number(m[2])
    return min > 59 ? undefined : hour * 60 + min
  }
  const h = Number(m[4])
  const min = Number(m[5])
  return h > 23 || min > 59 ? undefined : h * 60 + min
}

/**
 * Every match, not merely the first, until one of them means something: "buy 6 eggs 1 sept"
 * offers "6 eggs" first, which is not a date, and must not stop the real one being seen.
 */
function firstMeaning<T>(
  re: RegExp,
  input: string,
  free: (r: { start: number; end: number }) => boolean,
  read: (m: RegExpMatchArray) => T | undefined,
): { value: T; range: { start: number; end: number } } | null {
  for (const m of input.matchAll(re)) {
    const range = { start: m.index!, end: m.index! + m[0].length }
    if (!free(range)) continue
    const value = read(m)
    if (value !== undefined) return { value, range }
  }
  return null
}

function findDate(input: string, today: string, taken: CaptureSpan[]) {
  const free = (r: { start: number; end: number }) => taken.every((t) => !(t.start < r.end && r.start < t.end))
  const [ty] = today.split('-').map(Number) as [number]

  // Most specific first: an explicit date beats a weekday beats "tomorrow".
  return firstMeaning(ISO_DATE, input, free, (m) => isoOf(Number(m[1]), Number(m[2]), Number(m[3])))
    ?? firstMeaning(NUMERIC_DATE, input, free, (m) => {
      const yy = m[3] === undefined ? undefined : Number(m[3])
      const year = yy === undefined ? undefined : yy < 100 ? 2000 + yy : yy
      const d = isoOf(year ?? ty, Number(m[2]), Number(m[1]))
      if (d === undefined) return undefined
      // No year written means the next time this date comes round.
      return year === undefined && d < today ? nextYear(d) : d
    })
    ?? firstMeaning(DAY_MONTH, input, free, (m) => {
      const month = monthOf(m[2]!)
      if (month === undefined) return undefined
      const d = isoOf(ty, month, Number(m[1]))
      return d === undefined ? undefined : d < today ? nextYear(d) : d
    })
    ?? firstMeaning(MONTH_DAY, input, free, (m) => {
      const month = monthOf(m[1]!)
      if (month === undefined) return undefined
      const d = isoOf(ty, month, Number(m[2]))
      return d === undefined ? undefined : d < today ? nextYear(d) : d
    })
    ?? firstMeaning(NEXT_WEEKDAY, input, free, (m) => {
      // "next monday" is the one after this coming one.
      const w = weekdayOf(m[1]!)
      return w === undefined ? undefined : addDays(nextOccurrence(today, w), 7)
    })
    ?? firstMeaning(WEEKDAY, input, free, (m) => {
      switch (m[1]!.toLowerCase()) {
        case 'today': case 'tonight': return today
        case 'tomorrow': case 'tmrw': return addDays(today, 1)
      }
      const w = weekdayOf(m[1]!)
      return w === undefined ? undefined : nextOccurrence(today, w)
    })
}

function monthOf(word: string): number | undefined {
  const w = word.toLowerCase()
  const i = MONTHS.findIndex((m) => m === w || (w.length >= 3 && m.startsWith(w)))
  return i >= 0 ? i + 1 : undefined
}

/** 0 = Monday … 6 = Sunday. */
function weekdayOf(word: string): number | undefined {
  const w = word.toLowerCase()
  const i = WEEKDAYS.findIndex((d) => d === w || (w.length >= 3 && d.startsWith(w)))
  return i >= 0 ? i : undefined
}

/** The next time it is that day, never today — "monday" on a Monday means the one coming. */
function nextOccurrence(today: string, weekday: number): string {
  let d = addDays(today, 1)
  while (weekdayIndex(d) !== weekday) d = addDays(d, 1)
  return d
}

/** 0 = Monday … 6 = Sunday. */
export function weekdayIndex(day: string): number {
  const [y, m, d] = day.split('-').map(Number) as [number, number, number]
  return (new Date(Date.UTC(y, m - 1, d)).getUTCDay() + 6) % 7
}

/** A real calendar day as ISO, or undefined (`LocalDate.of` throwing). */
export function isoOf(y: number, m: number, d: number): string | undefined {
  if (!Number.isInteger(y) || !Number.isInteger(m) || !Number.isInteger(d)) return undefined
  if (m < 1 || m > 12 || d < 1 || d > 31 || y < 1 || y > 9999) return undefined
  const t = new Date(Date.UTC(2000, m - 1, d))
  t.setUTCFullYear(y)
  if (t.getUTCFullYear() !== y || t.getUTCMonth() !== m - 1 || t.getUTCDate() !== d) return undefined
  return `${String(y).padStart(4, '0')}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`
}

/** `plusYears(1)`: 29 Feb becomes 28 Feb. */
function nextYear(day: string): string {
  const [y, m, d] = day.split('-').map(Number) as [number, number, number]
  return isoOf(y + 1, m, d) ?? isoOf(y + 1, m, d - 1)!
}

export function addDays(day: string, n: number): string {
  const [y, m, d] = day.split('-').map(Number) as [number, number, number]
  return new Date(Date.UTC(y, m - 1, d + n)).toISOString().slice(0, 10)
}

/** The input with every recognised run removed — or, for a link, replaced — and whitespace tidied. */
function strip(input: string, spans: CaptureSpan[], rewrites: Map<number, string>): string {
  if (spans.length === 0) return input.trim()
  let s = input
  for (const span of [...spans].sort((a, b) => b.start - a.start)) {
    const put = span.kind === 'link' ? rewrites.get(span.start) ?? '' : ''
    s = s.slice(0, span.start) + put + s.slice(span.end)
  }
  return s.replace(/\s+/g, ' ').trim()
}
