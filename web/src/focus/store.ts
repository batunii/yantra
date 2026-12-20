import type { Backend } from '../backend'
import {
  OUTCOME, MIN_KEPT_SECS, appendLine, isFocusLog, logPath, readSessions, sessionLine,
} from './log'
import type { FocusSession } from './log'
import { credit, elsewhere, minutesIn } from './lock'
import { thisDevice } from './device'

/**
 * The laptop's focus timer: one session at a time, written to the workspace's log the way the phone
 * writes it, and aware of the phone's clock through that log alone.
 *
 * **What this tab is timing is kept in this browser** (`localStorage`), like the phone keeps its open
 * session's id in its own prefs: the log is shared, so "the newest open session" is not an answer to
 * "what was I timing" — it may be the phone's. The record survives a reload; pause is kept here too
 * (the log has no pause, as on the phone).
 *
 * **No live sync.** Another device's clock is learnt by re-reading the log: when the tab regains
 * focus or becomes visible, every [POLL_MS] while it is visible, and before every start. One tree
 * read per workspace, then only the log files whose blob changed.
 */

export const POLL_MS = 45_000
const HERE_KEY = 'yantra.focus.here'

export interface Space { key: string; name?: string; backend: Backend }

/** The session this tab is timing. */
export interface Here {
  id: string
  /** The workspace (space key) its log line is in. */
  ws: string
  nodeId: string
  title: string
  startedMs: number
  plannedSecs: number
  /** When it was paused, or null while running. */
  pausedAt: number | null
  /** Paused time already behind it. */
  pausedMs: number
}

export interface Blocked {
  session: FocusSession
  ws: string
  minutes: number
  want: { ws: string; nodeId: string; title: string; plannedSecs: number }
}

/** A committed session that ran its course, until "Done" or "Start another". */
export interface Finished { ws: string; nodeId: string; title: string; plannedSecs: number; elapsedSecs: number }

export interface FocusState {
  here: Here | null
  blocked: Blocked | null
  finished: Finished | null
  /** Said once, then cleared: "Stopped on another device". */
  notice: string | null
  /** Every workspace's sessions, one per id. */
  sessions: ReadonlyMap<string, FocusSession[]>
  /** A write that failed, worded for the person. */
  error: string | null
}

export function elapsedSecs(h: Here, now: number): number {
  const paused = h.pausedMs + (h.pausedAt !== null ? now - h.pausedAt : 0)
  return Math.max(0, Math.floor((now - h.startedMs - paused) / 1000))
}

/** What the clock reads: what is left of a promise, or what a stopwatch has been given. */
export function readingSecs(h: Here, now: number): number {
  const e = elapsedSecs(h, now)
  return h.plannedSecs > 0 ? Math.max(0, h.plannedSecs - e) : e
}

/** 0..1 for the arc. An open session fills over an hour only so the screen is not frozen. */
export function progressOf(h: Here, now: number): number {
  const e = elapsedSecs(h, now)
  return Math.min(1, h.plannedSecs > 0 ? e / h.plannedSecs : e / 3600)
}

type Store = Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>

export class FocusStore {
  private spaces: Space[]
  private me: string | undefined
  private readonly storage: Store | null
  private readonly now: () => number
  private readonly newId: () => string
  /** Per workspace: log path → the blob and text last seen or written. */
  private files = new Map<string, Map<string, { sha: string; text: string }>>()
  private listeners = new Set<() => void>()
  private chain: Promise<unknown> = Promise.resolve()
  private state: FocusState

  constructor(opts: { spaces: Space[]; me?: string; storage?: Store | null; now?: () => number; newId?: () => string }) {
    this.spaces = opts.spaces
    this.me = opts.me
    this.storage = opts.storage === undefined ? (typeof localStorage === 'undefined' ? null : localStorage) : opts.storage
    this.now = opts.now ?? Date.now
    this.newId = opts.newId ?? (() => crypto.randomUUID())
    this.state = { here: this.load(), blocked: null, finished: null, notice: null, sessions: new Map(), error: null }
  }

  // ---- the outside ----

  subscribe = (fn: () => void) => { this.listeners.add(fn); return () => { this.listeners.delete(fn) } }
  getSnapshot = () => this.state

  /** The workspaces to watch changed (one added, the active one switched). */
  setSpaces(spaces: Space[], me?: string) {
    this.spaces = spaces
    this.me = me
  }

  /** Another tab wrote the record: follow it. */
  reloadHere() { this.set({ here: this.load() }) }

  /**
   * Re-reads every workspace's log, then settles this tab's session against it: closed on another
   * device → stopped here, with a word; a promise whose time has passed → recorded as run out.
   */
  refresh(): Promise<void> {
    return this.serial(async () => {
      const sessions = new Map(this.state.sessions)
      await Promise.all(this.spaces.map(async (sp) => {
        try {
          sessions.set(sp.key, await this.read(sp))
        } catch { /* offline or refused: keep what was known; the next poll tries again */ }
      }))
      this.set({ sessions })
      const h = this.state.here
      if (!h) return
      const mine = sessions.get(h.ws)?.find((s) => s.id === h.id)
      if (mine && mine.endedMs !== null) {
        // Closed somewhere else ("Stop it here" on the phone). Nothing to write: whoever stopped
        // first has, and the log keeps their end.
        this.save(null)
        this.set({ here: null, notice: 'Stopped on another device' })
        return
      }
      await this.settleRunOut()
    })
  }

  /**
   * Starts a session, unless your clock is running on another device — then [FocusState.blocked]
   * holds the offer and nothing starts. A session already running here is closed as interrupted.
   */
  async start(ws: string, nodeId: string, title: string, plannedSecs: number): Promise<'started' | 'blocked'> {
    await this.refresh()
    return this.serial(async () => {
      const other = this.runningElsewhere()
      if (other) {
        const minutes = minutesIn(other.session, this.now())
        this.set({ blocked: { ...other, minutes, want: { ws, nodeId, title, plannedSecs } } })
        return 'blocked' as const
      }
      await this.begin(ws, nodeId, title, plannedSecs)
      return 'started' as const
    })
  }

  /** Your clock running on another device, as the log last read shows it. */
  runningElsewhere(): { ws: string; session: FocusSession } | null {
    const now = this.now()
    for (const sp of this.spaces) {
      const session = elsewhere(this.state.sessions.get(sp.key) ?? [], this.state.here?.id ?? null, this.me, now)
      if (session) return { ws: sp.key, session }
    }
    return null
  }

  /**
   * "Stop it here" on its own: closes another device's session now, as though it had been stopped
   * where it runs. That device stops its clock when it next reads the log.
   */
  stopElsewhere(ws: string, session: FocusSession): Promise<void> {
    return this.serial(async () => {
      const now = this.now()
      await this.close(ws, session, credit(session, now), OUTCOME.STOPPED, now)
    })
  }

  /** "Stop it here", then start what was asked for. */
  stopElsewhereAndStart(): Promise<void> {
    const b = this.state.blocked
    if (!b) return Promise.resolve()
    this.set({ blocked: null })
    return this.stopElsewhere(b.ws, b.session)
      .then(() => this.serial(() => this.begin(b.want.ws, b.want.nodeId, b.want.title, b.want.plannedSecs)))
  }

  dismissBlocked() { this.set({ blocked: null }) }
  noticeShown() { this.set({ notice: null }) }
  dismissFinished() { this.set({ finished: null }) }
  clearError() { this.set({ error: null }) }

  pause() {
    const h = this.state.here
    if (!h || h.pausedAt !== null) return
    this.save({ ...h, pausedAt: this.now() })
  }

  resume() {
    const h = this.state.here
    if (!h || h.pausedAt === null) return
    this.save({ ...h, pausedAt: null, pausedMs: h.pausedMs + (this.now() - h.pausedAt) })
  }

  /** Stopped deliberately: how an open session ends, and stopping a promise short. */
  finish() { return this.end(OUTCOME.STOPPED) }
  /** Walked away from. Distinguished only so the history reads honestly. */
  drop() { return this.end(OUTCOME.INTERRUPTED) }

  /** Called every second by whatever draws the clock: a promise that has arrived is closed. */
  tick() {
    const h = this.state.here
    if (h && h.plannedSecs > 0 && h.pausedAt === null && elapsedSecs(h, this.now()) >= h.plannedSecs) {
      void this.serial(() => this.settleRunOut())
    }
  }

  /**
   * Re-reads the log when the tab comes back and every [POLL_MS] while it is visible. Returns the
   * function that stops watching.
   */
  watch(): () => void {
    const poke = () => { if (document.visibilityState === 'visible') void this.refresh() }
    const t = setInterval(poke, POLL_MS)
    const onStorage = (e: StorageEvent) => { if (e.key === HERE_KEY) this.reloadHere() }
    document.addEventListener('visibilitychange', poke)
    window.addEventListener('focus', poke)
    window.addEventListener('storage', onStorage)
    void this.refresh()
    return () => {
      clearInterval(t)
      document.removeEventListener('visibilitychange', poke)
      window.removeEventListener('focus', poke)
      window.removeEventListener('storage', onStorage)
    }
  }

  // ---- the inside ----

  private async begin(ws: string, nodeId: string, title: string, plannedSecs: number) {
    const now = this.now()
    const current = this.state.here
    if (current) {
      this.save(null)
      const was = this.sessionOf(current)
      await this.close(current.ws, was, elapsedSecs(current, now), OUTCOME.INTERRUPTED, now)
    }
    const s: FocusSession = {
      id: this.newId(), nodeId, startedMs: now, endedMs: null, plannedSecs,
      actualSecs: null, outcome: OUTCOME.RAN_OUT, by: this.me ?? null, device: thisDevice(),
    }
    // Recorded here before the write, so a reload mid-write still knows what it was timing.
    this.save({ id: s.id, ws, nodeId, title, startedMs: now, plannedSecs, pausedAt: null, pausedMs: 0 })
    this.set({ finished: null })
    await this.append(ws, s, `Focus on ${title || 'a task'}`)
  }

  private end(outcome: string): Promise<void> {
    const h = this.state.here
    if (!h) return Promise.resolve()
    const now = this.now()
    const elapsed = elapsedSecs(h, now)
    this.save(null)
    return this.serial(() => this.close(h.ws, this.sessionOf(h), elapsed, outcome, now))
  }

  /** A promise whose moment has passed: closed as run out, with what it promised as its time. */
  private async settleRunOut() {
    const h = this.state.here
    if (!h || h.plannedSecs <= 0) return
    const now = this.now()
    const e = elapsedSecs(h, now)
    if (e < h.plannedSecs) return
    this.save(null)
    this.set({ finished: { ws: h.ws, nodeId: h.nodeId, title: h.title, plannedSecs: h.plannedSecs, elapsedSecs: h.plannedSecs } })
    await this.close(h.ws, this.sessionOf(h), h.plannedSecs, OUTCOME.RAN_OUT, now)
  }

  private sessionOf(h: Here): FocusSession {
    return {
      id: h.id, nodeId: h.nodeId, startedMs: h.startedMs, endedMs: null, plannedSecs: h.plannedSecs,
      actualSecs: null, outcome: OUTCOME.RAN_OUT, by: this.me ?? null, device: thisDevice(),
    }
  }

  /**
   * Writes a session's closing line. A mis-tap — under a minute without reaching a target — is
   * closed like anything else and counts nowhere (`FocusRepository.endSession`).
   */
  private async close(ws: string, s: FocusSession, actualSecs: number, outcome: string, now: number) {
    const settled = actualSecs < MIN_KEPT_SECS && outcome !== OUTCOME.RAN_OUT ? OUTCOME.DISCARDED : outcome
    await this.append(ws, { ...s, endedMs: now, actualSecs, outcome: settled }, 'Focus ended')
  }

  private async append(ws: string, s: FocusSession, message: string) {
    const sp = this.spaces.find((x) => x.key === ws)
    if (!sp) { this.set({ error: 'That workspace is no longer open here, so the session could not be written.' }); return }
    const path = logPath(s.startedMs)
    const known = this.filesOf(ws).get(path)
    const text = appendLine(known?.text ?? '', sessionLine(s))
    try {
      // The sha is the precondition: if the phone appended first, the backend merges the two logs
      // as a union (`mergeLog`) instead of refusing.
      const res = await sp.backend.write({ path, sha: known?.sha, text, message })
      const written = res.merged ?? text
      this.filesOf(ws).set(path, { sha: res.sha, text: written })
      const sessions = new Map(this.state.sessions)
      sessions.set(ws, readSessions([...this.filesOf(ws)].map(([p, f]) => ({ path: p, text: f.text }))))
      this.set({ sessions, error: null })
    } catch (e) {
      this.set({ error: `Could not write the focus log: ${e instanceof Error ? e.message : String(e)}` })
    }
  }

  private filesOf(ws: string) {
    let m = this.files.get(ws)
    if (!m) { m = new Map(); this.files.set(ws, m) }
    return m
  }

  private async read(sp: Space): Promise<FocusSession[]> {
    const entries = (await sp.backend.source.list()).filter((e) => isFocusLog(e.path))
    const files = this.filesOf(sp.key)
    await Promise.all(entries.map(async (e) => {
      if (files.get(e.path)?.sha === e.sha) return
      files.set(e.path, { sha: e.sha, text: await sp.backend.source.read(e.path, e.sha) })
    }))
    // A file this tab wrote that the listing does not have (the demo keeps nothing) is kept.
    return readSessions([...files].map(([path, f]) => ({ path, text: f.text })))
  }

  private serial<T>(fn: () => Promise<T>): Promise<T> {
    const next = this.chain.then(fn, fn)
    this.chain = next.catch(() => undefined)
    return next
  }

  private load(): Here | null {
    try {
      const raw = this.storage?.getItem(HERE_KEY)
      if (!raw) return null
      const h = JSON.parse(raw) as Here
      return typeof h.id === 'string' && typeof h.startedMs === 'number' ? h : null
    } catch { return null }
  }

  private save(h: Here | null) {
    try {
      if (h) this.storage?.setItem(HERE_KEY, JSON.stringify(h))
      else this.storage?.removeItem(HERE_KEY)
    } catch { /* private mode: the session still runs, it just will not survive a reload */ }
    this.set({ here: h })
  }

  private set(patch: Partial<FocusState>) {
    this.state = { ...this.state, ...patch }
    for (const l of this.listeners) l()
  }
}
