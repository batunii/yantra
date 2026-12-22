import { IMAGE } from './pageCodec'
import type { Block } from './pageDoc'

/**
 * A list item that *is* a picture: `- ![[image:<id>]]` or `3. ![[image:<id>]]`. The codec reads it
 * as an ordinary bullet or numbered line whose text is the embed (so it round-trips untouched); this
 * says whether that text is exactly one embed, and which picture. Anything more — words around it,
 * two embeds, a stray space — is text, as it always was.
 */
export function imageItemId(text: string): string | null {
  const m = IMAGE.exec(text)
  return m ? m[1]! : null
}

/** The picture a bullet or numbered block stands for, or null when it is not a picture item. */
export function pictureOfItem(b: Block | undefined): string | null {
  if (!b || (b.kind !== 'bullet' && b.kind !== 'numbered')) return null
  return imageItemId(b.text)
}
