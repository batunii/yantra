import type { FocusSession } from './log'

/**
 * One clock across all your devices, without anything live between them — Android's `FocusLock`,
 * rule for rule (pinned by `conformance/focus/lock.json`; change both).
 *
 * Every session is in the shared log from the moment it starts, and this browser keeps the id of the
 * one *it* is timing. An open session of yours that is not that one is running on another device,
 * so a start here is refused with the offer to stop that one from here.
 *
 * **When a lock stops counting.** A phone that died or went offline with a clock open leaves an
 * opening line and nothing to close it. Such a session stops locking:
 * - committed (has a planned length): an hour after its planned end — the hour is for pauses, which
 *   the log cannot see;
 * - open (a stopwatch): four hours after it started.
 * A stale session is left in the log as it is; "Stop it here" is still how it gets an end.
 */
export const GRACE_MS = 60 * 60 * 1000
export const OPEN_STALE_MS = 4 * 60 * 60 * 1000

export function isStale(s: FocusSession, now: number): boolean {
  return s.plannedSecs > 0
    ? now > s.startedMs + s.plannedSecs * 1000 + GRACE_MS
    : now > s.startedMs + OPEN_STALE_MS
}

/** Whether a session counts as yours: nobody named on it, or your login (any case). */
export function isMine(s: FocusSession, me: string | undefined): boolean {
  if (s.by === null) return true
  return !!me && s.by.toLowerCase() === me.toLowerCase()
}

/** Your clock running on another device, or null. The newest, if (somehow) there are two. */
export function elsewhere(sessions: FocusSession[], hereId: string | null, me: string | undefined, now: number): FocusSession | null {
  let found: FocusSession | null = null
  for (const s of sessions) {
    if (s.endedMs !== null || s.id === hereId || !isMine(s, me) || isStale(s, now)) continue
    if (!found || s.startedMs > found.startedMs) found = s
  }
  return found
}

/**
 * What "Stop it here" records as given: the wall clock since it started, never more than a committed
 * session promised. Pauses are not in the log, so a paused session is overcounted — the right way
 * round for a ledger of effort.
 */
export function credit(s: FocusSession, now: number): number {
  const elapsed = Math.max(0, Math.floor((now - s.startedMs) / 1000))
  return s.plannedSecs > 0 ? Math.min(elapsed, s.plannedSecs) : elapsed
}

export function minutesIn(s: FocusSession, now: number): number {
  return Math.max(0, Math.floor((now - s.startedMs) / 60_000))
}
