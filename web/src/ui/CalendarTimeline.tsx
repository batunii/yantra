import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import type { CSSProperties, DragEvent, ReactNode } from 'react'
import type { DayItem, TimedBlock, TimelineDay, TaskRef } from '../calendar/model'
import { MINUTES_IN_DAY } from '../calendar/model'
import type { BlockRef, CalendarHooks } from '../calendar/hooks'
import { BLOCK_DRAG_TYPE, DEFAULT_BLOCK_MINUTES, TASK_DRAG_TYPE, minuteAtClick, minuteAtDrop } from '../calendar/hooks'
import { blockTime, longDay, weekdayLetter } from '../calendar/dates'
import { SWATCHES } from '../workspace/rowFacts'

/**
 * Days drawn to scale: an hour ruler with blocks laid over it — `TimelineView.kt`'s `DayTimeline`
 * and `WeekTimeline`, which are the same lane once or several times over. Height is duration, so an
 * empty afternoon looks empty, which is the whole reason to draw a timeline rather than a list.
 *
 * Read-only by itself. The scheduling gestures are hooks (`calendar/hooks.ts`): with none set,
 * nothing here accepts a drop or a click on an empty hour.
 */
export function Timeline({
  days, laid, today, nowMinute, hourPx, compact, selected,
  onOpen, onMenu, onSelectDay, hooks, armed, onPlaced,
}: {
  days: string[]
  laid: TimelineDay[]
  today: string
  nowMinute: number
  hourPx: number
  /** Several days: narrower blocks, no time line under a title, headings over the lanes. */
  compact: boolean
  selected: string
  onOpen: (item: DayItem) => void
  /**
   * A block's own menu — right-click, or a click on a sitting (whose tap on the phone opens its
   * sheet: "Time for", "Open the task", "Remove time").
   */
  onMenu?: (item: DayItem, ref: BlockRef, at: Element | { x: number; y: number }) => void
  onSelectDay: (day: string) => void
  hooks?: CalendarHooks
  /** A task lifted from the tray, waiting for a click on an hour. */
  armed: TaskRef | null
  onPlaced: () => void
}) {
  const scroll = useRef<HTMLDivElement>(null)
  const [ghost, setGhost] = useState<{ day: string; minute: number } | null>(null)
  const [overDay, setOverDay] = useState<string | null>(null)

  // Where the hours open: today an hour before now, so what you are in the middle of is in view;
  // any other day at seven, early enough for a morning and past the small hours (`openAtHour`).
  const first = days[0]
  const onToday = days.includes(today)
  useLayoutEffect(() => {
    const el = scroll.current
    if (!el) return
    const hour = onToday ? Math.max(0, nowMinute / 60 - 1) : 7
    el.scrollTop = hour * hourPx
    // Only when the span on screen changes, not every minute the clock moves.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [first, days.length, hourPx])

  const accepts = (e: DragEvent) =>
    (hooks?.onDropTask && e.dataTransfer.types.includes(TASK_DRAG_TYPE)) ||
    (hooks?.onDropBlock && e.dataTransfer.types.includes(BLOCK_DRAG_TYPE))

  const laneDrag = (day: string) => ({
    onDragOver: (e: DragEvent<HTMLDivElement>) => {
      if (!accepts(e)) return
      e.preventDefault()
      e.dataTransfer.dropEffect = 'move'
      const y = e.clientY - e.currentTarget.getBoundingClientRect().top
      const minute = minuteAtDrop(y, hourPx)
      if (ghost?.day !== day || ghost.minute !== minute) setGhost({ day, minute })
    },
    onDragLeave: (e: DragEvent<HTMLDivElement>) => {
      if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setGhost(null)
    },
    onDrop: (e: DragEvent<HTMLDivElement>) => {
      setGhost(null)
      const y = e.clientY - e.currentTarget.getBoundingClientRect().top
      const task = read<TaskRef>(e, TASK_DRAG_TYPE)
      if (task && hooks?.onDropTask) { e.preventDefault(); hooks.onDropTask(task, day, minuteAtDrop(y, hourPx)); return }
      const block = read<BlockRef>(e, BLOCK_DRAG_TYPE)
      if (block && hooks?.onDropBlock) {
        e.preventDefault()
        hooks.onDropBlock(block, day, minuteAtDrop(y, hourPx, block.endMinute - block.startMinute))
      }
    },
  })

  /** A day's heading and its all-day bar take a task as "this day, no hour". */
  const takesDays = !!hooks?.onDropTask && hooks.dayDrops !== false
  const dayDrop = (day: string) => takesDays ? {
    onDragOver: (e: DragEvent<HTMLElement>) => {
      if (!e.dataTransfer.types.includes(TASK_DRAG_TYPE)) return
      e.preventDefault()
      if (overDay !== day) setOverDay(day)
    },
    onDragLeave: (e: DragEvent<HTMLElement>) => {
      if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setOverDay(null)
    },
    onDrop: (e: DragEvent<HTMLElement>) => {
      setOverDay(null)
      const task = read<TaskRef>(e, TASK_DRAG_TYPE)
      if (task) { e.preventDefault(); hooks.onDropTask!(task, day, null) }
    },
  } : {}

  const slotClickable = !!(hooks?.onSlot || (armed && hooks?.onDropTask))
  const clickSlot = (day: string, e: React.MouseEvent<HTMLDivElement>) => {
    if (!slotClickable || e.target !== e.currentTarget) return
    const minute = minuteAtClick(e.clientY - e.currentTarget.getBoundingClientRect().top, hourPx)
    if (armed && hooks?.onDropTask) { hooks.onDropTask(armed, day, minute); onPlaced() }
    else hooks?.onSlot?.(day, minute)
  }

  const anyAllDay = laid.some((d) => d.allDay.length > 0)
  const cols: CSSProperties = { gridTemplateColumns: `var(--cal-ruler) repeat(${days.length}, minmax(0, 1fr))` }

  return (
    <div className={compact ? 'cal-timeline is-multi' : 'cal-timeline'} style={{ '--hour': `${hourPx}px` } as CSSProperties}>
      {compact && (
        <div className="cal-heads" style={cols}>
          <span />
          {days.map((d) => (
            <button
              key={d}
              className={['cal-head', d === today && 'is-today', d === selected && 'is-chosen', overDay === d && 'is-over'].filter(Boolean).join(' ')}
              onClick={() => onSelectDay(d)}
              aria-label={longDay(d) + (d === today ? ', today' : '')}
              aria-pressed={d === selected}
              {...dayDrop(d)}
            >
              <span className="cal-head-letter">{weekdayLetter(d)}</span>
              <span className="cal-head-num">{Number(d.slice(8))}</span>
            </button>
          ))}
        </div>
      )}
      {(anyAllDay || (!compact && takesDays)) && (
        <div className="cal-allday" style={cols}>
          <span />
          {laid.map((l, i) => (
            <div key={days[i]} className={overDay === days[i] ? 'cal-allday-day is-over' : 'cal-allday-day'} {...dayDrop(days[i]!)}>
              {l.allDay.map((item) => {
                const ref = blockRefOf(item, days[i]!, 0, MINUTES_IN_DAY)
                return (
                  <button key={item.key} className="cal-allday-chip" onClick={() => onOpen(item)} title={item.title}
                    {...blockKeys(item, ref, onMenu, hooks)}>
                    {item.title}
                  </button>
                )
              })}
            </div>
          ))}
        </div>
      )}
      <div className="cal-scroll" ref={scroll}>
        <div className="cal-grid" style={cols}>
          <Ruler />
          {days.map((d, i) => (
            <div
              key={d}
              className={slotClickable ? 'cal-lane is-open' : 'cal-lane'}
              data-day={d}
              onClick={(e) => clickSlot(d, e)}
              {...((hooks?.onDropTask || hooks?.onDropBlock) ? laneDrag(d) : {})}
            >
              {laid[i]!.blocks.map((b) => (
                <Block key={b.item.key} block={b} day={d} compact={compact} hourPx={hourPx}
                  onOpen={() => onOpen(b.item)} draggable={!!hooks?.onDropBlock} onResize={hooks?.onResizeBlock}
                  onMenu={onMenu} hooks={hooks} />
              ))}
              {ghost?.day === d && <Ghost minute={ghost.minute} />}
              {d === today && <NowLine minute={nowMinute} />}
            </div>
          ))}
        </div>
      </div>
    </div>
  )
}

/** The line behind a drawn item, as a drag or a removal addresses it. */
export function blockRefOf(item: DayItem, day: string, startMinute: number, endMinute: number): BlockRef {
  const sitting = item.kind === 'event' && !!item.forTask
  return {
    kind: item.kind === 'task' ? 'task' : sitting ? 'sitting' : 'event',
    day, startMinute, endMinute,
    ...(item.kind === 'task'
      ? { pageId: item.ref.pageId, index: item.ref.index, id: item.ref.taskId }
      : { pageId: item.pageId, index: item.index, id: item.id }),
  }
}

/** Whether an item can be taken off the calendar here: not somebody else's meeting. */
export function removable(item: DayItem, hooks?: CalendarHooks): boolean {
  if (!hooks?.onRemoveBlock) return false
  if (item.kind === 'event') return !item.external
  return item.hasTime
}

/**
 * What a block answers besides a click: right-click (or the context-menu key) opens its menu, and
 * Delete or Backspace on it takes it off the calendar — a sitting's time given back, an event
 * deleted, a due task's hour taken off.
 */
export function blockKeys(item: DayItem, ref: BlockRef, onMenu: ((item: DayItem, ref: BlockRef, at: Element | { x: number; y: number }) => void) | undefined, hooks?: CalendarHooks) {
  return {
    onContextMenu: onMenu ? (e: React.MouseEvent<HTMLElement>) => {
      e.preventDefault()
      // The keyboard's menu key arrives at 0,0: hang the menu from the block instead.
      onMenu(item, ref, e.clientX === 0 && e.clientY === 0 ? e.currentTarget : { x: e.clientX, y: e.clientY })
    } : undefined,
    onKeyDown: (e: React.KeyboardEvent<HTMLElement>) => {
      if (e.altKey || e.ctrlKey || e.metaKey) return
      if ((e.key === 'Delete' || e.key === 'Backspace') && removable(item, hooks)) {
        e.preventDefault()
        hooks!.onRemoveBlock!(ref)
      }
    },
  }
}

function read<T>(e: DragEvent, type: string): T | null {
  try {
    const raw = e.dataTransfer.getData(type)
    return raw ? JSON.parse(raw) as T : null
  } catch {
    return null
  }
}

/** The hour numbers, each straddling its own rule. No leading zero: "9" is a time, "09" a field. */
function Ruler() {
  const hours: ReactNode[] = []
  for (let h = 1; h < 24; h++) hours.push(<span key={h} style={{ top: `calc(var(--hour) * ${h})` }}>{h}</span>)
  return <div className="cal-ruler" aria-hidden>{hours}</div>
}

/** Where you are in the day, drawn only on today — a line on any other day would be a lie. */
function NowLine({ minute }: { minute: number }) {
  return <div className="cal-now" style={{ top: `calc(var(--hour) * ${minute / 60})` }} aria-label="Now"><span /></div>
}

/** The outline of a block on its way in, before anything is written. */
function Ghost({ minute }: { minute: number }) {
  return (
    <div className="cal-ghost" style={{ top: `calc(var(--hour) * ${minute / 60})`, height: `calc(var(--hour) * ${DEFAULT_BLOCK_MINUTES / 60})` }}>
      {blockTime(minute)}
    </div>
  )
}

/**
 * One block: a soft fill and a spine down the left, no outline. An appointment is the world's time,
 * so it is neutral with frame ink on its edge; a sitting — time given to your own work — keeps the
 * accent; a task merely due at an hour is quiet. A colour tints the wash, never floods it.
 */
function Block({ block, day, compact, hourPx, onOpen, draggable, onResize, onMenu, hooks }: {
  block: TimedBlock
  day: string
  compact: boolean
  hourPx: number
  onOpen: () => void
  draggable: boolean
  /** Stretching from the foot: the new end, snapped. Absent, the block has no foot to take. */
  onResize?: (block: BlockRef, endMinute: number) => void
  onMenu?: (item: DayItem, ref: BlockRef, at: Element | { x: number; y: number }) => void
  hooks?: CalendarHooks
}) {
  const [stretch, setStretch] = useState<number | null>(null)
  const stretching = useRef(false)
  const item = block.item
  const sitting = item.kind === 'event' && !!item.forTask
  const kind = item.kind === 'task' ? 'task' : sitting ? 'sitting' : 'event'
  const tint = item.kind === 'event' && item.tint !== undefined ? tintVars(item.tint) : undefined
  // The edge says whose day this is in, the fill what kind of thing it is (`TimelineView`'s spine):
  // the workspace's hue, when more than one is drawn. Somebody else's meeting has no workspace.
  const spine = item.kind === 'event' && item.workspaceTint !== undefined && !item.external
    ? spineVars(item.workspaceTint) : undefined
  const endMinute = stretch ?? block.endMinute
  const height = ((endMinute - block.startMinute) / 60) * hourPx
  const done = item.done
  const style = {
    top: `calc(var(--hour) * ${block.startMinute / 60})`,
    height: `calc(var(--hour) * ${(endMinute - block.startMinute) / 60})`,
    left: `${(100 * block.column) / block.columns}%`,
    width: `${100 / block.columns}%`,
    ...tint,
    ...spine,
  } as CSSProperties
  const ref = blockRefOf(item, day, block.startMinute, block.endMinute)
  const time = blockTime(block.startMinute)
  // The foot (`TimelineView`'s bottom grab): a pointer drag that changes the end, a quarter hour at
  // a time, never shorter than one and never past midnight. Its own pointer, so it is not a move.
  const foot = onResize ? (e: React.PointerEvent<HTMLSpanElement>) => {
    e.preventDefault()
    e.stopPropagation()
    stretching.current = true
    const el = e.currentTarget
    el.setPointerCapture(e.pointerId)
    const y0 = e.clientY
    let end = block.endMinute
    const move = (ev: PointerEvent) => {
      const raw = block.endMinute + ((ev.clientY - y0) / hourPx) * 60
      end = Math.min(MINUTES_IN_DAY, Math.max(block.startMinute + 15, Math.round(raw / 15) * 15))
      setStretch(end)
    }
    const up = () => {
      el.removeEventListener('pointermove', move)
      el.removeEventListener('pointerup', up)
      el.removeEventListener('pointercancel', up)
      if (end !== block.endMinute) onResize!(ref, end)
      // The click that ends a stretch must not open the block.
      setTimeout(() => { stretching.current = false; setStretch(null) }, 0)
    }
    el.addEventListener('pointermove', move)
    el.addEventListener('pointerup', up)
    el.addEventListener('pointercancel', up)
  } : undefined
  return (
    <button
      className={['cal-block', `is-${kind}`, tint && 'is-tinted', spine && 'has-spine', done && 'is-done', height < 30 && 'is-short'].filter(Boolean).join(' ')}
      style={style}
      onClick={(e) => {
        if (stretching.current) return
        if (sitting && onMenu) onMenu(item, ref, e.currentTarget)
        else onOpen()
      }}
      {...blockKeys(item, ref, onMenu, hooks)}
      title={`${item.title} · ${time}–${blockTime(endMinute % MINUTES_IN_DAY)}`}
      draggable={draggable && stretch === null}
      onDragStart={draggable ? (e) => {
        if (stretching.current) { e.preventDefault(); return }
        e.dataTransfer.setData(BLOCK_DRAG_TYPE, JSON.stringify(ref))
        e.dataTransfer.effectAllowed = 'move'
      } : undefined}
    >
      <span className="cal-block-title" style={{ WebkitLineClamp: height > hourPx ? 2 : 1 }}>{item.title}</span>
      {!compact && height > hourPx * 0.7 && <span className="cal-block-time">{stretch !== null ? `${time}–${blockTime(endMinute % MINUTES_IN_DAY)}` : time}</span>}
      {foot && <span className="cal-block-foot" aria-hidden onPointerDown={foot} />}
    </button>
  )
}

/** The current minute of the day, moving on at each minute's turn. */
export function useNow(): Date {
  const [now, setNow] = useState(() => new Date())
  useEffect(() => {
    let t: ReturnType<typeof setTimeout>
    const tick = () => {
      const d = new Date()
      setNow(d)
      t = setTimeout(tick, (60 - d.getSeconds()) * 1000 - d.getMilliseconds() + 50)
    }
    t = setTimeout(tick, (60 - now.getSeconds()) * 1000 - now.getMilliseconds() + 50)
    return () => clearTimeout(t)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])
  return now
}

/** A stored palette colour as the two CSS variables the stylesheet picks between by theme. */
function tintVars(stored: number, name = 'tint'): CSSProperties {
  const s = SWATCHES.find((x) => x.light === stored || x.dark === stored)
  const css = (v: number) => '#' + (v & 0xFFFFFF).toString(16).padStart(6, '0')
  return { [`--${name}-l`]: css(s ? s.light : stored), [`--${name}-d`]: css(s ? s.dark : stored) } as CSSProperties
}

const spineVars = (stored: number) => tintVars(stored, 'spine')
