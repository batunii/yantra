import { describe, expect, it } from 'vitest'
import { PERSONAL_WORKSPACE, addDays, rowMetaParts, rowMetaText, shortDate, tagsToDrop } from './rowMeta'
import type { MetaPart, RowMetaContext, RowMetaTask } from './rowMeta'

/**
 * Ported from `RowMetaTest.kt`, case for case: a square chip is something that needs you — an
 * overdue date, a date that is today, "You" in a shared workspace — and everything else is words.
 */

const today = '2026-12-20'
const shared = 'ws-team'
const ctx: RowMetaContext = { today, now: 12 * 60, me: 'batunii' }
const at = (h: number, m = 0) => h * 60 + m

const parts = (task: RowMetaTask, context: RowMetaContext = ctx) => rowMetaParts(task, context)
const chips = (p: MetaPart[]) => p.filter((x) => x.kind === 'chip')
const words = (p: MetaPart[]) => p.filter((x) => x.kind === 'text')

describe('rowMetaParts', () => {
  it('an overdue date is a crimson chip', () => {
    const p = parts({ due: addDays(today, -2) })
    expect(chips(p).map((x) => x.text)).toEqual(['18 Dec'])
    expect(p).toHaveLength(1)
    expect(p[0]!.tone).toBe('late')
  })

  it('today is an accent chip, and a time today says its time', () => {
    expect(chips(parts({ due: today }))[0]!.tone).toBe('today')
    const timed = parts({ due: today, dueTime: at(14) })
    expect(timed).toHaveLength(1)
    expect([timed[0]!.text, timed[0]!.tone]).toEqual(['14:00', 'today'])
    // A time that has passed today is late.
    expect(parts({ due: today, dueTime: at(9) })[0]!.tone).toBe('late')
  })

  it('any other date is words', () => {
    const p = parts({ due: addDays(today, 1) })
    expect(words(p).map((x) => x.text)).toEqual(['Tomorrow'])
    expect(chips(p)).toEqual([])
  })

  it('You is a chip only in a shared workspace', () => {
    const mine: RowMetaTask = { assignee: 'BatuNii', workspaceId: shared }
    expect(chips(parts(mine)).map((x) => x.text)).toEqual(['You'])
    // In Personal it is always you, so it says nothing.
    expect(parts({ ...mine, workspaceId: PERSONAL_WORKSPACE })).toEqual([])
    // Somebody else is words, wherever they are set.
    expect(words(parts({ ...mine, assignee: 'sai' })).map((x) => x.text)).toEqual(['@sai'])
    expect(words(parts({ assignee: 'sai' })).map((x) => x.text)).toEqual(['@sai'])
  })

  it('chips lead, then the list, then words, then tags', () => {
    const p = parts({
      list: 'Errands', listColour: 0xFF00AA88,
      workspaceId: shared, assignee: 'batunii',
      due: addDays(today, -1), deadline: addDays(today, 3),
      tags: [{ id: 'home', name: 'home', colour: 0xFF3366CC }],
    })
    expect(p.map((x) => x.text)).toEqual(['Yesterday', 'You', 'Errands', 'by 23 Dec', '#home'])
    expect(chips(p).map((x) => x.role)).toEqual(['date', 'person'])
    expect(p[p.length - 1]!.colour).toBe(0xFF3366CC)
  })

  it('a finished task raises nothing', () => {
    const p = parts({ due: addDays(today, -2), assignee: 'batunii', workspaceId: shared, done: true })
    expect(chips(p)).toEqual([])
    expect(p.map((x) => x.text)).toEqual(['18 Dec'])
  })

  it('on the Week the heading says the day, unless there is a time or it is late', () => {
    const friday = addDays(today, 5)
    const week = { ...ctx, listedUnder: friday }
    expect(parts({ due: friday }, week)).toEqual([])
    const todayHeading = { ...ctx, listedUnder: today }
    expect(parts({ due: today }, todayHeading)).toEqual([])
    const timed = parts({ due: today, dueTime: at(14) }, todayHeading)
    expect(timed.map((x) => x.text)).toEqual(['14:00'])
    // A deadline on the heading's day is the heading's too.
    expect(parts({ deadline: friday }, week)).toEqual([])
    const late = parts({ due: addDays(today, -1) }, todayHeading)
    expect(late).toHaveLength(1)
    expect(late[0]!.tone).toBe('late')
  })

  it('the list is not said on its own page, nor a tag the view names', () => {
    const task: RowMetaTask = { list: 'Errands', tags: [{ id: 'work', name: 'work' }, { id: 'home', name: 'home' }] }
    expect(parts(task, { ...ctx, showList: false, hiddenTagIds: ['WORK'] }).map((x) => x.text)).toEqual(['#home'])
  })

  it('a running clock takes the date', () => {
    expect(parts({ due: addDays(today, -1) }, { ...ctx, showDate: false })).toEqual([])
  })

  it('a notification reads the same line as words', () => {
    const p = parts({ list: 'Errands', due: today, tags: [{ id: 'home', name: 'home' }] })
    expect(rowMetaText(p)).toBe('Today · Errands · #home')
  })

  it('a record says where and what, and nothing asks', () => {
    const p = parts(
      { list: 'Errands', workspaceId: shared, assignee: 'batunii', due: addDays(today, -3), tags: [{ id: 'home', name: 'home' }] },
      { ...ctx, history: true },
    )
    expect(p.map((x) => x.text)).toEqual(['Errands', '#home'])
    expect(chips(p)).toEqual([])
  })

  it('a record says the day it was finished, as words after the list', () => {
    const p = parts({ list: 'Errands', done: true, doneOn: today, tags: [{ id: 'home', name: 'home' }] }, { ...ctx, history: true })
    expect(p.map((x) => x.text)).toEqual(['Errands', `Done ${shortDate(today, today)}`, '#home'])
    expect(chips(p)).toEqual([])
    // Live rows never say it.
    expect(parts({ list: 'Errands', done: true, doneOn: today }).some((x) => x.text.startsWith('Done'))).toBe(false)
  })
})

describe('fitting one line', () => {
  it('trailing tags give way before anything else', () => {
    // Widths with 0, 1, 2 tags dropped.
    const widths = [120, 100, 80]
    expect(tagsToDrop(2, 130, (d) => widths[d]!)).toBe(0)
    expect(tagsToDrop(2, 100, (d) => widths[d]!)).toBe(1)
    expect(tagsToDrop(2, 90, (d) => widths[d]!)).toBe(2)
    // Everything dropped, then the words ellipsise.
    expect(tagsToDrop(2, 10, (d) => widths[d]!)).toBe(2)
  })
})

describe('dates, as the phone says them', () => {
  it('never ISO, and a year only when it is not this one', () => {
    expect(shortDate('2026-09-08', today)).toBe('8 Sep')
    expect(shortDate('2027-01-02', today)).toBe('2 Jan 2027')
  })
})
