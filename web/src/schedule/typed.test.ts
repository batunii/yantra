import { describe, expect, it } from 'vitest'
import { readTime, readTyped } from './typed'

describe('a date typed into a picker', () => {
  const today = '2026-12-20' // a Sunday
  const now = 13 * 60

  it('reads what capture reads', () => {
    expect(readTyped('tomorrow 3pm', today, now)).toEqual({ when: { day: '2026-12-21', minute: 900 } })
    expect(readTyped('fri', today, now)).toEqual({ when: { day: '2026-12-25' } })
    expect(readTyped('25/12', today, now)).toEqual({ when: { day: '2026-12-25' } })
    expect(readTyped('9am', today, now)).toEqual({ when: { day: '2026-12-21', minute: 540 } })
  })

  it('knows next week and clearing, which capture does not', () => {
    expect(readTyped('next week', today, now)).toEqual({ when: { day: '2026-12-27' } })
    expect(readTyped('next week 9:30am', today, now)).toEqual({ when: { day: '2026-12-27', minute: 570 } })
    expect(readTyped('someday', today, now)).toEqual({ when: null, clear: true })
  })

  it('refuses anything it did not wholly understand', () => {
    expect(readTyped('tomorrow-ish', today, now)).toBeNull()
    expect(readTyped('lunch tomorrow', today, now)).toBeNull()
    expect(readTyped('#home', today, now)).toBeNull()
  })

  it('reads a time on its own', () => {
    expect(['9', '930', '9:30', '3pm', '12am', '12pm', '15:45', '25', '9:75'].map(readTime))
      .toEqual([540, 570, 570, 900, 0, 720, 945, null, null])
  })
})
