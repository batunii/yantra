import { describe, expect, it } from 'vitest'
import { loadWorkspace } from './workspace'
import type { PageSource } from './workspace'
import { ancestors, linkName, nameOf } from './names'

const page = (front: string, body = '') => `---\n${front}\n---\n${body}`
const files: Record<string, string> = {
  'pages/l.md': page('id: l\ntype: list\ntitle: Personal\nmodified_at: x', '- [ ] Yantra ^t by:sai\n'),
  'pages/t.md': page('id: t\ntype: task\nparent: l\nmodified_at: x', '- [ ] Ship [[the beta|^b]] ^s\n'),
  'pages/s.md': page('id: s\ntype: task\nparent: t\nmodified_at: x'),
  'pages/b.md': page('id: b\ntype: task\nparent: l\nmodified_at: x'),
  'pages/e.md': page('id: e\ntype: event\nparent: l\nmodified_at: x'),
  'pages/l2.md': page('id: l2\ntype: list\nmodified_at: x', '@ 2026-10-02T15:00/PT1H Standup ^e for:t\n'),
}
const source: PageSource = {
  list: async () => Object.keys(files).map((path) => ({ path, sha: path })),
  read: async (path) => files[path]!,
}

describe('naming pages', () => {
  it('names a task page from its line, not its frontmatter', async () => {
    const ws = await loadWorkspace(source)
    expect(nameOf(ws, ws.pages.get('t'))).toBe('Yantra')
    expect(nameOf(ws, ws.pages.get('l'))).toBe('Personal')
  })

  it('reduces a link in a title to the name it points at', async () => {
    const ws = await loadWorkspace(source)
    expect(nameOf(ws, ws.pages.get('s'))).toBe('Ship the beta')
    expect(linkName(ws, 'nowhere')).toBeNull()
  })

  it('says Untitled only when there is truly no name', async () => {
    const ws = await loadWorkspace(source)
    expect(nameOf(ws, ws.pages.get('b'))).toBe('Untitled')
  })

  it('walks the ancestors root first', async () => {
    const ws = await loadWorkspace(source)
    expect(ancestors(ws, ws.pages.get('s')!).map((p) => p.id)).toEqual(['l', 't'])
  })
})
