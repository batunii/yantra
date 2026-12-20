/**
 * Event lines (`@ <when> <title> <tokens…>`), read for display only.
 *
 * `PageCodec.kt` models these as `EventRef`; this port keeps them as prose holding the line, which
 * is byte-safe (prose renders as its own text) but meant every calendar block showed up as a raw
 * `@ 2026-10-02T15:00/PT1H ^e577… for:f146…` line. This reads enough of one to draw it — the
 * when, the title, and the task a time block is `for:` — and nothing writes through it.
 */

export interface EventLine {
  /** The local start, `2026-10-02` or `2026-10-02T15:00`. */
  start: string
  /** `PT1H`, or an inclusive end, as written after the slash. */
  span?: string
  allDay: boolean
  title: string
  id?: string
  /** The task this is a time block for. */
  forTask?: string
}

const WHEN = /^(\d{4}-\d{2}-\d{2}(?:T\d{2}:\d{2}(?::\d{2}(?:\.\d+)?)?)?)(?:\/(\S+?))?(?:\[[^\]\s]+])?$/
const TOKEN = /^(\^|rrule:|for:|series:|loc:|col:|ext:|by:|remind:|!|@|#)\S/

/** Whether [text] — a block's text, indent already taken off — is an event line. */
export function isEventLine(text: string): boolean {
  return parseEventLine(text) !== null
}

export function parseEventLine(text: string): EventLine | null {
  if (!text.startsWith('@ ')) return null
  const words = text.slice(2).trim().split(' ').filter((w) => w !== '')
  const when = WHEN.exec(words[0] ?? '')
  if (!when) return null
  const rest = words.slice(1)
  let id: string | undefined
  let forTask: string | undefined
  while (rest.length > 0) {
    const w = rest[rest.length - 1]!
    if (w.includes(']]') || !(TOKEN.test(w) || w === 'cancelled')) break
    if (w.startsWith('^') && id === undefined) id = w.slice(1)
    else if (w.startsWith('for:')) forTask = w.slice(4)
    rest.pop()
  }
  const start = when[1]!
  return { start, span: when[2], allDay: !start.includes('T'), title: rest.join(' '), id, forTask }
}
