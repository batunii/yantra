import { describe, expect, it } from 'vitest'
import linesJson from '../../../conformance/pages/lines.json'
import { parseEvent, parseLocal } from '../calendar/event'
import { decode, encode } from '../format/pageCodec'
import { renderEvent, sittingLine, withEventAdded, withEventShifted } from './eventWrite'

const lines = linesJson as unknown as Array<{ source: string; kind: string; rendered: string }>
const T0 = new Date('2026-12-20T10:00:00Z')
const DEV = 'laptop-test'

/**
 * Zone ids Java normalises on reading (`GMT+1` → `GMT+01:00`, `+00:00` → `Z`). The laptop keeps the
 * zone as written; these three are the only lines Kotlin re-spells that it does not.
 */
const ZONE_RESPELT = new Set(['[GMT+1]', '[+1]', '[+00:00]'])
/**
 * A reading difference, not a writing one: Kotlin lets a later empty `rrule:` overwrite `rrule:A`;
 * `calendar/event.ts` stops at the empty one. Left to that parser's owner.
 */
const READ_DIFFERS = new Set(['@ 2026-09-11 x rrule: rrule:A'])

describe('an edited event is the line Kotlin writes', () => {
  const events = lines.filter((l) => l.kind === 'EventRef' && !READ_DIFFERS.has(l.source) && ![...ZONE_RESPELT].some((z) => l.source.includes(z)))
  it('has fixtures', () => { expect(events.length).toBeGreaterThan(40) })
  for (const l of events) {
    it(l.source, () => {
      const e = parseEvent(l.source)
      expect(e).not.toBeNull()
      expect(renderEvent(e!)).toBe(l.rendered)
    })
  }
})

describe('a sitting', () => {
  it('is the line createSitting writes', () => {
    const line = sittingLine('e1', 't1', parseLocal('2026-12-21T15:00')!, 60)
    expect(line).toBe('@ 2026-12-21T15:00/PT1H ^e1 for:t1 remind:0')
    // And reads back as a sitting for that task.
    expect(parseEvent(line)).toMatchObject({ forTask: 't1', reminderMin: 0, title: '', id: 'e1' })
  })

  it('goes straight after its task, and nothing else moves', () => {
    const text = '---\nid: p\ntype: list\nmodified_at: 2026-01-01T00:00:00Z\n---\n- [ ] a   ^t1 #x\n» - [ ] child ^c1\n- [ ] b ^t2\n'
    const doc = decode(text)
    const once = withEventAdded(doc, sittingLine('e1', 't1', parseLocal('2026-12-21T15:00')!, 60), 't1', T0, DEV)
    const twice = withEventAdded(once, sittingLine('e2', 't1', parseLocal('2026-12-22T09:00')!, 60), 't1', T0, DEV)
    const body = encode(twice).split('---\n')[2]
    // Two drops, two sittings — each an instance of the task, newest nearest it, as addEvent does.
    expect(body).toBe(
      '- [ ] a   ^t1 #x\n@ 2026-12-22T09:00/PT1H ^e2 for:t1 remind:0\n@ 2026-12-21T15:00/PT1H ^e1 for:t1 remind:0\n» - [ ] child ^c1\n- [ ] b ^t2\n',
    )
  })

  it('goes at the end when its task is not on the page', () => {
    const doc = decode('---\nid: p\ntype: list\nmodified_at: 2026-01-01T00:00:00Z\n---\n- [ ] b ^t2\n')
    const out = encode(withEventAdded(doc, '@ 2026-12-21T15:00/PT1H ^e1 for:zz remind:0', 'zz', T0, DEV))
    expect(out.endsWith('- [ ] b ^t2\n@ 2026-12-21T15:00/PT1H ^e1 for:zz remind:0\n')).toBe(true)
  })
})

describe('moving and stretching a block', () => {
  const page = '---\nid: p\ntype: list\nmodified_at: 2026-01-01T00:00:00Z\n---\n' +
    '- [ ] keep  me ^t1\n' +
    '@ 2026-09-11T14:00/2026-09-11T15:30 Review ^e5 #work\n' +
    '@ 2026-09-12T09:00/PT1H ^s1 for:t1 remind:0\n'

  it('keeps the length and re-writes only that line, canonically', () => {
    const doc = decode(page)
    const out = encode(withEventShifted(doc, 1, 'e5', 86_400 + 3600, 86_400 + 3600, T0, DEV))
    expect(out).toContain('- [ ] keep  me ^t1\n@ 2026-09-12T15:00/PT1H30M Review ^e5 #work\n@ 2026-09-12T09:00/PT1H ^s1 for:t1 remind:0\n')
  })

  it('stretches a sitting from its foot', () => {
    const doc = decode(page)
    const out = encode(withEventShifted(doc, 2, 's1', 0, 30 * 60, T0, DEV))
    expect(out).toContain('@ 2026-09-12T09:00/PT1H30M ^s1 for:t1 remind:0\n')
  })

  it('finds the line by id when the index has gone stale, and leaves the page alone when it is gone', () => {
    const doc = decode(page)
    expect(encode(withEventShifted(doc, 0, 's1', 900, 900, T0, DEV))).toContain('@ 2026-09-12T09:15/PT1H ^s1')
    expect(withEventShifted(doc, 0, 'nope', 900, 900, T0, DEV)).toBe(doc)
  })
})
