import { useCallback, useLayoutEffect, useRef, useState } from 'react'
import type { WheelEvent } from 'react'

/**
 * A row of chips that scrolls sideways when it does not fit, the phone's `horizontalFadingEdge`:
 * the edge dissolves only while there is something past it (`canScrollForward`, not "overflows"),
 * so a row that fits never fades its last chip, and one scrolled to its end stops fading. A mouse
 * wheel scrolls it too — a laptop has no thumb to swipe with.
 */
export function useFadeRow<T extends HTMLElement>() {
  const ref = useRef<T>(null)
  const [edges, setEdges] = useState({ before: false, after: false })
  const measure = useCallback(() => {
    const el = ref.current
    if (!el) return
    const before = el.scrollLeft > 1
    const after = el.scrollLeft + el.clientWidth < el.scrollWidth - 1
    setEdges((e) => (e.before === before && e.after === after ? e : { before, after }))
  }, [])
  useLayoutEffect(() => {
    const el = ref.current
    if (!el) return
    measure()
    const ro = new ResizeObserver(measure)
    ro.observe(el)
    el.addEventListener('scroll', measure, { passive: true })
    return () => { ro.disconnect(); el.removeEventListener('scroll', measure) }
  }, [measure])
  const onWheel = (e: WheelEvent<T>) => {
    const el = ref.current
    if (!el || el.scrollWidth <= el.clientWidth || Math.abs(e.deltaX) > Math.abs(e.deltaY)) return
    el.scrollLeft += e.deltaY
  }
  const className = [edges.before && 'fade-before', edges.after && 'fade-after'].filter(Boolean).join(' ')
  return { ref, className, onWheel }
}
