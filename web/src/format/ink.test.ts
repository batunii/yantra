import { describe, expect, it } from 'vitest'
import {
  CHALK, GRAPHITE, decodeInk, decodeSidecar, decodeStroke, displayOrder, outlinePath, pageBreaks, previewWindow,
  readHeader, strokeColor, PAGE_HEIGHT_DU,
} from './ink'
import type { InkStroke } from './ink'
import androidIndex from '../../../conformance/ink/android/android-index.json'
import iosDecoded from '../../../conformance/ink/ios/android-decoded.json'

/** What androidx.ink read back from a blob, as `InkInteropFixturesTest` wrote it down. */
interface Expected {
  colorArgb: number
  size: number
  toolType: string
  hasPressure: boolean
  hasTilt: boolean
  hasOrientation: boolean
  x: number[]
  y: number[]
  tMillis: number[]
  pressure: number[]
  tilt: number[]
  orientation: number[]
}

// No @types/node in this project: the fixtures are binary, and fs is only needed by the tests.
const fs = (await import('node:fs' as string)) as { readFileSync(p: URL): Uint8Array }
const fixture = (rel: string) => new Uint8Array(fs.readFileSync(new URL(`../../../conformance/ink/${rel}`, import.meta.url)))
const json = (rel: string) => JSON.parse(new TextDecoder().decode(fixture(rel))) as Expected

/** An `.ink` file made of these blobs — `InkSidecar.encode`. */
function sidecar(blobs: Uint8Array[]): Uint8Array {
  const out = new Uint8Array(4 + blobs.reduce((n, b) => n + 4 + b.length, 0))
  const dv = new DataView(out.buffer)
  dv.setInt32(0, blobs.length)
  let at = 4
  for (const b of blobs) { dv.setInt32(at, b.length); out.set(b, at + 4); at += 4 + b.length }
  return out
}

function matches(s: InkStroke, e: Expected) {
  expect(s.header.color >>> 0).toBe(e.colorArgb >>> 0)
  expect(Math.fround(s.header.size)).toBe(Math.fround(e.size))
  expect('InputToolType.' + s.toolType.toUpperCase()).toBe(e.toolType)
  expect(Array.from(s.x)).toEqual(e.x.map(Math.fround))
  expect(Array.from(s.y)).toEqual(e.y.map(Math.fround))
  Array.from(s.t).forEach((t, i) => expect(Math.abs(t * 1000 - e.tMillis[i]!)).toBeLessThanOrEqual(1))
  expect(s.pressure !== null).toBe(e.hasPressure)
  if (s.pressure) expect(Array.from(s.pressure)).toEqual(e.pressure.map(Math.fround))
  expect(s.tilt !== null).toBe(e.hasTilt)
  if (s.tilt) expect(Array.from(s.tilt)).toEqual(e.tilt.map(Math.fround))
  expect(s.orientation !== null).toBe(e.hasOrientation)
  if (s.orientation) expect(Array.from(s.orientation)).toEqual(e.orientation.map(Math.fround))
}

describe('ink blobs written by androidx.ink', () => {
  for (const name of androidIndex as string[]) {
    it(`reads ${name} as Android read it back`, async () => {
      const s = await decodeStroke(fixture(`android/${name}.blob`))
      expect(s).not.toBeNull()
      matches(s!, json(`android/${name}.json`))
      expect(s!.header.v).toBe(2)
      expect(s!.header.unit).toBe('du1000')
    })
  }
})

describe('ink blobs written by the iOS encoder', () => {
  for (const [name, expected] of Object.entries(iosDecoded as Record<string, Expected>)) {
    it(`reads ${name} as Android read it`, async () => {
      matches((await decodeStroke(fixture(`ios/${name}.blob`)))!, expected)
      matches((await decodeStroke(fixture(`ios/${name}.android.blob`)))!, expected)
    })
  }
})

describe('the .ink container', () => {
  it('reads every stroke, in order', async () => {
    const names = androidIndex as string[]
    const file = sidecar(names.map((n) => fixture(`android/${n}.blob`)))
    expect(decodeSidecar(file)).toHaveLength(names.length)
    const strokes = await decodeInk(file)
    expect(strokes.map((s) => s.x[0])).toEqual(names.map((n) => Math.fround(json(`android/${n}.json`).x[0]!)))
  })

  it('drops a v1 pixel stroke and an unreadable one, keeping the rest', async () => {
    const header = new TextEncoder().encode('{"family":"pressure_pen","color":4280492316,"size":4.0,"epsilon":0.1}')
    const v1 = new Uint8Array(4 + header.length + 20)
    new DataView(v1.buffer).setInt32(0, header.length)
    v1.set(header, 4)
    expect(readHeader(v1).header.v).toBe(1)
    expect(await decodeStroke(v1)).toBeNull()
    const broken = fixture('android/dot.blob').slice(0, 60)
    const strokes = await decodeInk(sidecar([v1, fixture('android/dot.blob'), broken]))
    expect(strokes).toHaveLength(1)
  })

  it('refuses a truncated container', () => {
    const file = sidecar([fixture('android/dot.blob')])
    expect(() => decodeSidecar(file.slice(0, file.length - 3))).toThrow()
  })
})

describe('drawing', () => {
  it('marks graphite and chalk as the theme ink, and forces the highlighter translucent', async () => {
    expect(strokeColor({ family: 'pressure_pen', color: GRAPHITE, size: 2, epsilon: 0.1, v: 2, unit: 'du1000' }).theme).toBe(true)
    expect(strokeColor({ family: 'marker', color: CHALK, size: 2, epsilon: 0.1, v: 2, unit: 'du1000' }).theme).toBe(true)
    const red = strokeColor({ family: 'pressure_pen', color: 0xffe24b4a, size: 2, epsilon: 0.1, v: 2, unit: 'du1000' })
    expect(red).toEqual({ theme: false, rgb: '#e24b4a', alpha: 1 })
    const hi = strokeColor({ family: 'highlighter', color: 0xffffd400, size: 9, epsilon: 0.1, v: 2, unit: 'du1000' })
    expect(hi.alpha).toBeCloseTo(0x59 / 255)
    expect(hi.theme).toBe(false)
  })

  it('puts highlighters under the pen, keeping draw order within each', async () => {
    const pen = (await decodeStroke(fixture('android/stylus-pen.blob')))!
    const hi = (await decodeStroke(fixture('android/highlighter.blob')))!
    const dot = (await decodeStroke(fixture('android/dot.blob')))!
    expect(displayOrder([pen, hi, dot])).toEqual([hi, pen, dot])
  })

  it('crops to the ink, padded, the full page wide', async () => {
    const dot = (await decodeStroke(fixture('android/dot.blob')))!
    const w = previewWindow([dot])!
    expect(w.top).toBeCloseTo(dot.y[0]! - dot.header.size / 2 - 24, 3)
    expect(w.height).toBeCloseTo(dot.header.size + 48, 3)
    expect(previewWindow([])).toBeNull()
  })

  it('finds the page folds a window crosses', () => {
    expect(pageBreaks(0, 1000)).toEqual([])
    expect(pageBreaks(1000, 2000)).toEqual([PAGE_HEIGHT_DU, 2 * PAGE_HEIGHT_DU])
  })

  it('outlines a pen stroke and a single dot', async () => {
    const pen = (await decodeStroke(fixture('android/stylus-pen.blob')))!
    expect(outlinePath(pen)).toMatch(/^M[\d.]+ [\d.]+a/)
    const dot = (await decodeStroke(fixture('android/dot.blob')))!
    expect(outlinePath(dot).match(/M/g)).toHaveLength(1)
  })
})
