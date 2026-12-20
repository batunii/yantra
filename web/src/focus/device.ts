/**
 * What this computer is called in the focus log's device field, so the phone can say where a clock
 * is running: the browser and the system, "Chrome on Mac". Browsers don't tell a page the
 * computer's own name, so this is as close as a web page can get.
 */
export function deviceLabel(ua: string, platform?: string): string {
  const browser =
    /Edg\//.test(ua) ? 'Edge'
    : /OPR\/|Opera/.test(ua) ? 'Opera'
    : /Firefox\//.test(ua) ? 'Firefox'
    : /Chrome\/|Chromium\//.test(ua) ? 'Chrome'
    : /Safari\//.test(ua) ? 'Safari'
    : 'A browser'
  const p = (platform ?? '') + ' ' + ua
  const system =
    /Mac|iPhone|iPad/.test(p) ? (/iPhone/.test(p) ? 'iPhone' : /iPad/.test(p) ? 'iPad' : 'Mac')
    : /Win/.test(p) ? 'Windows'
    : /CrOS/.test(p) ? 'ChromeOS'
    : /Android/.test(p) ? 'Android'
    : /Linux/.test(p) ? 'Linux'
    : null
  return system ? `${browser} on ${system}` : browser
}

export function thisDevice(): string | null {
  if (typeof navigator === 'undefined') return null
  const data = (navigator as Navigator & { userAgentData?: { platform?: string } }).userAgentData
  return deviceLabel(navigator.userAgent, data?.platform)
}
