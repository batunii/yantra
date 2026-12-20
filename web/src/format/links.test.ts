import { describe, expect, it } from 'vitest'
import { links, pieces, plainLinks } from './links'

/** Ported from the reading half of `LinksTest.kt`. */
describe('links', () => {
  const id = '9f1e2c3d-4a5b-6c7d-8e9f-0a1b2c3d4e5f'

  it('is its label and its target', () => {
    const text = `See [[Call Bob|^${id}]] before Friday`
    const found = links(text)
    expect(found).toHaveLength(1)
    expect(found[0]!.label).toBe('Call Bob')
    expect(found[0]!.targetId).toBe(id)
    expect(text.slice(found[0]!.start, found[0]!.end)).toBe(`[[Call Bob|^${id}]]`)
  })

  it('keeps two links on one line as two', () => {
    expect(links('[[A|^a]] and [[B|^b]]').map((l) => l.targetId)).toEqual(['a', 'b'])
  })

  it('does not read a bracketed name with no id as a link', () => {
    expect(links('[[Call Bob]]')).toEqual([])
    expect(links('[[Call Bob|9f1e]]')).toEqual([])
    expect(plainLinks('[[Call Bob]]')).toBe('[[Call Bob]]')
  })

  it('claims nothing for an unclosed bracket', () => {
    expect(links(`[[Call Bob|^${id} and then some`)).toEqual([])
  })

  it('reads as the stored label when nothing resolves, and the current title when it does', () => {
    expect(plainLinks(`See [[Call Bob|^${id}]] now`)).toBe('See Call Bob now')
    expect(plainLinks(`See [[Call Bob|^${id}]] now`, () => 'Call Robert')).toBe('See Call Robert now')
  })

  it('says whether each link resolved', () => {
    expect(pieces('a [[X|^x]] b [[Y|^y]]', (i) => (i === 'x' ? 'Ex' : null))).toEqual([
      { text: 'a ' },
      { link: 'x', text: 'Ex', resolved: true },
      { text: ' b ' },
      { link: 'y', text: 'Y', resolved: false },
    ])
  })
})
