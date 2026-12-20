import { describe, expect, it } from 'vitest'
import { decode } from '../format/pageCodec'
import type { LoadedPage, Workspace } from './workspace'
import { filesOwnedBy } from './owned'

const FM = (id: string, type: string) => `---\nid: ${id}\ntype: ${type}\nmodified_at: 2026-01-01T00:00:00Z\n---\n`

/** Pages by id plus the other files on the branch — all invented. */
function world(pages: Record<string, string>, other: string[] = []): Workspace {
  const byId = new Map<string, LoadedPage>()
  const byPath = new Map<string, LoadedPage>()
  for (const [id, text] of Object.entries(pages)) {
    const p: LoadedPage = { id, path: `pages/${id}.md`, sha: 'sha-' + id, doc: decode(text) }
    byId.set(id, p)
    byPath.set(p.path, p)
  }
  const files = new Map<string, string>([...byPath.keys(), ...other].map((p) => [p, 'sha:' + p]))
  return { name: 'w', pages: byId, byPath, smartLists: new Map(), files }
}

describe('what a deleted block takes with it (deletePage)', () => {
  it('an event with no page owns nothing', () => {
    const ws = world({ L: FM('L', 'list') + '@ 2026-12-21T10:00/PT1H Kickoff ^ev\n' })
    expect(filesOwnedBy(ws, 'ev')).toEqual([])
  })

  it("an event's page goes, with its sketches, pictures and its tasks' pages — contents first", () => {
    const ws = world({
      L: FM('L', 'list') + '@ 2026-12-21T10:00/PT1H Kickoff ^ev\n',
      ev: FM('ev', 'event') + 'Agenda\n![[ink:sk1]]\n![[image:pic1]]\n- [ ] Book a room ^t1\n- [ ] No page of its own ^t2\n',
      t1: FM('t1', 'task') + '- [ ] Ask about chairs ^t3\n',
      t3: FM('t3', 'task') + 'Notes\n',
    }, ['pages/sk1.ink', 'pages/pic1.jpg', 'pages/ev.ink', 'pages/t3.ink', 'pages/unrelated.ink'])
    expect(filesOwnedBy(ws, 'ev')).toEqual([
      'pages/sk1.ink',
      'pages/pic1.jpg',
      'pages/t3.md',
      'pages/t3.ink',
      'pages/t1.md',
      'pages/ev.md',
      'pages/ev.ink',
    ])
  })

  it('never names the page the line is on, or a file it does not have, and does not loop', () => {
    const ws = world({
      L: FM('L', 'list') + '@ 2026-12-21T10:00/PT1H Loop ^a\n',
      a: FM('a', 'event') + '- [ ] back again ^b\n![[ink:missing]]\n',
      b: FM('b', 'task') + '- [ ] round ^a\n',
    })
    expect(filesOwnedBy(ws, 'a')).toEqual(['pages/b.md', 'pages/a.md'])
  })

  it("takes a smart list's rule with its page, as deleteSmartList does", () => {
    const ws = world({ v: FM('v', 'smart_list') }, ['.yantra/meta/smartlists/v.json'])
    expect(filesOwnedBy(ws, 'v')).toEqual(['pages/v.md', '.yantra/meta/smartlists/v.json'])
  })
})
