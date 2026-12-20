import { useCallback, useEffect, useMemo, useState } from 'react'
import { GitHubClient, GitHubError } from './github/client'
import { demoBackend, githubBackend } from './backend'
import { clearCredential, loadCredential, saveCredential } from './auth/credentials'
import type { Credential } from './auth/credentials'
import { DeviceAuth } from './auth/deviceFlow'
import { TokenKeeper } from './auth/renewal'
import { RELAY_URL } from './config'
import type { PairBundle } from './pair/payload'
import {
  DEFAULT_BRANCH, PALETTE, applyAppearance, mergeWorkspaces, readWorkspaces, writeAppearance, writeWorkspaces,
} from './prefs'
import type { WorkspaceRef } from './prefs'
import { Pair } from './ui/Pair'
import { WorkspaceView } from './ui/WorkspaceView'
import { FocusHost } from './ui/Focus'
import type { Space } from './focus/store'
import { clearBlobs } from './github/blobCache'
import { localBackend } from './dev/localBackend'
import './ui/app.css'

/** `?demo` opens a synthetic workspace with no token and no network. */
const DEMO = new URLSearchParams(location.search).has('demo')
/** `?dev` (dev server only) opens the folder named by `YANTRA_DEV_WS` — see src/dev/localBackend.ts. */
const LOCAL = import.meta.env.DEV && new URLSearchParams(location.search).has('dev')
const LOCAL_BACKEND = LOCAL ? localBackend() : null
/** Who the demo pretends you are, so its shared tasks can say "You". */
const DEMO_LOGIN = 'batunii'
/** The workspaces the focus timer watches in the demo and the local dev build (one each). */
const DEMO_SPACES: Space[] = [{ key: demoBackend.label, backend: demoBackend }]
const LOCAL_SPACES: Space[] = LOCAL_BACKEND ? [{ key: LOCAL_BACKEND.label, backend: LOCAL_BACKEND }] : []

applyAppearance()

type Auth =
  | { kind: 'loading' }
  | { kind: 'signedOut'; notice: string | null }
  | { kind: 'signedIn'; login: string; avatarUrl: string }

export function App() {
  const [auth, setAuth] = useState<Auth>({ kind: 'loading' })
  const [workspaces, setWorkspaces] = useState<WorkspaceRef[]>(() => readWorkspaces())
  const [active, setActive] = useState<string | null>(() => readWorkspaces()[0]?.slug ?? null)

  /** One keeper for the tab, so every request shares one renewal in flight (see auth/renewal.ts). */
  const keeper = useMemo(() => new TokenKeeper(
    { load: loadCredential, save: saveCredential, clear: clearCredential },
    RELAY_URL ? new DeviceAuth(RELAY_URL) : null,
  ), [])
  const client = useMemo(() => new GitHubClient(() => keeper.token()), [keeper])

  /** Checks the stored sign-in, renewing it first if it is due. */
  const check = useCallback(async () => {
    const outcome = await keeper.renewIfNeeded()
    if (outcome === 'NeedsSignIn') {
      setAuth({ kind: 'signedOut', notice: 'GitHub ended this laptop’s sign-in. Pair again to carry on.' })
      return
    }
    const held = await loadCredential()
    if (!held) { setAuth({ kind: 'signedOut', notice: null }); return }
    // Open the workspace on the stored sign-in straight away and confirm it alongside: waiting
    // for `/user` first put a whole round trip in front of every page load. A refusal still signs
    // out below; the workspace's own reads would fail the same way meanwhile.
    if (held.login) setAuth((a) => (a.kind === 'signedIn' ? a : { kind: 'signedIn', login: held.login, avatarUrl: '' }))
    try {
      const u = await client.login()
      if (u.login !== held.login) await saveCredential({ ...held, login: u.login })
      setAuth({ kind: 'signedIn', login: u.login, avatarUrl: u.avatarUrl })
    } catch (e) {
      if (e instanceof GitHubError && e.status === 401) {
        // Revoked or expired with nothing to renew it: the credential is scrap.
        await clearCredential()
        await clearBlobs()
        setAuth({ kind: 'signedOut', notice: 'GitHub no longer accepts this laptop’s sign-in. Pair again, or paste a new token.' })
      } else {
        // Offline or GitHub unwell. Keep the credential and open the app: a sign-in screen here
        // would start a fresh device flow over a perfectly good token. The view says what failed.
        setAuth({ kind: 'signedIn', login: held.login, avatarUrl: '' })
      }
    }
  }, [keeper, client])

  useEffect(() => { if (!DEMO && !LOCAL) void check() }, [check])

  // Renew in the background as well, so a tab left open overnight is still signed in.
  useEffect(() => {
    if (auth.kind !== 'signedIn') return
    const t = setInterval(() => {
      void keeper.renewIfNeeded().then((o) => {
        if (o === 'NeedsSignIn') setAuth({ kind: 'signedOut', notice: 'GitHub ended this laptop’s sign-in. Pair again to carry on.' })
      })
    }, 60_000)
    return () => clearInterval(t)
  }, [auth.kind, keeper])

  const signedIn = useCallback(async (c: Credential, bundle: PairBundle | null) => {
    await saveCredential(c)
    if (bundle) {
      const incoming = bundle.workspaces.map((w) => ({ slug: w.slug, name: w.name, branch: w.branch, ...(w.color ? { color: w.color } : {}) }))
      const next = mergeWorkspaces(readWorkspaces(), incoming)
      writeWorkspaces(next)
      setWorkspaces(next)
      setActive((a) => a ?? next[0]?.slug ?? null)
      if (bundle.settings) writeAppearance(bundle.settings)
    }
    await check()
  }, [check])

  const signOut = useCallback(async () => {
    await clearCredential()
    // The cached pages are this person's; they go with the sign-in.
    await clearBlobs()
    setAuth({ kind: 'signedOut', notice: null })
  }, [])

  const addRepo = useCallback((slug: string) => {
    setWorkspaces((prev) => {
      const next = mergeWorkspaces(prev, [{ slug, branch: DEFAULT_BRANCH }])
      writeWorkspaces(next)
      return next
    })
    setActive(slug)
  }, [])

  const current = workspaces.find((w) => w.slug === active) ?? null
  const backend = useMemo(
    () => (current ? githubBackend(client, current.slug, current.branch) : null),
    [client, current?.slug, current?.branch], // eslint-disable-line react-hooks/exhaustive-deps
  )
  // Every workspace, for the focus timer: one clock across them all, as on the phone.
  const focusSpaces = useMemo<Space[]>(
    () => workspaces.map((w) => ({ key: w.slug, name: w.name, backend: githubBackend(client, w.slug, w.branch) })),
    [client, workspaces],
  )

  if (LOCAL_BACKEND) {
    return (
      <div className="app">
        <header className="chrome">
          <div className="brand">
            <span className="wordmark">Yantra</span>
            <span className="chrome-sep">/</span>
            <span className="repo on">local</span>
          </div>
        </header>
        <FocusHost spaces={LOCAL_SPACES} me={new URLSearchParams(location.search).get('me') ?? undefined}>
          <WorkspaceView backend={LOCAL_BACKEND} me={new URLSearchParams(location.search).get('me') ?? undefined} />
        </FocusHost>
      </div>
    )
  }

  if (DEMO) {
    return (
      <div className="app">
        <header className="chrome">
          <div className="brand">
            <span className="wordmark">Yantra</span>
            <span className="chrome-sep">/</span>
            <span className="repo on">demo</span>
          </div>
          <a className="ghost" href={location.pathname}>Leave the demo</a>
        </header>
        <FocusHost spaces={DEMO_SPACES} me={DEMO_LOGIN}>
          <WorkspaceView backend={demoBackend} me={DEMO_LOGIN} />
        </FocusHost>
      </div>
    )
  }

  if (auth.kind === 'loading') return <main className="app" aria-busy="true" />

  if (auth.kind === 'signedOut') {
    return <Pair relay={RELAY_URL} onSignedIn={(c, b) => { void signedIn(c, b) }} notice={auth.notice} />
  }

  return (
    <div className="app">
      <header className="chrome">
        <div className="brand">
          <span className="wordmark">Yantra</span>
          <span className="chrome-sep">/</span>
          <RepoPicker workspaces={workspaces} active={active} onPick={setActive} onAdd={addRepo} />
        </div>
        <button className="ghost" onClick={() => { void signOut() }} title={`Signed in as ${auth.login}`}>
          {auth.avatarUrl && <img src={auth.avatarUrl} alt="" width={22} height={22} className="avatar" />}
          Sign out
        </button>
      </header>
      <FocusHost spaces={focusSpaces} me={auth.login}>
        {current && backend
          ? <WorkspaceView key={current.slug} backend={backend} me={auth.login} owner={current.slug.split('/')[0]} />
          : <Empty onAdd={addRepo} />}
      </FocusHost>
    </div>
  )
}

function RepoPicker({ workspaces, active, onPick, onAdd }: {
  workspaces: WorkspaceRef[]
  active: string | null
  onPick: (s: string) => void
  onAdd: (s: string) => void
}) {
  const dark = !matchMedia('(prefers-color-scheme: light)').matches
  return (
    <span className="repo-picker">
      {workspaces.map((w) => {
        const swatch = w.color ? PALETTE[w.color] : undefined
        return (
          <button key={w.slug} className={w.slug === active ? 'repo on' : 'repo'} onClick={() => onPick(w.slug)} title={w.slug}>
            {swatch && <span className="ws-dot" style={{ background: dark ? swatch.dark : swatch.light }} aria-hidden />}
            {w.name ?? w.slug.split('/')[1]}
          </button>
        )
      })}
      <button className="repo add" aria-label="Add a workspace" onClick={() => {
        const slug = prompt('Repository holding a workspace, as owner/name')
        if (slug?.includes('/')) onAdd(slug.trim())
      }}>+</button>
    </span>
  )
}

function Empty({ onAdd }: { onAdd: (s: string) => void }) {
  return (
    <main className="empty">
      <h1>No workspace yet</h1>
      <p>
        A workspace is a git repository with a <code>{DEFAULT_BRANCH}</code> branch — the same one the
        Android app pushes to. Pair with your phone to bring them all over, or add one by name.
      </p>
      <button className="primary" onClick={() => {
        const slug = prompt('Repository, as owner/name')
        if (slug?.includes('/')) onAdd(slug.trim())
      }}>Add a repository</button>
    </main>
  )
}

export { GitHubError }
