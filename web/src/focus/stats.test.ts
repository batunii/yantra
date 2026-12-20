import { describe, expect, it } from 'vitest'
import { parseLine } from './log'
import type { FocusSession } from './log'
import {
  buildStats, figure, heroLines, inside, ofSeconds, rowsOf, shortDuration, spoken, strataDayCounts,
} from './stats'
import type { TaskFacts } from './stats'

// Noon on a Wednesday, local time; every session is placed relative to it.
const NOW = new Date(2026, 11, 16, 12, 0, 0)
const at = (daysAgo: number, hour: number) => new Date(2026, 11, 16 - daysAgo, hour, 0, 0).getTime()

let n = 0
function s(nodeId: string, daysAgo: number, secs: number | null, extra: Partial<FocusSession> = {}): FocusSession {
  const startedMs = at(daysAgo, 9)
  return {
    id: `s${n++}`, nodeId, startedMs, endedMs: secs === null ? null : startedMs + secs * 1000,
    plannedSecs: 0, actualSecs: secs, outcome: 'stopped', by: null, ...extra,
  }
}

const TASKS: Record<string, TaskFacts> = {
  kiln: { title: 'Fire the kiln', done: false, inProgress: true, list: { id: 'pottery', title: 'Pottery' } },
  glaze: { title: 'Mix a [[new glaze|^g2]]', done: true, inProgress: false, list: { id: 'pottery', title: 'Pottery' } },
  loose: { title: 'Sweep the studio', done: false, inProgress: false, list: null },
  far: { title: 'Plan the stall', done: false, inProgress: false, list: { id: 'market', title: 'Market' } },
}

function build(sessions: FocusSession[], other: FocusSession[] = []) {
  return buildStats({
    spaces: [
      { key: 'me/studio', name: 'Studio', sessions },
      ...(other.length ? [{ key: 'me/market', name: 'Market', sessions: other }] : []),
    ],
    me: 'potter',
    now: NOW,
    task: (_ws, id) => TASKS[id] ?? null,
  })
}

describe('Stats, built from the log (StatsViewModel.build)', () => {
  it('counts ended sessions that were not mis-taps, interruptions included', () => {
    const st = build([
      s('kiln', 0, 1500),
      s('kiln', 0, 30, { outcome: 'discarded' }),
      s('kiln', 0, null),                          // still running
      s('glaze', 1, 600, { outcome: 'interrupted' }),
    ])
    expect(st.todayCount).toBe(1)
    expect(st.todaySecs).toBe(1500)
    expect(st.weekCount).toBe(2)
    expect(st.week.count).toBe(2)
    expect(st.week.taskCount).toBe(2)
  })

  it('is seven days ending today, oldest first, and the week starts six days back', () => {
    const st = build([s('kiln', 0, 600), s('kiln', 6, 600), s('kiln', 7, 600), s('glaze', 30, 900)])
    expect(st.days.map((d) => d.completed)).toEqual([1, 0, 0, 0, 0, 0, 1])
    expect(st.days[6]!.date).toBe('2026-12-16')
    expect(st.week.count).toBe(2)
    expect(st.all.count).toBe(4)
    expect(strataDayCounts(st)).toEqual([0, 1])
  })

  it('ranks rows by time given, not by sessions, eight at most', () => {
    const many = Array.from({ length: 10 }, (_, i) => s(`t${i}`, 0, 100 + i * 60))
    const st = build([s('kiln', 1, 60), s('kiln', 1, 60), s('kiln', 1, 60), s('glaze', 1, 5400), ...many])
    const rows = rowsOf(st.week, 'tasks')
    expect(rows).toHaveLength(8)
    expect(rows[0]!.key).toBe('glaze')
    expect(rows.map((r) => r.totalSecs)).toEqual([...rows.map((r) => r.totalSecs)].sort((a, b) => b - a))
  })

  it("names a task by its plain title, says where it is, and carries its state", () => {
    const st = build([s('glaze', 0, 600), s('kiln', 0, 1200), s('ghost', 0, 300)])
    const [kiln, glaze, ghost] = rowsOf(st.week, 'tasks')
    expect(kiln).toMatchObject({ title: 'Fire the kiln', where: 'Pottery', inProgress: true, done: false })
    expect(glaze).toMatchObject({ title: 'Mix a new glaze', done: true })
    expect(ghost).toMatchObject({ title: 'Untitled task', where: null })
  })

  it('cuts by list (a task in none is in none), by workspace, and opens a row into its tasks', () => {
    const st = build([s('kiln', 0, 1200), s('glaze', 0, 600), s('loose', 0, 900)], [s('far', 0, 300)])
    expect(rowsOf(st.week, 'lists').map((r) => [r.title, r.totalSecs, r.tasks])).toEqual([['Pottery', 1800, 2], ['Market', 300, 1]])
    // Two workspaces open, so a list says which one it is in.
    expect(rowsOf(st.week, 'lists')[0]!.where).toBe('Studio')
    expect(rowsOf(st.week, 'workspaces').map((r) => [r.title, r.totalSecs])).toEqual([['Studio', 2700], ['Market', 300]])
    expect(inside(st.week, 'lists', 'pottery').map((r) => r.key)).toEqual(['kiln', 'glaze'])
    expect(inside(st.week, 'workspaces', 'me/market').map((r) => r.key)).toEqual(['far'])
    expect(inside(st.week, 'tasks', 'kiln')).toEqual([])
  })

  it("narrows to yours, but People is everybody's — offered only once somebody else is there", () => {
    const solo = build([s('kiln', 0, 600, { by: 'Potter' })])
    expect(solo.others).toBe(false)
    const st = build([
      s('kiln', 0, 600, { by: 'Potter' }),
      s('kiln', 0, 1200, { by: 'apprentice' }),
      s('glaze', 0, 300),
    ])
    expect(st.others).toBe(true)
    expect(st.week.count).toBe(2)
    expect(rowsOf(st.week, 'people').map((r) => [r.title, r.totalSecs])).toEqual([['@apprentice', 1200], ['You', 900]])
    expect(inside(st.week, 'people', 'apprentice').map((r) => r.key)).toEqual(['kiln'])
  })

  it('tolerates fields past the ninth on a line (a newer build writing more)', () => {
    const line = ['x1', 'kiln', String(at(0, 9)), String(at(0, 10)), '0', '3600', '0', 'stopped', 'potter', 'Pixel', 'more'].join('\t')
    const parsed = parseLine(line)!
    expect(build([parsed]).todaySecs).toBe(3600)
  })
})

describe('Stats, in words', () => {
  it("says durations the phone's way", () => {
    expect(shortDuration(90)).toBe('1h 30m')
    expect(shortDuration(120)).toBe('2h')
    expect(ofSeconds(42)).toBe('42s')
    expect(ofSeconds(3720)).toBe('1h 2m')
    expect(spoken(61)).toBe('1 hour 1 minute')
    expect(figure(42)).toBe('0m')
    expect(figure(4 * 3600 + 37 * 60)).toBe('4h 37m')
    expect(figure(123 * 3600 + 45 * 60)).toBe('123h')
  })

  it('heads the week with sessions, tasks, rhythm and today', () => {
    const st = build([s('kiln', 0, 1500), s('glaze', 0, 600), s('kiln', 2, 900)])
    expect(heroLines(st, 'week')).toEqual([
      '3 sessions · 2 tasks',
      'Focused 2 of the last 7 days · 1.5 a day',
      '2 sessions today · 35m',
    ])
    expect(heroLines(st, 'all')[1]).toBe('This week 50m · focused 2 of 7 days')
  })

  it('says an empty week once, and an old history under All time', () => {
    const st = build([s('kiln', 20, 1500)])
    expect(heroLines(st, 'week')).toEqual(['Nothing yet this week'])
    expect(heroLines(st, 'all')).toEqual(['1 session · 1 task', 'Nothing yet this week'])
  })
})
