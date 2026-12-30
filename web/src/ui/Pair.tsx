import { useEffect, useRef, useState } from 'react'
import { YantraMark } from './YantraMark'
import { Qr } from './Qr'
import { DeviceAuth, DEFAULT_METHOD } from '../auth/deviceFlow'
import type { DeviceCode, Method } from '../auth/deviceFlow'
import type { Credential } from '../auth/credentials'
import { GitHubClient } from '../github/client'
import { confirmationCode, b64url, newLaptopKey, newSessionId, openParcel } from '../pair/crypto'
import { parseBundle, qrText } from '../pair/payload'
import type { PairBundle } from '../pair/payload'
import { sleep, waitForParcel } from '../pair/relay'
import './pair.css'

/**
 * The first screen: pair with the phone, WhatsApp-style.
 *
 * Two things run at once from the moment this opens:
 *  - **This laptop's own GitHub sign-in** (the device flow, through the relay). The laptop gets its
 *    own token: the phone's is never copied — GitHub rotates refresh tokens, so two devices sharing
 *    one would sign each other out.
 *  - **A sealed mailbox on the relay**, waiting for the phone to drop the workspace list in.
 *
 * The QR carries both halves: where the mailbox is and the key to seal for, plus the user code the
 * phone opens GitHub to approve. One scan, one approval, and the laptop has a token and knows which
 * repositories to open.
 */
type Phase =
  | { kind: 'starting' }
  | { kind: 'showing' }
  | { kind: 'paired'; bundle: PairBundle }
  | { kind: 'verifying' }
  | { kind: 'failed'; reason: string }

interface Session {
  code: DeviceCode
  qr: string
  confirm: string
}

export function Pair({ relay, onSignedIn, notice, onBack }: {
  relay: string | null
  onSignedIn: (c: Credential, bundle: PairBundle | null) => void
  notice?: string | null
  /** Back to the landing page, when this was reached from it. */
  onBack?: () => void
}) {
  const [method, setMethod] = useState<Method>(DEFAULT_METHOD)
  const [attempt, setAttempt] = useState(0)
  const [phase, setPhase] = useState<Phase>({ kind: 'starting' })
  const [session, setSession] = useState<Session | null>(null)
  const [other, setOther] = useState(!relay)
  const [mismatch, setMismatch] = useState<string | null>(null)
  const done = useRef(onSignedIn)
  done.current = onSignedIn

  useEffect(() => {
    if (!relay) return
    const ac = new AbortController()
    const auth = new DeviceAuth(relay)
    // Filled by the parcel listener; an object so the sign-in loop below reads it live.
    const got: { bundle: PairBundle | null } = { bundle: null }
    setPhase({ kind: 'starting' })
    setSession(null)
    setMismatch(null)

    void (async () => {
      const key = await newLaptopKey()
      const sid = newSessionId()
      const started = await auth.start(method)
      if (ac.signal.aborted) return
      if (started.kind === 'failed') { setPhase({ kind: 'failed', reason: started.reason }); return }
      const code = started.code
      setSession({
        code,
        qr: qrText({ relay, sid, publicKey: b64url(key.publicRaw), userCode: code.userCode }),
        confirm: await confirmationCode(key.publicRaw),
      })
      setPhase({ kind: 'showing' })

      // The phone's parcel. Optional: approving on this laptop directly also signs in.
      void waitForParcel(relay, sid, ac.signal)
        .then((bytes) => openParcel(key, sid, bytes))
        .then((plain) => {
          const b = parseBundle(plain)
          // The phone must have scanned *this* session's code. A parcel for any other is refused.
          if (b.ack !== code.userCode) throw new Error('That phone scanned a different code. Scan the one on this screen.')
          got.bundle = b
          if (!ac.signal.aborted) setPhase((p) => (p.kind === 'showing' ? { kind: 'paired', bundle: b } : p))
        })
        .catch((e: unknown) => {
          if (ac.signal.aborted) return
          setPhase({ kind: 'failed', reason: e instanceof Error ? e.message : String(e) })
        })

      // This laptop's sign-in, polled at GitHub's pace. A whole code's lifetime and no longer.
      const deadline = Date.now() + code.expiresInSecs * 1000
      let interval = code.intervalSecs
      while (!ac.signal.aborted && Date.now() < deadline) {
        await sleep(interval * 1000, ac.signal)
        if (ac.signal.aborted) return
        const r = await auth.poll(code)
        if (r.kind === 'pending' || r.kind === 'offline') continue
        if (r.kind === 'slowDown') { interval = r.intervalSecs; continue }
        if (r.kind === 'failed') { setPhase({ kind: 'failed', reason: r.reason }); return }

        setPhase({ kind: 'verifying' })
        // A moment for a parcel already on its way: the phone posts before it opens GitHub.
        if (!got.bundle) await sleep(1500, ac.signal)
        let login = ''
        try {
          login = (await new GitHubClient(r.token).login()).login
        } catch (e) {
          setPhase({ kind: 'failed', reason: e instanceof Error ? e.message : String(e) })
          return
        }
        const bundle = got.bundle
        if (bundle?.login && bundle.login.toLowerCase() !== login.toLowerCase()) {
          setMismatch(`You approved as @${login}, but your phone is signed in as @${bundle.login}. ` +
            `Its workspaces may not open here.`)
        }
        ac.abort()
        done.current({
          token: r.token,
          login,
          source: 'device',
          method: code.method,
          ...(r.refreshToken ? { refreshToken: r.refreshToken } : {}),
          ...(r.expiresInSecs !== undefined ? { expiresAt: Date.now() + r.expiresInSecs * 1000 } : {}),
        }, bundle)
        return
      }
      // The code ran out with nobody approving: a fresh one, silently.
      if (!ac.signal.aborted) setAttempt((n) => n + 1)
    })().catch((e: unknown) => {
      if (!ac.signal.aborted) setPhase({ kind: 'failed', reason: e instanceof Error ? e.message : String(e) })
    })

    return () => ac.abort()
  }, [relay, method, attempt])

  const restart = () => setAttempt((n) => n + 1)

  return (
    <main className="pair">
      <div className="pair-grid">
        <section className="pair-words rises">
          {onBack
            ? (
              <button className="pair-brand pair-back" onClick={onBack} title="About Yantra">
                <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden focusable="false">
                  <path d="M10 3.5 5.5 8 10 12.5" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
                </svg>
                <span className="pair-mark"><YantraMark size={24} /></span>
                <span className="pair-wordmark">Yantra</span>
              </button>
            )
            : (
              <div className="pair-brand">
                <span className="pair-mark"><YantraMark size={24} /></span>
                <span className="pair-wordmark">Yantra</span>
              </div>
            )}
          <h1 className="hero">Your tasks, on this laptop</h1>
          <p className="body">
            Scan the code with Yantra on your phone. It sends your workspaces, sealed so only this
            tab can open them, and asks GitHub to let this laptop in.
          </p>
          <ol className="steps">
            <Step n={1} title="On your phone, open Settings" note="Then Pair a laptop" />
            <Step n={2} title="Point it at the code" note="Check both screens show the same number" />
            <Step n={3} title="Approve on GitHub" note="Your phone opens the page and copies the code" />
          </ol>
          {notice && <p className="pair-notice">{notice}</p>}
        </section>

        {relay && (
          <section className="pair-code rises" aria-live="polite">
            {/* The link the QR encodes, exposed in dev builds only so scripts/pair-e2e.ts can play the phone. */}
            <div className="qr-tile" {...(import.meta.env.DEV && session ? { 'data-pair': session.qr } : {})}>
              {session
                ? <Qr text={session.qr} label="Pairing code for the Yantra app" />
                : <div className="qr-placeholder" aria-hidden />}
            </div>
            <div className="match">
              <span className="mono">Match this number</span>
              <span className="match-digits">{session?.confirm ?? '··· ···'}</span>
            </div>
            <Status phase={phase} onRetry={restart} />
            {mismatch && <p className="pair-notice">{mismatch}</p>}
          </section>
        )}
      </div>

      <div className="pair-other">
        <button className="word-key" aria-expanded={other} onClick={() => setOther((o) => !o)}>
          Other ways to sign in
          <svg width="16" height="16" viewBox="0 0 28 28" aria-hidden className={other ? 'turned' : ''}>
            <path d="M11 7 L18 14 L11 21" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
        </button>
        {other && (
          <div className="other-panel rises">
            {relay && session && (
              <div className="other-way">
                <h2 className="card-title">Approve on this laptop</h2>
                <p className="meta">
                  Open <a href={session.code.verificationUri} target="_blank" rel="noreferrer noopener">github.com/login/device</a> and
                  enter this code. You will add workspaces by name afterwards.
                </p>
                <CodeTile code={session.code.userCode} />
              </div>
            )}
            {relay && (
              <div className="other-way">
                <h2 className="card-title">Only the repositories I pick</h2>
                <p className="meta">
                  Signs in through Yantra's GitHub App instead, which sees only the repositories you
                  install it on. GitHub allows it two devices at most: signing in here counts as one.
                </p>
                <button
                  className="soft-key"
                  onClick={() => setMethod((m) => (m === 'Full' ? 'Restricted' : 'Full'))}
                >
                  {method === 'Full' ? 'Use the GitHub App' : 'Use all my repositories'}
                </button>
              </div>
            )}
            <PasteToken onSignedIn={(c) => done.current(c, null)} />
          </div>
        )}
      </div>
    </main>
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

function Status({ phase, onRetry }: { phase: Phase; onRetry: () => void }) {
  switch (phase.kind) {
    case 'starting': return <p className="status">Asking GitHub for a code…</p>
    case 'showing': return <p className="status"><span className="dot" aria-hidden />Waiting for your phone</p>
    case 'paired':
      return (
        <p className="status on">
          <span className="dot" aria-hidden />
          Paired with {phase.bundle.device ?? 'your phone'} · {count(phase.bundle.workspaces.length)}.
          Approve on GitHub to finish.
        </p>
      )
    case 'verifying': return <p className="status on"><span className="dot" aria-hidden />Signing in…</p>
    case 'failed':
      return (
        <div className="status failed">
          <p>{phase.reason}</p>
          <button className="soft-key" onClick={onRetry}>Start again</button>
        </div>
      )
  }
}

const count = (n: number) => (n === 1 ? '1 workspace' : `${n} workspaces`)

function CodeTile({ code }: { code: string }) {
  const [copied, setCopied] = useState(false)
  return (
    <div className="code-tile">
      <span className="code-text">{code}</span>
      <button
        className="word-key"
        onClick={() => { void navigator.clipboard?.writeText(code).then(() => setCopied(true)) }}
      >
        {copied ? 'Copied' : 'Copy'}
      </button>
    </div>
  )
}

/**
 * The fallback: a pasted personal access token. Never renewed, so a fine-grained token scoped to
 * just the workspace repositories (Contents: read and write) is the one to make.
 */
function PasteToken({ onSignedIn }: { onSignedIn: (c: Credential) => void }) {
  const [value, setValue] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  return (
    <form
      className="other-way"
      onSubmit={(e) => {
        e.preventDefault()
        const token = value.trim()
        if (!token) return
        setBusy(true)
        setError(null)
        new GitHubClient(token).login()
          .then((u) => onSignedIn({ token, login: u.login, source: 'pasted' }))
          .catch((err: unknown) => setError(err instanceof Error ? err.message : String(err)))
          .finally(() => setBusy(false))
      }}
    >
      <h2 className="card-title">Paste a token</h2>
      <p className="meta">
        A <a href="https://github.com/settings/personal-access-tokens/new" target="_blank" rel="noreferrer noopener">fine-grained token</a> limited
        to your task repositories, with Contents: read and write. It stays in this browser and goes
        only to GitHub.
      </p>
      <div className="field-row">
        <input
          className="field"
          type="password"
          autoComplete="off"
          spellCheck={false}
          placeholder="github_pat_…"
          aria-label="GitHub token"
          value={value}
          onChange={(e) => setValue(e.target.value)}
        />
        <button className="soft-key" type="submit" disabled={!value.trim() || busy}>
          {busy ? 'Checking…' : 'Continue'}
        </button>
      </div>
      {error && <p className="meta warn-text">{error}</p>}
    </form>
  )
}
