/**
 * Just enough Markdown to publish `docs/PRIVACY.md` as a page of the site, at build time.
 *
 * Why not a library: the site's only runtime dependencies are React and a QR encoder, and the
 * policy's one job is to be readable by Play's reviewers and by anyone who follows the link. What
 * the policy uses is all this handles — headings, paragraphs, `-` lists, pipe tables, `**strong**`,
 * `*em*` / `_em_`, `` `code` ``, `[words](url)` and `<address>` — and a test holds it to that file.
 * Anything else comes out as escaped text, never as markup.
 */

export function escapeHtml(s: string): string {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;')
}

/** One line's inline marks, escaped first so nothing in the source can open a tag. */
export function inline(src: string): string {
  const codes: string[] = []
  let s = src.replace(/`([^`]+)`/g, (_, c: string) => `\u0000${codes.push(c) - 1}\u0000`)
  s = escapeHtml(s)
  s = s.replace(/&lt;([^\s&]+@[^\s&]+)&gt;/g, (_, a: string) => `<a href="mailto:${a}">${a}</a>`)
  s = s.replace(/&lt;(https:\/\/[^\s&]+)&gt;/g, (_, u: string) => `<a href="${u}">${u}</a>`)
  s = s.replace(/\[([^\]]+)\]\((https?:\/\/[^)\s]+|mailto:[^)\s]+)\)/g, (_, t: string, u: string) => `<a href="${u}">${t}</a>`)
  s = s.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
  s = s.replace(/(^|[^\w*])\*([^*\s][^*]*)\*(?!\w)/g, '$1<em>$2</em>')
  s = s.replace(/(^|[^\w])_([^_\s][^_]*)_(?!\w)/g, '$1<em>$2</em>')
  return s.replace(/\u0000(\d+)\u0000/g, (_, i: string) => `<code>${escapeHtml(codes[Number(i)] ?? '')}</code>`)
}

const cells = (row: string) => row.trim().replace(/^\|/, '').replace(/\|$/, '').split('|').map((c) => c.trim())

/** The document's blocks as HTML, and its first heading as the title. */
export function markdown(src: string): { title: string; html: string } {
  const lines = src.replace(/\r\n/g, '\n').split('\n')
  const at = (n: number) => lines[n] ?? ''
  const out: string[] = []
  let title = ''
  let i = 0
  while (i < lines.length) {
    const line = at(i)
    if (!line.trim()) { i++; continue }
    const h = /^(#{1,4})\s+(.*)$/.exec(line)
    if (h) {
      const level = (h[1] ?? '#').length
      const words = (h[2] ?? '').trim()
      if (level === 1 && !title) title = words
      out.push(`<h${level}>${inline(words)}</h${level}>`)
      i++
      continue
    }
    if (line.trimStart().startsWith('|') && /^\s*\|?\s*:?-{3,}/.test(at(i + 1))) {
      const head = cells(line)
      i += 2
      const rows: string[][] = []
      while (i < lines.length && at(i).trimStart().startsWith('|')) rows.push(cells(at(i++)))
      out.push(
        '<div class="table"><table><thead><tr>' + head.map((c) => `<th>${inline(c)}</th>`).join('') +
        '</tr></thead><tbody>' +
        rows.map((r) => '<tr>' + r.map((c) => `<td>${inline(c)}</td>`).join('') + '</tr>').join('') +
        '</tbody></table></div>',
      )
      continue
    }
    if (/^\s*[-*]\s+/.test(line)) {
      const items: string[] = []
      while (i < lines.length && at(i).trim()) {
        const m = /^\s*[-*]\s+(.*)$/.exec(at(i))
        if (m) items.push(m[1] ?? '')
        else if (items.length) items[items.length - 1] += ' ' + at(i).trim() // a wrapped item
        i++
      }
      out.push('<ul>' + items.map((t) => `<li>${inline(t)}</li>`).join('') + '</ul>')
      continue
    }
    const para: string[] = []
    while (i < lines.length && at(i).trim() && !/^(#{1,4}\s|\s*[-*]\s+|\s*\|)/.test(at(i))) para.push(at(i++).trim())
    out.push(`<p>${inline(para.join(' '))}</p>`)
  }
  return { title, html: out.join('\n') }
}
