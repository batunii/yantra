import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useWorkspaces } from './Workspaces'
import type { SpaceRef } from './Workspaces'
import { useRoute } from './route'
import { WorkspaceView, countOf, listOf } from './WorkspaceView'
import { CALENDAR_ROUTE, CalendarView } from './CalendarView'
import { STATS_ROUTE, StatsView } from './Stats'
import { ScheduleHost, calendarScheduleHooks } from './ScheduleHost'
import { useFocusHost } from './Focus'
import { reducedMotion } from './Bhupura'
import { PALETTE } from '../prefs'
import type { LoadedPage, Workspace } from '../workspace/workspace'
import { deviceId, tasksOf, withTaskStatus } from '../workspace/workspace'
import { ancestors, lineOf, linkName, nameOf, taskPageOf } from '../workspace/names'
import { sidebarShape, worldOf } from '../workspace/world'
import type { Entry, Placed, Section, Space } from '../workspace/world'
import { isShared, metaTaskOf } from '../workspace/rowFacts'
import { localDay, rowMetaParts } from '../format/rowMeta'
import type { TaskFacts } from '../focus/stats'
import type { PageDoc } from '../format/pageDoc'

/**
 * The laptop's frame: a sidebar shaped like the phone's Lists side — the calendar and Focus stats
 * (which span every workspace), the views, Pinned, then one section per workspace with its lists —
 * and whatever is open beside it.
 *
 * Which workspace a page belongs to is in the URL (`route.ts`). The open workspace is read first,
 * so the page paints as soon as it can; every other one is read after it, filling its section in.
 */
export function Shell({ me, onAdd }: { me?: string; onAdd?: () => void }) {
  const { spaces, live, version } = useWorkspaces()
  const { route, open, settle } = useRoute()
  const global = route.id === CALENDAR_ROUTE || route.id === STATS_ROUTE

  // A page's workspace: the one the hash names, or for an old `#<page>` hash the one holding it.
  const known = (key: string | null) => !!key && spaces.some((s) => s.key === key)
  const holder = (id: string) => spaces.find((s) => {
    const w = live(s.key)?.ws
    return !!w && (w.pages.has(id) || !!lineOf(w, id))
  })?.key
  const resolving = !global && !known(route.ws) && !!route.id
  const active = known(route.ws) ? route.ws! : spaces[0]?.key ?? null

  // The open workspace first; the rest once it is in (or has failed), so they never hold it up.
  useEffect(() => {
    const first = active ? live(active) : null
    const rest = () => spaces.forEach((s) => { void live(s.key)?.ensure() })
    if (first && !resolving) void first.ensure().finally(rest)
    else rest()
  }, [active, spaces, live, resolving])

  // An old-style hash, or a workspace no longer added: settle on the workspace that holds the page,
  // or the first one once every workspace has been read and none does.
  useEffect(() => {
    if (!resolving || !route.id) return
    const hit = holder(route.id)
    if (hit) { settle(hit, route.id); return }
    const settled = spaces.every((s) => { const l = live(s.key); return !!l && !l.loading && (!!l.ws || !!l.error) })
    if (settled && spaces[0]) settle(spaces[0].key, route.id)
  }, [resolving, route.id, version]) // eslint-disable-line react-hooks/exhaustive-deps

  const read: Space[] = spaces.map((s) => {
    const w = live(s.key)?.ws ?? null
    return { key: s.key, name: s.name || w?.name || s.key.split('/').pop() || s.key, ...(s.color ? { color: s.color } : {}), ws: w }
  })
  // Remembered while no workspace changes, so the calendar's caches hold between renders.
  const worldKey = useRef({}).current
  const world = worldOf(read, worldKey)
  const spaceOf = useCallback((id: string): string | null =>
    world.owner.get(id) ?? (lineOf(world, id) ? world.owner.get(lineOf(world, id)!.page.id) ?? null : null), [world])

  /** Opens [id] in [key]: a task with no page yet opens as one, a line-only id opens its page. */
  const goIn = useCallback((key: string, id: string) => {
    const l = live(key)
    const w = l?.ws
    if (!l || !w || w.pages.has(id)) { open(key, id); return }
    const fresh = taskPageOf(w, id)
    if (fresh) { l.apply(fresh); open(key, id); return }
    const line = lineOf(w, id)
    open(key, line ? line.page.id : id)
  }, [live, open])

  // The focus timer names any workspace's task and opens it, whichever is on screen.
  const focus = useFocusHost()
  useEffect(() => {
    if (!focus) return
    for (const s of read) {
      const w = s.ws
      if (w) focus.setNamer(s.key, (id) => linkName(w, id))
    }
    focus.setSpaceOf(spaceOf)
    focus.setGoTo(goIn)
  }) // every render: cheap, and the namers must follow every edit

  const saving = spaces.reduce((n, s) => n + (live(s.key)?.saving ?? 0), 0)
  const current = active ? live(active) : null
  const currentRef = spaces.find((s) => s.key === active)

  return (
    <div className="workspace">
      <Sidebar
        read={read}
        route={route}
        saving={saving}
        onOpen={(key, id) => open(key, id)}
        onGlobal={(id) => open(null, id)}
        onAdd={onAdd}
        errors={new Map(spaces.map((s) => [s.key, live(s.key)?.error ?? null]))}
      />
      {route.id === STATS_ROUTE ? (
        <Stats me={me} spaces={spaces} />
      ) : route.id === CALENDAR_ROUTE ? (
        <GlobalCalendar me={me} spaces={spaces} world={world} onOpen={(id) => { const k = spaceOf(id); if (k) goIn(k, id) }} />
      ) : resolving || !current ? (
        <main className="empty"><p className="mono">Reading…</p></main>
      ) : (
        <WorkspaceView key={current.key} live={current} me={me} owner={currentRef?.owner} />
      )}
    </div>
  )
}

// ---- the sidebar ----

const COLLAPSED_KEY = 'yantra.collapsed'

/** Which groups are folded: this screen's business, not the work's, so kept on this laptop only. */
function useCollapsed(): [Set<string>, (id: string) => void] {
  const [set, setSet] = useState<Set<string>>(() => {
    try { return new Set(JSON.parse(localStorage.getItem(COLLAPSED_KEY) ?? '[]') as string[]) } catch { return new Set() }
  })
  const toggle = (id: string) => setSet((s) => {
    const n = new Set(s)
    if (n.has(id)) n.delete(id); else n.add(id)
    try { localStorage.setItem(COLLAPSED_KEY, JSON.stringify([...n])) } catch { /* private mode */ }
    return n
  })
  return [set, toggle]
}

function Sidebar({ read, route, saving, onOpen, onGlobal, onAdd, errors }: {
  read: Space[]
  route: { ws: string | null; id: string | null }
  saving: number
  onOpen: (key: string, id: string) => void
  onGlobal: (id: string) => void
  onAdd?: () => void
  errors: Map<string, string | null>
}) {
  const shape = sidebarShape(read)
  const [collapsed, toggle] = useCollapsed()
  const dark = useDark()

  // The open page and every page above it, so a list stays lit while you are inside it.
  const lit = useMemo(() => {
    const out = new Set<string>()
    const w = read.find((s) => s.key === route.ws)?.ws
    const page = w && route.id ? w.pages.get(route.id) : undefined
    if (w && page) { out.add(page.id); ancestors(w, page).forEach((p) => out.add(p.id)) }
    return out
  }, [read, route.ws, route.id])
  const on = (key: string, id: string) => route.ws === key && lit.has(id)
  const wsOf = (key: string) => read.find((s) => s.key === key)?.ws ?? null

  const row = (key: string, page: LoadedPage, kind: 'view' | 'list') => {
    const w = wsOf(key)!
    return (
      <a
        key={key + ':' + page.id}
        href={'#' + encodeURIComponent(key) + '/' + encodeURIComponent(page.id)}
        className={['list', kind === 'view' ? 'view-row' : 'list-row', on(key, page.id) ? 'on' : ''].filter(Boolean).join(' ')}
        onClick={(e) => { e.preventDefault(); onOpen(key, page.id) }}
      >
        {kind === 'view' ? <ViewMark page={page} dark={dark} /> : <ListGlyph page={page} dark={dark} />}
        <span className="list-title">{listName(w, page)}</span>
        <span className="list-count">{kind === 'view' ? viewCount(w, page, read) : listSubtitle(w, page, read)}</span>
      </a>
    )
  }
  const placed = (p: Placed, kind: 'view' | 'list') => row(p.space, p.page, kind)

  return (
    <nav className="lists" aria-label="Lists">
      <div className="lists-top">
        <GlobalLink id={CALENDAR_ROUTE} on={route.id === CALENDAR_ROUTE} onOpen={onGlobal} mark={<CalendarMark />}>Calendar</GlobalLink>
        <GlobalLink id={STATS_ROUTE} on={route.id === STATS_ROUTE} onOpen={onGlobal} mark={<StatsMark />}>Focus stats</GlobalLink>
        {saving > 0 && <span className="saving" aria-live="polite">Saving…</span>}
      </div>

      {shape.views.length > 0 && <div className="side-views">{shape.views.map((v) => placed(v, 'view'))}</div>}

      {shape.pinned.length > 0 && (
        <>
          <SectionHead name="Pinned" />
          {shape.pinned.map((p) => placed(p, 'list'))}
        </>
      )}

      {shape.sections.map((s) => (
        <SectionBlock
          key={s.space}
          section={s}
          dark={dark}
          error={errors.get(s.space) ?? null}
          collapsed={collapsed}
          onToggle={toggle}
          row={(page) => row(s.space, page, 'list')}
        />
      ))}

      {onAdd && (
        <button className="side-add" onClick={onAdd}>
          <span className="side-add-mark" aria-hidden>+</span>Add a workspace
        </button>
      )}
    </nav>
  )
}

function SectionBlock({ section, dark, error, collapsed, onToggle, row }: {
  section: Section
  dark: boolean
  error: string | null
  collapsed: Set<string>
  onToggle: (id: string) => void
  row: (page: LoadedPage) => React.ReactNode
}) {
  const swatch = section.color ? PALETTE[section.color] : undefined
  const ink = swatch ? (dark ? swatch.dark : swatch.light) : undefined
  const entries = section.entries
  // A workspace with nothing of its own to list says nothing (the phone skips the section too).
  if (entries && entries.length === 0) return null
  return (
    <section className="side-section" aria-label={section.name}>
      <SectionHead name={section.name} ink={ink} />
      {entries === null ? (
        <p className="side-note">{error ? 'Could not read this workspace' : 'Reading…'}</p>
      ) : entries.map((e: Entry) => e.kind === 'list' ? row(e.page) : (
        <div key={e.page.id} className="side-group">
          <button
            className="group-banner"
            aria-expanded={!collapsed.has(e.page.id)}
            onClick={() => onToggle(e.page.id)}
          >
            <svg width="12" height="12" viewBox="0 0 16 16" aria-hidden focusable="false" className={collapsed.has(e.page.id) ? 'folded' : ''}>
              <path d="M4 6 L8 10 L12 6" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
            </svg>
            <span className="group-title">{e.page.doc.title?.trim() || 'Untitled group'}</span>
            <span className="group-count">{e.kids.length}</span>
          </button>
          {!collapsed.has(e.page.id) && e.kids.map((k) => row(k))}
        </div>
      ))}
    </section>
  )
}

/** A section's heading: tracked caps, in the workspace's hue beside its dot (`SectionHeader`). */
function SectionHead({ name, ink }: { name: string; ink?: string }) {
  return (
    <div className="side-head" style={ink ? { color: ink } : undefined}>
      {ink && <span className="ws-dot" style={{ background: ink }} aria-hidden />}
      {name}
    </div>
  )
}

function GlobalLink({ id, on, onOpen, mark, children }: { id: string; on: boolean; onOpen: (id: string) => void; mark: React.ReactNode; children: React.ReactNode }) {
  return (
    <a href={'#' + id} className={on ? 'list cal-link on' : 'list cal-link'} onClick={(e) => { e.preventDefault(); onOpen(id) }}>
      <span className="list-title">{mark}{children}</span>
    </a>
  )
}

/**
 * A list's name. A list moved into a group gets a line on the group's page, and a line moved there
 * from nowhere has no words of its own (`reparent` writes `TaskRef(title = "")`), so the list's
 * own title still names it then.
 */
function listName(ws: Workspace, page: LoadedPage): string {
  const n = nameOf(ws, page)
  return n === 'Untitled' && page.doc.title?.trim() ? page.doc.title.trim() : n
}

/**
 * A view's number: what is open in it, nothing when nothing is (`ViewRow`) — counted across every
 * workspace read so far, as the view itself gathers; one still being read adds to it when it lands.
 */
function viewCount(ws: Workspace, page: LoadedPage, read: Space[]): string {
  const n = countOf(ws, page, read)
  return n > 0 ? String(n) : ''
}

/** A list's word at its edge (`HomeRow`'s subtitle): open count, "done", or nothing for an empty one. */
function listSubtitle(ws: Workspace, page: LoadedPage, read: Space[]): string {
  if (page.doc.type === 'smart_list') return viewCount(ws, page, read)
  const tasks = tasksOf(page)
  if (tasks.length === 0) return ''
  const open = tasks.filter((t) => t.task.status !== 'done').length
  return open === 0 ? 'done' : String(open)
}

function colourOf(page: LoadedPage, dark: boolean): string | undefined {
  const name = page.doc.unknownKeys.color
  const sw = name ? PALETTE[Object.keys(PALETTE).find((k) => k.toLowerCase() === name.trim().toLowerCase()) ?? ''] : undefined
  return sw ? (dark ? sw.dark : sw.light) : undefined
}

/** A list's mark: a rounded square in its colour, or in quiet ink when it has none (`ListGlyph`). */
function ListGlyph({ page, dark }: { page: LoadedPage; dark: boolean }) {
  const ink = colourOf(page, dark)
  return (
    <svg className="list-glyph" width="16" height="16" viewBox="0 0 16 16" aria-hidden focusable="false" style={ink ? { color: ink } : undefined}>
      <rect x="2" y="2" width="12" height="12" rx="3.5" fill="currentColor" opacity={ink ? 0.22 : 0.12} />
      <rect x="2.6" y="2.6" width="10.8" height="10.8" rx="3" fill="none" stroke="currentColor" strokeWidth="1.2" opacity={ink ? 1 : 0.5} />
    </svg>
  )
}

/** A view's mark: Inbox a list, Today the calendar, any other a smart list (`ViewRow`). */
function ViewMark({ page, dark }: { page: LoadedPage; dark: boolean }) {
  const ink = colourOf(page, dark)
  const style = ink ? { color: ink } : undefined
  if (page.doc.systemKey === 'today') return <span className="view-mark" style={style}><CalendarMark /></span>
  if (page.doc.systemKey === 'inbox') {
    return (
      <span className="view-mark" style={style}>
        <svg className="cal-link-mark" width="15" height="15" viewBox="0 0 12 12" aria-hidden focusable="false">
          <path d="M2 3 H10 M2 6 H10 M2 9 H7" stroke="currentColor" strokeWidth="1.3" strokeLinecap="round" />
        </svg>
      </span>
    )
  }
  return (
    <span className="view-mark" style={style}>
      <svg className="cal-link-mark" width="15" height="15" viewBox="0 0 12 12" aria-hidden focusable="false">
        <path d="M6 1.2 L7.1 4.9 L10.8 6 L7.1 7.1 L6 10.8 L4.9 7.1 L1.2 6 L4.9 4.9 Z" fill="none" stroke="currentColor" strokeWidth="1.1" strokeLinejoin="round" />
      </svg>
    </span>
  )
}

function useDark(): boolean {
  const theme = document.documentElement.dataset.theme
  if (theme === 'LIGHT') return false
  if (theme === 'DARK' || theme === 'OLED') return true
  return !matchMedia('(prefers-color-scheme: light)').matches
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

// ---- the global screens ----

/**
 * The calendar over every workspace at once, as on the phone. Each block is drawn from the
 * workspace it lives in and each write goes back there: a block moved, stretched or removed edits
 * its own line; a task dropped from the tray gets its sitting on its own list (`createSitting`), or
 * its own workspace's Inbox. With more than one workspace, a block's spine is its workspace's hue.
 */
function GlobalCalendar({ me, spaces, world, onOpen }: {
  me?: string
  spaces: SpaceRef[]
  world: ReturnType<typeof worldOf>
  onOpen: (id: string) => void
}) {
  const { live } = useWorkspaces()
  const liveOf = useCallback((pageId: string) => {
    const key = world.owner.get(pageId)
    return key ? live(key) : null
  }, [world, live])
  const worldRef = useRef(world)
  worldRef.current = world

  const apply = useCallback((pageId: string, change: (doc: PageDoc) => PageDoc, message: string) =>
    liveOf(pageId)?.edit(pageId, change, message) ?? Promise.resolve(), [liveOf])
  const hooks = useMemo(() => calendarScheduleHooks(
    (pageId, change, message) => {
      const key = worldRef.current.owner.get(pageId)
      return (key ? live(key)?.edit(pageId, change, message) : undefined) ?? Promise.resolve()
    },
    (pageId) => { const key = worldRef.current.owner.get(pageId); return key ? live(key)?.ws ?? null : null },
    (paths, message, pageId) => {
      const key = worldRef.current.owner.get(pageId)
      return (key ? live(key)?.dropFiles(paths, message) : undefined) ?? Promise.resolve()
    },
  ), [live])

  const workspaceId = useCallback((pageId: string) => {
    const key = world.owner.get(pageId)
    const s = spaces.find((x) => x.key === key)
    const w = key ? live(key)?.ws : null
    return s && w && isShared(w, me, s.owner) ? s.key : ''
  }, [world, spaces, live, me])

  if (!spaces.some((s) => live(s.key)?.ws)) return <main className="empty"><p className="mono">Reading…</p></main>
  return (
    <ScheduleHost ws={world} apply={apply}>
      <main className="cal-main">
        <CalendarView
          ws={world}
          me={me}
          workspaceId={workspaceId}
          onOpenPage={onOpen}
          onToggle={(ref, to) => {
            const b = world.pages.get(ref.pageId)?.doc.blocks[ref.index]
            const title = (b?.kind === 'task' && b.title) || 'a task'
            void apply(ref.pageId, (d) => withTaskStatus(d, ref.index, to, new Date(), deviceId()), `${to === 'done' ? 'Complete' : 'Reopen'} ${title}`).catch(() => {})
          }}
          hooks={hooks}
        />
      </main>
    </ScheduleHost>
  )
}

/** Focus stats: the log of every workspace, its tasks named from the same reads as the sidebar's. */
function Stats({ me, spaces }: { me?: string; spaces: SpaceRef[] }) {
  const { live, version } = useWorkspaces()
  useEffect(() => { document.title = 'Focus stats · Yantra' }, [])
  const loaded = (key: string): Workspace | null => live(key)?.ws ?? null

  const facts = useCallback((key: string, id: string): TaskFacts | null => {
    const w = loaded(key)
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
  }, [version]) // eslint-disable-line react-hooks/exhaustive-deps
  // A focused task's line read as history: where it lives and its tags (RowMetaContext.history).
  const metaFor = useCallback((key: string, id: string) => {
    const w = loaded(key)
    if (!w) return null
    const line = lineOf(w, id)
    if (!line) return null
    const list = listOf(w, line.page.id)
    const owner = spaces.find((s) => s.key === key)?.owner
    return rowMetaParts(metaTaskOf(line.task, {
      list: list ? nameOf(w, list) : undefined,
      listColour: list?.doc.unknownKeys.color,
      workspaceId: isShared(w, me, owner) ? key : '',
    }, w.labels), { today: localDay(new Date()), history: true })
  }, [version, me, spaces]) // eslint-disable-line react-hooks/exhaustive-deps

  return (
    <main className="page stats-page">
      <div className={reducedMotion() ? 'page-body' : 'page-body page-in'}>
        <StatsView facts={facts} metaFor={metaFor} />
      </div>
    </main>
  )
}
