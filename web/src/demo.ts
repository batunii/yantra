import type { PageSource } from './workspace/workspace'
import { addDays, localDay } from './format/rowMeta'
import { logPath, sessionLine } from './focus/log'

/**
 * A workspace made of nothing, for looking at the client without a token.
 *
 * Deliberately synthetic rather than a copy of anyone's real pages: it is checked into a public
 * repository. The shapes are the ones that matter — an indented subtask, every trailing token, a
 * task whose child page has a body, prose and a heading between list items, a smart list that is
 * computed from the rows around it.
 *
 * Dates are written relative to the day the demo is opened, so it always shows each kind a row can
 * say: overdue, due today (and at a time today), tomorrow, a later day, a deadline. It is a shared
 * workspace read as `batunii` (see App.tsx), so "You" and "@sai" both appear.
 */

const today = localDay(new Date())
const day = (n: number) => addDays(today, n)
/** A moment today at `h`:00 local, as the instant the file stores. */
const todayAt = (h: number) => {
  const d = new Date(); d.setHours(h, 0, 0, 0)
  return d.toISOString().replace(/\.\d{3}Z$/, 'Z')
}

const page = (front: string, body = '') => `---\n${front}\n---\n${body}`

const files: Record<string, string> = {
  '.yantra/manifest.json': '{"name":"Demo","createdAt":1787674492642}',
  // Chosen colours for two tags; the rest wear the palette's seed for their name, as on the phone.
  '.yantra/meta/labels.json': JSON.stringify([
    { id: ':label:reading', name: 'reading', color: 0xFF8075BA },
    { id: ':label:release', name: 'release', color: 0xFF00948E },
  ]),

  'pages/inbox.md': page(
    'id: inbox\ntype: list\ntitle: Inbox\nsystem_key: inbox\nmodified_at: 2026-09-06T09:00:00Z',
    [
      `- [ ] Read the format notes ^p-format due:${day(9)} #reading`,
      `- [ ] Renew the domain before it lapses ^p-old due:${day(-3)} !high @batunii`,
      `- [~] Draft the release checklist ^p-release due:${day(0)} !high @batunii #release`,
      `- [ ] Review the pairing copy ^p-copy due:${todayAt(17)} !medium @sai`,
      '- [x] Register the GitHub App ^p-ghapp done:2026-09-05',
      '',
    ].join('\n'),
  ),

  'pages/work.md': page(
    'id: work\ntype: list\ntitle: September Tasks\ncolor: Teal\nmodified_at: 2026-09-06T09:00:00Z',
    [
      '# This week',
      '',
      'Everything below is one file. The order of these lines *is* the list.',
      '',
      `- [ ] Ship the beta ^p-beta due:${day(1)} deadline:${day(4)} !high #release #android #ios #web`,
      `» - [ ] Write the privacy policy ^p-privacy due:${day(-1)} @sai #legal`,
      `- [ ] Send the testers a note about what changed since the last build went out to everybody ^p-note due:${day(0)} #release`,
      '» - [x] Regenerate the signing key ^p-key done:2026-09-06',
      '- [ ] Buy #2 pencils ^p-pencils',
      '',
      'That last one keeps its hash: trailing tokens are scanned right to left, so the scan stops',
      'at "pencils" and never reaches it.',
      '',
    ].join('\n'),
  ),

  // The calendar's: appointments, two that clash, a sitting for a task (it draws with the task's
  // title), a coloured one, an all-day span and a moment. Relative to today, like the rest.
  'pages/plans.md': page(
    'id: plans\ntype: list\ntitle: Plans\ncolor: Violet\nmodified_at: 2026-09-06T09:00:00Z',
    [
      `@ ${day(0)}T09:30/PT30M Standup ^d-standup rrule:FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR`,
      `@ ${day(0)}T11:00/PT1H30M Design review ^d-review loc:Room%204`,
      `@ ${day(0)}T12:00/PT1H Lunch with Sai ^d-lunch col:teal`,
      `@ ${day(0)}T14:00/PT1H30M ^d-sit1 for:p-release`,
      `@ ${day(1)}T10:00/PT2H ^d-sit2 for:p-beta`,
      `@ ${day(1)}T15:00/PT45M Dentist ^d-dentist`,
      `@ ${day(2)}/${day(4)} Offsite ^d-offsite`,
      `@ ${day(-1)} Sai's birthday ^d-bday`,
      `@ ${day(3)}T08:00 Book the train ^d-train`,
      `- [ ] Pack for the offsite ^p-pack due:${day(1)}`,
      '',
    ].join('\n'),
  ),

  'pages/today.md': page(
    'id: today\ntype: smart_list\ntitle: Today\nsystem_key: today\nmodified_at: 2026-09-06T09:00:00Z',
  ),

  'pages/p-format.md': page(
    'id: p-format\ntype: task\nparent: inbox\nmodified_at: 2026-09-06T09:00:00Z',
    [
      '# Why the codec came first',
      '',
      'Both clients write the same files. A browser that emits slightly different Markdown does not',
      'produce a bug you notice — it produces a diff on every file and a conflict on anything two',
      'devices touched.',
      '',
      '- [ ] Port the page codec ^p-port',
      '- [x] Round-trip real pages ^p-real done:2026-09-06',
      '',
    ].join('\n'),
  ),

  'pages/p-release.md': page(
    'id: p-release\ntype: task\nparent: inbox\nmodified_at: 2026-09-06T09:00:00Z',
    '- [ ] Closed testing, 12 people, 14 days ^p-testing\n',
  ),
  // The real Today rule, copied out of a live workspace: open tasks due or deadlined by end of
  // today. Its contents are computed, which is why the page file itself has no blocks.
  '.yantra/meta/smartlists/today.json': "{\"nodeId\": \"today\", \"filterJson\": \"{\\\"kind\\\": \\\"all\\\", \\\"filters\\\": [{\\\"kind\\\": \\\"type\\\", \\\"value\\\": \\\"task\\\"}, {\\\"kind\\\": \\\"done\\\", \\\"value\\\": false}, {\\\"kind\\\": \\\"any\\\", \\\"filters\\\": [{\\\"kind\\\": \\\"prop\\\", \\\"defId\\\": \\\"builtin-due\\\", \\\"op\\\": \\\"lte\\\", \\\"dateRel\\\": \\\"today_end\\\"}, {\\\"kind\\\": \\\"prop\\\", \\\"defId\\\": \\\"builtin-deadline\\\", \\\"op\\\": \\\"lte\\\", \\\"dateRel\\\": \\\"today_end\\\"}]}]}\", \"sortJson\": \"[{\\\"by\\\": \\\"prop_date\\\", \\\"defId\\\": \\\"builtin-due\\\"}]\", \"homeParentId\": \"inbox\"}",

  'pages/p-beta.md': page(
    'id: p-beta\ntype: task\nparent: work\nmodified_at: 2026-09-06T09:00:00Z',
    'A task opened as a page holds anything — notes, headings, other tasks.\n',
  ),
}

for (const id of ['p-ghapp', 'p-privacy', 'p-key', 'p-pencils', 'p-port', 'p-real', 'p-testing', 'p-old', 'p-copy', 'p-note', 'p-pack']) {
  files[`pages/${id}.md`] = page(`id: ${id}\ntype: task\nmodified_at: 2026-09-06T09:00:00Z`)
}

// A focus history for Stats: a few weeks of invented sessions on the tasks above, all closed (an
// open one would read as a clock running on another device). Mostly yours; some by @sai, so the
// People cut appears. Placed relative to now, in the month files the phone would put them in.
{
  const HOUR = 3600_000, DAY = 24 * HOUR
  const t0 = Date.now()
  const sessions: Array<[string, number, number, string, string | null]> = [
    // [task, started (ms before now), seconds, outcome, by]
    ['p-release', 3 * HOUR, 50 * 60, 'ran_out', 'batunii'],
    ['p-release', 1.5 * HOUR, 25 * 60, 'ran_out', 'batunii'],
    ['p-beta', 1 * DAY + 2 * HOUR, 90 * 60, 'stopped', 'batunii'],
    ['p-format', 1 * DAY + 5 * HOUR, 40 * 60, 'interrupted', 'batunii'],
    ['p-copy', 2 * DAY + 3 * HOUR, 35 * 60, 'stopped', 'sai'],
    ['p-beta', 3 * DAY + 4 * HOUR, 2 * 3600 + 10 * 60, 'stopped', 'batunii'],
    ['p-privacy', 3 * DAY + 6 * HOUR, 45 * 60, 'ran_out', 'sai'],
    ['p-note', 4 * DAY + 2 * HOUR, 20 * 60, 'stopped', 'batunii'],
    ['p-pencils', 5 * DAY + 1 * HOUR, 25 * 60, 'ran_out', 'batunii'],
    ['p-release', 5 * DAY + 3 * HOUR, 30, 'discarded', 'batunii'],
    ['p-format', 9 * DAY + 2 * HOUR, 75 * 60, 'stopped', 'batunii'],
    ['p-ghapp', 12 * DAY + 4 * HOUR, 55 * 60, 'stopped', 'batunii'],
    ['p-pack', 20 * DAY + 3 * HOUR, 30 * 60, 'ran_out', null],
  ]
  sessions.forEach(([nodeId, before, secs, outcome, by], i) => {
    const startedMs = Math.round(t0 - before)
    const line = sessionLine({
      id: `demo-session-${i}`, nodeId, startedMs, endedMs: startedMs + secs * 1000,
      plannedSecs: outcome === 'ran_out' ? secs : 0, actualSecs: secs, outcome, by,
    })
    const path = logPath(startedMs)
    files[path] = (files[path] ?? '') + line + '\n'
  })
}

export const demoSource: PageSource = {
  list: async () => Object.keys(files).map((path) => ({ path, sha: path })),
  read: async (path) => files[path]!,
}

/** Writes are accepted and discarded — the point is to show the interaction, not to keep it. */
export const demoWrite = async () => ({ sha: 'demo' })
