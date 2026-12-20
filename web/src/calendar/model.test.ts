import { describe, expect, it } from 'vitest'
import { decode } from '../format/pageCodec'
import type { LoadedPage, Workspace } from '../workspace/workspace'
import {
  bucket, bucketOf, calendarSource, layoutDay, monthGrid, railShelves, railTasks, spanDays, withoutSatTasks,
} from './model'
import type { DayItem, EventItem } from './model'
import { startOfDay } from './event'

/** A workspace from page texts, the way `loadWorkspace` builds one. */
function ws(files: Record<string, string>): Workspace {
  const pages = new Map<string, LoadedPage>()
  const byPath = new Map<string, LoadedPage>()
  for (const [path, text] of Object.entries(files)) {
    const doc = decode(text)
    const p: LoadedPage = { id: doc.id, path, sha: path, doc }
    pages.set(doc.id, p)
    byPath.set(path, p)
  }
  return { name: 'T', pages, byPath, smartLists: new Map() }
}

const page = (front: string, lines: string[]) => `---\n${front}\nmodified_at: 2026-09-06T09:00:00Z\n---\n${lines.join('\n')}\n`

/** A local moment as the ISO instant a task line stores, so the test is right in any zone. */
const instant = (day: string, h: number, m = 0) => {
  const [y, mo, d] = day.split('-').map(Number) as [number, number, number]
  return new Date(y, mo - 1, d, h, m).toISOString().replace(/\.\d{3}Z$/, 'Z')
}

const W = ws({
  'pages/plans.md': page('id: plans\ntype: list\ntitle: Plans\ncolor: Teal', [
    '@ 2026-09-11 Birthday ^e1',
    '@ 2026-09-11/2026-09-13 Conference ^e2',
    '@ 2026-09-11T14:00/PT1H Standup ^e3 rrule:FREQ=WEEKLY',
    '@ 2026-09-11T14:30/PT1H Clash ^e4',
    '@ 2026-09-11T16:00/PT30M ^e5 for:t1',
    '@ 2026-09-11T23:00/PT1H Late ^e6',
    '@ 2026-09-11T23:30/PT2H Overnight ^e7',
    '@ 2026-09-11T09:00/PT1H Skipped ^e8 cancelled',
    `- [ ] Write it ^t1 due:${instant('2026-09-11', 10)}/PT45M`,
    '- [ ] On the day ^t2 due:2026-09-11',
    '- [x] Finished ^t3 due:2026-09-12',
    '- [ ] No date ^t4',
    '- [ ] Soon one ^t5 deadline:2026-09-13',
    '- [ ] Old one ^t6 due:2026-09-01',
    '- [ ] ^t7',
  ]),
})

describe('bucket', () => {
  const days = bucket(calendarSource(W), '2026-09-10', '2026-09-20')
  const titles = (d: string) => (days.get(d) ?? []).map((i) => i.title)

  it('a multi-day all-day event is on every day it covers, and its exclusive end adds none', () => {
    expect(titles('2026-09-11')).toContain('Conference')
    expect(titles('2026-09-13')).toContain('Conference')
    expect(titles('2026-09-14')).not.toContain('Conference')
    expect(titles('2026-09-12')).not.toContain('Birthday')
  })
  it('a cancelled line is an absence', () => expect(titles('2026-09-11')).not.toContain('Skipped'))
  it('a sitting draws with its task title and its list colour', () => {
    const s = days.get('2026-09-11')!.find((i) => i.kind === 'event' && i.forTask === 't1') as EventItem
    expect(s.title).toBe('Write it')
    expect(s.tint).toBe(0xFF00948E)
  })
  it('all-day first, then by the clock, then undated-within-the-day tasks', () => {
    const order = titles('2026-09-11')
    expect(order.indexOf('Birthday')).toBeLessThan(order.indexOf('Write it'))
    expect(order.indexOf('Write it')).toBeLessThan(order.indexOf('Standup'))
    expect(order[order.length - 1]).toBe('On the day')
  })
  it('an event crossing midnight is on both days', () => expect(titles('2026-09-12')).toContain('Overnight'))
  it('done tasks are still on their day', () => expect(titles('2026-09-12')).toContain('Finished'))
  it('withoutSatTasks says a sat task once', () => {
    const titlesAfter = withoutSatTasks(days.get('2026-09-11')!).map((i) => i.title)
    expect(titlesAfter.filter((t) => t === 'Write it')).toHaveLength(1)
  })
})

describe('layoutDay', () => {
  const days = bucket(calendarSource(W), '2026-09-10', '2026-09-20')
  const laid = layoutDay(days.get('2026-09-11')!, '2026-09-11')
  const block = (t: string) => laid.blocks.find((b) => b.item.title === t)!

  it('the bar holds all-day and cross-day events, never tasks', () => {
    expect(laid.allDay.map((i) => i.title).sort()).toEqual(['Birthday', 'Conference', 'Overnight'])
  })
  it('overlaps share the width, and a block alone has it all', () => {
    expect([block('Standup').column, block('Standup').columns]).toEqual([0, 2])
    expect([block('Clash').column, block('Clash').columns]).toEqual([1, 2])
    expect(block('Write it').columns).toBe(1)
  })
  it('a task is drawn to its length; ending at midnight is this day', () => {
    expect([block('Write it').startMinute, block('Write it').endMinute]).toEqual([600, 645])
    expect(block('Late').endMinute).toBe(24 * 60)
  })
  it('a moment is given a minimum height', () => {
    const items: DayItem[] = [{ kind: 'event', key: 'm', id: 'm', pageId: 'p', index: 0, title: 'M', start: startOfDay('2026-09-11') + 3600, end: startOfDay('2026-09-11') + 3600, allDay: false, repeating: false, done: false, sortKey: 0 }]
    const b = layoutDay(items, '2026-09-11').blocks[0]!
    expect(b.endMinute - b.startMinute).toBe(20)
  })
  it('clusters are decided per run, not per pair', () => {
    const at = (h: number, m: number) => startOfDay('2026-09-11') + h * 3600 + m * 60
    const ev = (t: string, s: number, e: number): DayItem => ({ kind: 'event', key: t, id: t, pageId: 'p', index: 0, title: t, start: s, end: e, allDay: false, repeating: false, done: false, sortKey: s })
    const l = layoutDay([ev('A', at(9, 0), at(10, 0)), ev('B', at(9, 30), at(11, 0)), ev('C', at(10, 0), at(10, 30))], '2026-09-11')
    expect(l.blocks.map((b) => `${b.item.title}${b.column}/${b.columns}`)).toEqual(['A0/2', 'B1/2', 'C0/2'])
  })
})

describe('the rail', () => {
  const tasks = railTasks(calendarSource(W))
  const named = (t: string) => tasks.find((x) => x.title === t)!
  it('unfinished and named only, with sittings counted', () => {
    expect(tasks.map((t) => t.title)).not.toContain('Finished')
    expect(tasks.some((t) => t.ref.taskId === 't7')).toBe(false)
    expect(named('Write it').sittings).toBe(1)
  })
  it('one shelf each: today beats soon, overdue is Other', () => {
    expect(bucketOf(named('On the day'), '2026-09-11')).toBe('today')
    expect(bucketOf(named('Soon one'), '2026-09-11')).toBe('soon')
    expect(bucketOf(named('No date'), '2026-09-11')).toBe('undated')
    expect(bucketOf(named('Old one'), '2026-09-11')).toBe('other')
  })
  it('another day on screen gets its own shelf, first', () => {
    const shelves = railShelves(tasks, '2026-09-10', '2026-09-11')
    expect([...shelves.keys()]).toEqual(['day', 'today', 'soon', 'undated', 'other'])
    expect(shelves.get('day')!.map((t) => t.title)).toEqual(['On the day', 'Write it'])
    expect([...railShelves(tasks, '2026-09-11', '2026-09-11').keys()]).toEqual(['today', 'soon', 'undated', 'other'])
  })
})

describe('days', () => {
  it('a week snaps to Monday; three days do not', () => {
    expect(spanDays('2026-12-20', 7)[0]).toBe('2026-12-14')
    expect(spanDays('2026-12-20', 3)).toEqual(['2026-12-20', '2026-12-21', '2026-12-22'])
  })
  it('a month grid starts on the Monday on or before the 1st', () => {
    const g = monthGrid('2026-12-20')
    expect(g[0]).toBe('2026-11-30')
    expect(g).toHaveLength(42)
  })
})
