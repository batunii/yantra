/**
 * GitHub's device flow, through the relay — a port of Android's `GitHubDeviceAuth`.
 *
 * The browser cannot call `github.com/login/device/code` or `/login/oauth/access_token` itself:
 * GitHub sends no CORS headers there. The relay forwards exactly those two requests and adds CORS;
 * it sees the token go past and keeps nothing (relay/src/index.ts). No client secret exists anywhere
 * — the device flow is built for clients that cannot keep one.
 *
 * The answers keep Android's distinctions, because each one is acted on differently:
 * `Offline` (we could not ask — keep waiting, change nothing) is never confused with `Failed`
 * (GitHub said no).
 */

/** The two registrations, exactly as `GitHubAuth.Method` defines them. */
export type Method = 'Full' | 'Restricted'
export const METHODS: Record<Method, { clientId: string; scope: string }> = {
  Full: { clientId: 'Ov23liWz2CApMbchpQOg', scope: 'repo' },
  Restricted: { clientId: 'Iv23lijaR2qLqzo9ALWw', scope: '' },
}
export const DEFAULT_METHOD: Method = 'Full'

export interface DeviceCode {
  deviceCode: string
  userCode: string
  verificationUri: string
  intervalSecs: number
  expiresInSecs: number
  method: Method
}

export type DeviceStart = { kind: 'ok'; code: DeviceCode } | { kind: 'failed'; reason: string }

export type DevicePoll =
  | { kind: 'token'; token: string; refreshToken?: string; expiresInSecs?: number }
  | { kind: 'pending' }
  | { kind: 'slowDown'; intervalSecs: number }
  | { kind: 'offline'; reason: string }
  | { kind: 'failed'; reason: string }

type Post = { kind: 'body'; json: Record<string, unknown> } | { kind: 'broken'; why: string }

export class DeviceAuth {
  constructor(private readonly relay: string, private readonly fetchFn: typeof fetch = (...a) => fetch(...a)) {}

  async start(method: Method = DEFAULT_METHOD): Promise<DeviceStart> {
    const { clientId, scope } = METHODS[method]
    // No `scope` key at all for the GitHub App, as Android sends it: an empty scope is a different request.
    const res = await this.post('/v1/github/device/code', { client_id: clientId, ...(scope ? { scope } : {}) })
    if (res.kind === 'broken') return { kind: 'failed', reason: res.why }
    const j = res.json
    if (typeof j.device_code !== 'string' || typeof j.user_code !== 'string') {
      return { kind: 'failed', reason: describe(j) ?? 'GitHub sent something we could not read' }
    }
    return {
      kind: 'ok',
      code: {
        deviceCode: j.device_code,
        userCode: j.user_code,
        verificationUri: typeof j.verification_uri === 'string' ? j.verification_uri : 'https://github.com/login/device',
        // Never poll faster than GitHub asked, even if it says 0.
        intervalSecs: Math.max(1, Number.isFinite(Number(j.interval ?? 5)) ? Number(j.interval ?? 5) : 5),
        expiresInSecs: Number(j.expires_in ?? 900) || 900,
        method,
      },
    }
  }

  async poll(code: DeviceCode): Promise<DevicePoll> {
    const res = await this.post('/v1/github/token', {
      client_id: METHODS[code.method].clientId,
      device_code: code.deviceCode,
      grant_type: 'urn:ietf:params:oauth:grant-type:device_code',
    })
    if (res.kind === 'broken') return { kind: 'offline', reason: res.why }
    const j = res.json
    const token = tokenOf(j)
    if (token) return token
    switch (j.error) {
      case 'authorization_pending': return { kind: 'pending' }
      case 'slow_down': return { kind: 'slowDown', intervalSecs: Math.max(1, Number(j.interval ?? code.intervalSecs + 5)) }
      case 'expired_token': return { kind: 'failed', reason: 'The code expired. Start again for a fresh one' }
      case 'access_denied': return { kind: 'failed', reason: 'Sign-in was cancelled on GitHub' }
      case 'device_flow_disabled': return { kind: 'failed', reason: "This build's GitHub app does not have device flow enabled" }
      case 'unsupported_grant_type':
      case 'incorrect_client_credentials': return { kind: 'failed', reason: "This build's GitHub app is misconfigured" }
      default: return { kind: 'failed', reason: describe(j) ?? 'Sign-in failed' }
    }
  }

  /** GitHub rotates the refresh token on every use: the one that comes back replaces the one sent. */
  async refresh(refreshToken: string, method: Method): Promise<DevicePoll> {
    const res = await this.post('/v1/github/token', {
      client_id: METHODS[method].clientId,
      grant_type: 'refresh_token',
      refresh_token: refreshToken,
    })
    // Offline is not a refusal. A refresh that could not be attempted must leave the credential alone.
    if (res.kind === 'broken') return { kind: 'offline', reason: res.why }
    return tokenOf(res.json) ?? { kind: 'failed', reason: describe(res.json) ?? 'Could not refresh the sign-in' }
  }

  /**
   * Posts, and tries once more if the connection broke before anything was said — safe here because
   * neither request has an effect to repeat (the same argument as Android's `post`).
   *
   * A relay that is overloaded (429) or cannot reach GitHub (502) has not answered for GitHub, so
   * those read as offline too: wait and ask again, never "signed out".
   */
  private async post(path: string, form: Record<string, string>): Promise<Post> {
    const first = await this.postOnce(path, form)
    if (first.kind === 'body') return first
    return this.postOnce(path, form)
  }

  private async postOnce(path: string, form: Record<string, string>): Promise<Post> {
    try {
      const res = await this.fetchFn(this.relay + path, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded', Accept: 'application/json' },
        body: new URLSearchParams(form).toString(),
        cache: 'no-store',
      })
      if (res.status === 429 || res.status >= 500) return { kind: 'broken', why: `relay answered ${res.status}` }
      const text = await res.text()
      try {
        const j = JSON.parse(text) as unknown
        if (j && typeof j === 'object') return { kind: 'body', json: j as Record<string, unknown> }
      } catch { /* fall through */ }
      return { kind: 'broken', why: `GitHub returned ${res.status} with no readable body` }
    } catch (e) {
      return { kind: 'broken', why: e instanceof Error ? e.message.slice(0, 120) : 'network error' }
    }
  }
}

function tokenOf(j: Record<string, unknown>): DevicePoll | null {
  if (typeof j.access_token !== 'string' || !j.access_token) return null
  return {
    kind: 'token',
    token: j.access_token,
    ...(typeof j.refresh_token === 'string' ? { refreshToken: j.refresh_token } : {}),
    ...(typeof j.expires_in === 'number' ? { expiresInSecs: j.expires_in } : {}),
  }
}

function describe(j: Record<string, unknown>): string | null {
  if (typeof j.error_description === 'string') return j.error_description
  if (typeof j.error === 'string') return j.error
  return null
}
