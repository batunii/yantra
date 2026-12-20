import type { MouseEvent, ReactNode } from 'react'
import type { MetaPart } from '../format/rowMeta'
import type { TaskStatus } from '../format/pageDoc'
import type { RailBucket, RailTask, TaskRef } from '../calendar/model'
import { RAIL_CHIPS, RAIL_LABEL } from '../calendar/model'
import { TASK_DRAG_TYPE } from '../calendar/hooks'
import { dayName, besideName } from '../calendar/dates'
import { relativeDay } from '../format/rowMeta'
import { TaskRow } from './TaskRow'
import { useFadeRow } from './FadeRow'

/**
 * The tasks beside the day — `TaskRail.kt`. A calendar can only draw what has a date, so the task
 * most in need of a time is the one it cannot show; this is that list, cut four ways.
 *
 * **The first chip is the day on screen.** On another day than today it is named for that day and
 * holds the day's own tasks, then — under "Still today" — today's still waiting for a time, because
 * planning tomorrow is often moving today's leftovers onto it. The chips themselves never move or
 * multiply.
 */
export function Tray({
  shelves, shelf, onShelf, day, today, metaOf, onOpen, onToggle, armed, onArm, draggable,
}: {
  shelves: Map<RailBucket, RailTask[]>
  shelf: RailBucket
  onShelf: (b: RailBucket) => void
  /** The day on screen. */
  day: string
  today: string
  /** A row's meta line, read against the day it sits under. */
  metaOf: (t: RailTask, under: string) => MetaPart[]
  onOpen: (t: RailTask) => void
  onToggle?: (ref: TaskRef, to: TaskStatus) => void
  /** The task lifted, waiting for an hour — only when scheduling is wired. */
  armed: string | null
  onArm?: (t: RailTask | null) => void
  draggable: boolean
}) {
  const chipRow = useFadeRow<HTMLDivElement>()
  const shown = shelf === 'day' ? 'today' : shelf
  const planningOther = shelves.has('day')
  const ownDay = shown === 'today' && planningOther ? shelves.get('day') ?? [] : null
  const tasks = shelves.get(shown) ?? []

  const row = (t: RailTask, under: string) => {
    const isArmed = armed === t.key
    const click = (e: MouseEvent) => {
      if ((e.target as Element).closest('button')) return
      if (onArm) onArm(isArmed ? null : t)
      else onOpen(t)
    }
    return (
      <TaskRow
        key={t.key}
        taskId={t.ref.taskId}
        status={t.task.status}
        priority={t.task.priority}
        title={<>{t.title}{t.sittings > 1 && <span className="cal-planned"> · planned {t.sittings}×</span>}</>}
        meta={metaOf(t, under)}
        onToggle={() => onToggle?.(t.ref, t.task.status === 'done' ? 'open' : 'done')}
        toggleLabel={t.task.status === 'done' ? 'Mark as not done' : 'Mark as done'}
        busy={!onToggle}
        opens
        onOpen={() => onOpen(t)}
        rowProps={{
          className: ['cal-rail-row', isArmed && 'is-armed', onArm && 'is-armable'].filter(Boolean).join(' '),
          onClick: click,
          draggable,
          onDragStart: draggable ? (e) => {
            e.dataTransfer.setData(TASK_DRAG_TYPE, JSON.stringify(t.ref))
            e.dataTransfer.setData('text/plain', t.title)
            e.dataTransfer.effectAllowed = 'move'
          } : undefined,
        }}
      />
    )
  }

  let body: ReactNode
  if (tasks.length === 0 && (ownDay === null || ownDay.length === 0)) {
    body = <p className="cal-note">{emptyWord(ownDay !== null ? 'day' : shown, day, today)}</p>
  } else {
    body = (
      <>
        {ownDay !== null && ownDay.length === 0 && <p className="cal-note">{emptyWord('day', day, today)}</p>}
        {ownDay?.map((t) => row(t, day))}
        {ownDay !== null && tasks.length > 0 && <p className="cal-still mono">Still today</p>}
        {/* Today's rows are today's whatever day is on screen: the chip or heading says so. */}
        {tasks.map((t) => row(t, shown === 'today' ? today : day))}
      </>
    )
  }

  return (
    <section className="cal-tray" aria-label="Tasks waiting for a time">
      <div className={['cal-chips', chipRow.className].filter(Boolean).join(' ')} role="tablist" ref={chipRow.ref} onWheel={chipRow.onWheel}>
        {RAIL_CHIPS.map((b) => {
          const first = b === 'today'
          const count = (shelves.get(b)?.length ?? 0) + (first ? shelves.get('day')?.length ?? 0 : 0)
          const name = first && planningOther ? shelfName(day, today) : RAIL_LABEL[b]
          return (
            <button key={b} role="tab" aria-selected={b === shown} className={b === shown ? 'cal-chip on' : 'cal-chip'}
              onClick={(e) => { onShelf(b); reveal(e.currentTarget) }}>
              {name}{count > 0 && <span className="cal-chip-count">{count}</span>}
            </button>
          )
        })}
      </div>
      {armed && onArm && <p className="cal-hint">Click a time on the day</p>}
      <div className="cal-rail-list" key={shown + day}>{body}</div>
    </section>
  )
}

/** A chosen chip brought fully into view; the first and last take the row to its very ends. */
function reveal(chip: HTMLElement) {
  const row = chip.parentElement
  if (!row) return
  if (!chip.nextElementSibling) row.scrollTo({ left: row.scrollWidth, behavior: 'smooth' })
  else if (!chip.previousElementSibling) row.scrollTo({ left: 0, behavior: 'smooth' })
  else chip.scrollIntoView({ block: 'nearest', inline: 'nearest', behavior: 'smooth' })
}

/** The day's own shelf is named for it — "Tomorrow", "Wed 23". */
function shelfName(day: string, today: string): string {
  return relativeDay(day, today) ?? `${dayName(day, today).slice(0, 3)} ${besideName(day, today).split(' ')[0]}`
}

/** What an empty shelf says. Each one means something different, so none says "No items". */
function emptyWord(shelf: RailBucket, day: string, today: string): string {
  switch (shelf) {
    case 'today': return 'Nothing due today.'
    case 'day': {
      const r = relativeDay(day, today)?.toLowerCase()
      return `Nothing due ${r === 'tomorrow' || r === 'yesterday' ? r : 'that day'}.`
    }
    case 'soon': return 'No deadlines coming up.'
    case 'undated': return 'Everything has a date.'
    case 'other': return 'Nothing else waiting.'
  }
}

