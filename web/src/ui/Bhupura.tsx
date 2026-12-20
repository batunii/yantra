import { useLayoutEffect, useRef } from 'react'

/**
 * The task glyph — `YantraCheckbox.kt`, three states and the choreography between them.
 *
 * OPEN is the bhupura (the gated square) in the neutral ink; IN_PROGRESS adds the accent ring with
 * a faint fill inside the frame; DONE is the bare bindu — the frame is gone. The path is the same
 * 28-unit gate the launcher icon, the widget and the notification draw.
 *
 * The motion only plays on a *transition*, never on first draw: a finished task scrolling into view
 * is already finished. Completing runs the full ~450 ms sequence (frame un-draws, ring traces and
 * collapses, bindu lands at 300 ms on a spring); a second completion within 800 ms of the last runs
 * the short form, so clearing a backlog feels like one sweep; reduced motion is a 200 ms crossfade.
 */

const PATH =
  'M8 4 L11 4 L11 2 L17 2 L17 4 L20 4 Q24 4 24 8 L24 11 L26 11 L26 17 L24 17 L24 20 ' +
  'Q24 24 20 24 L17 24 L17 26 L11 26 L11 24 L8 24 Q4 24 4 20 L4 17 L2 17 L2 11 L4 11 L4 8 ' +
  'Q4 4 8 4 Z'

export type MarkState = 'open' | 'in_progress' | 'done'

/** `Timing`, the single source of the choreography. */
const T = {
  frameUndraw: 280, frameDelay: 40, ringTrace: 220, ringCollapse: 180,
  binduDelay: 300, reduced: 200, bulkWindow: 800,
}

/** App-wide, like `LocalCompletionTempo`: "am I clearing a backlog" is about the hand, not the list. */
let lastCompletionAt = 0
function registerAndCheckBulk(): boolean {
  const now = Date.now()
  const bulk = now - lastCompletionAt < T.bulkWindow
  lastCompletionAt = now
  return bulk
}

export const reducedMotion = () =>
  typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches

/** The bindu's spring (dampingRatio 0.5, medium stiffness), as an overshooting ease. */
const SPRING = 'cubic-bezier(0.34, 1.9, 0.5, 1)'

/**
 * `frame` tints the outline for priority (crimson High, amber Medium), as the phone's `TaskGlyph`
 * does on task rows; the ring and the bindu keep the accent.
 */
export function Bhupura({ state, size = 22, frame }: { state: MarkState; size?: number; frame?: string }) {
  const was = useRef<MarkState | null>(null)
  const gate = useRef<SVGPathElement>(null)
  const ring = useRef<SVGCircleElement>(null)
  const bindu = useRef<SVGCircleElement>(null)

  useLayoutEffect(() => {
    const previous = was.current
    was.current = state
    if (previous === null || previous === state) return
    const g = gate.current, r = ring.current, b = bindu.current
    if (!g || !r || !b || typeof g.animate !== 'function') return
    play(previous, state, g, r, b)
  }, [state])

  // 2dp at a 26dp glyph, in the 28-unit space.
  const stroke = (2 * 28) / size
  const done = state === 'done'
  return (
    <svg className="glyph" width={size} height={size} viewBox="0 0 28 28" aria-hidden focusable="false">
      <path
        ref={gate}
        d={PATH}
        pathLength={1}
        fill="none"
        stroke={frame ?? 'var(--frame)'}
        strokeWidth={stroke}
        strokeLinejoin="round"
        strokeLinecap="round"
        strokeDasharray="1"
        strokeDashoffset={done ? 1 : 0}
      />
      <circle
        ref={ring}
        className="glyph-ring"
        cx="14" cy="14" r="7.5"
        pathLength={1}
        fill="var(--accent)"
        fillOpacity={state === 'in_progress' ? 0.18 : 0}
        stroke="var(--accent)"
        strokeWidth={stroke}
        strokeDasharray="1"
        strokeDashoffset={state === 'in_progress' ? 0 : 1}
      />
      <circle
        ref={bindu}
        className="glyph-bindu"
        cx="14" cy="14" r="3.6"
        fill="var(--accent)"
        style={{ transform: done ? 'scale(1)' : 'scale(0)' }}
      />
    </svg>
  )
}

function play(from: MarkState, to: MarkState, g: SVGPathElement, r: SVGCircleElement, b: SVGCircleElement) {
  const reduced = reducedMotion()
  const anim = (el: Element, frames: Keyframe[], o: KeyframeAnimationOptions) =>
    el.animate(frames, { fill: 'backwards', easing: 'cubic-bezier(0.2, 0, 0, 1)', ...o })
  const binduFrom = from === 'done' ? 1 : 0

  if (to === 'done') {
    if (reduced) {
      anim(g, [{ opacity: 1, strokeDashoffset: 0 }, { opacity: 0, strokeDashoffset: 0 }], { duration: T.reduced })
      anim(b, [{ opacity: 0, transform: 'scale(1)' }, { opacity: 1, transform: 'scale(1)' }], { duration: T.reduced })
      return
    }
    const ringStart = from === 'in_progress' ? 1 : 0
    if (registerAndCheckBulk()) {
      // The short form: a quick pen flick down the list.
      anim(g, [{ strokeDashoffset: 0 }, { strokeDashoffset: 1 }], { duration: 120 })
      if (ringStart) anim(r, [{ strokeDashoffset: 0, fillOpacity: 0.18 }, { strokeDashoffset: 1, fillOpacity: 0 }], { duration: 120 })
      anim(b, [{ transform: 'scale(0)' }, { transform: 'scale(1)' }], { duration: 320, delay: 60, easing: SPRING })
      return
    }
    anim(g, [{ strokeDashoffset: 0 }, { strokeDashoffset: 1 }], { duration: T.frameUndraw, delay: T.frameDelay })
    // The ring traces round, then collapses into the centre as the bindu lands.
    anim(r, [
      { strokeDashoffset: 1 - ringStart, fillOpacity: 0.18 * ringStart, transform: 'rotate(-90deg) scale(1)', offset: 0 },
      { strokeDashoffset: 0, fillOpacity: 0.18, transform: 'rotate(-90deg) scale(1)', offset: T.ringTrace / (T.ringTrace + T.ringCollapse) },
      { strokeDashoffset: 1, fillOpacity: 0, transform: 'rotate(-90deg) scale(0.62)', offset: 1 },
    ], { duration: T.ringTrace + T.ringCollapse })
    anim(b, [{ transform: 'scale(0)' }, { transform: 'scale(1)' }], { duration: 420, delay: T.binduDelay, easing: SPRING })
    return
  }

  if (to === 'in_progress') {
    anim(r, [{ strokeDashoffset: 1, fillOpacity: 0 }, { strokeDashoffset: 0, fillOpacity: 0.18 }], { duration: reduced ? T.reduced : 320 })
    if (from === 'done') {
      anim(g, [{ strokeDashoffset: 1 }, { strokeDashoffset: 0 }], { duration: reduced ? T.reduced : 250 })
      anim(b, [{ transform: 'scale(1)', opacity: 1 }, { transform: 'scale(1)', opacity: 0 }], { duration: 150 })
    }
    return
  }

  // Back to open: the frame redraws, everything inside goes.
  anim(g, [{ strokeDashoffset: from === 'done' ? 1 : 0 }, { strokeDashoffset: 0 }], { duration: reduced ? T.reduced : 250 })
  if (from === 'in_progress') anim(r, [{ strokeDashoffset: 0, fillOpacity: 0.18 }, { strokeDashoffset: 1, fillOpacity: 0 }], { duration: 200 })
  if (binduFrom) anim(b, [{ transform: 'scale(1)', opacity: 1 }, { transform: 'scale(1)', opacity: 0 }], { duration: 150 })
}
