import type { Credential } from './credentials'
import type { DeviceAuth } from './deviceFlow'

/**
 * Keeps a GitHub sign-in usable without asking again — Android's `TokenRenewal`, outcome for
 * outcome, with the single-flight guard iOS's `TokenKeeper` adds.
 *
 * GitHub App user tokens lapse after eight hours. GitHub rotates the refresh token on every use, so
 * two renewals racing each other would spend the same refresh token twice and the loser would read
 * as signed out; every caller here therefore shares one renewal in flight.
 *
 * The outcomes that matter are the three that do something different:
 *  - **Renewed** — a fresh token and refresh token were stored.
 *  - **NeedsSignIn** — GitHub refused: the credential is scrap. It is cleared and the screen says so.
 *  - **CouldNotAsk** — offline. *Nothing changes.* A train going into a tunnel must not sign anybody
 *    out; the old token is used, and if it still works, the renewal was never needed.
 * Plus NothingToDo (no refresh token — a pasted or non-expiring token) and StillGood (not due yet).
 */
export type Outcome = 'NothingToDo' | 'StillGood' | 'Renewed' | 'CouldNotAsk' | 'NeedsSignIn'

/** Renew this long before the token actually lapses, so it never expires mid-sync. */
export const MARGIN_MS = 5 * 60 * 1000

export interface Store {
  load(): Promise<Credential | null>
  save(c: Credential): Promise<void>
  clear(): Promise<void>
}

export class TokenKeeper {
  private inFlight: Promise<Outcome> | null = null

  constructor(
    private readonly store: Store,
    private readonly auth: DeviceAuth | null,
    private readonly now: () => number = () => Date.now(),
  ) {}

  renewIfNeeded(): Promise<Outcome> {
    this.inFlight ??= this.renew().finally(() => { this.inFlight = null })
    return this.inFlight
  }

  /** The token to present right now, renewed first if it is due. Null when signed out. */
  async token(): Promise<string | null> {
    await this.renewIfNeeded()
    return (await this.store.load())?.token ?? null
  }

  private async renew(): Promise<Outcome> {
    const c = await this.store.load()
    if (!c?.refreshToken || !c.method) return 'NothingToDo'
    const now = this.now()
    // A refresh token with no expiry beside it: we do not know how long is left, so renew — one
    // request is cheaper than a failed sync.
    if (c.expiresAt !== undefined && now < c.expiresAt - MARGIN_MS) return 'StillGood'
    if (!this.auth) return 'CouldNotAsk'

    const result = await this.auth.refresh(c.refreshToken, c.method)
    if (result.kind === 'token') {
      await this.store.save({
        ...c,
        token: result.token,
        // Store the rotated refresh token in place of the spent one. If GitHub sent none, the
        // new token does not lapse and there is nothing left to renew.
        ...(result.refreshToken ? { refreshToken: result.refreshToken } : { refreshToken: undefined }),
        expiresAt: result.expiresInSecs !== undefined ? now + result.expiresInSecs * 1000 : undefined,
      })
      return 'Renewed'
    }
    if (result.kind === 'offline') return 'CouldNotAsk'
    await this.store.clear()
    return 'NeedsSignIn'
  }
}
