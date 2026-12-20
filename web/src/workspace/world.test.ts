import { describe, expect, it } from 'vitest'
import { loadWorkspace } from './workspace'
import type { PageSource, Workspace } from './workspace'
import { isPinned, sidebarShape, worldOf } from './world'
import type { Space } from './world'
import { LiveWorkspace } from './live'
import type { Backend } from '../backend'
import { calendarSource } from '../calendar/model'
import { hashOf, parseHash } from '../ui/route'

// Invented workspaces: two people's lists, a group, a pinned list, a smart list in each.
const page = (front: string, body = '') => `---\n${front}\n---\n${body}`
const home: Record<string, string> = {
  'pages/a-in.md': page('id: a-in\ntype: list\ntitle: Inbox\nsystem_key: inbox\nmodified_at: x', '- [ ] Water the plants ^a1\n'),
  'pages/a-today.md': page('id: a-today\ntype: smart_list\ntitle: Today\nsystem_key: today\nmodified_at: x'),
  'pages/a-errands.md': page('id: a-errands\ntype: list\ntitle: Errands\nmodified_at: x', '- [x] Post the parcel ^a2\n'),
  'pages/a-books.md': page('id: a-books\ntype: list\ntitle: Books\npinned: true\nmodified_at: x', '- [ ] Return the atlas ^a3\n'),
  'pages/a-plans.md': page('id: a-plans\ntype: list\ntitle: Plans\nmodified_at: x', '@ 2026-10-02T15:00/PT1H Picnic ^a-ev\n'),
}
const shop: Record<string, string> = {
  'pages/b-in.md': page('id: b-in\ntype: list\ntitle: Inbox\nsystem_key: inbox\nmodified_at: x'),
  'pages/b-high.md': page('id: b-high\ntype: smart_list\ntitle: High Priority\npinned: false\nmodified_at: x'),
  'pages/b-group.md': page('id: b-group\ntype: group\ntitle: Orders\nmodified_at: x', '- [ ] ^b-late\n- [ ] Early ^b-early\n'),
  'pages/b-early.md': page('id: b-early\ntype: list\nparent: b-group\nmodified_at: x'),
  'pages/b-late.md': page('id: b-late\ntype: list\ntitle: Late\nparent: b-group\nmodified_at: x'),
  'pages/b-cal.md': page('id: b-cal\ntype: list\ntitle: Kiln\nmodified_at: x', '@ 2026-10-02T09:00/PT1H Firing ^b-ev\n'),
}
const sourceOf = (files: Record<string, string>): PageSource => ({
  list: async () => Object.keys(files).map((path) => ({ path, sha: path })),
  read: async (path) => files[path]!,
})
const load = async (): Promise<[Workspace, Workspace]> => [await loadWorkspace(sourceOf(home)), await loadWorkspace(sourceOf(shop))]

describe('the sidebar, shaped as the phone’s Lists side', () => {
  it('puts the first workspace’s Inbox, Today and every smart list on top, then Pinned, then a section each', async () => {
    const [a, b] = await load()
    const spaces: Space[] = [{ key: 'me/home', name: 'Personal', color: 'Moss', ws: a }, { key: 'me/shop', name: 'Shop', color: 'Plum', ws: b }]
    const shape = sidebarShape(spaces)
    expect(shape.views.map((v) => v.page.id)).toEqual(['a-in', 'a-today', 'b-high'])
    expect(shape.pinned.map((v) => v.page.id)).toEqual(['a-books'])
    expect(shape.sections.map((s) => [s.name, s.color])).toEqual([['Personal', 'Moss'], ['Shop', 'Plum']])
    const ids = (i: number) => shape.sections[i]!.entries!.map((e) => (e.kind === 'group' ? `[${e.page.id}: ${e.kids.map((k) => k.id).join(' ')}]` : e.page.id))
    // Pinned is said once, at the top, not again in its workspace; another workspace's Inbox stays home.
    expect(ids(0)).toEqual(['a-errands', 'a-plans'])
    // A group's lists in the order their lines stand on its page.
    expect(ids(1)).toEqual(['b-in', 'b-cal', '[b-group: b-late b-early]'])
  })

  it('calls the one section "Lists", with no hue, when only one workspace is added', async () => {
    const [a] = await load()
    const shape = sidebarShape([{ key: 'me/home', name: 'Personal', color: 'Moss', ws: a }])
    expect(shape.sections).toHaveLength(1)
    expect(shape.sections[0]!.name).toBe('Lists')
    expect(shape.sections[0]!.color).toBeUndefined()
  })

  it('keeps a section for a workspace still being read', async () => {
    const [a] = await load()
    const shape = sidebarShape([{ key: 'me/home', name: 'Personal', ws: a }, { key: 'me/shop', name: 'Shop', ws: null }])
    expect(shape.sections[1]).toEqual({ space: 'me/shop', name: 'Shop', entries: null })
  })

  it('reads an unpinned-by-default smart list as pinned, as files from before pinning meant', async () => {
    const [a, b] = await load()
    expect(isPinned(a.pages.get('a-today')!)).toBe(true)
    expect(isPinned(b.pages.get('b-high')!)).toBe(false)
    expect(isPinned(a.pages.get('a-errands')!)).toBe(false)
  })
})

describe('the calendar’s one workspace', () => {
  it('holds every workspace’s pages, knows whose each is, and gives blocks their workspace’s spine', async () => {
    const [a, b] = await load()
    const key = {}
    const world = worldOf([{ key: 'me/home', name: 'Personal', color: 'Moss', ws: a }, { key: 'me/shop', name: 'Shop', color: 'Plum', ws: b }], key)
    expect(world.owner.get('a-plans')).toBe('me/home')
    expect(world.owner.get('b-cal')).toBe('me/shop')
    const events = calendarSource(world).events
    expect(events.map((e) => e.line.title).sort()).toEqual(['Firing', 'Picnic'])
    expect(new Set(events.map((e) => e.spine)).size).toBe(2)
    // The same inputs give the same world, so the calendar's caches hold.
    expect(worldOf([{ key: 'me/home', name: 'Personal', color: 'Moss', ws: a }, { key: 'me/shop', name: 'Shop', color: 'Plum', ws: b }], key)).toBe(world)
  })

  it('draws no spine while one workspace is added', async () => {
    const [a] = await load()
    const world = worldOf([{ key: 'me/home', name: 'Personal', color: 'Moss', ws: a }], {})
    expect(calendarSource(world).events.every((e) => e.spine === undefined)).toBe(true)
  })
})

describe('a workspace held by the tab', () => {
  it('reads once for everyone who asks, and writes an edit to its own backend', async () => {
    let lists = 0
    const writes: string[] = []
    const backend: Backend = {
      label: 'me/home', readOnly: false,
      source: { ...sourceOf(home), list: async () => { lists++; return sourceOf(home).list() } },
      write: async ({ path }) => { writes.push(path); return { sha: 'new' } },
      remove: async () => {},
    }
    const live = new LiveWorkspace('me/home', backend)
    await Promise.all([live.ensure(), live.ensure()])
    await live.ensure()
    expect(lists).toBe(1)
    await live.edit('a-errands', (d) => ({ ...d, title: 'Chores' }), 'Rename')
    expect(writes).toEqual(['pages/a-errands.md'])
    expect(live.ws!.pages.get('a-errands')!.sha).toBe('new')
  })
})

describe('the hash', () => {
  it('says the workspace and the page, and reads back', () => {
    const h = hashOf('me/home', 'a-in')
    expect(h).toBe('me%2Fhome/a-in')
    expect(parseHash(h)).toEqual({ ws: 'me/home', id: 'a-in' })
    expect(hashOf(null, '@calendar')).toBe('@calendar')
    expect(parseHash('@stats')).toEqual({ ws: null, id: '@stats' })
    // The old shape, a page alone, still reads.
    expect(parseHash('a-in')).toEqual({ ws: null, id: 'a-in' })
  })
})
