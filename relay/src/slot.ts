import { MAX_PARCEL_BYTES, MAX_WAIT_MS, SLOT_TTL_MS, TOMBSTONE_MS } from './policy'

/**
 * One pairing session's mailbox: the phone drops one sealed parcel in, the laptop takes it out once.
 *
 * **Why a Durable Object and not KV.** Three of the rules need one consistent place per session:
 *
 *  - *Read once, then gone.* KV has no atomic get-and-delete, and its reads are cached at the edge
 *    for up to a minute, so a parcel could be read twice, or read after it was deleted. A Durable
 *    Object handles one request at a time, so "take" is one step.
 *  - *Arrive the instant it is sent.* The laptop's GET is held open here and answered by the
 *    phone's POST directly — no polling interval to wait out, and no polling cost.
 *  - *Expire on time.* An alarm deletes the parcel at its deadline even if nobody ever asks again.
 *
 * KV would also cost the free plan's 1,000 writes a day at a few writes per pairing; Durable
 * Objects on SQLite are in the free plan with far more room.
 *
 * Holds only ciphertext. The relay cannot read a parcel: it is sealed to a key that exists only in
 * the laptop's browser tab (see web/src/pair/crypto.ts).
 */
export class PairSlot {
  /** Overridable in tests. */
  static now: () => number = () => Date.now()

  private waiters: Array<(parcel: Uint8Array | null) => void> = []

  constructor(private readonly state: DurableObjectState, _env?: unknown) {}

  async fetch(req: Request): Promise<Response> {
    const url = new URL(req.url)
    if (req.method === 'POST' && url.pathname === '/put') return this.put(new Uint8Array(await req.arrayBuffer()))
    if (req.method === 'GET' && url.pathname === '/take') {
      const wait = Math.min(MAX_WAIT_MS, Math.max(0, Number(url.searchParams.get('wait') ?? 0) || 0))
      return this.take(wait)
    }
    return new Response('not found', { status: 404 })
  }

  private async put(parcel: Uint8Array): Promise<Response> {
    if (parcel.byteLength === 0) return new Response('empty', { status: 400 })
    if (parcel.byteLength > MAX_PARCEL_BYTES) return new Response('too large', { status: 413 })
    const now = PairSlot.now()
    if (await this.burnt(now)) return new Response('already used', { status: 409 })
    const existing = await this.state.storage.get<StoredParcel>('parcel')
    if (existing && existing.expiresAt > now) return new Response('already has a parcel', { status: 409 })

    // A laptop is already waiting: hand it over directly and never store it at all.
    const waiter = this.waiters.shift()
    if (waiter) {
      await this.burn(now)
      waiter(parcel)
      return new Response(null, { status: 201 })
    }
    const expiresAt = now + SLOT_TTL_MS
    await this.state.storage.put('parcel', { bytes: parcel, expiresAt } satisfies StoredParcel)
    await this.state.storage.setAlarm(expiresAt)
    return new Response(null, { status: 201 })
  }

  private async take(waitMs: number): Promise<Response> {
    const now = PairSlot.now()
    if (await this.burnt(now)) return new Response('already used', { status: 410 })
    const stored = await this.state.storage.get<StoredParcel>('parcel')
    if (stored) {
      await this.state.storage.delete('parcel')
      if (stored.expiresAt > now) {
        await this.burn(now)
        return parcelResponse(stored.bytes)
      }
    }
    if (waitMs <= 0) return new Response(null, { status: 204 })

    // Only one laptop per session waits; a second GET replaces the first rather than queueing,
    // so a page that reconnects does not leave a stale request holding the parcel.
    for (const w of this.waiters.splice(0)) w(null)
    const parcel = await new Promise<Uint8Array | null>((resolve) => {
      const timer = setTimeout(() => {
        this.waiters = this.waiters.filter((w) => w !== done)
        resolve(null)
      }, waitMs)
      const done = (p: Uint8Array | null) => { clearTimeout(timer); resolve(p) }
      this.waiters.push(done)
    })
    return parcel ? parcelResponse(parcel) : new Response(null, { status: 204 })
  }

  /** A read id stays refused for a while, so nobody can post a second parcel into a finished session. */
  private async burn(now: number) {
    await this.state.storage.put('burntUntil', now + TOMBSTONE_MS)
    await this.state.storage.setAlarm(now + TOMBSTONE_MS)
  }

  private async burnt(now: number): Promise<boolean> {
    const until = await this.state.storage.get<number>('burntUntil')
    return until !== undefined && until > now
  }

  /** The deadline: whatever is here, parcel or tombstone, is deleted. */
  async alarm(): Promise<void> {
    const now = PairSlot.now()
    const until = await this.state.storage.get<number>('burntUntil')
    const stored = await this.state.storage.get<StoredParcel>('parcel')
    if (stored && stored.expiresAt <= now) await this.state.storage.delete('parcel')
    if (until !== undefined && until <= now) await this.state.storage.delete('burntUntil')
    const next = [stored && stored.expiresAt > now ? stored.expiresAt : undefined, until !== undefined && until > now ? until : undefined]
      .filter((x): x is number => x !== undefined)
    if (next.length) await this.state.storage.setAlarm(Math.min(...next))
    else await this.state.storage.deleteAll()
  }
}

interface StoredParcel {
  bytes: Uint8Array
  expiresAt: number
}

function parcelResponse(bytes: Uint8Array): Response {
  return new Response(bytes, { status: 200, headers: { 'Content-Type': 'application/octet-stream' } })
}
