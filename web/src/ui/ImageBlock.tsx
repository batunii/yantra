import { useEffect, useState, type CSSProperties } from 'react'
import type { Workspace } from '../workspace/workspace'

/**
 * A picture on a page: `![[image:<id>]]` is `pages/<id>.jpg` (or whatever extension the phone
 * saved) in the repository. Fetched only when a page that holds it is drawn, as a blob URL, and
 * kept by blob sha — a sha names its bytes forever, so the cache cannot go stale.
 */
const held = new Map<string, Promise<string>>()

export function ImageBlock({ ws, uri, indent }: { ws: Workspace; uri: string; indent: number }) {
  return <Picture ws={ws} uri={uri} style={{ marginLeft: 26 + indent * 22 }} />
}

/**
 * The picture itself, with its loading and failure states, placed wherever its caller says: a
 * standalone image block gives it the page's left margin, a picture list item draws it after the
 * item's marker.
 */
export function Picture({ ws, uri, style, className }: {
  ws: Workspace
  uri: string
  style?: CSSProperties
  className?: string
}) {
  const path = findPath(ws, uri)
  const sha = path ? ws.files?.get(path) : undefined
  const source = ws.source
  const [url, setUrl] = useState<{ sha: string; url?: string; failed?: boolean } | null>(null)

  useEffect(() => {
    if (!path || !sha || !source?.readBytes) return
    let live = true
    let p = held.get(sha)
    if (!p) {
      const read = source.readBytes.bind(source)
      p = read(path, sha).then((bytes) => URL.createObjectURL(new Blob([bytes as BlobPart], { type: mime(path) })))
      p.catch(() => held.delete(sha))
      held.set(sha, p)
    }
    p.then((u) => live && setUrl({ sha, url: u }), () => live && setUrl({ sha, failed: true }))
    return () => { live = false }
  }, [path, sha, source])

  const extra = className ? ' ' + className : ''
  if (!path || !sha || !source?.readBytes) return <p className={'placeholder mono' + extra} style={style}>image — file not found</p>
  if (!url || url.sha !== sha) return <div className={'image-block loading' + extra} style={style} aria-busy="true" />
  if (url.failed) return <p className={'placeholder mono' + extra} style={style}>image could not be read</p>
  return (
    <figure className={'image-block' + extra} style={style}>
      <img src={url.url} alt="" loading="lazy" decoding="async" />
    </figure>
  )
}

function findPath(ws: Workspace, uri: string): string | undefined {
  if (!ws.files) return undefined
  // A uri that is already a path, or an id the phone saved next to the pages.
  if (ws.files.has(uri)) return uri
  for (const ext of ['jpg', 'jpeg', 'png', 'webp', 'gif']) {
    const p = `pages/${uri}.${ext}`
    if (ws.files.has(p)) return p
  }
  return undefined
}

function mime(path: string): string {
  const ext = path.slice(path.lastIndexOf('.') + 1).toLowerCase()
  return ext === 'png' ? 'image/png' : ext === 'webp' ? 'image/webp' : ext === 'gif' ? 'image/gif' : 'image/jpeg'
}
