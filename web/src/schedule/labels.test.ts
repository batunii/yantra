import { describe, expect, it } from 'vitest'
import { decode, encode } from '../format/pageCodec'
import { withTaskPatched } from './schedule'
import { labelNames, labelWord, withLabel, withoutLabel } from './labels'
import type { LoadedPage, Workspace } from '../workspace/workspace'

const text = '---\nid: L\ntype: list\nmodified_at: 2026-01-01T00:00:00Z\n---\n' +
  '- [ ] Water   the plants ^a #home\n- [ ] Call the bank ^b due:2026-12-21 #Errands #home\n'

describe('labels on a task', () => {
  it('reads a typed name the way the phone does', () => {
    expect(labelWord('  #work trips ')).toBe('work-trips')
    expect(labelWord('[[x]]')).toBe('x')
    expect(labelWord('   ')).toBe('')
  })

  it('attaching one changes that line and no other byte', () => {
    const doc = decode(text)
    const next = encode(withTaskPatched(doc, 1, withLabel('reading'), new Date('2026-12-20T10:00:00Z'), 'web-x'))
    const [, , body] = next.split('---\n')
    expect(body).toBe('- [ ] Water   the plants ^a #home\n- [ ] Call the bank ^b due:2026-12-21 #Errands #home #reading\n')
    expect(next).toContain('modified_at: 2026-12-20T10:00:00.000Z\ndevice: web-x\n')
  })

  it('a tag already there, in any case, is not added twice', () => {
    const t = decode(text).blocks[1]
    if (t?.kind !== 'task') throw new Error()
    expect(withLabel('errands')(t)).toBe(t)
  })

  it('detaching takes just that tag off', () => {
    const doc = decode(text)
    const next = encode(withTaskPatched(doc, 1, withoutLabel('errands'), new Date('2026-12-20T10:00:00Z'), 'web-x'))
    expect(next.split('---\n')[2]).toBe('- [ ] Water   the plants ^a #home\n- [ ] Call the bank ^b due:2026-12-21 #home\n')
  })

  it('knows every label in the workspace, registry and lines, once each', () => {
    const doc = decode(text)
    const page: LoadedPage = { id: 'L', path: 'pages/L.md', sha: '', doc }
    const ws: Workspace = {
      name: 'w', pages: new Map([['L', page]]), byPath: new Map([[page.path, page]]), smartLists: new Map(),
      labels: new Map([['errands', 1], ['someday', 2]]),
    }
    expect(labelNames(ws)).toEqual(['Errands', 'home', 'someday'])
  })
})
