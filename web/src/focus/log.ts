/**
 * The focus log — `focus/YYYY-MM.log` in a workspace — read and written the phone's way.
 *
 * One session per line, tab-separated, appended and never rewritten (`WorkspaceStore.appendFocus`):
 *
 *     id · nodeId · startedMs · endedMs · plannedSecs · actualSecs · finished(0/1) · outcome · by · device
 *
 * A session is written twice: once when it starts (no end, no actual) and once when it ends. That is
 * what lets another device see a clock is running without anything live between them — the opening
 * line syncs while the session is still going. Which line is current is [collapse]'s rule, shared
 * with Android's `FocusLog` and pinned by `conformance/focus/lock.json`.
 *
 * Fields past the tenth are ignored, and a line written before the outcome existed (seven fields)
 * reads its boolean the way that build meant it (`WorkspaceReconciler.readSessions`).
 */

export const OUTCOME = {
  RAN_OUT: 'ran_out',
  STOPPED: 'stopped',
  INTERRUPTED: 'interrupted',
  LOST: 'lost',
  DISCARDED: 'discarded',
} as const

/** Under this without reaching a target is a mis-tap, recorded as discarded (`FocusOutcome`). */
export const MIN_KEPT_SECS = 60

export function wouldBeKept(elapsedSecs: number, plannedSecs: number): boolean {
  return elapsedSecs >= MIN_KEPT_SECS || (plannedSecs >= 1 && plannedSecs <= elapsedSecs)
}

export interface FocusSession {
  id: string
  nodeId: string
  startedMs: number
  endedMs: number | null
  /** Zero is an open session — a stopwatch, nothing promised. */
  plannedSecs: number
  actualSecs: number | null
  outcome: string
  /** The login it was timed by; null in Personal and on every line from before it was written. */
  by: string | null
  /** The device it ran on ("Galaxy S24", "Chrome on Mac"); absent on older lines. */
  device?: string | null
}

const num = (s: string | undefined): number | null => {
  if (s === undefined || s === '' || !/^-?\d+$/.test(s)) return null
  return Number(s)
}

export function parseLine(line: string): FocusSession | null {
  const f = line.split('\t')
  if (f.length < 7) return null
  const started = num(f[2])
  if (started === null) return null
  return {
    id: f[0]!,
    nodeId: f[1]!,
    startedMs: started,
    endedMs: num(f[3]),
    plannedSecs: num(f[4]) ?? 0,
    actualSecs: num(f[5]),
    outcome: f[7] ? f[7] : f[6] === '1' ? OUTCOME.RAN_OUT : OUTCOME.STOPPED,
    by: f[8] ? f[8] : null,
    device: f[9] && f[9].trim() ? f[9] : null,
  }
}

/** `WorkspaceReconciler.sessionLine`, byte for byte — trailing empty fields trimmed. */
export function sessionLine(s: FocusSession): string {
  return [
    s.id, s.nodeId, String(s.startedMs), s.endedMs === null ? '' : String(s.endedMs), String(s.plannedSecs),
    s.actualSecs === null ? '' : String(s.actualSecs),
    // The old boolean, still written for builds from before the outcome. A start line says
    // "ran_out"/1 too: that is the entity's default, and what the phone has always written.
    s.outcome === OUTCOME.RAN_OUT ? '1' : '0',
    s.outcome,
    s.by ?? '',
    (s.device ?? '').replace(/[\t\r\n]/g, ' ').trim(),
  ].join('\t').replace(/\t+$/, '')
}

/** The end time on a raw line, or null for an opening line. */
export function endedAt(line: string): number | null {
  return num(line.split('\t')[3])
}

/**
 * One item per id: a closing line beats an opening one, and of two closing lines **the earliest
 * end wins** — a session is over the first time anybody, anywhere, stopped it ("Stop it here" on
 * one device, a late stop on the other). Order-free for ends, so a merge that took the halves the
 * other way round lands on the same session. Ids keep their first position. Android: `FocusLog`.
 */
export function collapse<T>(items: Iterable<T>, id: (t: T) => string, ended: (t: T) => number | null): T[] {
  const kept = new Map<string, T>()
  for (const item of items) {
    const key = id(item)
    const held = kept.get(key)
    if (held === undefined || wins(ended(item), ended(held))) kept.set(key, item)
  }
  return [...kept.values()]
}

function wins(challenger: number | null, held: number | null): boolean {
  if (held === null) return true
  if (challenger === null) return false
  return challenger < held
}

export function collapseLines(lines: Iterable<string>): string[] {
  return collapse(lines, (l) => l.split('\t', 1)[0]!, endedAt)
}

export const FOCUS_DIR = 'focus'
/** Where the log lived while the feature was called Pomodoro: read, never written. */
export const LEGACY_DIR = 'pomodoro'

export function isFocusLog(path: string): boolean {
  return path.endsWith('.log') && (path.startsWith(FOCUS_DIR + '/') || path.startsWith(LEGACY_DIR + '/'))
}

/** The month file a session lives in: its start, in this device's zone (as the phone does). */
export function logPath(startedMs: number): string {
  const d = new Date(startedMs)
  return `${FOCUS_DIR}/${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}.log`
}

/**
 * Every session in a workspace's logs, one per id. Files in name order, `focus/` before
 * `pomodoro/` for the same month, as `WorkspaceStore.readFocus` lists them.
 */
export function readSessions(files: Array<{ path: string; text: string }>): FocusSession[] {
  const name = (p: string) => p.slice(p.lastIndexOf('/') + 1)
  const ordered = files
    .filter((f) => isFocusLog(f.path))
    .map((f, i) => ({ ...f, i, legacy: f.path.startsWith(LEGACY_DIR + '/') }))
    .sort((a, b) => (name(a.path) < name(b.path) ? -1 : name(a.path) > name(b.path) ? 1 : Number(a.legacy) - Number(b.legacy) || a.i - b.i))
  const sessions: FocusSession[] = []
  for (const f of ordered) {
    for (const line of f.text.split('\n')) {
      if (!line.trim()) continue
      const s = parseLine(line)
      if (s) sessions.push(s)
    }
  }
  return collapse(sessions, (s) => s.id, (s) => s.endedMs)
}

/** One more line on a log's text. */
export function appendLine(text: string, line: string): string {
  const body = text === '' || text.endsWith('\n') ? text : text + '\n'
  return body + line.replace(/\n+$/, '') + '\n'
}

/**
 * Two versions of one log file, merged as the phone merges them (`ConflictResolver.mergeLog`): the
 * union of both sides' lines, conflict markers dropped, one line per id by [collapse].
 */
export function mergeLog(local: string, remote: string): string {
  const lines = [...remote.split('\n'), ...local.split('\n')]
    .filter((l) => l.trim() !== '' && !l.startsWith('<<<') && !l.startsWith('===') && !l.startsWith('>>>'))
  return collapseLines(lines).join('\n') + '\n'
}

/** `sessionClock` (SessionClock.kt): m:ss under an hour, h:mm:ss over; never negative. */
export function sessionClock(secs: number): string {
  const s = Math.max(0, Math.floor(secs))
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), r = s % 60
  const two = (n: number) => String(n).padStart(2, '0')
  return h > 0 ? `${h}:${two(m)}:${two(r)}` : `${m}:${two(r)}`
}
