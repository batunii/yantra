import type { PageSource } from './workspace/workspace'
import { GitHubClient, GitHubError } from './github/client'
import { demoSource } from './demo'
import { mergePage } from './sync/merge'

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
  readOnly: boolean
}

/** How many times a write is merged and retried before giving up, if the branch keeps moving. */
const MERGE_ATTEMPTS = 3

export function githubBackend(client: GitHubClient, slug: string, branch: string): Backend {
  const [owner, repo] = slug.split('/') as [string, string]
  let entries: Array<{ path: string; sha: string }> | null = null
  /**
   * Every page text this tab has read or written, by blob sha — the *base* of a three-way merge.
   * A blob sha names its content forever, so this cannot go stale.
   */
  const seen = new Map<string, string>()

  return {
    label: slug,
    readOnly: false,
    source: {
      list: async () => (entries ??= await client.tree(owner, repo, branch)),
      read: async (_path, sha) => {
        const text = await client.blobText(owner, repo, sha)
        seen.set(sha, text)
        return text
      },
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
          return merged === undefined ? { sha: res.sha } : { sha: res.sha, merged }
        } catch (e) {
          const conflict = e instanceof GitHubError && (e.status === 409 || e.status === 422)
          if (!conflict || attempt + 1 >= MERGE_ATTEMPTS) throw e
          const theirs = await client.getFile(owner, repo, path, branch)
          if (!theirs) throw e   // deleted on the other side: leave it to a reload, not a guess
          const base = precondition ? seen.get(precondition) ?? null : null
          seen.set(theirs.sha, theirs.text)
          const result = mergePage(base, ours, theirs.text)
          if (result === null) throw e
          if (result === theirs.text) return { sha: theirs.sha, merged: result }
          ours = result
          merged = result
          precondition = theirs.sha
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
}
