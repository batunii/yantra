/**
 * What a task's row says under its title — one line, everywhere the laptop lists a task.
 *
 * A port of `ui/format/RowMeta.kt` (and the parts of `ui/format/Dates.kt` it uses). Same inputs,
 * same outputs, same cases in `rowMeta.test.ts` as in `RowMetaTest.kt`: where the two disagree,
 * the Kotlin is right and this is wrong.
 *
 * **The rule** (docs/design-system.md, "Shape means"):
 *
 * - a **round pill** means *tap to change* — never on a row;
 * - a **square chip** means *this needs you* — exactly three things: an overdue date (crimson), a
 *   date that is today (accent), and "You" on a task assigned to you in a **shared** workspace;
 * - **coloured text** is information — the list (its dot in the list's colour, the name in the
 *   secondary ink), any other date, somebody else ("@login"), and tags as words in their label's
 *   soft tint.
 *
 * Dates are ISO local days (`2026-12-20`), which compare correctly as strings; times are minutes
 * since midnight.
 */

/** Personal: the workspace that is yours alone, the one id that is never a shared repository. */
export const PERSONAL_WORKSPACE = ''

export type MetaKind = 'chip' | 'text'
export type MetaRole = 'date' | 'person' | 'list' | 'tag'
/** `plain`: ordinary text, or the neutral "You" chip. `late`: crimson. `today`: the accent. */
export type MetaTone = 'plain' | 'late' | 'today'

/**
 * One fact on the line. `colour` is a stored ARGB value: the list's dot for a list, the label's hue
 * for a tag; absent otherwise.
 */
export interface MetaPart {
  text: string
  role: MetaRole
  kind: MetaKind
  tone: MetaTone
  colour?: number
  /**
   * On a list part read in a view that gathers from several workspaces: the workspace it lives in.
   * Its dot and name then wear the workspace's hue (`WhereMark`), and this names it.
   */
  workspace?: string
}

export interface MetaTag { id: string; name: string; colour?: number }

/** A task's facts, as plain values. Anything unknown is left out. */
export interface RowMetaTask {
  list?: string
  /** The list's colour, a stored ARGB value. */
  listColour?: number
  workspaceId?: string
  due?: string
  /** Minutes since midnight. */
  dueTime?: number
  deadline?: string
  /** The assignee's login, undecorated. */
  assignee?: string
  tags?: MetaTag[]
  done?: boolean
  /** The day it was finished, when known. Said only in history ("Done 21 Dec"), never live. */
  doneOn?: string
}

/** Where the row is being read. */
export interface RowMetaContext {
  today: string
  /** Minutes since midnight. Defaults to the end of the day, so no time today is yet late. */
  now?: number
  /**
   * The day heading the row sits under, or the day a view is about (Today). A date-only due on
   * that day is the heading's to say; one with a time still says its time.
   */
  listedUnder?: string
  /** False on the list's own page: the page is the list. */
  showList?: boolean
  /** False while a clock runs on the task. */
  showDate?: boolean
  /** False where the view is already about one person. */
  showPerson?: boolean
  /** The reader's login in this task's workspace, for "You". */
  me?: string
  /** Tags the view already names (every row here has them), by id. */
  hiddenTagIds?: string[]
  /** A record, not a to-do list: only the list and the tags, and the day it was finished. */
  history?: boolean
  /** The 12/24-hour choice. The laptop has no setting yet, so 24-hour. */
  is24?: boolean
}

const part = (text: string, role: MetaRole, kind: MetaKind = 'text', tone: MetaTone = 'plain', colour?: number): MetaPart =>
  colour === undefined ? { text, role, kind, tone } : { text, role, kind, tone, colour }

/**
 * The line's parts, already in drawing order: **chips first**, then the list, then the remaining
 * text (another date, somebody else), then tags — so when the line runs out of room, tags are what
 * give way. Priority is not here: it is the glyph's frame. A finished task never raises a chip.
 */
export function rowMetaParts(task: RowMetaTask, context: RowMetaContext): MetaPart[] {
  const today = context.today
  const now = context.now ?? 24 * 60
  const showDate = context.showDate ?? true
  const showPerson = context.showPerson ?? true
  const showList = context.showList ?? true
  const history = context.history ?? false
  const is24 = context.is24 ?? true
  const chips: MetaPart[] = []
  const words: MetaPart[] = []

  if (showDate && !history) {
    const day = task.due
    if (day) {
      const time = task.dueTime
      const timed = time !== undefined
      const late = day < today || (day === today && timed && time < now)
      const text = timed && day === today ? clock(time, is24)
        : timed ? `${dayLabel(day, today)} ${clock(time, is24)}`
        : dayLabel(day, today)
      if (task.done) { if (day !== context.listedUnder) words.push(part(text, 'date')) }
      else if (late) chips.push(part(text, 'date', 'chip', 'late'))
      else if (day === today) { if (timed || day !== context.listedUnder) chips.push(part(text, 'date', 'chip', 'today')) }
      else if (day !== context.listedUnder) words.push(part(text, 'date'))
    }
    const dl = task.deadline
    if (dl && (!task.due || dl !== task.due)) {
      const text = `by ${dayLabel(dl, today)}`
      if (task.done) { if (dl !== context.listedUnder) words.push(part(text, 'date')) }
      else if (dl < today) chips.push(part(text, 'date', 'chip', 'late'))
      else if (dl === today) { if (dl !== context.listedUnder) chips.push(part(text, 'date', 'chip', 'today')) }
      else if (dl !== context.listedUnder) words.push(part(text, 'date'))
    }
  }

  // History has one date worth saying, the day it was finished, and as plain words.
  if (history && task.doneOn) words.push(part(`Done ${shortDate(task.doneOn, today)}`, 'date'))

  if (showPerson && !history) {
    const login = task.assignee?.trim()
    if (login) {
      const mine = !!context.me && context.me.toLowerCase() === login.toLowerCase()
      const shared = (task.workspaceId ?? PERSONAL_WORKSPACE) !== PERSONAL_WORKSPACE
      // Yours, where others could have had it: that needs you. In Personal it is always you.
      if (mine && shared && !task.done) chips.push(part('You', 'person', 'chip'))
      else if (!mine) words.push(part(`@${login}`, 'person'))
    }
  }

  const list = showList && task.list?.trim() ? part(task.list, 'list', 'text', 'plain', task.listColour) : null

  const hidden = (context.hiddenTagIds ?? []).map((h) => h.toLowerCase())
  const tags = (task.tags ?? [])
    .filter((t) => !hidden.includes(t.id.toLowerCase()))
    // `#bug`, as RowMeta.kt writes it: a tag reads as a tag in words, not by its colour alone.
    .map((t) => part('#' + t.name.replace(/^#/, ''), 'tag', 'text', 'plain', t.colour))

  return [...chips, ...(list ? [list] : []), ...words, ...tags]
}

/**
 * How many trailing tags to drop so the line fits `available`: 0 when it all fits, else the fewest
 * that make it fit with a "+N" at the end. When even dropping every tag is too wide, every tag goes
 * and the text ellipsises.
 */
export function tagsToDrop(tagCount: number, available: number, lineWidth: (dropped: number) => number): number {
  for (let dropped = 0; dropped <= tagCount; dropped++) if (lineWidth(dropped) <= available) return dropped
  return tagCount
}

/** The line as plain text, for anything that cannot draw: "Today · Errands · home". */
export function rowMetaText(parts: MetaPart[]): string {
  return parts.map((p) => p.text).join(' · ')
}

// ---- Dates.kt, the parts a row uses ----

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

/** `2026-12-20` moved by `n` days. */
export function addDays(day: string, n: number): string {
  const [y, m, d] = day.split('-').map(Number) as [number, number, number]
  const t = new Date(Date.UTC(y, m - 1, d + n))
  return t.toISOString().slice(0, 10)
}

/** The local day of a moment, as ISO. */
export function localDay(at: Date): string {
  const p = (n: number) => String(n).padStart(2, '0')
  return `${at.getFullYear()}-${p(at.getMonth() + 1)}-${p(at.getDate())}`
}

/** "Today", "Tomorrow", "Yesterday" — or null for any other day. */
export function relativeDay(day: string, today: string): string | null {
  if (day === today) return 'Today'
  if (day === addDays(today, 1)) return 'Tomorrow'
  if (day === addDays(today, -1)) return 'Yesterday'
  return null
}

/** "21 Dec", or "21 Dec 2027" when the year is not today's. */
export function shortDate(day: string, today: string): string {
  const [y, m, d] = day.split('-').map(Number) as [number, number, number]
  const base = `${d} ${MONTHS[m - 1]}`
  return day.slice(0, 4) === today.slice(0, 4) ? base : `${base} ${y}`
}

/** A row's date: "Today" / "Tomorrow" / "Yesterday", or `shortDate`. */
export function dayLabel(day: string, today: string): string {
  return relativeDay(day, today) ?? shortDate(day, today)
}

/** "14:00", or "2:00 PM" on a 12-hour clock. */
export function clock(minutes: number, is24 = true): string {
  const h = Math.floor(minutes / 60)
  const m = String(minutes % 60).padStart(2, '0')
  if (is24) return `${String(h).padStart(2, '0')}:${m}`
  return `${h % 12 === 0 ? 12 : h % 12}:${m} ${h < 12 ? 'AM' : 'PM'}`
}
