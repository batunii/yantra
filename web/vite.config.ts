import { defineConfig } from 'vite'
import type { Plugin } from 'vite'
import react from '@vitejs/plugin-react'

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
    "img-src 'self' data: https://avatars.githubusercontent.com",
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

export default defineConfig({
  // `/YANTRA/` (or whatever the repository is called) on GitHub Pages — the workflow sets it.
  base: process.env.VITE_BASE ?? '/',
  plugins: [react(), csp(process.env.VITE_RELAY_URL)],
})
