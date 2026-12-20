import { createContext, useCallback, useContext, useLayoutEffect, useMemo, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import type { PageDoc } from '../format/pageDoc'
import type { Workspace } from '../workspace/workspace'
import { deviceId } from '../workspace/workspace'
import { scheduleTask, withTaskPatched } from '../schedule/schedule'
import type { TaskBlock, When } from '../schedule/schedule'
import { indexOf } from '../schedule/drag'
import type { TaskRef } from '../schedule/drag'
import { DeadlineEditor, DueEditor, LabelPicker, PriorityMenu, RowMenu } from './SchedulePicker'
import { labelNames, withLabel } from '../schedule/labels'
import type { CalendarHooks } from '../calendar/hooks'
import { calendarWrites } from '../schedule/calendarWrites'
import type { Drop, WorkspaceOf } from '../schedule/calendarWrites'
import './schedule.css'

/**
 * Where scheduling is asked for and where it is drawn.
 *
 * A pill, a row's menu, a keyboard shortcut and a drop on the calendar all *ask*; this host holds the
 * one open editor and draws it over everything. That is the phone's `PillDialogHost` rule — an editor
 * does not belong to the thing that opened it — and it is also what lets the calendar schedule a
 * task without knowing anything about pages: it calls `useSchedule().schedule(ref, when)`.
 */
export type ScheduleView = 'due' | 'deadline' | 'priority' | 'menu' | 'label'

export interface ScheduleApi {
  /** Open an editor for a task, under [anchor] (an element or a point). */
  edit: (ref: TaskRef, view: ScheduleView, anchor: Element | { x: number; y: number }) => void
  /** Give a task a day, or a day and a minute (and a length) — a drop on the calendar. */
  schedule: (ref: TaskRef, when: When) => Promise<void>
  /** Change one task line. */
  patch: (ref: TaskRef, change: (t: TaskBlock) => TaskBlock, message: string) => Promise<void>
}

const Ctx = createContext<ScheduleApi | null>(null)

/** The scheduling API, or null outside a workspace. */
export function useSchedule(): ScheduleApi | null {
  return useContext(Ctx)
}

/** Where a floating surface hangs from: under an element, or at a point (a right-click). */
export interface PopoverAt { left: number; top: number; bottom: number }
export function anchorAt(anchor: Element | { x: number; y: number }): PopoverAt {
  if (!(anchor instanceof Element)) return { left: anchor.x, top: anchor.y, bottom: anchor.y }
  const r = anchor.getBoundingClientRect()
  return { left: r.left, top: r.top, bottom: r.bottom }
}

interface Open { ref: TaskRef; view: ScheduleView; at: PopoverAt }

export function ScheduleHost({ ws, wsOf, apply, children }: {
  ws: Workspace | null
  /**
   * The workspace a page is in, where rows come from more than one (a smart list gathering across
   * them): the task, its labels and their colours are read from its own. [ws] when absent.
   */
  wsOf?: (pageId: string) => Workspace | null
  /** WorkspaceView's `edit`: change a page on screen now and in its file soon after. */
  apply: Apply
  children: ReactNode
}) {
  const [open, setOpen] = useState<Open | null>(null)
  const wsRef = useRef(ws)
  wsRef.current = ws
  const wsOfRef = useRef(wsOf)
  wsOfRef.current = wsOf

  const patch = useCallback((ref: TaskRef, change: (t: TaskBlock) => TaskBlock, message: string) =>
    apply(ref.pageId, (d) => {
      const i = indexOf(d, ref)
      return i < 0 ? d : withTaskPatched(d, i, change, new Date(), deviceId())
    }, message).catch(() => {}), [apply])

  const schedule = useCallback((ref: TaskRef, when: When) =>
    scheduleThrough(apply, ref, when, titleAt(wsOfRef.current?.(ref.pageId) ?? wsRef.current, ref)), [apply])

  const edit = useCallback((ref: TaskRef, view: ScheduleView, anchor: Element | { x: number; y: number }) => {
    setOpen({ ref, view, at: anchorAt(anchor) })
  }, [])

  const api = useMemo(() => ({ edit, schedule, patch }), [edit, schedule, patch])

  const home = open ? wsOf?.(open.ref.pageId) ?? ws : null
  const task = open && home ? taskAt(home, open.ref) : null
  const close = () => setOpen(null)
  const title = task?.title ?? ''

  return (
    <Ctx.Provider value={api}>
      {children}
      {open && task && (
        <Popover at={open.at} onClose={close} key={open.view + open.ref.pageId + open.ref.index}>
          {open.view === 'due' && (
            <DueEditor
              due={task.due}
              onSet={(due) => { close(); void patch(open.ref, (t) => ({ ...t, due }), `${due ? 'Due' : 'Clear due'} ${title}`) }}
              onCancel={close}
            />
          )}
          {open.view === 'deadline' && (
            <DeadlineEditor
              deadline={task.deadline}
              onSet={(deadline) => { close(); void patch(open.ref, (t) => ({ ...t, deadline }), `${deadline ? 'Deadline' : 'Clear deadline'} ${title}`) }}
              onCancel={close}
            />
          )}
          {open.view === 'priority' && (
            <PriorityMenu
              priority={task.priority}
              onSet={(priority) => { close(); void patch(open.ref, (t) => ({ ...t, priority }), `Priority ${title}`) }}
            />
          )}
          {open.view === 'label' && home && (
            <LabelPicker
              all={labelNames(home)}
              attached={task.labels}
              colours={home.labels}
              onPick={(name) => { close(); void patch(open.ref, withLabel(name), `Label ${title}`) }}
            />
          )}
          {open.view === 'menu' && (
            <RowMenu
              task={task}
              onDue={(due) => { close(); void patch(open.ref, (t) => ({ ...t, due }), `${due ? 'Due' : 'Clear due'} ${title}`) }}
              onPriority={(priority) => { close(); void patch(open.ref, (t) => ({ ...t, priority }), `Priority ${title}`) }}
              onMore={(view) => setOpen({ ...open, view })}
            />
          )}
        </Popover>
      )}
    </Ctx.Provider>
  )
}

type Apply = (pageId: string, change: (doc: PageDoc) => PageDoc, message: string) => Promise<void>

/** Give the task at [ref] a day, or a day and a minute, through [apply]. */
function scheduleThrough(apply: Apply, ref: TaskRef, when: When, title: string, fallbackLength?: number): Promise<void> {
  return apply(ref.pageId, (d) => {
    const i = indexOf(d, ref)
    return i < 0 ? d : scheduleTask(d, i, when, new Date(), deviceId(), fallbackLength)
  }, `Schedule ${title}`).catch(() => {})
}

/**
 * The calendar's hooks: a task dropped on an hour becomes a sitting, a block moved or stretched
 * changes its own time — the phone's calendar writes. See `schedule/calendarWrites.ts`.
 */
export function calendarScheduleHooks(apply: Apply, ws: WorkspaceOf, drop?: Drop): CalendarHooks {
  return calendarWrites(apply, ws, drop)
}

function taskAt(ws: Workspace, ref: TaskRef): TaskBlock | null {
  const doc = ws.pages.get(ref.pageId)?.doc
  if (!doc) return null
  const i = indexOf(doc, ref)
  const b = i < 0 ? undefined : doc.blocks[i]
  return b?.kind === 'task' ? b : null
}

function titleAt(ws: Workspace | null, ref: TaskRef): string {
  return (ws && taskAt(ws, ref)?.title) || 'task'
}

/**
 * A floating surface under its anchor: the phone's sheet, at a laptop's scale. Placed below and
 * flipped above when there is no room; held inside the window. Escape or a click elsewhere closes
 * it; focus goes in and comes back to wherever it was.
 */
export function Popover({ at, onClose, children }: { at: PopoverAt; onClose: () => void; children: ReactNode }) {
  const box = useRef<HTMLDivElement>(null)
  const [pos, setPos] = useState<{ left: number; top: number } | null>(null)
  const returnTo = useRef<Element | null>(null)
  const closeRef = useRef(onClose)
  closeRef.current = onClose

  useLayoutEffect(() => {
    const onClose = () => closeRef.current()
    returnTo.current = document.activeElement
    const el = box.current
    if (!el) return
    const w = el.offsetWidth
    const h = el.offsetHeight
    const m = 12
    const left = Math.max(m, Math.min(at.left, window.innerWidth - w - m))
    const below = at.bottom + 6
    const top = below + h + m <= window.innerHeight ? below : Math.max(m, at.top - h - 6)
    setPos({ left, top })
    const away = (e: MouseEvent) => { if (!el.contains(e.target as Node)) onClose() }
    const keys = (e: KeyboardEvent) => { if (e.key === 'Escape') { e.preventDefault(); onClose() } }
    document.addEventListener('mousedown', away, true)
    document.addEventListener('keydown', keys, true)
    return () => {
      document.removeEventListener('mousedown', away, true)
      document.removeEventListener('keydown', keys, true)
      // Back to where it was — unless the click that closed it put focus somewhere on purpose.
      const back = returnTo.current
      const now = document.activeElement
      const lost = !now || now === document.body || el.contains(now)
      if (lost && back instanceof HTMLElement && document.contains(back)) back.focus()
    }
    // Once per opening: the host remounts this for every new editor.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  // Focus goes in once the surface is placed: until then it is `visibility: hidden`, and a hidden
  // field refuses focus — typing went to whatever opened the editor instead.
  const placed = pos !== null
  useLayoutEffect(() => {
    if (!placed) return
    const el = box.current
    const first = el?.querySelector<HTMLElement>('[data-autofocus]') ?? el?.querySelector<HTMLElement>('button, input')
    first?.focus()
  }, [placed])

  return (
    <div
      ref={box}
      className="sched-pop"
      role="dialog"
      style={pos ? { left: pos.left, top: pos.top } : { left: at.left, top: at.bottom, visibility: 'hidden' }}
    >
      {children}
    </div>
  )
}

/**
 * What a task row needs to offer scheduling: right-click opens the row's menu, and `D` (with focus
 * anywhere on the row that is not a text field) opens the Due editor. Spread onto the row.
 */
export function scheduleRowHandlers(api: ScheduleApi | null, ref: TaskRef) {
  if (!api) return {}
  return {
    onContextMenu: (e: React.MouseEvent) => {
      if ((e.target as HTMLElement).closest('input, textarea, [contenteditable="true"]')) return
      e.preventDefault()
      api.edit(ref, 'menu', { x: e.clientX, y: e.clientY })
    },
    onKeyDown: (e: React.KeyboardEvent) => {
      if (e.defaultPrevented || e.altKey || e.ctrlKey || e.metaKey) return
      if ((e.target as HTMLElement).closest('input, textarea, [contenteditable="true"]')) return
      const view: ScheduleView | null = e.key === 'd' ? 'due' : e.key === 'D' ? 'deadline' : e.key === 'p' ? 'priority' : null
      if (!view) return
      e.preventDefault()
      api.edit(ref, view, e.currentTarget)
    },
  }
}
