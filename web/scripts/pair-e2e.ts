/**
 * Pairing, end to end, with this script playing the phone.
 *
 *   (cd ../relay && npx wrangler dev --env dev)    # the relay on 127.0.0.1:8787
 *   npm run dev                                     # the web app on localhost:5173
 *   npx vite-node scripts/pair-e2e.ts [--shots <dir>]
 *
 * Opens the pairing screen in a real browser, reads the QR's link from the dev-only `data-pair`
 * attribute, seals a bundle exactly as the phone would (web/src/pair/crypto.ts is a faithful twin of
 * PairCrypto.kt, pinned by conformance/pair/vector.json), posts it to the relay, and checks the
 * laptop opens it and shows the phone's name and workspace count.
 *
 * What it cannot do is approve the GitHub device code — that needs a person signed in on
 * github.com — so the run ends at "Approve on GitHub to finish". The device code it causes is real
 * and simply expires unused.
 */
import { existsSync, mkdirSync } from 'node:fs'
import { chromium } from 'playwright'
import { confirmationCode, sealParcel, unb64url } from '../src/pair/crypto'
import type { Bytes } from '../src/pair/crypto'

const URL_ = process.env.YANTRA_URL ?? 'http://localhost:5173'
const shotsAt = process.argv.indexOf('--shots')
const shots = shotsAt > 0 ? process.argv[shotsAt + 1] : undefined
if (shots) mkdirSync(shots, { recursive: true })

const SYSTEM = ['/usr/bin/chromium', '/usr/bin/google-chrome', '/usr/bin/chromium-browser'].find((p) => existsSync(p))
const browser = await chromium.launch(SYSTEM ? { executablePath: SYSTEM } : {})
let failed = false
const check = (ok: boolean, msg: string) => { console.log(`${ok ? '✓' : '✗'} ${msg}`); if (!ok) failed = true }

for (const scheme of ['dark', 'light'] as const) {
  const page = await browser.newPage({ viewport: { width: 1280, height: 820 }, colorScheme: scheme })
  const errors: string[] = []
  page.on('pageerror', (e) => errors.push(String(e)))
  await page.goto(URL_, { waitUntil: 'load' })
  const tile = page.locator('.qr-tile[data-pair]')
  await tile.waitFor({ timeout: 20_000 })
  const link = (await tile.getAttribute('data-pair'))!
  const q = new URL(link).searchParams
  check(link.startsWith('yantra://pair?v=1&'), `${scheme}: the QR carries a pairing link`)

  const shown = (await page.locator('.match-digits').innerText()).trim()
  const derived = await confirmationCode(unb64url(q.get('k')!))
  check(shown === derived, `${scheme}: the number on screen (${shown}) is the one the phone derives`)
  if (shots) await page.screenshot({ path: `${shots}/pair-${scheme}.png` })

  const bundle = {
    v: 1, ack: q.get('u'), login: 'octocat', method: 'Full', device: 'Test phone',
    workspaces: [
      { name: 'Personal', slug: 'octocat/yantra-tasks', branch: 'yantra-tasks', color: 'Moss' },
      { name: 'Work', slug: 'octo-org/plans', branch: 'yantra-tasks', color: 'Blue' },
    ],
    settings: { theme: 'DARK', accent: 'RANI' },
  }
  const sealed = await sealParcel(unb64url(q.get('k')!), q.get('s')!, new TextEncoder().encode(JSON.stringify(bundle)) as Bytes)
  const posted = await fetch(`${q.get('r')}/v1/pair/${q.get('s')}`, { method: 'POST', body: sealed })
  check(posted.status === 201, `${scheme}: the relay took the parcel (${posted.status})`)

  const status = page.locator('.status.on')
  await status.waitFor({ timeout: 10_000 })
  const said = await status.innerText()
  check(/Paired with Test phone · 2 workspaces/.test(said), `${scheme}: the laptop opened it — "${said.replace(/\s+/g, ' ')}"`)
  const again = await fetch(`${q.get('r')}/v1/pair/${q.get('s')}`, { method: 'POST', body: sealed })
  check(again.status === 409, `${scheme}: a second parcel into the same session is refused (${again.status})`)
  if (shots) await page.screenshot({ path: `${shots}/paired-${scheme}.png` })

  await page.locator('.pair-other .word-key').first().click()
  if (shots) await page.screenshot({ path: `${shots}/other-${scheme}.png`, fullPage: true })
  check(errors.length === 0, `${scheme}: no page errors ${errors.join('; ')}`)
  await page.close()
}

const narrow = await browser.newPage({ viewport: { width: 390, height: 844 }, colorScheme: 'dark' })
await narrow.goto(URL_, { waitUntil: 'load' })
await narrow.locator('.qr-tile[data-pair]').waitFor({ timeout: 20_000 })
if (shots) await narrow.screenshot({ path: `${shots}/pair-narrow.png`, fullPage: true })

await browser.close()
process.exit(failed ? 1 : 0)
