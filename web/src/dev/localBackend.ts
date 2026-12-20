import type { Backend } from '../backend'

/**
 * Development only: a workspace read from a folder on this machine, through the dev server
 * (`YANTRA_DEV_WS=<folder> npx vite`, then open `?dev`). Writes go back into that folder, so a
 * real clone can be exercised and `git diff` shows exactly what the app wrote.
 *
 * `?dev&lag=150` delays every request by that many ms, a stand-in for GitHub's round trip when
 * timing a load. Never part of a production build: App.tsx only reaches this behind
 * `import.meta.env.DEV`, which the build replaces with `false`.
 */
export function localBackend(): Backend {
  const lag = Number(new URLSearchParams(location.search).get('lag') ?? 0)
  const wait = () => (lag > 0 ? new Promise((r) => setTimeout(r, lag)) : Promise.resolve())
  const get = async (url: string) => {
    await wait()
    const res = await fetch(url)
    if (!res.ok) throw new Error(`${url}: ${res.status}`)
    return res
  }
  return {
    label: 'local',
    readOnly: false,
    source: {
      list: async () => (await get('/__ws/list')).json(),
      read: async (path) => (await get('/__ws/read?path=' + encodeURIComponent(path))).text(),
      readBytes: async (path) => new Uint8Array(await (await get('/__ws/read?path=' + encodeURIComponent(path))).arrayBuffer()),
    },
    write: async ({ path, text }) => {
      await wait()
      const res = await fetch('/__ws/write?path=' + encodeURIComponent(path), { method: 'PUT', body: text })
      if (!res.ok) throw new Error(`write ${path}: ${res.status}`)
      return { sha: (await res.json()).sha as string }
    },
    remove: async ({ path }) => {
      await wait()
      const res = await fetch('/__ws/delete?path=' + encodeURIComponent(path), { method: 'DELETE' })
      if (!res.ok) throw new Error(`delete ${path}: ${res.status}`)
    },
  }
}
