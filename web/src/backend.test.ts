import { describe, expect, it } from 'vitest'
import { githubBackend } from './backend'
import { GitHubClient, GitHubError } from './github/client'

/** A client that answers deletes from a script and records what was asked. */
function fake(answers: Array<'ok' | 409 | 404 | 500>, now: { sha: string } | null = { sha: 'fresh' }) {
  const asked: Array<{ path: string; sha: string }> = []
  const client = {
    deleteFile: async (a: { path: string; sha: string }) => {
      asked.push({ path: a.path, sha: a.sha })
      const next = answers.shift() ?? 'ok'
      if (next !== 'ok') throw new GitHubError(next, 'no')
    },
    getFile: async () => (now ? { sha: now.sha, text: '' } : null),
  } as unknown as GitHubClient
  return { backend: githubBackend(client, 'someone/tasks', 'main'), asked }
}

describe('removing a file through GitHub', () => {
  it('deletes against the blob it was read at', async () => {
    const { backend, asked } = fake(['ok'])
    await backend.remove({ path: 'pages/ev.md', sha: 'seen', message: 'Delete event' })
    expect(asked).toEqual([{ path: 'pages/ev.md', sha: 'seen' }])
  })

  it('asks again against the file as it is now when it moved on', async () => {
    const { backend, asked } = fake([409, 'ok'])
    await backend.remove({ path: 'pages/ev.md', sha: 'seen', message: 'Delete event' })
    expect(asked).toEqual([{ path: 'pages/ev.md', sha: 'seen' }, { path: 'pages/ev.md', sha: 'fresh' }])
  })

  it('treats a file already gone as done', async () => {
    await expect(fake([404]).backend.remove({ path: 'pages/ev.md', sha: 'seen', message: 'x' })).resolves.toBeUndefined()
    const gone = fake([409], null)
    await gone.backend.remove({ path: 'pages/ev.md', sha: 'seen', message: 'x' })
    expect(gone.asked).toHaveLength(1)
  })

  it('passes on any other failure', async () => {
    await expect(fake([500]).backend.remove({ path: 'pages/ev.md', sha: 'seen', message: 'x' })).rejects.toThrow()
  })
})
