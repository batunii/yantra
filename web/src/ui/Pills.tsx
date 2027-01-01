import type { ReactNode } from 'react'
import type { TaskRef } from '../schedule/drag'
import type { TaskBlock } from '../schedule/schedule'
import { captureClock } from '../schedule/schedule'
import { deadlineWords, dueWords } from '../schedule/words'
import type { PillTone } from '../schedule/words'
import { useSchedule } from './ScheduleHost'
import type { ScheduleView } from './ScheduleHost'
import { withoutLabel } from '../schedule/labels'
import { defaultLabelColour } from '../workspace/rowFacts'
import type { Workspace } from '../workspace/workspace'
import { hue } from './TaskRow'
import './schedule.css'

/**
 * The property pill — **the one component** for every round "tap to change" property on a task's
 * page (design-system: round pill = tap to change).
 *
 * Set, it says the fact in the colour that fact deserves (`chipStyleFor`): a due today in the accent,
 * one gone past in crimson, a deadline on its day in amber, High priority crimson, Medium amber.
 * Unset, it is an offer — "+ Due" — in the quiet ink on the raised fill, findable without competing.
 */
export function Pill({ mark, tone = 'plain', ghost = false, hue: tint, onClick, children, label, title }: {
  mark?: MarkName
  tone?: PillTone | 'high' | 'medium'
  /** A label's stored colour: the pill wears that label's wash, words and mark (`chipStyleFor`). */
  hue?: number
  /** An offer rather than a fact: "+ Deadline". */
  ghost?: boolean
  onClick: (e: React.MouseEvent<HTMLButtonElement>) => void
  children: ReactNode
  label?: string
  title?: string
}) {
  const cls = ['pill', ghost ? 'ghost' : tint !== undefined ? 'tone-label' : `tone-${tone}`].join(' ')
  return (
    <button type="button" className={cls} style={tint !== undefined ? hue(tint) : undefined} onClick={onClick} aria-label={label} title={title}>
      {mark && <Mark name={mark} />}
      <span>{children}</span>
    </button>
  )
}

/**
 * A task page's properties, in the phone's order (`PropertyRow`): what the task has first — Priority,
 * Due, Deadline, its assignee — then the offers for what it could have.
 */
export function PropertyPills({ task, taskRef, ws }: { task: TaskBlock; taskRef: TaskRef; ws?: Workspace }) {
  const api = useSchedule()
  if (!api) return null
  const { today } = captureClock()
  const open = (view: ScheduleView) => (e: React.MouseEvent<HTMLButtonElement>) => api.edit(taskRef, view, e.currentTarget)

  const set: ReactNode[] = []
  const unset: ReactNode[] = []
  if (task.priority) {
    const p = task.priority.toLowerCase()
    set.push(
      <Pill key="priority" mark="priority" tone={p === 'high' ? 'high' : p === 'medium' ? 'medium' : 'plain'} onClick={open('priority')} title="Priority (P on a row)">
        Priority · {task.priority}
      </Pill>,
    )
  } else unset.push(<Pill key="priority" ghost onClick={open('priority')}>+ Priority</Pill>)

  if (task.due) {
    const w = dueWords(task.due, today)
    set.push(
      <Pill key="due" mark={w.alarm ? 'alarm' : 'calendar'} tone={w.tone} onClick={open('due')} title="Due (D on a row)">
        Due · {w.text}
      </Pill>,
    )
  } else unset.push(<Pill key="due" ghost onClick={open('due')}>+ Due</Pill>)

  if (task.deadline) {
    const w = deadlineWords(task.deadline, today)
    set.push(
      <Pill key="deadline" mark="deadline" tone={w.tone} onClick={open('deadline')} title={`Deadline ${task.deadline}`}>
        Deadline · {w.text}
      </Pill>,
    )
  } else unset.push(<Pill key="deadline" ghost onClick={open('deadline')}>+ Deadline</Pill>)

  // A label is a fact about the task exactly as a due date is, so it follows what is set and comes
  // before the offers (`PropertyRow`). A click takes it off, as a tap does on the phone.
  task.labels.forEach((name) => {
    set.push(
      <Pill
        key={'label:' + name} hue={ws?.labels?.get(name.trim().toLowerCase()) ?? defaultLabelColour(name)}
        onClick={() => { void api.patch(taskRef, withoutLabel(name), `Unlabel ${task.title}`) }}
        title={`Remove #${name}`} label={`${name}, remove label`}
      >
        {/* `#bug`, as the phone's chip draws it: the hash in the label's own colour, where the
            label mark was, so a label is one look wherever it appears. */}
        <span className="pill-hash" aria-hidden>#</span>{name.replace(/^#/, '')}
      </Pill>,
    )
  })

  // Shown, not edited here: the phone assigns from the repository's roster, which the laptop does
  // not fetch yet. Clicking it does nothing rather than offering a list that would be guessed.
  if (task.assignee) {
    set.push(
      // Coloured text, not a pill: it is information here, not something to tap.
      <span key="assignee" className="pills-who" title="Assigned on the phone">
        <Mark name="person" /><span>@{task.assignee}</span>
      </span>,
    )
  }

  unset.push(<Pill key="label" ghost onClick={open('label')} title="Add a label">+ Label</Pill>)

  return <div className="pills" aria-label="Properties">{set}{unset}</div>
}

/** Priority's ink (`priorityInk`): crimson, amber, and the quiet ink for Low. */
export function priorityDot(name: string): string {
  switch (name.toLowerCase()) {
    case 'high': return 'var(--danger)'
    case 'medium': return 'var(--warning)'
    default: return 'var(--text-dim)'
  }
}

export type MarkName =
  | 'calendar' | 'alarm' | 'clock' | 'deadline' | 'priority' | 'person' | 'close' | 'back' | 'forward'
  | 'tick' | 'length' | 'label'

/** The small marks the pills and editors carry, drawn in the row's own stroke (1.3 on 12). */
export function Mark({ name }: { name: MarkName }) {
  const p = { fill: 'none', stroke: 'currentColor', strokeWidth: 1.3, strokeLinecap: 'round' as const, strokeLinejoin: 'round' as const }
  let body: ReactNode
  switch (name) {
    case 'calendar':
      body = <><rect x="1.5" y="2.5" width="9" height="8" rx="1.8" {...p} /><path d="M1.5 5.2 H10.5 M4 1.2 V3.4 M8 1.2 V3.4" {...p} /></>
      break
    case 'alarm':
      body = <><circle cx="6" cy="6.6" r="3.9" {...p} /><path d="M6 4.6 V6.7 L7.4 7.6 M1.6 2.6 L3 1.4 M10.4 2.6 L9 1.4" {...p} /></>
      break
    case 'clock':
      body = <><circle cx="6" cy="6" r="4.6" {...p} /><path d="M6 3.4 V6 L7.8 7.2" {...p} /></>
      break
    case 'deadline':
      body = <><path d="M2.5 11 V1.5" {...p} /><path d="M2.5 2 H9.5 L8 4.25 L9.5 6.5 H2.5" {...p} /></>
      break
    case 'priority':
      body = <><path d="M6 1.5 V7.4" {...p} strokeWidth={1.6} /><circle cx="6" cy="10" r="0.9" fill="currentColor" /></>
      break
    case 'person':
      body = <><circle cx="6" cy="4" r="2.2" {...p} /><path d="M2 10.8 C2.4 8.4 4 7.4 6 7.4 C8 7.4 9.6 8.4 10 10.8" {...p} /></>
      break
    case 'close':
      body = <path d="M3 3 L9 9 M9 3 L3 9" {...p} />
      break
    case 'back':
      body = <path d="M7.5 2.5 L4 6 L7.5 9.5" {...p} />
      break
    case 'forward':
      body = <path d="M4.5 2.5 L8 6 L4.5 9.5" {...p} />
      break
    case 'tick':
      body = <path d="M2.5 6.2 L5 8.6 L9.5 3.4" {...p} />
      break
    case 'label':
      // YantraMark.Label, from its 28 grid: a tag with its hole.
      body = <><path d="M6 2.15 H9.85 V6 L5.15 10.7 L1.3 6.85 Z" {...p} /><circle cx="8.15" cy="3.85" r="0.65" fill="currentColor" /></>
      break
    case 'length':
      body = <path d="M1.5 6 H10.5 M1.5 3.5 V8.5 M10.5 3.5 V8.5" {...p} />
      break
  }
  return <svg className="mark" width="12" height="12" viewBox="0 0 12 12" aria-hidden focusable="false">{body}</svg>
}
