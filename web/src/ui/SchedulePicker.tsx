import { useEffect, useMemo, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import type { DueSpec } from '../format/pageDoc'
import { clock, relativeDay } from '../format/rowMeta'
import { addDays, weekdayIndex } from '../schedule/captureParse'
import { readTime, readTyped } from '../schedule/typed'
import type { Typed } from '../schedule/typed'
import {
  captureClock, dueParts, dueSpecOf, remindersFor, remindersOf, ALL_DAY_REMINDERS, PRIORITIES,
  TIMED_REMINDERS,
} from '../schedule/schedule'
import type { TaskBlock, When } from '../schedule/schedule'
import { lengthWord, reminderWord, uses24h } from '../schedule/words'
import { Mark, priorityDot } from './Pills'
import type { ScheduleView } from './ScheduleHost'
import { labelKey, labelWord } from '../schedule/labels'
import { SWATCHES, defaultLabelColour } from '../workspace/rowFacts'

/**
 * The editors behind the pills — the phone's Due sheet, Deadline sheet and priority menu, made for a
 * keyboard and a pointer. Nothing here is a browser date or time input: the month is the app's own
 * grid, a time is typed or picked from the day's half hours, and a whole date can be typed the way
 * capture reads one ("tomorrow 3pm", "fri", "25/12").
 */

const MONTHS_LONG = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August',
  'September', 'October', 'November', 'December']
const WEEKDAY_SHORT = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun']

/** "Fri 25 Dec", with the year when it is not this one. */
function dayWords(day: string, today: string): string {
  const [y, m, d] = day.split('-').map(Number) as [number, number, number]
  const base = `${WEEKDAY_SHORT[weekdayIndex(day)]} ${d} ${MONTHS_LONG[m - 1]!.slice(0, 3)}`
  return day.slice(0, 4) === today.slice(0, 4) ? base : `${base} ${y}`
}

// ---- typing a date ----

function TypeDate({ today, now, onPick, onEnter, placeholder }: {
  today: string
  now: number
  onPick: (t: Typed | null) => void
  onEnter: (t: Typed) => void
  placeholder: string
}) {
  const [text, setText] = useState('')
  const read = useMemo(() => readTyped(text, today, now), [text, today, now])
  const is24 = uses24h()
  useEffect(() => { onPick(read) }, [read]) // eslint-disable-line react-hooks/exhaustive-deps
  return (
    <div className="sched-type">
      <input
        data-autofocus
        value={text}
        onChange={(e) => setText(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === 'Enter' && read) { e.preventDefault(); onEnter(read) }
        }}
        placeholder={placeholder}
        aria-label="Type a date"
        spellCheck={false}
      />
      {text.trim() && (
        <span className={read ? 'sched-read' : 'sched-read none'} aria-live="polite">
          {read ? (read.clear ? 'No date' : `${dayWords(read.when!.day, today)}${read.when!.minute !== undefined ? ' ' + clock(read.when!.minute, is24) : ''}`) : 'Not a date'}
        </span>
      )}
    </div>
  )
}

// ---- the month ----

/** Six Monday-first weeks around [month] (`YYYY-MM`), as the phone's `sixWeeks`. */
function sixWeeks(month: string): string[] {
  const first = `${month}-01`
  const start = addDays(first, -weekdayIndex(first))
  return Array.from({ length: 42 }, (_, i) => addDays(start, i))
}

function shiftMonth(month: string, n: number): string {
  const [y, m] = month.split('-').map(Number) as [number, number]
  const t = new Date(Date.UTC(y, m - 1 + n, 1))
  return t.toISOString().slice(0, 7)
}

/**
 * A date on a month of day cells (`YantraDatePicker`): today solid, the chosen day on the soft disc,
 * the months either side faded and still pressable. Arrow keys walk days and weeks, Page Up/Down
 * turn the month, Enter confirms.
 */
export function MonthGrid({ selected, today, onSelect, onConfirm }: {
  selected: string | null
  today: string
  onSelect: (day: string) => void
  onConfirm?: () => void
}) {
  const [month, setMonth] = useState((selected ?? today).slice(0, 7))
  useEffect(() => { if (selected && selected.slice(0, 7) !== month) setMonth(selected.slice(0, 7)) }, [selected]) // eslint-disable-line react-hooks/exhaustive-deps
  const days = sixWeeks(month)
  const [y, m] = month.split('-').map(Number) as [number, number]
  const grid = useRef<HTMLDivElement>(null)

  const keys = (e: React.KeyboardEvent) => {
    const from = selected ?? today
    const step: Record<string, number> = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 }
    if (step[e.key] !== undefined) { e.preventDefault(); onSelect(addDays(from, step[e.key]!)) }
    else if (e.key === 'PageUp' || e.key === 'PageDown') {
      e.preventDefault()
      const to = shiftMonth(from.slice(0, 7), e.key === 'PageUp' ? -1 : 1)
      const d = Math.min(Number(from.slice(8)), 28)
      onSelect(`${to}-${String(d).padStart(2, '0')}`)
    } else if (e.key === 'Enter' && onConfirm) { e.preventDefault(); onConfirm() }
  }

  return (
    <div className="sched-month">
      <div className="sched-month-head">
        <span className="sched-month-name">{MONTHS_LONG[m - 1]}{String(y) !== today.slice(0, 4) ? ` ${y}` : ''}</span>
        <button type="button" className="sched-key" aria-label="Previous month" onClick={() => setMonth(shiftMonth(month, -1))}>
          <Mark name="back" />
        </button>
        <button type="button" className="sched-key" aria-label="Next month" onClick={() => setMonth(shiftMonth(month, 1))}>
          <Mark name="forward" />
        </button>
      </div>
      <div className="sched-week-letters" aria-hidden>
        {['M', 'T', 'W', 'T', 'F', 'S', 'S'].map((l, i) => <span key={i}>{l}</span>)}
      </div>
      <div className="sched-days" role="grid" tabIndex={0} ref={grid} onKeyDown={keys} aria-label="Pick a day">
        {days.map((d) => {
          const outside = d.slice(0, 7) !== month
          const cls = ['sched-day', d === today ? 'today' : '', d === selected ? 'chosen' : '', outside ? 'faded' : '']
            .filter(Boolean).join(' ')
          return (
            <button
              type="button"
              key={d}
              className={cls}
              tabIndex={-1}
              aria-pressed={d === selected}
              aria-label={dayWords(d, today)}
              onClick={() => { onSelect(d); if (outside) setMonth(d.slice(0, 7)); grid.current?.focus() }}
            >
              <span>{Number(d.slice(8))}</span>
            </button>
          )
        })}
      </div>
    </div>
  )
}

// ---- small parts ----

/** `SelectChip`: a capsule, on in the accent's soft fill. */
function Choice({ on, onClick, children, label }: { on: boolean; onClick: () => void; children: ReactNode; label?: string }) {
  return (
    <button type="button" className={on ? 'sched-choice on' : 'sched-choice'} aria-pressed={on} aria-label={label} onClick={onClick}>
      {children}
    </button>
  )
}

function Line({ mark, title, meta, onClick, trailing }: {
  mark: Parameters<typeof Mark>[0]['name']
  title: string
  meta: string
  onClick?: () => void
  trailing?: ReactNode
}) {
  return (
    <div className="sched-line">
      <button type="button" className="sched-line-main" onClick={onClick} disabled={!onClick}>
        <Mark name={mark} />
        <span className="sched-line-title">{title}</span>
        <span className="sched-line-meta">{meta}</span>
      </button>
      {trailing}
    </div>
  )
}

function Actions({ onClear, onCancel, onSet, setLabel = 'Set', canSet = true }: {
  onClear?: () => void
  onCancel: () => void
  onSet: () => void
  setLabel?: string
  canSet?: boolean
}) {
  return (
    <div className="sched-actions">
      {onClear && <button type="button" className="sched-word" onClick={onClear}>Clear</button>}
      <span className="sched-gap" />
      <button type="button" className="sched-word" onClick={onCancel}>Cancel</button>
      <button type="button" className="sched-set" disabled={!canSet} onClick={onSet}>{setLabel}</button>
    </div>
  )
}

/**
 * A time: typed ("930", "3pm", "15:45", ↑/↓ for a quarter hour) or picked from the day's half
 * hours, which scroll to the one chosen.
 */
function TimePick({ minute, onMinute }: { minute: number; onMinute: (m: number) => void }) {
  const is24 = uses24h()
  const [text, setText] = useState(clock(minute, is24))
  const list = useRef<HTMLDivElement>(null)
  useEffect(() => { setText(clock(minute, is24)) }, [minute, is24])
  useEffect(() => {
    const el = list.current?.querySelector<HTMLElement>('.on') ?? list.current?.querySelector<HTMLElement>(`[data-m="${Math.floor(minute / 30) * 30}"]`)
    if (el && list.current) list.current.scrollTop = el.offsetTop - list.current.clientHeight / 2 + el.offsetHeight / 2
  }, [minute])
  const commit = () => {
    const m = readTime(text)
    if (m === null) setText(clock(minute, is24))
    else onMinute(m)
  }
  return (
    <div className="sched-time">
      <input
        className="sched-time-field"
        value={text}
        aria-label="Time"
        spellCheck={false}
        onChange={(e) => setText(e.target.value)}
        onBlur={commit}
        onKeyDown={(e) => {
          if (e.key === 'Enter') { e.preventDefault(); commit() }
          if (e.key === 'ArrowUp' || e.key === 'ArrowDown') {
            e.preventDefault()
            const q = e.key === 'ArrowUp' ? 15 : -15
            onMinute(((Math.round(minute / 15) * 15 + q) % 1440 + 1440) % 1440)
          }
        }}
      />
      <div className="sched-slots" ref={list} role="listbox" aria-label="Times">
        {Array.from({ length: 48 }, (_, i) => i * 30).map((m) => (
          <button
            type="button"
            key={m}
            data-m={m}
            role="option"
            aria-selected={m === minute}
            className={m === minute ? 'sched-slot on' : 'sched-slot'}
            onClick={() => onMinute(m)}
          >{clock(m, is24)}</button>
        ))}
      </div>
    </div>
  )
}

const LENGTHS = [15, 30, 45, 60, 90, 120]

// ---- the editors ----

/**
 * Due: the Due sheet. Quick days, the month, a time, how long, and reminders — set together, so a
 * half-made choice is never written. Ctrl/⌘+Enter sets from anywhere in it.
 */
export function DueEditor({ due, onSet, onCancel }: {
  due: DueSpec | undefined
  onSet: (due: DueSpec | undefined) => void
  onCancel: () => void
}) {
  const { today, now } = captureClock()
  const had = dueParts(due)
  const [day, setDay] = useState(had?.day ?? today)
  const [minute, setMinute] = useState<number | undefined>(had?.minute)
  const [length, setLength] = useState<number | undefined>(had?.lengthMin)
  const [reminders, setReminders] = useState<number[]>(remindersOf(due))
  const [timeOpen, setTimeOpen] = useState(false)
  const is24 = uses24h()
  const timed = minute !== undefined

  /** `giveTime`: a fresh time starts at "On time"; the all-day offset goes with the all-day-ness. */
  const giveTime = (m: number) => {
    if (minute === undefined) setReminders((r) => remindersFor(r, false, true))
    setMinute(m)
  }
  const takeTime = () => {
    setMinute(undefined)
    setLength(undefined)
    setTimeOpen(false)
    setReminders((r) => remindersFor(r, true, false))
  }
  const spec = (w: When = { day, minute, lengthMin: length }, r = reminders) => dueSpecOf(w, r)
  const set = () => onSet(spec())

  const quick: Array<[string, string]> = [['Today', today], ['Tomorrow', addDays(today, 1)], ['Next week', addDays(today, 7)]]
  const options = timed ? TIMED_REMINDERS : ALL_DAY_REMINDERS

  return (
    <div
      className="sched-editor wide"
      aria-label="Due"
      onKeyDown={(e) => { if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) { e.preventDefault(); set() } }}
    >
      <h2 className="sched-title">Due</h2>
      {/* Two columns on a laptop: the day on the left, everything about the hour on the right —
          the phone's one tall sheet would run off a laptop's short window. */}
      <div className="sched-cols">
      <div className="sched-col">
      <TypeDate
        today={today}
        now={now}
        placeholder="Type a date — tomorrow 3pm, fri, 25/12"
        onPick={(t) => {
          if (!t?.when) return
          setDay(t.when.day)
          if (t.when.minute !== undefined) giveTime(t.when.minute)
        }}
        onEnter={(t) => {
          if (t.clear) { onSet(undefined); return }
          const w = t.when!
          const m = w.minute ?? minute
          const r = w.minute !== undefined && minute === undefined ? remindersFor(reminders, false, true) : reminders
          onSet(spec({ day: w.day, minute: m, lengthMin: m === undefined ? undefined : length }, r))
        }}
      />
      <div className="sched-chips">
        {quick.map(([label, d]) => <Choice key={label} on={day === d} onClick={() => setDay(d)}>{label}</Choice>)}
      </div>
      <MonthGrid selected={day} today={today} onSelect={setDay} onConfirm={set} />
      </div>

      <div className="sched-col">
      <Line
        mark="clock"
        title="Time"
        meta={timed ? clock(minute, is24) : 'None'}
        onClick={() => { if (!timed) giveTime(9 * 60); setTimeOpen((o) => !o || !timed) }}
        trailing={timed && (
          <button type="button" className="sched-x" aria-label="Clear time" onClick={takeTime}><Mark name="close" /></button>
        )}
      />
      {timed && timeOpen && <TimePick minute={minute} onMinute={giveTime} />}

      {timed && (
        <>
          <Line mark="length" title="Length" meta={length ? lengthWord(length) : 'None'} />
          <div className="sched-chips tight">
            <Choice on={!length} onClick={() => setLength(undefined)}>None</Choice>
            {LENGTHS.map((l) => <Choice key={l} on={length === l} onClick={() => setLength(l)}>{lengthWord(l)}</Choice>)}
          </div>
        </>
      )}

      <Line mark="alarm" title="Reminder" meta={reminders.length === 0 ? 'None' : reminders.length > 2 ? `${reminders.length} reminders` : reminders.map((r) => reminderWord(r, timed)).join(', ')} />
      <div className="sched-chips tight">
        {options.map((o) => {
          const on = reminders.includes(o)
          return (
            <Choice key={o} on={on} onClick={() => setReminders((r) => (on ? r.filter((x) => x !== o) : [...r, o]))}>
              {reminderWord(o, timed)}
            </Choice>
          )
        })}
        <Choice on={reminders.length === 0} onClick={() => setReminders([])}>None</Choice>
      </div>

      </div>
      </div>
      <div className="sched-foot">
        <p className="sched-summary">
          {relativeDay(day, today) ? `${relativeDay(day, today)} · ` : ''}{dayWords(day, today)}
          {timed ? ` · ${clock(minute, is24)}${length ? ` for ${lengthWord(length)}` : ''}` : ' · all day'}
        </p>
      <Actions onClear={due ? () => onSet(undefined) : undefined} onCancel={onCancel} onSet={set} />
      </div>
    </div>
  )
}

/** Deadline: a day, the `DateSheet`. */
export function DeadlineEditor({ deadline, onSet, onCancel }: {
  deadline: string | undefined
  onSet: (day: string | undefined) => void
  onCancel: () => void
}) {
  const { today, now } = captureClock()
  const [day, setDay] = useState<string | null>(deadline ?? null)
  return (
    <div
      className="sched-editor"
      aria-label="Deadline"
      onKeyDown={(e) => { if (e.key === 'Enter' && (e.metaKey || e.ctrlKey) && day) { e.preventDefault(); onSet(day) } }}
    >
      <h2 className="sched-title">Deadline</h2>
      <TypeDate
        today={today}
        now={now}
        placeholder="Type a date — fri, 25/12, next week"
        onPick={(t) => { if (t?.when) setDay(t.when.day) }}
        onEnter={(t) => onSet(t.clear ? undefined : t.when!.day)}
      />
      <MonthGrid selected={day} today={today} onSelect={setDay} onConfirm={() => day && onSet(day)} />
      <Actions onClear={deadline ? () => onSet(undefined) : undefined} onCancel={onCancel} onSet={() => day && onSet(day)} canSet={!!day} />
    </div>
  )
}

/** Priority: the select menu — High, Medium, Low, each with its dot, and Clear when one is set. */
export function PriorityMenu({ priority, onSet }: { priority: string | undefined; onSet: (p: string | undefined) => void }) {
  const current = priority?.toLowerCase()
  return (
    <div className="sched-menu" role="menu" aria-label="Priority">
      {PRIORITIES.map((p) => (
        <button type="button" key={p} role="menuitemradio" aria-checked={current === p.toLowerCase()} className="sched-item" onClick={() => onSet(p)}>
          <span className="sched-dot" style={{ background: priorityDot(p) }} />
          <span>{p}</span>
          {current === p.toLowerCase() && <Mark name="tick" />}
        </button>
      ))}
      {priority && <button type="button" role="menuitem" className="sched-item quiet" onClick={() => onSet(undefined)}>Clear</button>}
    </div>
  )
}

/**
 * A row's own menu (right-click): the quick days straight away, then the editors. A laptop thing —
 * the phone reaches these through the task's page — and so made only of the phone's own choices.
 */
export function RowMenu({ task, onDue, onPriority, onMore }: {
  task: TaskBlock
  onDue: (due: DueSpec | undefined) => void
  onPriority: (p: string | undefined) => void
  onMore: (view: ScheduleView) => void
}) {
  const { today } = captureClock()
  const had = dueParts(task.due)
  /** A quick day keeps the time and reminders a due already has; it only moves the day. */
  const toDay = (day: string) => onDue(dueSpecOf({ day, minute: had?.minute, lengthMin: had?.lengthMin }, remindersOf(task.due)))
  const items: Array<[string, string, string]> = [
    ['Today', today, 'Today'],
    ['Tomorrow', addDays(today, 1), 'Tomorrow'],
    ['Next week', addDays(today, 7), dayWords(addDays(today, 7), today)],
  ]
  return (
    <div className="sched-menu" role="menu" aria-label={`Schedule ${task.title}`}>
      <p className="sched-menu-head">Due</p>
      {items.map(([label, day, hint]) => (
        <button type="button" key={label} role="menuitem" className="sched-item" onClick={() => toDay(day)}>
          <Mark name="calendar" />
          <span>{label}</span>
          {hint !== label && <span className="sched-hint">{hint}</span>}
        </button>
      ))}
      <button type="button" role="menuitem" className="sched-item" onClick={() => onMore('due')}>
        <Mark name="clock" /><span>Pick a date and time…</span><kbd>D</kbd>
      </button>
      {task.due && (
        <button type="button" role="menuitem" className="sched-item quiet" onClick={() => onDue(undefined)}>
          <Mark name="close" /><span>No date</span>
        </button>
      )}
      <div className="sched-sep" />
      <button type="button" role="menuitem" className="sched-item" onClick={() => onMore('deadline')}>
        <Mark name="deadline" /><span>Deadline…</span><kbd>⇧D</kbd>
      </button>
      <p className="sched-menu-head">Priority <kbd>P</kbd></p>
      <div className="sched-chips menu-chips">
        {PRIORITIES.map((p) => (
          <Choice key={p} on={task.priority?.toLowerCase() === p.toLowerCase()} onClick={() => onPriority(task.priority?.toLowerCase() === p.toLowerCase() ? undefined : p)}>
            <span className="sched-dot" style={{ background: priorityDot(p) }} />{p}
          </Choice>
        ))}
      </div>
    </div>
  )
}

/**
 * Adding a label — `LabelPickerDialog`: search the labels there are, or type a new name and make it.
 * A label already on the task is not offered; typing its name says so rather than showing nothing.
 * Enter takes the first thing offered. The label's colour is the registry's, or the palette's seed
 * for its name, as the phone gives a new one; recolouring and deleting labels stay on the phone.
 */
export function LabelPicker({ all, attached, colours, onPick }: {
  all: string[]
  attached: string[]
  colours?: Map<string, number>
  onPick: (name: string) => void
}) {
  const [query, setQuery] = useState('')
  const word = labelWord(query)
  const on = new Set(attached.map(labelKey))
  const matches = all.filter((n) => !on.has(labelKey(n)) && n.toLowerCase().includes(word.toLowerCase()))
  const exact = word !== '' && all.some((n) => labelKey(n) === labelKey(word))
  const alreadyOn = exact && on.has(labelKey(word))
  const create = word !== '' && !exact
  const first = matches[0] ?? (create ? word : undefined)
  return (
    <div className="sched-editor sched-labels">
      <p className="sched-title">Add label</p>
      <label className="sched-type">
        <input
          data-autofocus
          value={query}
          placeholder="Search or create…"
          aria-label="Search or create a label"
          onChange={(e) => setQuery(e.target.value)}
          onKeyDown={(e) => { if (e.key === 'Enter' && first) { e.preventDefault(); onPick(first) } }}
        />
      </label>
      <div className="sched-menu flat" role="menu" aria-label="Labels">
        {matches.map((n) => (
          <button type="button" key={n} role="menuitem" className="sched-item" onClick={() => onPick(n)}>
            <span className="sched-dot" style={{ background: dotOf(n, colours) }} />
            <span>{n}</span>
          </button>
        ))}
        {alreadyOn && <p className="sched-note">"{word}" is already on this task</p>}
        {create && (
          <button type="button" role="menuitem" className="sched-item strong" onClick={() => onPick(word)}>
            <span className="sched-dot" style={{ background: dotOf(word, colours) }} />
            <span>Create "{word}"</span>
          </button>
        )}
        {all.length === 0 && word === '' && <p className="sched-note">No labels yet. Type a name to make one.</p>}
      </div>
    </div>
  )
}

function dotOf(name: string, colours?: Map<string, number>): string {
  const stored = colours?.get(labelKey(name)) ?? defaultLabelColour(name)
  const s = SWATCHES.find((x) => x.light === stored || x.dark === stored)
  const css = (v: number) => '#' + (v & 0xFFFFFF).toString(16).padStart(6, '0')
  return `light-dark(${css(s ? s.light : stored)}, ${css(s ? s.dark : stored)})`
}
