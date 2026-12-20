import { describe, expect, it } from 'vitest'
import type { Backend } from '../backend'
import { evaluate, clockFor } from '../filter/evaluate'
import type { Filter } from '../filter/filter'
import { parseBlock } from '../format/pageCodec'
import { LiveWorkspace } from './live'
import { loadWorkspace, resolveSmartList } from './workspace'
import type { PageSource, Source, TaskBlock } from './workspace'
import { ownerOfPage, toggleWhereItLives } from './across'
import { workspaceVaries } from './rowFacts'

// Everything here is invented: two made-up workspaces, "Home" (owner/home) and "Shop" (owner/shop).

const page = (front: string, body = '') => `---\n${front}\n---\n${body}`
const NOW = new Date(2026, 11, 20, 10, 0) // 20 Dec 2026, 10:00 local
const TODAY = '2026-12-20'

const today = (filter: Filter, sort = '[{"by":"prop_date","defId":"builtin-due"}]') =>
  JSON.stringify({ nodeId: 'today-id', filterJson: JSON.stringify(filter), sortJson: sort })

const TODAY_RULE: Filter = {
  kind: 'all',
  filters: [
    { kind: 'type', value: 'task' },
    { kind: 'done', value: false },
    { kind: 'prop', defId: 'builtin-due', op: 'lte', dateRel: 'today_end' },
  ],
}

function homeFiles(rule: Filter = TODAY_RULE): Record<string, string> {
  return {
    '.yantra/manifest.json': '{"name":"Home"}',
    'pages/inbox.md': page(
      'id: h-inbox\ntype: list\ntitle: Inbox\nsystem_key: inbox\nmodified_at: 2026-12-01T00:00:00Z',
      `- [ ] Water the plants ^h1 due:${TODAY}\n- [ ] Call the plumber ^h2 due:2026-12-25\n- [x] Pay rent ^h3 due:${TODAY} done:${TODAY}\n`,
    ),
    'pages/today.md': page('id: today-id\ntype: smart_list\ntitle: Today\nsystem_key: today\nmodified_at: 2026-12-01T00:00:00Z'),
    '.yantra/meta/smartlists/today.json': today(rule),
  }
}

const shopFiles: Record<string, string> = {
  '.yantra/manifest.json': '{"name":"Shop"}',
  '.yantra/meta/labels.json': JSON.stringify([{ id: ':label:kiln', name: 'kiln', color: 0xFFA66799 }]),
  'pages/orders.md': page(
    'id: s-orders\ntype: list\ntitle: Orders\nmodified_at: 2026-12-01T00:00:00Z',
    `- [ ] Pack the blue bowls ^s1 due:2026-12-19 #kiln\n- [~] Glaze the mugs ^s2 due:${TODAY}\n- [ ] Restock tape ^s3\n- [x] Post the parcel ^s4 due:${TODAY} done:${TODAY}\n`,
  ),
}

const sourceOf = (files: Record<string, string>): PageSource => ({
  list: async () => Object.keys(files).map((path) => ({ path, sha: 'sha-' + path })),
  read: async (path) => files[path]!,
})

async function both(rule?: Filter): Promise<Source[]> {
  return [
    { key: 'owner/home', ws: await loadWorkspace(sourceOf(homeFiles(rule))) },
    { key: 'owner/shop', ws: await loadWorkspace(sourceOf(shopFiles)) },
  ]
}

const titles = (cs: Array<{ task: TaskBlock }>) => cs.map((c) => c.task.title)

describe('a smart list gathers from every workspace', () => {
  it("finds the other workspace's tasks, each knowing where it came from", async () => {
    const sources = await both()
    const r = resolveSmartList(sources[0]!.ws!, 'today-id', NOW, sources)
    expect(r.ruleFound).toBe(true)
    expect(r.unsupported).toEqual([])
    // Started first (`in_progress DESC`), then by due date, as the phone orders it.
    expect(titles(r.candidates)).toEqual(['Glaze the mugs', 'Pack the blue bowls', 'Water the plants'])
    expect(r.candidates.map((c) => c.place?.key)).toEqual(['owner/shop', 'owner/shop', 'owner/home'])
    expect(r.candidates.map((c) => c.pageId)).toEqual(['s-orders', 's-orders', 'h-inbox'])
  })

  it('keeps the finished half across workspaces too (completedVariant)', async () => {
    const sources = await both()
    const r = resolveSmartList(sources[0]!.ws!, 'today-id', NOW, sources)
    expect(titles(r.completed).sort()).toEqual(['Pay rent', 'Post the parcel'])
    expect(r.completed.find((c) => c.task.title === 'Post the parcel')?.place?.key).toBe('owner/shop')
  })

  it('reads only its own workspace when given no others', async () => {
    const sources = await both()
    expect(titles(resolveSmartList(sources[0]!.ws!, 'today-id', NOW).candidates)).toEqual(['Water the plants'])
  })

  it('takes nothing from a workspace still being read, and says nothing about it', async () => {
    const [home] = await both()
    const r = resolveSmartList(home!.ws!, 'today-id', NOW, [home!, { key: 'owner/shop', ws: null }])
    expect(titles(r.candidates)).toEqual(['Water the plants'])
    expect(r.absent).toEqual([])
    expect(r.unsupported).toEqual([])
  })
})

describe('in_workspace fences a rule into one repository', () => {
  const fenced = (clause: Filter): Filter => ({ kind: 'all', filters: [...(TODAY_RULE as { filters: Filter[] }).filters, clause] })

  it('matches by slug, the name that is the same on every device, case aside', async () => {
    const sources = await both(fenced({ kind: 'in_workspace', workspaceId: 'phone-local-id', slug: 'Owner/Shop' }))
    const r = resolveSmartList(sources[0]!.ws!, 'today-id', NOW, sources)
    expect(titles(r.candidates)).toEqual(['Glaze the mugs', 'Pack the blue bowls'])
    expect(r.absent).toEqual([])
  })

  it('composes: excluding one repository leaves the rest', async () => {
    const sources = await both(fenced({ kind: 'not', filter: { kind: 'in_workspace', workspaceId: 'x', slug: 'owner/shop' } }))
    expect(titles(resolveSmartList(sources[0]!.ws!, 'today-id', NOW, sources).candidates)).toEqual(['Water the plants'])
  })

  it("matches nothing for a repository not added here, and says which (absenceNotes)", async () => {
    const sources = await both(fenced({ kind: 'in_workspace', workspaceId: 'x', slug: 'owner/elsewhere' }))
    const r = resolveSmartList(sources[0]!.ws!, 'today-id', NOW, sources)
    expect(r.candidates).toEqual([])
    expect(r.absent).toEqual(["owner/elsewhere isn't on this device — tasks from it aren't shown here."])
  })

  it("cannot place another device's bare id, and says to choose again rather than guess", async () => {
    const sources = await both(fenced({ kind: 'in_workspace', workspaceId: 'a1b2c3' }))
    const r = resolveSmartList(sources[0]!.ws!, 'today-id', NOW, sources)
    expect(r.candidates).toEqual([])
    expect(r.absent).toHaveLength(1)
    expect(r.absent[0]).toMatch(/names a workspace by an id/)
  })

  it('is still reported as unanswerable where nothing says where a line came from', () => {
    const c = { task: parseBlock('- [ ] x ^a') as TaskBlock, pageId: 'p', ordinal: 0 }
    const f: Filter = { kind: 'in_workspace', workspaceId: 'w', slug: 'owner/shop' }
    expect(evaluate(f, c, clockFor(NOW)).unsupported).toEqual(['in_workspace'])
    expect(evaluate(f, { ...c, place: { key: 'owner/shop', slug: 'owner/shop' } }, clockFor(NOW))).toEqual({ matched: true, unsupported: [] })
  })
})

describe('whether rows say which workspace they are from', () => {
  it('only with more than one open, and not when the rule fences them into one', () => {
    expect(workspaceVaries(TODAY_RULE, 1)).toBe(false)
    expect(workspaceVaries(TODAY_RULE, 2)).toBe(true)
    expect(workspaceVaries({ kind: 'all', filters: [TODAY_RULE, { kind: 'in_workspace', workspaceId: 'x', slug: 'a/b' }] }, 2)).toBe(false)
    expect(workspaceVaries({ kind: 'any', filters: [{ kind: 'in_workspace', workspaceId: 'x' }, { kind: 'in_workspace', workspaceId: 'y' }] }, 2)).toBe(true)
    expect(workspaceVaries({ kind: 'not', filter: { kind: 'in_workspace', workspaceId: 'x' } }, 2)).toBe(true)
  })
})

describe("acting on a row from another workspace", () => {
  function recording(key: string, files: Record<string, string>) {
    const writes: Array<{ path: string; text: string; message: string }> = []
    const backend: Backend = {
      label: key,
      readOnly: false,
      source: sourceOf(files),
      write: async (a) => { writes.push(a); return { sha: 'new-' + a.path } },
      remove: async () => {},
    }
    return { live: new LiveWorkspace(key, backend), writes }
  }

  it("ticks a Shop task from Home's Today by writing Shop's file, and only that", async () => {
    const home = recording('owner/home', homeFiles())
    const shop = recording('owner/shop', shopFiles)
    await Promise.all([home.live.ensure(), shop.live.ensure()])
    const lives = new Map([['owner/home', home.live], ['owner/shop', shop.live]])
    const sources: Source[] = [...lives].map(([key, l]) => ({ key, ws: l.ws }))

    const r = resolveSmartList(home.live.ws!, 'today-id', NOW, sources)
    const row = r.candidates.find((c) => c.task.title === 'Pack the blue bowls')!
    expect(row.place?.key).toBe('owner/shop')

    const write = toggleWhereItLives((k) => lives.get(k) ?? null, row.place!.key, row.pageId, row.task, 'done', NOW, 'web-test')
    expect(write).not.toBeNull()
    await write

    expect(home.writes).toEqual([])
    expect(shop.writes).toHaveLength(1)
    expect(shop.writes[0]!.path).toBe('pages/orders.md')
    expect(shop.writes[0]!.message).toBe('Complete Pack the blue bowls')
    expect(shop.writes[0]!.text).toMatch(/- \[x\] Pack the blue bowls \^s1 .*done:2026-12-20/)
    // The other lines of that file are as they were.
    expect(shop.writes[0]!.text).toContain('- [~] Glaze the mugs ^s2')

    // And Home's Today now sees it finished, under Done, still from Shop.
    const after = resolveSmartList(home.live.ws!, 'today-id', NOW, [...lives].map(([key, l]) => ({ key, ws: l.ws })))
    expect(titles(after.candidates)).not.toContain('Pack the blue bowls')
  })

  it('finds which workspace an editor opened from a row should write to', async () => {
    const sources = await both()
    expect(ownerOfPage(sources, 'owner/home', 's-orders')).toBe('owner/shop')
    expect(ownerOfPage(sources, 'owner/home', 'h-inbox')).toBe('owner/home')
    expect(ownerOfPage(sources, 'owner/home', 'nowhere')).toBeNull()
  })
})
