# Yantra on the web

The same workspaces, in a browser. Not a mirror of the Android app and not a separate product: both
clients read and write the *same* Markdown files in the *same* git repository, so the thing that
matters most here is not the UI — it is agreeing, byte for byte, about what a page file looks like.

## The format is the contract

`src/format/` is a port of `data/format/` from the Android app. It exists because the phone will
read what the browser wrote on the very next sync, and a client that emits subtly different
Markdown does not produce a bug you notice — it produces a diff on every file, every time, and a
merge conflict on anything two devices touched.

Two layers of test hold that line:

- **`src/format/pageCodec.test.ts`** — ported case for case from `PageCodecTest.kt`. Where a case
  here disagrees with the Kotlin suite, this port is wrong.
- **`scripts/roundtrip.ts`** — a differential test against real files. Point it at a workspace clone
  and it decodes and re-encodes every page, expecting bytes identical to what Kotlin wrote:

      npx vite-node scripts/roundtrip.ts ~/path/to/a/workspace/clone

  The unit suite pins the behaviour this port was *written* to have; this pins the behaviour it must
  actually have. It currently passes on all 17 pages of a real two-workspace install.

## The front page

A visitor who is not signed in sees what Yantra is first (`src/ui/Landing.tsx`): what it does, the
Android download, and **Sign in**, which is `#sign-in` — the pairing screen below, with a way back.
A browser that is already signed in goes straight to its workspaces. The picture on it is the web
app's own `?demo` workspace, so it holds nobody's real tasks.

`/privacy/` is `docs/PRIVACY.md`, written into a static page at build time
(`src/site/privacyPage.ts`), so the app, the Play listing and the site link to one text. When the
app is listed on Play, set `PLAY_URL` in `src/config.ts` and the download key becomes the store's.

## Signing in: pairing with the phone

A browser can read and write repositories directly (`api.github.com` sends
`access-control-allow-origin: *`), but it cannot *sign in*: GitHub's device-flow and token endpoints
send no CORS headers. The small Cloudflare Worker in `../relay/` forwards exactly those two requests,
and also carries the sealed pairing parcel from the phone. The first screen (`src/ui/Pair.tsx`) shows
a QR code; the phone scans it (Settings → Pair a laptop), sends the workspace list sealed to this
tab's key, and the person approves this laptop's own GitHub code. The design, the security notes and
the deploy steps are in `../docs/laptop-strategy.md`. A pasted fine-grained token still works, under
"Other ways to sign in".

## What works so far

The daily loop: read a workspace, walk its lists, open a task as a page, add tasks, retitle them and
tick them off. Emphasis is rendered rather than shown as asterisks.

Writes go straight to GitHub's Contents API with the blob sha as a precondition, so a write that
would clobber something the phone committed in the meantime is refused rather than applied — the
client has no merge machinery and should not pretend to. Every mutation goes through one path that
applies the edit on screen first, then the file, and puts the old page back if the write fails: a
tick left showing after a failed save claims something the repository does not say.

Capture and retitle both hand the typed text to the page codec's own parser rather than
re-implementing the tokens, so `Buy milk #shop !high` is split exactly as a line in a file would be
— including the rule that keeps the hash in `Buy #2 pencils`.

Smart lists are evaluated rather than compiled. Android turns a rule into SQL over Room; there is no
SQL here, so `src/filter/` walks the pages already in memory. Same semantics, different machine —
which is exactly the kind of second implementation that drifts, so its tests use the rule JSON
copied verbatim out of a live workspace rather than rules invented to be passed.

**A clause this client cannot answer does not evaluate to false.** Android's own note on smart lists
says why: a Today quietly missing half your tasks is worse than no Today. Unsupported clauses — a
user-defined property, a cross-workspace rule — are collected and reported above the list, which is
shown short rather than shown wrong.

Reordering is a drag on the grip, or Alt+↑/↓ and Tab from the keyboard. It moves **one line**, not a
subtree: indentation on a page is layout, not parentage — a task's children live on its own page —
and every structural change re-clamps the run so the first line sits flush left and no line is more
than one step deeper than the one above it. That is `WorkspaceWriter.normalizeIndents`, and skipping
it is how dragging a block to the top leaves an indent with nothing to be indented under.

A write the phone beat to GitHub is no longer refused: the current file is fetched and merged with
Android's own `mergePage` rules (`src/sync/merge.ts`), and the result written on top.

Not here yet: an offline working copy, multi-file commits, ink, images and the focus ledger — see
"What is left" in `../docs/laptop-strategy.md`.

## Running it

    npm install
    npm test              # the format, filter and workspace suites
    npm run dev           # then open /?demo to look around without a token
    npm run test:ui       # drag and keyboard, in a real browser, against /?demo

    (cd ../relay && npx wrangler dev --env dev)   # the relay, for pairing and sign-in
    npx vite-node scripts/pair-e2e.ts             # pairing end to end, the script playing the phone

`?demo` opens a synthetic workspace — no token, no network — which is also how the UI is tested. A
list is deep-linkable as `#<page-id>`.
