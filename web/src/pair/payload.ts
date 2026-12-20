/**
 * What the QR code says, and what the phone sends back.
 *
 * The QR is a `yantra://pair?...` link so that a camera app that is not Yantra shows a link nobody
 * can open, rather than a website. The Android parser is `ui/pair/PairPayload.kt`; the two must
 * agree on every field name.
 *
 *  - `v`  protocol version (1)
 *  - `r`  the relay's base URL
 *  - `s`  the session id (22 base64url characters)
 *  - `k`  the laptop's public key (65-byte uncompressed P-256 point, base64url)
 *  - `u`  the laptop's GitHub device-flow user code, which the phone opens GitHub to approve
 */
export function qrText(args: { relay: string; sid: string; publicKey: string; userCode: string }): string {
  const q = new URLSearchParams({ v: '1', r: args.relay, s: args.sid, k: args.publicKey, u: args.userCode })
  return `yantra://pair?${q.toString()}`
}

/** One workspace as the phone describes it. Names and places, never a credential. */
export interface PairedWorkspace {
  name: string
  /** `owner/name` on github.com. */
  slug: string
  branch: string
  /** A label-palette name (`Moss`, `Teal`, …), or absent. */
  color?: string
}

/** The sealed bundle's contents. */
export interface PairBundle {
  v: 1
  /** The user code the phone saw in the QR — proof it scanned *this* session's code. */
  ack: string
  /** The GitHub login the phone is signed in as, to check the laptop's approval against. */
  login?: string
  /** Which registration the phone signed in through: `Full` (OAuth app) or `Restricted` (GitHub App). */
  method?: 'Full' | 'Restricted'
  /** The phone's name, for "Paired with …". */
  device?: string
  workspaces: PairedWorkspace[]
  settings?: { theme?: string; accent?: string }
}

/** Reads a bundle strictly: anything malformed is refused rather than half-applied. */
export function parseBundle(bytes: Uint8Array): PairBundle {
  const j = JSON.parse(new TextDecoder().decode(bytes)) as Record<string, unknown>
  if (j.v !== 1) throw new Error('This phone speaks a newer pairing version. Update Yantra on the laptop page by reloading.')
  if (typeof j.ack !== 'string') throw new Error('The phone sent no code acknowledgement')
  if (!Array.isArray(j.workspaces)) throw new Error('The phone sent no workspace list')
  const workspaces: PairedWorkspace[] = []
  for (const w of j.workspaces as Array<Record<string, unknown>>) {
    if (typeof w.slug !== 'string' || !/^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/.test(w.slug)) continue
    workspaces.push({
      name: typeof w.name === 'string' && w.name ? w.name : w.slug.split('/')[1]!,
      slug: w.slug,
      branch: typeof w.branch === 'string' && w.branch ? w.branch : 'yantra-tasks',
      ...(typeof w.color === 'string' ? { color: w.color } : {}),
    })
  }
  const settings = (j.settings && typeof j.settings === 'object') ? j.settings as Record<string, unknown> : {}
  return {
    v: 1,
    ack: j.ack,
    ...(typeof j.login === 'string' ? { login: j.login } : {}),
    ...(j.method === 'Full' || j.method === 'Restricted' ? { method: j.method } : {}),
    ...(typeof j.device === 'string' ? { device: j.device } : {}),
    workspaces,
    settings: {
      ...(typeof settings.theme === 'string' ? { theme: settings.theme } : {}),
      ...(typeof settings.accent === 'string' ? { accent: settings.accent } : {}),
    },
  }
}
