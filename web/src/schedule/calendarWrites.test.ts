import { describe, expect, it } from 'vitest'
import { decode, encode } from '../format/pageCodec'
import type { PageDoc } from '../format/pageDoc'
import type { LoadedPage, Workspace } from '../workspace/workspace'
import { calendarWrites, sittingPage } from './calendarWrites'

const FM = (id: string, type: string, extra = '') =>
  `---\nid: ${id}\ntype: ${type}\n${extra}modified_at: 2026-01-01T00:00:00Z\n---\n`

/** A small workspace: a list holding a task whose page holds a subtask, and the Inbox. */
function world(): { ws: Workspace; texts: Map<string, string> } {
  const texts = new Map([
    ['L', FM('L', 'list', 'title: Errands\n') + '- [ ] buy  bread ^T #shop\n- [ ] other ^O\n'],
    ['T', FM('T', 'task', 'parent: L\n') + '- [ ] sub ^S\n'],
    ['I', FM('I', 'list', 'system_key: inbox\n')],
  ])
  const pages = new Map<string, LoadedPage>()
  for (const [id, t] of texts) pages.set(id, { id, path: `pages/${id}.md`, sha: '', doc: decode(t) })
  return { ws: { name: 'w', pages, byPath: new Map(), smartLists: new Map() }, texts }
}

/** The hooks, with every write applied to [ws] and remembered. */
function hooked(ws: Workspace) {
  const writes: Array<{ pageId: string; message: string }> = []
  const hooks = calendarWrites(async (pageId, change: (d: PageDoc) => PageDoc, message) => {
    const p = ws.pages.get(pageId)!
    ws.pages.set(pageId, { ...p, doc: change(p.doc) })
    writes.push({ pageId, message })
  }, () => ws)
  return { hooks, writes }
}

const body = (ws: Workspace, id: string): string => encode(ws.pages.get(id)!.doc).split('---\n')[2] ?? ''

describe('a task dropped on the calendar', () => {
  it('becomes a sitting under the task, and the task line is untouched', () => {
    const { ws } = world()
    const { hooks } = hooked(ws)
    hooks.onDropTask!({ pageId: 'L', index: 0, taskId: 'T' }, '2026-12-21', 15 * 60)
    const lines = body(ws, 'L').split('\n')
    expect(lines[0]).toBe('- [ ] buy  bread ^T #shop')
    expect(lines[1]).toMatch(/^@ 2026-12-21T15:00\/PT1H \^[0-9a-f-]{36} for:T remind:0$/)
    expect(lines[2]).toBe('- [ ] other ^O')
  })

  it('twice is two sittings', () => {
    const { ws } = world()
    const { hooks } = hooked(ws)
    hooks.onDropTask!({ pageId: 'L', index: 0, taskId: 'T' }, '2026-12-21', 15 * 60)
    hooks.onDropTask!({ pageId: 'L', index: 0, taskId: 'T' }, '2026-12-22', 9 * 60)
    expect(body(ws, 'L').match(/for:T/g)?.length).toBe(2)
  })

  it('a subtask\'s sitting goes on its list, at the end', () => {
    const { ws } = world()
    expect(sittingPage(ws, { pageId: 'T', index: 0, taskId: 'S' })?.id).toBe('L')
    const { hooks } = hooked(ws)
    hooks.onDropTask!({ pageId: 'T', index: 0, taskId: 'S' }, '2026-12-21', 600)
    expect(body(ws, 'T')).toBe('- [ ] sub ^S\n')
    expect(body(ws, 'L').trimEnd().split('\n').pop()).toMatch(/^@ 2026-12-21T10:00\/PT1H \^\S+ for:S remind:0$/)
  })

  it('a drop on a day with no hour writes nothing, and the calendar is told not to offer it', () => {
    const { ws } = world()
    const { hooks, writes } = hooked(ws)
    expect(hooks.dayDrops).toBe(false)
    hooks.onDropTask!({ pageId: 'L', index: 0, taskId: 'T' }, '2026-12-21', null)
    expect(writes).toEqual([])
  })
})

describe('a block moved or stretched', () => {
  function withEvents() {
    const { ws } = world()
    const L = ws.pages.get('L')!
    ws.pages.set('L', { ...L, doc: decode(FM('L', 'list') + '- [ ] buy bread ^T due:2026-12-21T09:00:00Z/PT30M+r0\n@ 2026-12-21T15:00/PT1H ^s1 for:T remind:0\n@ 2026-12-21T10:00/PT45M Call  Bob ^e1 loc:Room%201\n') })
    return ws
  }

  it('moves a sitting to another day and hour, keeping its length', () => {
    const ws = withEvents()
    const { hooks } = hooked(ws)
    hooks.onDropBlock!({ kind: 'sitting', pageId: 'L', index: 1, id: 's1', startMinute: 900, endMinute: 960, day: '2026-12-21' }, '2026-12-23', 8 * 60 + 30)
    expect(body(ws, 'L')).toContain('@ 2026-12-23T08:30/PT1H ^s1 for:T remind:0\n@ 2026-12-21T10:00/PT45M Call  Bob')
  })

  it('stretches an event from its foot, rewriting only its line the way Kotlin writes it', () => {
    const ws = withEvents()
    const { hooks } = hooked(ws)
    hooks.onResizeBlock!({ kind: 'event', pageId: 'L', index: 2, id: 'e1', startMinute: 600, endMinute: 645, day: '2026-12-21' }, 690)
    const lines = body(ws, 'L').split('\n')
    expect(lines[0]).toBe('- [ ] buy bread ^T due:2026-12-21T09:00:00Z/PT30M+r0')
    expect(lines[2]).toBe('@ 2026-12-21T10:00/PT1H30M Call Bob ^e1 loc:Room%201')
  })
})

describe('a block taken off the calendar', () => {
  const TEXT = FM('L', 'list') +
    '- [ ] buy  bread ^T due:2026-12-21T12:00:00Z/PT30M+r0 #shop\n' +
    '@ 2026-12-21T15:00/PT1H ^s1 for:T remind:0\n' +
    '@ 2026-12-21T10:00/PT45M Call  Bob ^e1 loc:Room%201\n' +
    '- [ ] other ^O\n'
  function withEvents() {
    const { ws } = world()
    const L = ws.pages.get('L')!
    ws.pages.set('L', { ...L, doc: decode(TEXT) })
    return ws
  }
  const full = (ws: Workspace) => encode(ws.pages.get('L')!.doc)
  /** The file with only the stamp lines and [lines] differing from the original. */
  const minus = (drop: string) => TEXT.replace(drop + '\n', '')

  it('removing a sitting\'s time takes its line and nothing else; the task keeps its due', () => {
    const ws = withEvents()
    const { hooks, writes } = hooked(ws)
    hooks.onRemoveBlock!({ kind: 'sitting', pageId: 'L', index: 1, id: 's1', startMinute: 900, endMinute: 960, day: '2026-12-21' })
    const out = full(ws).replace(/modified_at: .*\ndevice: .*\n/, 'modified_at: 2026-01-01T00:00:00Z\n')
    expect(out).toBe(minus('@ 2026-12-21T15:00/PT1H ^s1 for:T remind:0'))
    expect(writes).toEqual([{ pageId: 'L', message: 'Remove time' }])
  })

  it('deleting an event takes its line, found by id even if the file moved under it', () => {
    const ws = withEvents()
    const { hooks } = hooked(ws)
    hooks.onRemoveBlock!({ kind: 'event', pageId: 'L', index: 0, id: 'e1', startMinute: 600, endMinute: 645, day: '2026-12-21' })
    const out = full(ws).replace(/modified_at: .*\ndevice: .*\n/, 'modified_at: 2026-01-01T00:00:00Z\n')
    expect(out).toBe(minus('@ 2026-12-21T10:00/PT45M Call  Bob ^e1 loc:Room%201'))
  })

  it('a task due at an hour keeps its day and loses the hour, length and on-time reminder', () => {
    const ws = withEvents()
    const { hooks } = hooked(ws)
    hooks.onRemoveBlock!({ kind: 'task', pageId: 'L', index: 0, id: 'T', startMinute: 720, endMinute: 750, day: '2026-12-21' })
    const lines = body(ws, 'L').split('\n')
    expect(lines[0]).toBe('- [ ] buy  bread ^T due:2026-12-21 #shop')
    expect(lines.slice(1).join('\n')).toBe(TEXT.split('---\n')[2]!.split('\n').slice(1).join('\n'))
  })

  it("deleting an event takes its page and what the page owns, after the line (removeBlock)", async () => {
    const ws = withEvents()
    const page = { id: 'e1', path: 'pages/e1.md', sha: 'x', doc: decode(FM('e1', 'event') + 'Agenda\n![[ink:k1]]\n') }
    ws.pages.set('e1', page)
    ws.byPath = new Map([['pages/e1.md', page]])
    ws.files = new Map([['pages/e1.md', 'x'], ['pages/k1.ink', 'y'], ['pages/other.ink', 'z']])
    const order: string[] = []
    const hooks = calendarWrites(async (pageId, change: (d: PageDoc) => PageDoc, message) => {
      const p = ws.pages.get(pageId)!
      ws.pages.set(pageId, { ...p, doc: change(p.doc) })
      order.push(`write ${pageId}: ${message}`)
    }, () => ws, async (paths, message) => { order.push(`drop ${paths.join(', ')}: ${message}`) })
    hooks.onRemoveBlock!({ kind: 'event', pageId: 'L', index: 2, id: 'e1', startMinute: 600, endMinute: 645, day: '2026-12-21' })
    await new Promise((r) => setTimeout(r, 0))
    expect(order).toEqual(['write L: Delete event', 'drop pages/k1.ink, pages/e1.md: Delete event'])
  })

  it('a line that is not there deletes no files either', async () => {
    const ws = withEvents()
    ws.files = new Map([['pages/nope.md', 'x']])
    ws.byPath = new Map([['pages/nope.md', { id: 'nope', path: 'pages/nope.md', sha: 'x', doc: decode(FM('nope', 'event')) }]])
    const dropped: string[][] = []
    const hooks = calendarWrites(async (pageId, change: (d: PageDoc) => PageDoc) => {
      const p = ws.pages.get(pageId)!
      ws.pages.set(pageId, { ...p, doc: change(p.doc) })
    }, () => ws, async (paths) => { dropped.push(paths) })
    hooks.onRemoveBlock!({ kind: 'event', pageId: 'L', index: 2, id: 'nope', startMinute: 0, endMinute: 60, day: '2026-12-21' })
    await new Promise((r) => setTimeout(r, 0))
    expect(dropped).toEqual([])
  })

  it('an event line that is gone is not guessed at', () => {
    const ws = withEvents()
    const { hooks } = hooked(ws)
    hooks.onRemoveBlock!({ kind: 'event', pageId: 'L', index: 2, id: 'nope', startMinute: 0, endMinute: 60, day: '2026-12-21' })
    expect(full(ws)).toBe(TEXT)
  })
})
