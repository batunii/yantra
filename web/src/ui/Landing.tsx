import { CONTACT, PLAY_URL, RELEASES_URL, SOURCE_URL } from '../config'
import { YantraMark } from './YantraMark'
import './pair.css'
import './landing.css'

/** Where the site's other pages live: `/yantra/` on GitHub Pages, `/` in development. */
const BASE = import.meta.env.BASE_URL

/**
 * What a visitor who is not signed in sees: what Yantra is, how to get it, and the way in.
 *
 * The site has two audiences and one address. Someone who heard of the app needs to know what it is
 * before being shown a QR code; someone who uses it needs to be one tap from their workspaces. So
 * this page leads, signing in is the top band's one key (and the hero's second), and a browser that
 * is already signed in never sees this page at all — App opens the workspace straight away.
 *
 * Built from the design system as the web draws it (theme.css, pair.css): hero 32/800, body
 * 14.5/22, SectionLabel caps, keys as capsules, surfaces at 16 found by their fill alone.
 */
export function Landing() {
  return (
    <div className="site">
      <header className="site-band">
        <a className="site-home" href={BASE}>
          <YantraMark size={22} />
          <span>Yantra</span>
        </a>
        <a className="word-key" href="#sign-in">Sign in<Forward /></a>
      </header>

      <main>
        <section className="site-hero">
          <div className="site-hero-words rises">
            <p className="site-kicker">Yet another notes, to-dos and reminders app</p>
            <h1 className="hero">Your tasks, as plain files you own</h1>
            <p className="body">
              Lists, a calendar and a focus timer, on Android and in your browser. Everything is
              Markdown in a GitHub repository of yours: no account, no server, nothing to export.
            </p>
            <div className="site-actions">
              {PLAY_URL
                ? <a className="site-solid" href={PLAY_URL}>Get it on Google Play</a>
                : <a className="site-solid" href={RELEASES_URL}>Download for Android</a>}
              <a className="site-tonal" href="#sign-in">Open on this laptop</a>
            </div>
            <p className="site-note">
              {PLAY_URL
                ? <>Or the signed APK from <a href={RELEASES_URL}>GitHub releases</a>.</>
                : <>Coming to Google Play. Until then, the signed APK from GitHub releases.</>}
            </p>
          </div>
          <figure className="site-shot rises">
            {/* The web app's own demo workspace (`?demo`), so the picture holds no one's real tasks. */}
            <picture>
              <source srcSet={`${BASE}site/laptop-dark.webp`} media="(prefers-color-scheme: dark)" />
              <img
                src={`${BASE}site/laptop-light.webp`}
                alt="Yantra in a browser: views and lists on the left, the Inbox's tasks on the right"
                width={1000} height={580}
              />
            </picture>
          </figure>
        </section>

        <section className="site-part">
          <h2 className="section-label">What it does</h2>
          <ul className="site-grid">
            <Feature title="Lists and smart lists" note="Today, overdue, #labels, priorities — tap chips to describe any list you want." />
            <Feature title="One order everywhere" note="By priority, then date, or exactly as you wrote it. Lists, calendar and widgets agree." />
            <Feature title="A calendar beside your tasks" note="Your meetings and your tasks on one day, and time set aside for the work." />
            <Feature title="A focus timer" note="A live notification while you work, and stats on where the time went." />
            <Feature title="Pages under any task" note="Notes, pictures and hand-drawn sketches, kept with the task they belong to." />
            <Feature title="Widgets and reminders" note="A list, today and your calendar on the home screen; reminders on the minute." />
          </ul>
        </section>

        <section className="site-part">
          <h2 className="section-label">Yours, not ours</h2>
          <ul className="site-grid">
            <Feature title="Plain Markdown in git" note="Readable in any editor, every change in the history, and still there if you stop using the app." />
            <Feature title="Share by sharing the repo" note="Invite someone on GitHub and you share a workspace. Each task says who added it." />
            <Feature title="No account, no tracking" note="No server of ours, no ads, no analytics. Read the privacy policy — it is short." />
          </ul>
        </section>

        <section className="site-part site-laptop">
          <div>
            <h2 className="section-label">On a laptop</h2>
            <p className="body">
              The same workspaces in your browser. Pair with the phone once; the laptop gets its own
              GitHub sign-in, and nothing passes through us.
            </p>
            <ol className="steps">
              <Step n={1} title="Open Yantra on your phone" note="Settings, then Pair a laptop" />
              <Step n={2} title="Scan the code this site shows" note="Both screens show the same number" />
              <Step n={3} title="Approve on GitHub" note="Your workspaces open here" />
            </ol>
            <a className="site-tonal" href="#sign-in">Sign in</a>
          </div>
        </section>
      </main>

      <footer className="site-foot">
        <a className="word-key" href={`${BASE}privacy/`}>Privacy policy</a>
        <a className="word-key" href={SOURCE_URL}>Source on GitHub</a>
        <a className="word-key" href={`mailto:${CONTACT}`}>Contact</a>
      </footer>
    </div>
  )
}

function Feature({ title, note }: { title: string; note: string }) {
  return (
    <li className="site-feature">
      <span className="step-title">{title}</span>
      <span className="step-note">{note}</span>
    </li>
  )
}

function Step({ n, title, note }: { n: number; title: string; note: string }) {
  return (
    <li className="step">
      <span className="step-n" aria-hidden>{n}</span>
      <span className="step-words">
        <span className="step-title">{title}</span>
        <span className="step-note">{note}</span>
      </span>
    </li>
  )
}

/** The forward mark a word that goes somewhere carries, instead of a typed "›". */
function Forward() {
  return (
    <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden focusable="false">
      <path d="M6 3.5 10.5 8 6 12.5" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}
