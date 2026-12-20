import qrcode from 'qrcode-generator'
import { useMemo } from 'react'

/**
 * A QR code as one SVG path — no canvas, no data: URL, no innerHTML, so it needs nothing the
 * Content-Security-Policy does not already allow.
 *
 * Always dark modules on a light square, whatever the theme: phone scanners read inverted codes
 * badly, and the code is the one thing on the page that has to work first time.
 */
export function Qr({ text, size = 232, label }: { text: string; size?: number; label: string }) {
  const { d, n } = useMemo(() => {
    const qr = qrcode(0, 'M')
    qr.addData(text, 'Byte')
    qr.make()
    const n = qr.getModuleCount()
    let d = ''
    for (let r = 0; r < n; r++) {
      for (let c = 0; c < n; c++) {
        if (qr.isDark(r, c)) d += `M${c} ${r}h1v1h-1z`
      }
    }
    return { d, n }
  }, [text])
  const quiet = 2
  return (
    <svg
      className="qr"
      width={size}
      height={size}
      viewBox={`${-quiet} ${-quiet} ${n + quiet * 2} ${n + quiet * 2}`}
      shapeRendering="crispEdges"
      role="img"
      aria-label={label}
    >
      <rect x={-quiet} y={-quiet} width={n + quiet * 2} height={n + quiet * 2} fill="#FFFFFF" />
      <path d={d} fill="#15171C" />
    </svg>
  )
}
