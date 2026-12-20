import { useLayoutEffect, useRef, useState } from 'react'
import type { CSSProperties, HTMLAttributes, MouseEvent, ReactNode } from 'react'
import type { MetaPart } from '../format/rowMeta'
import type { TaskStatus } from '../format/pageDoc'
import { Bhupura } from './Bhupura'
import { Penned } from './Penned'
import { FocusKey } from './Focus'
import { SWATCHES } from '../workspace/rowFacts'

/**
 * A task, wherever the laptop lists one — a list, a smart list, the subtasks on a task's page. The
 * phone's `TaskRowBody`: the glyph at the title's top, the title on up to two lines, and under it
 * one `MetaLine`. A chevron only when the task has something inside it.
 *
 * Priority is not a word here: it is the glyph's frame (crimson for High, amber for Medium), as on
 * the phone. What the line says is decided by `rowMetaParts`; this only draws it.
 */
export function TaskRow({ taskId = '', quietOpen = false, status, priority, title, meta, onToggle, toggleLabel, busy, opens, onOpen, lead, rowProps }: {
  /** Seeds the strike, so a task's pen line is the same every time it is drawn. */
  taskId?: string
  status: TaskStatus
  priority?: string
  /** The title, as text or as an editable field. Clamped to two lines when it is text. */
  title: ReactNode
  meta: MetaPart[]
  onToggle: () => void
  toggleLabel: string
  busy?: boolean
  /** True when the task has a page with something in it: then, and only then, a chevron. */
  opens?: boolean
  /** The page exists but holds nothing yet: the chevron shows only on hover, to write in it. */
  quietOpen?: boolean
  onOpen?: () => void
  /** Drawn before the glyph: the drag grip on a list's own page. */
  lead?: ReactNode
  rowProps?: HTMLAttributes<HTMLDivElement>
}) {
  const { className, onClick: rowClick, onKeyDown: rowKeys, onDragStartCapture: rowDragCapture, ...rest } = rowProps ?? {}
  const done = status === 'done'
  // A drag that began on this row (the grip, or the row itself carried to the calendar) must not
  // end in an open: a browser does not send the click after a drag, but a pointer that never left
  // the row can still let go on it.
  const dragged = useRef(false)
  // Draw the strike in only when the task was finished while this row was on screen.
  const seen = useRef(status)
  const [fresh, setFresh] = useState(false)
  useLayoutEffect(() => {
    if (seen.current !== status) setFresh(status === 'done')
    seen.current = status
  }, [status])
  return (
    <div
      {...rest}
      className={['row', 'task-row', onOpen && 'opens-on-click', className].filter(Boolean).join(' ')}
      tabIndex={onOpen ? (rest.tabIndex ?? 0) : rest.tabIndex}
      onMouseDown={(e) => { dragged.current = false; rest.onMouseDown?.(e) }}
      onDragStartCapture={(e) => { dragged.current = true; rowDragCapture?.(e) }}
      onClick={(e) => {
        if (rowClick) { rowClick(e); return }
        if (onOpen && !dragged.current && opensFrom(e)) onOpen()
      }}
      onKeyDown={(e) => {
        rowKeys?.(e)
        // Enter on the row itself, not on a control inside it: those have their own Enter.
        if (!e.defaultPrevented && onOpen && e.key === 'Enter' && e.target === e.currentTarget) { e.preventDefault(); onOpen() }
      }}
    >
      {lead}
      <button className="tick" disabled={busy} aria-label={toggleLabel} onClick={onToggle}>
        <Bhupura state={status} size={26} frame={status === 'done' ? undefined : priorityInk(priority)} />
      </button>
      <div className="task-body">
        <Penned className="title-pen" seed={taskId} pen={done} animate={fresh}>
          <div data-pen={done ? 'strike' : undefined}>{title}</div>
        </Penned>
        <MetaLine parts={meta} />
      </div>
      {!done && <FocusKey taskId={taskId} />}
      {opens && onOpen && (
        <button className={quietOpen ? 'into quiet' : 'into'} onClick={onOpen} title="Open as a page" aria-label="Open as a page">
          <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden focusable="false">
            <path d="M6 3.5 L10.5 8 L6 12.5" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
        </button>
      )}
    </div>
  )
}

/**
 * Whether a click on a row means "open the task" (`TextualBlockRow`'s row tap): anywhere on the row
 * except the things with a job of their own — the glyph that ticks, the title's words where they are
 * click-to-rename (a list page's `role=button` title), a chip, a link, the grip, the play key, the chevron. A click that ends a
 * text selection is reading, not opening.
 */
export function opensFrom(e: MouseEvent<HTMLElement>): boolean {
  if (e.button !== 0 || e.defaultPrevented) return false
  const t = e.target as Element
  if (t.closest('button, a, input, textarea, select, label, [role="button"], [contenteditable="true"], .chip, .pill, .grip')) return false
  const sel = typeof getSelection === 'function' ? getSelection() : null
  return !sel || sel.isCollapsed
}

/** The one priority rule (`priorityInk`, RowContext.kt): by the option's name, any case. */
export function priorityInk(name: string | undefined): string | undefined {
  switch (name?.trim().toLowerCase()) {
    case 'high': return 'var(--danger)'
    case 'medium': return 'var(--warning)'
    default: return undefined
  }
}

/**
 * The line under a title (`MetaLine`, Common.kt): the square chips first, then the words — the list
 * after a dot in its colour, dates and people dim, tags in their label's soft tint — with faint
 * " · " between them. One line, never two: when it does not fit, trailing tags give way and a dim
 * "+N" says how many; past that the words ellipsise.
 */
export function MetaLine({ parts }: { parts: MetaPart[] }) {
  const chips = parts.filter((p) => p.kind === 'chip')
  const words = parts.filter((p) => p.kind === 'text')
  const tagCount = words.filter((p) => p.role === 'tag').length
  const [dropped, setDropped] = useState(0)
  const [width, setWidth] = useState(0)
  const seen = useRef(-1)
  const line = useRef<HTMLDivElement>(null)
  const text = useRef<HTMLSpanElement>(null)

  // A new width starts the fit again from every tag shown.
  useLayoutEffect(() => {
    const el = line.current
    if (!el) return
    const ro = new ResizeObserver(([e]) => {
      const w = Math.round(e!.contentRect.width)
      if (w === seen.current) return
      seen.current = w
      setWidth(w)
      setDropped(0)
    })
    ro.observe(el)
    return () => ro.disconnect()
  }, [])

  const key = parts.map((p) => p.text).join('\u0000')
  useLayoutEffect(() => { setDropped(0) }, [key])

  // Before paint: one more tag goes while the words overflow (`tagsToDrop`, by measurement).
  useLayoutEffect(() => {
    const el = text.current
    if (el && dropped < tagCount && el.scrollWidth > el.clientWidth) setDropped(dropped + 1)
  }, [dropped, tagCount, width, key])

  if (parts.length === 0) return null
  const shown = words.slice(0, words.length - dropped)

  return (
    <div className="meta" ref={line}>
      {chips.map((c, i) => <Chip key={i} part={c} />)}
      {shown.length + dropped > 0 && (
        <span className="meta-words" ref={text}>
          {shown.map((w, i) => (
            <span key={i}>
              {i > 0 && <span className="meta-sep"> · </span>}
              {w.role === 'list' && <span className="meta-dot" style={hue(w.colour)} aria-hidden />}
              {w.role === 'list' && w.workspace
                // Where it lives, said as `WhereMark` says it: the workspace's dot, the list's name in
                // the workspace's ink — and, for anyone who has not learned the colour, its name.
                ? <span className="meta-list where" style={hue(w.colour)} title={`${w.text} · ${w.workspace}`}>
                    {w.text}<span className="visually-hidden">, in {w.workspace}</span>
                  </span>
                : <span className={`meta-${w.role}`} style={w.role === 'tag' ? hue(w.colour) : undefined}>{w.text}</span>}
            </span>
          ))}
          {dropped > 0 && <span className="meta-more">{shown.length > 0 ? ' ' : ''}+{dropped}</span>}
        </span>
      )}
    </div>
  )
}

/** The square chip: this needs you. Radius 4, a small mark, 11 W600. */
function Chip({ part }: { part: MetaPart }) {
  return (
    <span className={`chip chip-${part.tone}`}>
      {part.role === 'person' ? <PersonMark /> : <CalendarMark />}
      {part.text}
    </span>
  )
}

/** A stored colour as the two CSS variables the stylesheet picks between by theme. */
export function hue(stored: number | undefined): CSSProperties | undefined {
  if (stored === undefined) return undefined
  const s = SWATCHES.find((x) => x.light === stored || x.dark === stored)
  const css = (v: number) => '#' + (v & 0xFFFFFF).toString(16).padStart(6, '0')
  return { '--hue-l': css(s ? s.light : stored), '--hue-d': css(s ? s.dark : stored) } as CSSProperties
}

function CalendarMark() {
  return (
    <svg width="11" height="11" viewBox="0 0 12 12" aria-hidden focusable="false">
      <rect x="1.5" y="2.5" width="9" height="8" rx="1.8" fill="none" stroke="currentColor" strokeWidth="1.3" />
      <path d="M1.5 5.2 H10.5 M4 1.2 V3.4 M8 1.2 V3.4" stroke="currentColor" strokeWidth="1.3" strokeLinecap="round" />
    </svg>
  )
}

function PersonMark() {
  return (
    <svg width="11" height="11" viewBox="0 0 12 12" aria-hidden focusable="false">
      <circle cx="6" cy="4" r="2.2" fill="none" stroke="currentColor" strokeWidth="1.3" />
      <path d="M2 10.8 C2.4 8.4 4 7.4 6 7.4 C8 7.4 9.6 8.4 10 10.8" fill="none" stroke="currentColor" strokeWidth="1.3" strokeLinecap="round" />
    </svg>
  )
}
