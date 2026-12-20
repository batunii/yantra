import { useLayoutEffect, useMemo, useRef } from 'react'
import type { CSSProperties } from 'react'
import { hasAnything, parseCapture } from '../schedule/captureParse'
import type { CaptureKind, CaptureOptions } from '../schedule/captureParse'
import { captureClock } from '../schedule/schedule'
import { defaultLabelColour, SWATCHES } from '../workspace/rowFacts'
import './schedule.css'

/**
 * The capture field, tinting what it has understood (`CaptureHighlight.kt`).
 *
 * This is the safety half of reading dates out of typing: "buy milk tomorrow" losing its last word
 * would be alarming; the same word tinted as you type says *this became a date, and it will not be
 * in the title* — while it can still be edited away. A label wears the colour it is about to
 * become. The text is only coloured, never changed, so the caret stays exactly where it was put.
 *
 * Drawn as a mirror under a transparent-ink input, kept scrolled with it.
 */
export function CaptureField({ value, onChange, placeholder, label, options, labelColours }: {
  value: string
  onChange: (v: string) => void
  placeholder: string
  label: string
  /** What the line will really be parsed against; defaults to today, now, no lists. */
  options?: CaptureOptions
  /** Lowercased label name to stored colour, so a tag you already use wears its own. */
  labelColours?: Map<string, number>
}) {
  const input = useRef<HTMLInputElement>(null)
  const mirror = useRef<HTMLDivElement>(null)
  const parsed = useMemo(() => parseCapture(value, options ?? { ...captureClock(), newLists: false }), [value, options])
  const spans = hasAnything(parsed) ? parsed.spans : []

  const sync = () => { if (mirror.current && input.current) mirror.current.scrollLeft = input.current.scrollLeft }
  useLayoutEffect(sync)

  const pieces: Array<{ text: string; kind?: CaptureKind }> = []
  let at = 0
  for (const s of spans) {
    if (s.start > at) pieces.push({ text: value.slice(at, s.start) })
    pieces.push({ text: value.slice(s.start, s.end), kind: s.kind })
    at = s.end
  }
  if (at < value.length) pieces.push({ text: value.slice(at) })

  return (
    <div className="capture-field">
      <div className="capture-mirror" ref={mirror} aria-hidden>
        {pieces.map((p, i) => p.kind
          ? <span key={i} className={`cap-${p.kind}`} style={p.kind === 'label' ? tint(p.text.slice(1), labelColours) : undefined}>{p.text}</span>
          : <span key={i}>{p.text}</span>)}
      </div>
      <input
        ref={input}
        className={spans.length ? 'tinted' : undefined}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        onScroll={sync}
        onSelect={sync}
        onKeyUp={sync}
        placeholder={placeholder}
        aria-label={label}
        spellCheck={false}
      />
    </div>
  )
}

function tint(name: string, colours?: Map<string, number>): CSSProperties {
  const stored = colours?.get(name.trim().toLowerCase()) ?? defaultLabelColour(name)
  const s = SWATCHES.find((x) => x.light === stored || x.dark === stored)
  const css = (v: number) => '#' + (v & 0xFFFFFF).toString(16).padStart(6, '0')
  return { '--hue-l': css(s ? s.light : stored), '--hue-d': css(s ? s.dark : stored) } as CSSProperties
}
