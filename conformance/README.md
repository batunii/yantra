# Conformance fixtures

The contract between the Android app and the iOS app, as files.

Everything a workspace repository holds is written by one platform and read by the other, so the
two implementations have to agree on **bytes**, not just meaning. These golden files pin that:
each is an input and the exact output **Android's `main` after 0.7.5 (`1d7090c`)** produces for it. Android does
not change for iOS; nothing here is written by a modified Android.

| Folder | What it pins | Written by | Checked by |
| --- | --- | --- | --- |
| `rank/` | `Rank.between` vectors, and a built chain | an earlier Kotlin writer (unchanged at 17d0beb) | iOS |
| `rank/positions.json` | ranks by position (`Rank.at`), long chains of appends, and pairs of long ranks | `tools/oracle.sh` | iOS |
| `focus/` | the session clock table | an earlier Kotlin writer (unchanged at 17d0beb) | iOS |
| `focus/lock.json` | the log's one-line-per-id rule (earliest end wins) and the cross-device timer lock | by hand | Android (`FocusLockTest`), web (`focus/log.test.ts`), iOS |
| `focus/lock-random.json` | 300 random logs: which session locks this device, its minutes, and the line "Stop it here" appends | `tools/oracle.sh` | iOS |
| `capture/` | the quick-capture grammar | an earlier Kotlin writer (unchanged at 17d0beb) | iOS |
| `capture/typed-random.json` | 500 random lines as a view's capture bar reads them: no list names | `tools/oracle.sh` | iOS |
| `labels/palette.json` | the nine label colours, their order in the picker, what a name seeds to, and what a new label is given beside 150 random sets of labels (`tools/Rules.kt`) | `tools/oracle.sh` | iOS |
| `labels/list-icon.json` | list icons | an earlier Kotlin writer (unchanged at 17d0beb) | iOS |
| `pages/lines.json` | lines through `decodeBlock`: kind, rebuilt line, raw passthrough | `tools/oracle.sh` | iOS |
| `pages/roundtrip/` | 26 whole pages, `in/` and what `encode(decode(in))` makes of them in `out/` | `tools/oracle.sh` | iOS |
| `meta/json.json` | manifest, labels, properties, seeded smart lists, the older filter shapes, JVM doubles | `tools/oracle.sh` | iOS |
| `pages/status.json` | what starting, stopping, finishing and reopening do to a task line, `on:` included | `tools/oracle.sh` | iOS |
| `pages/markers.json` | what a marker typed at the start of a line makes of it (`BlockMarkdown`) | `tools/oracle.sh` | iOS |
| `pages/runs.json` | 600 random drags: a line and what is under it, the drop among shown lines, the indents after | `tools/oracle.sh` | iOS |
| `pages/inline.json` | 1,500 random strings of inline markdown: runs, the plain reading, toggling each mark | `tools/oracle.sh` | iOS |
| `pages/selection.json` | 600 selections over lines: Copy, Delete, highlight, underline, and a multi-select's clipboard | `tools/oracle.sh` | iOS |
| `pages/embeds.json` | which texts are exactly one picture embed (`ImageEmbed`) | `tools/oracle.sh` | iOS |
| `pages/merge.json` | three-way page merges, and focus-log unions | `tools/oracle.sh` | iOS |
| `pages/merge-random.json` | 200 random three-way page merges: moves, edits, drops and additions on both sides | `tools/oracle.sh` | iOS |
| `meta/filters.json` | the newer rule kinds, unknown kinds, and what each rule stamps on a new task | `tools/oracle.sh` | iOS |
| `meta/filters-random.json` | 400 random rules, hand-broken ones among them (`tools/make-filters.py`) | `tools/oracle.sh` | iOS |
| `meta/rules-random.json` | the smart-list builder: what opening and saving each of those 400 rules writes, its chips, its words and the line over its list; and 1200 typed rules, with what each becomes or why it cannot be read (`tools/Rules.kt`) | `tools/oracle.sh` | iOS |
| `meta/absent-random.json` | 300 random rules naming workspaces: which are not here, and what the view says about it | `tools/oracle.sh` | iOS |
| `meta/views-random.json` | 900 random saved views over random workspaces, in each of the three task orders by turns: the tasks each shows, in order, and its done half (`tools/Views.kt`; `tools/run-views.py` runs `FilterCompiler`'s SQL on the tables in `app/schemas`) | `tools/oracle.sh` | iOS |
| `meta/rowmeta.json` | 1500 random tasks, each read in a random view: the line under its title, part for part (`tools/Rows.kt`; `oracle.sh rowmeta OUT N` for a bigger run) | `tools/oracle.sh` | iOS |
| `capture/label-draft.json` | 1500 random `#` drafts in a row: the word under the caret, what a space or Enter makes of it, the text without it, the tags offered | `tools/oracle.sh` | iOS |
| `calendar/week-random.json` | 300 random weeks: the lines on the week Home and on Someday and the shelves of the calendar's rail, in the phone's task order, and what the strip and headings say (`tools/Week.kt`) | `tools/oracle.sh` | iOS |
| `calendar/today-widget.json` | The Today widget: its sections, and the day's events among its tasks, some begun the evening before, 300 random days | `tools/oracle.sh` | iOS |
| `calendar/timeline-random.json` | the day's hours: 600 random drags of a block (where it is held, where it lands, the page's lines after), 120 sittings put down for a task, 200 days split into the strip and the blocks, and 200 trays with their shelves, chips and words for another day on screen (`tools/Timeline.kt`; `oracle.sh timeline OUT N` for a bigger run) | `tools/oracle.sh` | iOS |
| `search/random.json` | 1800 queries over 150 random sets of rows, tags and archive files: what is found, in order, with the marked letters and the snippet (`tools/Search.kt`) | `tools/oracle.sh` | iOS |
| `stats/random.json` | 100 random focus logs over up to three workspaces: the Focus page's sums, breakdowns and words (`tools/Stats.kt`) | `tools/oracle.sh` | iOS |
| `stats/ambient-random.json` | 400 random clocks: the number, caption and arc on the always-on focus view | `tools/oracle.sh` | iOS |
| `notify/random.json` | 200 random sets of pages: every alarm Android keeps, and what each notification still ahead would say, the next seven morning notes among them (`tools/Notify.kt`) | `tools/oracle.sh` | iOS |
| `focus/log.json` | the focus line with fields 9 (`by`) and 10 (device) | `tools/oracle.sh` | iOS |
| `focus/merge-random.json` | 200 random pairs of focus logs, hand-broken lines among them: the merged bytes, and the sessions read | `tools/oracle.sh` | iOS |
| `labels/words.json` | what a typed label name becomes, and its key | `tools/oracle.sh` | iOS |
| `labels/registry.json` | 200 random typed names and 200 random `labels.json` files with duplicates, and what opening makes of them | `tools/oracle.sh` | iOS |
| `ink/android/` | strokes the real androidx.ink wrote, beside the points it reads back | `scripts/ink-interop.sh` | iOS |
| `ink/ios/` | strokes the iOS encoder wrote, what Android read from them, and its re-encoding | `scripts/ink-interop.sh` | both |

**Everything `tools/oracle.sh` owns** is written by Android's own Kotlin, compiled straight out of
`app/`. No Android SDK and no emulator:

    bash conformance/tools/oracle.sh fixtures

Where a rule sits inside a file that needs Android or Room (starting and finishing a task, the focus
line, a label's word), the script cuts that declaration out of the real source when it runs; nothing
is retyped, and a renamed or reshaped declaration fails the run.

It needs a JDK 17 and a Kotlin 2.2.21 compiler with kotlinx.serialization 1.8.1, or the same jars in
the Gradle cache. On a machine with neither, these are what was used, unpacked under `~/.local`
(checksums checked against the ones published beside each download):

| What | From | Checksum |
| --- | --- | --- |
| Temurin JDK 17.0.21.1+2 | `github.com/adoptium/temurin17-binaries`, release `jdk-17.0.21.1+2` | SHA-256, via `api.adoptium.net` |
| `kotlin-compiler-2.2.21.zip` | `github.com/JetBrains/kotlin`, release `v2.2.21` | SHA-256, `.zip.sha256` |
| `kotlinx-serialization-{core,json}-jvm` 1.8.1 | `repo1.maven.org/maven2/org/jetbrains/kotlinx` | SHA-1, `.jar.sha1` |

`tools/oracle.sh views out.json 1200 100` writes a bigger set of the same views;
`YANTRA_VIEWS=out.json swift test --filter SmartListViewsTests` checks iOS against it.

`tools/make-sources.py`, `tools/make-pages.py` and `tools/make-filters.py` hold the line, page and rule
inputs; the inputs for the other oracle fixtures are in `tools/Oracle.kt`. To check iOS against a real workspace clone (Swift
round trip, Kotlin round trip, and a diff of the two):

    conformance/tools/roundtrip.sh ~/clones/yantra-tasks

**Ink** needs the native androidx.ink library, so it is made on a device or emulator by the
test-only `InkInteropFixturesTest`:

    scripts/ink-interop.sh        # one device on adb, JAVA_HOME at JDK 17+

**iOS** reads all of it in `ios/YantraCore/Tests/YantraCoreTests/` (`ConformanceTests`,
`InkBlobTests`, the format tests):

    cd ios/YantraCore && swift test

A fixture changes only by deciding to change it. If iOS fails here, the two apps would disagree
in a shared repository, and that is the bug — not the test.
