import { RATE_LIMIT, RATE_WINDOW_MS } from './policy'

/**
 * A fixed-window request counter, one object per client IP.
 *
 * Kept in memory only. If Cloudflare evicts the object the count starts again, which lets a burst
 * through now and then — acceptable for a relay whose worst abuse is some ciphertext held for three
 * minutes. Storing every hit would cost a write per request for no real protection.
 */
export class RateLimit {
  static now: () => number = () => Date.now()

  private windowStart = 0
  private count = 0

  constructor(_state?: DurableObjectState, _env?: unknown) {}

  async fetch(_req: Request): Promise<Response> {
    const now = RateLimit.now()
    if (now - this.windowStart >= RATE_WINDOW_MS) {
      this.windowStart = now
      this.count = 0
    }
    this.count += 1
    if (this.count > RATE_LIMIT) {
      const retry = Math.ceil((this.windowStart + RATE_WINDOW_MS - now) / 1000)
      return new Response('slow down', { status: 429, headers: { 'Retry-After': String(retry) } })
    }
    return new Response(null, { status: 204 })
  }
}
