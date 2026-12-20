import { decode, encode } from '../format/pageCodec'
import type { Block, PageDoc } from '../format/pageDoc'

/**
 * Two versions of one page, merged block by block around the disagreement — `mergePage` in
 * Android's `data/sync/ConflictResolver.kt`, ported rule for rule.
 *
 * Used when a write is refused because the phone (or another tab) changed the file since this page
 * was loaded. Instead of throwing the edit away or overwriting theirs, the three versions — what was
 * loaded (base), what this tab made of it (local) and what is on GitHub now (remote) — are merged
 * the way the phone merges them, and the result is written on top of the remote.
 *
 * **The output has to be the bytes Android would have written.** Two devices resolving the same
 * conflict must land on the same file, or they have made a new conflict instead of merging. That is
 * why every choice below is decided from the pages themselves (`modified_at`, then the device name)
 * and never from which side is "local".
 *
 * Known gap: this client's codec has no event block yet, so an event line is keyed like a paragraph
 * (by position) where Android keys it by its id. A page whose events were edited on both sides can
 * therefore merge differently here than on the phone. Nothing is lost — the both-added rule keeps
 * both — but the order may differ until the next edit.
 */
export function mergePage(baseText: string | null, localText: string, remoteText: string): string | null {
  if (baseText === null) return null
  let b: PageDoc, l: PageDoc, r: PageDoc
  try {
    b = decode(baseText); l = decode(localText); r = decode(remoteText)
  } catch {
    return null
  }

  const lt = Date.parse(l.modifiedAt), rt = Date.parse(r.modifiedAt)
  const localFirst = lt !== rt ? lt > rt : (l.device ?? '') >= (r.device ?? '')

  const bk = keyed(b.blocks), lk = keyed(l.blocks), rk = keyed(r.blocks)

  // Whose order: if exactly one side moved the blocks the base had, that side's order stands; if
  // both did, or neither, the later page's. A fact about the three pages, not about who is asking.
  const localMoved = reordered([...bk.keys()], [...lk.keys()])
  const remoteMoved = reordered([...bk.keys()], [...rk.keys()])
  const localLeads = localMoved !== remoteMoved ? localMoved : localFirst
  const [lead, follow] = localLeads ? [[...lk.keys()], [...rk.keys()]] : [[...rk.keys()], [...lk.keys()]]
  const order = [...lead]
  const leadSet = new Set(lead)
  for (const k of follow) if (!leadSet.has(k)) order.push(k)

  const merged: Block[] = []
  for (const key of order) {
    const bb = bk.get(key), ll = lk.get(key), rr = rk.get(key)
    if (!ll && !rr) continue
    // A side dropping a block only wins if the other side left it alone. An edit outlives a delete.
    if (!ll) { if (!same(rr, bb)) merged.push(rr!); continue }
    if (!rr) { if (!same(ll, bb)) merged.push(ll); continue }
    if (same(ll, rr)) merged.push(ll)
    else if (same(bb, ll)) merged.push(rr)           // only the remote touched it
    else if (same(bb, rr)) merged.push(ll)           // only the local touched it
    // Both added something at this position: two additions, not a disagreement. Keep both.
    else if (!bb) merged.push(...(localFirst ? [ll, rr] : [rr, ll]))
    // Both edited the same block; someone still has to lose.
    else merged.push(localFirst ? ll : rr)
  }

  const header = localFirst ? l : r
  // Raw source belongs to the file it came from; a merged block has to be re-rendered.
  return encode({ ...header, blocks: merged.map(stripRaw) })
}

/** Kotlin's class names, so both sides key positional blocks identically. */
const KIND: Record<Block['kind'], string> = {
  prose: 'Prose', heading: 'Heading', bullet: 'Bullet', numbered: 'Numbered',
  task: 'TaskRef', ink: 'InkRef', image: 'ImageRef',
}

/** `task:<id>` and `ink:<id>`; otherwise `<Kind>:<n>` for the nth of that kind. A repeat keeps its first position. */
function keyed(blocks: Block[]): Map<string, Block> {
  const out = new Map<string, Block>()
  const counts = new Map<string, number>()
  for (const blk of blocks) {
    let key: string | null = null
    if (blk.kind === 'task' && blk.id) key = `task:${blk.id}`
    else if (blk.kind === 'ink') key = `ink:${blk.id}`
    if (key === null) {
      const kind = KIND[blk.kind]
      const n = (counts.get(kind) ?? 0) + 1
      counts.set(kind, n)
      key = `${kind}:${n}`
    }
    out.set(key, blk)
  }
  return out
}

/** Whether [side] has the id-carrying blocks it shares with [base] in a different order. */
function reordered(base: string[], side: string[]): boolean {
  const named = (k: string) => k.startsWith('task:') || k.startsWith('ink:') || k.startsWith('event:')
  const sideSet = new Set(side), baseSet = new Set(base)
  const a = base.filter((k) => named(k) && sideSet.has(k))
  const b = side.filter((k) => named(k) && baseSet.has(k))
  return a.length !== b.length || a.some((k, i) => k !== b[i])
}

/** Data-class equality: every field, `raw` included, as Kotlin compares them. */
function same(a: Block | undefined, b: Block | undefined): boolean {
  if (a === undefined || b === undefined) return a === b
  return canonical(a) === canonical(b)
}

function canonical(v: unknown): string {
  return JSON.stringify(v, (_k, val: unknown) => {
    if (val && typeof val === 'object' && !Array.isArray(val)) {
      return Object.fromEntries(Object.entries(val as Record<string, unknown>)
        .filter(([, x]) => x !== undefined)
        .sort(([x], [y]) => (x < y ? -1 : x > y ? 1 : 0)))
    }
    return val
  })
}

function stripRaw(b: Block): Block {
  const { raw: _raw, ...rest } = b
  return rest as Block
}
