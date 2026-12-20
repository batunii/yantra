# Putting Yantra on a laptop: the setup checklist

Everything here is yours to run: it needs your Cloudflare login and your GitHub settings. The code is
ready and tested (relay: 14 tests and a deploy dry run; web app: 117 tests and a production build).
Nothing has been deployed. Why each piece exists: `docs/laptop-strategy.md`.

What you end up with:

- **The site** at `https://batunii.github.io/yantra/`, served by GitHub Pages for free.
- **The relay** at `https://yantra.<your-subdomain>.workers.dev`, on Cloudflare Workers' free
  plan. It only passes the pairing hand-off between laptop and phone, plus GitHub's sign-in calls,
  which browsers can't make directly. It stores nothing and logs nothing.

Time: about 20 minutes, most of it clicking through sign-ups.

---

## 1. Rename the repository to `yantra` (recommended)

Pages serves a repository at `batunii.github.io/<repo name>/`, so `YANTRA` gives `/YANTRA/`. The
phone's pairing screen already tells people `batunii.github.io/yantra` (`LAPTOP_ADDRESS` in
`app/src/main/java/ie/shoonya/yantra/ui/pair/PairScreen.kt`).

```bash
gh repo rename yantra -R batunii/YANTRA
git remote set-url origin https://github.com/batunii/yantra.git   # in every clone you use
```

GitHub redirects the old URLs, so existing clones and links keep working.

*If you'd rather keep the name:* change `LAPTOP_ADDRESS` to `batunii.github.io/YANTRA` instead, and
skip this step.

## 2. Cloudflare account

1. Sign up at <https://dash.cloudflare.com/sign-up> (free).
2. Open **Workers & Pages** once and choose your `workers.dev` subdomain, for example `batunii`. That
   makes the relay `https://yantra.batunii.workers.dev`.
3. Turn on two-factor sign-in (**My Profile → Authentication**). Whoever controls this account
   controls the relay, and sign-in tokens pass through the relay.

## 3. Deploy the relay

Run this **on your laptop**. `wrangler login` opens a browser and waits for it on `localhost`, so it
doesn't work over SSH. Over SSH, use the token route below instead.

```bash
git clone https://github.com/batunii/yantra.git && cd yantra/relay   # or: cd <your clone>/relay
git checkout feature/week-on-a-page                                   # until it is merged to main
npm ci
npx wrangler login
npx wrangler deploy
```

The last line prints the relay's address. **Copy it**: steps 4 and 5 need it.

*Over SSH, or on a machine without a browser:* in Cloudflare, go to **My Profile → API Tokens →
Create Token**, use the **Edit Cloudflare Workers** template and copy the token, then run:

```bash
cd relay && npm ci
CLOUDFLARE_API_TOKEN=<the token> npx wrangler deploy
```

Delete the token afterwards if you won't deploy from there again.

*Or from Cloudflare's dashboard, building straight from GitHub* (**Workers & Pages → Create →
Import a repository → batunii/yantra**): project name **`yantra`** (it must match `name` in
`relay/wrangler.toml`), build command empty, deploy command `npx wrangler deploy`, and under
**Advanced settings** the path **`relay`**. It builds from `main` unless you pick
`feature/week-on-a-page` there (or later under the Worker's **Settings → Build → Branch control**).
This route redeploys the relay whenever its code changes on that branch.

## 4. Check the relay

```bash
RELAY=https://yantra.<your-subdomain>.workers.dev
curl -si -X OPTIONS -H "Origin: https://batunii.github.io" \
  -H "Access-Control-Request-Method: GET" "$RELAY/v1/pair/AAAAAAAAAAAAAAAAAAAAAA" | head -5
```

It should answer `204` with `access-control-allow-origin: https://batunii.github.io`. A different
origin, for example `-H "Origin: https://example.com"`, must not get that header back.

## 5. Tell the site where the relay is

```bash
gh variable set YANTRA_RELAY_URL -R batunii/yantra --body "$RELAY"
```

Or on the website: **Settings → Secrets and variables → Actions → Variables → New repository
variable**, named `YANTRA_RELAY_URL`.

Without this variable the site still builds, but it only offers the paste-a-token sign-in: no QR
pairing and no "Sign in with GitHub".

## 6. Turn on GitHub Pages

```bash
gh api -X POST repos/batunii/yantra/pages -f build_type=workflow
```

Or on the website: **Settings → Pages → Build and deployment → Source: GitHub Actions**.

## 7. Publish the site

The workflow (`.github/workflows/web-pages.yml`) publishes from `main` only, and Pages' own
protection also allows only the default branch by default. So, either:

- **Merge `feature/week-on-a-page` into `main`.** The first push to `main` that touches `web/`
  publishes the site. This is the simple route.
- **Or publish from the branch now:** first allow it under **Settings → Environments →
  github-pages → Deployment branches and tags → Add rule** (`feature/week-on-a-page`), then run:
  ```bash
  gh workflow run "Web app to Pages" -R batunii/yantra --ref feature/week-on-a-page
  ```

Watch it with `gh run watch -R batunii/yantra`. When it's done, open
<https://batunii.github.io/yantra/>.

## 8. Pair

1. On the laptop, open the site. It shows a QR code.
2. On the phone: **Settings → Pair a laptop → Scan the code**.
3. Check that the numbers on both screens match.
4. Let the laptop in on GitHub when the page asks.

The laptop gets your list of workspaces and your theme. Your phone's GitHub sign-in never leaves the
phone.

---

## If something doesn't work

| What you see | Why, and what to do |
|---|---|
| The site only offers "paste a token" | The build didn't get `YANTRA_RELAY_URL`. Set it (step 5) and publish again (step 7). |
| The QR code never appears; the browser console shows a CORS or CSP error | The site isn't on `https://batunii.github.io`. Add its origin to `ALLOWED_ORIGINS` in `relay/wrangler.toml` and run `npx wrangler deploy` again. |
| The phone refuses the scanned code | The phone only accepts a relay address that starts with `https`. Set `YANTRA_RELAY_URL` to the `https://…workers.dev` address. |
| "Too many requests" | The relay limits each address; wait a minute. |
| The workflow fails at "deploy": *branch not allowed* | Step 7: merge to `main`, or add the branch to the `github-pages` environment. |
| The site is at `/YANTRA/`, not `/yantra/` | The repository wasn't renamed (step 1). |

## Costs

Both services are free at this size. Workers' free plan allows 100,000 requests a day; one pairing
uses about five. Pages is free for public repositories.
