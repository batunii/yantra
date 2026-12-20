import { describe, expect, it } from 'vitest'
import { decode, encode } from '../format/pageCodec'
import { withBlockAdded, withBlockDeleted, withBlockRemoved, withBlockSplit, withBlockText, withDraftCommitted, withPageTitle } from './edits'

const now = new Date('2026-09-06T10:00:00Z')
const file = '---\nid: p\ntype: task\nparent: l\nmodified_at: 2026-09-01T00:00:00Z\n---\n# Notes\n\nSome  *spaced*  prose\n\n- a bullet\n- [ ] keep ^k due:2026-09-09\n'

describe('editing a page body', () => {
  it('Backspace on a line emptied on screen takes the line away, though the file still has its words', () => {
    const withLine = encode(withBlockAdded(decode(file), 3, now, 'd', '==uknow=='))
    expect(withLine).toContain('==uknow==')
    const after = encode(withBlockDeleted(decode(withLine), 3, now, 'd'))
    expect(after).not.toContain('uknow')
    expect(after).toContain('- a bullet\n- [ ] keep ^k due:2026-09-09\n')
    // A task line is not a text line: never removed this way.
    const doc = decode(file)
    expect(withBlockDeleted(doc, 3, now, 'd')).toBe(doc)
  })

  it('changes only the line that was edited', () => {
    const next = encode(withBlockText(decode(file), 2, 'a new bullet', now, 'd'))
    expect(next).toContain('Some  *spaced*  prose\n')
    expect(next).toContain('- a new bullet\n- [ ] keep ^k due:2026-09-09\n')
  })

  it('writes nothing when the text did not change', () => {
    const doc = decode(file)
    expect(withBlockText(doc, 1, 'Some  *spaced*  prose', now, 'd')).toBe(doc)
  })

  it('turns a paragraph typed with a marker into that block', () => {
    const doc = withBlockText(decode(file), 1, '# Heading now', now, 'd')
    expect(doc.blocks[1]).toMatchObject({ kind: 'heading', text: 'Heading now' })
    const t = withBlockText(decode(file), 1, '- [ ] a task', now, 'd').blocks[1]!
    expect(t.kind === 'task' && t.title === 'a task' && t.id !== '').toBe(true)
  })

  it('splits on Enter: a heading is followed by prose, a bullet by a bullet', () => {
    let doc = withBlockSplit(decode(file), 0, 'Notes', 'more', now, 'd')
    expect(doc.blocks[1]).toMatchObject({ kind: 'prose', text: 'more' })
    doc = withBlockSplit(decode(file), 2, 'a bul', 'let', now, 'd')
    expect(doc.blocks.slice(2, 4)).toMatchObject([{ kind: 'bullet', text: 'a bul' }, { kind: 'bullet', text: 'let' }])
  })

  it('removes only an empty block on Backspace', () => {
    const doc = decode(file)
    expect(withBlockRemoved(doc, 1, now, 'd')).toBe(doc)
    const emptied = withBlockText(doc, 1, '', now, 'd')
    expect(withBlockRemoved(emptied, 1, now, 'd').blocks).toHaveLength(3)
  })

  it('adds an empty paragraph that survives the round trip', () => {
    const doc = withBlockAdded(decode('---\nid: p\ntype: task\nmodified_at: x\n---\n'), 0, now, 'd')
    expect(decode(encode(doc)).blocks).toMatchObject([{ kind: 'prose', text: '' }])
  })

  it('writes nothing for a new line left empty (Escape on "Write something…")', () => {
    const empty = '---\nid: p\ntype: task\nmodified_at: x\n---\n'
    for (const text of [empty, file]) {
      const doc = decode(text)
      const at = doc.blocks.length
      for (const typed of ['', '   ']) {
        const next = withDraftCommitted(doc, at, typed, now, 'd')
        // The same object is what makes the view skip the write; the bytes are the proof.
        expect(next).toBe(doc)
        expect(encode(next)).toBe(text)
      }
    }
  })

  it('writes a new line once something is typed on it, read as typed', () => {
    const doc = decode('---\nid: p\ntype: task\nmodified_at: x\n---\n')
    expect(withDraftCommitted(doc, 0, 'First words', now, 'd').blocks).toMatchObject([{ kind: 'prose', text: 'First words' }])
    expect(withDraftCommitted(doc, 0, '- a point', now, 'd').blocks).toMatchObject([{ kind: 'bullet', text: 'a point' }])
  })

  it('renames a top-level page in its frontmatter', () => {
    const doc = decode('---\nid: l\ntype: list\ntitle: Old\nmodified_at: x\n---\n')
    expect(encode(withPageTitle(doc, '  New  name ', now, 'd'))).toContain('title: New name\n')
  })
})
