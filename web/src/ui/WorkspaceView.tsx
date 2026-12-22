import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { withTaskStatus, withTaskTitle, withBlockMoved, withIndent, resolveSmartList, tasksOf, topLevel, deviceId } from '../workspace/workspace'
import type { LoadedPage, Source, Workspace } from '../workspace/workspace'
import type { Candidate } from '../filter/evaluate'
import { useWorkspacesMaybe } from './Workspaces'
import { ownerOfPage, toggleWhereItLives } from '../workspace/across'
import type { PageDoc, TaskStatus } from '../format/pageDoc'
import { Inline, Links } from './Inline'
import type { LinkWorld } from './Inline'
import { Capture } from './Capture'
import { TaskRow } from './TaskRow'
import { InkView } from './InkView'
import { ImageBlock } from './ImageBlock'
import { PageHeader } from './PageHeader'
import type { Crumb } from './PageHeader'
import { TextBlock } from './TextBlock'
import { pictureOfItem } from '../format/imageItem'
import { useRoute } from './route'
import { reducedMotion } from './Bhupura'
import { useFocusWorkspace } from './Focus'
import { rowMetaParts } from '../format/rowMeta'
import type { RowMetaContext } from '../format/rowMeta'
import { parseEventLine } from '../format/eventLine'
import { hasEnded, localSecondsOf, parseEvent } from '../calendar/event'
import { isShared, metaTaskOf, viewContext, workspaceVaries } from '../workspace/rowFacts'
import type { TaskBlock } from '../workspace/workspace'
import { ancestors, lineOf, linkName, nameOf, parentOf, rawTitle, taskPageOf } from '../workspace/names'
import { isTextBlock, withBlockAdded, withBlockDeleted, withBlockSplit, withBlockText, withDraftCommitted, withPageTitle } from '../workspace/edits'
import { ScheduleHost, scheduleRowHandlers, useSchedule } from './ScheduleHost'
import { PropertyPills } from './Pills'
import { withCapturedTask } from '../schedule/schedule'
import { captureOptions, captureTarget } from '../schedule/captureInto'
import { writeTaskDrag } from '../schedule/drag'
import { linkTargets } from '../workspace/linkTargets'
import { useLinkPicker } from './LinkPicker'
import type { LiveWorkspace } from '../workspace/live'

/** Where the caret should land in a body line: its index, and where in it. */
type Caret = { index: number; at: 'start' | 'end' | number }

/**
 * One workspace's open page. The workspace itself — read, edits, writes — is [live], which the
 * shell's host keeps across pages and screens; the sidebar and the calendar are the shell's.
 *
 * `me` is the signed-in GitHub login and `owner` the repository's owner: together they decide
 * whether a task assigned to you here is worth a "You" chip (see `isShared`).
 */
export function WorkspaceView({ live, me, owner }: { live: LiveWorkspace; me?: string; owner?: string }) {
  const space = live.key
  useSyncExternalStore(live.subscribe, () => live.version)
  const ws = live.ws
  const error = live.error
  const { route, open: openIn, settle: settleIn, up: upIn } = useRoute()
  const openRoute = useCallback((id: string) => openIn(space, id), [openIn, space])

  useEffect(() => { void live.ensure() }, [live])

  // Every added workspace, for what gathers across them (a smart list); this one alone without a host.
  const host = useWorkspacesMaybe()

  const edit = live.edit
  const apply = live.apply
  const wsRef = useRef<Workspace | null>(null)
  wsRef.current = ws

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
    remove: (pageId, index) => quiet(edit(pageId, (d) => withBlockDeleted(d, index, now(), deviceId()), 'Edit')),
    addBlock: (pageId, at, typed) => quiet(edit(pageId, (d) => withDraftCommitted(d, at, typed, now(), deviceId()), 'Edit')),
    addLine: (pageId, at, typed) => quiet(edit(pageId, (d) => withBlockAdded(d, at, now(), deviceId(), typed), 'Edit')),
  }), [edit])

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

  /** Opens [id] in workspace [key]: this one's way here, the same steps in another (`Shell.goIn`). */
  const goIn = useCallback((key: string, id: string) => {
    if (key === space) { go(id); return }
    const l = host?.live(key)
    const w = l?.ws
    if (!l || !w || w.pages.has(id)) { openIn(key, id); return }
    const fresh = taskPageOf(w, id)
    if (fresh) { l.apply(fresh); openIn(key, id); return }
    const line = lineOf(w, id)
    openIn(key, line ? line.page.id : id)
  }, [space, go, host, openIn])

  /**
   * The workspace a page is in: this one's own first, else whichever added workspace holds it. Page
   * ids are random per page, so between workspaces they do not collide (`worldOf` rests on the
   * same). Only a gathered view's rows ever name another workspace's page.
   */
  const ownerOf = useCallback((pageId: string): string | null => {
    if (!host) return space
    return ownerOfPage(host.spaces.map((s) => ({ key: s.key, ws: s.key === space ? wsRef.current : host.live(s.key)?.ws ?? null })), space, pageId)
  }, [space, host])
  /** An edit to [pageId], in the workspace that holds it — so a row from another acts there. */
  const editAnywhere = useCallback((pageId: string, change: (doc: PageDoc) => PageDoc, message: string): Promise<void> => {
    const key = ownerOf(pageId)
    if (!key || key === space) return edit(pageId, change, message)
    return host?.live(key)?.edit(pageId, change, message) ?? Promise.resolve()
  }, [ownerOf, space, edit, host])
  const wsOfPage = useCallback((pageId: string): Workspace | null => {
    const key = ownerOf(pageId)
    return !key || key === space ? wsRef.current : host?.live(key)?.ws ?? null
  }, [ownerOf, space, host])

  const routeId = route.ws === space ? route.id : null
  const links: LinkWorld = useMemo(() => ({
    name: (id) => (ws ? linkName(ws, id) : null),
    open: go,
    // A page never offers itself (`NodePageViewModel.linkTargets`).
    targets: (query, exclude) => (ws ? linkTargets(ws, query, [...(routeId ? [routeId] : []), ...exclude]) : []),
  }), [ws, go, routeId])

  // A bare URL, or one naming a page this workspace has no more, lands on the first list.
  useEffect(() => {
    if (!ws) return
    if (!route.id || route.ws !== space || !ws.pages.has(route.id)) {
      // A task page not written yet (opened, then reloaded) is still that task's page.
      const fresh = route.id ? taskPageOf(ws, route.id) : undefined
      if (fresh) { apply(fresh); if (route.ws !== space) settleIn(space, fresh.id); return }
      if (route.id && route.ws !== space && ws.pages.has(route.id)) { settleIn(space, route.id); return }
      const first = topLevel(ws)[0]
      if (first && !(route.ws === space && route.id === first.id)) settleIn(space, first.id)
    }
  }, [ws, route.id, route.ws, space, settleIn, apply])

  const open = ws && routeId ? ws.pages.get(routeId) ?? null : null
  const parent = ws && open ? parentOf(ws, open) : undefined

  useEffect(() => {
    if (ws && open) document.title = `${nameOf(ws, open)} · Yantra`
  }, [ws, open])

  // The focus timer names this workspace's tasks; it is the one a row's focus key starts in.
  const focusNamer = useCallback((id: string) => (wsRef.current ? linkName(wsRef.current, id) : null), [])
  useFocusWorkspace(ws ? space : null, focusNamer)

  if (error && !ws) return <main className="empty"><h1>Could not open {space}</h1><p className="error">{error}</p></main>
  if (!ws) return <main className="empty"><p className="mono">Reading {space}…</p></main>

  const reading: Reading = { me, workspaceId: isShared(ws, me, owner) ? space : '' }
  const across: Across = host
    ? {
        sources: host.spaces.map((s) => ({ key: s.key, ws: s.key === space ? ws : host.live(s.key)?.ws ?? null })),
        info: (key) => {
          const s = host.spaces.find((x) => x.key === key)
          const w = key === space ? ws : host.live(key)?.ws
          return { name: s?.name || w?.name || key.split('/').pop() || key, color: s?.color, owner: s?.owner }
        },
        live: (key) => host.live(key),
        open: goIn,
      }
    : { sources: [{ key: space, ws }], info: () => ({ name: ws.name, owner }), live: (key) => (key === space ? live : null), open: goIn }

  return (
    <Links.Provider value={links}>
      <ScheduleHost ws={ws} wsOf={wsOfPage} apply={editAnywhere}>
        <main className="page" key={open?.id ?? 'none'}>
          <div className={reducedMotion() ? 'page-body' : 'page-body page-in'}>
            {error && <p className="error banner">{error}</p>}
            {open && (
              <PageHeader
                trail={trailOf(ws, open)}
                onBack={parent ? () => upIn(space, parent.id) : undefined}
                onCrumb={openRoute}
                kicker={open.doc.type === 'smart_list' ? 'Smart view' : undefined}
                title={rawTitle(ws, open)}
                editable={open.doc.type !== 'smart_list' && open.doc.systemKey !== 'inbox'}
                onRename={(t) => { void rename(open, t) }}
                glyph={glyphOf(ws, open, actions)}
              >
                <Progress ws={ws} page={open} sources={across.sources} />
                <TaskPills ws={ws} page={open} />
              </PageHeader>
            )}
            {open && open.doc.type === 'smart_list' ? (
              <SmartListBody ws={ws} page={open} across={across} me={me} />
            ) : open ? (
              <PageBody ws={ws} page={open} actions={actions} onOpen={go} reading={reading} />
            ) : null}
          </div>
        </main>
      </ScheduleHost>
    </Links.Provider>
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

function Progress({ ws, page, sources }: { ws: Workspace; page: LoadedPage; sources: Source[] }) {
  if (page.doc.type === 'smart_list') {
    return <p className="mono">{resolveSmartList(ws, page.id, new Date(), sources).candidates.length} matching</p>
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

/** Every added workspace, as a view that gathers across them reads and writes them. */
interface Across {
  sources: Source[]
  /** A workspace's name, hue (a palette name) and repository owner. */
  info: (key: string) => { name: string; color?: string; owner?: string }
  live: (key: string) => LiveWorkspace | null
  /** Opens a page or task in its own workspace. */
  open: (key: string, id: string) => void
}

/** The list a page belongs to: itself if it is one, else the nearest list above it. */
export function listOf(ws: Workspace, pageId: string): LoadedPage | undefined {
  let p = ws.pages.get(pageId)
  for (let hops = 0; p && hops < 32; hops++) {
    if (p.doc.type === 'list') return p
    p = parentOf(ws, p)
  }
  return undefined
}

/**
 * A task line's meta line, read in `context`, from the workspace the task is in ([ws]: its lists,
 * its labels' colours). Given [where], the row is read among several workspaces' and says which is
 * its own: the list's dot and name wear that workspace's hue (`WhereMark`), and the part names it.
 */
function metaOf(ws: Workspace, task: TaskBlock, pageId: string, reading: Reading, context: RowMetaContext, where?: { name: string; color?: string }) {
  const list = listOf(ws, pageId)
  const tinted = !!where?.color
  const parts = rowMetaParts(metaTaskOf(task, {
    list: list ? nameOf(ws, list) : undefined,
    listColour: tinted ? where!.color : list?.doc.unknownKeys.color,
    workspaceId: reading.workspaceId,
  }, ws.labels), context)
  return where ? parts.map((p) => (p.role === 'list' ? { ...p, workspace: where.name } : p)) : parts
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
    // A picture item is drawn, not typed into, so the caret steps over it.
    for (let j = i + dir; j >= 0 && j < blocks.length; j += dir) if (isTextBlock(blocks[j]) && pictureOfItem(blocks[j]) === null) return j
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
        ws={ws}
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
 * A smart list, which has no contents of its own — it has a rule, and these are what match it now,
 * gathered from **every added workspace** (`resolveSmartList`), as the phone's one Today is.
 *
 * Every row acts where it lives: ticking one, opening it, scheduling it, labelling it or starting a
 * focus on it writes to the page the task actually sits on, in that task's own workspace — not to
 * this page, and not to the workspace this list's file is in. Its chips and tags are its own
 * workspace's, and when the workspace tells rows apart, its list wears that workspace's hue.
 *
 * A ticked task stops matching a "not done" rule at once; it is held where it was, struck, for the
 * same linger a list gives it, then leaves — rather than vanishing from under the pointer that
 * ticked it.
 */
function SmartListBody({ ws, page, across, me }: {
  ws: Workspace
  page: LoadedPage
  across: Across
  me: string | undefined
}) {
  const now = new Date()
  const { sources } = across
  const { candidates, completed, unsupported, ruleFound, absent } = resolveSmartList(ws, page.id, now, sources)
  const rule = ws.smartLists.get(page.id)?.filter ?? null
  const context = viewContext(rule, { now, me })
  // The phone's gate: more than one workspace open, and the rule not fencing every row into one.
  const varies = workspaceVaries(rule, sources.length)
  const wsIn = (key: string): Workspace | null => sources.find((s) => s.key === key)?.ws ?? null
  const spaceOf = (c: Candidate) => c.place?.key ?? across.sources[0]?.key ?? ''
  const rowKey = (space: string, id: string) => `${space}\u0000${id}`

  /** Rows ticked here, by workspace and task id, with where they stood. */
  const [held, setHeld] = useState<Map<string, { space: string; pageId: string; at: number; leaving: boolean }>>(new Map())
  const order = useRef<string[]>([])
  useLayoutEffect(() => { order.current = shown.map((c) => rowKey(spaceOf(c), c.task.id)) })

  const rows: Candidate[] = candidates.map((c) => ({ ...c }))
  for (const [key, h] of held) {
    if (rows.some((r) => rowKey(spaceOf(r), r.task.id) === key)) continue
    const id = key.slice(h.space.length + 1)
    const home = wsIn(h.space)?.pages.get(h.pageId)
    const task = home?.doc.blocks.find((b): b is TaskBlock => b.kind === 'task' && b.id === id)
    if (task) rows.splice(Math.min(h.at, rows.length), 0, { task, pageId: h.pageId, ordinal: -1, place: { key: h.space, slug: h.space } })
  }
  const isHeld = (c: Candidate) => held.has(rowKey(spaceOf(c), c.task.id))
  // Open first, then what is finished, folded under DONE as a list folds it (`SmartListScreen`): a
  // row ticked here is held where it was for the linger, then goes down.
  const shown = rows.filter((r) => r.task.status !== 'done' || isHeld(r))
  const finished = [
    ...rows.filter((r) => r.task.status === 'done' && !isHeld(r)),
    ...completed.filter((c) => !isHeld(c) && !rows.some((r) => spaceOf(r) === spaceOf(c) && r.task.id === c.task.id)),
  ]
  const [doneOpen, setDoneOpen] = useState(false)

  // "You" is said only where others could have had the task: asked of each row's own workspace.
  const sharedIn = new Map<string, string>()
  const readingFor = (key: string): Reading => {
    if (!sharedIn.has(key)) {
      const w = wsIn(key)
      sharedIn.set(key, w && isShared(w, me, across.info(key).owner) ? key : '')
    }
    return { me, workspaceId: sharedIn.get(key)! }
  }

  const tick = (task: TaskBlock, space: string, pageId: string) => {
    const to = task.status === 'done' ? 'open' : 'done'
    const write = toggleWhereItLives(across.live, space, pageId, task, to, new Date(), deviceId())
    if (!write) return
    void write.catch(() => {})
    const key = rowKey(space, task.id)
    if (to === 'done') {
      const at = order.current.indexOf(key)
      setHeld((h) => new Map(h).set(key, { space, pageId, at: at < 0 ? 0 : at, leaving: false }))
      const away = reducedMotion() ? 0 : LEAVE_MS
      window.setTimeout(() => setHeld((h) => {
        const e = h.get(key); if (!e) return h
        return new Map(h).set(key, { ...e, leaving: true })
      }), LINGER_MS)
      window.setTimeout(() => setHeld((h) => { const n = new Map(h); n.delete(key); return n }), LINGER_MS + away)
    } else {
      setHeld((h) => { const n = new Map(h); n.delete(key); return n })
    }
  }

  const sched = useSchedule()
  const row = (c: Candidate, i: number) => {
    const { task, pageId } = c
    const space = spaceOf(c)
    const home = wsIn(space) ?? ws
    const info = across.info(space)
    const meta = metaOf(home, task, pageId, readingFor(space), context, varies ? info : undefined)
    return (
      <TaskRow
        key={rowKey(space, task.id || String(i))}
        taskId={task.id}
        rowProps={{
          ...scheduleRowHandlers(sched, { pageId, index: home.pages.get(pageId)?.doc.blocks.indexOf(task) ?? -1, taskId: task.id }),
          ...(held.get(rowKey(space, task.id))?.leaving ? { className: 'leaving' } : {}),
        }}
        status={task.status}
        priority={task.priority}
        toggleLabel={task.status === 'done' ? `Reopen ${task.title}` : `Complete ${task.title}`}
        onToggle={() => tick(task, space, pageId)}
        title={
          <span className={task.status === 'done' ? 'title struck' : 'title'}>
            {task.title ? <Inline text={task.title} emphasis={false} /> : <span className="untitled">Untitled</span>}
          </span>
        }
        meta={meta}
        opens={!!task.id}
        quietOpen={!opens(home, task)}
        onOpen={task.id ? () => across.open(space, task.id) : undefined}
      />
    )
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
      {absent.map((note) => <p key={note} className="warn banner">{note}</p>)}

      <div className="blocks">
        {shown.map(row)}
        {ruleFound && shown.length === 0 && finished.length === 0 && (
          <p className="prose">Nothing matches this rule right now.</p>
        )}
        {ruleFound && shown.length === 0 && finished.length > 0 && <p className="prose">All done here.</p>}
      </div>
      {finished.length > 0 && (
        <DoneSection count={finished.length} open={doneOpen} onToggle={() => setDoneOpen((o) => !o)}>
          {finished.map(row)}
        </DoneSection>
      )}
    </>
  )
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

/** Open tasks in a list; matches in a smart list, across [sources] when given (every workspace). */
export function countOf(ws: Workspace, p: LoadedPage, sources?: Source[]): number {
  if (p.doc.type === 'smart_list') {
    return resolveSmartList(ws, p.id, new Date(), sources).candidates.filter((c) => c.task.status !== 'done').length
  }
  return tasksOf(p).filter((t) => t.task.status !== 'done').length
}

function titleOf(b: unknown): string {
  return b && typeof b === 'object' && 'title' in b && typeof b.title === 'string' && b.title
    ? b.title
    : 'a task'
}
