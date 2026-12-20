import { useLayoutEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { Inline } from './Inline'
import { Bhupura } from './Bhupura'
import { FocusChip } from './Focus'
import type { TaskStatus } from '../format/pageDoc'

/**
 * The top of every page: the bar (back key, the trail of where this page sits) and under it the
 * page's own glyph and name. The phone's `PageBar` + `PageHeaderBlock`, one component for lists,
 * smart lists and task pages alike.
 *
 * The trail is the workspace's name, then the page's ancestors, root first — "Personal / Yantra" —
 * cut to "… / a / b" past three. On the laptop a step of it can be clicked, which the phone has no
 * room for. The back key goes up to the parent; browser Back walks history.
 */
export interface Crumb { id?: string; name: string }

export function PageHeader({ trail, onBack, onCrumb, kicker, title, editable, onRename, glyph, children }: {
  trail: Crumb[]
  onBack?: () => void
  onCrumb?: (id: string) => void
  /** A small label above the name, e.g. "Smart view". */
  kicker?: string
  /** The name as stored (a link in it collapses to its words). Empty reads "Untitled". */
  title: string
  editable: boolean
  onRename?: (text: string) => void
  /** A task page's own glyph: ticks the task's line in its parent. */
  glyph?: { status: TaskStatus; taskId: string; onToggle: () => void }
  /** Under the name: progress, a count. */
  children?: ReactNode
}) {
  const shown = trail.length <= 3 ? trail : [{ name: '…' }, ...trail.slice(-2)]
  return (
    <header className="page-head">
      <div className="page-bar">
        {onBack ? (
          <button className="nav-circle" onClick={onBack} aria-label="Back" title="Back (Alt+←)">
            <svg width="20" height="20" viewBox="0 0 20 20" aria-hidden focusable="false">
              <path d="M12.5 4.5 L7 10 L12.5 15.5" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
            </svg>
          </button>
        ) : <span className="nav-spacer" />}
        <nav className="trail" aria-label="Where this page is">
          {shown.map((c, i) => (
            <span key={i}>
              {i > 0 && <span className="trail-sep">/</span>}
              {c.id && onCrumb && i < shown.length - 1
                ? <button className="crumb" onClick={() => onCrumb(c.id!)}>{c.name}</button>
                : <span className={i === shown.length - 1 ? 'crumb here' : 'crumb'}>{c.name}</span>}
            </span>
          ))}
        </nav>
        <span className="nav-spacer" />
      </div>

      {kicker && <p className="mono kicker">{kicker}</p>}
      <div className="page-name">
        {glyph && (
          <button
            className="tick page-tick"
            aria-label={glyph.status === 'done' ? 'Mark not done' : 'Complete'}
            onClick={glyph.onToggle}
          >
            <Bhupura state={glyph.status} size={26} />
          </button>
        )}
        <PageTitle text={title} editable={editable} onRename={onRename} />
      </div>
      {glyph && glyph.status !== 'done' && <div className="page-chips"><FocusChip taskId={glyph.taskId} /></div>}
      {children}
    </header>
  )
}

/**
 * The name, read as words until it is clicked, then the stored text in a field. Enter or leaving
 * the field saves; Escape abandons; an unchanged name writes nothing.
 */
function PageTitle({ text, editable, onRename }: { text: string; editable: boolean; onRename?: (t: string) => void }) {
  const [draft, setDraft] = useState<string | null>(null)
  const field = useRef<HTMLTextAreaElement>(null)

  useLayoutEffect(() => {
    const el = field.current
    if (!el) return
    el.style.height = '0px'
    el.style.height = el.scrollHeight + 'px'
  }, [draft])

  if (draft === null || !editable) {
    return (
      <h1
        className={editable ? 'page-title editable' : 'page-title'}
        onClick={(e) => {
          if (!editable || (e.target as HTMLElement).closest('a')) return
          if (!getSelection()?.isCollapsed) return
          setDraft(text)
        }}
      >
        {text.trim() ? <Inline text={text} emphasis={false} /> : <span className="untitled">Untitled</span>}
      </h1>
    )
  }

  const done = () => {
    const next = draft.replace(/\s+/g, ' ').trim()
    setDraft(null)
    if (next && next !== text) onRename?.(next)
  }
  return (
    <textarea
      ref={field}
      className="page-title editing"
      autoFocus
      rows={1}
      value={draft}
      aria-label="Name"
      onFocus={(e) => e.currentTarget.setSelectionRange(draft.length, draft.length)}
      onChange={(e) => setDraft(e.target.value.replace(/\n/g, ''))}
      onBlur={done}
      onKeyDown={(e) => {
        if (e.key === 'Enter') { e.preventDefault(); done() }
        if (e.key === 'Escape') setDraft(null)
      }}
    />
  )
}
