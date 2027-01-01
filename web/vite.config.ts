import { defineConfig } from 'vite'
import type { Plugin } from 'vite'
import react from '@vitejs/plugin-react'
import { createHash } from 'node:crypto'
import { existsSync, readFileSync, readdirSync, rmSync, statSync, writeFileSync } from 'node:fs'
import { join, relative, resolve } from 'node:path'
import { privacyPage } from './src/site/privacyPage'

/**
 * Development only (`apply: 'serve'`): serves a workspace folder named by `YANTRA_DEV_WS` to
 * `src/dev/localBackend.ts`, so the app can be run against a local clone. Nothing of it exists in
 * a build.
 */
function devWorkspace(dir: string | undefined): Plugin {
  return {
    name: 'yantra-dev-workspace',
    apply: 'serve',
    configureServer(server) {
      if (!dir) return
      const root = resolve(dir)
      const inside = (p: string) => {
        const full = resolve(root, p)
        if (!full.startsWith(root + '/')) throw new Error('outside the workspace')
        return full
      }
      const sha = (bytes: Buffer) => createHash('sha1').update(`blob ${bytes.length}\0`).update(bytes).digest('hex')
      server.middlewares.use('/__ws', (req, res) => {
        try {
          const url = new URL(req.url ?? '/', 'http://x')
          if (url.pathname === '/list') {
            const out: Array<{ path: string; sha: string }> = []
            const walk = (d: string) => {
              for (const e of readdirSync(d)) {
                if (e === '.git') continue
                const p = join(d, e)
                if (statSync(p).isDirectory()) walk(p)
                else out.push({ path: relative(root, p), sha: sha(readFileSync(p)) })
              }
            }
            walk(root)
            res.setHeader('content-type', 'application/json')
            res.end(JSON.stringify(out))
          } else if (url.pathname === '/read') {
            res.end(readFileSync(inside(url.searchParams.get('path') ?? '')))
          } else if (url.pathname === '/write' && req.method === 'PUT') {
            const chunks: Buffer[] = []
            req.on('data', (c: Buffer) => chunks.push(c))
            req.on('end', () => {
              const body = Buffer.concat(chunks)
              writeFileSync(inside(url.searchParams.get('path') ?? ''), body)
              res.setHeader('content-type', 'application/json')
              res.end(JSON.stringify({ sha: sha(body) }))
            })
          } else if (url.pathname === '/delete' && req.method === 'DELETE') {
            // Already gone is done, as GitHub's 404 is to the real backend.
            const full = inside(url.searchParams.get('path') ?? '')
            if (existsSync(full)) rmSync(full)
            res.end()
          } else {
            res.statusCode = 404
            res.end()
          }
        } catch (e) {
          res.statusCode = 400
          res.end(String(e))
        }
      })
    },
  }
}

/**
 * The Content-Security-Policy, added to the built page only.
 *
 * Only in the build because Vite's dev server injects an inline script for hot reload, which this
 * policy rightly forbids. The built page needs nothing inline: one module script from this origin,
 * a stylesheet from this origin, and network access to exactly two places — GitHub's API and the
 * relay. A token in this page's storage is only as safe as the page's scripts, so the policy is the
 * main guard against a script that should not be here (see auth/credentials.ts).
 *
 * `frame-ancestors` cannot be set from a <meta> tag and GitHub Pages sets no headers; clickjacking
 * this page gains nothing without the QR, which only the real screen shows.
 */
function csp(relay: string | undefined): Plugin {
  const connect = ["'self'", 'https://api.github.com', ...(relay ? [new URL(relay).origin] : [])]
  const policy = [
    "default-src 'none'",
    "script-src 'self'",
    "style-src 'self'",
    "font-src 'self'",
    "img-src 'self' data: blob: https://avatars.githubusercontent.com",
    `connect-src ${connect.join(' ')}`,
    "manifest-src 'self'",
    "base-uri 'none'",
    "form-action 'none'",
    "object-src 'none'",
  ].join('; ')
  return {
    name: 'yantra-csp',
    apply: 'build',
    transformIndexHtml: (html) => html.replace(
      '<meta charset="UTF-8" />',
      `<meta charset="UTF-8" />\n    <meta http-equiv="Content-Security-Policy" content="${policy}" />\n    <meta name="referrer" content="no-referrer" />`,
    ),
  }
}

/**
 * Build only: writes `/privacy/` from `docs/PRIVACY.md`, the same file the Android app links to, so
 * the site's policy is never a second copy that drifts. See src/site/privacyPage.ts.
 */
function privacy(base: string): Plugin {
  return {
    name: 'yantra-privacy',
    apply: 'build',
    generateBundle() {
      const source = readFileSync(resolve(__dirname, '../docs/PRIVACY.md'), 'utf8')
      this.emitFile({ type: 'asset', fileName: 'privacy/index.html', source: privacyPage(source, base) })
      this.emitFile({ type: 'asset', fileName: 'privacy/site.css', source: readFileSync(resolve(__dirname, 'src/site/site.css'), 'utf8') })
    },
  }
}

const BASE = process.env.VITE_BASE ?? '/'

export default defineConfig({
  // `/YANTRA/` (or whatever the repository is called) on GitHub Pages — the workflow sets it.
  base: BASE,
  plugins: [react(), csp(process.env.VITE_RELAY_URL), privacy(BASE), devWorkspace(process.env.YANTRA_DEV_WS)],
})
