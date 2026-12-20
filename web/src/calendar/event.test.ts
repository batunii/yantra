import { describe, expect, it } from 'vitest'
import fixture from '../../../conformance/pages/lines.json'
import { dayOf, hasEnded, minuteOf, parseDuration, parseEvent, parseLocal, startOfDay } from './event'

/** `conformance/pages/lines.json`: what Android's own `decodeBlock` made of each line. */
const lines = fixture as Array<{ source: string; kind: string }>

/** The indent markers `PageCodec.splitIndent` peels before a block is read. */
const body = (line: string) => line.replace(/^(?:» ?)+/, '')

const at = (day: string, h = 0, m = 0) => startOfDay(day) + h * 3600 + m * 60

describe('parseEvent agrees with Android on which lines are events', () => {
  const eventish = lines.filter((l) => body(l.source).startsWith('@'))
  it('covers the fixture', () => expect(eventish.length).toBeGreaterThan(40))
  for (const l of eventish) {
    it(JSON.stringify(l.source), () => {
      expect(parseEvent(body(l.source)) !== null).toBe(l.kind === 'EventRef')
    })
  }
})

describe('parseEvent reads the line', () => {
  it('an all-day day', () => {
    const e = parseEvent('@ 2026-09-11 Birthday ^e1')!
    expect(e).toMatchObject({ id: 'e1', title: 'Birthday', allDay: true, start: at('2026-09-11'), end: at('2026-09-12') })
  })
  it('an inclusive all-day span becomes an exclusive end', () => {
    const e = parseEvent('@ 2026-09-11/2026-09-13 Conference ^e2')!
    expect(e.end).toBe(at('2026-09-14'))
  })
  it('a moment, a duration and an end', () => {
    expect(parseEvent('@ 2026-09-11T14:00 Reminder ^e3')).toMatchObject({ start: at('2026-09-11', 14), end: at('2026-09-11', 14), allDay: false })
    expect(parseEvent('@ 2026-09-11T14:00/PT1H Standup ^e4 rrule:FREQ=WEEKLY;BYDAY=MO')).toMatchObject({
      end: at('2026-09-11', 15), rrule: 'FREQ=WEEKLY;BYDAY=MO', title: 'Standup',
    })
    expect(parseEvent('@ 2026-09-11T14:00/2026-09-11T15:30 Review ^e5')!.end).toBe(at('2026-09-11', 15, 30))
  })
  it('a zone is kept, and the wall clock is what is written', () => {
    const e = parseEvent('@ 2026-09-11T09:00[Europe/Dublin]/PT30M Call ^e6')!
    expect(e.zone).toBe('Europe/Dublin')
    expect(minuteOf(e.start)).toBe(9 * 60)
    expect(e.end - e.start).toBe(1800)
  })
  it('a sitting names its task', () => {
    expect(parseEvent('@ 2026-09-11T14:00/PT1H Sitting ^e7 for:t1')!.forTask).toBe('t1')
  })
  it('every token, right to left, and the title keeps its spaces collapsed', () => {
    const e = parseEvent('@ 2026-09-11T14:00/PT1H Lunch ^e10 loc:The%20Old%20Spot col:teal remind:10 !High #social @sam @alex')!
    expect(e).toMatchObject({
      id: 'e10', title: 'Lunch', location: 'The Old Spot', color: 'teal', reminderMin: 10, priority: 'High',
      labels: ['social'], attendees: ['sam', 'alex'],
    })
    expect(parseEvent('@ 2026-09-11T14:00/PT1H30M Meeting  with  gaps ^e1')!.title).toBe('Meeting with gaps')
  })
  it('a title word that looks like a token is a title word once the scan has stopped', () => {
    expect(parseEvent('@ 2026-09-11T14:00 Coffee with #2')!).toMatchObject({ title: 'Coffee with', labels: ['2'] })
    expect(parseEvent('@ 2026-09-11 x rrule:A rrule:')!.title).toBe('x rrule:A rrule:')
  })
  it('cancelled, series and ext', () => {
    expect(parseEvent('@ 2026-09-11T14:00/PT1H Skipped ^e9 series:s1 cancelled')!).toMatchObject({ cancelled: true, series: { id: 's1' } })
    const ext = parseEvent('@ 2026-09-11T14:00/PT1H Theirs ^e11 ext:abc123@google.com@2026-09-11T14:00')!.external!
    expect(ext.uid).toBe('abc123@google.com')
    expect(ext.occurrence).toBe(at('2026-09-11', 14))
  })
  it('durations with days and fractions', () => {
    expect(parseDuration('P1DT2H30M')).toBe(26.5 * 3600)
    expect(parseDuration('PT1.5S')).toBe(1.5)
    expect(parseDuration('PT-0.5S')).toBe(-0.5)
    expect(parseDuration('PT')).toBeNull()
    expect(parseDuration('P')).toBeNull()
  })
  it('a bad date is not an event', () => {
    expect(parseEvent('@ 2026-02-30 x')).toBeNull()
    expect(parseEvent('@ 2026-09-11T24:00 x')).toBeNull()
  })
  it('the naive clock', () => {
    expect(dayOf(at('2026-12-31', 23, 59))).toBe('2026-12-31')
    expect(minuteOf(at('2026-12-31', 23, 59))).toBe(23 * 60 + 59)
  })
})

describe('whether an event is over', () => {
  const at = (s: string) => parseLocal(s)!
  it('is over once its end has passed, an all-day one at the next midnight', () => {
    const meeting = parseEvent('@ 2026-12-20T10:00/PT1H Standup ^a')!
    expect(hasEnded(meeting, at('2026-12-20T10:59'))).toBe(false)
    expect(hasEnded(meeting, at('2026-12-20T11:00'))).toBe(true)
    const day = parseEvent('@ 2026-12-20 Holiday ^b')!
    expect(hasEnded(day, at('2026-12-20T23:59'))).toBe(false)
    expect(hasEnded(day, at('2026-12-21T00:00'))).toBe(true)
  })
  it('a repeating one never is: its line is the whole series', () => {
    const weekly = parseEvent('@ 2026-01-05T09:00/PT30M Review ^c rrule:FREQ=WEEKLY')!
    expect(hasEnded(weekly, at('2026-12-20T12:00'))).toBe(false)
  })
})
