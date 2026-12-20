import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import type { Backend } from '../backend'
import { GitHubError } from '../github/client'
import { pageText, withTaskStatus, withTaskTitle, withBlockMoved, withIndent, loadWorkspace, resolveSmartList, tasksOf, topLevel, deviceId } from '../workspace/workspace'
import type { LoadedPage, Workspace } from '../workspace/workspace'
import type { PageDoc, TaskStatus } from '../format/pageDoc'
import { decode } from '../format/pageCodec'
import { mergePage } from '../sync/merge'
import { Inline, Links } from './Inline'
import type { LinkWorld } from './Inline'
import { Capture } from './Capture'
import { TaskRow } from './TaskRow'
import { InkView } from './InkView'
import { ImageBlock } from './ImageBlock'
import { PageHeader } from './PageHeader'
import type { Crumb } from './PageHeader'
import { TextBlock } from './TextBlock'
import { useRoute } from './route'
import { CALENDAR_ROUTE, CalendarView } from './CalendarView'
import { reducedMotion } from './Bhupura'
import { useFocusHost, useFocusWorkspace } from './Focus'
import { rowMetaParts } from '../format/rowMeta'
import type { RowMetaContext } from '../format/rowMeta'
import { parseEventLine } from '../format/eventLine'
import { hasEnded, localSecondsOf, parseEvent } from '../calendar/event'
import { isShared, metaTaskOf, viewContext } from '../workspace/rowFacts'
import type { TaskBlock } from '../workspace/workspace'
import { ancestors, lineOf, linkName, nameOf, parentOf, rawTitle, taskPageOf } from '../workspace/names'
import { isTextBlock, withBlockAdded, withBlockRemoved, withBlockSplit, withBlockText, withDraftCommitted, withPageTitle } from '../workspace/edits'
import { ScheduleHost, calendarScheduleHooks, scheduleRowHandlers, useSchedule } from './ScheduleHost'
import { PropertyPills } from './Pills'
import { withCapturedTask } from '../schedule/schedule'
import { captureOptions, captureTarget } from '../schedule/captureInto'
import { writeTaskDrag } from '../schedule/drag'
import { linkTargets } from '../workspace/linkTargets'
import { useLinkPicker } from './LinkPicker'
import { STATS_ROUTE, StatsView } from './Stats'
import type { TaskFacts } from '../focus/stats'
import { localDay } from '../format/rowMeta'

/** Where the caret should land in a body line: its index, and where in it. */
type Caret = { index: number; at: 'start' | 'end' | number }

/**
 * `me` is the signed-in GitHub login and `owner` the repository's owner: together they decide
 * whether a task assigned to you here is worth a "You" chip (see `isShared`).
 */
export function WorkspaceView({ backend, me, owner }: { backend: Backend; me?: string; owner?: string }) {
  const [ws, setWs] = useState<Workspace | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(0)
  const { route, open: openRoute, settle, up } = useRoute()
  const wsRef = useRef<Workspace | null>(null)

  /** The page as GitHub last confirmed it, by path — what a failed write goes back to. */
  const confirmed = useRef(new Map<string, { sha: string; doc: PageDoc }>())
  const inflight = useRef(new Set<string>())
  const messages = useRef(new Map<string, string[]>())
  const waiters = useRef(new Map<string, Array<{ ok: () => void; fail: (e: unknown) => void }>>())

  const apply = useCallback((page: LoadedPage) => {
    if (!wsRef.current) return
    wsRef.current = patch(wsRef.current, page)
    setWs(wsRef.current)
  }, [])

  const load = useCallback(async () => {
    setError(null)
    try {
      const t0 = performance.now()
      const w = await loadWorkspace(backend.source)
      console.info(`[yantra] workspace read in ${Math.round(performance.now() - t0)} ms (${w.byPath.size} pages)`)
      confirmed.current.clear()
      wsRef.current = w
      setWs(w)
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e))
    }
  }, [backend])

  useEffect(() => { void load() }, [load])

  /**
   * Writes a page's local state to GitHub, one write at a time per page.
   *
   * Edits land on screen at once and queue here, so ticking three tasks in a row — or typing a
   * line, pressing Enter and typing the next — never waits on the network and never drops an edit
   * because a write was already in flight (which the old one-write-at-a-time guard did, silently).
   * Whatever piled up while a write was out goes in the next one.
   */
  const flush = useCallback(async (pageId: string) => {
    if (inflight.current.has(pageId)) return
    inflight.current.add(pageId)
    setSaving((n) => n + 1)
    let failed: unknown = null
    try {
      for (;;) {
        const page = wsRef.current?.pages.get(pageId)
        if (!page) break
        const base = confirmed.current.get(page.path)
        const text = pageText(page.doc)
        if (!base || text === pageText(base.doc)) break
        const said = messages.current.get(pageId) ?? []
        messages.current.delete(pageId)
        const message = [...new Set(said)].join('; ').slice(0, 120) || 'Edit'
        const { sha, merged } = await backend.write({ path: page.path, sha: page.sha, text, message })
        const now = wsRef.current?.pages.get(pageId) ?? page
        if (merged !== undefined) {
          // Merged with an edit made elsewhere. Anything typed while the write was out is merged
          // onto that too, rather than written over it.
          const nowText = pageText(now.doc)
          const result = nowText === text ? merged : (mergePage(text, nowText, merged) ?? merged)
          confirmed.current.set(page.path, { sha, doc: decode(merged) })
          apply({ ...now, sha, doc: decode(result) })
        } else {
          confirmed.current.set(page.path, { sha, doc: decode(text) })
          apply({ ...now, sha })
        }
      }
      setError(null)
    } catch (e) {
      failed = e
      const page = wsRef.current?.pages.get(pageId)
      const base = page && confirmed.current.get(page.path)
      // The one outcome worse than not writing is a screen claiming something the file does not say.
      if (page && base) apply({ ...page, doc: base.doc, sha: base.sha })
      messages.current.delete(pageId)
      const conflict = e instanceof GitHubError && e.status === 409
      setError(conflict
        ? 'That page changed on GitHub since it loaded — reloading rather than overwriting.'
        : e instanceof Error ? e.message : String(e))
      if (conflict) void load()
    } finally {
      inflight.current.delete(pageId)
      setSaving((n) => n - 1)
    }
    const page = wsRef.current?.pages.get(pageId)
    const base = page && confirmed.current.get(page.path)
    const pending = !failed && page && base && pageText(page.doc) !== pageText(base.doc)
    if (pending) { void flush(pageId); return }
    const ws_ = waiters.current.get(pageId) ?? []
    waiters.current.delete(pageId)
    ws_.forEach((w) => (failed ? w.fail(failed) : w.ok()))
  }, [backend, apply, load])

  /** Every edit goes through here: it changes the page on screen now, and the file soon after. */
  const edit = useCallback((pageId: string, change: (doc: PageDoc) => PageDoc, message: string): Promise<void> => {
    const page = wsRef.current?.pages.get(pageId)
    if (!page) return Promise.resolve()
    const next = change(page.doc)
    if (next === page.doc) return Promise.resolve()
    if (!confirmed.current.has(page.path)) confirmed.current.set(page.path, { sha: page.sha, doc: page.doc })
    messages.current.set(pageId, [...(messages.current.get(pageId) ?? []), message])
    apply({ ...page, doc: next })
    const done = new Promise<void>((ok, fail) => {
      waiters.current.set(pageId, [...(waiters.current.get(pageId) ?? []), { ok, fail }])
    })
    void flush(pageId)
    return done
  }, [apply, flush])

  const now = () => new Date()
  const quiet = (p: Promise<void>) => p.catch(() => {})

  const actions: Actions = useMemo(() => ({
    toggle: (pageId, index, to) => {
      const title = titleOf(wsRef.current?.pages.get(pageId)?.doc.blocks[index])
      return quiet(edit(pageId, (d) => withTaskStatus(d, index, to, now(), deviceId()), `${to === 'done' ? 'Complete' : 'Reopen'} ${title}`))
    },
    add: (pageId, typed) => {
      // Read as the phone reads capture (`tomorrow 3pm #home !high`); `~ List` files it there.
      const w = wsRef.current
      const target = (w && captureTarget(w, typed)) || pageId
      return edit(target, (d) => withCapturedTask(d, typed, captureOptions(w), now(), deviceId()).doc, `Add ${typed}`)
    },
    move: (pageId, from, to) => quiet(edit(pageId, (d) => from === to ? d : withBlockMoved(d, from, to, now(), deviceId()), 'Reorder')),
    indent: (pageId, index, delta) => quiet(edit(pageId, (d) => withIndent(d, index, delta, now(), deviceId()), delta > 0 ? 'Indent' : 'Outdent')),
    retitle: (pageId, index, typed) => quiet(edit(pageId, (d) => withTaskTitle(d, index, typed, now(), deviceId()), `Edit ${typed}`)),
    text: (pageId, index, typed) => quiet(edit(pageId, (d) => withBlockText(d, index, typed, now(), deviceId()), 'Edit')),
    split: (pageId, index, before, after) => quiet(edit(pageId, (d) => withBlockSplit(d, index, before, after, now(), deviceId()), 'Edit')),
    remove: (pageId, index) => quiet(edit(pageId, (d) => withBlockRemoved(d, index, now(), deviceId()), 'Edit')),
    addBlock: (pageId, at, typed) => quiet(edit(pageId, (d) => withDraftCommitted(d, at, typed, now(), deviceId()), 'Edit')),
    addLine: (pageId, at, typed) => quiet(edit(pageId, (d) => withBlockAdded(d, at, now(), deviceId(), typed), 'Edit')),
  }), [edit])
  /**
   * Removes whole files — what a deleted event owned (`filesOwnedBy`) — one at a time, each gone
   * from the screen once it is gone from the branch. A failure stops there and says so; what was
   * not removed is still listed, so a reload shows the truth.
   */
  const dropFiles = useCallback(async (paths: string[], message: string) => {
    setSaving((n) => n + 1)
    try {
      for (const path of paths) {
        const w = wsRef.current
        const sha = w?.byPath.get(path)?.sha || w?.files?.get(path)
        await backend.remove({ path, sha: sha || undefined, message })
        confirmed.current.delete(path)
        if (wsRef.current) { wsRef.current = without(wsRef.current, path); setWs(wsRef.current) }
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e))
    } finally {
      setSaving((n) => n - 1)
    }
  }, [backend])

  // A task dropped on the calendar is given a day, or a day and an hour (schedule/schedule.ts).
  const calendarHooks = useMemo(() => calendarScheduleHooks(edit, () => wsRef.current, dropFiles), [edit, dropFiles])

  // A page's own name lives on its line when something lists it, in its frontmatter when not.
  const rename = useCallback((page: LoadedPage, typed: string) => {
    const w = wsRef.current
    const line = w && lineOf(w, page.id)
    if (line) return actions.retitle(line.page.id, line.index, typed)
    return quiet(edit(page.id, (d) => withPageTitle(d, typed, now(), deviceId()), `Rename ${typed}`))
  }, [actions, edit])

  // Open a link's target; a task with no page of its own opens the page it is listed on.
  const go = useCallback((id: string) => {
    const w = wsRef.current
    if (!w) return
    if (w.pages.has(id)) { openRoute(id); return }
    // A task opens as its page even before it has one, as on the phone; the file comes with the
    // first thing written into it.
    const fresh = taskPageOf(w, id)
    if (fresh) { apply(fresh); openRoute(id); return }
    const line = lineOf(w, id)
    if (line) openRoute(line.page.id)
  }, [openRoute, apply])

  const links: LinkWorld = useMemo(() => ({
    name: (id) => (ws ? linkName(ws, id) : null),
    open: go,
    // A page never offers itself (`NodePageViewModel.linkTargets`).
    targets: (query, exclude) => (ws ? linkTargets(ws, query, [...(route.id ? [route.id] : []), ...exclude]) : []),
  }), [ws, go, route.id])

  // A bare URL, or one naming a page this workspace has no more, lands on the first list.
  useEffect(() => {
    if (!ws || route.id === CALENDAR_ROUTE || route.id === STATS_ROUTE) return
    if (!route.id || !ws.pages.has(route.id)) {
      // A task page not written yet (opened, then reloaded) is still that task's page.
      const fresh = route.id ? taskPageOf(ws, route.id) : undefined
      if (fresh) { apply(fresh); return }
      const first = topLevel(ws)[0]
      if (first && route.id !== first.id) settle(first.id)
    }
  }, [ws, route.id, settle, apply])

  const open = ws && route.id ? ws.pages.get(route.id) ?? null : null
  const parent = ws && open ? parentOf(ws, open) : undefined

  useEffect(() => {
    if (ws && open) document.title = `${nameOf(ws, open)} · Yantra`
  }, [ws, open])

  // Stats reads the whole log, across every workspace added on this laptop, so it needs every one of
  // them loaded to name their tasks — not only the one on screen. The others are read once, when
  // Stats is first opened (the blob cache makes a second visit cheap), and held while it is up.
  const host = useFocusHost()
  const [others, setOthers] = useState<ReadonlyMap<string, Workspace>>(new Map())
  const statsOpen = route.id === STATS_ROUTE
  useEffect(() => {
    if (!statsOpen || !host) return
    let gone = false
    for (const sp of host.spaces) {
      if (sp.key === backend.label || others.has(sp.key)) continue
      loadWorkspace(sp.backend.source).then(
        (w) => { if (!gone) setOthers((m) => new Map(m).set(sp.key, w)) },
        () => { /* unreadable: its tasks stay unnamed, as before */ },
      )
    }
    return () => { gone = true }
  }, [statsOpen, host?.spaces, backend.label]) // eslint-disable-line react-hooks/exhaustive-deps
  const loadedAs = (wsKey: string): Workspace | null =>
    wsKey === backend.label ? wsRef.current : others.get(wsKey) ?? null

  const statsFacts = useCallback((wsKey: string, id: string): TaskFacts | null => {
    const w = loadedAs(wsKey)
    if (!w) return null
    const line = lineOf(w, id)
    if (!line) return null
    const list = listOf(w, line.page.id)
    return {
      title: line.task.title,
      done: line.task.status === 'done',
      inProgress: line.task.status === 'in_progress',
      list: list ? { id: list.id, title: nameOf(w, list) } : null,
    }
  }, [backend.label, ws, others]) // eslint-disable-line react-hooks/exhaustive-deps
  // A focused task's line read as history: where it lives and its tags (RowMetaContext.history).
  const statsMeta = useCallback((wsKey: string, id: string) => {
    const w = loadedAs(wsKey)
    if (!w) return null
    const line = lineOf(w, id)
    if (!line) return null
    const list = listOf(w, line.page.id)
    const wsOwner = wsKey === backend.label ? owner : wsKey.split('/')[0]
    return rowMetaParts(metaTaskOf(line.task, {
      list: list ? nameOf(w, list) : undefined,
      listColour: list?.doc.unknownKeys.color,
      workspaceId: isShared(w, me, wsOwner) ? wsKey : '',
    }, w.labels), { today: localDay(new Date()), history: true })
  }, [backend.label, me, owner, ws, others]) // eslint-disable-line react-hooks/exhaustive-deps

  // The focus timer names this workspace's tasks and opens their pages (Focus.tsx).
  const focusNamer = useCallback((id: string) => (wsRef.current ? linkName(wsRef.current, id) : null), [])
  useFocusWorkspace(ws ? backend.label : null, focusNamer, go)

  if (error && !ws) return <main className="empty"><h1>Could not open {backend.label}</h1><p className="error">{error}</p></main>
  if (!ws) return <main className="empty"><p className="mono">Reading {backend.label}…</p></main>

  const lists = topLevel(ws)
  const reading: Reading = { me, workspaceId: isShared(ws, me, owner) ? backend.label : '' }
  // The list in the sidebar this page lives under, so it stays lit while you are inside it.
  const home = open ? (ancestors(ws, open)[0] ?? open) : null

  return (
    <Links.Provider value={links}>
      <ScheduleHost ws={ws} apply={edit}>
      <div className="workspace">
        <nav className="lists">
          <div className="mono lists-head">
            {ws.name}
            {saving > 0 && <span className="saving" aria-live="polite">Saving…</span>}
          </div>
          <a
            href={'#' + CALENDAR_ROUTE}
            className={route.id === CALENDAR_ROUTE ? 'list cal-link on' : 'list cal-link'}
            onClick={(e) => { e.preventDefault(); openRoute(CALENDAR_ROUTE) }}
          >
            <span className="list-title"><CalendarMark />Calendar</span>
          </a>
          <a
            href={'#' + STATS_ROUTE}
            className={route.id === STATS_ROUTE ? 'list cal-link on' : 'list cal-link'}
            onClick={(e) => { e.preventDefault(); openRoute(STATS_ROUTE) }}
          >
            <span className="list-title"><StatsMark />Focus stats</span>
          </a>
          {lists.map((p) => (
            <a
              key={p.id}
              href={'#' + p.id}
              className={p.id === home?.id ? 'list on' : 'list'}
              onClick={(e) => { e.preventDefault(); openRoute(p.id) }}
            >
              <span className="list-title">{nameOf(ws, p)}</span>
              <span className="list-count">{countOf(ws, p) || ''}</span>
            </a>
          ))}
        </nav>

        {route.id === STATS_ROUTE ? (
          <main className="page stats-page">
            <div className={reducedMotion() ? 'page-body' : 'page-body page-in'}>
              <StatsView facts={statsFacts} metaFor={statsMeta} />
            </div>
          </main>
        ) : route.id === CALENDAR_ROUTE ? (
          <main className="cal-main">
            <CalendarView
              ws={ws}
              me={me}
              workspaceId={reading.workspaceId}
              onOpenPage={go}
              onToggle={(ref, to) => { void actions.toggle(ref.pageId, ref.index, to) }}
              hooks={calendarHooks}
            />
          </main>
        ) : (
        <main className="page" key={open?.id ?? 'none'}>
          <div className={reducedMotion() ? 'page-body' : 'page-body page-in'}>
            {error && <p className="error banner">{error}</p>}
            {open && (
              <PageHeader
                trail={trailOf(ws, open)}
                onBack={parent ? () => up(parent.id) : undefined}
                onCrumb={openRoute}
                kicker={open.doc.type === 'smart_list' ? 'Smart view' : undefined}
                title={rawTitle(ws, open)}
                editable={open.doc.type !== 'smart_list' && open.doc.systemKey !== 'inbox'}
                onRename={(t) => { void rename(open, t) }}
                glyph={glyphOf(ws, open, actions)}
              >
                <Progress ws={ws} page={open} />
                <TaskPills ws={ws} page={open} />
              </PageHeader>
            )}
            {open && open.doc.type === 'smart_list' ? (
              <SmartListBody ws={ws} page={open} actions={actions} onOpen={go} reading={reading} />
            ) : open ? (
              <PageBody ws={ws} page={open} actions={actions} onOpen={go} reading={reading} />
            ) : null}
          </div>
        </main>
        )}
      </div>
      </ScheduleHost>
    </Links.Provider>
  )
}

/** The Stats mark in the sidebar: three bars of time given. */
function StatsMark() {
  return (
    <svg className="cal-link-mark" width="15" height="15" viewBox="0 0 12 12" aria-hidden focusable="false">
      <path d="M2.5 10.5 V6.5 M6 10.5 V2 M9.5 10.5 V4.8" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" />
    </svg>
  )
}

/** The calendar's mark in the sidebar. */
function CalendarMark() {
  return (
    <svg className="cal-link-mark" width="15" height="15" viewBox="0 0 12 12" aria-hidden focusable="false">
      <rect x="1.5" y="2.5" width="9" height="8" rx="1.8" fill="none" stroke="currentColor" strokeWidth="1.2" />
      <path d="M1.5 5.2 H10.5 M4 1.2 V3.4 M8 1.2 V3.4" stroke="currentColor" strokeWidth="1.2" strokeLinecap="round" />
    </svg>
  )
}

/** Every change a page can ask for, by page id and block index. */
interface Actions {
  toggle: (pageId: string, index: number, to: TaskStatus) => Promise<void>
  add: (pageId: string, typed: string) => Promise<void>
  move: (pageId: string, from: number, to: number) => Promise<void>
  indent: (pageId: string, index: number, delta: number) => Promise<void>
  retitle: (pageId: string, index: number, typed: string) => Promise<void>
  text: (pageId: string, index: number, typed: string) => Promise<void>
  split: (pageId: string, index: number, before: string, after: string) => Promise<void>
  remove: (pageId: string, index: number) => Promise<void>
  /** A new line at [at], written only if something was typed on it (`withDraftCommitted`). */
  addBlock: (pageId: string, at: number, typed: string) => Promise<void>
  /** A new line at [at] even when empty: Enter pressed on a new line is a blank line asked for. */
  addLine: (pageId: string, at: number, typed: string) => Promise<void>
}

/** The workspace, then the page's ancestors — the trail the phone's page bar reads. */
function trailOf(ws: Workspace, page: LoadedPage): Crumb[] {
  return [{ name: ws.name }, ...ancestors(ws, page).map((p) => ({ id: p.id, name: nameOf(ws, p) }))]
}

/** A task page's property pills (Due, Deadline, Priority), written to its line in the page that lists it. */
function TaskPills({ ws, page }: { ws: Workspace; page: LoadedPage }) {
  const line = lineOf(ws, page.id)
  if (!line) return null
  return <PropertyPills ws={ws} task={line.task} taskRef={{ pageId: line.page.id, index: line.index, taskId: page.id }} />
}

/** A task page's glyph is its line's: ticking it ticks the line in the page that lists it. */
function glyphOf(ws: Workspace, page: LoadedPage, actions: Actions) {
  const line = lineOf(ws, page.id)
  if (!line) return undefined
  const status = line.task.status
  return {
    status,
    taskId: page.id,
    onToggle: () => { void actions.toggle(line.page.id, line.index, status === 'done' ? 'open' : 'done') },
  }
}

function Progress({ ws, page }: { ws: Workspace; page: LoadedPage }) {
  if (page.doc.type === 'smart_list') {
    return <p className="mono">{resolveSmartList(ws, page.id, new Date()).candidates.length} matching</p>
  }
  const tasks = tasksOf(page)
  if (tasks.length === 0 || page.doc.type !== 'list') return null
  const done = tasks.filter((t) => t.task.status === 'done').length
  return (
    <div className="progress">
      <div className="progress-bar"><span style={{ width: `${(100 * done) / tasks.length}%` }} /></div>
      <p className="mono">{done} of {tasks.length} done</p>
    </div>
  )
}

/** Who is reading, and whether others could have had a task here. */
interface Reading { me: string | undefined; workspaceId: string }

/** The list a page belongs to: itself if it is one, else the nearest list above it. */
function listOf(ws: Workspace, pageId: string): LoadedPage | undefined {
  let p = ws.pages.get(pageId)
  for (let hops = 0; p && hops < 32; hops++) {
    if (p.doc.type === 'list') return p
    p = parentOf(ws, p)
  }
  return undefined
}

/** A task line's meta line, read in `context`. */
function metaOf(ws: Workspace, task: TaskBlock, pageId: string, reading: Reading, context: RowMetaContext) {
  const list = listOf(ws, pageId)
  return rowMetaParts(metaTaskOf(task, {
    list: list ? nameOf(ws, list) : undefined,
    listColour: list?.doc.unknownKeys.color,
    workspaceId: reading.workspaceId,
  }, ws.labels), context)
}

/** A task line has a page worth opening when its child page holds anything. */
function opens(ws: Workspace, task: TaskBlock): boolean {
  const child = task.id ? ws.pages.get(task.id) : undefined
  return !!child && child.doc.blocks.length > 0
}

/** How long a finished row stays where it was ticked before it settles into Done (`LINGER_MS`). */
const LINGER_MS = 1800
/** Its departure: a fade and a short slide. */
const LEAVE_MS = 250

/**
 * Splits a list's tasks into to-do and done the way `rememberSettledSections` does: a task seen
 * finished the first time it is drawn belongs under DONE; one ticked while you watch strikes
 * through where it stands, lingers (that is the undo window), then leaves for DONE. Un-ticking one
 * under DONE lets it go straight back.
 */
function useSettling(onSettle: () => void) {
  const seen = useRef(new Set<string>())
  const settled = useRef(new Set<string>())
  const [leaving, setLeaving] = useState<Set<string>>(new Set())
  const timers = useRef(new Map<string, number[]>())

  useEffect(() => () => { timers.current.forEach((ts) => ts.forEach(clearTimeout)) }, [])

  const sight = (id: string, done: boolean) => {
    if (!id || seen.current.has(id)) return
    seen.current.add(id)
    if (done) settled.current.add(id)
  }
  const isSettled = (id: string, done: boolean) => done && settled.current.has(id)

  const ticked = (id: string, done: boolean) => {
    timers.current.get(id)?.forEach(clearTimeout)
    timers.current.delete(id)
    setLeaving((s) => { const n = new Set(s); n.delete(id); return n })
    if (!done) { settled.current.delete(id); return }
    const away = reducedMotion() ? 0 : LEAVE_MS
    const t1 = window.setTimeout(() => setLeaving((s) => new Set(s).add(id)), LINGER_MS)
    const t2 = window.setTimeout(() => {
      settled.current.add(id)
      setLeaving((s) => { const n = new Set(s); n.delete(id); return n })
      onSettle()
    }, LINGER_MS + away)
    timers.current.set(id, [t1, t2])
  }
  return { sight, isSettled, ticked, leaving }
}

function PageBody({ ws, page, actions, onOpen, reading }: {
  reading: Reading
  ws: Workspace
  page: LoadedPage
  actions: Actions
  onOpen: (id: string) => void
}) {
  const context = viewContext(null, { now: new Date(), me: reading.me })
  const isList = page.doc.type === 'list'
  const [dragging, setDragging] = useState<number | null>(null)
  const [over, setOver] = useState<number | null>(null)
  const [caret, setCaret] = useState<Caret | null>(null)
  /**
   * A new line being typed that is not in the file yet. It is written when it is left with words on
   * it, and simply goes when it is left empty — Escape on "Write something…" must not put a blank
   * line (and a commit) into the page.
   */
  const [draft, setDraft] = useState<{ at: number; text: string } | null>(null)
  const startDraft = (at: number) => { setCaret(null); setDraft({ at, text: '' }) }
  const [doneOpen, setDoneOpen] = useState(false)
  const [, bump] = useState(0)
  const settling = useSettling(() => bump((n) => n + 1))
  const blocks = page.doc.blocks
  const sched = useSchedule()

  const toggle = (i: number, to: TaskStatus) => {
    const b = blocks[i]
    if (b?.kind === 'task' && isList) settling.ticked(b.id, to === 'done')
    void actions.toggle(page.id, i, to)
  }

  /**
   * Drag state lives here rather than on each row, because a drop needs to know both ends of it.
   * The indicator is drawn on the row being hovered rather than moving the list under the cursor:
   * a list that reflows mid-drag makes the drop target a moving question.
   */
  const rowProps = (i: number) => ({
    onDragEnd: () => { setDragging(null); setOver(null) },
    onDragOver: (e: React.DragEvent) => { e.preventDefault(); setOver(i) },
    onDrop: (e: React.DragEvent) => {
      e.preventDefault()
      if (dragging !== null && dragging !== i) void actions.move(page.id, dragging, i)
      setDragging(null); setOver(null)
    },
    className: [
      'row', 'block-row',
      dragging === i ? 'is-dragging' : '',
      over === i && dragging !== null && dragging !== i ? (over > dragging ? 'drop-below' : 'drop-above') : '',
    ].filter(Boolean).join(' '),
  })

  /**
   * Only the grip starts a drag, not the row.
   *
   * `draggable` on the row would be fewer lines and would take the row's text with it: a browser
   * treats a draggable element's contents as the drag payload, so selecting a title becomes
   * impossible and clicking into the edit field starts a drag instead. The row still receives the
   * drop; it just does not begin one.
   */
  const gripProps = (i: number) => ({
    draggable: true,
    onDragStart: (e: React.DragEvent) => {
      setDragging(i)
      e.dataTransfer.effectAllowed = 'move'
      // Firefox refuses to begin a drag unless something is written to the transfer.
      e.dataTransfer.setData('text/plain', String(i))
      // A task can also be carried onto the calendar, which reads it by this type.
      const b = blocks[i]
      if (b?.kind === 'task') writeTaskDrag(e.dataTransfer, { pageId: page.id, index: i, taskId: b.id }, b.title)
    },
  })

  /**
   * The same moves without a mouse. Alt+arrows reorder, Tab and Shift+Tab change depth — and the
   * handle is focusable so a keyboard user can find them at all. Drag-and-drop that is the only way
   * to reorder is drag-and-drop that half the people cannot use.
   */
  const keys = (i: number) => (e: React.KeyboardEvent) => {
    if (e.altKey && e.key === 'ArrowUp') { e.preventDefault(); void actions.move(page.id, i, i - 1) }
    else if (e.altKey && e.key === 'ArrowDown') { e.preventDefault(); void actions.move(page.id, i, i + 1) }
    else if (e.key === 'Tab') { e.preventDefault(); void actions.indent(page.id, i, e.shiftKey ? -1 : +1) }
  }

  /** The text line before or after [i], for ↑/↓ and for Backspace landing somewhere. */
  const nextText = (i: number, dir: -1 | 1) => {
    for (let j = i + dir; j >= 0 && j < blocks.length; j += dir) if (isTextBlock(blocks[j])) return j
    return null
  }

  const render = (b: (typeof blocks)[number], i: number) => {
    if (b.kind === 'task') {
      const { className, ...drag } = rowProps(i)
      const leaving = settling.leaving.has(b.id)
      return (
        <TaskRow
          key={b.id || i}
          taskId={b.id}
          rowProps={{ ...drag, ...scheduleRowHandlers(sched, { pageId: page.id, index: i, taskId: b.id }), className: leaving ? `${className} leaving` : className, style: { paddingLeft: 26 + b.indent * 22 } }}
          lead={
            <span
              className="grip"
              tabIndex={0}
              role="button"
              aria-label={`Move ${b.title || 'task'}`}
              onKeyDown={keys(i)}
              title="Drag, or Alt+↑/↓ to move and Tab to indent"
              {...gripProps(i)}
            >⠿</span>
          }
          status={b.status}
          priority={b.priority}
          toggleLabel={b.status === 'done' ? `Reopen ${b.title}` : `Complete ${b.title}`}
          onToggle={() => toggle(i, b.status === 'done' ? 'open' : 'done')}
          title={
            <EditableTitle
              taskId={b.id}
              text={b.title}
              done={b.status === 'done'}
              onCommit={(t) => { void actions.retitle(page.id, i, t) }}
            />
          }
          meta={metaOf(ws, b, page.id, reading, context)}
          opens={!!b.id}
          quietOpen={!opens(ws, b)}
          onOpen={b.id ? () => onOpen(b.id) : undefined}
        />
      )
    }
    if (b.kind === 'ink') return <InkView key={i} ws={ws} id={b.id} />
    if (b.kind === 'image') return <ImageBlock key={i} ws={ws} uri={b.uri} indent={b.indent} />
    if (b.kind === 'prose') {
      const event = parseEventLine(b.text)
      // A sitting (a time block `for:` a task) lives on the calendar; it is not a row of the page.
      if (event) return event.forTask ? null : <EventRow key={i} ws={ws} event={event} indent={b.indent} onOpen={onOpen} />
    }
    if (!isTextBlock(b)) return null
    return (
      <TextBlock
        key={i}
        block={b}
        ordinal={ordinalOf(blocks, i)}
        editing={caret?.index === i ? caret.at : null}
        onEdit={() => { setDraft(null); setCaret({ index: i, at: 'end' }) }}
        onCommit={(t) => { setCaret((c) => (c?.index === i ? null : c)); void actions.text(page.id, i, t) }}
        onSplit={(before, after) => { void actions.split(page.id, i, before, after); setCaret({ index: i + 1, at: 'start' }) }}
        onRemove={() => {
          const prev = nextText(i, -1)
          void actions.remove(page.id, i)
          setCaret(prev === null ? null : { index: prev, at: 'end' })
        }}
        onWalk={(dir, t) => {
          void actions.text(page.id, i, t)
          const j = nextText(i, dir)
          setCaret(j === null ? null : { index: j, at: dir < 0 ? 'end' : 'start' })
        }}
      />
    )
  }

  // Sight every row before splitting, so a row's half is decided the first time it is drawn. A
  // task is done when it is ticked; an appointment on a list when it is over — read once, when the
  // row first appears, so a meeting ending while you look stays put until the list is next opened.
  const endedBy = localSecondsOf(new Date())
  const settles = (b: (typeof blocks)[number], i: number): { key: string; done: boolean } | null => {
    if (b.kind === 'task') return { key: b.id, done: b.status === 'done' }
    if (b.kind !== 'prose') return null
    const e = parseEvent(b.text)
    if (!e || e.forTask) return null
    return { key: e.id ? '@' + e.id : `@${i}:${b.text}`, done: hasEnded(e, endedBy) }
  }
  const halves = blocks.map((b, i) => (isList ? settles(b, i) : null))
  halves.forEach((h) => { if (h) settling.sight(h.key, h.done) })
  const doneIdx: number[] = []
  const todo: number[] = []
  blocks.forEach((_, i) => {
    const h = halves[i]
    if (h && settling.isSettled(h.key, h.done)) doneIdx.push(i)
    else todo.push(i)
  })

  return (
    <>
      <div className="blocks">
        {todo.map((i) => render(blocks[i]!, i))}
        {draft && !isList && (
          <TextBlock
            key={`draft-${draft.at}-${draft.text.length}`}
            block={{ kind: 'prose', text: draft.text, indent: 0 }}
            ordinal={1}
            editing="start"
            onEdit={() => {}}
            onCommit={(t) => { setDraft(null); void actions.addBlock(page.id, draft.at, t) }}
            onSplit={(before, after) => {
              // Enter on a new line is a line given: it is written, and the next one opens below.
              void actions.addLine(page.id, draft.at, before)
              setDraft({ at: draft.at + 1, text: after })
            }}
            onRemove={() => {
              setDraft(null)
              const prev = nextText(draft.at, -1)
              setCaret(prev === null ? null : { index: prev, at: 'end' })
            }}
            onWalk={(dir, t) => {
              setDraft(null)
              void actions.addBlock(page.id, draft.at, t)
              const prev = dir < 0 ? nextText(draft.at, -1) : null
              setCaret(prev === null ? null : { index: prev, at: 'end' })
            }}
          />
        )}
        {!isList && blocks.length === 0 && !draft && (
          <button className="write-line" onClick={() => startDraft(0)}>
            Write something…
          </button>
        )}
        {!isList && blocks.length > 0 && (
          // The rest of the page is writable: a click under the last line types on a new one (or
          // on the last, when it is already an empty line waiting).
          <div
            className="page-tail"
            onClick={() => {
              const last = blocks.length - 1
              const b = blocks[last]
              if (isTextBlock(b) && b.text.trim() === '') { setDraft(null); setCaret({ index: last, at: 'end' }) }
              else if (!draft) startDraft(blocks.length)
            }}
          />
        )}
      </div>

      {doneIdx.length > 0 && (
        <DoneSection count={doneIdx.length} open={doneOpen} onToggle={() => setDoneOpen((o) => !o)}>
          {doneIdx.map((i) => render(blocks[i]!, i))}
        </DoneSection>
      )}

      <Capture onAdd={(typed) => actions.add(page.id, typed)} busy={false} options={captureOptions(ws)} labelColours={ws.labels} />
    </>
  )
}

/** A calendar line on a page: when, and what — a time block names the task it is for. */
function EventRow({ ws, event, indent, onOpen }: {
  ws: Workspace
  event: NonNullable<ReturnType<typeof parseEventLine>>
  indent: number
  onOpen: (id: string) => void
}) {
  const forName = event.forTask ? linkName(ws, event.forTask) : null
  const title = event.title || (forName ? `For ${forName}` : 'Event')
  const target = event.id && ws.pages.has(event.id) ? event.id : event.forTask && ws.pages.has(event.forTask) ? event.forTask : null
  const body = (
    <>
      <span className="event-when">{whenOf(event.start, event.allDay)}</span>
      <span className="event-title"><Inline text={title} emphasis={false} /></span>
    </>
  )
  return target
    ? <button className="event-row" style={{ marginLeft: indent * 22 }} onClick={() => onOpen(target)}>{body}</button>
    : <div className="event-row" style={{ marginLeft: indent * 22 }}>{body}</div>
}

function whenOf(start: string, allDay: boolean): string {
  const [y, m, d] = start.slice(0, 10).split('-').map(Number) as [number, number, number]
  const day = new Date(y, m - 1, d).toLocaleDateString(undefined, { day: 'numeric', month: 'short' })
  return allDay ? day : `${day} · ${start.slice(11, 16)}`
}

/** Numbered items count from the start of their own unbroken, same-indent run. */
function ordinalOf(blocks: PageDoc['blocks'], index: number): number {
  const here = blocks[index]!
  let n = 1
  for (let i = index - 1; i >= 0; i--) {
    const b = blocks[i]!
    if (b.kind !== 'numbered' || b.indent !== here.indent) break
    n++
  }
  return n
}

/**
 * A title you can click into.
 *
 * The edited text goes back through the task parser, so typing `#reading` on the end makes a label
 * rather than words — which is what the file would decide on the next load regardless. Escape
 * abandons, Enter and blur commit, and an unchanged title writes nothing at all: a stray click
 * should not put a commit in someone's history.
 */
function EditableTitle({ taskId, text, done, onCommit }: {
  taskId: string
  text: string
  done: boolean
  onCommit: (text: string) => void
}) {
  const [editing, setEditing] = useState(false)
  const [draft, setDraft] = useState(text)
  const [caret, setCaret] = useState(0)
  const field = useRef<HTMLInputElement>(null)
  const placeCaret = useRef<number | null>(null)
  useLayoutEffect(() => {
    if (placeCaret.current === null || !field.current) return
    field.current.setSelectionRange(placeCaret.current, placeCaret.current)
    placeCaret.current = null
  }, [draft])
  // A title links like a block does, but never to its own task.
  const picker = useLinkPicker({
    text: draft, caret, exclude: [taskId],
    onPick: (t, at) => { placeCaret.current = at; setDraft(t); setCaret(at) },
  })

  if (!editing) {
    return (
      <span
        className={done ? 'title struck' : 'title'}
        onClick={(e) => {
          if ((e.target as HTMLElement).closest('a') || !getSelection()?.isCollapsed) return
          setDraft(text); setEditing(true)
        }}
        role="button"
        tabIndex={0}
        onKeyDown={(e) => { if (e.key === 'Enter') { setDraft(text); setEditing(true) } }}
      >
        {text ? <Inline text={text} emphasis={false} /> : <span className="untitled">Untitled</span>}
      </span>
    )
  }

  const done_ = () => {
    setEditing(false)
    const next = draft.trim()
    if (next && next !== text) onCommit(next)
  }

  const track = (e: { currentTarget: HTMLInputElement }) => setCaret(e.currentTarget.selectionStart ?? 0)
  return (
    <span className="title-field">
      <input
        ref={field}
        className="title editing"
        autoFocus
        value={draft}
        onChange={(e) => { setDraft(e.target.value); track(e) }}
        onSelect={track}
        onBlur={done_}
        onKeyDown={(e) => {
          if (picker.onKeyDown(e)) return
          if (e.key === 'Enter') done_()
          if (e.key === 'Escape') setEditing(false)
        }}
      />
      {picker.list}
    </span>
  )
}

/**
 * A smart list, which has no contents of its own — it has a rule, and these are what match it now.
 *
 * Ticking one writes to the page the task actually lives on, not to this one. A ticked task stops
 * matching a "not done" rule at once; it is held where it was, struck, for the same linger a list
 * gives it, then leaves — rather than vanishing from under the pointer that ticked it.
 */
function SmartListBody({ ws, page, actions, onOpen, reading }: {
  reading: Reading
  ws: Workspace
  page: LoadedPage
  actions: Actions
  onOpen: (id: string) => void
}) {
  const now = new Date()
  const { candidates, completed, unsupported, ruleFound } = resolveSmartList(ws, page.id, now)
  const context = viewContext(ws.smartLists.get(page.id)?.filter ?? null, { now, me: reading.me })
  /** Rows ticked here, by task id, with where they stood. */
  const [held, setHeld] = useState<Map<string, { pageId: string; at: number; leaving: boolean }>>(new Map())
  const order = useRef<string[]>([])
  useLayoutEffect(() => { order.current = shown.map((c) => c.task.id) })

  const rows = candidates.map((c) => ({ ...c }))
  for (const [id, h] of held) {
    if (rows.some((r) => r.task.id === id)) continue
    const home = ws.pages.get(h.pageId)
    const task = home?.doc.blocks.find((b): b is TaskBlock => b.kind === 'task' && b.id === id)
    if (task) rows.splice(Math.min(h.at, rows.length), 0, { task, pageId: h.pageId, ordinal: -1 })
  }
  // Open first, then what is finished, folded under DONE as a list folds it (`SmartListScreen`): a
  // row ticked here is held where it was for the linger, then goes down.
  const shown = rows.filter((r) => r.task.status !== 'done' || held.has(r.task.id))
  const finished = [
    ...rows.filter((r) => r.task.status === 'done' && !held.has(r.task.id)),
    ...completed.filter((c) => !held.has(c.task.id) && !rows.some((r) => r.task.id === c.task.id)),
  ]
  const [doneOpen, setDoneOpen] = useState(false)
  const sched = useSchedule()

  const tick = (task: TaskBlock, pageId: string) => {
    const home = ws.pages.get(pageId)
    const index = home?.doc.blocks.indexOf(task) ?? -1
    if (!home || index < 0) return
    const to = task.status === 'done' ? 'open' : 'done'
    if (to === 'done') {
      const at = order.current.indexOf(task.id)
      setHeld((h) => new Map(h).set(task.id, { pageId, at: at < 0 ? 0 : at, leaving: false }))
      const away = reducedMotion() ? 0 : LEAVE_MS
      window.setTimeout(() => setHeld((h) => {
        const e = h.get(task.id); if (!e) return h
        return new Map(h).set(task.id, { ...e, leaving: true })
      }), LINGER_MS)
      window.setTimeout(() => setHeld((h) => { const n = new Map(h); n.delete(task.id); return n }), LINGER_MS + away)
    } else {
      setHeld((h) => { const n = new Map(h); n.delete(task.id); return n })
    }
    void actions.toggle(pageId, index, to)
  }

  return (
    <>
      {!ruleFound && (
        <p className="error banner">
          This list's rule is missing from the workspace, so there is nothing to evaluate. It is not
          empty — it is unreadable, which is a different thing.
        </p>
      )}
      {unsupported.length > 0 && (
        <p className="warn banner">
          Part of this rule cannot be evaluated here yet ({unsupported.join(', ')}), so this list may
          be missing tasks the phone would show. Shown short rather than shown wrong.
        </p>
      )}

      <div className="blocks">
        {shown.map(({ task, pageId }, i) => row(task, pageId, i))}
        {ruleFound && shown.length === 0 && finished.length === 0 && (
          <p className="prose">Nothing matches this rule right now.</p>
        )}
        {ruleFound && shown.length === 0 && finished.length > 0 && <p className="prose">All done here.</p>}
      </div>
      {finished.length > 0 && (
        <DoneSection count={finished.length} open={doneOpen} onToggle={() => setDoneOpen((o) => !o)}>
          {finished.map(({ task, pageId }, i) => row(task, pageId, i))}
        </DoneSection>
      )}
    </>
  )

  function row(task: TaskBlock, pageId: string, i: number) {
    return (
          <TaskRow
            key={task.id || i}
            taskId={task.id}
            rowProps={{
              ...scheduleRowHandlers(sched, { pageId, index: ws.pages.get(pageId)?.doc.blocks.indexOf(task) ?? -1, taskId: task.id }),
              ...(held.get(task.id)?.leaving ? { className: 'leaving' } : {}),
            }}
            status={task.status}
            priority={task.priority}
            toggleLabel={task.status === 'done' ? `Reopen ${task.title}` : `Complete ${task.title}`}
            onToggle={() => tick(task, pageId)}
            title={
              <span className={task.status === 'done' ? 'title struck' : 'title'}>
                {task.title ? <Inline text={task.title} emphasis={false} /> : <span className="untitled">Untitled</span>}
              </span>
            }
            meta={metaOf(ws, task, pageId, reading, context)}
            opens={!!task.id}
            quietOpen={!opens(ws, task)}
            onOpen={task.id ? () => onOpen(task.id) : undefined}
          />
    )
  }
}

/** The settled half of a list: "Done · N", collapsed until asked for (`DoneSectionHeader`). */
function DoneSection({ count, open, onToggle, children }: { count: number; open: boolean; onToggle: () => void; children: React.ReactNode }) {
  return (
    <section className="done-section">
      <button className="done-head mono" aria-expanded={open} onClick={onToggle}>
        Done · {count}
        <svg width="14" height="14" viewBox="0 0 16 16" aria-hidden focusable="false" className={open ? 'up' : ''}>
          <path d="M4 6 L8 10 L12 6" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
        </svg>
      </button>
      {open && <div className="blocks">{children}</div>}
    </section>
  )
}

/** Open tasks in a list; matches in a smart list. */
function countOf(ws: Workspace, p: LoadedPage): number {
  if (p.doc.type === 'smart_list') {
    return resolveSmartList(ws, p.id, new Date()).candidates.filter((c) => c.task.status !== 'done').length
  }
  return tasksOf(p).filter((t) => t.task.status !== 'done').length
}

function patch(ws: Workspace, page: LoadedPage): Workspace {
  const pages = new Map(ws.pages)
  const byPath = new Map(ws.byPath)
  if (page.id) pages.set(page.id, page)
  byPath.set(page.path, page)
  return { ...ws, pages, byPath }
}

/** [ws] without the file at [path]: its page, if it was one, and its entry in the listing. */
function without(ws: Workspace, path: string): Workspace {
  const page = ws.byPath.get(path)
  const byPath = new Map(ws.byPath)
  byPath.delete(path)
  const pages = new Map(ws.pages)
  if (page?.id && pages.get(page.id)?.path === path) pages.delete(page.id)
  const files = ws.files && new Map(ws.files)
  files?.delete(path)
  return { ...ws, pages, byPath, files }
}

function titleOf(b: unknown): string {
  return b && typeof b === 'object' && 'title' in b && typeof b.title === 'string' && b.title
    ? b.title
    : 'a task'
}
