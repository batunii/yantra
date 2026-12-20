import type { DueSpec } from '../format/pageDoc'
import { clock, dayLabel } from '../format/rowMeta'
import { dueParts, remindersOf, REMIND_ON_THE_DAY, REMIND_ON_TIME } from './schedule'

/**
 * What the property pills and the Due editor say — the phone's words (`chipFor`, `Dates`,
 * `DueSheet`), so a task reads the same on both.
 */

export type PillTone = 'plain' | 'today' | 'late' | 'warn'

/** Whether this browser writes times on a 24-hour clock, as the phone follows its own setting. */
export function uses24h(): boolean {
  try {
    const hc = new Intl.DateTimeFormat(undefined, { hour: 'numeric' }).resolvedOptions().hourCycle
    return hc === 'h23' || hc === 'h24'
  } catch {
    return true
  }
}

/**
 * The Due pill: "Today", "Tomorrow 15:00", "21 Dec 2:00 PM", and " · overdue" once its day has gone.
 * Red past, the accent today, neutral further out (`chipFor`'s DUE branch).
 */
export function dueWords(due: DueSpec, today: string, is24 = uses24h()): { text: string; tone: PillTone; alarm: boolean } {
  const p = dueParts(due)
  if (!p) return { text: 'Unreadable', tone: 'plain', alarm: false }
  const base = dayLabel(p.day, today) + (p.minute !== undefined ? ' ' + clock(p.minute, is24) : '')
  const alarm = due.reminderMin !== undefined
  if (p.day < today) return { text: `${base} · overdue`, tone: 'late', alarm }
  return { text: base, tone: p.day === today ? 'today' : 'plain', alarm }
}

/** The deadline pill: "3d left", "Due today", "2d over" — neutral, amber on the day, red after. */
export function deadlineWords(day: string, today: string): { text: string; tone: PillTone } {
  const days = Math.round((Date.parse(day + 'T00:00:00Z') - Date.parse(today + 'T00:00:00Z')) / 86_400_000)
  if (days > 0) return { text: `${days}d left`, tone: 'plain' }
  if (days === 0) return { text: 'Due today', tone: 'warn' }
  return { text: `${-days}d over`, tone: 'late' }
}

export function reminderWord(min: number, timed: boolean): string {
  switch (min) {
    case REMIND_ON_TIME: return timed ? 'On time' : 'None'
    case 30: return '30 min before'
    case 60: return '1 hour before'
    case 1440: return '1 day before'
    case REMIND_ON_THE_DAY: return 'On the day (9:00)'
    default: return `${min} min before`
  }
}

/** Two spelled out, more counted (`remindersLabel`). */
export function remindersWords(offsets: number[], timed: boolean): string {
  if (offsets.length === 0) return 'None'
  if (offsets.length <= 2) return offsets.map((o) => reminderWord(o, timed)).join(', ')
  return `${offsets.length} reminders`
}

/** "30m", "1h", "1h 30m" — a length as the calendar's chips say it. */
export function lengthWord(minutes: number): string {
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  if (h === 0) return `${m}m`
  return m === 0 ? `${h}h` : `${h}h ${m}m`
}

export { remindersOf }
