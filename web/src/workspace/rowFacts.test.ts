import { describe, expect, it } from 'vitest'
import { metaTaskOf, viewContext, defaultLabelColour, SWATCHES } from './rowFacts'
import type { TaskBlock } from './workspace'
import type { Filter } from '../filter/filter'

/** The two `RowContext` cases of `RowMetaTest.kt`, against the laptop's own inputs. */

const now = new Date(2026, 11, 20, 12, 0)
const today = '2026-12-20'

describe('reading a view', () => {
  it('Today says no Today, and a list page says no list', () => {
    const rule: Filter = { kind: 'all', filters: [{ kind: 'prop', defId: 'builtin-due', op: 'lte', dateRel: 'today_end' }] }
    const c = viewContext(rule, { now, me: 'batunii' })
    expect(c.listedUnder).toBe(today)
    expect(c.showList).toBe(true)
    expect(c.me).toBe('batunii')

    const l = viewContext(null, { now })
    expect(l.listedUnder).toBeUndefined()
    expect(l.showList).toBe(false)
  })

  it('a tag or a person the rule pins on every row goes unsaid', () => {
    const rule: Filter = { kind: 'all', filters: [
      { kind: 'has_label', labelId: ':label:work' },
      { kind: 'prop', defId: 'builtin-assignee', op: 'eq', text: 'sai' },
    ] }
    const c = viewContext(rule, { now })
    expect(c.hiddenTagIds).toEqual([':label:work'])
    expect(c.showPerson).toBe(false)
  })
})

describe("a row's facts", () => {
  it('are read off the task line', () => {
    const at = new Date(2026, 11, 20, 9, 30)
    const task: TaskBlock = {
      kind: 'task', id: 't', title: 'x', status: 'open', indent: 0,
      due: { value: { kind: 'at', instant: at.toISOString() } },
      assignee: 'sai', labels: ['home'],
    }
    const t = metaTaskOf(task, { list: 'Errands', listColour: 'Teal', workspaceId: 'ws' })
    expect(t.due).toBe(today)
    expect(t.dueTime).toBe(9 * 60 + 30)
    expect(t.assignee).toBe('sai')
    expect(t.tags!.map((x) => x.name)).toEqual(['home'])
    expect(t.listColour).toBe(0xFF00948E)
  })

  it("a tag nobody coloured wears the phone's seed for its name", () => {
    const light = SWATCHES.map((s) => s.light)
    expect(light).toContain(defaultLabelColour('reading'))
    expect(defaultLabelColour('Reading ')).toBe(defaultLabelColour('reading'))
  })
})
