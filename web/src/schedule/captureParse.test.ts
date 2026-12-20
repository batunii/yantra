import { describe, expect, it } from 'vitest'
import casesJson from '../../../conformance/capture/cases.json'
import { parseCapture, hasAnything, listDraft, linkNames } from './captureParse'

/**
 * The quick-capture grammar against the fixtures the Kotlin writer produced. A disagreement here is
 * a phone and a laptop reading the same typing two ways — that is the bug, not the fixture.
 */
interface Case {
  input: string
  lists: string[]
  people: string[]
  title: string
  date: string | null
  time: string | null
  labels: string[]
  priority: string | null
  assignee: string | null
  list: string | null
  listIsNew: boolean
  spans: string[]
}

const fixture = casesJson as unknown as { today: string; now: string; cases: Case[] }

const minutes = (hhmm: string) => Number(hhmm.slice(0, 2)) * 60 + Number(hhmm.slice(3, 5))
const hhmm = (m: number) => `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`

describe('capture conformance', () => {
  for (const c of fixture.cases) {
    it(c.input, () => {
      const got = parseCapture(c.input, {
        today: fixture.today, now: minutes(fixture.now), lists: c.lists, people: c.people,
      })
      expect({
        title: got.title,
        date: got.date ?? null,
        time: got.time === undefined ? null : hhmm(got.time),
        labels: got.labels,
        priority: got.priority ?? null,
        assignee: got.assignee ?? null,
        list: got.list ?? null,
        listIsNew: got.listIsNew,
        spans: got.spans.map((s) => `${s.kind}:${s.start}-${s.end}`),
      }).toEqual({
        title: c.title, date: c.date, time: c.time, labels: c.labels, priority: c.priority,
        assignee: c.assignee, list: c.list, listIsNew: c.listIsNew, spans: c.spans,
      })
    })
  }
})

describe('capture, beyond the fixtures', () => {
  const at = { today: '2026-09-09', now: 12 * 60 }

  it('reads a date past a number that is not one', () => {
    // "6 eggs" is the first day-month pair and is not a date; the real one is two words later.
    const c = parseCapture('buy 6 eggs 1 sept', at)
    expect(c.title).toBe('buy 6 eggs')
    expect(c.date).toBe('2027-09-01')
  })

  it('makes a new list from the rest of the line, leaving the date a date', () => {
    const c = parseCapture('get bread ~ Errands tomorrow', at)
    expect(c).toMatchObject({ title: 'get bread', list: 'Errands', listIsNew: true, date: '2026-09-10' })
  })

  it('leaves a short weekday a weekday and a time with it', () => {
    expect(parseCapture('call mum fri 3pm', at)).toMatchObject({ title: 'call mum', date: '2026-09-11', time: 15 * 60 })
  })

  it('resolves a link it was told about, and leaves others', () => {
    const c = parseCapture('follow up [[Call Bob]] tomorrow', { ...at, links: { 'call bob': 'abc' } })
    expect(c.title).toBe('follow up [[Call Bob|^abc]]')
    expect(hasAnything(c)).toBe(true)
    expect(linkNames('a [[X]] b [[Y|^1]]')).toEqual(['X'])
  })

  it('offers the list being typed', () => {
    expect(listDraft('buy ~gro')).toEqual({ start: 4, end: 8, typed: 'gro' })
    expect(listDraft('buy ~gro~ eggs')).toBeNull()
  })
})
