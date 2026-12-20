import { useState } from 'react'
import { CaptureField } from './CaptureField'
import type { CaptureOptions } from '../schedule/captureParse'

/**
 * The capture field, which is never allowed to be in the way.
 *
 * The app's rule is that writing something down must not cost a mode, so this is always open at the
 * bottom of a list rather than behind a button. It clears optimistically: the line is gone from the
 * field before the write returns, because the next thing you want to type should not wait on the
 * network — and a failed write puts the text back rather than losing it.
 */
export function Capture({ onAdd, busy, options, labelColours }: {
  onAdd: (text: string) => Promise<void>
  busy: boolean
  /** What the line is parsed against — the same as the write, so the tint promises nothing more. */
  options?: CaptureOptions
  labelColours?: Map<string, number>
}) {
  const [text, setText] = useState('')

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    const typed = text.trim()
    if (!typed || busy) return
    setText('')
    try {
      await onAdd(typed)
    } catch {
      setText(typed) // Handed back, not swallowed.
    }
  }

  return (
    <form className="capture" onSubmit={submit}>
      <CaptureField
        value={text}
        onChange={setText}
        placeholder="Add a task…   tomorrow 3pm  #label  !high  @who"
        label="Add a task"
        options={options}
        labelColours={labelColours}
      />
      <button type="submit" disabled={!text.trim() || busy} aria-label="Add">↵</button>
    </form>
  )
}
