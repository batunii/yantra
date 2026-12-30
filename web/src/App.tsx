import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { GitHubClient, GitHubError } from './github/client'
import { demoBackend, demoStudioBackend, githubBackend } from './backend'
import { clearCredential, loadCredential, saveCredential } from './auth/credentials'
import type { Credential } from './auth/credentials'
import { DeviceAuth } from './auth/deviceFlow'
import { TokenKeeper } from './auth/renewal'
import { RELAY_URL } from './config'
import type { PairBundle } from './pair/payload'
import {
  DEFAULT_BRANCH, applyAppearance, mergeWorkspaces, readWorkspaces, writeAppearance, writeWorkspaces,
} from './prefs'
import type { WorkspaceRef } from './prefs'
import { Landing } from './ui/Landing'
import { Pair } from './ui/Pair'
import { FocusHost } from './ui/Focus'
import { Shell } from './ui/Shell'
import { WorkspacesHost } from './ui/Workspaces'
import type { SpaceRef } from './ui/Workspaces'
import { YantraMark } from './ui/YantraMark'
import { clearBlobs } from './github/blobCache'
import { localBackend } from './dev/localBackend'
import './ui/app.css'

/**
 * `?demo` opens a synthetic workspace with no token and no network; `?demo=multi` adds a second
 * invented one beside it, to show the sidebar's per-workspace sections and the calendar across both.
 */
const DEMO = new URLSearchParams(location.search).has('demo')
const DEMO_MULTI = new URLSearchParams(location.search).get('demo') === 'multi'
/** `?dev` (dev server only) opens the folder named by `YANTRA_DEV_WS` — see src/dev/localBackend.ts. */
const LOCAL = import.meta.env.DEV && new URLSearchParams(location.search).has('dev')
const LOCAL_BACKEND = LOCAL ? localBackend() : null
/** Who the demo pretends you are, so its shared tasks can say "You". */
const DEMO_LOGIN = 'batunii'
/** The workspaces of the demo and the local dev build: what the sidebar lists and the timer watches. */
const DEMO_SPACES: SpaceRef[] = [
  { key: demoBackend.label, ...(DEMO_MULTI ? { color: 'Blue' } : {}), backend: demoBackend },
  ...(DEMO_MULTI ? [{ key: demoStudioBackend.label, color: 'Plum', backend: demoStudioBackend }] : []),
]
const LOCAL_SPACES: SpaceRef[] = LOCAL_BACKEND ? [{ key: LOCAL_BACKEND.label, backend: LOCAL_BACKEND }] : []

applyAppearance()

type Auth =
  | { kind: 'loading' }
  | { kind: 'signedOut'; notice: string | null }
  | { kind: 'signedIn'; login: string; avatarUrl: string }

export function App() {
  const [auth, setAuth] = useState<Auth>({ kind: 'loading' })
  const [workspaces, setWorkspaces] = useState<WorkspaceRef[]>(() => readWorkspaces())
  /**
   * `#sign-in`: the pairing screen instead of the landing page. A hash, so the landing page's links
   * are plain links, a shared URL can open sign-in directly, and the browser's back goes back.
   */
  const [signingIn, setSigningIn] = useState(() => location.hash === '#sign-in')
  useEffect(() => {
    const read = () => setSigningIn(location.hash === '#sign-in')
    window.addEventListener('hashchange', read)
    return () => window.removeEventListener('hashchange', read)
  }, [])
  /** Drops `#sign-in` (or a signed-out page route) from the URL: the hash is the workspace's router. */
  const clearHash = useCallback((push: boolean) => {
    const bare = location.pathname + location.search
    if (push) history.pushState(null, '', bare)
    else history.replaceState(null, '', bare)
    setSigningIn(false)
  }, [])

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
    // `#sign-in` would otherwise be read as a page called "sign-in" by the workspace's router.
    clearHash(false)
    if (bundle) {
      const incoming = bundle.workspaces.map((w) => ({ slug: w.slug, name: w.name, branch: w.branch, ...(w.color ? { color: w.color } : {}) }))
      const next = mergeWorkspaces(readWorkspaces(), incoming)
      writeWorkspaces(next)
      setWorkspaces(next)
      if (bundle.settings) writeAppearance(bundle.settings)
    }
    await check()
  }, [check, clearHash])

  const signOut = useCallback(async () => {
    await clearCredential()
    // The cached pages are this person's; they go with the sign-in.
    await clearBlobs()
    clearHash(false)
    setAuth({ kind: 'signedOut', notice: null })
  }, [clearHash])

  const addRepo = useCallback((slug: string) => {
    setWorkspaces((prev) => {
      const next = mergeWorkspaces(prev, [{ slug, branch: DEFAULT_BRANCH }])
      writeWorkspaces(next)
      return next
    })
    // Open it, so what was just added is what is on screen.
    location.hash = encodeURIComponent(slug) + '/'
  }, [])
  const askForRepo = useCallback(() => {
    const slug = prompt('Repository holding a workspace, as owner/name')
    if (slug?.includes('/')) addRepo(slug.trim())
  }, [addRepo])

  // Every workspace, read once each for the sidebar, the pages, the calendar and Focus stats, and
  // watched by the focus timer: one clock across them all, as on the phone. A backend is kept
  // while its workspace's slug and branch are, so renaming one is not a re-read.
  const backends = useRef(new Map<string, ReturnType<typeof githubBackend>>())
  const spaces = useMemo<SpaceRef[]>(() => workspaces.map((w) => {
    const id = `${w.slug}@${w.branch}`
    const backend = backends.current.get(id) ?? githubBackend(client, w.slug, w.branch)
    backends.current.set(id, backend)
    return { key: w.slug, ...(w.name ? { name: w.name } : {}), ...(w.color ? { color: w.color } : {}), backend, owner: w.slug.split('/')[0] }
  }), [client, workspaces])

  if (LOCAL_BACKEND) {
    return (
      <div className="app">
        <header className="chrome">
          <div className="brand">
            <Wordmark />
            <span className="chrome-sep">/</span>
            <span className="repo on">local</span>
          </div>
        </header>
        <WorkspacesHost spaces={LOCAL_SPACES}>
          <FocusHost spaces={LOCAL_SPACES} me={new URLSearchParams(location.search).get('me') ?? undefined}>
            <Shell me={new URLSearchParams(location.search).get('me') ?? undefined} />
          </FocusHost>
        </WorkspacesHost>
      </div>
    )
  }

  if (DEMO) {
    return (
      <div className="app">
        <header className="chrome">
          <div className="brand">
            <Wordmark />
            <span className="chrome-sep">/</span>
            <span className="repo on">demo</span>
          </div>
          <a className="ghost" href={location.pathname}>Leave the demo</a>
        </header>
        <WorkspacesHost spaces={DEMO_SPACES}>
          <FocusHost spaces={DEMO_SPACES} me={DEMO_LOGIN}>
            <Shell me={DEMO_LOGIN} />
          </FocusHost>
        </WorkspacesHost>
      </div>
    )
  }

  if (auth.kind === 'loading') return <main className="app" aria-busy="true" />

  if (auth.kind === 'signedOut') {
    // Somebody whose sign-in just ended came to work, not to read about the app: straight to pairing.
    if (!signingIn && !auth.notice) return <Landing />
    return (
      <Pair
        relay={RELAY_URL}
        onSignedIn={(c, b) => { void signedIn(c, b) }}
        notice={auth.notice}
        onBack={() => { clearHash(true); setAuth({ kind: 'signedOut', notice: null }) }}
      />
    )
  }

  return (
    <div className="app">
      <header className="chrome">
        <div className="brand">
          <Wordmark />
        </div>
        <button className="ghost" onClick={() => { void signOut() }} title={`Signed in as ${auth.login}`}>
          {auth.avatarUrl && <img src={auth.avatarUrl} alt="" width={22} height={22} className="avatar" />}
          Sign out
        </button>
      </header>
      <WorkspacesHost spaces={spaces}>
        <FocusHost spaces={spaces} me={auth.login}>
          {spaces.length > 0
            ? <Shell me={auth.login} onAdd={askForRepo} />
            : <Empty onAdd={addRepo} />}
        </FocusHost>
      </WorkspacesHost>
    </div>
  )
}

/** The app's icon and its name, wherever the app names itself. */
function Wordmark() {
  return (
    <span className="wordmark-lockup">
      <YantraMark size={20} />
      <span className="wordmark">Yantra</span>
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
