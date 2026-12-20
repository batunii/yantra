import { useLayoutEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'

/**
 * The hand-drawn pen, for the two things Android draws with it: the strike through a finished
 * task's title (`TitleStrike`) and the `<u>underline</u>` mark (`InlineMarks`), which is the same
 * path moved under the words.
 *
 * Drawn from the text's own layout — `getClientRects()`, one rect per line the words reach — so it
 * follows a wrap the way the phone's does from `TextLayoutResult`. Each line's wobble is seeded from
 * stable things (the task id, or the words and the line), never from anything that changes on a
 * re-render, so a line does not shimmer.
 *
 * Children mark what to draw with `data-pen="strike"` or `data-pen="underline"`.
 */
export function Penned({ children, className, as = 'div', seed = '', animate = false, pen = true }: {
  children: ReactNode
  className?: string
  as?: 'div' | 'span'
  /** Seeds the strike: the task id. */
  seed?: string
  /** Draw the strike in (the line travelling down the title), rather than appear already drawn. */
  animate?: boolean
  /** False skips measuring altogether — most rows have nothing to draw. */
  pen?: boolean
}) {
  const box = useRef<HTMLElement>(null)
  const [strokes, setStrokes] = useState<Stroke[]>([])

  useLayoutEffect(() => {
    const el = box.current
    if (!el || !pen) { setStrokes([]); return }
    const measure = () => setStrokes(measureStrokes(el, seed))
    measure()
    const ro = new ResizeObserver(measure)
    ro.observe(el)
    let live = true
    void document.fonts?.ready.then(() => { if (live) measure() })
    return () => { live = false; ro.disconnect() }
  }, [children, seed, pen])

  const Tag = as
  return (
    <Tag ref={box as never} className={['penned', className].filter(Boolean).join(' ')}>
      {children}
      {strokes.length > 0 && (
        <svg className="pen-layer" aria-hidden focusable="false">
          {strokes.map((s, i) => (
            <path
              key={s.key}
              d={s.d}
              pathLength={1}
              className={s.kind === 'strike' ? (animate ? 'pen-strike drawing' : 'pen-strike') : 'pen-under'}
              style={s.kind === 'strike' && animate ? {
                animationDelay: `${STRIKE_DELAY_MS + (STRIKE_MS / s.of) * s.line}ms`,
                animationDuration: `${STRIKE_MS / s.of}ms`,
              } : undefined}
              data-i={i}
            />
          ))}
        </svg>
      )}
    </Tag>
  )
}

/** `YantraCheckbox.Timing`: the strike draws in 280 ms, 140 ms after the tick. */
export const STRIKE_MS = 280
export const STRIKE_DELAY_MS = 140

interface Stroke { key: string; kind: 'strike' | 'underline'; d: string; line: number; of: number }

function measureStrokes(box: HTMLElement, seed: string): Stroke[] {
  const marks = box.querySelectorAll<HTMLElement>('[data-pen]')
  if (marks.length === 0) return []
  const origin = box.getBoundingClientRect()
  const out: Stroke[] = []
  marks.forEach((mark, m) => {
    const kind = mark.dataset.pen === 'strike' ? 'strike' : 'underline'
    // A clamped title still reports the lines it cut; only what is visible is struck.
    const clip = (mark.closest('.title') ?? mark).getBoundingClientRect()
    const lines = mergeLines(textRects(mark)).filter((r) => r.top < clip.bottom - 2)
    const size = parseFloat(getComputedStyle(mark).fontSize) || 15
    lines.forEach((r, i) => {
      const left = r.left - origin.left
      const width = Math.max(0, Math.min(r.right, clip.right) - r.left)
      if (width < 2) return
      // The strike runs through the middle of the lowercase letters; the underline 2.5 px under the
      // baseline. Both estimated from the font size inside the line's own box.
      const baseline = r.top - origin.top + (r.height + size * 0.72) / 2
      const y = kind === 'strike' ? baseline - size * 0.27 : baseline + 3.5
      const s = kind === 'strike' ? `${seed}#${i}` : `${mark.textContent ?? ''}#${i}`
      out.push({ key: `${m}:${i}`, kind, d: penPath(s, left, width, y), line: i, of: lines.length })
    })
  })
  return out
}

/** The rects of the text inside [el], one per line fragment. */
function textRects(el: HTMLElement): DOMRect[] {
  const range = document.createRange()
  range.selectNodeContents(el)
  return [...range.getClientRects()].filter((r) => r.width > 0 && r.height > 0)
}

/** Fragments on the same line, joined — a bold word inside a title is still one line of pen. */
function mergeLines(rects: DOMRect[]): Array<{ left: number; right: number; top: number; height: number }> {
  const out: Array<{ left: number; right: number; top: number; height: number }> = []
  for (const r of rects) {
    const same = out.find((o) => Math.abs(o.top + o.height / 2 - (r.top + r.height / 2)) < r.height / 2)
    if (same) {
      same.left = Math.min(same.left, r.left)
      same.right = Math.max(same.right, r.right)
    } else out.push({ left: r.left, right: r.right, top: r.top, height: r.height })
  }
  return out
}

/**
 * `inkStrikePath`: three or four quadratic segments with a little vertical wobble, seeded so the
 * same task always gets the same line.
 */
export function penPath(seed: string, x0: number, width: number, midY: number): string {
  const rnd = mulberry(hash(seed))
  const jy = () => midY + (rnd() - 0.5) * 5
  let d = `M${x0.toFixed(1)} ${jy().toFixed(1)}`
  let x = 0
  const segments = 3 + Math.floor(rnd() * 2)
  const step = width / segments
  for (let i = 0; i < segments; i++) {
    const cx = x + step / 2 + (rnd() - 0.5) * step * 0.2
    x += step
    d += ` Q${(x0 + cx).toFixed(1)} ${jy().toFixed(1)} ${(x0 + Math.min(x, width)).toFixed(1)} ${jy().toFixed(1)}`
  }
  return d
}

function hash(s: string): number {
  let h = 0
  for (let i = 0; i < s.length; i++) h = (Math.imul(31, h) + s.charCodeAt(i)) | 0
  return h
}

function mulberry(a: number): () => number {
  return () => {
    a |= 0; a = (a + 0x6D2B79F5) | 0
    let t = Math.imul(a ^ (a >>> 15), 1 | a)
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}
