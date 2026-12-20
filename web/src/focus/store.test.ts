import { describe, expect, it } from 'vitest'
import { githubBackend } from '../backend'
import { GitHubError } from '../github/client'
import type { GitHubClient } from '../github/client'
import { FocusStore, elapsedSecs, readingSecs } from './store'
import { OUTCOME, parseLine } from './log'

/**
 * A repository in memory, behind the real `githubBackend`: blob shas, and the 409 GitHub answers a
 * write whose precondition is stale — so the log's union merge is exercised, not assumed.
 */
function repo(initial: Record<string, string> = {}) {
  const files = new Map(Object.entries(initial))
  // A content hash is all a blob sha is here; FNV-1a keeps the test free of node modules.
  const sha = (t: string) => {
    let h = 0x811c9dc5
    for (let i = 0; i < t.length; i++) h = Math.imul(h ^ t.charCodeAt(i), 0x01000193) >>> 0
    return h.toString(16) + ':' + t.length
  }
  const client = {
    tree: async () => [...files].map(([path, t]) => ({ path, sha: sha(t), size: t.length })),
    blobText: async (_o: string, _r: string, s: string) => [...files.values()].find((t) => sha(t) === s)!,
    getFile: async (_o: string, _r: string, path: string) => (files.has(path) ? { sha: sha(files.get(path)!), text: files.get(path)! } : null),
    putFile: async (a: { path: string; text: string; sha?: string }) => {
      const cur = files.get(a.path)
      if (cur !== undefined && a.sha !== sha(cur)) throw new GitHubError(409, 'moved')
      if (cur === undefined && a.sha) throw new GitHubError(422, 'gone')
      files.set(a.path, a.text)
      return { sha: sha(a.text) }
    },
  }
  return { files, backend: githubBackend(client as unknown as GitHubClient, 'me/ws', 'yantra-tasks') }
}

function memory() {
  const m = new Map<string, string>()
  return { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v) }, removeItem: (k: string) => { m.delete(k) } }
}

const T0 = new Date(2026, 11, 20, 9, 0).getTime()
const LOG = 'focus/2026-12.log'

function setup(initial: Record<string, string> = {}) {
  const r = repo(initial)
  let now = T0
  let n = 0
  const storage = memory()
  const make = () => new FocusStore({
    spaces: [{ key: 'me/ws', backend: r.backend }], me: 'me', storage, now: () => now, newId: () => `id${++n}`,
  })
  return { r, storage, make, store: make(), at: (ms: number) => { now = ms } }
}

const lines = (text: string | undefined) => (text ?? '').split('\n').filter(Boolean).map((l) => parseLine(l)!)

describe('FocusStore', () => {
  it('writes a start line, and an end line on finish', async () => {
    const { r, store, at } = setup()
    expect(await store.start('me/ws', 't1', 'Write', 0)).toBe('started')
    expect(lines(r.files.get(LOG))).toMatchObject([{ id: 'id1', nodeId: 't1', endedMs: null, by: 'me' }])
    at(T0 + 10 * 60_000)
    await store.finish()
    const got = lines(r.files.get(LOG))
    expect(got).toHaveLength(2)
    expect(got[1]).toMatchObject({ id: 'id1', endedMs: T0 + 600_000, actualSecs: 600, outcome: OUTCOME.STOPPED })
    expect(store.getSnapshot().here).toBeNull()
  })

  it('survives a reload: the session it was timing is in this browser', async () => {
    const { store, make, at } = setup()
    await store.start('me/ws', 't1', 'Write', 1500)
    at(T0 + 60_000)
    const again = make()
    expect(again.getSnapshot().here).toMatchObject({ id: 'id1', title: 'Write', plannedSecs: 1500 })
    expect(readingSecs(again.getSnapshot().here!, T0 + 60_000)).toBe(1440)
  })

  it('pause holds the clock', async () => {
    const { store, at } = setup()
    await store.start('me/ws', 't1', 'Write', 0)
    at(T0 + 60_000); store.pause()
    at(T0 + 10 * 60_000); store.resume()
    at(T0 + 11 * 60_000)
    expect(elapsedSecs(store.getSnapshot().here!, T0 + 11 * 60_000)).toBe(120)
  })

  it('a mis-tap is closed as discarded', async () => {
    const { r, store, at } = setup()
    await store.start('me/ws', 't1', 'Write', 0)
    at(T0 + 5_000)
    await store.drop()
    expect(lines(r.files.get(LOG))[1]!.outcome).toBe(OUTCOME.DISCARDED)
  })

  it('a promise that arrived is recorded as run out, and said', async () => {
    const { r, store, at } = setup()
    await store.start('me/ws', 't1', 'Write', 1500)
    at(T0 + 1500_000 + 3000)
    await store.refresh()
    expect(lines(r.files.get(LOG))[1]).toMatchObject({ actualSecs: 1500, outcome: OUTCOME.RAN_OUT })
    expect(store.getSnapshot().finished).toMatchObject({ title: 'Write', plannedSecs: 1500 })
  })

  it('refuses to start while your clock runs on the phone, and Stop it here closes it', async () => {
    const phone = `p1\tt9\t${T0 - 25 * 60_000}\t\t0\t\t1\tran_out\tme\n`
    const { r, store } = setup({ [LOG]: phone })
    expect(await store.start('me/ws', 't1', 'Write', 0)).toBe('blocked')
    expect(store.getSnapshot().blocked).toMatchObject({ minutes: 25, session: { id: 'p1' } })
    expect(lines(r.files.get(LOG))).toHaveLength(1)
    await store.stopElsewhereAndStart()
    const got = lines(r.files.get(LOG))
    expect(got[1]).toMatchObject({ id: 'p1', endedMs: T0, actualSecs: 1500, outcome: OUTCOME.STOPPED })
    expect(got[2]).toMatchObject({ id: 'id1', nodeId: 't1', endedMs: null })
    expect(store.getSnapshot().here?.id).toBe('id1')
  })

  it('a teammate\'s clock or a stale one does not lock', async () => {
    const theirs = `p1\tt9\t${T0 - 60_000}\t\t0\t\t1\tran_out\tsomeone\n`
    const dead = `p2\tt9\t${T0 - 5 * 3600_000}\t\t0\t\t1\tran_out\tme\n`
    const { store } = setup({ [LOG]: theirs + dead })
    expect(await store.start('me/ws', 't1', 'Write', 0)).toBe('started')
  })

  it('stops here when the phone closed this session, and says so', async () => {
    const { r, store } = setup()
    await store.start('me/ws', 't1', 'Write', 0)
    r.files.set(LOG, r.files.get(LOG)! + `id1\tt1\t${T0}\t${T0 + 120_000}\t0\t120\t0\tstopped\tme\n`)
    await store.refresh()
    expect(store.getSnapshot().here).toBeNull()
    expect(store.getSnapshot().notice).toBe('Stopped on another device')
  })

  it('an append racing the phone merges as a union instead of failing', async () => {
    const { r, store, at } = setup()
    await store.start('me/ws', 't1', 'Write', 0)
    // The phone appends a session of its own on another task after this tab last read the log.
    r.files.set(LOG, r.files.get(LOG)! + `p1\tt9\t${T0 - 3600_000}\t${T0 - 1800_000}\t0\t1800\t0\tstopped\tme\n`)
    at(T0 + 120_000)
    await store.finish()
    const got = lines(r.files.get(LOG))
    expect(got.map((x) => [x.id, x.endedMs])).toEqual([['id1', T0 + 120_000], ['p1', T0 - 1800_000]])
    expect(store.getSnapshot().error).toBeNull()
  })
})
