import { useLayoutEffect, useRef, useState } from 'react'
import type { TextBlock as Block } from '../workspace/edits'
import { Inline } from './Inline'
import { Penned } from './Penned'
import { useLinkPicker } from './LinkPicker'
import { Picture } from './ImageBlock'
import { pictureOfItem } from '../format/imageItem'
import type { Workspace } from '../workspace/workspace'

/**
 * One line of a page's body — a paragraph, a heading, a bullet, a numbered item — read until it is
 * clicked and then typed into, as the phone's document mode does: Enter splits the line at the
 * caret, Backspace in an empty line removes it and goes back to the one above, ↑ and ↓ at the ends
 * walk between lines. While typing, the stored text shows, markers and all; off the caret the line
 * reads like the finished page.
 */
export function TextBlock({ ws, block, ordinal, editing, onEdit, onCommit, onSplit, onRemove, onWalk }: {
  /** Where a picture item's file is read from. Without it a picture item shows as its text. */
  ws?: Workspace
  block: Block
  /** A numbered item's number in its run. */
  ordinal: number
  /** Where the caret goes when this line is the one being typed in; null when it is not. */
  editing: 'start' | 'end' | number | null
  onEdit: () => void
  onCommit: (text: string) => void
  onSplit: (before: string, after: string) => void
  onRemove: () => void
  onWalk: (dir: -1 | 1, text: string) => void
}) {
  const kind = block.kind
  const style = { marginLeft: block.indent * 22 }
  const cls = kind === 'heading' ? 'b-heading' : kind === 'bullet' ? 'b-bullet' : kind === 'numbered' ? 'b-numbered' : 'b-prose'

  // A list item that is exactly one picture embed: the marker, then the picture where the words
  // would start. Never a text field — the embed is not something to type into — so it ignores the
  // caret; Backspace or Delete on it (focused by click or Tab) removes the item, ↑/↓ walk past it.
  const picture = ws ? pictureOfItem(block) : null
  if (ws && picture !== null) {
    return (
      <div className={`block ${cls} picture-item`}>
        <div
          className="block-text"
          style={style}
          data-n={kind === 'numbered' ? `${ordinal}.` : undefined}
          tabIndex={0}
          aria-label={kind === 'numbered' ? `Picture, item ${ordinal}` : 'Picture item'}
          onKeyDown={(e) => {
            if (e.key === 'Backspace' || e.key === 'Delete') { e.preventDefault(); onRemove() }
            else if (e.key === 'ArrowUp') { e.preventDefault(); onWalk(-1, block.text) }
            else if (e.key === 'ArrowDown') { e.preventDefault(); onWalk(1, block.text) }
          }}
        >
          <Picture ws={ws} uri={picture} className="in-item" />
        </div>
      </div>
    )
  }

  if (editing === null) {
    const hasPen = block.text.includes('<u>')
    return (
      <Penned
        className={`block ${cls}`}
        pen={hasPen}
        // A click that is a selection, or lands on a link, is not a request to type.
      >
        <div
          className="block-text"
          style={style}
          data-n={kind === 'numbered' ? `${ordinal}.` : undefined}
          onClick={(e) => {
            if ((e.target as HTMLElement).closest('a') || !getSelection()?.isCollapsed) return
            onEdit()
          }}
        >
          {block.text ? <Inline text={block.text} /> : <span className="empty-line">{'\u200b'}</span>}
        </div>
      </Penned>
    )
  }
  return (
    <div className={`block ${cls}`}>
      <div className="block-text" style={style} data-n={kind === 'numbered' ? `${ordinal}.` : undefined}>
        <Field text={block.text} caret={editing} onCommit={onCommit} onSplit={onSplit} onRemove={onRemove} onWalk={onWalk} />
      </div>
    </div>
  )
}

function Field({ text, caret, onCommit, onSplit, onRemove, onWalk }: {
  text: string
  caret: 'start' | 'end' | number
  onCommit: (text: string) => void
  onSplit: (before: string, after: string) => void
  onRemove: () => void
  onWalk: (dir: -1 | 1, text: string) => void
}) {
  const [draft, setDraft] = useState(text)
  const [at, setAt] = useState(0)
  const el = useRef<HTMLTextAreaElement>(null)
  const placeCaret = useRef<number | null>(null)
  const picker = useLinkPicker({
    text: draft, caret: at,
    onPick: (t, caretAt) => { placeCaret.current = caretAt; setDraft(t); setAt(caretAt) },
  })
  const track = (e: { currentTarget: HTMLTextAreaElement }) => setAt(e.currentTarget.selectionStart ?? 0)
  // Set once the key that ended this edit has already saved, so the blur that follows does not.
  const settled = useRef(false)

  useLayoutEffect(() => {
    const t = el.current
    if (!t) return
    t.focus()
    const at = caret === 'start' ? 0 : caret === 'end' ? t.value.length : Math.min(caret, t.value.length)
    t.setSelectionRange(at, at)
  }, []) // eslint-disable-line react-hooks/exhaustive-deps

  useLayoutEffect(() => {
    const t = el.current
    if (!t) return
    t.style.height = '0px'
    t.style.height = t.scrollHeight + 'px'
    if (placeCaret.current !== null) { t.setSelectionRange(placeCaret.current, placeCaret.current); placeCaret.current = null }
  }, [draft])

  return (
    <>
    <textarea
      ref={el}
      className="block-field"
      rows={1}
      value={draft}
      spellCheck
      onChange={(e) => { setDraft(e.target.value.replace(/\n/g, ' ')); track(e) }}
      onSelect={track}
      onBlur={() => { if (!settled.current) onCommit(draft) }}
      onKeyDown={(e) => {
        if (picker.onKeyDown(e)) return
        const t = e.currentTarget
        const start = t.selectionStart, end = t.selectionEnd
        if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
          e.preventDefault()
          settled.current = true
          onSplit(draft.slice(0, start), draft.slice(end))
        } else if (e.key === 'Backspace' && start === 0 && end === 0 && draft.trim() === '') {
          e.preventDefault()
          settled.current = true
          onRemove()
        } else if (e.key === 'Escape') {
          e.preventDefault()
          settled.current = true
          onCommit(text)
        } else if (e.key === 'ArrowUp' && start === 0 && end === 0) {
          e.preventDefault(); settled.current = true; onWalk(-1, draft)
        } else if (e.key === 'ArrowDown' && start === draft.length) {
          e.preventDefault(); settled.current = true; onWalk(1, draft)
        }
      }}
    />
    {picker.list}
    </>
  )
}
