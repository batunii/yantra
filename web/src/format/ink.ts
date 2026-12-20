/**
 * Reading a sketch: `pages/<id>.ink`, read-only.
 *
 * Two layers, both Android's (`data/ink/StrokeCodec.kt`), with the Swift port in
 * `ios/YantraCore/Sources/YantraCore/InkSidecar.swift` and `InkBlob.swift` as the readable copy:
 *
 * ```
 * .ink file   int32 BE count, then per stroke: int32 BE length + blob     (DataOutputStream)
 * blob        int32 BE headerLength
 *             header   compact JSON {"family","color":<uint32 ARGB>,"size","epsilon","v":2,"unit":"du1000"}
 *             gzip(ink.proto.CodedStrokeInputBatch) to the end of the blob
 * ```
 *
 * The payload is androidx.ink 1.0.0's own serialised `StrokeInputBatch`:
 *
 * ```
 * CodedNumericRun       1 deltas packed sint32 · 2 scale float [default 1] · 3 offset float
 * CodedStrokeInputBatch 1 x · 2 y · 3 elapsed_time_seconds · 4 pressure · 5 tilt · 6 orientation
 *                       (all CodedNumericRun) · 7 tool_type enum · 8 stroke_unit_length_in_centimeters
 *                       float · 9 noise_seed fixed32 · 11 barrel_twist CodedNumericRun
 * value[i] = offset + scale · Σ deltas[0…i]
 * ```
 *
 * Coordinates are document units: 1000 across an A4-proportioned page, whatever screen drew them.
 * A blob with no `v` is a v1 pixel stroke, whose numbers mean nothing without the width of the
 * screen it was drawn on; Android drops those on read, and so does this.
 *
 * Nothing here writes. The web shows sketches; it does not draw them.
 */

export const PAGE_WIDTH_DU = 1000
export const PAGE_HEIGHT_DU = PAGE_WIDTH_DU * Math.SQRT2
/** Doc-space padding kept above and below the ink in a page preview — Android's `INK_CONTENT_PAD`. */
export const INK_CONTENT_PAD = 24

export const FAMILY_PRESSURE_PEN = 'pressure_pen'
export const FAMILY_MARKER = 'marker'
export const FAMILY_HIGHLIGHTER = 'highlighter'
/** Highlighters tint, never cover: forced to this alpha whatever swatch was picked. */
export const HIGHLIGHTER_ALPHA = 0x59
/** The two theme-native inks: stored as drawn, swapped with the paper at render time. */
export const GRAPHITE = 0xff23211c
export const CHALK = 0xfff1eee7

export interface InkHeader {
  family: string
  /** ARGB, unsigned. */
  color: number
  size: number
  epsilon: number
  v: number
  unit: string
}

export type ToolType = 'unknown' | 'mouse' | 'touch' | 'stylus'

export interface InkStroke {
  header: InkHeader
  x: Float32Array
  y: Float32Array
  /** Seconds since the stroke began. */
  t: Float32Array
  /** 0…1, or null when the device reported none. */
  pressure: Float32Array | null
  tilt: Float32Array | null
  orientation: Float32Array | null
  toolType: ToolType
}

export class InkFormatError extends Error {}

// MARK: - container

function int32BE(b: Uint8Array, at: number): number {
  if (at + 4 > b.length) throw new InkFormatError('truncated')
  return ((b[at]! << 24) | (b[at + 1]! << 16) | (b[at + 2]! << 8) | b[at + 3]!) | 0
}

/** The stroke blobs of an `.ink` file, in draw order. */
export function decodeSidecar(bytes: Uint8Array): Uint8Array[] {
  const n = int32BE(bytes, 0)
  if (n < 0) throw new InkFormatError('negative stroke count')
  const out: Uint8Array[] = []
  let at = 4
  for (let i = 0; i < n; i++) {
    const len = int32BE(bytes, at)
    at += 4
    if (len < 0 || at + len > bytes.length) throw new InkFormatError('truncated')
    out.push(bytes.subarray(at, at + len))
    at += len
  }
  return out
}

/** A blob's brush, and where its gzip payload starts. */
export function readHeader(blob: Uint8Array): { header: InkHeader; payloadStart: number } {
  const n = int32BE(blob, 0)
  if (n < 0 || 4 + n > blob.length) throw new InkFormatError('bad header')
  let obj: Record<string, unknown>
  try {
    obj = JSON.parse(new TextDecoder().decode(blob.subarray(4, 4 + n))) as Record<string, unknown>
  } catch {
    throw new InkFormatError('bad header')
  }
  const { family, color, size, epsilon } = obj
  if (typeof family !== 'string' || typeof color !== 'number' || typeof size !== 'number' || typeof epsilon !== 'number') {
    throw new InkFormatError('bad header')
  }
  // Absent `v` is v1: Kotlin declares v1's values as the defaults and omits defaults.
  const v = typeof obj.v === 'number' ? obj.v : 1
  const unit = typeof obj.unit === 'string' ? obj.unit : 'px'
  return { header: { family, color: color >>> 0, size, epsilon, v, unit }, payloadStart: 4 + n }
}

// MARK: - gzip

async function gunzip(bytes: Uint8Array): Promise<Uint8Array> {
  if (bytes.length < 18 || bytes[0] !== 0x1f || bytes[1] !== 0x8b) throw new InkFormatError('bad gzip')
  const stream = new Blob([bytes.slice()]).stream().pipeThrough(new DecompressionStream('gzip'))
  try {
    return new Uint8Array(await new Response(stream).arrayBuffer())
  } catch {
    throw new InkFormatError('bad gzip')
  }
}

// MARK: - protobuf

class Reader {
  i = 0
  constructor(readonly b: Uint8Array) {}
  get atEnd() { return this.i >= this.b.length }
  byte(): number {
    if (this.i >= this.b.length) throw new InkFormatError('truncated proto')
    return this.b[this.i++]!
  }
  /** Varints here never need more than 53 bits: lengths, tags, enums and 32-bit zigzags. */
  varint(): number {
    let v = 0, mul = 1
    for (let k = 0; k < 10; k++) {
      const b = this.byte()
      v += (b & 0x7f) * mul
      if (b < 0x80) return v
      mul *= 128
    }
    throw new InkFormatError('varint too long')
  }
  fixed32(): number {
    if (this.i + 4 > this.b.length) throw new InkFormatError('truncated proto')
    const v = this.b[this.i]! | (this.b[this.i + 1]! << 8) | (this.b[this.i + 2]! << 16) | (this.b[this.i + 3]! << 24)
    this.i += 4
    return v >>> 0
  }
  float(): number {
    const u = this.fixed32()
    return new DataView(new Uint32Array([u]).buffer).getFloat32(0, true)
  }
  bytes(): Uint8Array {
    const n = this.varint()
    if (this.i + n > this.b.length) throw new InkFormatError('truncated proto')
    const out = this.b.subarray(this.i, this.i + n)
    this.i += n
    return out
  }
  skip(wire: number) {
    if (wire === 0) this.varint()
    else if (wire === 1) { if (this.i + 8 > this.b.length) throw new InkFormatError('truncated proto'); this.i += 8 }
    else if (wire === 2) this.bytes()
    else if (wire === 5) this.fixed32()
    else throw new InkFormatError(`unknown wire type ${wire}`)
  }
}

interface Run { deltas: number[]; scale: number; offset: number }

/** A varint read as a 32-bit zigzag, truncated to 32 bits as the C++ does. */
function zigzag(v: number): number {
  const u = (v % 0x100000000) >>> 0
  return (u >>> 1) ^ -(u & 1)
}

function decodeRun(bytes: Uint8Array): Run {
  const r = new Reader(bytes)
  const run: Run = { deltas: [], scale: 1, offset: 0 }
  while (!r.atEnd) {
    const tag = r.varint()
    const field = Math.floor(tag / 8), wire = tag & 7
    if (field === 1 && wire === 2) {
      const inner = new Reader(r.bytes())
      while (!inner.atEnd) run.deltas.push(zigzag(inner.varint()))
    } else if (field === 1 && wire === 0) run.deltas.push(zigzag(r.varint()))
    else if (field === 2 && wire === 5) run.scale = r.float()
    else if (field === 3 && wire === 5) run.offset = r.float()
    else r.skip(wire)
  }
  return run
}

/**
 * `CodedNumericRunIterator<float>`: `static_cast<float>(offset + (double)scale * cumulative)` —
 * worked in double and rounded to float once, which is what JS numbers and a Float32Array do.
 */
function values(run: Run): Float32Array {
  if (!Number.isFinite(run.scale) || !Number.isFinite(run.offset)) throw new InkFormatError('non-finite scale or offset')
  const out = new Float32Array(run.deltas.length)
  let sum = 0
  for (let i = 0; i < run.deltas.length; i++) {
    sum += run.deltas[i]!
    out[i] = run.offset + run.scale * sum
  }
  return out
}

const TOOLS: ToolType[] = ['unknown', 'mouse', 'touch', 'stylus']

/** Decodes a `CodedStrokeInputBatch` into columns, as the native decoder reads it. */
export function decodeBatch(proto: Uint8Array): Omit<InkStroke, 'header'> {
  const r = new Reader(proto)
  const runs = new Map<number, Run>()
  let tool = 0
  while (!r.atEnd) {
    const tag = r.varint()
    const field = Math.floor(tag / 8), wire = tag & 7
    if (((field >= 1 && field <= 6) || field === 11) && wire === 2) runs.set(field, decodeRun(r.bytes()))
    else if (field === 7 && wire === 0) tool = r.varint()
    else r.skip(wire)
  }
  const col = (f: number) => { const run = runs.get(f); return run ? values(run) : null }
  const x = col(1) ?? new Float32Array(0), y = col(2) ?? new Float32Array(0), t = col(3) ?? new Float32Array(0)
  const p = col(4), tl = col(5), o = col(6)
  const n = x.length
  if (y.length !== n || t.length !== n || [p, tl, o].some((c) => c !== null && c.length !== n)) {
    throw new InkFormatError('runs of different lengths')
  }
  // The native decoder skips an input identical in position and time to the one before it.
  const keep: number[] = []
  for (let k = 0; k < n; k++) {
    const j = keep[keep.length - 1]
    if (j !== undefined && x[j] === x[k] && y[j] === y[k] && t[j] === t[k]) continue
    keep.push(k)
  }
  const pick = (c: Float32Array | null) => (c === null ? null : Float32Array.from(keep, (i) => c[i]!))
  let previous = 0
  for (const i of keep) {
    const v = t[i]!
    if (!Number.isFinite(v) || v < previous) throw new InkFormatError('time must be finite and non-decreasing')
    previous = v
  }
  return {
    x: pick(x)!, y: pick(y)!, t: pick(t)!,
    pressure: pick(p), tilt: pick(tl), orientation: pick(o),
    toolType: TOOLS[tool] ?? 'unknown',
  }
}

/** One stroke, or null for a blob that cannot be placed (a v1 pixel stroke). */
export async function decodeStroke(blob: Uint8Array): Promise<InkStroke | null> {
  const { header, payloadStart } = readHeader(blob)
  if (header.v < 2) return null
  return { header, ...decodeBatch(await gunzip(blob.subarray(payloadStart))) }
}

/**
 * Every stroke in an `.ink` file that can be drawn, in draw order.
 *
 * One unreadable stroke costs that stroke, not the sketch — Android's `decodeOrNull`. A file whose
 * container is broken throws.
 */
export async function decodeInk(bytes: Uint8Array): Promise<InkStroke[]> {
  const blobs = decodeSidecar(bytes)
  const strokes = await Promise.all(blobs.map((b) => decodeStroke(b).catch(() => null)))
  return strokes.filter((s): s is InkStroke => s !== null && s.x.length > 0)
}

// MARK: - drawing

/**
 * The colour a stroke is shown in: graphite and chalk are the theme's ink and swap with the paper,
 * every other colour passes through — `InkTheme.displayColor`. `null` means "the theme's ink",
 * for a renderer that resolves it in CSS. Highlighters are forced to their translucent alpha, as
 * `StrokeCodec.brush` does on read.
 */
export function strokeColor(h: InkHeader): { theme: boolean; rgb: string; alpha: number } {
  let c = h.color >>> 0
  if (h.family === FAMILY_HIGHLIGHTER) c = ((c & 0x00ffffff) | (HIGHLIGHTER_ALPHA << 24)) >>> 0
  const rgb = '#' + (c & 0xffffff).toString(16).padStart(6, '0')
  const alpha = (c >>> 24) / 255
  const opaque = (c | 0xff000000) >>> 0
  return { theme: alpha === 1 && (opaque === GRAPHITE || opaque === CHALK), rgb, alpha }
}

export function isHighlighter(s: InkStroke): boolean {
  return s.header.family === FAMILY_HIGHLIGHTER || (s.header.color >>> 24) < 0xff
}

/** Highlighters under everything else, draw order kept within each layer — `InkTheme.displayStrokes`. */
export function displayOrder(strokes: InkStroke[]): InkStroke[] {
  return [...strokes.filter(isHighlighter), ...strokes.filter((s) => !isHighlighter(s))]
}

/**
 * The window a page preview shows, in document units: the full page width, from just above the
 * topmost ink to just below the lowest — `InkPreview`'s crop and `inkContentHeight`. Brush radius
 * is included so a thick stroke at the edge is not clipped.
 */
export function previewWindow(strokes: InkStroke[]): { top: number; height: number } | null {
  let minY = Infinity, maxY = 0
  for (const s of strokes) {
    const r = s.header.size / 2
    for (let i = 0; i < s.y.length; i++) {
      const y = s.y[i]!
      if (y - r < minY) minY = y - r
      if (y + r > maxY) maxY = y + r
    }
  }
  if (minY === Infinity) return null
  const top = Math.max(0, minY - INK_CONTENT_PAD)
  return { top, height: maxY + INK_CONTENT_PAD - top }
}

/** The page folds the window crosses, as y positions — where one A4 page ends and the next begins. */
export function pageBreaks(top: number, height: number): number[] {
  const out: number[] = []
  for (let k = Math.ceil(top / PAGE_HEIGHT_DU) || 1; k * PAGE_HEIGHT_DU < top + height; k++) {
    if (k * PAGE_HEIGHT_DU > top) out.push(k * PAGE_HEIGHT_DU)
  }
  return out
}

/**
 * A stroke's width at each input, in document units.
 *
 * The marker and highlighter are constant-width. The pressure pen thins with lighter pressure; the
 * exact curve is androidx.ink's stock brush, which lives in native code, so this is a close
 * approximation rather than a port. No pressure reported means full size.
 */
export function widths(s: InkStroke): Float32Array {
  const out = new Float32Array(s.x.length)
  const size = s.header.size
  const pen = s.header.family !== FAMILY_MARKER && s.header.family !== FAMILY_HIGHLIGHTER
  for (let i = 0; i < out.length; i++) {
    const p = pen && s.pressure ? Math.min(1, Math.max(0, s.pressure[i]!)) : 1
    out[i] = pen ? size * (0.55 + 0.6 * p) : size
  }
  return out
}

const f = (v: number) => (Math.round(v * 100) / 100).toString()

/** A plain polyline through the stroke's points, for a constant-width brush drawn with `stroke`. */
export function centerlinePath(s: InkStroke): string {
  let d = `M${f(s.x[0]!)} ${f(s.y[0]!)}`
  if (s.x.length === 1) return d + `L${f(s.x[0]!)} ${f(s.y[0]!)}`
  for (let i = 1; i < s.x.length; i++) d += `L${f(s.x[i]!)} ${f(s.y[i]!)}`
  return d
}

/**
 * A variable-width stroke as one filled outline: a disc at every input and the tangent
 * quadrilateral between each pair, every piece wound the same way so a nonzero fill unions them
 * with no holes where they overlap.
 */
export function outlinePath(s: InkStroke, w: Float32Array = widths(s)): string {
  const parts: string[] = []
  const n = s.x.length
  const disc = (x: number, y: number, r: number) =>
    `M${f(x - r)} ${f(y)}a${f(r)} ${f(r)} 0 1 0 ${f(2 * r)} 0a${f(r)} ${f(r)} 0 1 0 ${f(-2 * r)} 0Z`
  for (let i = 0; i < n; i++) {
    const x = s.x[i]!, y = s.y[i]!, r = w[i]! / 2
    const prev = i > 0 ? { x: s.x[i - 1]!, y: s.y[i - 1]! } : null
    // A disc wherever the line turns or ends; along a straight run the quads already cover it.
    if (i === 0 || i === n - 1 || !prev || turns(s, i)) parts.push(disc(x, y, r))
    if (prev) {
      const pr = w[i - 1]! / 2
      const dx = x - prev.x, dy = y - prev.y
      const len = Math.hypot(dx, dy)
      if (len === 0) continue
      const nx = -dy / len, ny = dx / len
      // Counter-clockwise in SVG's y-down space, matching the discs' sweep.
      const pts = [
        [prev.x + nx * pr, prev.y + ny * pr],
        [x + nx * r, y + ny * r],
        [x - nx * r, y - ny * r],
        [prev.x - nx * pr, prev.y - ny * pr],
      ] as const
      let area = 0
      for (let k = 0; k < 4; k++) {
        const a = pts[k]!, b = pts[(k + 1) % 4]!
        area += a[0] * b[1] - b[0] * a[1]
      }
      const ordered = area > 0 ? [...pts].reverse() : pts
      parts.push('M' + ordered.map((p) => `${f(p[0])} ${f(p[1])}`).join('L') + 'Z')
    }
  }
  return parts.join('')
}

/** Whether the path bends at input `i` enough for the gap between two quads to show. */
function turns(s: InkStroke, i: number): boolean {
  if (i <= 0 || i >= s.x.length - 1) return true
  const ax = s.x[i]! - s.x[i - 1]!, ay = s.y[i]! - s.y[i - 1]!
  const bx = s.x[i + 1]! - s.x[i]!, by = s.y[i + 1]! - s.y[i]!
  const la = Math.hypot(ax, ay), lb = Math.hypot(bx, by)
  if (la === 0 || lb === 0) return true
  return (ax * bx + ay * by) / (la * lb) < 0.999
}
