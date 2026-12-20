import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import type { Workspace, LoadedPage, TaskBlock } from '../workspace/workspace'
import type { TaskStatus } from '../format/pageDoc'
import type { MetaPart, RowMetaContext } from '../format/rowMeta'
import { addDays, clock, localDay, rowMetaParts } from '../format/rowMeta'
import { metaTaskOf } from '../workspace/rowFacts'
import { nameOf, parentOf } from '../workspace/names'
import type { DayItem, RailBucket, RailTask, TaskItem, TaskRef } from '../calendar/model'
import { bucket, calendarSource, layoutDay, monthGrid, railShelves, railTasks, spanDays, withoutSatTasks } from '../calendar/model'
import { minuteOf } from '../calendar/event'
import type { CalendarHooks } from '../calendar/hooks'
import { addMonths, besideName, dayName, monthName, weekSpan } from '../calendar/dates'
import { Timeline, removable, useNow } from './CalendarTimeline'
import type { BlockRef } from '../calendar/hooks'
import { Popover, anchorAt } from './ScheduleHost'
import type { PopoverAt } from './ScheduleHost'
import { Mark } from './Pills'
import { Tray } from './CalendarTray'
import { DayList, MonthGrid } from './CalendarMonth'
import './calendar.css'

/** The route the calendar lives at: `#@calendar`. `@` is never in a page id. */
export const CALENDAR_ROUTE = '@calendar'

export type CalendarMode = 'month' | 'week' | 'day'
const MODES: Array<[CalendarMode, string]> = [['month', 'Month'], ['week', 'Week'], ['day', 'Day']]

/** How tall an hour is. The phone's default is 60; a laptop's rows are a little denser. */
const HOUR_PX = 56
/** A day column narrower than this cannot hold a word; then the week shows three days. */
const MIN_DAY_COLUMN = 64

const KEY = 'yantra.calendar'

/**
 * The calendar — `CalendarScreen.kt`: month, week or day, the same data at three amounts of
 * detail. It opens on the **day**, because that is the one you can work in: it draws to scale and
 * sits beside the tray of tasks waiting for a time. The arrows (and ←/→) step by whatever the view
 * is a view *of*; T comes back to today; M, W and D change the view.
 *
 * Read-only placement. Scheduling plugs in through [hooks] — see `calendar/hooks.ts`.
 */
export function CalendarView({ ws, me, workspaceId, onOpenPage, onToggle, hooks }: {
  ws: Workspace
  me?: string
  /**
   * The workspace as row meta knows it (`''` for a personal one) — decides whether "You" is said.
   * Asked per page when the calendar spans several workspaces.
   */
  workspaceId: string | ((pageId: string) => string)
  /** Opens a page by id; a task with no page of its own opens the page listing it. */
  onOpenPage: (id: string) => void
  onToggle?: (ref: TaskRef, to: TaskStatus) => void
  hooks?: CalendarHooks
}) {
  const now = useNow()
  const today = localDay(now)
  const nowMinute = now.getHours() * 60 + now.getMinutes()

  const [mode, setMode] = useState<CalendarMode>(() => remembered().mode ?? 'day')
  const [selected, setSelected] = useState<string>(() => remembered().day ?? today)
  const [shelf, setShelf] = useState<RailBucket>('today')
  const [armed, setArmed] = useState<RailTask | null>(null)
  const [width, setWidth] = useState(0)
  const area = useRef<HTMLDivElement>(null)

  useEffect(() => {
    try { sessionStorage.setItem(KEY, JSON.stringify({ mode, day: selected })) } catch { /* private mode */ }
  }, [mode, selected])
  useEffect(() => { document.title = 'Calendar · Yantra' }, [])

  // How wide the hours are decides how many days fit: seven where a column can hold a word.
  useLayoutEffect(() => {
    const el = area.current
    if (!el) return
    const ro = new ResizeObserver(([e]) => setWidth(Math.round(e!.contentRect.width)))
    ro.observe(el)
    return () => ro.disconnect()
  }, [mode])
  const daysOnScreen = mode === 'day' ? 1 : width === 0 || (width - 44) / 7 >= MIN_DAY_COLUMN ? 7 : 3
  const span = useMemo(() => spanDays(selected, daysOnScreen), [selected, daysOnScreen])

  const src = useMemo(() => calendarSource(ws), [ws])
  const range = mode === 'month' ? monthGrid(selected) : span
  const from = range[0]!
  const to = addDays(range[range.length - 1]!, 1)
  const days = useMemo(() => bucket(src, from < selected ? from : selected, to > selected ? to : addDays(selected, 1)), [src, from, to, selected])
  const laid = useMemo(() => span.map((d) => layoutDay(days.get(d) ?? [], d)), [span, days])
  const rail = useMemo(() => railTasks(src), [src])
  const shelves = useMemo(() => railShelves(rail, today, selected), [rail, today, selected])

  /** Steps by what the view is a view of: a month, a screenful of days, a day. */
  const step = useCallback((by: number) => {
    if (mode === 'month') setSelected((d) => addMonths(d, by))
    else setSelected((d) => addDays(d, by * daysOnScreen))
  }, [mode, daysOnScreen])
  const goToday = useCallback(() => setSelected(today), [today])

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.defaultPrevented || e.altKey || e.ctrlKey || e.metaKey) return
      const t = e.target as HTMLElement | null
      if (t && (t.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(t.tagName))) return
      switch (e.key) {
        case 'ArrowLeft': step(-1); break
        case 'ArrowRight': step(1); break
        case 't': case 'T': goToday(); break
        case 'd': case 'D': setMode('day'); break
        case 'w': case 'W': setMode('week'); break
        case 'm': case 'M': setMode('month'); break
        case 'Escape': if (armed) setArmed(null); else return; break
        default: return
      }
      e.preventDefault()
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [step, goToday, armed])

  const open = useCallback((item: DayItem) => {
    if (item.kind === 'task') onOpenPage(item.ref.taskId || item.ref.pageId)
    // A sitting has nothing of its own to open: its words and its notes are its task's.
    else if (item.forTask) onOpenPage(item.forTask)
    else onOpenPage(item.id && ws.pages.has(item.id) ? item.id : item.pageId)
  }, [onOpenPage, ws])

  // A block's menu: the phone's event sheet for a sitting, and on a laptop the right-click of any.
  const [menu, setMenu] = useState<{ item: DayItem; ref: BlockRef; at: PopoverAt } | null>(null)
  const onMenu = useCallback((item: DayItem, ref: BlockRef, at: Element | { x: number; y: number }) => {
    setMenu({ item, ref, at: anchorAt(at) })
  }, [])

  const where = useCallback((pageId: string) => {
    const list = listOf(ws, pageId)
    const wsId = typeof workspaceId === 'function' ? workspaceId(pageId) : workspaceId
    return { list: list ? nameOf(ws, list) : undefined, listColour: list?.doc.unknownKeys.color, workspaceId: wsId }
  }, [ws, workspaceId])
  const context = (under: string): RowMetaContext => ({ today, now: nowMinute, listedUnder: under, showList: true, ...(me ? { me } : {}) })
  const metaFor = (task: TaskBlock, pageId: string, under: string): MetaPart[] =>
    rowMetaParts(metaTaskOf(task, where(pageId), ws.labels), context(under))
  const railMeta = (t: RailTask, under: string) => metaFor(t.task, t.ref.pageId, under)
  // In a day's list a timed task's hour is the slot it is drawn in, so the line does not say it twice.
  const dayMeta = (t: TaskItem) => {
    const parts = metaFor(t.task, t.ref.pageId, selected)
    if (!t.hasTime) return parts
    const hour = clock(minuteOf(t.at))
    return parts.filter((p) => !(p.role === 'date' && (p.text === hour || p.text.endsWith(' ' + hour))))
  }

  const [big, small] = heading(mode, selected, span, today)
  const todayOnScreen = mode === 'month' ? selected.slice(0, 7) === today.slice(0, 7) : span.includes(today)

  return (
    <div className={`cal is-${mode}`}>
      <header className="cal-bar">
        <h1 className="cal-title">
          <span className="cal-title-big">{big}</span>
          {small && <span className="cal-title-small">{small}</span>}
        </h1>
        <div className="cal-actions">
          <button className={todayOnScreen && selected === today ? 'cal-key cal-today is-gone' : 'cal-key cal-today'} onClick={goToday} title="Today (T)" tabIndex={todayOnScreen && selected === today ? -1 : 0}>Today</button>
          <div className="cal-steps">
            <button className="cal-key cal-step" onClick={() => step(-1)} aria-label={`Previous ${mode}`} title="Previous (←)"><Chevron left /></button>
            <button className="cal-key cal-step" onClick={() => step(1)} aria-label={`Next ${mode}`} title="Next (→)"><Chevron /></button>
          </div>
          <div className="cal-seg" role="tablist" aria-label="View">
            {MODES.map(([m, label]) => (
              <button key={m} role="tab" aria-selected={mode === m} className={mode === m ? 'on' : ''} onClick={() => setMode(m)} title={`${label} (${label[0]})`}>{label}</button>
            ))}
          </div>
        </div>
      </header>

      {mode === 'month' ? (
        <div className="cal-month-panes">
          <MonthGrid month={selected} selected={selected} today={today} days={days} onSelect={setSelected} onOpenDay={(d) => { setSelected(d); setMode('day') }} />
          <aside className="cal-daypane" aria-live="polite">
            <div className="cal-daypane-head">
              <h2 className={selected === today ? 'is-today' : ''}>{dayName(selected, today)}</h2>
              <span className="cal-daypane-date">{besideName(selected, today)}</span>
            </div>
            <DayList items={withoutSatTasks(days.get(selected) ?? [])} day={selected} metaOf={dayMeta} onOpen={open} onMenu={onMenu} hooks={hooks} onToggle={onToggle} />
          </aside>
        </div>
      ) : (
        <div className="cal-planner">
          <div className="cal-day-area" ref={area}>
            <Timeline
              days={span}
              laid={laid}
              today={today}
              nowMinute={nowMinute}
              hourPx={HOUR_PX}
              compact={span.length > 1}
              selected={selected}
              onOpen={open}
              onMenu={onMenu}
              onSelectDay={(d) => { setSelected(d); if (span.length > 1 && d === selected) setMode('day') }}
              hooks={hooks}
              armed={armed?.ref ?? null}
              onPlaced={() => setArmed(null)}
            />
          </div>
          <Tray
            shelves={shelves}
            shelf={shelf}
            onShelf={setShelf}
            day={selected}
            today={today}
            metaOf={railMeta}
            onOpen={(t) => onOpenPage(t.ref.taskId || t.ref.pageId)}
            onToggle={onToggle}
            armed={armed?.key ?? null}
            onArm={hooks?.onDropTask ? setArmed : undefined}
            draggable={!!hooks?.onDropTask}
          />
        </div>
      )}
      {menu && (
        <Popover at={menu.at} onClose={() => setMenu(null)} key={menu.item.key + menu.ref.day}>
          <BlockMenu
            item={menu.item}
            canRemove={removable(menu.item, hooks)}
            onOpen={() => { setMenu(null); open(menu.item) }}
            onRemove={() => { setMenu(null); hooks?.onRemoveBlock?.(menu.ref) }}
          />
        </Popover>
      )}
    </div>
  )
}

/**
 * A block's menu, in the phone's words. A sitting is the event sheet's "Time for" — the task named,
 * "Open the task", and "Remove time", which gives the time back and leaves the task alone. An event
 * opens or is deleted; one off a calendar this app only reads opens and nothing more. A task due at
 * an hour gives the hour back and keeps its day, so it goes back to the tray.
 */
function BlockMenu({ item, canRemove, onOpen, onRemove }: {
  item: DayItem
  canRemove: boolean
  onOpen: () => void
  onRemove: () => void
}) {
  const sitting = item.kind === 'event' && !!item.forTask
  const head = sitting ? 'Time for' : item.kind === 'task' ? 'Due' : 'Event'
  return (
    <div className="sched-menu cal-menu" role="menu" aria-label={`${head} ${item.title}`}>
      <p className="sched-menu-head">{head}</p>
      <p className="cal-menu-title">{item.title}</p>
      <button type="button" role="menuitem" className="sched-item" onClick={onOpen} data-autofocus>
        <Mark name="forward" /><span>{item.kind === 'event' && !sitting ? 'Open the event' : 'Open the task'}</span>
      </button>
      {canRemove && (
        <button type="button" role="menuitem" className="sched-item" onClick={onRemove}>
          <Mark name="close" /><span>{item.kind === 'event' && !sitting ? 'Delete' : 'Remove time'}</span><kbd>Del</kbd>
        </button>
      )}
    </div>
  )
}

/** What is on screen, said out loud: the month and its year; a day's name and date; a week's dates. */
function heading(mode: CalendarMode, selected: string, span: string[], today: string): [string, string | null] {
  switch (mode) {
    case 'month': return [monthName(selected), selected.slice(0, 4)]
    case 'day': return [dayName(selected, today), besideName(selected, today)]
    case 'week': return [weekSpan(span), span[0]!.slice(0, 4) !== today.slice(0, 4) ? span[0]!.slice(0, 4) : null]
  }
}

function remembered(): { mode?: CalendarMode; day?: string } {
  try {
    const j = JSON.parse(sessionStorage.getItem(KEY) ?? '{}') as { mode?: string; day?: string }
    return {
      ...(j.mode === 'month' || j.mode === 'week' || j.mode === 'day' ? { mode: j.mode } : {}),
      ...(typeof j.day === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(j.day) ? { day: j.day } : {}),
    }
  } catch {
    return {}
  }
}

/** The list a page belongs to: itself if it is one, else the nearest list above it. */
function listOf(ws: Workspace, pageId: string): LoadedPage | undefined {
  let p = ws.pages.get(pageId)
  for (let hops = 0; p && hops < 32; hops++) {
    if (p.doc.type === 'list') return p
    p = parentOf(ws, p)
  }
  return undefined
}

function Chevron({ left = false }: { left?: boolean }) {
  return (
    <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden focusable="false">
      <path d={left ? 'M10 3.5 L5.5 8 L10 12.5' : 'M6 3.5 L10.5 8 L6 12.5'} fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}
