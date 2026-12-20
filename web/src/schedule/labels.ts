import type { Workspace } from '../workspace/workspace'
import type { TaskBlock } from './schedule'

/**
 * Labels on a task's page — the phone's `PropertyRow` label chips and `LabelPickerDialog`.
 *
 * A label is a `#word` at the end of the task's line, so attaching and detaching one is an edit to
 * that line alone (through `withTaskPatched`, which re-renders just it).
 */

/** `LabelCanon.wordFor`: what a typed name becomes as a tag — one word, spaces as hyphens. */
export function labelWord(typed: string): string {
  return typed.trim().replace(/^#+/, '').replace(/[[\]]/g, '').trim().split(/\s+/).filter((w) => w !== '').join('-')
}

/** `LabelCanon.key`: two labels are the same tag when their names match ignoring case. */
export const labelKey = (name: string): string => name.trim().toLowerCase()

/**
 * Every label the workspace knows, by name, sorted as the phone's `LabelDao.all` sorts them: the
 * registry's (`labels.json`) and any a task line carries that the registry has not caught up with.
 * The spelling a task uses wins over the registry's lower-cased key.
 */
export function labelNames(ws: Workspace): string[] {
  const byKey = new Map<string, string>()
  for (const page of ws.byPath.values()) {
    for (const b of page.doc.blocks) {
      if (b.kind !== 'task') continue
      for (const l of b.labels) if (!byKey.has(labelKey(l))) byKey.set(labelKey(l), l)
    }
  }
  for (const k of ws.labels?.keys() ?? []) if (!byKey.has(k)) byKey.set(k, k)
  return [...byKey.values()].sort((a, b) => a.localeCompare(b, undefined, { sensitivity: 'base' }))
}

/** [name] put on the task, unless it already carries that tag. */
export const withLabel = (name: string) => (t: TaskBlock): TaskBlock => {
  const word = labelWord(name)
  if (!word || t.labels.some((l) => labelKey(l) === labelKey(word))) return t
  return { ...t, labels: [...t.labels, word] }
}

/** [name] taken off the task. */
export const withoutLabel = (name: string) => (t: TaskBlock): TaskBlock => {
  const kept = t.labels.filter((l) => labelKey(l) !== labelKey(name))
  return kept.length === t.labels.length ? t : { ...t, labels: kept }
}
