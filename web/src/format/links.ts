/**
 * `[[Call Bob|^9f1e…]]` — one page pointing at another, written into a block's text. A port of the
 * reading half of `data/format/Links.kt`.
 *
 * The id is not optional: `[[Call Bob]]` is the characters `[[Call Bob]]`, because titles are not
 * unique and a link that quietly picks the wrong "Call Bob" is worse than none. Rendering prefers
 * the target's *current* title and falls back to the stored label when the id resolves to nothing
 * (deleted, or in a workspace this tab has not opened) — drawn as a broken link, still readable.
 */

/** The label may not hold `[`, `]`, `|` or a newline; the id no whitespace either. */
const LINK = /\[\[([^[\]|\n]*)\|\^([^[\]|\s]+)]]/g

export interface Link {
  label: string
  targetId: string
  /** [start, end) of the whole `[[…]]` in the text. */
  start: number
  end: number
}

export function links(text: string): Link[] {
  if (!text.includes('[[')) return []
  return [...text.matchAll(LINK)].map((m) => ({
    label: m[1]!, targetId: m[2]!, start: m.index, end: m.index + m[0].length,
  }))
}

/** A line cut at its links: plain stretches, and links reduced to what they say. */
export type Piece =
  | { text: string }
  | { link: string; text: string; resolved: boolean }

/** What [text] says, link by link. [title] answers "what is this id called now", or null. */
export function pieces(text: string, title: (id: string) => string | null | undefined = () => null): Piece[] {
  const found = links(text)
  if (found.length === 0) return text ? [{ text }] : []
  const out: Piece[] = []
  let at = 0
  for (const l of found) {
    if (l.start > at) out.push({ text: text.slice(at, l.start) })
    const now = title(l.targetId)
    // A target that exists but has no name yet still reads as the stored label.
    out.push({ link: l.targetId, text: now || l.label, resolved: now != null })
    at = l.end
  }
  if (at < text.length) out.push({ text: text.slice(at) })
  return out
}

/** [text] with every link reduced to its words — for a tab title, a breadcrumb, an alt text. */
export function plainLinks(text: string, title?: (id: string) => string | null | undefined): string {
  return pieces(text, title).map((p) => p.text).join('')
}
