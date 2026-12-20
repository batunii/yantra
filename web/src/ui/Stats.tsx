import { useMemo, useState } from 'react'
import type { MetaPart } from '../format/rowMeta'
import { sessionClock } from '../focus/log'
import { progressOf, readingSecs } from '../focus/store'
import {
  CUTS, CUT_LABEL, SPANS, SPAN_LABEL, breakdownOf, buildStats, figure, figureSpoken, heroLines, inside, isEmpty,
  markSpoken, ofSeconds, plural, rowsOf, strataDayCounts,
} from '../focus/stats'
import type { Cut, GroupStat, Span, TaskFacts } from '../focus/stats'
import { FocusGlyph, useFocusHost, useNow } from './Focus'
import { Bhupura, reducedMotion } from './Bhupura'
import { MetaLine } from './TaskRow'

/** The laptop's Stats, opened from the sidebar as the calendar is. */
export const STATS_ROUTE = '@stats'

/**
 * Focus stats — the phone's `StatsScreen`, from the same focus log.
 *
 * One number leads: the time you gave in the period, with the focus mark beside it drawing the week
 * (a trikona per day you focused, today's sessions as rings). Under it, said as words: sessions and
 * tasks, the rhythm of the week, today. Then the same time cut by task, list, workspace — and by
 * person, once somebody else is in the log — eight rows at most, ranked by time given, each with a
 * bar of its share of the leader's time. A list, workspace or person opens into its own tasks.
 *
 * The period opens on the week, unless the week is empty and there is a history, when it opens on
 * the history rather than leading with an absence. Nothing is said before the log has been read.
 */
export function StatsView({ facts, metaFor }: {
  /** A task's facts in a workspace the laptop has open; null when it cannot say. */
  facts: (ws: string, nodeId: string) => TaskFacts | null
  /** A task's line as history (list and tags), when its workspace is the one on screen. */
  metaFor: (ws: string, nodeId: string) => MetaPart[] | null
}) {
  const host = useFocusHost()
  const here = host?.state.here ?? null
  const now = useNow(!!here)
  const sessions = host?.state.sessions
  const spaces = host?.spaces
  const me = host?.me
  // Rebuilt when the log is re-read, not every second the clock ticks.
  const today = new Date(now).toDateString()
  const stats = useMemo(() => buildStats({
    spaces: (spaces ?? []).map((sp) => ({ key: sp.key, name: sp.name || sp.key, sessions: sessions?.get(sp.key) ?? [] })),
    me,
    now: new Date(),
    // A workspace not on screen is not loaded: its tasks are named if this tab has named them.
    task: (ws, id) => facts(ws, id) ?? nameOnly(host?.nameOf(ws, id) ?? null),
  }), [sessions, spaces, me, facts, today]) // eslint-disable-line react-hooks/exhaustive-deps

  const [spanPick, setSpanPick] = useState<Span | null>(null)
  const [cutPick, setCutPick] = useState<Cut>('tasks')
  const [opened, setOpened] = useState<{ key: string; title: string } | null>(null)

  if (!host) return null
  // Nothing until the log has been read once: every sentence here is about your history.
  const loaded = (spaces ?? []).every((sp) => host.state.sessions.has(sp.key))
  if (!loaded) return <div className="stats" aria-busy="true"><StatsBar /></div>

  if (isEmpty(stats.all)) {
    return (
      <div className="stats">
        <StatsBar />
        <div className={reducedMotion() ? 'stats-empty' : 'stats-empty rises'}>
          <span role="img" aria-label="No focus yet"><FocusGlyph dayCounts={[]} progress={null} size={112} /></span>
          <h2>No focus yet</h2>
          <p>Start the clock on any task and the time gathers here.</p>
        </div>
      </div>
    )
  }

  const span: Span = spanPick ?? (isEmpty(stats.week) && !isEmpty(stats.all) ? 'all' : 'week')
  const cutsOffered = CUTS.filter((c) => c !== 'people' || stats.others)
  const cut: Cut = cutsOffered.includes(cutPick) ? cutPick : 'tasks'
  const b = breakdownOf(stats, span)
  const showing = opened ? inside(b, cut, opened.key) : rowsOf(b, cut)
  const top = Math.max(1, ...showing.map((r) => r.totalSecs))
  const isTask = cut === 'tasks' || opened !== null
  const hereTitle = here ? (here.title || host.nameOf(here.ws, here.nodeId) || 'Untitled task') : ''

  const play = (row: GroupStat) => {
    const ws = row.workspaceId ?? host.active
    if (!ws) return
    if (here && here.nodeId === row.key) { void host.store.finish(); return }
    // Something else has this tab's clock: that is a question, asked where the laptop asks it.
    if (here) { host.open({ kind: 'setup', ws, nodeId: row.key, title: row.title }); return }
    void host.store.start(ws, row.key, row.title, 0)
  }

  return (
    <div className="stats">
      <StatsBar />
      <WordTabs
        label="Period"
        options={SPANS.map((s) => SPAN_LABEL[s])}
        selected={SPANS.indexOf(span)}
        onSelect={(i) => { setSpanPick(SPANS[i]!); setOpened(null) }}
      />

      <section className="stats-hero">
        <div className="stats-hero-top">
          <p className="stats-figure" aria-label={figureSpoken(b.secs, span)} key={span}>
            {[...figure(b.secs)].map((c, i) => (/\d/.test(c) ? c : <span key={i} className="stats-unit">{c}</span>))}
          </p>
          <span
            className={here ? 'stats-mark live' : 'stats-mark'}
            role={here ? 'button' : 'img'}
            tabIndex={here ? 0 : undefined}
            aria-label={markSpoken(stats)}
            title={here ? 'Open the running session' : undefined}
            onClick={here ? () => host.open({ kind: 'live' }) : undefined}
          >
            <FocusGlyph dayCounts={strataDayCounts(stats)} progress={here ? progressOf(here, now) : null} size={128} />
          </span>
        </div>
        <div className="stats-words" key={'w' + span}>
          {heroLines(stats, span).map((line, i) => <p key={i} className={i === 0 ? 'first' : undefined}>{line}</p>)}
        </div>
        {here && (
          <button className="stats-live" onClick={() => host.open({ kind: 'live' })} title="Open the running session">
            <span className="stats-live-clock">{sessionClock(readingSecs(here, now))}</span>
            <span className="stats-live-title">{' · ' + hereTitle}</span>
          </button>
        )}
      </section>

      {!isEmpty(b) && (
        <>
          <WordTabs
            label="Cut"
            options={cutsOffered.map((c) => CUT_LABEL[c])}
            selected={cutsOffered.indexOf(cut)}
            onSelect={(i) => { setCutPick(cutsOffered[i]!); setOpened(null) }}
          />
          <section className="stats-breakdown" key={`${cut}-${span}-${opened?.key ?? ''}`}>
            {opened && (
              <button className="stats-back" onClick={() => setOpened(null)} aria-label={`Back to all ${CUT_LABEL[cut].toLowerCase()}`}>
                <svg width="18" height="18" viewBox="0 0 16 16" aria-hidden focusable="false">
                  <path d="M10 3.5 L5.5 8 L10 12.5" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
                </svg>
                <span>{opened.title}</span>
              </button>
            )}
            {showing.length === 0 ? (
              <p className="stats-nothing">{opened ? 'Nothing focused here in this period.' : 'Nothing to show here yet.'}</p>
            ) : showing.map((row) => {
              const meta = isTask ? metaFor(row.workspaceId ?? '', row.key) : null
              let note = plural(row.sessions, 'session')
              if (!isTask && row.where === null) note += ' · ' + plural(row.tasks, 'task')
              const running = here?.nodeId === row.key
              const openRow = () => {
                if (isTask) {
                  const ws = row.workspaceId ?? host.active
                  if (ws) host.open({ kind: 'setup', ws, nodeId: row.key, title: row.title })
                } else setOpened({ key: row.key, title: row.title })
              }
              return (
                <div key={row.key} className="stats-row">
                  <button className="stats-row-main" onClick={openRow} title={isTask ? 'Open focus' : 'Show its tasks'}>
                    {isTask && <span className="stats-glyph"><Bhupura state={row.done ? 'done' : row.inProgress ? 'in_progress' : 'open'} size={20} /></span>}
                    <span className="stats-row-body">
                      <span className="stats-row-head">
                        <span className={row.done && isTask ? 'stats-row-title struck' : 'stats-row-title'}>{row.title}</span>
                        <span className="stats-row-time">{ofSeconds(row.totalSecs)}</span>
                      </span>
                      <span className="stats-row-note">
                        <span className="stats-row-count">{note}{(meta ? meta.length > 0 : row.where !== null) ? ' · ' : ''}</span>
                        {meta ? <MetaLine parts={meta} /> : row.where !== null ? <span className="meta-list">{row.where}</span> : null}
                      </span>
                      <span className="stats-share" aria-hidden>
                        <span style={{ width: `${Math.max(2, Math.min(100, (100 * row.totalSecs) / top))}%` }} />
                      </span>
                    </span>
                  </button>
                  {isTask && (
                    <button
                      className={running ? 'stats-play on' : 'stats-play'}
                      onClick={() => play(row)}
                      aria-label={running ? `Stop the clock on ${row.title}` : `Start the clock on ${row.title}`}
                      title={running ? `Stop the clock on ${row.title}` : `Start the clock on ${row.title}`}
                    >
                      {running
                        ? <svg width="18" height="18" viewBox="0 0 28 28" aria-hidden focusable="false"><rect x="9" y="9" width="10" height="10" rx="1.2" fill="currentColor" /></svg>
                        : <svg width="18" height="18" viewBox="0 0 28 28" aria-hidden focusable="false"><path d="M9 6 L23 14 L9 22 Z" fill="currentColor" /></svg>}
                    </button>
                  )}
                </div>
              )
            })}
          </section>
        </>
      )}
    </div>
  )
}

/** The page's bar: its name, as on the phone ("Focus"). */
function StatsBar() {
  return <p className="stats-bar mono">Focus</p>
}

/** `WordTabs`: a row of words, the chosen one in full ink. */
function WordTabs({ label, options, selected, onSelect }: { label: string; options: string[]; selected: number; onSelect: (i: number) => void }) {
  return (
    <div className="word-tabs" role="tablist" aria-label={label}>
      {options.map((o, i) => (
        <button key={o} role="tab" aria-selected={i === selected} className={i === selected ? 'on' : ''} onClick={() => onSelect(i)}>{o}</button>
      ))}
    </div>
  )
}

function nameOnly(title: string | null): TaskFacts | null {
  return title ? { title, done: false, inProgress: false, list: null } : null
}
