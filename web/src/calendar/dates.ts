import { addDays, relativeDay } from '../format/rowMeta'
import { weekdayIndex } from './model'

/** The calendar's wording for days — `ui/format/Dates.kt`, the parts the calendar says. */

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']
const MONTHS_LONG = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December']
const WEEKDAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun']
const WEEKDAYS_LONG = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday']

const parts = (day: string) => day.split('-').map(Number) as [number, number, number]

/** "Today" / "Tomorrow" / "Yesterday", or the weekday: "Friday". */
export function dayName(day: string, today: string): string {
  return relativeDay(day, today) ?? WEEKDAYS_LONG[weekdayIndex(day)]!
}

/**
 * The date beside a day's name. A day called Today / Tomorrow / Yesterday gave up its weekday to be
 * called that, so its date gives it back ("Sun 20 Dec"); one called by its weekday needs "21 Dec".
 */
export function besideName(day: string, today: string): string {
  const [, m, d] = parts(day)
  const date = `${d} ${MONTHS[m - 1]}`
  const near = day === today || day === addDays(today, 1) || day === addDays(today, -1)
  return near ? `${WEEKDAYS[weekdayIndex(day)]} ${date}` : date
}

/** "21 – 27 Dec", or "28 Dec – 3 Jan" across a month's end. */
export function weekSpan(days: string[]): string {
  const [, fm, fd] = parts(days[0]!)
  const [, tm, td] = parts(days[days.length - 1]!)
  return fm === tm ? `${fd} – ${td} ${MONTHS[tm - 1]}` : `${fd} ${MONTHS[fm - 1]} – ${td} ${MONTHS[tm - 1]}`
}

/** "December". */
export function monthName(day: string): string {
  return MONTHS_LONG[parts(day)[1] - 1]!
}

/** "Monday 21 December" — what a day is called aloud. */
export function longDay(day: string): string {
  const [, m, d] = parts(day)
  return `${WEEKDAYS_LONG[weekdayIndex(day)]} ${d} ${MONTHS_LONG[m - 1]}`
}

/** The weekday's letter, Monday first: "M". */
export function weekdayLetter(day: string): string {
  return WEEKDAYS_LONG[weekdayIndex(day)]![0]!
}

/** "Mon". */
export function weekdayShort(day: string): string {
  return WEEKDAYS[weekdayIndex(day)]!
}

/** "9:00" — a block's time, with no leading zero, as the phone writes it on a block. */
export function blockTime(minute: number): string {
  return `${Math.floor(minute / 60)}:${String(minute % 60).padStart(2, '0')}`
}

/** The same day in the month [delta] months away, or its last day when it has none. */
export function addMonths(day: string, delta: number): string {
  const [y, m, d] = parts(day)
  const total = y * 12 + (m - 1) + delta
  const ny = Math.floor(total / 12), nm = total % 12
  const last = new Date(Date.UTC(ny, nm + 1, 0)).getUTCDate()
  return `${String(ny).padStart(4, '0')}-${String(nm + 1).padStart(2, '0')}-${String(Math.min(d, last)).padStart(2, '0')}`
}
