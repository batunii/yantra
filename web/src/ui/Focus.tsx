import { createContext, useContext, useEffect, useLayoutEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import type { ReactNode } from 'react'
import { FocusStore, elapsedSecs, progressOf, readingSecs } from '../focus/store'
import type { FocusState, Here, Space } from '../focus/store'
import { sessionClock, wouldBeKept } from '../focus/log'
import type { FocusSession } from '../focus/log'
import { minutesIn } from '../focus/lock'
import { reducedMotion } from './Bhupura'
import './focus.css'

/**
 * Focus on the laptop: the phone's `FocusScreen`, its player, and the one-clock rule across devices.
 *
 * One store for the tab (`focus/store.ts`), shared through context so a task row, a task page and
 * the dock all start and show the same session. Without a [FocusHost] above them, every piece here
 * draws nothing — which is what keeps the rest of the app (and its tests) free of the timer.
 *
 * The screen it opens is a panel over the workspace rather than a route: the phone's focus is a tool
 * screen that rises over what you were on, and coming back to the same place is the point.
 */

type View = { kind: 'setup'; ws: string; nodeId: string; title: string } | { kind: 'live' } | null

interface Ctx {
  store: FocusStore
  state: FocusState
  /** The workspaces whose logs are read, with their names. */
  spaces: Space[]
  /** The login sessions are timed as; a session naming nobody is yours too. */
  me: string | undefined
  /** The workspace on screen, which a row's start belongs to. */
  active: string | null
  nameOf: (ws: string, nodeId: string) => string | null
  setActive: (ws: string, namer: (id: string) => string | null) => void
  /** Registers how to name [ws]'s tasks without making it the workspace on screen. */
  setNamer: (ws: string, namer: (id: string) => string | null) => void
  /**
   * The workspace a task is in, when the screen spans several (the calendar's tray); falls back to
   * the workspace on screen.
   */
  spaceOf: (nodeId: string) => string | null
  setSpaceOf: (fn: ((nodeId: string) => string | null) | null) => void
  open: (v: View) => void
  /** Opens a task's page, if the workspace on screen can. */
  goTo: (ws: string, nodeId: string) => void
  setGoTo: (fn: ((ws: string, nodeId: string) => void) | null) => void
}

const FocusCtx = createContext<Ctx | null>(null)

/** A second's tick while something is counting; the reading is computed from the clock, not summed. */
export function useNow(live: boolean): number {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    if (!live) return
    setNow(Date.now())
    const t = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(t)
  }, [live])
  return now
}

export function FocusHost({ spaces, me, children }: { spaces: Space[]; me?: string; children: ReactNode }) {
  const store = useMemo(() => new FocusStore({ spaces, me }), []) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { store.setSpaces(spaces, me); void store.refresh() }, [store, spaces, me])
  useEffect(() => store.watch(), [store])
  const state = useSyncExternalStore(store.subscribe, store.getSnapshot)
  const [view, setView] = useState<View>(null)
  const [active, setActiveKey] = useState<string | null>(null)
  const namers = useRef(new Map<string, (id: string) => string | null>())
  const goTo = useRef<((ws: string, nodeId: string) => void) | null>(null)
  const spaceOf = useRef<((nodeId: string) => string | null) | null>(null)
  // Stable, so a view registering itself on every render does not re-render the host in a loop.
  const fixed = useMemo(() => ({
    nameOf: (ws: string, id: string) => namers.current.get(ws)?.(id) ?? null,
    setActive: (ws: string, namer: (id: string) => string | null) => { namers.current.set(ws, namer); setActiveKey(ws) },
    setNamer: (ws: string, namer: (id: string) => string | null) => { namers.current.set(ws, namer) },
    spaceOf: (nodeId: string) => spaceOf.current?.(nodeId) ?? null,
    setSpaceOf: (fn: ((nodeId: string) => string | null) | null) => { spaceOf.current = fn },
    goTo: (ws: string, nodeId: string) => goTo.current?.(ws, nodeId),
    setGoTo: (fn: ((ws: string, nodeId: string) => void) | null) => { goTo.current = fn },
  }), [])

  const ctx: Ctx = { store, state, spaces, me, active, open: setView, ...fixed }

  // A run-out arrives on its own: show the completion even if the panel was closed.
  useEffect(() => { if (state.finished) setView({ kind: 'live' }) }, [state.finished])

  return (
    <FocusCtx.Provider value={ctx}>
      {children}
      <FocusDock />
      {view && <FocusPanel view={view} onClose={() => { setView(null); store.dismissFinished() }} />}
      {state.blocked && <ElsewhereDialog />}
      <Notice />
    </FocusCtx.Provider>
  )
}

/** The focus host, for a screen that reads the whole log (Stats); null without one. */
export function useFocusHost() {
  return useContext(FocusCtx)
}

/**
 * Tells the host which workspace is on screen and how to name its tasks. Called by the workspace
 * view; harmless without a host.
 */
export function useFocusWorkspace(ws: string | null, namer: ((id: string) => string | null) | null, goTo?: (nodeId: string) => void) {
  const ctx = useContext(FocusCtx)
  const set = ctx?.setActive
  const setGo = ctx?.setGoTo
  useEffect(() => { if (set && ws && namer) set(ws, namer) }, [set, ws, namer]) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    if (!setGo || !ws || !goTo) return
    setGo((w, id) => { if (w === ws) goTo(id) })
    return () => setGo(null)
  }, [setGo, ws, goTo]) // eslint-disable-line react-hooks/exhaustive-deps
}

// ---- marks (YantraIcons, 28-unit space) ----

function PlayMark({ size = 16 }: { size?: number }) {
  return <svg width={size} height={size} viewBox="0 0 28 28" aria-hidden focusable="false"><path d="M9 6 L23 14 L9 22 Z" fill="currentColor" /></svg>
}
function PauseMark({ size = 28 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 28 28" aria-hidden focusable="false">
      <rect x="10" y="7" width="3.2" height="14" rx="0.8" fill="currentColor" />
      <rect x="16.8" y="7" width="3.2" height="14" rx="0.8" fill="currentColor" />
    </svg>
  )
}
function StopMark({ size = 16 }: { size?: number }) {
  return <svg width={size} height={size} viewBox="0 0 28 28" aria-hidden focusable="false"><rect x="9" y="9" width="10" height="10" rx="1.2" fill="currentColor" /></svg>
}
/** The Focus mark: a ring, a quarter of it spent, the bindu. */
export function FocusMark({ size = 16 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 28 28" aria-hidden focusable="false">
      <circle cx="14" cy="14" r="9" fill="none" stroke="currentColor" strokeWidth="2" opacity="0.45" />
      <path d="M14 5 A9 9 0 0 1 23 14" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" />
      <circle cx="14" cy="14" r="2.2" fill="currentColor" />
    </svg>
  )
}

// ---- where a start comes from ----

/**
 * A task row's focus key: on the laptop it waits under the pointer (the phone has no hover, and
 * starts from the task's page or the player). On the task being timed it stays, showing the clock
 * is on it. Opens the focus screen set up for this task.
 */
export function FocusKey({ taskId, title: given }: { taskId: string; title?: string }) {
  const ctx = useContext(FocusCtx)
  const ws = ctx && taskId ? ctx.spaceOf(taskId) ?? ctx.active : null
  if (!ctx || !ws || !taskId) return null
  const title = given ?? ctx.nameOf(ws, taskId) ?? ''
  const timing = ctx.state.here?.nodeId === taskId && ctx.state.here.ws === ws
  return (
    <button
      className={timing ? 'focus-key live' : 'focus-key'}
      title={timing ? 'Focusing on this' : 'Focus on this'}
      aria-label={timing ? 'Open the running focus' : `Focus on ${title || 'this task'}`}
      onClick={(e) => {
        e.stopPropagation()
        ctx.open(timing ? { kind: 'live' } : { kind: 'setup', ws, nodeId: taskId, title })
      }}
    >
      {timing ? <FocusMark size={16} /> : <PlayMark size={14} />}
    </button>
  )
}

/** The task page's "Focus" chip (NodePageScreen's `NeutralChip("Focus")`). */
export function FocusChip({ taskId, title: given }: { taskId: string; title?: string }) {
  const ctx = useContext(FocusCtx)
  const ws = ctx && taskId ? ctx.spaceOf(taskId) ?? ctx.active : null
  if (!ctx || !ws || !taskId) return null
  const title = given ?? ctx.nameOf(ws, taskId) ?? ''
  const timing = ctx.state.here?.nodeId === taskId
  return (
    <button
      className={timing ? 'focus-chip on' : 'focus-chip'}
      onClick={() => ctx.open(timing ? { kind: 'live' } : { kind: 'setup', ws, nodeId: taskId, title })}
    >
      <FocusMark size={14} />{timing ? 'Focusing' : 'Focus'}
    </button>
  )
}

// ---- the dock: the player ----

/**
 * The player at the foot of the window: what has the clock, its reading, and the transport key.
 * When nothing runs here but your clock runs on another device, it says so — with Stop it here.
 */
function FocusDock() {
  const ctx = useContext(FocusCtx)!
  const { state, store } = ctx
  const here = state.here
  const away = here ? null : store.runningElsewhere()
  const now = useNow(!!here || !!away)
  useEffect(() => { store.tick() }, [now, store])
  if (!here && !away) return null

  if (here) {
    const title = here.title || ctx.nameOf(here.ws, here.nodeId) || 'Untitled task'
    const paused = here.pausedAt !== null
    return (
      <div className="focus-dock" role="region" aria-label="Focus">
        <button className="dock-body" onClick={() => ctx.open({ kind: 'live' })}>
          <span className="mono dock-eyebrow">{paused ? 'Paused' : 'Focusing'}</span>
          <span className="dock-title">{title}</span>
        </button>
        <span className={paused ? 'dock-clock dim' : 'dock-clock'}>{sessionClock(readingSecs(here, now))}</span>
        <button className="transport" aria-label="Stop the clock" title="Stop the clock" onClick={() => { void store.finish() }}>
          <StopMark size={26} />
        </button>
      </div>
    )
  }
  const s = away!.session
  const title = ctx.nameOf(away!.ws, s.nodeId) || 'A task'
  return (
    <div className="focus-dock away" role="region" aria-label="Focus on another device">
      <div className="dock-body">
        <span className="mono dock-eyebrow">Running on {s.device ?? 'another device'}</span>
        <span className="dock-title">{title}</span>
      </div>
      <span className="dock-clock dim">{s.plannedSecs > 0 ? `${minutesIn(s, now)} of ${s.plannedSecs / 60} min` : `${minutesIn(s, now)} min`}</span>
      <button className="word-key" onClick={() => { void store.stopElsewhere(away!.ws, s) }}>Stop it here</button>
    </div>
  )
}

// ---- the focus screen ----

const PRESETS = [15, 25, 50]

function FocusPanel({ view, onClose }: { view: NonNullable<View>; onClose: () => void }) {
  const ctx = useContext(FocusCtx)!
  const { state } = ctx
  const panel = useRef<HTMLDivElement>(null)
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose() }
    window.addEventListener('keydown', onKey)
    panel.current?.focus()
    return () => window.removeEventListener('keydown', onKey)
  }, [onClose])

  // What is on the screen follows the session: a live one wins over setup once it starts.
  const live = state.here && (view.kind === 'live' || state.here.nodeId === (view.kind === 'setup' ? view.nodeId : ''))
  let body: ReactNode
  if (state.finished && view.kind === 'live') {
    body = <DoneContent onClose={onClose} />
  } else if (live && state.here) {
    body = <ActiveTimer here={state.here} onClose={onClose} />
  } else if (view.kind === 'setup') {
    body = <TimerSetup ws={view.ws} nodeId={view.nodeId} title={view.title} />
  } else {
    body = <p className="focus-nothing">Nothing in focus.<br />Start a session from any task.</p>
  }
  return (
    <div className="focus-scrim" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose() }}>
      <div className={reducedMotion() ? 'focus-panel' : 'focus-panel rises'} role="dialog" aria-modal="true" aria-label="Focus" tabIndex={-1} ref={panel}>
        <button className="nav-circle focus-close" onClick={onClose} aria-label="Close" title="Close (Esc)">
          <svg width="18" height="18" viewBox="0 0 20 20" aria-hidden focusable="false"><path d="M5 5 L15 15 M15 5 L5 15" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" /></svg>
        </button>
        {state.error && <p className="error banner">{state.error}</p>}
        {body}
      </div>
    </div>
  )
}

/** Sessions with an end, per day, oldest first — `groupSessionsByDay` over what happened. */
function dayCountsFor(sessions: FocusSession[] | undefined, nodeId: string): number[] {
  const days = new Map<string, number>()
  for (const s of (sessions ?? []).filter((x) => x.nodeId === nodeId && x.actualSecs !== null).sort((a, b) => a.startedMs - b.startedMs)) {
    const d = new Date(s.startedMs)
    const k = `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`
    days.set(k, (days.get(k) ?? 0) + 1)
  }
  return [...days.values()]
}

function TimerSetup({ ws, nodeId, title }: { ws: string; nodeId: string; title: string }) {
  const ctx = useContext(FocusCtx)!
  const [minutes, setMinutes] = useState(25)
  const [picking, setPicking] = useState(false)
  const [custom, setCustom] = useState('')
  const [busy, setBusy] = useState(false)
  const days = dayCountsFor(ctx.state.sessions.get(ws), nodeId)
  const total = days.reduce((a, b) => a + b, 0)
  const name = title || ctx.nameOf(ws, nodeId) || ''
  const start = async (secs: number) => {
    setBusy(true)
    try { await ctx.store.start(ws, nodeId, name, secs) } finally { setBusy(false) }
  }
  return (
    <div className="focus-setup">
      <p className="mono">Focus on</p>
      <button className="focus-hero" onClick={() => ctx.goTo(ws, nodeId)}>
        <span>{name || 'Untitled task'}</span>
      </button>
      {days.length > 0 && (
        <>
          <FocusGlyph dayCounts={days} progress={null} size={180} />
          <p className="focus-tally">{total} session{total === 1 ? '' : 's'} · {days.length} day{days.length === 1 ? '' : 's'}</p>
        </>
      )}
      <p className="mono focus-how">How long</p>
      <div className="duration-row">
        {PRESETS.map((m) => (
          <button key={m} className={minutes === m && !picking ? 'duration on' : 'duration'} aria-pressed={minutes === m} onClick={() => { setMinutes(m); setPicking(false) }}>{m}</button>
        ))}
        <button className={!PRESETS.includes(minutes) || picking ? 'duration on' : 'duration'} aria-pressed={!PRESETS.includes(minutes)} onClick={() => setPicking(true)}>
          {PRESETS.includes(minutes) ? '···' : minutes}
        </button>
      </div>
      <div className={picking ? 'reveal open' : 'reveal'}>
        <div>
          <form className="custom-row" onSubmit={(e) => {
            e.preventDefault()
            const n = Number(custom)
            if (n > 0) { setMinutes(n); setPicking(false) }
          }}>
            <input inputMode="numeric" placeholder="minutes" value={custom} tabIndex={picking ? 0 : -1}
              onChange={(e) => setCustom(e.target.value.replace(/\D/g, '').slice(0, 3))} />
            <button className="btn quiet" disabled={!(Number(custom) > 0)} tabIndex={picking ? 0 : -1}>Set</button>
          </form>
          <p className="focus-note">Anything up to a few hours. 90 for a long stretch, 5 for a nudge.</p>
        </div>
      </div>
      <button className="btn soft wide" disabled={busy} onClick={() => { void start(minutes * 60) }}>Focus for {minutes} min</button>
      <button className="btn quiet wide" disabled={busy} onClick={() => { void start(0) }}>Just start the clock</button>
      <p className="focus-note">A set length is a promise to yourself; the clock just records what you gave. Both go into the same history.</p>
    </div>
  )
}

function ActiveTimer({ here, onClose }: { here: Here; onClose: () => void }) {
  const ctx = useContext(FocusCtx)!
  const now = useNow(true)
  const [confirming, setConfirming] = useState<null | (() => void)>(null)
  const days = dayCountsFor(ctx.state.sessions.get(here.ws), here.nodeId)
  const running = here.pausedAt === null
  const done = days.reduce((a, b) => a + b, 0)
  const elapsed = elapsedSecs(here, now)
  const stopping = (end: () => Promise<void>) => () => {
    const go = () => { void end(); onClose() }
    if (wouldBeKept(elapsed, here.plannedSecs)) go()
    else setConfirming(() => go)
  }
  const title = here.title || ctx.nameOf(here.ws, here.nodeId) || 'Untitled task'
  return (
    <div className="focus-active">
      <p className="mono accent">Focusing</p>
      <button className="focus-name" onClick={() => { ctx.goTo(here.ws, here.nodeId); onClose() }}>{title}</button>
      <FocusGlyph dayCounts={days} progress={progressOf(here, now)} size={272} />
      <p className="focus-clock" aria-live="off">{sessionClock(readingSecs(here, now))}</p>
      <p className="focus-line">
        {running ? 'focus' : 'paused'}{done > 0 ? ` · session ${done + 1} · day ${days.length}` : ''}
      </p>
      <button className="pause-key" aria-label={running ? 'Pause' : 'Resume'} onClick={() => (running ? ctx.store.pause() : ctx.store.resume())}>
        <span key={running ? 'p' : 'r'} className="turn">{running ? <PauseMark /> : <PlayMark size={28} />}</span>
      </button>
      <div className="focus-acts">
        <button className="btn soft" onClick={stopping(() => ctx.store.finish())}><FocusMark size={16} />Finish</button>
        <button className="btn quiet" onClick={stopping(() => ctx.store.drop())}>Drop</button>
      </div>
      {confirming && (
        <Dialog
          title="Too short to record"
          confirm="End anyway"
          dismiss="Keep going"
          onConfirm={() => { const go = confirming; setConfirming(null); go() }}
          onDismiss={() => setConfirming(null)}
        >
          Nothing has been focused on for long enough to keep. Stopping now ends the session without adding it to your history.
        </Dialog>
      )}
    </div>
  )
}

function DoneContent({ onClose }: { onClose: () => void }) {
  const ctx = useContext(FocusCtx)!
  const f = ctx.state.finished!
  const task = f.title || ctx.nameOf(f.ws, f.nodeId) || 'your task'
  return (
    <div className="focus-done">
      <div className={reducedMotion() ? 'done-disc' : 'done-disc settles'}>
        <span>
          <svg width="22" height="22" viewBox="0 0 28 28" aria-hidden focusable="false"><path d="M7 14.5 L12 19.5 L21.5 9" fill="none" stroke="currentColor" strokeWidth="2.6" strokeLinecap="round" strokeLinejoin="round" /></svg>
        </span>
      </div>
      <h2 className="focus-screen-word">Session complete</h2>
      <p className="focus-sub">{Math.floor(f.plannedSecs / 60)} min on {task}</p>
      <div className="focus-acts wide">
        <button className="btn quiet" onClick={() => { ctx.store.dismissFinished(); ctx.open({ kind: 'setup', ws: f.ws, nodeId: f.nodeId, title: f.title }) }}>Start another</button>
        <button className="btn soft" onClick={onClose}>Done</button>
      </div>
    </div>
  )
}

// ---- the lock ----

/**
 * The offer made when your clock is already running on another device — the twin of the phone's
 * `RunningElsewhereHost`, in its words. "Stop it here" writes that session's end now and starts this
 * one; the other device stops its clock when it next reads the log.
 */
function ElsewhereDialog() {
  const ctx = useContext(FocusCtx)!
  const b = ctx.state.blocked!
  const title = ctx.nameOf(b.ws, b.session.nodeId) || 'Untitled'
  return (
    <Dialog
      title={`Running on ${b.session.device ?? 'another device'}`}
      confirm="Stop it here"
      dismiss="Leave it running"
      onConfirm={() => { void ctx.store.stopElsewhereAndStart(); ctx.open({ kind: 'live' }) }}
      onDismiss={() => ctx.store.dismissBlocked()}
    >
      “{title}” · {b.minutes} min. Stopping it here ends that session now and starts this one — the time it has had still counts.
    </Dialog>
  )
}

/** YantraDialog: a centred card, a title, a sentence, the dismiss as a word and the act. */
function Dialog({ title, confirm, dismiss, onConfirm, onDismiss, children }: {
  title: string; confirm: string; dismiss: string; onConfirm: () => void; onDismiss: () => void; children: ReactNode
}) {
  const ok = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    ok.current?.focus()
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') { e.stopPropagation(); onDismiss() } }
    window.addEventListener('keydown', onKey, true)
    return () => window.removeEventListener('keydown', onKey, true)
  }, [onDismiss])
  return (
    <div className="focus-scrim top" onMouseDown={(e) => { if (e.target === e.currentTarget) onDismiss() }}>
      <div className={reducedMotion() ? 'y-dialog' : 'y-dialog rises'} role="alertdialog" aria-modal="true" aria-label={title}>
        <h2 className="sheet-title">{title}</h2>
        <p className="dialog-body">{children}</p>
        <div className="sheet-actions">
          <button className="word-key" onClick={onDismiss}>{dismiss}</button>
          <button className="btn solid" ref={ok} onClick={onConfirm}>{confirm}</button>
        </div>
      </div>
    </div>
  )
}

/** Said once, then gone: "Stopped on another device". */
function Notice() {
  const ctx = useContext(FocusCtx)!
  const text = ctx.state.notice
  const store = ctx.store
  useEffect(() => {
    if (!text) return
    const t = setTimeout(() => store.noticeShown(), 4000)
    return () => clearTimeout(t)
  }, [text, store])
  return text ? <div className="focus-notice" role="status">{text}</div> : null
}

// ---- the focus glyph (YantraFocus.kt) ----

/** 28-unit design space, as on the phone. */
const S = { INNER: 2.8, OUTER: 7.2, TRACK: 8, BINDU_R: 1.6, RING_W: 0.16, RING_REST_A: 0.42, TRI_W: 0.28, TRI_REST_A: 0.55, TRACK_W: 0.8, ARC_W: 1.7 }

const slot = (i: number, total: number) => (total > 1 ? S.INNER + ((S.OUTER - S.INNER) * i) / (total - 1) : S.INNER)

type Mark = { kind: 'day'; up: boolean } | { kind: 'session' }

function strataMarks(dayCounts: number[]): Mark[] {
  const out: Mark[] = []
  dayCounts.forEach((count, day) => {
    out.push({ kind: 'day', up: day % 2 === 1 })
    for (let i = 0; i < count; i++) out.push({ kind: 'session' })
  })
  return out
}

/** The app mark's gate (`MarkGate.build`), rotated round the 28-unit square. */
const GATE_PATH = (() => {
  const NEAR = 4, FAR = 24, FROM = 11, TO = 17, RISE = (3.1 * 20) / 39, BEND = (1.55 * 20) / 39
  const out = NEAR - RISE
  const top: number[][] = [
    [FROM - BEND, NEAR], [FROM, NEAR, FROM, NEAR - BEND], [FROM, out, FROM + BEND, out], [TO - BEND, out],
    [TO, out, TO, out + BEND], [TO, NEAR, TO + BEND, NEAR], [FAR, NEAR],
  ]
  const rot = (x: number, y: number, turns: number): [number, number] => {
    for (let i = 0; i < turns; i++) [x, y] = [28 - y, x]
    return [x, y]
  }
  const f = (n: number) => +n.toFixed(3)
  let d = `M${NEAR} ${NEAR}`
  for (let turn = 0; turn < 4; turn++) {
    for (const seg of top) {
      const [x, y] = rot(seg[seg.length - 2]!, seg[seg.length - 1]!, turn)
      if (seg.length === 2) d += ` L${f(x)} ${f(y)}`
      else { const [cx, cy] = rot(seg[0]!, seg[1]!, turn); d += ` Q${f(cx)} ${f(cy)} ${f(x)} ${f(y)}` }
    }
  }
  return d + ' Z'
})()

function trikona(r: number, up: boolean): string {
  const base = up ? -90 : 90
  return [0, 1, 2].map((k) => {
    const a = ((base + k * 120) * Math.PI) / 180
    return `${(14 + r * Math.cos(a)).toFixed(3)},${(14 + r * Math.sin(a)).toFixed(3)}`
  }).join(' ')
}

/**
 * The strata — a trikona opens each day, one ring per session that day, reading outward — the
 * track, and the live arc sweeping it from twelve. The arc is the one thing allowed to move at rest;
 * it eases 400 ms per tick. A mark that arrives while the glyph is on screen travels in from the track
 * (a ring) or settles from 12° (a trikona); the rest redistribute. Reduced motion: everything snaps.
 */
export function FocusGlyph({ dayCounts, progress, size }: { dayCounts: number[]; progress: number | null; size: number }) {
  const marks = strataMarks(dayCounts)
  const seen = useRef<number | null>(null)
  const firstNew = seen.current === null ? marks.length : Math.min(seen.current, marks.length)
  useLayoutEffect(() => { seen.current = marks.length })
  const reduced = reducedMotion()
  const circ = 2 * Math.PI * S.TRACK
  const p = progress === null ? null : Math.max(0, Math.min(1, progress))
  return (
    <svg className="focus-glyph" width={size} height={size} viewBox="0 0 28 28" aria-hidden focusable="false">
      <path d={GATE_PATH} fill="none" stroke="var(--frame)" strokeWidth={(1.8 * 20) / 39} strokeLinejoin="round" strokeLinecap="round" />
      <circle cx="14" cy="14" r={S.TRACK} fill="none" stroke="var(--frame)" strokeOpacity="0.25" strokeWidth={S.TRACK_W} />
      {marks.map((m, i) => m.kind === 'day' ? (
        <polygon
          key={i}
          className={!reduced && i >= firstNew ? 'tri-in' : undefined}
          points={trikona(slot(i, marks.length), m.up)}
          fill="none" stroke="var(--accent)" strokeOpacity={S.TRI_REST_A} strokeWidth={S.TRI_W} strokeLinejoin="round"
          style={{ transition: reduced ? undefined : 'all 500ms cubic-bezier(0.2, 0, 0, 1)' }}
        />
      ) : null)}
      {marks.map((m, i) => m.kind === 'session' ? (
        <circle
          key={i}
          className={!reduced && i >= firstNew ? 'ring-in' : undefined}
          cx="14" cy="14" r={slot(i, marks.length)}
          fill="none" stroke="var(--accent)" strokeOpacity={S.RING_REST_A} strokeWidth={S.RING_W}
          style={{ transition: reduced ? undefined : 'r 500ms cubic-bezier(0.2, 0, 0, 1)', ['--from' as string]: String(S.TRACK / slot(i, marks.length)) }}
        />
      ) : null)}
      {p !== null && (
        <circle
          cx="14" cy="14" r={S.TRACK}
          fill="none" stroke="var(--accent)" strokeWidth={S.ARC_W} strokeLinecap="round"
          strokeDasharray={`${circ} ${circ}`}
          strokeDashoffset={circ * (1 - p)}
          transform="rotate(-90 14 14)"
          style={{ transition: reduced ? undefined : 'stroke-dashoffset 400ms linear', opacity: p > 0 ? 1 : 0 }}
        />
      )}
      <circle cx="14" cy="14" r={S.BINDU_R} fill="var(--accent)" />
    </svg>
  )
}
