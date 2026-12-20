/**
 * Where the relay lives. Set at build time with `VITE_RELAY_URL` (the GitHub Actions workflow reads
 * it from the repository variable of the same name); in `npm run dev` it defaults to a local
 * `wrangler dev`.
 *
 * Null means this build has no relay, in which case pairing and "Sign in with GitHub" are not
 * offered and the pasted-token path is the only one shown — rather than buttons that cannot work.
 */
export const RELAY_URL: string | null =
  (import.meta.env.VITE_RELAY_URL as string | undefined)?.replace(/\/+$/, '')
  || (import.meta.env.DEV ? 'http://127.0.0.1:8787' : null)
