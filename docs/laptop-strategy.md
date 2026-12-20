# Yantra on a laptop

*Stage 1 built 2026-12-20. The original research note (options A–H) follows the "Research note" heading
below and is kept as written; this first part is what was decided and built.*

## Stage 1: what was built

**Decided:** the web app (`web/`) on GitHub Pages, plus one small Cloudflare Worker (`relay/`) that
does the two things a browser cannot. Pairing is WhatsApp-style: the laptop shows a QR code, the
phone scans it.

```
 laptop browser (GitHub Pages)            relay (Cloudflare Worker)             phone (Android)
 ─────────────────────────────            ─────────────────────────             ───────────────
 make P-256 key pair + session id
 POST /v1/github/device/code  ──────────▶ forwards to github.com ─▶ user_code
 show QR {v, relay, sid, pubkey, user_code}
 + 6-digit number = H(pubkey)                                                    scan QR (Play services)
 GET /v1/pair/<sid>?wait=25s  ──────────▶ holds the request open                show the same number
                                                                                 "Is this your laptop?" → Pair
                                          ◀── POST /v1/pair/<sid> ───────────── ECDH+HKDF+AES-GCM sealed
 ◀── parcel (once, then gone) ───────────                                         {workspaces, theme, ack}
 decrypt, check ack == user_code                                                 copy user_code, open
 POST /v1/github/token (poll) ──────────▶ forwards to github.com                 github.com/login/device
                                                                                 → person approves
 ◀── access token (the laptop's own) ────
 open the workspaces
```

### What works without deploying anything

- **Relay** under real `workerd`: `cd relay && npx wrangler dev --env dev` serves
  `http://127.0.0.1:8787`. Checked by hand: post → 201, read → 200, second read → 410, and the
  device-code proxy reaches GitHub and returns a real user code.
- **Web** at `http://localhost:5173` (`cd web && npm run dev`), which uses that local relay.
- **Pairing end to end with a scripted phone**: `cd web && npx vite-node scripts/pair-e2e.ts`
  opens the page in Chrome, reads the QR's link (dev builds expose it as `data-pair`), seals a
  bundle with the same crypto the phone uses, posts it, and checks the laptop shows "Paired with
  Test phone · 2 workspaces" in dark and light. It stops at GitHub's approval, which needs a person.
- **Android → browser crypto**: `conformance/pair/vector.json` holds a test-only laptop key and an
  envelope sealed by `PairCrypto.kt`; `web/src/pair/crypto.test.ts` opens it.
- **With the real phone on the same Wi-Fi (debug/fast build):** run
  `npx wrangler dev --env dev --ip 0.0.0.0` and start the web app with
  `VITE_RELAY_URL=http://<laptop-LAN-IP>:8787 npm run dev`, then add
  `http://<laptop-LAN-IP>:5173` to `ALLOWED_ORIGINS` under `[env.dev.vars]` in `relay/wrangler.toml`
  if you open the page by that address. A debuggable build accepts plain `http://` to a private
  address; a release build accepts `https://` only.

### The pieces

| Where | What |
|---|---|
| `relay/src/index.ts` | Router: CORS (exact origins, never `*`), per-IP rate limit, the two jobs below. |
| `relay/src/slot.ts` | `PairSlot` Durable Object: one per session. Single read then burnt; 3-minute TTL by alarm; a waiting GET is answered the instant the phone posts. |
| `relay/src/policy.ts` | Session-id format (22 base64url = 128 bits), 16 KB parcel cap, the GitHub proxy allowlist. |
| `relay/src/limit.ts` | `RateLimit` Durable Object: 120 requests a minute per IP, in memory. |
| `web/src/pair/crypto.ts` | Laptop key (non-extractable), confirmation number, open/seal. |
| `web/src/pair/payload.ts` | The QR link and the bundle parser. |
| `web/src/auth/deviceFlow.ts` | `GitHubDeviceAuth` ported, through the relay; same Offline/Failed split. |
| `web/src/auth/renewal.ts` | `TokenRenewal`'s outcomes (Renewed / NeedsSignIn / CouldNotAsk, plus NothingToDo / StillGood), single-flight like iOS's `TokenKeeper`. |
| `web/src/auth/credentials.ts` | The token in IndexedDB; migrates the old localStorage token. |
| `web/src/ui/Pair.tsx` | The first-run screen; "Other ways to sign in": approve on this laptop, use the GitHub App instead, paste a token. |
| `web/src/sync/merge.ts` | Android's `mergePage`, ported with `TwoPeopleOnOneTaskTest`'s cases. |
| `web/src/backend.ts` | A refused write (409) now fetches theirs, merges, and writes on top instead of failing. |
| `app/.../ui/pair/` | `PairPayload` (strict QR parser), `PairCrypto` (JCA only), `PairBundle` + `PairRelay`, `PairScreen`. Settings → GitHub → **Pair a laptop**; route `pair-laptop`. |
| `.github/workflows/web-pages.yml` | Builds `web/` and deploys to Pages. Not run. |

**Why a Durable Object and not KV.** "Read once, then gone" needs an atomic take; KV has none and
caches reads at the edge for up to a minute, so a parcel could be read twice or after deletion. A
Durable Object handles one request at a time, so taking is one step, and it can hold the laptop's
GET open and answer it the moment the phone posts (no polling interval). Its alarm deletes an
unread parcel on time. KV would also spend the free plan's 1,000 writes a day quickly. SQLite-backed
Durable Objects are on the free plan.

**Why Google's code scanner and not CameraX + ML Kit.** `play-services-code-scanner` runs the camera
inside Play services and hands back only the decoded text, so the app needs **no CAMERA permission
at all** and ships no model: a few hundred KB against several MB for CameraX plus the bundled
barcode model (×4 ABIs in a universal APK). The cost: it needs Google Play services; on a phone
without them the screen says so. The manifest asks Play services to fetch the scanner at install.

**GitHub cannot pre-fill the code.** `github.com/login/device?user_code=…` survives GitHub's login
redirect but the box arrives empty (found on a phone; noted in `SignInScreen.kt`). So the phone
copies the laptop's code to the clipboard as it opens GitHub, and says so on screen.

**Which GitHub registration the laptop uses.** By default the same OAuth app as Android's default
(`Full`, scope `repo`), whose tokens do not expire. "Other ways → Use the GitHub App" signs in through
`Restricted` instead: 8-hour tokens renewed through the relay, repositories you pick only — but
GitHub lets that App hold **two** tokens per user, so phone + laptop fills it and a second phone
would sign the quietest device out (see `GitHubAuth.Method`).

## Security

**What the relay can see.** Pairing parcels are ciphertext sealed to a key that exists only inside
the laptop's tab (generated non-extractable); the relay cannot read them. It does see IP addresses,
timing and session ids. **The GitHub proxy is different: a sign-in token passes through it in the
clear** (inside TLS to Cloudflare), because that is what forwarding GitHub's token endpoint means.
The worker never logs or stores a body, Workers observability is off in `wrangler.toml`, and you
deploy it from this repository to your own Cloudflare account — so the trust is in Cloudflare and in
the code you deployed. A modified deployment *could* log tokens; protect the Cloudflare account
(2FA) as you would the GitHub one.

| Threat | Mitigation |
|---|---|
| Someone reads the parcel on the relay or in transit | ECDH P-256 → HKDF-SHA256 → AES-256-GCM, fresh keys both sides per pairing; session id bound as associated data; relay stores ciphertext only. |
| A parcel replayed, read twice, or left lying around | Single read then the id is burnt (410/409 for 10 min); unread parcels deleted after 3 min by alarm; 16 KB cap. |
| Guessing a session id | 128 random bits; the relay refuses any other shape. |
| **A hostile QR code** (someone gets you to scan *their* code) | It could make your phone seal your workspace list to their key, and open GitHub for *their* device code — approving that would give them a token. Mitigations: the phone shows a 6-digit number derived from the key in the code and asks "Is this your laptop?"; the laptop shows the same number; the parcel contains names and colours, never a credential; GitHub's approval page names the app and asks you to confirm. **Residual risk: real**, the same as every device-flow sign-in — only scan a code on a screen in front of you. |
| QR points the phone at a hostile relay | Release builds post only to `https://`; plain `http://` only to loopback/private addresses in a debuggable build. Even a hostile relay gets ciphertext. |
| Invalid-curve key in the QR | `PairCrypto.publicKey` checks the point is on P-256 before ECDH, whatever the JCA provider does. |
| Copying the phone's sign-in | Never done. The laptop runs its own device flow. (GitHub rotates refresh tokens, so sharing one would sign devices out.) |
| Another website using the relay | CORS allows exactly `https://batunii.github.io` (and localhost in `--env dev`), never `*`; a browser request from anywhere else gets 403 with no CORS headers. The proxy accepts only the two Yantra client ids, only the device-code and refresh grants, and refuses unknown fields such as `client_secret`. It cannot be used as a general proxy. |
| Abuse / cost | 120 requests a minute per IP (in-memory Durable Object; a cold restart lets a burst through). Free-plan limits cap spend at zero. |
| **XSS stealing the token from IndexedDB** | Any script on the page's origin can read IndexedDB; a browser has no keychain for pages. Built page has a strict CSP (`default-src 'none'`, `script-src 'self'`, `connect-src` = self, api.github.com and the relay only, no inline script); no third-party script at runtime (React and a QR encoder are bundled); `GitHub App` tokens expire in 8 h; a pasted token can be fine-grained to the workspace repos; Sign out deletes it; revoking on GitHub kills it. |
| **Shared origin on `*.github.io`** | Every Pages project under `batunii.github.io` is the same origin and can read this app's IndexedDB. Don't publish other script-running Pages sites from that account, or give Yantra a custom domain. |
| `frame-ancestors` cannot be set (Pages sends no headers, meta can't) | Framing the page gains nothing: the QR is only useful to the phone in front of it. |

## Deploying (you run these; nothing here has been deployed)

The step-by-step checklist, with exact commands, is `docs/laptop-setup.md`.

1. **Cloudflare account.** Sign up free at <https://dash.cloudflare.com/sign-up>. Open *Workers &
   Pages* once and pick your `workers.dev` subdomain (e.g. `batunii` → `*.batunii.workers.dev`).
   Turn on 2FA.
2. **Deploy the relay.**
   ```bash
   cd relay
   npm ci
   npx wrangler login        # opens the browser once
   npx wrangler deploy       # prints https://yantra.<subdomain>.workers.dev
   ```
   If the web app will live on another origin (a custom domain), put it in `ALLOWED_ORIGINS` in
   `wrangler.toml` first. Check it:
   `curl -i -X OPTIONS -H "Origin: https://batunii.github.io" https://yantra.<subdomain>.workers.dev/v1/pair/AAAAAAAAAAAAAAAAAAAAAA`
   should answer `204` with `access-control-allow-origin: https://batunii.github.io`.
3. **Tell the web build where the relay is.** On GitHub: the repository → *Settings → Secrets and
   variables → Actions → Variables → New repository variable*: `YANTRA_RELAY_URL` =
   `https://yantra.<subdomain>.workers.dev`.
4. **Enable Pages.** *Settings → Pages → Build and deployment → Source: GitHub Actions.*
5. **The address.** Pages serves a repository at `https://batunii.github.io/<repo name>/`, and this
   repository is `YANTRA`, so it would be `/YANTRA/`. For `batunii.github.io/yantra`, rename the
   repository to `yantra` (*Settings → General*; GitHub redirects the old URLs). The phone's pairing
   screen tells people `batunii.github.io/yantra` (`LAPTOP_ADDRESS` in `ui/pair/PairScreen.kt`) —
   change it if you choose otherwise.
6. **Publish.** Push to `main` (the workflow runs on changes under `web/`), or *Actions → Web app to
   Pages → Run workflow*.
7. **Pair.** Install the new phone build; *Settings → Pair a laptop*; open the site on the laptop
   and scan.

## What is left

**Sync (the honest state).** Stage 1 ships **per-file writes that merge instead of clobbering**:
reads bypass the HTTP cache (`cache: 'no-store'` — the iOS ETag bug), and a write the phone beat to
GitHub (409) fetches the current file, runs `mergePage(base, ours, theirs)` with Android's rules,
and writes the result on top with the new sha as precondition (three tries). The phone sees an
ordinary commit and merges as it always does. What is **not** there yet, in order:

1. **A local working copy in IndexedDB** (pages + base snapshot per file), so the app opens offline
   and edits queue while offline. Today every open reads the tree from GitHub.
2. **Multi-file commits through the Git Data API** — iOS's `GitHub.swift` + `SyncEngine.swift`:
   blobs → tree → commit → `PATCH refs/heads/yantra-tasks` with a fast-forward check, rebasing on
   refusal. Needed as soon as one edit touches two files (move a task between lists, create a task
   with a page). Today every edit is one file, so one Contents-API commit is atomic enough.
3. **The rest of `ConflictResolver.resolve`**: focus-log union (`mergeLog`), "keep the local side"
   for non-page files, delete-vs-edit.
4. **An event block in the web codec**, so events are keyed by id in the merge as Android keys them
   (today they are positional prose; nothing is lost, but order can differ from the phone's).
5. A "kept both" / conflict note in the UI; periodic pull while the tab is open.

**Rows, left:** task rows follow the phone's "Shape means" rule (`web/src/format/rowMeta.ts`, ported
with `RowMetaTest.kt`'s cases). The laptop is not told which workspace is Personal, so "You" is a
chip only where the repository is someone else's or names someone else (`isShared`); there is no
12-hour setting yet (times are 24-hour); the task page has no property pills yet.

**Pairing, left:** iOS has no "Pair a laptop" yet; the phone's QR scanner needs Play services; a
paired laptop does not yet re-pair to pick up workspaces added later (pairing again merges them in).
The real approved device-flow exchange and a real refresh still need one human run (CLAUDE.md §4).

---

# Research note


*Research note, 2026-12-20. This note proposes options and changes no code.*

## The question

Can Yantra run on a laptop with no server to host or maintain, with each person's copy connected to
their own GitHub repository, either through the phone or on its own?

**Short answer: yes.** Yantra already keeps everything in the user's own GitHub repository, and
GitHub serves that repository to any client. A laptop client therefore needs no server of ours.
The only thing that pushes toward a server is **sign-in**, and the recommended path works around it.

## What already exists (more than expected)

- **`web/` is a working browser client.** It is React + TypeScript, about 2,900 lines, written in
  September 2026 and present on `main`. You can read a workspace, walk its lists, open a task as a
  page, add and retitle tasks, tick them off, reorder lines and see smart lists. Its page format is
  a port of Android's `data/format/` and is tested case by case against `PageCodecTest.kt`. A
  round-trip script re-encodes every page of a real workspace clone and gets the same bytes Kotlin
  wrote: all 17 pages passed.
- **What it lacks:** a real sync engine. Today it writes one file at a time through GitHub's
  Contents API and refuses a write if the phone changed that file first. It has no merging, no
  offline queue, no ink, no calendar or focus screens, and no sign-in button. You paste a GitHub
  token instead.
- **iOS has already solved the hard part in a browser-shaped way.** iOS syncs through GitHub's Git
  Data REST API, the same API a browser can call. It has a line-for-line port of Android's
  `mergePage` and an Android-compatible ink decoder. Sizes: `SyncEngine.swift` 339 lines,
  `ConflictResolver.swift` 193, `GitHub.swift` 738, `TokenKeeper.swift` 71. Porting these to
  TypeScript means translating code that already works, with no new design needed.
- **How much of the Android Kotlin is Android-free.** In `data/` + `domain/`, about 12,300 lines
  import nothing from Android. That includes all of `data/format`, `data/filter`, `data/search`,
  `data/label`, `data/rank` and the sync merge logic. Another 7,600 lines are tied to Android:
  Room database, WorkManager, Keystore, androidx.ink, notifications. The UI is about 37,900 lines of
  Compose, and 40 of its 90 files use Android-only APIs (Context, navigation, lifecycle,
  androidx.ink). JGit, the git library Android uses, runs on any desktop JVM. The conformance
  oracle already compiles `app/` Kotlin with the plain Kotlin compiler, with no Android SDK.

## The facts that decide the architecture (checked, December 2026)

1. **A browser can read and write GitHub repositories directly.** `api.github.com` answers a
   cross-origin preflight with `access-control-allow-origin: *` and allows
   `GET, POST, PATCH, PUT, DELETE` with an `Authorization` header. I tested this with `curl` today.
2. **A browser cannot sign in with GitHub, or renew a sign-in.** `github.com/login/device/code`
   and `github.com/login/oauth/access_token` return 404 to a CORS preflight and send no
   `access-control-allow-origin` header, even on a plain POST. I tested this today too. Every
   GitHub sign-in method (device flow, web flow, token refresh) goes through those two addresses.
   The `web/` README reached the same conclusion.
   GitHub's docs: <https://docs.github.com/en/apps/oauth-apps/building-oauth-apps/authorizing-oauth-apps>
3. **The device flow needs no client secret, and neither does refreshing a device-flow token.**
   GitHub's docs say the refresh `client_secret` is *"Required unless the user access token was
   generated using the device flow."* An installed program (phone or desktop app) can therefore
   sign in and stay signed in with only the public client id the apps already use.
   This probably also answers the open question in `CLAUDE.md` §4 ("whether a real refresh
   succeeds with `client_id` alone"): the docs say yes. One real approved token would still
   confirm it.
   <https://docs.github.com/en/apps/creating-github-apps/authenticating-with-a-github-app/refreshing-user-access-tokens>
4. **GitHub App user tokens expire after 8 hours. Refresh tokens last 6 months.**
   <https://docs.github.com/en/apps/creating-github-apps/authenticating-with-a-github-app/generating-a-user-access-token-for-a-github-app>
   Fact 2 means a pure browser app cannot do that 8-hourly renewal. A browser-only client
   therefore needs a long-lived token: a fine-grained personal access token, or an app registered
   to issue non-expiring tokens.
5. **GitHub Pages is free static hosting with nothing to run.** A public repository can publish a
   site for free. A private repository needs a paid plan to publish. Limits are a 1 GB site and
   100 GB a month of bandwidth (soft). Pages must not be used for "sensitive transactions like
   sending passwords".
   <https://docs.github.com/en/pages/getting-started-with-github-pages/github-pages-limits>
   This affects us in one way: the built app should be published from a public repository. That
   is safe because the app holds no user data. The data stays in each user's private repository.
6. **Tauri (a small desktop wrapper for a web app) makes network calls from its native side**
   through its HTTP plugin. Browser CORS rules do not apply there, so device-flow sign-in and
   renewal work exactly as they do on Android. Each allowed address must be listed in the app's
   permissions. <https://v2.tauri.app/plugin/http-client/>

## The options

### A. Web app (PWA) on GitHub Pages, talking to GitHub from the browser
- **What the user installs:** nothing. They open a URL, and can "Install app" from Chrome or Edge to
  get a window and a dock icon.
- **Sign-in:** no "Sign in with GitHub" button is possible (fact 2). The choices:
  - (a) Paste a **fine-grained personal access token** limited to the one workspace repository,
    with a guided two-minute setup. It lasts up to a year. This is what `web/` does today.
  - (b) **Link from the phone.** On the phone, "Link a laptop" runs a fresh device flow natively
    (no CORS on a phone) and shows the new token as a QR code, which the laptop reads with its
    webcam. This only works if the token does not expire, because the browser cannot renew it.
    That means the OAuth app (`repo` scope, which can reach all of the user's repositories) or a
    GitHub App with expiry turned off.
  - (c) A tiny token-exchange relay on a free serverless tier. This is hosting, which the user
    wants to avoid.
- **Sync and conflicts:** port the iOS `SyncEngine` and `mergePage` to TypeScript, keep the
  working copy in IndexedDB, and queue edits made offline.
- **Offline:** yes, once a service worker and IndexedDB are added.
- **Reuse:** `web/` already has the format layer, filters and list UI. The iOS sync is the porting
  template.
- **Effort:** about 3–5 weeks to an MVP that syncs properly.
- **Risks:** sign-in is a pasted token, which feels technical. A token in browser storage can be
  read by any script on the same origin, and every project site under one user's `*.github.io`
  shares an origin, so it should get its own domain or subdomain. Browsers can clear storage.
- **Cost:** zero.

### B. Desktop app made by wrapping the same web app in Tauri (the recommended route)
- **What the user installs:** a `.dmg`, `.msi` or `.AppImage`/`.deb` from **GitHub Releases**, about
  10 MB. Updates come from GitHub Releases too (Tauri's updater reads a JSON file there). There is
  still no server.
- **Sign-in:** a real "Sign in with GitHub" button using the **same device flow and the same GitHub
  App** as Android (`GitHubDeviceAuth`). The token renews itself (facts 3 and 6) and lives in the
  operating system's keychain.
- **Sync and conflicts:** the same TypeScript sync as option A. Optionally keep the workspace as
  real files on disk, so the user can also open it in any editor.
- **Offline:** full.
- **Reuse:** 100% of option A. Tauri adds a thin native layer, roughly 200–400 lines, for HTTP,
  keychain and updates.
- **Effort:** option A plus about 1–2 weeks.
- **Risks:** code signing. macOS needs an Apple Developer account ($99 a year, which the iOS work
  may already have) to notarise, or users must right-click and Open the first time. Windows shows a
  SmartScreen warning unless the app is signed. Builds for all three systems come from GitHub
  Actions, which are free for public repositories.
- **Cost:** zero hosting. Signing certificates are optional.

### C. Electron wrapper
This works like B, but each installer is about 100 MB, uses more memory and gains nothing for
Yantra. Pick it only if Tauri's system web view misbehaves on Linux (WebKitGTK).

### D. Compose Multiplatform Desktop, reusing the Android Kotlin
- **What the user installs:** a `.dmg`, `.msi` or `.deb` built by `jpackage`, about 80–150 MB with
  its own Java runtime, from GitHub Releases.
- **Sign-in:** the same device flow, reusing `GitHubDeviceAuth` and `TokenRenewal` directly.
- **Sync:** the **real Android sync**: JGit, `SyncEngine`, `ConflictResolver`. This is the one
  option where the merge code is the same code as Android, not a port.
- **Reuse:** high for logic (about 12,300 lines as-is, and Room now runs on desktop). For the UI,
  50 of 90 files could move over fairly directly, while 40 need their Android pieces replaced.
- **Effort:** 6–10 weeks to an MVP. Most of it is splitting `app/` into a shared module and an
  Android module, which **changes the Android project's structure**. That conflicts with the rule
  that Android is frozen.
- **Risks:** androidx.ink has no desktop version, so sketches would need a port like iOS's.
  Startup is heavier. A Linux aarch64 build needs care.
- **Cost:** zero.

### E. The phone as the server (the laptop opens a page served by the phone)
- The user installs nothing on the laptop. The phone runs a small web server, and the laptop
  connects over Wi-Fi or Tailscale.
- **Problems:** it only works while the phone is nearby, awake and on the same network. Android
  stops background servers, and iOS does not allow them at all. Phone-to-laptop TLS and pairing are
  fiddly. With the phone in a pocket on another network, the laptop has nothing.
- **Verdict:** the phone is good for *pairing* (the QR link in A(b)). It is a poor *server*.

### F. A plain git clone plus an editor (Obsidian, VS Code) and maybe a small helper
- **What the user installs:** git, an editor and a sync plugin (for example Obsidian Git).
- **It works today, for reading.** Pages are readable Markdown.
- **What breaks when a person edits by hand:**
  - Every task line carries a `^uuid` anchor and tokens such as `!High` and `#label`.
  - Events are written as `@ 2026-09-23T11:00/PT30M … loc:… ext:…`.
  - Typing a new line gives a task with no id.
  - Editors may reflow, turn Windows line endings on or off, or reorder front matter.

  The codec tolerates a lot: conformance includes CRLF, BOM, missing and garbage fields. But
  editors churn diffs, and calendar, focus and ink cannot be edited at all.
- **Verdict:** a useful read-and-quick-edit fallback for power users. It is not a product.

### G. Compile the Kotlin format layer to JavaScript or WebAssembly
`data/format` is 1,800 lines, but it relies on `java.time` and `java.text.BreakIterator`, which do
not exist in Kotlin/JS or Kotlin/Wasm. It would have to be rewritten on `kotlinx-datetime`, and
date parsing is exactly where byte-for-byte drift hides. The TypeScript port already exists and is
checked against Kotlin's own output by `conformance/tools/oracle.sh` and `web/scripts/roundtrip.ts`.
**Not worth it.** Use the conformance fixtures to keep TypeScript honest instead.

### H. Free extras worth knowing about
- **Apple Silicon Macs can run the iOS app unchanged** ("Designed for iPad" on the Mac). It costs
  nothing to build, but it needs App Store or TestFlight distribution, and the free signing used
  today will not do. This is an interim option for Mac users only.
- **ChromeOS** runs the Android app as-is. Windows' Android subsystem was retired in 2025, so it is
  not an option.

## Comparison

| Option | User installs | GitHub sign-in | Merging and conflicts | Offline | Reuse | MVP effort | Hosting |
|---|---|---|---|---|---|---|---|
| **A. PWA on Pages** | Nothing (URL) | Pasted token, or QR from phone | Port iOS `mergePage` to TypeScript | Yes (IndexedDB) | `web/` + iOS template | 3–5 wk | Free (Pages) |
| **B. Tauri desktop** ★ | ~10 MB installer | Real device flow, auto-renew | Same as A | Full | All of A | A + 1–2 wk | None |
| C. Electron | ~100 MB installer | Real device flow | Same as A | Full | All of A | A + 1–2 wk | None |
| D. Compose Desktop | ~100 MB installer | Real device flow (shared code) | Android's own JGit merge | Full | ~12k LOC logic + half of UI | 6–10 wk | None |
| E. Phone as server | Nothing | Through the phone | Phone's | No | Android app | 3–4 wk | None, but phone must be near |
| F. Git clone + editor | git + editor | git credentials | Git's (line merge) | Yes | None | ~0 | None |
| G. Kotlin to JS/Wasm | (part of A) | — | — | — | Format only, after rewrite | +3 wk | — |

Feature coverage is the same for A to D. In the first MVP, lists, pages, capture, smart lists and
sync can all be done. Calendar and focus timer follow later. Ink starts view-only, and drawing on a
laptop comes later via a port of the iOS ink code. Home-screen widgets, reminders, the Live Activity
and the share sheet do not apply to a laptop. Desktop notifications can stand in for reminders in
B, C and D.

## Recommendation

**Primary: one web codebase (`web/`), shipped two ways.**
1. As a **Tauri desktop app** on GitHub Releases. This is what most people should use: a real
   "Sign in with GitHub", it stays signed in, and it works offline.
2. The same build on **GitHub Pages**, for when you cannot install anything. Sign-in there uses a
   pasted fine-grained token or a QR code from the phone.

Why:
- It builds on the client that already exists and already matches Android byte for byte on real
  data.
- It follows the sync design iOS has already made to work over the same REST API.
- It leaves Android untouched.
- It costs nothing to run.
- The one browser limitation, sign-in, goes away inside the desktop wrapper.

**Fallback: Compose Multiplatform Desktop (D).** Switch to it if keeping a third implementation of
the format and merge logic in step becomes the main cost. Signs of that: the TypeScript port keeps
drifting from Kotlin, or the conformance suite grows faster than features. Its price is restructuring
the Android project and a larger install.

## Phased plan

**Phase 0: decide and settle (2–3 days)**
- Which laptops matter: macOS, Windows, Linux, and which chip?
- Get one approved device-flow token and refresh it with only the client id, to confirm fact 3. This
  also closes the open sync question for both phones.
- Choose a public repository to build and publish the web app from.
- Choose which GitHub identity the desktop app signs in with. Reuse the existing GitHub App
  (`Iv23…`) and enable the device flow for it.

**Phase 1: MVP, lists and pages that sync (3–5 weeks), shipped first as the Pages PWA**
- Port the iOS `GitHub.swift`, `SyncEngine`, `ConflictResolver.mergePage` and `TokenKeeper` to
  TypeScript, and run them against the same `conformance/` fixtures.
- Include the iOS fixes for an empty repository returning 409 and for cache bypass.
- Store the working copy and base snapshot in IndexedDB, with an offline edit queue and a
  "Keep both" conflict screen.
- Pages: blocks with basic document editing (Enter splits a block, Backspace joins two).
- Lists: Rename, Move and Delete. Multi-workspace Home.
- Publish to GitHub Pages from GitHub Actions on its own domain or subdomain.
- Sign-in by fine-grained token, with step-by-step instructions.

**Phase 2: desktop app (1–2 weeks)**
- Wrap the app in Tauri.
- Add device-flow sign-in with automatic renewal, ported from `TokenRenewal`'s outcomes, and store
  the token in the system keychain.
- Build installers for macOS, Windows and Linux in GitHub Actions and attach them to Releases.
- Turn on the Tauri updater, reading from Releases.
- Optional: keep the workspace as a folder of files on disk.

**Phase 3: breadth (ongoing, as needed)**
- Calendar (read, then edit).
- Focus timer and its ledger.
- Ink: view first, via the iOS `InkBlob` decoder ported to TypeScript, then drawing.
- "Link a laptop" QR on the phones.
- Desktop notifications for reminders.

## Key unknowns

- **Which laptop operating systems and chips to support.** This decides the signing cost and
  whether the iOS-on-Mac stopgap is worth it.
- **Whether a real device-flow refresh works with only the client id.** The docs say yes; it is
  untested here.
- **Whether the app source can live in a public repository.** If not, Pages needs a paid plan, or
  a small separate public repository just for the built site.
- **Tauri on Linux.** WebKitGTK quirks on aarch64; text-editing behaviour would need checking.
- **The ongoing cost of keeping three ports of the format and merge in step** (Kotlin, Swift,
  TypeScript). The conformance fixtures are the guard; if they stop being enough, switch to D.
