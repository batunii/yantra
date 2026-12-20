import { decode, encode, parseBlock } from '../format/pageCodec'
import type { Block, PageDoc, TaskStatus } from '../format/pageDoc'
import { completedVariant, parseSmartList } from '../filter/filter'
import type { SmartListDef } from '../filter/filter'
import { clockFor, evaluate, sortMatches } from '../filter/evaluate'
import type { Candidate } from '../filter/evaluate'
import type { Filter } from '../filter/filter'

/**
 * A workspace as this client holds it: every page file, indexed by the id in its frontmatter.
 *
 * The shape of a list is not stored on the list's children — it *is* the parent page's block order.
 * A task line carries the title, the status and the tokens; the child page of the same id carries
 * that task's own body and its own children. So ticking a task is a single-file edit to the parent,
 * and opening a task as a page is a lookup by the id on the line.
 */

export interface LoadedPage {
  id: string
  path: string
  /** The blob sha this was read at — the precondition for writing it back. */
  sha: string
  doc: PageDoc
}

export interface Workspace {
  name: string
  pages: Map<string, LoadedPage>
  byPath: Map<string, LoadedPage>
  /** Smart-list rules, by the id of the page that presents them. */
  smartLists: Map<string, SmartListDef>
  /**
   * Label colours from `.yantra/meta/labels.json`, by lower-cased name, as stored ARGB values. A
   * tag the registry does not name falls back to the palette's seed for its name, as on the phone.
   */
  labels?: Map<string, number>
  /**
   * Every file on the branch, path → blob sha, as listed at load. Lets a page find its sketches
   * (`pages/<id>.ink`) and fetch them lazily, only once the page is opened.
   */
  files?: Map<string, string>
  /** Where the files came from, for those lazy reads. */
  source?: PageSource
}

/** Where page bytes come from. Abstract so the loader can be tested without a network. */
export interface PageSource {
  list(): Promise<Array<{ path: string; sha: string }>>
  read(path: string, sha: string): Promise<string>
  /** A file's raw bytes, for binary files. Optional: a source without it shows no sketches. */
  readBytes?(path: string, sha: string): Promise<Uint8Array>
}

const PAGE_RE = /^pages\/[^/]+\.md$/
const SMART_RE = /^\.yantra\/meta\/smartlists\/[^/]+\.json$/
const MANIFEST = '.yantra/manifest.json'
const LABELS = '.yantra/meta/labels.json'

export async function loadWorkspace(source: PageSource): Promise<Workspace> {
  const entries = await source.list()

  // Everything is read in one wave after the tree: the manifest, every page, every rule and the
  // label registry. Read one after another they were four round trips where one does; each step
  // here waited on the one before for nothing it needed.
  const manifest = entries.find((e) => e.path === MANIFEST)
  const labelsEntry = entries.find((e) => e.path === LABELS)
  const pageFiles = entries.filter((e) => PAGE_RE.test(e.path))
  const smartFiles = entries.filter((e) => SMART_RE.test(e.path))
  const soft = (e: { path: string; sha: string } | undefined) =>
    e ? source.read(e.path, e.sha).catch(() => null) : Promise.resolve(null)
  const [manifestText, labelsText, texts, smartTexts] = await Promise.all([
    soft(manifest),
    soft(labelsEntry),
    Promise.all(pageFiles.map((e) => source.read(e.path, e.sha))),
    Promise.all(smartFiles.map((e) => source.read(e.path, e.sha))),
  ])

  let name = 'Workspace'
  if (manifestText !== null) {
    try {
      const j = JSON.parse(manifestText)
      if (typeof j.name === 'string' && j.name) name = j.name
    } catch {
      // A manifest we cannot read costs the workspace its name and nothing else. Refusing to open
      // the whole thing over one unparseable metadata file would be the wrong trade.
    }
  }

  const pages = new Map<string, LoadedPage>()
  const byPath = new Map<string, LoadedPage>()
  pageFiles.forEach((e, i) => {
    const doc = decode(texts[i]!)
    // A page whose frontmatter has no id cannot be referenced by anything and cannot be written
    // back safely; it is kept addressable by path so it is at least visible rather than vanished.
    const loaded: LoadedPage = { id: doc.id, path: e.path, sha: e.sha, doc }
    if (doc.id) pages.set(doc.id, loaded)
    byPath.set(e.path, loaded)
  })

  // A rule that will not parse is dropped with its list left empty rather than taking the whole
  // workspace down — but it is the caller's job to notice, which is what `unsupported` is for on
  // the resolve side.
  const smartLists = new Map<string, SmartListDef>()
  smartTexts.forEach((text) => {
    try {
      const def = parseSmartList(text)
      smartLists.set(def.nodeId, def)
    } catch {
      /* see above */
    }
  })

  // Colours only: a registry we cannot read costs the tags their chosen colour, never the workspace.
  const labels = new Map<string, number>()
  if (labelsText !== null) {
    try {
      const defs = JSON.parse(labelsText) as unknown
      if (Array.isArray(defs)) {
        for (const d of defs as Array<Record<string, unknown>>) {
          if (typeof d.name === 'string' && typeof d.color === 'number') labels.set(d.name.trim().toLowerCase(), d.color)
        }
      }
    } catch { /* see above */ }
  }

  const files = new Map(entries.map((e) => [e.path, e.sha]))
  return { name, pages, byPath, smartLists, labels, files, source }
}

/**
 * Every task line in the workspace, in a stable order.
 *
 * Stable matters: `created` has no field in the file format, so a smart list sorted by it falls
 * back to this order — and an order that shuffled between loads would reorder someone's Today for
 * no reason. Pages are walked by path, blocks in the order they appear.
 */
export function allTasks(ws: Workspace): Candidate[] {
  const out: Candidate[] = []
  let ordinal = 0
  for (const path of [...ws.byPath.keys()].sort()) {
    const page = ws.byPath.get(path)!
    for (const b of page.doc.blocks) {
      if (b.kind === 'task') out.push({ task: b, pageId: page.id, ordinal: ordinal++ })
    }
  }
  return out
}

export interface Resolved {
  candidates: Candidate[]
  /**
   * What is finished of it, when the rule leaves finished tasks out (`queryCompleted`): the rule
   * with its done clause flipped. Empty when the rule has none — finished tasks are then among
   * [candidates] already.
   */
  completed: Candidate[]
  /** Clause kinds this client could not evaluate. Non-empty means the list is not the whole answer. */
  unsupported: string[]
  /** False when the page is a smart list whose rule is missing or would not parse. */
  ruleFound: boolean
  /**
   * Sentences about workspaces the rule names that are not added here (`absenceNotes`). Empty when
   * every one it names is — including one still being read, which is coming, not missing.
   */
  absent: string[]
}

/** One added workspace, as a smart list gathers from it: null while it is still being read. */
export interface Source {
  /** This laptop's key for it — `owner/name` for GitHub, which is also its portable slug. */
  key: string
  ws: Workspace | null
}

/**
 * What a smart list currently contains. Computed, never stored — that is the whole idea.
 *
 * **Across every added workspace**, as on the phone, where one database holds every repository and
 * a view's query is never fenced to the one its file lives in (`SmartListRepository.query`,
 * `workspaceId = null`): one Today, not one per repo. A rule that wants one repository says so with
 * `in_workspace`. Without [sources], [ws] alone; a workspace still being read gives nothing yet.
 *
 * Each candidate carries its `place`, so whoever draws it can act in the workspace it came from.
 */
export function resolveSmartList(ws: Workspace, nodeId: string, now: Date, sources?: Source[]): Resolved {
  const def = ws.smartLists.get(nodeId)
  if (!def) return { candidates: [], completed: [], unsupported: [], ruleFound: false, absent: [] }
  const clock = clockFor(now)
  const unsupported = new Set<string>()
  // Without sources nothing says which repository a line is from, so `in_workspace` is unanswered.
  const all = sources ? gather(sources) : allTasks(ws)
  const hits = all.filter((c) => {
    const r = evaluate(def.filter, c, clock)
    r.unsupported.forEach((u) => unsupported.add(u))
    return r.matched
  })
  const flipped = completedVariant(def.filter)
  const done = flipped ? all.filter((c) => evaluate(flipped, c, clock).matched) : []
  return {
    candidates: sortMatches(hits, def.sort, clock),
    // The phone asks the finished half with no sort of its own (`queryCompleted`): file order here.
    completed: sortMatches(done, [], clock),
    unsupported: [...unsupported],
    ruleFound: true,
    absent: sources ? absentWorkspaces(def.filter, sources) : [],
  }
}

/** Every task line of every read workspace, in registry order, each with where it came from. */
function gather(sources: Source[]): Candidate[] {
  const out: Candidate[] = []
  for (const s of sources) {
    if (!s.ws) continue
    const base = out.length
    for (const c of allTasks(s.ws)) out.push({ ...c, ordinal: base + c.ordinal, place: { key: s.key, slug: s.key } })
  }
  return out
}

/**
 * What to tell somebody whose view cannot see everything its rule names (`workspacesAbsent` and
 * `absenceNotes`, Filter.kt). A workspace known by its slug is simply not added here; one known only
 * by another device's id cannot be told apart from any other, so the fix is to choose it again.
 */
export function absentWorkspaces(filter: Filter, sources: Source[]): string[] {
  const keys = new Set(sources.map((s) => s.key.toLowerCase()))
  const named = new Map<string, string>()
  const ids = new Set<string>()
  const go = (f: Filter): void => {
    switch (f.kind) {
      case 'in_workspace': {
        const slug = f.slug?.trim()
        if (slug) { if (!keys.has(slug.toLowerCase())) named.set(slug.toLowerCase(), slug) }
        else if (!sources.some((s) => s.key === f.workspaceId)) ids.add(f.workspaceId)
        break
      }
      case 'all': case 'any': f.filters.forEach(go); break
      case 'not': go(f.filter); break
      default: break
    }
  }
  go(filter)
  const out: string[] = []
  const names = [...named.values()]
  if (names.length === 1) out.push(`${names[0]} isn't on this device — tasks from it aren't shown here.`)
  else if (names.length > 1) out.push(`${names.join(', ')} aren't on this device — tasks from them aren't shown here.`)
  if (ids.size === 1) {
    out.push("This view was made on another device and names a workspace by an id this laptop doesn't use. Pick the workspace again in the view's rules on the phone.")
  } else if (ids.size > 1) {
    out.push(`This view was made on another device and names ${ids.size} workspaces by ids this laptop doesn't use. Pick the workspaces again in the view's rules on the phone.`)
  }
  return out
}

/** The pages a workspace opens at: lists and smart lists that are nobody's child. */
export function topLevel(ws: Workspace): LoadedPage[] {
  const out = [...ws.pages.values()].filter(
    (p) => !p.doc.parent && (p.doc.type === 'list' || p.doc.type === 'smart_list'),
  )
  // Inbox first — it is where capture lands and the one list that is always there — then by title,
  // so the order does not shift with whatever the tree read happened to return.
  return out.sort((a, b) => {
    if (a.doc.systemKey === 'inbox') return -1
    if (b.doc.systemKey === 'inbox') return 1
    return (a.doc.title ?? '').localeCompare(b.doc.title ?? '')
  })
}

export type TaskBlock = Extract<Block, { kind: 'task' }>

/** The task lines on a page, with their index so an edit can address one. */
export function tasksOf(page: LoadedPage): Array<{ index: number; task: TaskBlock }> {
  const out: Array<{ index: number; task: TaskBlock }> = []
  page.doc.blocks.forEach((b, index) => {
    if (b.kind === 'task') out.push({ index, task: b })
  })
  return out
}

/**
 * A stable id for this browser, used only to break a timestamp tie.
 *
 * The conflict resolver compares `device` when two edits share a `modified_at`, and the comparison
 * has to be *asymmetric* — whichever side runs it must reach the same verdict. Two writers sharing
 * a device string tie, both conclude the other should win, and ping-pong the file between them. So
 * every browser gets its own.
 */
export function deviceId(): string {
  const KEY = 'yantra.device'
  try {
    const held = localStorage.getItem(KEY)
    if (held) return held
    const made = 'web-' + Math.random().toString(36).slice(2, 8)
    localStorage.setItem(KEY, made)
    return made
  } catch {
    // Private mode, or storage blocked. A per-session id still breaks ties correctly; it just does
    // not persist, which costs nothing since it is only ever compared to a *different* device.
    return 'web-ephemeral'
  }
}

/**
 * The edited page, ready to write.
 *
 * `raw` is dropped from the block being changed so the emitter re-renders it rather than writing
 * the line it was parsed from — the codec re-parses and checks, so this is belt and braces, but the
 * intent should be visible at the call site rather than inferred from a validation two files away.
 */
export function withTaskStatus(doc: PageDoc, index: number, status: TaskStatus, now: Date, device: string): PageDoc {
  const blocks = [...doc.blocks]
  const b = blocks[index]
  if (!b || b.kind !== 'task') throw new Error(`block ${index} is not a task`)

  const next: TaskBlock = { ...b, status, raw: undefined }
  // A finished task records the day it finished, and un-finishing clears it — a task must not claim
  // to have been completed on a day it was not.
  if (status === 'done') next.doneAt = localDay(now)
  else delete next.doneAt

  blocks[index] = next
  return { ...doc, blocks, modifiedAt: now.toISOString(), device }
}

/** `YYYY-MM-DD` in the viewer's own timezone, which is the day they would say it is. */
function localDay(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

export function pageText(doc: PageDoc): string {
  return encode(doc)
}

/**
 * A typed line, captured as a task.
 *
 * The tokens are not re-implemented here: the line is assembled and handed to the page codec's own
 * parser, so `Buy milk #shop !high` gets exactly the right-to-left scan a file on disk would get,
 * including the rule that keeps the hash in "Buy #2 pencils". One parser, one set of surprises.
 *
 * `raw` is dropped so the block renders canonically rather than keeping the line it was assembled
 * from. Both forms round-trip, but only one of them is the shape the Android app writes, and two
 * spellings of the same task is a diff waiting to happen.
 */
export function withNewTask(doc: PageDoc, typed: string, now: Date, device: string, id: string = crypto.randomUUID()): { doc: PageDoc; id: string } {
  // Parsed without the id: the id ends the token scan (as on Android), so tokens typed before an
  // appended `^id` would stay in the title.
  const parsed = parseBlock(`- [ ] ${typed.trim()}`)
  if (parsed.kind !== 'task') throw new Error('capture did not produce a task')
  const block: Block = { ...parsed, id, raw: undefined }
  return {
    doc: { ...doc, blocks: [...doc.blocks, block], modifiedAt: now.toISOString(), device },
    id,
  }
}

/**
 * Retitle one task.
 *
 * The new text goes back through the parser for the same reason capture does — someone editing a
 * title to add `#reading` on the end means it as a label, and the file would read it as one on the
 * next load whatever this function decided.
 */
export function withTaskTitle(doc: PageDoc, index: number, typed: string, now: Date, device: string): PageDoc {
  const blocks = [...doc.blocks]
  const b = blocks[index]
  if (!b || b.kind !== 'task') throw new Error(`block ${index} is not a task`)
  const parsed = parseBlock(`- [ ] ${typed.trim()}`)
  if (parsed.kind !== 'task') throw new Error('edit did not produce a task')
  // The field edits a title, so everything the typed text did not mention stays as it was — a
  // rename must not drop the task's due date or labels. Typed tokens add to or replace them.
  blocks[index] = {
    ...b,
    title: parsed.title,
    due: parsed.due ?? b.due,
    deadline: parsed.deadline ?? b.deadline,
    priority: parsed.priority ?? b.priority,
    assignee: parsed.assignee ?? b.assignee,
    labels: [...b.labels, ...parsed.labels.filter((l) => !b.labels.includes(l))],
    raw: undefined,
  }
  return { ...doc, blocks, modifiedAt: now.toISOString(), device }
}

/**
 * The one rule indentation obeys: the first line of a page sits flush left, and no line is more
 * than one step deeper than the line above it. Anything else cannot be read as structure.
 *
 * Ported from `WorkspaceWriter.normalizeIndents`. Indent is stored rather than derived, so it does
 * not stay true on its own — dragging a block to the top, or deleting the line above one, leaves an
 * indent with nothing to be indented under. Every operation that changes the run ends here.
 */
export function normalizeIndents(blocks: Block[]): Block[] {
  let ceiling = 0
  return blocks.map((b) => {
    const fixed = Math.min(Math.max(b.indent, 0), ceiling)
    ceiling = fixed + 1
    return fixed === b.indent ? b : { ...b, indent: fixed, raw: undefined }
  })
}

/**
 * Move one block to a new position.
 *
 * **One block, not a subtree.** Indentation on this page is layout, not parentage — the Android
 * note is explicit that indenting "shifts the line on this page and never moves the block into the
 * one above it", and a task's children live on its own page rather than under it here. So a move
 * carries exactly the line it was given, and the clamp afterwards puts any indent that has been
 * left dangling back to a legal depth.
 */
export function withBlockMoved(doc: PageDoc, from: number, to: number, now: Date, device: string): PageDoc {
  if (from === to || from < 0 || from >= doc.blocks.length) return doc
  const blocks = [...doc.blocks]
  const [moved] = blocks.splice(from, 1)
  blocks.splice(Math.min(Math.max(to, 0), blocks.length), 0, moved!)
  return { ...doc, blocks: normalizeIndents(blocks), modifiedAt: now.toISOString(), device }
}

/** Indent or outdent one line, then re-clamp the run around it. */
export function withIndent(doc: PageDoc, index: number, delta: number, now: Date, device: string): PageDoc {
  const b = doc.blocks[index]
  if (!b) return doc
  const blocks = [...doc.blocks]
  blocks[index] = { ...b, indent: Math.max(0, b.indent + delta), raw: undefined }
  return { ...doc, blocks: normalizeIndents(blocks), modifiedAt: now.toISOString(), device }
}
