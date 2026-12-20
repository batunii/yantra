import { createContext, Fragment, useContext } from 'react'
import type { ReactNode } from 'react'
import { spans } from '../format/markdown'
import type { Span } from '../format/markdown'
import { pieces } from '../format/links'
import type { LinkTarget } from '../workspace/linkTargets'

/**
 * What a `[[…|^id]]` on this screen points at, and what following one does. A context because the
 * answer belongs to the screen (the workspace that is open), while the question is asked deep
 * inside a row. The default resolves nothing and follows nothing: a link then reads as the label
 * stored in the file, which is what that label is for.
 */
export interface LinkWorld {
  name: (id: string) => string | null
  open?: (id: string) => void
  /**
   * What a `[[` being typed could point at (`linkTargets`), never the ids in [exclude]. Absent where
   * nothing is typed into, which keeps the picker off.
   */
  targets?: (query: string, exclude: string[]) => LinkTarget[]
}
export const Links = createContext<LinkWorld>({ name: () => null })

/**
 * A line of text as Android's `inlineAnnotated` draws it: links collapsed to their names (accent,
 * or muted and underlined when broken) and followable; emphasis applied with its markers taken
 * out; `==highlight==` and `<u>underline</u>` drawn beside the words.
 *
 * `emphasis={false}` for names — a task title or a page title is literal on the phone (it appears
 * in widgets and notifications that cannot style anything), so only its links collapse.
 */
export function Inline({ text, emphasis = true }: { text: string; emphasis?: boolean }) {
  const world = useContext(Links)
  return (
    <>
      {pieces(text, world.name).map((p, i) => {
        if (!('link' in p)) return <Fragment key={i}>{emphasis ? <Styled text={p.text} /> : p.text}</Fragment>
        const cls = p.resolved ? 'link' : 'link broken'
        if (!world.open || !p.resolved) return <span key={i} className={cls}>{p.text}</span>
        const open = world.open
        return (
          <a
            key={i}
            className={cls}
            href={'#' + p.link}
            onClick={(e) => { e.preventDefault(); e.stopPropagation(); open(p.link) }}
          >{p.text}</a>
        )
      })}
    </>
  )
}

function Styled({ text }: { text: string }) {
  return <>{spans(text).map((s, i) => <Piece key={i} span={s} />)}</>
}

function Piece({ span }: { span: Span }): ReactNode {
  if ('text' in span) return <Fragment>{span.text}</Fragment>
  const inner = span.children.map((c, i) => <Piece key={i} span={c} />)
  switch (span.kind) {
    case 'bold': return <strong>{inner}</strong>
    case 'italic': return <em>{inner}</em>
    case 'boldItalic': return <strong><em>{inner}</em></strong>
    case 'code': return <code className="code">{inner}</code>
    // The Today band: drawn by CSS behind the words, so it follows them across a wrap.
    case 'highlight': return <mark className="hl">{inner}</mark>
    // The finishing pen, moved under the words: drawn by the nearest `Penned` (see Penned.tsx).
    case 'underline': return <span className="pen-u" data-pen="underline">{inner}</span>
  }
}
