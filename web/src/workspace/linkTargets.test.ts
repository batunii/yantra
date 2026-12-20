import { describe, expect, it } from 'vitest'
import { decode } from '../format/pageCodec'
import type { LoadedPage, Workspace } from './workspace'
import { LINK_LIMIT, linkTargets, noLinkTargets } from './linkTargets'

const FM = (id: string, type: string) => `---\nid: ${id}\ntype: ${type}\nmodified_at: 2026-01-01T00:00:00Z\n---\n`

function world(pages: Record<string, string>): Workspace {
  const byId = new Map<string, LoadedPage>()
  const byPath = new Map<string, LoadedPage>()
  for (const [id, text] of Object.entries(pages)) {
    const p: LoadedPage = { id, path: `pages/${id}.md`, sha: '', doc: decode(text) }
    byId.set(id, p)
    byPath.set(p.path, p)
  }
  return { name: 'w', pages: byId, byPath, smartLists: new Map() }
}

const ws = world({
  L: FM('L', 'list') + [
    '- [ ] Water the ferns ^a',
    '- [x] Paint the fence ^b done:2026-01-02',
    '- [ ] Paint ^c',
    '- [ ] Repaint the shed door ^d',
    '- [ ] Fence posts, paint them ^e',
    '- [ ] ^untitled',
    '@ 2026-12-21T10:00/PT1H Paint party ^ev',
    'Paint is a paragraph',
  ].join('\n') + '\n',
  M: FM('M', 'list') + '- [ ] paint samples ^f\n',
})

describe('what a [[ offers (searchLinkTargets)', () => {
  it('starts-with first, then open before done, then shorter, then by name', () => {
    expect(linkTargets(ws, 'paint').map((t) => t.id)).toEqual(['c', 'f', 'b', 'd', 'e'])
  })

  it('is tasks with a title only — no lists, events or paragraphs', () => {
    const ids = linkTargets(ws, '').map((t) => t.id)
    expect(ids).not.toContain('L')
    expect(ids).not.toContain('ev')
    expect(ids).not.toContain('untitled')
    expect(ids).toHaveLength(6)
  })

  it('never offers the page being written on or the task being typed', () => {
    expect(linkTargets(ws, 'paint', ['c', 'f']).map((t) => t.id)).toEqual(['b', 'd', 'e'])
  })

  it(`offers ${LINK_LIMIT} at most`, () => {
    const many = world({ L: FM('L', 'list') + Array.from({ length: 20 }, (_, i) => `- [ ] Step ${i} ^s${i}`).join('\n') + '\n' })
    expect(linkTargets(many, 'step')).toHaveLength(LINK_LIMIT)
  })

  it("says the phone's words when there is nothing", () => {
    expect(linkTargets(ws, 'zebra')).toEqual([])
    expect(noLinkTargets('zebra')).toBe('Nothing called “zebra” to link to')
    expect(noLinkTargets('')).toBe('Type to find a task or list to link')
  })
})
