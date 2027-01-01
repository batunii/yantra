import { escapeHtml, markdown } from './markdown'

/**
 * The privacy policy as a page of its own (`/privacy/`), written at build time from
 * `docs/PRIVACY.md` — one source for the app's Settings link, the Play listing and the site, so the
 * three cannot say different things.
 *
 * Static HTML on purpose: no script runs here, so the strictest policy is possible, and it reads the
 * same to a reviewer with scripts off, to a crawler and to a person.
 */
export function privacyPage(source: string, base: string): string {
  const { title, html } = markdown(source)
  const policy = [
    "default-src 'none'", "style-src 'self'", "font-src 'self'", "img-src 'self'",
    "base-uri 'none'", "form-action 'none'", "object-src 'none'",
  ].join('; ')
  return `<!doctype html>
<html lang="en">
  <head>
    <meta charset="UTF-8" />
    <meta http-equiv="Content-Security-Policy" content="${policy}" />
    <meta name="referrer" content="no-referrer" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
    <title>${escapeHtml(title || 'Privacy policy')}</title>
    <meta name="description" content="Yantra collects nothing: no account, no analytics, no tracking. Your tasks stay on your device and in a GitHub repository you own." />
    <link rel="icon" type="image/svg+xml" href="${base}yantra.svg" />
    <link rel="stylesheet" href="${base}privacy/site.css" />
    <meta name="theme-color" content="#2456E6" />
  </head>
  <body>
    <header class="band">
      <a class="home" href="${base}"><img src="${base}yantra.svg" alt="" width="22" height="22" /><span>Yantra</span></a>
    </header>
    <main class="doc">
${html}
    </main>
    <footer class="foot">
      <a href="${base}">About Yantra</a>
      <a href="https://github.com/batunii/yantra">Source on GitHub</a>
    </footer>
  </body>
</html>
`
}
