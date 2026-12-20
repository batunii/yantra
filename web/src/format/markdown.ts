/**
 * Inline emphasis — a port of `data/format/Markdown.kt`.
 *
 * Not a markdown parser. It finds the runs of emphasis in one line and says where their markers and
 * their words are, which is what both a renderer and a marker-stripper need. Block structure is the
 * page codec's job; this only ever looks at the inside of a line.
 */

export type Kind = 'code' | 'bold' | 'italic' | 'boldItalic' | 'highlight' | 'underline'

/**
 * The two *marks*: `==highlight==` and `<u>underline</u>`. They draw something beside the letters
 * (a highlighter band, a pen line) rather than restyling them, and — unlike emphasis — every one of
 * them unwraps, nested or not. See `Markdown.kt`.
 */
export const isMark = (k: Kind): boolean => k === 'highlight' || k === 'underline'

/** One run: [outerStart, outerEnd) includes the markers, [innerStart, innerEnd) is the text. */
export interface Run {
  kind: Kind
  outerStart: number
  outerEnd: number
  innerStart: number
  innerEnd: number
}

/**
 * `***both***` needs its own pattern and has to be tried first: the bold pattern would otherwise
 * match `***both**` — two markers at the front, two at the back — leaving a stray asterisk and an
 * unmatched closing pair.
 */
const BOLD_ITALIC = /\*\*\*(?=\S)([\s\S]+?)(?<=\S)\*\*\*/g
const BOLD = /\*\*(?=\S)([\s\S]+?)(?<=\S)\*\*/g
const ITALIC = /(?<!\*)\*(?=\S)([^*]+?)(?<=\S)\*(?!\*)/g
const CODE = /`(?=\S)([^`]+?)(?<=\S)`/g

/**
 * The marks. Like emphasis, the words must not start or end on a space, so `x == y == z` is a
 * comparison and not a highlight; `=` is excluded from the edges too, or `=====` would be a
 * highlighted equals sign.
 */
const HIGHLIGHT = /==(?=[^\s=])([\s\S]+?)(?<=[^\s=])==/g
const UNDERLINE = /<u>(?=\S)([\s\S]+?)(?<=\S)<\/u>/g

/** Every emphasis run and mark in [text], nested ones included, in the order they start. */
export function runs(text: string): Run[] {
  const emphasis = runsIn(text, 0, text.length)
  // Stable sort: on a shared start the emphasis (found first) stays first, as in Kotlin.
  return [...emphasis, ...marksIn(text, emphasis)].sort((a, b) => a.outerStart - b.outerStart)
}

/**
 * Highlights and underlines, found after emphasis and without its claims, so a mark can wrap
 * emphasis and emphasis can wrap a mark. Code spans are masked first — inside backticks `==` is
 * content — and the mask keeps the length, so every offset is an offset in [text].
 */
function marksIn(text: string, emphasis: Run[]): Run[] {
  if (!text.includes('==') && !text.includes('<u>')) return []
  const chars = [...text.split('')]
  for (const r of emphasis) if (r.kind === 'code') for (let i = r.outerStart; i < r.outerEnd; i++) chars[i] = '\u0001'
  const masked = chars.join('')
  const found: Run[] = []
  const scan = (pattern: RegExp, open: number, close: number, kind: Kind) => {
    pattern.lastIndex = 0
    for (const m of masked.matchAll(pattern)) {
      const start = m.index
      const end = start + m[0].length
      found.push({ kind, outerStart: start, outerEnd: end, innerStart: start + open, innerEnd: end - close })
    }
  }
  scan(HIGHLIGHT, 2, 2, 'highlight')
  scan(UNDERLINE, 3, 4, 'underline')
  return found
}

/**
 * The runs a reader sees with their markers taken out: every mark, and the outermost run of each
 * emphasis nesting. One answer for [plain] and for [spans], so the two cannot disagree.
 */
export function unwrapped(rs: Run[]): Run[] {
  const emphasis = rs.filter((r) => !isMark(r.kind))
  return rs.filter((r) => isMark(r.kind) || !emphasis.some((o) =>
    o !== r && o.outerStart <= r.outerStart && r.outerEnd <= o.outerEnd))
}

/** Which characters of [text] are markers [unwrapped] takes out. */
function removedMarkers(text: string, rs: Run[]): boolean[] {
  const gone = new Array<boolean>(text.length).fill(false)
  for (const r of unwrapped(rs)) {
    for (let i = r.outerStart; i < r.innerStart; i++) gone[i] = true
    for (let i = r.innerEnd; i < r.outerEnd; i++) gone[i] = true
  }
  return gone
}

function runsIn(text: string, from: number, to: number): Run[] {
  if (to - from < 3) return []
  const slice = text.slice(from, to)
  const found: Run[] = []
  // Claimed characters, so `*italic*` cannot match the inner asterisks of `**bold**`, and code
  // spans win over anything that looks like emphasis inside them.
  const claimed = new Array<boolean>(slice.length).fill(false)

  const scan = (pattern: RegExp, markerLength: number, kind: Kind) => {
    pattern.lastIndex = 0
    for (const match of slice.matchAll(pattern)) {
      const start = match.index
      const end = start + match[0].length // exclusive
      let taken = false
      for (let i = start; i < end; i++) if (claimed[i]) { taken = true; break }
      if (taken) continue
      const innerStart = start + markerLength
      const innerEnd = end - markerLength
      if (innerEnd <= innerStart) continue
      for (let i = start; i < end; i++) claimed[i] = true
      found.push({
        kind,
        outerStart: from + start,
        outerEnd: from + end,
        innerStart: from + innerStart,
        innerEnd: from + innerEnd,
      })
      // Inside a code span the markers are content; anywhere else they are markers.
      if (kind !== 'code') found.push(...runsIn(text, from + innerStart, from + innerEnd))
    }
  }

  // Longest marker first: *** before **, ** before *, or each pattern eats part of a longer pair
  // and leaves the remainder stranded.
  scan(CODE, 1, 'code')
  scan(BOLD_ITALIC, 3, 'boldItalic')
  scan(BOLD, 2, 'bold')
  scan(ITALIC, 1, 'italic')
  return found
}

/**
 * [text] with its emphasis markers taken out and nothing put in their place.
 *
 * Only the outermost run of a nesting is unwrapped, matching what a renderer does: a surface that
 * strips more than the renderer would is showing a different title from the one beside it.
 */
export function plain(text: string): string {
  const rs = runs(text)
  if (rs.length === 0) return text
  const gone = removedMarkers(text, rs)
  let out = ''
  for (let i = 0; i < text.length; i++) if (!gone[i]) out += text[i]
  return out
}

/** A rendering tree: nested spans with their emphasis, markers removed. */
export type Span = { text: string } | { kind: Kind; children: Span[] }

/**
 * [text] as spans ready to draw.
 *
 * **Only the outermost run of a nesting is unwrapped, and the inner one keeps its markers.** That
 * looks like a shortcut and is the opposite: `InlineText.stripEmphasis` on Android does exactly
 * this, so `**a *b* c**` is drawn bold with the asterisks around `b` still visible, and
 * [plain] leaves those same asterisks behind. A renderer that went one level deeper would show a
 * different string from the one the stripper produces for a widget or a notification — and the two
 * sitting side by side disagreeing about a task's name is the failure both are written to avoid.
 *
 * The last test in the suite pins that: what this draws is character-for-character what [plain]
 * returns.
 */
export function spans(text: string): Span[] {
  const rs = runs(text)
  if (rs.length === 0) return text ? [{ text }] : []
  const gone = removedMarkers(text, rs)
  // Longest first on a shared start, so the outer of two runs opening together contains the other.
  const shown = unwrapped(rs).sort((a, b) => a.outerStart - b.outerStart || b.outerEnd - a.outerEnd)
  const words = (from: number, to: number) => {
    let out = ''
    for (let i = from; i < to; i++) if (!gone[i]) out += text[i]
    return out
  }

  // A run crossing the end of the one it starts inside (`==a **b== c**`) is cut there; its own
  // closing markers are still taken out, so what is drawn is still exactly what [plain] says.
  const build = (from: number, to: number, pool: Run[]): Span[] => {
    const out: Span[] = []
    let at = from
    for (const r of pool) {
      if (r.outerStart < at || r.outerStart >= to) continue
      const before = words(at, r.outerStart)
      if (before) out.push({ text: before })
      const innerEnd = Math.min(r.innerEnd, to)
      const inside = pool.filter((o) => o !== r && o.outerStart >= r.innerStart && o.outerStart < innerEnd)
      const children = build(r.innerStart, innerEnd, inside)
      out.push({ kind: r.kind, children })
      at = Math.min(r.outerEnd, to)
    }
    const after = words(at, to)
    if (after) out.push({ text: after })
    return out
  }
  return build(0, text.length, shown)
}
