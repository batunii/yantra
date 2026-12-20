import { parseBlock } from '../format/pageCodec'
import type { Block, PageDoc } from '../format/pageDoc'
import { normalizeIndents } from './workspace'

/**
 * Editing a page's body, the way the phone's document mode does: a block's text is typed into,
 * Enter splits it, Backspace on an empty one takes it away.
 *
 * Every function here returns a new document with `raw` cleared on exactly the blocks it changed,
 * so the codec writes every other line back byte for byte.
 */

/** The kinds whose whole content is a line of text someone types into. */
export type TextBlock = Extract<Block, { kind: 'prose' | 'heading' | 'bullet' | 'numbered' }>

export function isTextBlock(b: Block | undefined): b is TextBlock {
  return !!b && (b.kind === 'prose' || b.kind === 'heading' || b.kind === 'bullet' || b.kind === 'numbered')
}

const stamp = (doc: PageDoc, blocks: Block[], now: Date, device: string): PageDoc =>
  ({ ...doc, blocks, modifiedAt: now.toISOString(), device })

/**
 * What a typed line becomes. Text typed into a plain paragraph that starts with a block's own
 * marker (`# `, `- `, `1. `, `- [ ] `) becomes that block, as `becomeBlock` does on the phone; in
 * any other block the text is just its text.
 */
export function blockFromTyped(was: TextBlock, typed: string, newId: () => string = () => crypto.randomUUID()): Block {
  if (was.kind === 'prose' && /^(# |- |\d+\. )/.test(typed)) {
    const b = parseBlock(typed)
    if (b.kind === 'task') return { ...b, id: b.id || newId(), indent: was.indent, raw: undefined }
    return { ...b, indent: was.indent, raw: undefined }
  }
  return { ...was, text: typed, raw: undefined }
}

/** Replace one text block's text. Returns [doc] itself when nothing changed. */
export function withBlockText(doc: PageDoc, index: number, typed: string, now: Date, device: string): PageDoc {
  const b = doc.blocks[index]
  if (!isTextBlock(b)) throw new Error(`block ${index} is not text`)
  const next = blockFromTyped(b, typed)
  if (next.kind === b.kind && 'text' in next && next.text === b.text) return doc
  const blocks = [...doc.blocks]
  blocks[index] = next
  return stamp(doc, blocks, now, device)
}

/**
 * Enter in the middle of a block: it keeps what was before the caret and a new block below takes
 * what was after. A heading is followed by a paragraph; a list item continues the list. Same depth.
 */
export function withBlockSplit(doc: PageDoc, index: number, before: string, after: string, now: Date, device: string): PageDoc {
  const b = doc.blocks[index]
  if (!isTextBlock(b)) throw new Error(`block ${index} is not text`)
  const blocks = [...doc.blocks]
  blocks[index] = blockFromTyped(b, before)
  const kind = b.kind === 'heading' ? 'prose' : b.kind
  blocks.splice(index + 1, 0, { kind, text: after, indent: b.indent } as Block)
  return stamp(doc, blocks, now, device)
}

/**
 * Backspace at the start of an empty block: it goes, and so does any indent left dangling under it.
 * Only an empty one — a block with words in it is never removed by a key that looks like it deletes
 * one character.
 */
export function withBlockRemoved(doc: PageDoc, index: number, now: Date, device: string): PageDoc {
  const b = doc.blocks[index]
  if (!isTextBlock(b) || b.text.trim() !== '') return doc
  const blocks = [...doc.blocks]
  blocks.splice(index, 1)
  return stamp(doc, normalizeIndents(blocks), now, device)
}

/**
 * Backspace on a line its text was all deleted from: the line goes. The emptying was only ever on
 * screen — the file still holds the words — so this clears and removes in one write; removing
 * alone refused a line that was not empty in the file, and the deleted words came back.
 */
export function withBlockDeleted(doc: PageDoc, index: number, now: Date, device: string): PageDoc {
  if (!isTextBlock(doc.blocks[index])) return doc
  return withBlockRemoved(withBlockText(doc, index, '', now, device), index, now, device)
}

/**
 * A new paragraph at [at] holding [typed] — what a new line becomes once something was written on
 * it (the "Write something…" line of an empty page, or a click under the last line). Read as any
 * typed line is: `- ` makes a bullet, `# ` a heading.
 */
export function withBlockAdded(doc: PageDoc, at: number, now: Date, device: string, typed = ''): PageDoc {
  const blocks = [...doc.blocks]
  const fresh: TextBlock = { kind: 'prose', text: '', indent: 0 }
  blocks.splice(Math.max(0, Math.min(at, blocks.length)), 0, typed ? blockFromTyped(fresh, typed) : fresh)
  return stamp(doc, normalizeIndents(blocks), now, device)
}

/**
 * A new line left without a word on it — Escape, a click away, an arrow out — is not written. The
 * line exists on screen only while it is being typed in; returning [doc] itself is what tells the
 * caller there is nothing to save, so the file stays byte for byte as it was and no commit is made.
 */
export function withDraftCommitted(doc: PageDoc, at: number, typed: string, now: Date, device: string): PageDoc {
  if (typed.trim() === '') return doc
  return withBlockAdded(doc, at, now, device, typed)
}

/** A top-level page's own name, which lives in its frontmatter. A nested page's lives on its line. */
export function withPageTitle(doc: PageDoc, title: string, now: Date, device: string): PageDoc {
  const t = title.replace(/\s+/g, ' ').trim()
  if (!t || t === doc.title) return doc
  return { ...doc, title: t, modifiedAt: now.toISOString(), device }
}
