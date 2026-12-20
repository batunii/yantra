import type { Workspace } from './workspace'

/**
 * Every file a deleted block takes with it — Android's `WorkspaceWriter.removeBlock` and
 * `WorkspaceStore.deletePage`, walk for walk, and no further.
 *
 * Removing a block's line is half of deleting it. The block may own a page (`pages/<id>.md`) and
 * that page owns what its own blocks name: each sketch's strokes (`pages/<ink>.ink`), each picture
 * (`pages/<uri>.jpg`), and the page of every task listed on it, the same again all the way down.
 * Beside the page, its own strokes (`pages/<id>.ink`) and a smart list's rule
 * (`.yantra/meta/smartlists/<id>.json`). Left behind, each would be committed forever with nothing
 * referring to it.
 *
 * Only files the workspace has are named — most blocks own no page at all — in the order the phone
 * deletes them: a page's contents before the page.
 */
export function filesOwnedBy(ws: Workspace, id: string): string[] {
  const has = (path: string) => ws.byPath.has(path) || !!ws.files?.has(path)
  const out: string[] = []
  const add = (path: string) => { if (has(path) && !out.includes(path)) out.push(path) }
  const seen = new Set<string>()

  const deletePage = (pageId: string) => {
    // A malformed workspace can name a cycle; it is not followed twice.
    if (!pageId || seen.has(pageId)) return
    seen.add(pageId)
    const path = `pages/${pageId}.md`
    for (const b of ws.byPath.get(path)?.doc.blocks ?? []) {
      if (b.kind === 'ink') add(`pages/${b.id}.ink`)
      else if (b.kind === 'image') add(`pages/${b.uri}.jpg`)
      else if (b.kind === 'task' && has(`pages/${b.id}.md`)) deletePage(b.id)
    }
    add(path)
    add(`pages/${pageId}.ink`)
    add(`.yantra/meta/smartlists/${pageId}.json`)
  }

  deletePage(id)
  return out
}
