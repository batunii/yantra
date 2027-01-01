/**
 * What this browser remembers that is not a secret: which workspaces to open and how the app looks.
 * Both arrive from the phone when pairing, and both can be changed here.
 *
 * localStorage, because none of it is sensitive and all of it is needed before first paint. The
 * credential is elsewhere (auth/credentials.ts).
 */

export const DEFAULT_BRANCH = 'yantra-tasks'

export interface WorkspaceRef {
  /** `owner/name`. */
  slug: string
  name?: string
  /** A label-palette name, as the phone stores it. */
  color?: string
  branch: string
}

const WS_KEY = 'yantra.workspaces'
const LEGACY_REPOS = 'yantra.repos'
const LOOK_KEY = 'yantra.appearance'

export function readWorkspaces(): WorkspaceRef[] {
  try {
    const raw = localStorage.getItem(WS_KEY)
    if (raw) return (JSON.parse(raw) as WorkspaceRef[]).filter((w) => typeof w.slug === 'string')
    const legacy = localStorage.getItem(LEGACY_REPOS)
    if (legacy) return (JSON.parse(legacy) as string[]).map((slug) => ({ slug, branch: DEFAULT_BRANCH }))
  } catch { /* unreadable: start empty */ }
  return []
}

export function writeWorkspaces(list: WorkspaceRef[]) {
  try {
    localStorage.setItem(WS_KEY, JSON.stringify(list))
    localStorage.removeItem(LEGACY_REPOS)
  } catch { /* private mode */ }
}

/** Adds what is new and updates names and colours of what is known; never drops a workspace. */
export function mergeWorkspaces(held: WorkspaceRef[], incoming: WorkspaceRef[]): WorkspaceRef[] {
  const out = [...held]
  for (const w of incoming) {
    const i = out.findIndex((h) => h.slug.toLowerCase() === w.slug.toLowerCase())
    if (i >= 0) out[i] = { ...out[i]!, ...w }
    else out.push(w)
  }
  return out
}

export interface Appearance {
  /** `SYSTEM`, `DARK`, `OLED` or `LIGHT` — Android's ThemeMode names. */
  theme?: string
  /** `COBALT`, `RANI`, `EMERALD` or `OCEAN` — Android's AccentColor names. */
  accent?: string
}

const THEMES = new Set(['SYSTEM', 'DARK', 'OLED', 'LIGHT'])
const ACCENTS = new Set(['COBALT', 'RANI', 'EMERALD', 'OCEAN'])

export function readAppearance(): Appearance {
  try { return JSON.parse(localStorage.getItem(LOOK_KEY) ?? '{}') as Appearance } catch { return {} }
}

export function writeAppearance(a: Appearance) {
  const clean: Appearance = {
    ...(a.theme && THEMES.has(a.theme) ? { theme: a.theme } : {}),
    ...(a.accent && ACCENTS.has(a.accent) ? { accent: a.accent } : {}),
  }
  try { localStorage.setItem(LOOK_KEY, JSON.stringify(clean)) } catch { /* private mode */ }
  applyAppearance(clean)
}

/** Sets the attributes theme.css reads. Unknown values are ignored rather than half-applied. */
export function applyAppearance(a: Appearance = readAppearance()) {
  const el = document.documentElement
  if (a.theme && THEMES.has(a.theme) && a.theme !== 'SYSTEM') el.dataset.theme = a.theme
  else delete el.dataset.theme
  if (a.accent && ACCENTS.has(a.accent)) el.dataset.accent = a.accent
  else delete el.dataset.accent
}

/** The label palette's display colours (LabelPalette.kt), for a workspace's dot. */
export const PALETTE: Record<string, { light: string; dark: string }> = {
  Moss: { light: '#5D8F52', dark: '#7CBB6E' },
  Teal: { light: '#00948E', dark: '#0AC0B9' },
  Blue: { light: '#3D88B8', dark: '#54B1EE' },
  Violet: { light: '#8075BA', dark: '#A799F1' },
  Plum: { light: '#A66799', dark: '#D889C7' },
  Olive: { light: '#5C640C', dark: '#C8D386' },
  Lagoon: { light: '#036B6D', dark: '#73DFE1' },
  Navy: { light: '#1E6294', dark: '#9CD1FF' },
  Orchid: { light: '#704B89', dark: '#DFB9FC' },
}
