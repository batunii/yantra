import { describe, expect, it } from 'vitest'
import { completedVariant } from './filter'
import type { Filter } from './filter'

describe('a rule\'s finished half (completedVariant)', () => {
  it('flips the not-done clause, wherever it sits', () => {
    const today: Filter = { kind: 'all', filters: [{ kind: 'type', value: 'task' } as Filter, { kind: 'done', value: false }] }
    expect(completedVariant(today)).toEqual({ kind: 'all', filters: [{ kind: 'type', value: 'task' }, { kind: 'done', value: true }] })
  })
  it('is nothing for a rule that already admits finished tasks', () => {
    expect(completedVariant({ kind: 'all', filters: [] })).toBeNull()
    expect(completedVariant({ kind: 'done', value: true })).toBeNull()
  })
  it('is nothing for a list of started tasks', () => {
    expect(completedVariant({ kind: 'all', filters: [{ kind: 'done', value: false }, { kind: 'in_progress', value: true }] })).toBeNull()
  })
})
