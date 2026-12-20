import type { Backend } from '../backend'
import { GitHubError } from '../github/client'
import type { PageDoc } from '../format/pageDoc'
import { decode } from '../format/pageCodec'
import { mergePage } from '../sync/merge'
import { loadWorkspace, pageText } from './workspace'
import type { LoadedPage, Workspace } from './workspace'

/**
 * One workspace as the tab holds it: read once, edited on screen at once, written behind.
 *
 * It used to live inside the page view, which meant only the workspace on screen existed at all —
 * the sidebar could not list another's lists, and the calendar could not draw or move another's
 * blocks. Every added workspace has one of these now, kept by the host (`ui/Workspaces.tsx`), and
 * whatever is on screen — a page, the sidebar, the calendar, Focus stats — reads and writes through
 * it. One read per workspace, however many screens want it.
 *
 * Not React: a plain object with a subscription, so the write queue can be tested without a DOM.
 */
export class LiveWorkspace {
  ws: Workspace | null = null
  error: string | null = null
  /** Writes out, for the "Saving…" note. */
  saving = 0
  /** Bumped on every change, so a subscriber can tell. */
  version = 0

  /** The page as the backend last confirmed it, by path — what a failed write goes back to. */
  private confirmed = new Map<string, { sha: string; doc: PageDoc }>()
  private inflight = new Set<string>()
  private messages = new Map<string, string[]>()
  private waiters = new Map<string, Array<{ ok: () => void; fail: (e: unknown) => void }>>()
  private listeners = new Set<() => void>()
  private reading: Promise<void> | null = null

  constructor(readonly key: string, readonly backend: Backend) {}

  subscribe = (fn: () => void) => {
    this.listeners.add(fn)
    return () => { this.listeners.delete(fn) }
  }

  private changed() {
    this.version++
    this.listeners.forEach((l) => l())
  }

  /** Whether a read is out now. */
  get loading(): boolean { return this.reading !== null }

  /** Reads the workspace if nothing has yet; the same promise for everyone who asks meanwhile. */
  ensure(): Promise<void> {
    if (this.ws) return Promise.resolve()
    return this.reading ?? this.load()
  }

  /** Reads the workspace afresh. Whatever was on screen is replaced; an error is said, not thrown. */
  load(): Promise<void> {
    if (this.reading) return this.reading
    const run = (async () => {
      this.error = null
      try {
        const t0 = performance.now()
        const w = await loadWorkspace(this.backend.source)
        console.info(`[yantra] ${this.key} read in ${Math.round(performance.now() - t0)} ms (${w.byPath.size} pages)`)
        this.confirmed.clear()
        this.ws = w
      } catch (e) {
        this.error = e instanceof Error ? e.message : String(e)
      } finally {
        this.reading = null
        this.changed()
      }
    })()
    this.reading = run
    this.changed()
    return run
  }

  /** Puts [page] on screen as it is, without writing anything. */
  apply = (page: LoadedPage) => {
    if (!this.ws) return
    this.ws = patch(this.ws, page)
    this.changed()
  }

  /** Every edit goes through here: it changes the page on screen now, and the file soon after. */
  edit = (pageId: string, change: (doc: PageDoc) => PageDoc, message: string): Promise<void> => {
    const page = this.ws?.pages.get(pageId)
    if (!page) return Promise.resolve()
    const next = change(page.doc)
    if (next === page.doc) return Promise.resolve()
    if (!this.confirmed.has(page.path)) this.confirmed.set(page.path, { sha: page.sha, doc: page.doc })
    this.messages.set(pageId, [...(this.messages.get(pageId) ?? []), message])
    this.apply({ ...page, doc: next })
    const done = new Promise<void>((ok, fail) => {
      this.waiters.set(pageId, [...(this.waiters.get(pageId) ?? []), { ok, fail }])
    })
    void this.flush(pageId)
    return done
  }

  /**
   * Writes a page's local state to the backend, one write at a time per page.
   *
   * Edits land on screen at once and queue here, so ticking three tasks in a row — or typing a
   * line, pressing Enter and typing the next — never waits on the network and never drops an edit
   * because a write was already in flight (which the old one-write-at-a-time guard did, silently).
   * Whatever piled up while a write was out goes in the next one.
   */
  private async flush(pageId: string): Promise<void> {
    if (this.inflight.has(pageId)) return
    this.inflight.add(pageId)
    this.saving++
    this.changed()
    let failed: unknown = null
    try {
      for (;;) {
        const page = this.ws?.pages.get(pageId)
        if (!page) break
        const base = this.confirmed.get(page.path)
        const text = pageText(page.doc)
        if (!base || text === pageText(base.doc)) break
        const said = this.messages.get(pageId) ?? []
        this.messages.delete(pageId)
        const message = [...new Set(said)].join('; ').slice(0, 120) || 'Edit'
        const { sha, merged } = await this.backend.write({ path: page.path, sha: page.sha, text, message })
        const now = this.ws?.pages.get(pageId) ?? page
        if (merged !== undefined) {
          // Merged with an edit made elsewhere. Anything typed while the write was out is merged
          // onto that too, rather than written over it.
          const nowText = pageText(now.doc)
          const result = nowText === text ? merged : (mergePage(text, nowText, merged) ?? merged)
          this.confirmed.set(page.path, { sha, doc: decode(merged) })
          this.apply({ ...now, sha, doc: decode(result) })
        } else {
          this.confirmed.set(page.path, { sha, doc: decode(text) })
          this.apply({ ...now, sha })
        }
      }
      this.error = null
    } catch (e) {
      failed = e
      const page = this.ws?.pages.get(pageId)
      const base = page && this.confirmed.get(page.path)
      // The one outcome worse than not writing is a screen claiming something the file does not say.
      if (page && base) this.apply({ ...page, doc: base.doc, sha: base.sha })
      this.messages.delete(pageId)
      const conflict = e instanceof GitHubError && e.status === 409
      this.error = conflict
        ? 'That page changed on GitHub since it loaded — reloading rather than overwriting.'
        : e instanceof Error ? e.message : String(e)
      if (conflict) void this.load()
    } finally {
      this.inflight.delete(pageId)
      this.saving--
      this.changed()
    }
    const page = this.ws?.pages.get(pageId)
    const base = page && this.confirmed.get(page.path)
    const pending = !failed && page && base && pageText(page.doc) !== pageText(base.doc)
    if (pending) { void this.flush(pageId); return }
    const ws_ = this.waiters.get(pageId) ?? []
    this.waiters.delete(pageId)
    ws_.forEach((w) => (failed ? w.fail(failed) : w.ok()))
  }

  /**
   * Removes whole files — what a deleted event owned (`filesOwnedBy`) — one at a time, each gone
   * from the screen once it is gone from the branch. A failure stops there and says so; what was
   * not removed is still listed, so a reload shows the truth.
   */
  dropFiles = async (paths: string[], message: string): Promise<void> => {
    this.saving++
    this.changed()
    try {
      for (const path of paths) {
        const w = this.ws
        const sha = w?.byPath.get(path)?.sha || w?.files?.get(path)
        await this.backend.remove({ path, sha: sha || undefined, message })
        this.confirmed.delete(path)
        if (this.ws) { this.ws = without(this.ws, path); this.changed() }
      }
    } catch (e) {
      this.error = e instanceof Error ? e.message : String(e)
    } finally {
      this.saving--
      this.changed()
    }
  }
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
