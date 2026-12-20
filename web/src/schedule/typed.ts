import { addDays, parseCapture } from './captureParse'
import type { When } from './schedule'

export interface Typed { when: When | null; clear?: boolean }

/**
 * A date typed into a picker. Capture's own grammar, so the two never disagree, read as if it
 * followed a title (the grammar refuses a line that is nothing but a date). Two more words the
 * picker understands and capture does not: "next week" (a week today, the Due sheet's chip) and
 * "none"/"someday"/"no date", which clear.
 */
export function readTyped(text: string, today: string, now: number): Typed | null {
  const t = text.trim().toLowerCase()
  if (!t) return null
  if (t === 'none' || t === 'someday' || t === 'no date' || t === 'clear') return { when: null, clear: true }
  const nextWeek = /(^|\s)next\s+week(?=$|\s)/
  let base: string | undefined
  let rest = t
  if (nextWeek.test(t)) { base = addDays(today, 7); rest = t.replace(nextWeek, ' ').trim() }
  if (!rest) return { when: { day: base! } }
  const c = parseCapture(`x ${rest}`, { today, now, newLists: false })
  // Every word has to have been understood, or this is not a date and should not pretend to be.
  if (c.title !== 'x' || c.labels.length || c.priority || c.list) return null
  if (c.date === undefined && c.time === undefined) return null
  // A lone time gets a day from the grammar (today or tomorrow); "next week 3pm" means next week's.
  const explicit = c.spans.some((s) => s.kind === 'date')
  const day = explicit ? c.date! : base ?? c.date!
  return { when: c.time !== undefined ? { day, minute: c.time } : { day } }
}

/** Time typed on its own: "9", "930", "9:30", "3pm", "15:45". */
export function readTime(text: string): number | null {
  const t = text.trim().toLowerCase().replace(/\s+/g, '')
  const m = /^(\d{1,2})(?::?(\d{2}))?(am|pm|a|p)?$/.exec(t)
  if (!m) return null
  let h = Number(m[1])
  const min = m[2] === undefined ? 0 : Number(m[2])
  if (min > 59) return null
  if (m[3]) {
    if (h < 1 || h > 12) return null
    const pm = m[3].startsWith('p')
    h = pm ? (h === 12 ? 12 : h + 12) : (h === 12 ? 0 : h)
  } else if (h > 23) return null
  return h * 60 + min
}

