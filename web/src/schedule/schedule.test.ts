import { describe, expect, it } from 'vitest'
import linesJson from '../../../conformance/pages/lines.json'
import { decode, encode, encodeBlock, parseBlock } from '../format/pageCodec'
import type { PageDoc } from '../format/pageDoc'
import {
  capturedTask, dueParts, dueSpecOf, durationMinutes, durationString, instantString, localInstant,
  remindersFor, scheduleTask, scheduledDue, setDeadline, setDue, setPriority, withCapturedTask,
  withTaskPatched, REMIND_ON_THE_DAY, REMIND_ON_TIME,
} from './schedule'
import type { TaskBlock } from './schedule'

const lines = linesJson as unknown as Array<{ source: string; kind: string; rendered: string }>
/** The whole pages Kotlin round-trips, as text. */
const pages = import.meta.glob('../../../conformance/pages/roundtrip/in/*.md', { query: '?raw', import: 'default', eager: true }) as Record<string, string>

const T0 = new Date('2026-12-20T10:00:00Z')
const DEV = 'laptop-test'

/** A bare task with [title] and [id], as a line with nothing set would be. */
function bare(title: string, id: string): TaskBlock {
  const b = parseBlock(`- [ ] ${title} ^${id}`)
  if (b.kind !== 'task') throw new Error('not a task')
  return { ...b, raw: undefined }
}
const page = (...blocks: PageDoc['blocks']): PageDoc =>
  ({ id: 'p', type: 'list', modifiedAt: '1970-01-01T00:00:00Z', blocks, unknownKeys: {} })

/** The local day and minute an instant falls on here, so the tests hold in any zone. */
const localOf = (instant: string) => dueParts({ value: { kind: 'at', instant } })!

describe('instants and lengths, as Java writes them', () => {
  it('writes seconds always and millis only when there are some', () => {
    expect(instantString(Date.UTC(2026, 8, 11, 14, 0))).toBe('2026-09-11T14:00:00Z')
    expect(instantString(Date.UTC(2026, 8, 11, 14, 0, 0, 123))).toBe('2026-09-11T14:00:00.123Z')
  })
  it('reads a local o\'clock back to the same instant', () => {
    const l = localOf('2026-09-11T14:00:00Z')
    expect(localInstant(l.day, l.minute!)).toBe('2026-09-11T14:00:00Z')
  })
  it('spells a length the way Duration.toString does', () => {
    expect([30, 60, 90, 15, 120, 1500].map(durationString)).toEqual(['PT30M', 'PT1H', 'PT1H30M', 'PT15M', 'PT2H', 'PT25H'])
    expect(durationMinutes('PT1H30M')).toBe(90)
    expect(durationMinutes('P1D')).toBe(1440)
  })
})

describe('scheduled lines are the lines Android writes', () => {
  /** Every task line Kotlin rendered with a due, deadline or priority, rebuilt from nothing. */
  const subjects = lines.filter((l) => l.kind === 'TaskRef' && /^- \[ \] [A-Z][\w ]* \^t\d+ (due|deadline)/.test(l.rendered))

  it('has fixtures to check', () => { expect(subjects.length).toBeGreaterThanOrEqual(4) })

  for (const l of subjects) {
    it(l.rendered, () => {
      const want = parseBlock(l.rendered)
      if (want.kind !== 'task') throw new Error('not a task')
      let doc = page(bare(want.title, want.id))
      const due = want.due!
      if (due.value.kind === 'allDay') {
        doc = withTaskPatched(doc, 0, setDue(dueSpecOf({ day: due.value.date }, [due.reminderMin, ...(due.moreReminders ?? [])].filter((x): x is number => x !== undefined))), T0, DEV)
      } else {
        const at = localOf(due.value.instant)
        const length = due.duration ? durationMinutes(due.duration) : undefined
        doc = withTaskPatched(doc, 0, setDue(dueSpecOf({ ...at, lengthMin: length },
          [due.reminderMin, ...(due.moreReminders ?? [])].filter((x): x is number => x !== undefined))), T0, DEV)
      }
      if (want.deadline) doc = withTaskPatched(doc, 0, setDeadline(want.deadline), T0, DEV)
      expect(encodeBlock(doc.blocks[0]!)).toBe(l.rendered)
    })
  }

  it('puts priority where Kotlin puts it', () => {
    const want = lines.find((l) => l.source === '- [ ] Buy milk #groceries #urgent !High @sam')!.rendered
    const b = parseBlock('- [ ] Buy milk #groceries #urgent @sam')
    const doc = withTaskPatched(page({ ...b, raw: undefined }), 0, setPriority('High'), T0, DEV)
    expect(encodeBlock(doc.blocks[0]!)).toBe(want)
  })
})

describe('a page keeps every line it was not asked to change', () => {
  for (const [path, text] of Object.entries(pages)) {
    const name = path.split('/').pop()!
    const doc = decode(text)
    const i = doc.blocks.findIndex((b) => b.kind === 'task')
    if (i < 0) continue
    it(name, () => {
      const strip = (t: string) => t.split('\n').filter((l) => !/^(modified_at|device): /.test(l))
      const before = strip(encode(doc))
      const after = strip(encode(scheduleTask(doc, i, { day: '2027-01-05', minute: 9 * 60, lengthMin: 30 }, T0, DEV)))
      expect(after.length).toBe(before.length)
      const changed = after.map((l, n) => (l === before[n] ? -1 : n)).filter((n: number) => n >= 0)
      // The one line that was scheduled — nothing else.
      expect(changed.length).toBe(1)
      expect(changed.filter((n) => after[n]!.includes('due:')).length).toBe(1)
    })
  }
})

describe('putting a task on the calendar', () => {
  const nine = { day: '2027-01-05', minute: 9 * 60 }

  it('gives an unscheduled task a timed due that reminds on time', () => {
    const d = scheduledDue(undefined, nine)
    expect(d.reminderMin).toBe(REMIND_ON_TIME)
    expect(d.duration).toBeUndefined()
    expect(dueParts(d)).toEqual(nine)
  })

  it('moves a timed task and keeps its reminders and length', () => {
    const had = dueSpecOf({ day: '2027-01-04', minute: 14 * 60, lengthMin: 90 }, [1440, 30])
    const d = scheduledDue(had, nine)
    expect([d.reminderMin, d.moreReminders]).toEqual([1440, [30]])
    expect(d.duration).toBe('PT1H30M')
    expect(scheduledDue(had, { ...nine, lengthMin: 45 }).duration).toBe('PT45M')
  })

  it('turns an all-day task timed when dropped on an hour, and back when dropped on a day', () => {
    const allDay = dueSpecOf({ day: '2027-01-04' }, [REMIND_ON_THE_DAY])
    expect(scheduledDue(allDay, nine).reminderMin).toBe(REMIND_ON_TIME)
    const timed = dueSpecOf({ day: '2027-01-04', minute: 600, lengthMin: 60 }, [0, 30])
    const back = scheduledDue(timed, { day: '2027-01-06' })
    expect(back).toEqual({ value: { kind: 'allDay', date: '2027-01-06' } })
  })

  it('keeps reminders across giving and taking a time the way the Due sheet does', () => {
    expect(remindersFor([], false, true)).toEqual([REMIND_ON_TIME])
    expect(remindersFor([REMIND_ON_THE_DAY], false, true)).toEqual([REMIND_ON_TIME])
    expect(remindersFor([30, REMIND_ON_TIME], true, false)).toEqual([])
  })

  it('writes only the line it scheduled, in Android\'s order', () => {
    const doc = decode('---\nid: p\ntype: list\nmodified_at: 2026-01-01T00:00:00Z\n---\n- [ ] keep   me ^a #x\n- [ ] move me ^b !High #y\n')
    const out = encode(scheduleTask(doc, 1, { day: '2027-01-05' }, T0, DEV))
    expect(out).toContain('- [ ] keep   me ^a #x\n')
    expect(out).toContain('- [ ] move me ^b due:2027-01-05 !High #y\n')
  })
})

describe('capture writes what the phone writes', () => {
  const at = { today: '2026-09-09', now: 12 * 60 }

  it('a day, a time, a label and a priority', () => {
    const { task } = capturedTask('buy milk tomorrow 6pm #home !high', at, 'n1')
    const at6 = localInstant('2026-09-10', 18 * 60)
    expect(encodeBlock(task)).toBe(`- [ ] buy milk ^n1 due:${at6}+r0 !High #home`)
  })

  it('a day alone is all day, with no reminder', () => {
    expect(encodeBlock(capturedTask('call the vet friday', at, 'n2').task)).toBe('- [ ] call the vet ^n2 due:2026-09-11')
  })

  it('still takes the file\'s own tokens', () => {
    expect(encodeBlock(capturedTask('pay rent due:2026-09-30 #bills', at, 'n3').task))
      .toBe('- [ ] pay rent ^n3 due:2026-09-30 #bills')
  })

  it('a word that is only a token is a title', () => {
    expect(encodeBlock(capturedTask('Today', at, 'n4').task)).toBe('- [ ] Today ^n4')
  })

  it('appends to the page and leaves the rest alone', () => {
    const doc = decode('---\nid: p\ntype: list\nmodified_at: 2026-01-01T00:00:00Z\n---\n- [ ] odd   spacing ^a\n')
    const out = encode(withCapturedTask(doc, 'dentist 25/12', at, T0, DEV, 'n5').doc)
    expect(out).toContain('- [ ] odd   spacing ^a\n- [ ] dentist ^n5 due:2026-12-25\n')
  })
})
