/**
 * Everything the relay decides without touching storage or the network: who may call it, what a
 * session id looks like, how big a parcel may be, and which GitHub requests it will forward.
 *
 * Kept apart from the handlers so the rules can be read in one place and tested without a runtime.
 */

/** How long a parcel waits for the laptop before it is deleted unread. */
export const SLOT_TTL_MS = 3 * 60 * 1000

/** After a parcel is read, how long the id stays burnt so it cannot be reused. */
export const TOMBSTONE_MS = 10 * 60 * 1000

/** The biggest parcel accepted. A pairing bundle is a few hundred bytes; this leaves room for many workspaces. */
export const MAX_PARCEL_BYTES = 16 * 1024

/** The biggest body forwarded to GitHub. A device-flow request is well under 1 KB. */
export const MAX_PROXY_BYTES = 4 * 1024

/** The longest a laptop's GET is held open waiting for the phone. */
export const MAX_WAIT_MS = 25_000

/** Requests per IP per window, across every route. A pairing laptop makes ~15 a minute. */
export const RATE_LIMIT = 120
export const RATE_WINDOW_MS = 60_000

/**
 * A session id is 128 random bits, base64url without padding: 22 characters.
 *
 * Checked strictly so the id can be used as a Durable Object name without any escaping question,
 * and so a guessable id (a word, a counter) is refused rather than quietly accepted.
 */
export function validSessionId(sid: string): boolean {
  return /^[A-Za-z0-9_-]{22}$/.test(sid)
}

/** The comma-separated origin list from the environment, as a set of exact matches. */
export function parseOrigins(raw: string | undefined): Set<string> {
  return new Set((raw ?? '').split(',').map((s) => s.trim()).filter(Boolean))
}

/**
 * The CORS headers for a response to [origin], or null if that origin is not allowed.
 *
 * No wildcard, ever: the proxy carries sign-in tokens, and `*` would let any page on the web use
 * this relay to sign people in to a look-alike. A request with no Origin header at all is not a
 * browser (the phone, curl) and gets no CORS headers, which a non-browser does not need.
 */
export function corsHeaders(origin: string | null, allowed: Set<string>): Record<string, string> | null {
  if (origin === null) return {}
  if (!allowed.has(origin)) return null
  return {
    'Access-Control-Allow-Origin': origin,
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type, Accept',
    'Access-Control-Max-Age': '600',
    Vary: 'Origin',
  }
}

/**
 * The GitHub OAuth clients this proxy will speak for: the two registrations the Android app uses
 * (`GitHubAuth.Method` in `data/sync/GitHubDeviceAuth.kt`). Public by design — the device flow
 * exists for clients with no secret. Anything else is refused, so the relay cannot be borrowed as a
 * generic CORS proxy for somebody else's app.
 */
export const CLIENT_IDS = new Set(['Ov23liWz2CApMbchpQOg', 'Iv23lijaR2qLqzo9ALWw'])

/** The scopes a device-code request may ask for: `repo` for the OAuth app, none for the GitHub App. */
const SCOPES = new Set(['', 'repo'])

const DEVICE_GRANT = 'urn:ietf:params:oauth:grant-type:device_code'

/** The two endpoints, and nothing else on github.com. */
export const UPSTREAM = {
  deviceCode: 'https://github.com/login/device/code',
  accessToken: 'https://github.com/login/oauth/access_token',
} as const

export type ProxyRoute = keyof typeof UPSTREAM

/** A request to forward, or the reason it was refused. */
export type ProxyCheck =
  | { ok: true; form: URLSearchParams }
  | { ok: false; status: number; reason: string }

/**
 * Reads a sign-in request and rebuilds it from the allowed fields only.
 *
 * Rebuilt, not passed through: an unknown field is a refusal, not something to strip and forward,
 * because the one field anybody would smuggle is `client_secret`, and the answer to that should be
 * loud. No secret exists for these clients and none ever passes through here.
 */
export function checkProxy(route: ProxyRoute, contentType: string | null, body: string): ProxyCheck {
  let fields: Record<string, string>
  try {
    fields = parseBody(contentType, body)
  } catch {
    return { ok: false, status: 400, reason: 'unreadable body' }
  }
  const allowedKeys = route === 'deviceCode'
    ? ['client_id', 'scope']
    : ['client_id', 'grant_type', 'device_code', 'refresh_token']
  for (const k of Object.keys(fields)) {
    if (!allowedKeys.includes(k)) return { ok: false, status: 400, reason: `field not allowed: ${k}` }
  }
  const clientId = fields.client_id
  if (!clientId || !CLIENT_IDS.has(clientId)) return { ok: false, status: 403, reason: 'unknown client_id' }

  const form = new URLSearchParams({ client_id: clientId })
  if (route === 'deviceCode') {
    if (fields.scope !== undefined) {
      if (!SCOPES.has(fields.scope)) return { ok: false, status: 400, reason: 'scope not allowed' }
      if (fields.scope) form.set('scope', fields.scope)
    }
    return { ok: true, form }
  }

  const grant = fields.grant_type
  if (grant === DEVICE_GRANT) {
    if (!fields.device_code || fields.refresh_token !== undefined) {
      return { ok: false, status: 400, reason: 'device grant needs device_code only' }
    }
    form.set('device_code', fields.device_code)
  } else if (grant === 'refresh_token') {
    if (!fields.refresh_token || fields.device_code !== undefined) {
      return { ok: false, status: 400, reason: 'refresh grant needs refresh_token only' }
    }
    form.set('refresh_token', fields.refresh_token)
  } else {
    return { ok: false, status: 400, reason: 'grant_type not allowed' }
  }
  form.set('grant_type', grant)
  return { ok: true, form }
}

function parseBody(contentType: string | null, body: string): Record<string, string> {
  const type = (contentType ?? '').split(';')[0]!.trim().toLowerCase()
  if (type === 'application/json') {
    const j: unknown = JSON.parse(body)
    if (!j || typeof j !== 'object' || Array.isArray(j)) throw new Error('not an object')
    const out: Record<string, string> = {}
    for (const [k, v] of Object.entries(j)) {
      if (typeof v !== 'string') throw new Error('not a string')
      out[k] = v
    }
    return out
  }
  if (type === 'application/x-www-form-urlencoded' || type === '') {
    const out: Record<string, string> = {}
    for (const [k, v] of new URLSearchParams(body)) {
      if (k in out) throw new Error('repeated field')
      out[k] = v
    }
    return out
  }
  throw new Error('unsupported content type')
}

/**
 * Reads at most [cap] bytes of a body, or null if it is bigger.
 *
 * Streams and stops rather than trusting Content-Length, which a client may leave out or lie about.
 */
export async function readCapped(req: Request, cap: number): Promise<Uint8Array | null> {
  const declared = Number(req.headers.get('Content-Length') ?? NaN)
  if (Number.isFinite(declared) && declared > cap) return null
  if (!req.body) return new Uint8Array(0)
  const reader = req.body.getReader()
  const chunks: Uint8Array[] = []
  let total = 0
  for (;;) {
    const { done, value } = await reader.read()
    if (done) break
    total += value.byteLength
    if (total > cap) {
      await reader.cancel().catch(() => {})
      return null
    }
    chunks.push(value)
  }
  const out = new Uint8Array(total)
  let at = 0
  for (const c of chunks) { out.set(c, at); at += c.byteLength }
  return out
}
