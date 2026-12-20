import type { MetaPart } from '../format/rowMeta'
import type { TaskStatus } from '../format/pageDoc'
import { clock } from '../format/rowMeta'
import type { DayItem, TaskItem, TaskRef } from '../calendar/model'
import { monthGrid } from '../calendar/model'
import { minuteOf } from '../calendar/event'
import type { BlockRef, CalendarHooks } from '../calendar/hooks'
import { blockKeys, blockRefOf } from './CalendarTimeline'
import { longDay, weekdayLetter } from '../calendar/dates'
import { TaskRow } from './TaskRow'

/**
 * The month, and what is on the day you picked — `CalendarScreen.kt`'s `MonthGrid` and `DayRow`.
 * Two panes, the grid capped and the day list taking the rest, as the phone lays it out on a
 * screen wide enough for both.
 *
 * The cells are the phone's DayCell (today solid, the pick on a faint disc, a dot for "something
 * on it"). A laptop's cell is wide enough to also name its first few things, so it does.
 */
export function MonthGrid({ month, selected, today, days, onSelect, onOpenDay }: {
  /** Any day in the month on screen. */
  month: string
  selected: string
  today: string
  days: Map<string, DayItem[]>
  onSelect: (day: string) => void
  /** A double click: that day, as a day. */
  onOpenDay: (day: string) => void
}) {
  const grid = monthGrid(month)
  const m = month.slice(0, 7)
  // Five rows when the month fits in five; the sixth would be a row of next month only.
  const rows = grid.slice(35).every((d) => d.slice(0, 7) !== m) ? 5 : 6
  return (
    <div className="cal-month" role="grid">
      <div className="cal-month-letters" aria-hidden>
        {grid.slice(0, 7).map((d) => <span key={d}>{weekdayLetter(d)}</span>)}
      </div>
      <div className="cal-month-cells" style={{ gridTemplateRows: `repeat(${rows}, minmax(0, 1fr))` }}>
        {grid.slice(0, rows * 7).map((d) => {
          const items = days.get(d) ?? []
          return (
            <button
              key={d}
              role="gridcell"
              className={['cal-cell', d.slice(0, 7) !== m && 'is-faded', d === today && 'is-today', d === selected && 'is-chosen'].filter(Boolean).join(' ')}
              onClick={() => onSelect(d)}
              onDoubleClick={() => onOpenDay(d)}
              aria-label={longDay(d) + (d === today ? ', today' : '') + (items.length ? ', has things on it' : '')}
              aria-selected={d === selected}
            >
              <span className="cal-cell-num">{Number(d.slice(8))}</span>
              <span className="cal-cell-items">
                {items.slice(0, 3).map((i) => (
                  <span key={i.key} className={['cal-cell-item', `is-${i.kind}`, i.done && 'is-done'].filter(Boolean).join(' ')}>{i.title}</span>
                ))}
                {items.length > 3 && <span className="cal-cell-more">+{items.length - 3}</span>}
              </span>
              <span className={items.length ? 'cal-cell-dot on' : 'cal-cell-dot'} aria-hidden />
            </button>
          )
        })}
      </div>
    </div>
  )
}

/**
 * What is on one day, as rows. A task is the task row every screen draws, with its hour where a
 * list has nothing (the day goes unsaid; a timed task's hour is already the slot). An event is a
 * line with its hour, in full ink — the thing with a fixed place in the day.
 */
export function DayList({ items, day, metaOf, onOpen, onMenu, hooks, onToggle }: {
  items: DayItem[]
  /** The day listed, for addressing a line taken off it. */
  day: string
  metaOf: (t: TaskItem) => MetaPart[]
  onOpen: (item: DayItem) => void
  /** An event's menu (right-click; a click on a sitting) — as on the timeline. */
  onMenu?: (item: DayItem, ref: BlockRef, at: Element | { x: number; y: number }) => void
  hooks?: CalendarHooks
  onToggle?: (ref: TaskRef, to: TaskStatus) => void
}) {
  if (items.length === 0) return <p className="cal-note">Nothing on this day.</p>
  return (
    <div className="cal-daylist">
      {items.map((item) => {
        if (item.kind === 'task') {
          return (
            <TaskRow
              key={item.key}
              taskId={item.ref.taskId}
              status={item.task.status}
              priority={item.task.priority}
              title={item.title}
              meta={metaOf(item)}
              onToggle={() => onToggle?.(item.ref, item.done ? 'open' : 'done')}
              toggleLabel={item.done ? 'Mark as not done' : 'Mark as done'}
              busy={!onToggle}
              opens
              onOpen={() => onOpen(item)}
              lead={<span className="cal-hour dim">{item.hasTime ? clock(minuteOf(item.at)) : 'due'}</span>}
              rowProps={{ className: 'cal-day-row' }}
            />
          )
        }
        const sub = [
          item.location,
          !item.allDay && item.end !== item.start && !item.forTask ? `until ${clock(minuteOf(item.end))}` : undefined,
        ].filter(Boolean).join(' · ')
        return (
          <button key={item.key} className={['row', 'cal-event-row', item.forTask && 'is-sitting', item.done && 'is-done'].filter(Boolean).join(' ')}
            onClick={(e) => { if (item.forTask && onMenu) onMenu(item, refOf(item, day), e.currentTarget); else onOpen(item) }}
            {...blockKeys(item, refOf(item, day), onMenu, hooks)}>
            <span className="cal-hour">{item.allDay ? 'all day' : clock(minuteOf(item.start))}</span>
            <span className="cal-event-body">
              <span className="cal-event-title">{item.title}</span>
              {sub && <span className="cal-event-sub">{sub}</span>}
            </span>
            {item.repeating && <RepeatMark />}
          </button>
        )
      })}
    </div>
  )
}

function refOf(item: DayItem & { kind: 'event' }, day: string): BlockRef {
  return blockRefOf(item, day, item.allDay ? 0 : minuteOf(item.start), item.allDay ? 24 * 60 : minuteOf(item.end))
}

function RepeatMark() {
  return (
    <svg className="cal-repeat" width="16" height="16" viewBox="0 0 16 16" aria-label="Repeats" role="img">
      <path d="M3 7 V6 a2.5 2.5 0 0 1 2.5 -2.5 H12 M10 1.5 L12 3.5 L10 5.5 M13 9 V10 a2.5 2.5 0 0 1 -2.5 2.5 H4 M6 14.5 L4 12.5 L6 10.5"
        fill="none" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}
