import { describe, expect, it } from 'vitest'
import { mergePage } from './merge'

/**
 * Ported case for case from Android's `TwoPeopleOnOneTaskTest.kt`. Every case runs from both
 * devices' points of view and the two results must be the same file — a merge that answers
 * differently depending on who runs it has not merged anything.
 */

const page = (stamp: string, device: string, body: string) => [
  '---',
  'id: 7f754074-778a-4d6c-b359-61a2d821116d',
  'type: task',
  'parent: e9e70341-47b3-4f1b-975c-74d109c58f8e',
  `modified_at: ${stamp}`,
  `device: ${device}`,
  '---',
  body,
].join('\n')

function bothWays(base: string, mine: string, theirs: string): string {
  const here = mergePage(base, mine, theirs)
  const there = mergePage(base, theirs, mine)
  expect(there, 'the two devices resolved the same conflict differently').toBe(here)
  return here!
}

const A = '- [ ] Alpha ^2b69047e-6173-4637-9055-129c157d361a'
const B = '- [ ] Bravo ^a2d00125-686e-40c7-ada7-5a5e4a446521'
const C = '- [ ] Charlie ^f40f069a-efd2-4654-a54a-006f9f5518dc'
const titles = (merged: string) => merged.split('\n').filter((l) => l.startsWith('- ['))
  .map((l) => l.slice(l.indexOf('] ') + 2).split(' ^')[0])

describe('mergePage', () => {
  it('keeps two notes added at once', () => {
    const merged = bothWays(
      page('2026-09-24T09:00:00.000Z', 'sm-s921b', ''),
      page('2026-09-24T09:31:00.000Z', 'sm-s921b', 'Asked legal about the contract'),
      page('2026-09-24T09:30:00.000Z', 'pixel-8', 'Chased the invoice'),
    )
    expect(merged).toContain('Asked legal about the contract')
    expect(merged).toContain('Chased the invoice')
  })

  it('agrees on an order when both were written in the same millisecond', () => {
    const merged = bothWays(
      page('2026-09-24T09:00:00.000Z', 'sm-s921b', ''),
      page('2026-09-24T09:30:00.000Z', 'sm-s921b', 'Asked legal about the contract'),
      page('2026-09-24T09:30:00.000Z', 'pixel-8', 'Chased the invoice'),
    )
    expect(merged).toContain('Asked legal about the contract')
    expect(merged).toContain('Chased the invoice')
  })

  it('keeps two subtasks added at once', () => {
    const merged = bothWays(
      page('2026-09-24T09:00:00.000Z', 'sm-s921b', '- [ ] Pay the invoice ^2b69047e-6173-4637-9055-129c157d361a'),
      page('2026-09-24T09:31:00.000Z', 'sm-s921b', '- [ ] Pay the invoice ^2b69047e-6173-4637-9055-129c157d361a\n- [ ] Ask legal ^a2d00125-686e-40c7-ada7-5a5e4a446521'),
      page('2026-09-24T09:30:00.000Z', 'pixel-8', '- [ ] Pay the invoice ^2b69047e-6173-4637-9055-129c157d361a\n- [ ] Chase the invoice ^f40f069a-efd2-4654-a54a-006f9f5518dc'),
    )
    expect(merged).toContain('Ask legal')
    expect(merged).toContain('Chase the invoice')
    expect(merged).toContain('Pay the invoice')
  })

  it('still has a loser when both edited one note', () => {
    const merged = bothWays(
      page('2026-09-24T09:00:00.000Z', 'sm-s921b', 'Draft the reply'),
      page('2026-09-24T09:31:00.000Z', 'sm-s921b', 'Draft the reply by Friday'),
      page('2026-09-24T09:30:00.000Z', 'pixel-8', 'Draft the reply today'),
    )
    expect(merged).toContain('Draft the reply by Friday')
    expect(merged).not.toContain('Draft the reply today')
  })

  it('keeps an edit only one side made', () => {
    const merged = bothWays(
      page('2026-09-24T09:00:00.000Z', 'sm-s921b', 'Draft the reply'),
      page('2026-09-24T09:31:00.000Z', 'sm-s921b', 'Draft the reply by Friday'),
      page('2026-09-24T09:30:00.000Z', 'pixel-8', 'Draft the reply'),
    )
    expect(merged).toContain('Draft the reply by Friday')
  })

  it('keeps a reorder through a later edit from somebody who did not reorder', () => {
    const merged = bothWays(
      page('2026-09-24T09:00:00.000Z', 'sm-s921b', `${A}\n${B}\n${C}`),
      page('2026-09-24T09:30:00.000Z', 'sm-s921b', `${C}\n${A}\n${B}`),
      page('2026-09-24T09:31:00.000Z', 'pixel-8', `${A}\n${B.replace('[ ]', '[x]')}\n${C}`),
    )
    expect(titles(merged)).toEqual(['Charlie', 'Alpha', 'Bravo'])
    expect(merged).toContain('- [x] Bravo')
  })

  it('keeps a reorder made last', () => {
    expect(titles(bothWays(
      page('2026-09-24T09:00:00.000Z', 'sm-s921b', `${A}\n${B}\n${C}`),
      page('2026-09-24T09:31:00.000Z', 'sm-s921b', `${C}\n${A}\n${B}`),
      page('2026-09-24T09:30:00.000Z', 'pixel-8', `${A}\n${B.replace('[ ]', '[x]')}\n${C}`),
    ))).toEqual(['Charlie', 'Alpha', 'Bravo'])
  })

  it('does not mistake an addition for a move', () => {
    const D = '- [ ] Delta ^0c1d2e3f-0000-4000-8000-000000000001'
    expect(titles(bothWays(
      page('2026-09-24T09:00:00.000Z', 'sm-s921b', `${A}\n${B}\n${C}`),
      page('2026-09-24T09:30:00.000Z', 'sm-s921b', `${C}\n${A}\n${B}`),
      page('2026-09-24T09:31:00.000Z', 'pixel-8', `${A}\n${B}\n${C}\n${D}`),
    ))).toEqual(['Charlie', 'Alpha', 'Bravo', 'Delta'])
  })

  it('settles two different reorders by the later page', () => {
    expect(titles(bothWays(
      page('2026-09-24T09:00:00.000Z', 'sm-s921b', `${A}\n${B}\n${C}`),
      page('2026-09-24T09:30:00.000Z', 'sm-s921b', `${C}\n${A}\n${B}`),
      page('2026-09-24T09:31:00.000Z', 'pixel-8', `${B}\n${A}\n${C}`),
    ))).toEqual(['Bravo', 'Alpha', 'Charlie'])
  })

  it('declines without a base', () => {
    expect(mergePage(null, page('2026-09-24T09:00:00.000Z', 'a', 'x'), page('2026-09-24T09:00:00.000Z', 'b', 'y'))).toBeNull()
  })
})
