import type { PageSource } from './workspace/workspace'
import { GitHubClient, GitHubError } from './github/client'
import { demoSource, demoStudioSource } from './demo'
import { mergePage } from './sync/merge'
import { isFocusLog, mergeLog } from './focus/log'
import { cachedText, prune, rememberText } from './github/blobCache'

/**
 * Where a workspace's pages come from and go back to.
 *
 * The view knows only this. GitHub is one implementation and the demo fixture is another, which is
 * what lets the whole interaction be exercised — including a failing write — without a token, and
 * keeps the network out of the component that draws a list.
 */
export interface Backend {
  label: string
  source: PageSource
  /**
   * Returns the new blob sha, which becomes the precondition for the next write to that file — and,
   * when the write had to be merged with somebody else's, the merged text, which the view must show
   * instead of its own.
   */
  write(args: { path: string; sha?: string; text: string; message: string }): Promise<{ sha: string; merged?: string }>
  /**
   * Removes one file — the page and sidecars a deleted block owned (`WorkspaceStore.deletePage`).
   * [sha] is the blob as last read. A file already gone is not an error: gone is what was asked for.
   */
  remove(args: { path: string; sha?: string; message: string }): Promise<void>
  readOnly: boolean
}

/** How many times a write is merged and retried before giving up, if the branch keeps moving. */
const MERGE_ATTEMPTS = 3

export function githubBackend(client: GitHubClient, slug: string, branch: string): Backend {
  const [owner, repo] = slug.split('/') as [string, string]
  /**
   * Every page text this tab has read or written, by blob sha — the *base* of a three-way merge.
   * A blob sha names its content forever, so this cannot go stale.
   */
  const seen = new Map<string, string>()

  return {
    label: slug,
    readOnly: false,
    source: {
      list: async () => {
        // Fresh each time: a reload after a refused write has to see the branch as it is now.
        const entries = await client.tree(owner, repo, branch)
        void prune(slug, new Set(entries.map((e) => e.sha)))
        return entries
      },
      // Through the blob cache: a reload fetches the tree and only the pages that changed.
      read: async (_path, sha) => {
        const text = await cachedText(slug, sha, () => client.blobText(owner, repo, sha))
        seen.set(sha, text)
        return text
      },
      // Binary files (a sketch's strokes) are read only when something asks: never part of the load.
      readBytes: (_path, sha) => client.blobBytes(owner, repo, sha),
    },
    /**
     * Writes one page, and if the phone changed it first, merges rather than refusing.
     *
     * The refusal (409) is GitHub saying "the file moved on since the sha you gave me". The base is
     * the text that sha names, "theirs" is the file as it is now, "ours" is the edit; `mergePage` is
     * Android's own rule for that situation, so the phone and this tab would land on the same file
     * whichever of them did the merging. The merged page is then written on top of theirs, with
     * their sha as the new precondition — so a third writer in between is caught the same way.
     */
    write: async ({ path, sha, text, message }) => {
      let precondition = sha
      let ours = text
      let merged: string | undefined
      for (let attempt = 0; ; attempt++) {
        try {
          const res = await client.putFile({ owner, repo, path, branch, text: ours, sha: precondition, message })
          seen.set(res.sha, ours)
          rememberText(slug, res.sha, ours)
          return merged === undefined ? { sha: res.sha } : { sha: res.sha, merged }
        } catch (e) {
          const conflict = e instanceof GitHubError && (e.status === 409 || e.status === 422)
          if (!conflict || attempt + 1 >= MERGE_ATTEMPTS) throw e
          const theirs = await client.getFile(owner, repo, path, branch)
          if (!theirs) throw e   // deleted on the other side: leave it to a reload, not a guess
          const base = precondition ? seen.get(precondition) ?? null : null
          seen.set(theirs.sha, theirs.text)
          // A focus log is append-only and merges as a union of lines, as on the phone.
          const result = isFocusLog(path) ? mergeLog(ours, theirs.text) : mergePage(base, ours, theirs.text)
          if (result === null) throw e
          if (result === theirs.text) return { sha: theirs.sha, merged: result }
          ours = result
          merged = result
          precondition = theirs.sha
        }
      }
    },
    /**
     * Deletes one file. Refused because it moved on since it was read (another device wrote it),
     * the delete is asked again against the file as it is now: the phone removes a deleted block's
     * page whatever is in it, and so does this. Already gone is done.
     */
    remove: async ({ path, sha, message }) => {
      let precondition = sha
      for (let attempt = 0; ; attempt++) {
        try {
          if (!precondition) {
            const now = await client.getFile(owner, repo, path, branch)
            if (!now) return
            precondition = now.sha
          }
          await client.deleteFile({ owner, repo, path, branch, sha: precondition, message })
          return
        } catch (e) {
          if (e instanceof GitHubError && e.status === 404) return
          const conflict = e instanceof GitHubError && (e.status === 409 || e.status === 422)
          if (!conflict || attempt + 1 >= MERGE_ATTEMPTS) throw e
          precondition = undefined
        }
      }
    },
  }
}

export const demoBackend: Backend = {
  label: 'demo',
  readOnly: false,
  source: demoSource,
  // Accepted and discarded. Returning a fresh sha each time keeps the optimistic update honest:
  // the row settles exactly as it would against a real repository.
  write: async () => ({ sha: 'demo-' + Math.random().toString(36).slice(2, 8) }),
  remove: async () => {},
}

/** The second demo workspace (`?demo=multi`), as invented as the first. */
export const demoStudioBackend: Backend = {
  ...demoBackend,
  label: 'demo-studio',
  source: demoStudioSource,
}
