import { useContext, useEffect, useRef, useState } from 'react'
import type { KeyboardEvent, ReactNode } from 'react'
import { encodeLink, linkDraft } from '../format/links'
import { noLinkTargets } from '../workspace/linkTargets'
import type { LinkTarget } from '../workspace/linkTargets'
import { Links } from './Inline'
import { Bhupura } from './Bhupura'

/**
 * The `[[` picker — the phone's `LinkSuggestions`, for a field typed with a keyboard.
 *
 * A link needs an id and nobody types one, so this is the only way a link gets made. It is open
 * while the caret is inside an unclosed `[[` (`Links.draft`), offers the tasks whose titles hold
 * what has been typed since, and narrows as you type. ↑ and ↓ move through them, Enter (or a click)
 * writes `[[Title|^id]]` in place of the half-typed name with the caret after the brackets, and
 * Escape closes it and leaves the text as typed — reopened only by a new `[[`.
 *
 * Nothing at all is drawn when no link is being written. With nothing to offer it says so in the
 * phone's words rather than offering to make something: a link that names nothing has nowhere to
 * point.
 *
 * [exclude] is the task whose own title is being typed, which never offers itself.
 */
export function useLinkPicker({ text, caret, exclude, onPick }: {
  text: string
  caret: number
  exclude?: string[]
  /** The field's new text, and where its caret goes. */
  onPick: (text: string, caret: number) => void
}): { onKeyDown: (e: KeyboardEvent) => boolean; list: ReactNode } {
  const world = useContext(Links)
  const draft = world.targets ? linkDraft(text, caret) : null
  const [dismissed, setDismissed] = useState<number | null>(null)
  const [active, setActive] = useState(0)
  const open = draft !== null && draft.start !== dismissed
  const results: LinkTarget[] = open && world.targets ? world.targets(draft.query, exclude ?? []) : []
  const query = draft?.query
  useEffect(() => { setActive(0) }, [query])
  // A `[[` that was closed with Escape and then deleted lets the next one open again.
  useEffect(() => { if (dismissed !== null && draft?.start !== dismissed) setDismissed(null) }, [draft?.start, dismissed])
  const listRef = useRef<HTMLDivElement>(null)
  useEffect(() => {
    listRef.current?.querySelector<HTMLElement>('[aria-selected="true"]')?.scrollIntoView({ block: 'nearest' })
  }, [active])

  const pick = (t: LinkTarget) => {
    if (!draft) return
    const written = encodeLink(t.title, t.id)
    onPick(text.slice(0, draft.start) + written + text.slice(draft.end), draft.start + written.length)
  }

  const onKeyDown = (e: KeyboardEvent): boolean => {
    if (!open || e.nativeEvent.isComposing) return false
    if (e.key === 'Escape') {
      e.preventDefault(); e.stopPropagation()
      setDismissed(draft.start)
      return true
    }
    if (results.length === 0) return false
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault()
      const n = results.length
      setActive((a) => (a + (e.key === 'ArrowDown' ? 1 : n - 1)) % n)
      return true
    }
    if (e.key === 'Enter' || e.key === 'Tab') {
      e.preventDefault()
      pick(results[Math.min(active, results.length - 1)]!)
      return true
    }
    return false
  }

  const list = !open ? null : (
    <div className="link-picker" role="listbox" aria-label="Link to a task" ref={listRef}>
      {results.length === 0 ? (
        <p className="link-picker-empty">{noLinkTargets(draft.query)}</p>
      ) : results.map((t, i) => (
        <button
          key={t.id}
          type="button"
          role="option"
          aria-selected={i === active}
          className={i === active ? 'link-option on' : 'link-option'}
          // Down, not click: the field must not lose the caret (and commit) before the pick lands.
          onMouseDown={(e) => { e.preventDefault(); pick(t) }}
          onMouseEnter={() => setActive(i)}
        >
          <Bhupura state="open" size={16} />
          <span className="link-option-title">{t.title}</span>
        </button>
      ))}
    </div>
  )
  return { onKeyDown, list }
}
