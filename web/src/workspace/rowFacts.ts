import type { Filter } from '../filter/filter'
import { ASSIGNEE, DUE, PRIORITY, labelIdFor } from '../filter/filter'
import { PERSONAL_WORKSPACE, localDay } from '../format/rowMeta'
import type { RowMetaContext, RowMetaTask } from '../format/rowMeta'
import type { TaskBlock, Workspace } from './workspace'

/**
 * What a row's facts are, read off a task line and the workspace it is in — the laptop's
 * `metaTaskOf` and `RowContext.metaContext` (`ui/components/RowContext.kt`). What the line *says*
 * is `rowMetaParts`; this only gathers its inputs, so every view asks it the same way.
 */

/**
 * The label colours (LabelPalette.kt), stored as their light value, in LabelPalette's order: the
 * five of the first tone, then the second tone's four. New colours only ever go on the end.
 */
export const SWATCHES: Array<{ name: string; light: number; dark: number }> = [
  { name: 'Moss', light: 0xFF5D8F52, dark: 0xFF7CBB6E },
  { name: 'Teal', light: 0xFF00948E, dark: 0xFF0AC0B9 },
  { name: 'Blue', light: 0xFF3D88B8, dark: 0xFF54B1EE },
  { name: 'Violet', light: 0xFF8075BA, dark: 0xFFA799F1 },
  { name: 'Plum', light: 0xFFA66799, dark: 0xFFD889C7 },
  { name: 'Olive', light: 0xFF5C640C, dark: 0xFFC8D386 },
  { name: 'Lagoon', light: 0xFF036B6D, dark: 0xFF73DFE1 },
  { name: 'Navy', light: 0xFF1E6294, dark: 0xFF9CD1FF },
  { name: 'Orchid', light: 0xFF704B89, dark: 0xFFDFB9FC },
]

/** The first five, which the name-seeded default is chosen from (LabelPalette.defaultFor). */
const FIRST_FIVE = SWATCHES.slice(0, 5)

/** The colour a label gets when nobody picked one: seeded from its name, as `LabelPalette.defaultFor`. */
export function defaultLabelColour(name: string): number {
  const key = name.trim().toLowerCase()
  let h = 0
  // Kotlin's Int arithmetic: wrap to 32 bits at every step, as `h * 31 + c` does there.
  for (let i = 0; i < key.length; i++) h = (Math.imul(h, 31) + key.charCodeAt(i)) | 0
  return FIRST_FIVE[((h % FIRST_FIVE.length) + FIRST_FIVE.length) % FIRST_FIVE.length]!.light
}

/** A palette name ("Moss") to its stored value, or undefined. */
export function paletteColour(name: string | undefined): number | undefined {
  if (!name) return undefined
  return SWATCHES.find((s) => s.name.toLowerCase() === name.trim().toLowerCase())?.light
}

/** The on-screen colour of a stored one, as CSS: the palette's twin for this theme, else as stored. */
export function displayColour(stored: number, dark: boolean): string {
  const s = SWATCHES.find((x) => x.light === stored || x.dark === stored)
  const v = s ? (dark ? s.dark : s.light) : stored
  return '#' + (v & 0xFFFFFF).toString(16).padStart(6, '0')
}

/**
 * Whether others could have had a task here. The laptop is not told which workspace is the phone's
 * Personal one, so it reads it off the repository: somebody else's repository, or one whose tasks
 * name somebody else, is shared. A workspace that has never assigned anyone to anyone else reads as
 * yours alone, and then "You" says nothing, which is what Personal does.
 */
export function isShared(ws: Workspace, me: string | undefined, owner?: string): boolean {
  if (!me) return false
  if (owner && owner.toLowerCase() !== me.toLowerCase()) return true
  for (const p of ws.pages.values()) {
    for (const b of p.doc.blocks) {
      if (b.kind === 'task' && b.assignee && b.assignee.toLowerCase() !== me.toLowerCase()) return true
    }
  }
  return false
}

export interface Where {
  /** The list's title, when the row is read away from it. */
  list?: string
  /** The list page's `color` frontmatter, a palette name. */
  listColour?: string
  workspaceId?: string
}

/** A task line's facts, as `rowMetaParts` takes them. */
export function metaTaskOf(task: TaskBlock, where: Where, labels?: Map<string, number>): RowMetaTask {
  const out: RowMetaTask = {
    workspaceId: where.workspaceId ?? PERSONAL_WORKSPACE,
    done: task.status === 'done',
    tags: task.labels.map((name) => ({
      id: labelIdFor(name),
      name,
      colour: labels?.get(name.trim().toLowerCase()) ?? defaultLabelColour(name),
    })),
  }
  if (where.list) out.list = where.list
  const lc = paletteColour(where.listColour)
  if (lc !== undefined) out.listColour = lc
  if (task.due) {
    if (task.due.value.kind === 'allDay') out.due = task.due.value.date
    else {
      // A moment is due where you are: its local day and time.
      const d = new Date(task.due.value.instant)
      if (!Number.isNaN(d.getTime())) {
        out.due = localDay(d)
        out.dueTime = d.getHours() * 60 + d.getMinutes()
      }
    }
  }
  if (task.deadline) out.deadline = task.deadline.slice(0, 10)
  if (task.assignee) out.assignee = task.assignee
  if (task.doneAt) out.doneOn = task.doneAt.slice(0, 10)
  return out
}

/**
 * How a view reads its rows. `rule` is a smart list's filter, or null for a list's own page.
 *
 * The Salience walk cut to what a row needs: a rule that names the due date is about today, so a
 * date-only "Today" goes unsaid (`listedUnder`); a person or a tag the rule pins on every row goes
 * unsaid too. A list's own page never says the list.
 */
export function viewContext(rule: Filter | null, args: { now: Date; me?: string }): RowMetaContext {
  const today = localDay(args.now)
  const ctx: RowMetaContext = { today, now: args.now.getHours() * 60 + args.now.getMinutes() }
  if (args.me) ctx.me = args.me
  if (!rule) return { ...ctx, showList: false }
  const named = new Set<string>()
  const pinned = new Set<string>()
  walk(rule, false, false, named, pinned)
  return {
    ...ctx,
    showList: true,
    ...(named.has(DUE) ? { listedUnder: today } : {}),
    showPerson: !pinned.has(ASSIGNEE),
    hiddenTagIds: [...pinned].filter((k) => k.startsWith(':label:')),
  }
}

function walk(f: Filter, inAny: boolean, negated: boolean, named: Set<string>, pinned: Set<string>) {
  switch (f.kind) {
    case 'all': f.filters.forEach((x) => walk(x, inAny || (negated && f.filters.length > 1), negated, named, pinned)); break
    case 'any': f.filters.forEach((x) => walk(x, inAny || (!negated && f.filters.length > 1), negated, named, pinned)); break
    case 'not': walk(f.filter, inAny, !negated, named, pinned); break
    case 'prop':
      if (f.defId === PRIORITY) break
      named.add(f.defId)
      if (!inAny && (negated ? f.op === 'is_set' : (f.op === 'eq' || f.op === 'is_set' || f.op === 'not_set'))) pinned.add(f.defId)
      break
    case 'has_label':
      named.add(f.labelId)
      if (!inAny) pinned.add(f.labelId)
      break
    default: break
  }
}

/**
 * Whether the workspace tells this view's rows apart — `Salience`'s `Field.Workspace` left unpinned.
 * Never with one workspace open (a mark that always means the same thing means nothing); never when
 * the rule itself fences every row into one (`in_workspace`, not negated and not one arm of an
 * any-of). Excluding one, or choosing between some, leaves it varying.
 */
export function workspaceVaries(rule: Filter | null, open: number): boolean {
  if (open <= 1) return false
  if (!rule) return true
  const pins = (f: Filter, inAny: boolean, negated: boolean): boolean => {
    switch (f.kind) {
      case 'in_workspace': return !inAny && !negated
      case 'all': return f.filters.some((x) => pins(x, inAny || (negated && f.filters.length > 1), negated))
      case 'any': return f.filters.some((x) => pins(x, inAny || (!negated && f.filters.length > 1), negated))
      case 'not': return pins(f.filter, inAny, !negated)
      default: return false
    }
  }
  return !pins(rule, false, false)
}
