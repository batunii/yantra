import type { Bytes } from './crypto'

/**
 * Waiting for the phone's parcel.
 *
 * Each GET is held open by the relay for up to 25 seconds and answered the moment the phone posts,
 * so the parcel arrives instantly without polling every second. Between holds this asks again
 * straight away; a network failure backs off briefly rather than ending the pairing, because a
 * laptop's Wi-Fi blinking while you hunt for your phone is not a reason to start over.
 */
export async function waitForParcel(relay: string, sid: string, signal: AbortSignal): Promise<Bytes> {
  let backoff = 1000
  while (!signal.aborted) {
    let res: Response
    try {
      res = await fetch(`${relay}/v1/pair/${sid}?wait=25000`, { signal, cache: 'no-store' })
    } catch (e) {
      if (signal.aborted) break
      await sleep(backoff, signal)
      backoff = Math.min(backoff * 2, 15_000)
      continue
    }
    backoff = 1000
    if (res.status === 200) return new Uint8Array(await res.arrayBuffer())
    if (res.status === 204) continue
    if (res.status === 410) throw new Error('This pairing code was already used. Start again for a fresh one.')
    if (res.status === 429) { await sleep(Number(res.headers.get('Retry-After') ?? 30) * 1000, signal); continue }
    throw new Error(`The relay answered ${res.status}`)
  }
  throw new DOMException('aborted', 'AbortError')
}

export function sleep(ms: number, signal?: AbortSignal): Promise<void> {
  return new Promise((resolve) => {
    const t = setTimeout(resolve, ms)
    signal?.addEventListener('abort', () => { clearTimeout(t); resolve() }, { once: true })
  })
}
