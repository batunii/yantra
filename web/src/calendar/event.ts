/**
 * Event lines — `@ <when> <title> <tokens…>` — read the way `PageCodec.parseEvent` reads them.
 *
 * The web codec keeps an event line as prose holding its text (byte-safe: prose writes back as
 * written), so the calendar reads the meaning out of that text here. Nothing in this file writes.
 *
 * The when-slot is one whitespace-free word, an ISO-8601 instant-or-interval in local time:
 *
 * | Written | Means |
 * |---|---|
 * | `2026-09-11` | all day, that day |
 * | `2026-09-11/2026-09-13` | all day, the 11th to the 13th **inclusive** |
 * | `2026-09-11T14:00` | a moment |
 * | `2026-09-11T14:00/PT1H` | an hour from then |
 * | `2026-09-11T14:00/2026-09-11T15:30` | until then |
 * | `2026-09-11T14:00[Europe/Dublin]/PT1H` | the same, pinned to a zone |
 *
 * After it, tokens are scanned right to left, and the first word that is not one ends the scan;
 * everything before it is the title. A line whose when will not parse is not an event (null), and
 * stays the prose it is. `conformance/pages/lines.json` pins which lines are which.
 */

/** A local date-time without a zone, as seconds since 1970-01-01T00:00 on the same naive clock. */
export type LocalSeconds = number

export interface EventLine {
  /** `^id`, or empty when the line has none. */
  id: string
  title: string
  /** Local start, as written (zone not applied — the calendar draws the wall clock written). */
  start: LocalSeconds
  /** Exclusive end. An all-day span's inclusive last day is turned into the next midnight here. */
  end: LocalSeconds
  allDay: boolean
  zone?: string
  rrule?: string
  /** `for:` — the task this block is time for: a **sitting**. */
  forTask?: string
  series?: { id: string; original?: LocalSeconds }
  cancelled: boolean
  location?: string
  /** `col:` — a palette colour name. */
  color?: string
  external?: { uid: string; occurrence?: LocalSeconds }
  author?: string
  reminderMin?: number
  priority?: string
  labels: string[]
  attendees: string[]
}

const MARKER = '@ '
const LINK_CLOSE = ']]'
const DAY_SECONDS = 86_400

/** [text] — a block's text, indent already taken off — as an event, or null when it is not one. */
export function parseEvent(text: string): EventLine | null {
  if (!text.startsWith(MARKER)) return null
  const trimmed = kotlinTrim(text.slice(MARKER.length))
  if (trimmed === '') return null
  const space = trimmed.indexOf(' ')
  const whenWord = space < 0 ? trimmed : trimmed.slice(0, space)
  const time = parseWhen(whenWord)
  if (!time) return null

  const words = kotlinTrim(trimmed.slice(whenWord.length)).split(' ').filter((w) => w !== '')
  const out: EventLine = {
    id: '', title: '', start: time.start, end: time.end, allDay: time.allDay,
    cancelled: false, labels: [], attendees: [],
  }
  if (time.zone) out.zone = time.zone

  while (words.length > 0) {
    const w = words[words.length - 1]!
    if (w.includes(LINK_CLOSE)) break
    // The id is the boundary: nothing to its left is a token.
    if (w.startsWith('^') && out.id === '') { out.id = w.slice(1); words.pop(); break }
    let consumed = false
    if (w.startsWith('rrule:')) consumed = set(w, 'rrule:', (v) => { out.rrule = v })
    else if (w.startsWith('for:')) consumed = set(w, 'for:', (v) => { out.forTask = v })
    else if (w.startsWith('series:')) {
      const s = parseSeries(w.slice('series:'.length))
      if (s) { out.series = s; consumed = true }
    } else if (w === 'cancelled') { out.cancelled = true; consumed = true }
    else if (w.startsWith('loc:')) consumed = set(w, 'loc:', (v) => { out.location = decodeValue(v) })
    else if (w.startsWith('col:')) consumed = set(w, 'col:', (v) => { out.color = v })
    else if (w.startsWith('ext:')) {
      const e = parseExternal(w.slice('ext:'.length))
      if (e) { out.external = e; consumed = true }
    } else if (w.startsWith('by:')) consumed = set(w, 'by:', (v) => { out.author = v })
    else if (w.startsWith('remind:')) {
      const n = toIntOrNull(w.slice('remind:'.length))
      if (n !== null) { out.reminderMin = n; consumed = true }
    } else if (w.startsWith('!') && w.length > 1) { out.priority = w.slice(1); consumed = true }
    else if (w.startsWith('@') && w.length > 1) { out.attendees.unshift(w.slice(1)); consumed = true }
    else if (w.startsWith('#') && w.length > 1) { out.labels.unshift(w.slice(1)); consumed = true }
    if (!consumed) break
    words.pop()
  }
  out.title = words.join(' ')
  return out
}

function set(word: string, prefix: string, put: (v: string) => void): boolean {
  const v = word.slice(prefix.length)
  if (v === '') return false
  put(v)
  return true
}

/** `%20` for a space and `%25` for a percent — `PageCodec.decodeValue`. */
function decodeValue(raw: string): string {
  return raw.includes('%') ? raw.replaceAll('%20', ' ').replaceAll('%25', '%') : raw
}

/** Kotlin's `toIntOrNull`: an optional sign, then decimal digits of any script, within 32 bits. */
function toIntOrNull(s: string): number | null {
  if (!/^[+-]?\p{Nd}+$/u.test(s)) return null
  let n = 0
  for (const ch of s.replace(/^[+-]/, '')) n = n * 10 + digitValue(ch)
  if (s.startsWith('-')) n = -n
  return n > 2147483647 || n < -2147483648 ? null : n
}

/** A Unicode decimal digit's value: every script's digits run in blocks of ten from a zero. */
function digitValue(ch: string): number {
  const c = ch.codePointAt(0)!
  for (let z = c; z > c - 10; z--) {
    if (!/\p{Nd}/u.test(String.fromCodePoint(z - 1))) return c - z
  }
  return 0
}

/** `uid` or `uid@<occurrence>`, split on the **last** `@`: a Google UID ends in `@google.com`. */
function parseExternal(token: string): EventLine['external'] | null {
  if (token === '') return null
  const at = token.lastIndexOf('@')
  if (at < 0) return { uid: decodeValue(token) }
  const occurrence = parseLocal(token.slice(at + 1))
  if (occurrence === null) return { uid: decodeValue(token) }   // an @ in the uid
  const uid = token.slice(0, at)
  return uid === '' ? null : { uid: decodeValue(uid), occurrence }
}

function parseSeries(token: string): EventLine['series'] | null {
  if (token === '') return null
  const at = token.indexOf('@')
  if (at < 0) return { id: token }
  const id = token.slice(0, at)
  if (id === '') return null
  const original = parseLocal(token.slice(at + 1))
  return original === null ? null : { id, original }
}

interface When { start: LocalSeconds; end: LocalSeconds; allDay: boolean; zone?: string }

/**
 * The when-slot. All-day spans are inclusive in the text and exclusive here, because the inclusive
 * reading is what a person writing "the 11th to the 13th" means and the exclusive one is what
 * arithmetic wants. The split on `/` happens outside the zone brackets: `Europe/Dublin` has one.
 */
export function parseWhen(token: string): When | null {
  const split = splitZone(token)
  if (!split) return null
  const [head, zone] = split
  const slash = head.indexOf('/')
  const startText = slash < 0 ? head : head.slice(0, slash)
  const tailText = slash < 0 ? null : head.slice(slash + 1)
  const allDay = !startText.includes('T')

  const start = parseLocal(startText)
  if (start === null) return null
  let end: number
  if (tailText === null) end = allDay ? start + DAY_SECONDS : start
  else if (tailText.startsWith('P')) {
    const d = parseDuration(tailText)
    if (d === null) return null
    end = start + d
  } else {
    const parsed = parseLocal(tailText)
    if (parsed === null) return null
    end = allDay ? parsed + DAY_SECONDS : parsed
  }
  if (end < start) return null
  return zone ? { start, end, allDay, zone } : { start, end, allDay }
}

/** Peels a trailing `[Zone/Id]`. Null when the brackets do not close or name no zone. */
function splitZone(token: string): [string, string | undefined] | null {
  const open = token.indexOf('[')
  if (open < 0) return [token, undefined]
  const close = token.indexOf(']', open)
  if (close < 0) return null
  const zone = token.slice(open + 1, close)
  if (!isZoneId(zone)) return null
  return [token.slice(0, open) + token.slice(close + 1), zone]
}

const OFFSET = /^[+-](\d{1,2}|\d{2}:?\d{2}|\d{2}:\d{2}:\d{2}|\d{6})$/

/**
 * What `java.time.ZoneId.of` accepts, near enough for reading: `Z`, an offset, `UTC`/`GMT`/`UT`
 * with or without one, or a region id spelled exactly as the tz database spells it. The bare
 * three-letter abbreviations (`EST`) are refused, as Java refuses them.
 */
function isZoneId(id: string): boolean {
  if (id === 'Z') return true
  if (OFFSET.test(id)) return offsetInRange(id)
  const prefix = /^(UTC|GMT|UT)(.*)$/.exec(id)
  if (prefix) return prefix[2] === '' || (OFFSET.test(prefix[2]!) && offsetInRange(prefix[2]!))
  if (!/^[A-Za-z][A-Za-z0-9~/._+-]+$/.test(id) || !id.includes('/')) return false
  try {
    return new Intl.DateTimeFormat('en', { timeZone: id }).resolvedOptions().timeZone.toLowerCase() === id.toLowerCase()
      && /^[A-Z]/.test(id)
  } catch {
    return false
  }
}

function offsetInRange(o: string): boolean {
  const digits = o.slice(1).replaceAll(':', '')
  const h = Number(digits.length <= 2 ? digits : digits.slice(0, 2))
  return h <= 18
}

const DATE = /^([+-]\d{5,9}|\d{4})-(\d{2})-(\d{2})$/
const TIME = /^(\d{2}):(\d{2})(?::(\d{2})(?:\.(\d{0,9}))?)?$/

/** `2026-09-11` (midnight) or `2026-09-11T14:00[:ss[.fff]]`, as naive local seconds. */
export function parseLocal(s: string): LocalSeconds | null {
  const t = s.indexOf('T')
  const day = parseDate(t < 0 ? s : s.slice(0, t))
  if (day === null) return null
  if (t < 0) return day
  const m = TIME.exec(s.slice(t + 1))
  if (!m) return null
  const h = Number(m[1]), min = Number(m[2]), sec = m[3] ? Number(m[3]) : 0
  if (h > 23 || min > 59 || sec > 59) return null
  const frac = m[4] ? Number('0.' + m[4]) : 0
  return day + h * 3600 + min * 60 + sec + frac
}

function parseDate(s: string): LocalSeconds | null {
  const m = DATE.exec(s)
  if (!m) return null
  const y = Number(m[1]), mo = Number(m[2]), d = Number(m[3])
  if (mo < 1 || mo > 12 || d < 1) return null
  const at = new Date(0)
  at.setUTCFullYear(y, mo - 1, d)
  if (at.getUTCMonth() !== mo - 1 || at.getUTCDate() !== d) return null
  return at.getTime() / 1000
}

const DURATION = /^([-+]?)P(?:([-+]?\d+)D)?(T(?:([-+]?\d+)H)?(?:([-+]?\d+)M)?(?:([-+]?\d+)(?:[.,](\d{0,9}))?S)?)?$/i

/** `java.time.Duration.parse`, in seconds: days, hours, minutes and (fractional) seconds. */
export function parseDuration(s: string): number | null {
  const m = DURATION.exec(s)
  if (!m) return null
  const [, sign, d, t, h, min, sec, frac] = m
  if (d === undefined && t === undefined) return null
  if (t !== undefined && h === undefined && min === undefined && sec === undefined) return null
  let total = Number(d ?? 0) * DAY_SECONDS + Number(h ?? 0) * 3600 + Number(min ?? 0) * 60
  if (sec !== undefined) {
    const whole = Number(sec)
    const part = frac ? Number('0.' + frac) : 0
    total += sec.startsWith('-') ? whole - part : whole + part
  }
  return sign === '-' ? -total : total
}

/** Kotlin's `trim()`: whitespace by `Char.isWhitespace`, which counts the no-break space too. */
function kotlinTrim(s: string): string {
  return s.replace(/^[\s\u00A0\u2007\u202F]+|[\s\u00A0\u2007\u202F]+$/g, '')
}

// ---- the naive local clock ----

/** `2026-09-11` for a local moment. */
export function dayOf(t: LocalSeconds): string {
  return new Date(Math.floor(t / DAY_SECONDS) * DAY_SECONDS * 1000).toISOString().slice(0, 10)
}

/** Minutes past that day's midnight. */
export function minuteOf(t: LocalSeconds): number {
  return Math.floor((t - Math.floor(t / DAY_SECONDS) * DAY_SECONDS) / 60)
}

/** Midnight at the start of [day]. */
export function startOfDay(day: string): LocalSeconds {
  return parseDate(day) ?? 0
}

/** A real instant as the wall clock reads it here, on the naive clock. */
export function localSecondsOf(at: Date): LocalSeconds {
  return Date.UTC(at.getFullYear(), at.getMonth(), at.getDate(), at.getHours(), at.getMinutes(), at.getSeconds()) / 1000
}

/**
 * Whether an event is over at [now] — a list folds a finished meeting under DONE as it does a
 * ticked task (`NodePageScreen`: `event.endUtc <= endedBy`). A repeating one is never over here:
 * its line is the whole series, and the series has more to come.
 */
export function hasEnded(e: EventLine, now: LocalSeconds): boolean {
  return e.rrule === undefined && e.end <= now
}
