import {
  MAX_PARCEL_BYTES,
  MAX_PROXY_BYTES,
  UPSTREAM,
  checkProxy,
  corsHeaders,
  parseOrigins,
  readCapped,
  validSessionId,
} from './policy'
import type { ProxyRoute } from './policy'

export { PairSlot } from './slot'
export { RateLimit } from './limit'

/**
 * The Yantra relay. Two jobs and nothing else:
 *
 *  1. **Pairing mailbox** — `POST /v1/pair/<sid>` (phone) and `GET /v1/pair/<sid>?wait=25000`
 *     (laptop). Ciphertext only, read once, gone after three minutes.
 *  2. **Sign-in shim** — `POST /v1/github/device/code` and `POST /v1/github/token`, forwarded to
 *     GitHub's two device-flow endpoints with CORS added. GitHub sends no CORS headers there, so a
 *     browser cannot call them itself; this is the whole reason the proxy exists.
 *
 * It never logs a body, never stores a token, and holds no secret: the GitHub clients it speaks for
 * are public device-flow clients.
 */
export interface Env {
  ALLOWED_ORIGINS?: string
  SLOTS: DurableObjectNamespace
  LIMITS: DurableObjectNamespace
}

const BASE_HEADERS = {
  'Cache-Control': 'no-store',
  'X-Content-Type-Options': 'nosniff',
  'Referrer-Policy': 'no-referrer',
}

export default {
  async fetch(req: Request, env: Env): Promise<Response> {
    const origin = req.headers.get('Origin')
    const cors = corsHeaders(origin, parseOrigins(env.ALLOWED_ORIGINS))
    // A browser page from anywhere else gets nothing — not even an error body it could read.
    if (cors === null) return new Response(null, { status: 403, headers: BASE_HEADERS })

    const reply = (body: BodyInit | null, status: number, extra: Record<string, string> = {}) =>
      new Response(body, { status, headers: { ...BASE_HEADERS, ...cors, ...extra } })

    if (req.method === 'OPTIONS') return reply(null, 204)

    const ip = req.headers.get('CF-Connecting-IP') ?? 'unknown'
    const limited = await env.LIMITS.get(env.LIMITS.idFromName(ip)).fetch('https://limit/hit')
    if (limited.status === 429) {
      return reply('slow down', 429, { 'Retry-After': limited.headers.get('Retry-After') ?? '60' })
    }

    const url = new URL(req.url)
    const pair = /^\/v1\/pair\/([^/]+)$/.exec(url.pathname)
    if (pair) {
      const sid = pair[1]!
      if (!validSessionId(sid)) return reply('bad session id', 400)
      const slot = env.SLOTS.get(env.SLOTS.idFromName(sid))
      if (req.method === 'POST') {
        const body = await readCapped(req, MAX_PARCEL_BYTES)
        if (body === null) return reply('too large', 413)
        const res = await slot.fetch('https://slot/put', { method: 'POST', body })
        return reply(null, res.status)
      }
      if (req.method === 'GET') {
        const wait = url.searchParams.get('wait') ?? '0'
        const res = await slot.fetch(`https://slot/take?wait=${encodeURIComponent(wait)}`)
        return reply(res.status === 200 ? await res.arrayBuffer() : null, res.status,
          res.status === 200 ? { 'Content-Type': 'application/octet-stream' } : {})
      }
      return reply(null, 405, { Allow: 'GET, POST' })
    }

    const route: ProxyRoute | null =
      url.pathname === '/v1/github/device/code' ? 'deviceCode'
        : url.pathname === '/v1/github/token' ? 'accessToken'
          : null
    if (route) {
      if (req.method !== 'POST') return reply(null, 405, { Allow: 'POST' })
      const raw = await readCapped(req, MAX_PROXY_BYTES)
      if (raw === null) return reply('too large', 413)
      const check = checkProxy(route, req.headers.get('Content-Type'), new TextDecoder().decode(raw))
      if (!check.ok) return reply(JSON.stringify({ error: 'relay_refused', error_description: check.reason }), check.status, { 'Content-Type': 'application/json' })
      let upstream: Response
      try {
        upstream = await fetch(UPSTREAM[route], {
          method: 'POST',
          headers: {
            'Content-Type': 'application/x-www-form-urlencoded',
            Accept: 'application/json',
            'User-Agent': 'yantra-relay',
          },
          body: check.form.toString(),
        })
      } catch {
        return reply(JSON.stringify({ error: 'relay_upstream_unreachable' }), 502, { 'Content-Type': 'application/json' })
      }
      // Passed through as it came: the status and the JSON, and nothing kept.
      return reply(await upstream.text(), upstream.status, { 'Content-Type': 'application/json' })
    }

    return reply('not found', 404)
  },
}
