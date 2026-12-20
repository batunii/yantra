import { useEffect, useMemo, useState } from 'react'
import type { Workspace } from '../workspace/workspace'
import {
  FAMILY_HIGHLIGHTER, FAMILY_MARKER, PAGE_WIDTH_DU, centerlinePath, decodeInk, displayOrder, outlinePath, pageBreaks,
  previewWindow, strokeColor,
} from '../format/ink'
import type { InkStroke } from '../format/ink'
import './ink.css'

/**
 * A sketch on a page, read-only: Android's `InkPreview`.
 *
 * The full page width, cropped from just above the topmost ink to just below the lowest, on no
 * background — so it sits on the page like handwriting rather than in a card. A sketch that runs
 * over several pages shows them all, one under the other, with a faint line at each fold.
 *
 * The `.ink` file is fetched only when a page that holds it is drawn, and kept by blob sha: a sha
 * names its bytes forever, so the cache can never be stale, and an edit elsewhere in the page does
 * not fetch the sketch again.
 */
export function InkView({ ws, id }: { ws: Workspace; id: string }) {
  const path = `pages/${id}.ink`
  const sha = ws.files?.get(path)
  const source = ws.source
  const [state, setState] = useState<{ sha: string; strokes?: InkStroke[]; error?: string } | null>(null)

  useEffect(() => {
    if (!sha || !source?.readBytes) return
    let live = true
    load(source.readBytes.bind(source), path, sha).then(
      (strokes) => live && setState({ sha, strokes }),
      (e: unknown) => live && setState({ sha, error: e instanceof Error ? e.message : String(e) }),
    )
    return () => { live = false }
  }, [sha, source, path])

  if (!source?.readBytes) return <p className="placeholder mono">sketch — not available here</p>
  if (!sha) return <p className="placeholder mono">sketch — file not found</p>
  if (!state || state.sha !== sha) return <p className="placeholder mono ink-loading">Loading sketch…</p>
  if (state.error) return <p className="placeholder mono">sketch could not be read</p>
  return <InkDrawing strokes={state.strokes!} />
}

const cache = new Map<string, Promise<InkStroke[]>>()

function load(read: (path: string, sha: string) => Promise<Uint8Array>, path: string, sha: string): Promise<InkStroke[]> {
  let p = cache.get(sha)
  if (!p) {
    p = read(path, sha).then(decodeInk)
    // A failed read is not remembered: the next look tries again.
    p.catch(() => cache.delete(sha))
    cache.set(sha, p)
  }
  return p
}

export function InkDrawing({ strokes }: { strokes: InkStroke[] }) {
  const drawn = useMemo(() => displayOrder(strokes).map(shapeOf), [strokes])
  const crop = useMemo(() => previewWindow(strokes), [strokes])
  if (!crop) return <p className="placeholder mono">empty sketch</p>
  const { top, height } = crop
  return (
    <svg
      className="ink-view"
      viewBox={`0 ${top} ${PAGE_WIDTH_DU} ${height}`}
      style={{ aspectRatio: `${PAGE_WIDTH_DU} / ${height}` }}
      role="img"
      aria-label="Sketch"
    >
      {pageBreaks(top, height).map((y) => (
        <line key={y} className="ink-fold" x1={0} x2={PAGE_WIDTH_DU} y1={y} y2={y} vectorEffect="non-scaling-stroke" />
      ))}
      {drawn.map((s, i) => (
        <path key={i} d={s.d} style={s.style} />
      ))}
    </svg>
  )
}

/** The theme's own ink, resolved in CSS so it follows the paper: graphite on light, chalk on dark. */
const THEME_INK = 'var(--ink-theme)'

function shapeOf(s: InkStroke): { d: string; style: React.CSSProperties } {
  const c = strokeColor(s.header)
  const color = c.theme ? THEME_INK : c.rgb
  const family = s.header.family
  if (family === FAMILY_HIGHLIGHTER || family === FAMILY_MARKER) {
    // Constant width: one stroked line, so a translucent highlighter does not darken where it
    // overlaps itself.
    return {
      d: centerlinePath(s),
      style: {
        fill: 'none', stroke: color, strokeWidth: s.header.size, strokeOpacity: c.alpha,
        strokeLinecap: 'round', strokeLinejoin: 'round',
      },
    }
  }
  return { d: outlinePath(s), style: { fill: color, fillOpacity: c.alpha, fillRule: 'nonzero' } }
}
