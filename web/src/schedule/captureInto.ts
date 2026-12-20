import type { Workspace } from '../workspace/workspace'
import { topLevel } from '../workspace/workspace'
import { nameOf } from '../workspace/names'
import { parseCapture } from './captureParse'
import type { CaptureOptions } from './captureParse'
import { captureClock } from './schedule'

/**
 * Capture against a workspace: what the grammar is told (today, now, the lists that exist) and
 * where a line goes when it names one with `~`.
 *
 * `newLists: false` — the phone makes a list that does not exist yet; the laptop does not make
 * lists, so an unknown `~ Name` is left in the title where it can be seen, never swallowed.
 */
export function captureOptions(ws: Workspace | null | undefined, at: Date = new Date()): CaptureOptions {
  return { ...captureClock(at), lists: ws ? listNames(ws) : [], newLists: false }
}

function listNames(ws: Workspace): string[] {
  return topLevel(ws).filter((p) => p.doc.type === 'list').map((p) => nameOf(ws, p)).filter((n) => n.trim() !== '')
}

/** The list page a typed line names with `~`, when it names one this workspace has. */
export function captureTarget(ws: Workspace, typed: string, at: Date = new Date()): string | undefined {
  const c = parseCapture(typed.trim(), captureOptions(ws, at))
  if (!c.list) return undefined
  return topLevel(ws).find((p) => p.doc.type === 'list' && nameOf(ws, p) === c.list)?.id
}
