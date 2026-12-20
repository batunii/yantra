import { OUTCOME } from './log'
import type { FocusSession } from './log'
import { isMine } from './lock'

/**
 * The phone's Stats screen, as numbers — `StatsViewModel.build`, rule for rule, over the same focus
 * log (`focus/*.log`, read by `log.ts`).
 *
 * One pass over the sessions, cut several ways that add up to each other: a task's time is inside
 * its list's, a list's inside its workspace's, because each session is given to exactly one of each.
 * Everything but People is **yours**; People is cut from everybody's sessions in the window, you
 * among them as "You", because "who gave time to this" has no answer inside your own log.
 */

export interface DayStat { date: string; completed: number; totalSecs: number }

/** One row of a breakdown: a task, a list, a workspace or a person, with what was given to it. */
export interface GroupStat {
  key: string
  title: string
  sessions: number
  totalSecs: number
  /** Where the task stands — meaningless for a sum, which draws no glyph. */
  done: boolean
  inProgress: boolean
  /** How many different tasks the time went to. */
  tasks: number
  /** Where the row lives, said under it: a task's list, a list's workspace. */
  where: string | null
  /** The workspace [where] is in, when the row spans only one. */
  workspaceId: string | null
}

export type Cut = 'tasks' | 'lists' | 'workspaces' | 'people'
/** The word you press for each cut. */
export const CUT_LABEL: Record<Cut, string> = { tasks: 'Tasks', lists: 'Lists', workspaces: 'Workspaces', people: 'People' }
export const CUTS: Cut[] = ['tasks', 'lists', 'workspaces', 'people']

export type Span = 'week' | 'all'
export const SPAN_LABEL: Record<Span, string> = { week: 'This week', all: 'All time' }
export const SPANS: Span[] = ['week', 'all']

export interface Breakdown {
  tasks: GroupStat[]
  lists: GroupStat[]
  workspaces: GroupStat[]
  people: GroupStat[]
  /** The tasks inside one list, workspace or person, by that row's key. */
  tasksInList: Map<string, GroupStat[]>
  tasksInWorkspace: Map<string, GroupStat[]>
  tasksByPerson: Map<string, GroupStat[]>
  /** Your time in the window, all of it — not the sum of the rows, which stop at eight. */
  secs: number
  count: number
  /** How many different tasks that time went to. */
  taskCount: number
}

export interface Stats {
  todaySecs: number
  todayCount: number
  weekSecs: number
  weekCount: number
  /** The last seven days, oldest first, today last. */
  days: DayStat[]
  week: Breakdown
  all: Breakdown
  /** Whether anybody but you has a session — the People cut is offered only then. */
  others: boolean
}

export const isEmpty = (b: Breakdown) => b.count === 0
export const breakdownOf = (s: Stats, span: Span) => (span === 'week' ? s.week : s.all)

export function rowsOf(b: Breakdown, cut: Cut): GroupStat[] {
  return cut === 'tasks' ? b.tasks : cut === 'lists' ? b.lists : cut === 'workspaces' ? b.workspaces : b.people
}

/** The tasks behind one row of [cut]; empty where that row is not something you can open. */
export function inside(b: Breakdown, cut: Cut, key: string): GroupStat[] {
  if (cut === 'lists') return b.tasksInList.get(key) ?? []
  if (cut === 'workspaces') return b.tasksInWorkspace.get(key) ?? []
  if (cut === 'people') return b.tasksByPerson.get(key) ?? []
  return []
}

/** `FocusSessionEntity.counts`: ended, and not a mis-tap. Interruptions still count. */
export function counts(s: FocusSession): boolean {
  return s.actualSecs !== null && s.outcome !== OUTCOME.DISCARDED
}

/** What a session's task is, as far as the open workspaces can say. */
export interface TaskFacts {
  title: string
  done: boolean
  inProgress: boolean
  /** The nearest list above the task: its id and name. */
  list: { id: string; title: string } | null
}

export interface StatsInput {
  /** Every open workspace's sessions, by workspace key. */
  spaces: Array<{ key: string; name: string; sessions: FocusSession[] }>
  me: string | undefined
  now: Date
  /** A task's facts; null when its workspace is not loaded or it no longer exists. */
  task: (ws: string, nodeId: string) => TaskFacts | null
}

/** A local calendar day, `YYYY-MM-DD`. */
export function dayKey(ms: number | Date): string {
  const d = new Date(ms)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

function minusDays(day: string, n: number): string {
  const [y, m, d] = day.split('-').map(Number) as [number, number, number]
  return dayKey(new Date(y, m - 1, d - n))
}

/** A session with the workspace it was read from. */
type Row = FocusSession & { ws: string }

const secsOf = (rows: Row[]) => rows.reduce((n, s) => n + (s.actualSecs ?? 0), 0)

export function buildStats(input: StatsInput): Stats {
  const today = dayKey(input.now)
  const all: Row[] = input.spaces.flatMap((sp) => sp.sessions.map((s) => ({ ...s, ws: sp.key })))
  const everyone = all.filter(counts)
  const mine = new Map(everyone.map((s) => [s, isMine(s, input.me)]))
  const counted = everyone.filter((s) => mine.get(s))
  const dayOf = new Map(all.map((s) => [s, dayKey(s.startedMs)]))
  const todaySessions = counted.filter((s) => dayOf.get(s) === today)
  const weekStart = minusDays(today, 6)

  const days: DayStat[] = [0, 1, 2, 3, 4, 5, 6].map((offset) => {
    const date = minusDays(today, 6 - offset)
    const on = counted.filter((s) => dayOf.get(s) === date)
    return { date, completed: on.length, totalSecs: secsOf(on) }
  })
  const weekCounted = counted.filter((s) => dayOf.get(s)! >= weekStart)
  const everyoneWeek = everyone.filter((s) => dayOf.get(s)! >= weekStart)

  // Every distinct task, resolved once.
  const facts = new Map<string, TaskFacts | null>()
  const factsOf = (s: Row) => {
    const k = s.ws + '\u0000' + s.nodeId
    if (!facts.has(k)) facts.set(k, input.task(s.ws, s.nodeId))
    return facts.get(k)!
  }
  const taskOf = (s: Row): [string, string] => [s.nodeId, plainTitle(factsOf(s)?.title ?? '') || 'Untitled task']
  const listOf = (s: Row): [string, string] | null => {
    const l = factsOf(s)?.list
    return l ? [l.id, plainTitle(l.title) || 'Untitled list'] : null
  }
  const state = (s: Row): [boolean, boolean] => [factsOf(s)?.done ?? false, factsOf(s)?.inProgress ?? false]

  const wsNames = new Map(input.spaces.map((sp) => [sp.key, sp.name]))
  // Said under a row only while more than one is open: a place that is always the same place is
  // not worth a word.
  const shownWs = input.spaces.length >= 2 ? wsNames : new Map<string, string>()

  const taskWhere = (rows: Row[]) => {
    const s = rows[0]
    return s ? listOf(s)?.[1] ?? shownWs.get(s.ws) ?? null : null
  }
  const listWhere = (rows: Row[]) => {
    const s = rows[0]
    return s ? shownWs.get(s.ws) ?? null : null
  }
  const tasksIn = (rows: Row[]) => rollup(rows, taskOf, taskWhere, state)
  const personOf = (s: Row): [string, string] => (mine.get(s) || s.by === null ? ['', 'You'] : [s.by.toLowerCase(), `@${s.by}`])

  const cuts = (rows: Row[], allRows: Row[]): Breakdown => ({
    tasks: tasksIn(rows),
    lists: rollup(rows, listOf, listWhere),
    workspaces: rollup(rows, (s) => [s.ws, wsNames.get(s.ws) ?? 'Workspace']),
    tasksInList: mapGroups(groupBy(rows.filter((s) => listOf(s) !== null), (s) => listOf(s)![0]), tasksIn),
    tasksInWorkspace: mapGroups(groupBy(rows, (s) => s.ws), tasksIn),
    people: rollup(allRows, personOf),
    tasksByPerson: mapGroups(groupBy(allRows, (s) => personOf(s)[0]), tasksIn),
    secs: secsOf(rows),
    count: rows.length,
    taskCount: new Set(rows.map((s) => s.nodeId)).size,
  })

  return {
    todaySecs: secsOf(todaySessions),
    todayCount: todaySessions.length,
    weekSecs: secsOf(weekCounted),
    weekCount: weekCounted.length,
    days,
    week: cuts(weekCounted, everyoneWeek),
    all: cuts(counted, everyone),
    others: everyone.some((s) => !mine.get(s)),
  }
}

/**
 * Sessions grouped by what [key] names them, ranked by time given (not by count: an open stopwatch
 * made counts meaningless), eight at most. A null key drops the row rather than inventing a bucket.
 */
function rollup(
  rows: Row[],
  key: (s: Row) => [string, string] | null,
  where: (rows: Row[]) => string | null = () => null,
  state?: (s: Row) => [boolean, boolean],
): GroupStat[] {
  const groups = new Map<string, { title: string; rows: Row[] }>()
  for (const s of rows) {
    const k = key(s)
    if (!k) continue
    // Grouped by key *and* name, as Kotlin groups by the pair.
    const id = k[0] + '\u0000' + k[1]
    const g = groups.get(id)
    if (g) g.rows.push(s)
    else groups.set(id, { title: k[1], rows: [s] })
  }
  const out = [...groups.entries()].map(([id, g]): GroupStat => {
    const [done, inProgress] = state ? state(g.rows[0]!) : [false, false]
    const wss = [...new Set(g.rows.map((s) => s.ws))]
    return {
      key: id.slice(0, id.indexOf('\u0000')),
      title: g.title,
      sessions: g.rows.length,
      totalSecs: secsOf(g.rows),
      done,
      inProgress,
      tasks: new Set(g.rows.map((s) => s.nodeId)).size,
      where: where(g.rows),
      workspaceId: wss.length === 1 ? wss[0]! : null,
    }
  })
  // A stable sort, as Kotlin's sortedByDescending is: ties keep the order they were first seen.
  return out.sort((a, b) => b.totalSecs - a.totalSecs).slice(0, 8)
}

function groupBy<T>(items: T[], key: (t: T) => string): Map<string, T[]> {
  const m = new Map<string, T[]>()
  for (const t of items) {
    const k = key(t)
    const g = m.get(k)
    if (g) g.push(t)
    else m.set(k, [t])
  }
  return m
}

function mapGroups<T, U>(m: Map<string, T[]>, f: (rows: T[]) => U): Map<string, U> {
  return new Map([...m].map(([k, v]) => [k, f(v)]))
}

/** `Links.plain` for a title: a link reads as its label. */
function plainTitle(text: string): string {
  return text.replace(/\[\[([^[\]|\n]*)\|\^([^[\]|\s]+)]]/g, '$1')
}

// ---- words (Durations, StatsScreen) ----

/** `Durations.short`: 90 → "1h 30m", 120 → "2h", 5 → "5m". */
export function shortDuration(minutes: number): string {
  const h = Math.floor(minutes / 60), m = Math.floor(minutes % 60)
  return h === 0 ? `${m}m` : m === 0 ? `${h}h` : `${h}h ${m}m`
}

/** `Durations.ofSeconds`: under a minute it says the seconds ("42s"). */
export function ofSeconds(secs: number): string {
  return secs < 60 ? `${Math.max(0, secs)}s` : shortDuration(Math.floor(secs / 60))
}

/** `Durations.spoken`: 90 → "1 hour 30 minutes". */
export function spoken(minutes: number): string {
  const h = Math.floor(minutes / 60), m = minutes % 60
  const unit = (n: number, one: string) => (n === 1 ? `1 ${one}` : `${n} ${one}s`)
  return h === 0 ? unit(m, 'minute') : m === 0 ? unit(h, 'hour') : `${unit(h, 'hour')} ${unit(m, 'minute')}`
}

export const plural = (n: number, one: string) => `${n} ${one}${n === 1 ? '' : 's'}`

/** The headline's figure: "0m" under a minute; past a hundred hours the minutes go. */
export function figure(secs: number): string {
  if (secs < 60) return '0m'
  if (secs >= 100 * 3600) return `${Math.floor(secs / 3600)}h`
  return shortDuration(Math.floor(secs / 60))
}

/** The figure as a screen reader says it. */
export function figureSpoken(secs: number, span: Span): string {
  const words = secs >= 100 * 3600 ? spoken(Math.floor(secs / 3600) * 60) : spoken(Math.floor(secs / 60))
  return `${words} of focus ${span === 'week' ? 'this week' : 'in all'}`
}

/** Days in the last seven with anything on them. */
export const activeDays = (s: Stats) => s.days.filter((d) => d.completed > 0).length

/** `WeekReview.strataDayCounts`: one trikona per active day, today's rings after the last. */
export function strataDayCounts(s: Stats): number[] {
  const n = activeDays(s)
  return n === 0 ? [] : [...Array<number>(n - 1).fill(0), s.todayCount]
}

/** The lines under the headline (`HeroWords`). */
export function heroLines(s: Stats, span: Span): string[] {
  const b = breakdownOf(s, span)
  const days = activeDays(s)
  const lines: string[] = []
  if (isEmpty(b)) {
    lines.push('Nothing yet this week')
  } else {
    lines.push(`${plural(b.count, 'session')} · ${plural(b.taskCount, 'task')}`)
    if (span === 'week') {
      // Per day *worked*, not per day of the week.
      const perDay = s.weekCount / Math.max(days, 1)
      const depth = perDay % 1 === 0 ? String(perDay) : perDay.toFixed(1)
      lines.push(`Focused ${days} of the last 7 days · ${depth} a day`)
    } else if (days === 0) {
      lines.push('Nothing yet this week')
    } else {
      lines.push(`This week ${ofSeconds(s.weekSecs)} · focused ${days} of 7 days`)
    }
  }
  if (s.todayCount > 0) lines.push(`${plural(s.todayCount, 'session')} today · ${ofSeconds(s.todaySecs)}`)
  return lines
}

/** The mark's description (`HeroMark`). */
export function markSpoken(s: Stats): string {
  const days = activeDays(s)
  return days === 0 ? 'No focus in the last 7 days' : `Focused on ${days} of the last 7 days, ${plural(s.todayCount, 'session')} today`
}
