import { describe, expect, it } from 'vitest'
import lock from '../../../conformance/focus/lock.json'
import clock from '../../../conformance/focus/session-clock.json'
import {
  OUTCOME, appendLine, collapseLines, endedAt, isFocusLog, logPath, mergeLog, parseLine, readSessions, sessionClock, sessionLine,
} from './log'
import type { FocusSession } from './log'
import { GRACE_MS, OPEN_STALE_MS, credit, elsewhere, isStale } from './lock'

const s = (over: Partial<FocusSession> = {}): FocusSession => ({
  id: 'x', nodeId: 'n', startedMs: 0, endedMs: null, plannedSecs: 0, actualSecs: null, outcome: OUTCOME.RAN_OUT, by: 'me', ...over,
})

describe('the shared fixtures (conformance/focus)', () => {
  it.each(lock.collapse.map((c) => [c.name, c] as const))('collapse: %s', (_, c) => {
    expect(collapseLines(c.lines)).toEqual(c.expect)
    const ends = (ls: string[]) => new Set(ls.filter((l) => endedAt(l) !== null))
    expect(ends(collapseLines([...c.lines].reverse()))).toEqual(ends(c.expect))
  })

  it('lock constants match', () => {
    expect(GRACE_MS).toBe(lock.lock.graceMs)
    expect(OPEN_STALE_MS).toBe(lock.lock.openStaleMs)
  })

  it.each(lock.lock.cases.map((c) => [c.name, c] as const))('lock: %s', (_, c) => {
    const x = s({ startedMs: c.startedMs, plannedSecs: c.plannedSecs })
    expect(isStale(x, c.now)).toBe(c.stale)
    expect(credit(x, c.now)).toBe(c.credit)
  })

  it('session clock', () => {
    for (const [secs, text] of Object.entries(clock.cases)) expect(sessionClock(Number(secs))).toBe(text)
  })
})

describe('lines', () => {
  it('writes the phone\'s bytes: a start line and an end line', () => {
    const start = s({ id: 'f1', nodeId: 'n1', startedMs: 1797738552632, by: 'batunii' })
    expect(sessionLine(start)).toBe('f1\tn1\t1797738552632\t\t0\t\t1\tran_out\tbatunii')
    const end = { ...start, endedMs: 1797738553568, actualSecs: 0, outcome: OUTCOME.DISCARDED }
    expect(sessionLine(end)).toBe('f1\tn1\t1797738552632\t1797738553568\t0\t0\t0\tdiscarded\tbatunii')
    expect(sessionLine({ ...end, by: null })).toBe('f1\tn1\t1797738552632\t1797738553568\t0\t0\t0\tdiscarded')
  })

  it('round-trips', () => {
    const line = 'a\tb\t10\t20\t1500\t10\t0\tstopped\tme'
    expect(sessionLine(parseLine(line)!)).toBe(line)
  })

  it('reads an old seven-field line by its boolean', () => {
    expect(parseLine('a\tb\t10\t20\t1500\t1500\t1')!.outcome).toBe(OUTCOME.RAN_OUT)
    expect(parseLine('a\tb\t10\t20\t1500\t700\t0')!.outcome).toBe(OUTCOME.STOPPED)
    expect(parseLine('a\tb\t10\t20\t1500\t700\t0')!.by).toBeNull()
    expect(parseLine('too\tshort')).toBeNull()
  })

  it('reads both directories, one session per id, earliest end winning', () => {
    const got = readSessions([
      { path: 'focus/2026-10.log', text: 'a\tn\t1\t\t0\t\t1\tran_out\nb\tn\t5\t\t0\t\t1\tran_out\n' },
      { path: 'pomodoro/2026-10.log', text: 'a\tn\t1\t900\t0\t0\t0\tstopped\n' },
      { path: 'focus/2026-09.log', text: 'c\tn\t0\t60000\t0\t60\t0\tstopped\n' },
      { path: 'pages/x.md', text: 'not a log' },
      { path: 'focus/2026-10.log.bak', text: 'z\tn\t1\t\t0\t\t1\tran_out\n' },
    ])
    expect(got.map((x) => [x.id, x.endedMs])).toEqual([['c', 60000], ['a', 900], ['b', null]])
  })

  it('merges two tails as a union, whichever side is local', () => {
    const base = 'a\tn\t1\t\t0\t\t1\tran_out\n'
    const phone = base + 'a\tn\t1\t900000\t0\t899\t0\tstopped\n'
    const laptop = base + 'a\tn\t1\t300000\t0\t299\t0\tstopped\nb\tn\t2\t\t0\t\t1\tran_out\n'
    const one = mergeLog(laptop, phone)
    const two = mergeLog(phone, laptop)
    expect(one).toBe('a\tn\t1\t300000\t0\t299\t0\tstopped\nb\tn\t2\t\t0\t\t1\tran_out\n')
    expect(two).toBe(one)
  })

  it('appends', () => {
    expect(appendLine('', 'x')).toBe('x\n')
    expect(appendLine('a\n', 'x')).toBe('a\nx\n')
    expect(appendLine('a', 'x')).toBe('a\nx\n')
  })

  it('knows a log from anything else, and files by the month it started', () => {
    expect(isFocusLog('focus/2026-12.log')).toBe(true)
    expect(isFocusLog('pomodoro/2026-01.log')).toBe(true)
    expect(isFocusLog('pages/focus.log')).toBe(false)
    expect(logPath(new Date(2026, 11, 20, 10).getTime())).toBe('focus/2026-12.log')
  })
})

describe('the lock', () => {
  it('your open session on another device locks; this one\'s does not; a teammate\'s never does', () => {
    const there = s({ id: 'there', startedMs: 1000 })
    expect(elsewhere([there], null, 'me', 60_000)).toBe(there)
    expect(elsewhere([there], 'there', 'me', 60_000)).toBeNull()
    expect(elsewhere([s({ by: 'someone' })], null, 'me', 60_000)).toBeNull()
    expect(elsewhere([s({ by: 'ME' })], null, 'me', 60_000)).not.toBeNull()
    expect(elsewhere([s({ by: null })], null, 'me', 60_000)).not.toBeNull()
  })

  it('stale and closed sessions do not lock', () => {
    expect(elsewhere([s({ plannedSecs: 1500 })], null, 'me', 1500_000 + GRACE_MS + 1)).toBeNull()
    expect(elsewhere([s({ endedMs: 5 })], null, 'me', 10)).toBeNull()
  })
})
