# iOS parity: what is left

**30 December 2026: the app has been launched and UI-tested on GitHub's iPhone simulator** (iOS 26.2). What that
proved, what it fixed and what still needs a phone: "What the simulator proved", below. The paragraph that follows
predates it.

**Updated 2026-12-25**, branch `ios/fable-fixes` (on `ios/parity-2026-12`, not pushed or merged; what it
changed is under "A review of storage, sync and the app model"). Android is at 0.7.5 (`4ead5d7`, 22 December); `ios/`
was last touched on 16 October (`cd404b4`). This covers the Android changes in between (48 commits
touching `app/`; some are dated late September and merged in December) and re-checks the September list.
The list was written by reading code; batches 1 to 5 (steps 1 to 7 under "Order of work") have since been
built and tested on Linux (`ios/YantraCore`), and on 24 December 2026 GitHub's Mac built them for the first
time (see "What the first Mac build found"): **the core tests pass there and the app compiles for the simulator;
it has still never been run or looked at.** The same day the screens over that core were written (R2 to R5,
rows, the Focus page, `#`, search, the week): **they compile, and not one has been run.** In the tables below,
"compiles, not run" means exactly that and is not "done". What to do first on a Mac: `docs/MAC_FIRST_HOUR.md`.

Android is the specification. Parity means the same wording, metrics, ordering rules and odd-case
behaviour. `CLAUDE.md` still says Android is frozen at `17d0beb`; it is not.

**Verify:** `core` = logic in `ios/YantraCore`, unit or conformance test, no simulator. `compile` =
SwiftUI or app code that CI can only compile. `eyes` = simulator plus a person or screenshots.
**Size:** S under half a day, M about a day, L more.

**Paths.** `a:` = `app/src/main/java/ie/shoonya/yantra/`, `C/` = `ios/YantraCore/Sources/YantraCore/`,
`S/` = `ios/Yantra/Sources/`.

**CI:** `.github/workflows/ios.yml` runs `swift test` and a simulator build; a manual run also runs the `sim` job,
which launches the app on an iPhone simulator, screenshots 16 screens and runs the UI tests (see "What the simulator
proved"). Its push filter does not list `ios/**` branches: this branch gets CI only through a pull request or a manual
run.

## Done already (details in `git log -- ios`)

Sync safety and Android-matching conflict rules (as of `4ead5d7` since F8), byte-exact page codec and workspace
files (same pin), ink in Android's format, multiple workspaces, grouped and pinned Home, assignees,
meeting headers, row salience, calendar paging and tap-to-place.

## Format and conformance: must be done first

Until these are in, using both apps on one repository can lose or change data. All are `core` unless marked.
**Done** rows are ticked with their commit; their columns still describe how things were before.

| # | What Android does now | Android | What iOS does | iOS files | Size | Verify |
|---|---|---|---|---|---|---|
| F1 done `9412195` | The fixtures have not followed: only `focus/lock.json` and `pair/vector.json` are new. Regenerate `pages/` and `meta/json.json` from current Kotlin, with cases for F2-F9 and F12. `oracle.sh` compiles four files; `Filter.kt` now imports `data.time` and uses `db.NodeType`, so by reading it no longer compiles as listed | `conformance/tools/oracle.sh`, `Oracle.kt` | Tests pass against stale fixtures; nothing reads `focus/lock.json` | `conformance/**`, `ConformanceTests.swift` | M | core |
| F2 done `ac82b54` | **`^id` ends the token scan** on task and event lines, so `test #hi ^id` keeps `#hi` in the title | `a:data/format/PageCodec.kt:240,338` | Scans on past the id: a title ending `#x`, `!x`, `@x` becomes metadata | `C/PageCodec.swift` `parseTask`, `parseEvent` (keep the unknown-token leniency after the id) | S | core |
| F3 done `e24738d` | `by:` and `on:` are fields, written **after** all other tokens; `on:` only while in progress. Ones stranded before `^id` are recovered | `PageCodec.kt:264,671-673` | Keeps them verbatim in `extras` and writes them **before** `^id`; a done line keeps `on:` | `C/PageCodec.swift`, `C/Workspace.swift` | M | core |
| F4 done `2b697ba` | Starting adds your `on:`; stopping removes only yours and the task stays `[~]` while others are on it; Done clears all. Not in Personal | `a:data/repo/Repos.kt:621,636`; `WorkspaceWriter.kt:622` | Flips the box only; never writes `on:` | `C/WorkspaceWriter.swift` `setInProgress`, `setDone` | S | core |
| F5 done `1a04b4f` (kept; not yet asked, see S1) | **Smart-list rule JSON** has new kinds (`in_list`, `title`, `has_subtasks`, `is_subtask`, `time_spent`), new fields (`prop.day`, `prop.me`, `in_workspace.slug`), a `newer` wrapper, and keeps what it cannot read | `a:data/filter/Filter.kt:93,171,342-441` | An unknown kind makes the view empty, and **saving it in the builder overwrites the rule** with defaults. Wrapped kinds match everything; new fields are dropped on save | `C/Filter.swift`, `C/SmartListRule.swift`, `S/SmartListBuilder.swift` `load` | M | core |
| F6 done `e52bf6d` | A rule with a label stores `applyOnCreate` `defId:"label"`, derived from the rule at add time | `Filter.kt:638-673` | Never writes it, ignores it on capture | `C/Filter.swift`, `S/AppModel.swift` `capture` | S | core |
| F7 done `366b359` | Focus log gains field 9 `by` and field 10 device; trailing tabs trimmed. **The earliest end per id wins**, in reads and merges | `a:data/workspace/WorkspaceReconciler.kt:291-316`, `FocusLog.kt`; `ConflictResolver.kt:265` | Writes 8 fields, so on a shared list its sessions count as everyone's; **last** line wins | `C/Focus.swift`, `C/ConflictResolver.swift` `mergeLog`, `Shared/AppGroup.swift` | M | core |
| F8 done `478d93b` | Page merge: the side that **reordered** leads; events keyed `event:<id>` | `a:data/sync/ConflictResolver.kt:139-217` | Newer side leads; events keyed by position: the two apps resolve one conflict differently | `C/ConflictResolver.swift` | S | core |
| F9 done `f78107e` | A typed time adds reminder offset 0 (`+r0`) | `Repos.kt:514` | No offset, so **no notification** for a task captured with a time | `C/CaptureParse.swift` `due()` | S | core |
| F10 done `e876906` | A picture line is `![[image:<uuid>]]`, file `pages/<uuid>.jpg` (not new; found now) | `a:data/workspace/WorkspaceStore.kt:591` | **Bug:** writes `![[image:<uuid>.jpg]]`; Android looks for `<uuid>.jpg.jpg` | `S/TaskPageView.swift` `addImage`, `C/Workspace.swift` (also read old lines) | S | core |
| F11 done `333be09` | A bullet or numbered line that is exactly one embed is a picture item. Bytes unchanged | `a:data/format/ImageEmbed.kt` | Shows the embed as text; delete and cross-workspace move miss the file | `C/PageCodec.swift`, `C/WorkspaceMove.swift`, `C/Workspace.swift` | S | core |
| F12 done `1721c17` | Labels: spaces become `-`, `[]` dropped, `#Bug` attaches as `bug`; recolour keeps position and spelling; duplicates merged on open | `WorkspaceWriter.kt:1007-1043`, `a:data/label/`, `Workspaces.kt:65` | Writes names as typed, moves a recoloured label to the end, no merge | `C/WorkspaceWriter.swift`, `C/CaptureParse.swift` | S | core |
| F13 done `984e60b` | Commits are authored `<login> <login@users.noreply.github.com>` | `a:data/sync/SyncEngine.kt:183-186` | Always `Yantra`, so Android's "added by" history fallback names nobody | `C/GitHub.swift` `signature` | S | core |
| F14 done `52b8753` | Ranks are positional (`Rank.at`), and `between` has no 128-character limit | `a:data/rank/Rank.kt:33,83` | **Likely crash:** `WorkspaceIndex.read` chains `Rank.after`; around 700 blocks on one page hits `preconditionFailure` | `C/Rank.swift`, `C/Workspace.swift` | S | core |

Also seen, not from these commits: `TaskPageView.convert` mints a new id even when the line is already a task,
which orphans its page (S, `core` once moved into the writer). Core done `5aeaa3d`; the app now calls it
(compiles, not run; see "Waiting for a Mac").

Fixtures written by Kotlin and read by no Swift test yet: `pair/vector.json` (W5).
F9's and F13's tests are written from reading the Kotlin (`Repos.kt:505-515`, `SyncEngine.kt:180-186`), and so
are F10's, not from running it. `meta/filters.json` is read for F5 and F6; what a rule matches (S1) is pinned by
`meta/views-random.json` since batch 5.

**How F10 reads lines iOS already wrote** (`![[image:<id>.jpg]]`): the id is first read as Android reads it
(`pages/<uri>.jpg`), and only if there is no such file is a trailing `.jpg` dropped, so the picture is still
found. The line is rewritten in Android's form the next time iOS writes that page for any reason; nothing is
rewritten just by opening it, and a line whose file is missing is left alone. Until then Android does not show
that picture. A one-time pass over every page would cure that sooner and was not done: it writes to pages
nobody touched.

## What the first Mac build found

GitHub's `macos-15` runner, Xcode 16.4, iOS 18.5 simulator SDK, the `iOS` workflow started by hand.

- [Run 51598526762](https://github.com/batunii/yantra/actions/runs/51598526762): both jobs stopped on one error,
  `Focus.swift:83`, "unable to type-check this expression in reasonable time" (the focus log line). Linux's Swift
  6.4.4 compiles it without complaint.
- Fixed in `204f73e` by naming the parts, with the same output. Two point lists in `ShapeTests.swift`, the slowest
  in the package to type-check, were split the same way before they could fail; no assertion changed.
- [Run 51599295545](https://github.com/batunii/yantra/actions/runs/51599295545), on `204f73e`: **green**. 620
  tests, 18 opt-in skipped, 0 failures on macOS; the app, widgets and share extension build for the simulator.
  No app file needed a change. The package resolved without `swift-crypto`.
- **Not covered by that run:** nothing was launched; the UI tests were not compiled or run (the workflow's `build`
  action leaves them out); no device build; no Xcode newer than 16.4 (`project.yml` names 26.0).
- Two warnings: `Shared/DeviceEvents.swift:23` (`authorized` deprecated in iOS 17) and
  `YantraCore/CaptureParse.swift:307` (a trailing closure that reads like the statement's body).
- The screen code that followed built green at each push:
  [`4a5e075`](https://github.com/batunii/yantra/actions/runs/51613997367) (one clock, notifications, `convert`),
  [`f861715`](https://github.com/batunii/yantra/actions/runs/51614959594) (rows, Focus page, `#`, markdown) and
  [`5ea3ecf`](https://github.com/batunii/yantra/actions/runs/51615544926) (search, week). Both jobs each time, with
  no compiler error and no new warning seen. Green means it compiles and the core tests pass, no more.

## What the simulator proved (29 and 30 December)

The app had never been launched and the UI tests had never been compiled. With no Mac, GitHub's runner is the
only one: the `sim` job in `.github/workflows/ios.yml`, **manual runs only** (`gh workflow run ios.yml --ref
ios/parity-2026-12`; other branches' push runs are unchanged). `macos-15`, Xcode 16.4 (iOS 18.5 SDK), an iPhone 16
simulator on **iOS 26.2**, ad-hoc signed as `project.yml` says. Two shards on two machines, about 35 minutes each.
Every launch is `-uitest-reset -uitest`: the made-up `UITestFixture` workspace, no real data. Shard `a` also launches
the app on 16 routes and screenshots each (`scripts/ios-sim-shots.sh`); both upload the xcresult, the test log, the
app's log stream and its `yantra-diagnostics.jsonl`.

| Run | Code | UI tests | What it showed |
|---|---|---|---|
| [52623847179](https://github.com/batunii/yantra/actions/runs/52623847179) | `3b5b380` | 78 passed, 6 failed | Launches on every route; the UI tests compile |
| [52631105468](https://github.com/batunii/yantra/actions/runs/52631105468) | review fixes merged | 102 passed, 10 failed | The merged screens compile; one macOS-only core failure |
| [52636399421](https://github.com/batunii/yantra/actions/runs/52636399421) | | (cancelled) | A shard lost to `brew install` |
| [52637623092](https://github.com/batunii/yantra/actions/runs/52637623092) | | 109 passed, 3 failed | |
| [52642720402](https://github.com/batunii/yantra/actions/runs/52642720402) | `4575037` | 109 passed, 3 failed | The widget's list fixed; Delete off the screen; `!High` lost once |
| [52647519721](https://github.com/batunii/yantra/actions/runs/52647519721) | `7f7b0c2` | **112 passed, 0 failed** | Every job green: core, app, both shards, 16 of 16 screens |

**Faults found and fixed in the app** (each had passed every Linux test):

- **A `#tag` finished by a space stayed in a row's title** when SwiftUI handed several keystrokes over as one
  change (XCUITest's typing; on a phone a QuickType suggestion or a swiped word arrives with its space).
  `CaptureParse.labelsClosedByInsertion` replays each character through `labelClosedBy`. Known difference: a pasted
  `#x ` now attaches `x`, where Android leaves pasted words alone.
- **Home's lists changed order from launch to launch**: every top-level page has `Rank.first`, and the index is a
  dictionary Swift seeds anew per process. Ties break on the id (`Node.byRank`), the order a fresh Android import
  inserts them in.
- **A list widget's "+" filed into the Inbox**: the quick-add sheet was built from the list id as it was before the
  link set it (`.sheet(isPresented:)` beside a separate `@State`). Now one `QuickAddRequest` with `.sheet(item:)`.
- **A calendar's row in Settings, "Which ones", ignored a tap in its middle** (a plain button over a `Spacer`).
- **On Apple's Foundation a link's id was cut at a `/`** (`pathComponents` decodes `%2F` first; GitHub's Mac failed
  `ExtensionLogicTests`). `YantraLink.id(of:)` reads it whole on both.

**Tests that were wrong about the screen, brought up to it** (each checked against Android or the recording):
`LabelsAndCaptureUITests` (on a row `!High` stayed a word then, as on Android until a3b64a4; the `#pets` label is still
asserted), `CalendarUITests` (Android's headings, "December 2026" and "Today · Tue 29 Dec"), `TimerUITests` (the clock
is read as VoiceOver hears it, "Remaining" with "24 minutes 47 seconds"), `ScreenFixUITests` (closed lines are buttons;
the smart-list switch tapped on the switch; the rename field cleared with delete keys; Delete scrolled into reach on
the type bar), `WidgetQuickAddUITests` (the link opened through the system as a widget's is; `app.open(url)`
relaunched the app and the link never arrived). CI grants calendar access to the app and the test runner
(`MeetingUITests` had timed out on the system alert).

*(Superseded: nothing leaves the field after 0.6 s any more, only when the line is saved. See "Android 0.7.6:
pictures and the line editor". The paragraph below is how it stood in those two runs.)*

**Fixed after the simulator found it: a key typed while a finished `#tag` was being taken out of a line was lost.**
The space that finishes `#pets` attached the label (a write to disk) and then set the field's text from the same
change handler. In run 52642720402, typing `Call the vet tomorrow #pets !High` and Return in one go left the field
showing "Call the vet tomorrow " (the test's screenshot): `!High` *and the Return* were gone, so the line was never
saved. The keys were queued below SwiftUI, where the handler cannot see them, and the text it set replaced them. That
means working the text out again from `draft` at the moment of writing would not have helped: inside the handler
`draft` is already the newest text SwiftUI knows. The fix is to stop setting the text while keys can still be
arriving. The label is still attached on the keystroke. The word waits in `ClosedLabelWords` (YantraCore,
`ClosedLabelWordsTests`) and leaves the text *as it is at that moment* when either (a) the line is saved (Return,
another line, the type bar, leaving the page), or (b) the field has been still for 0.6 s. A removal asked for before
the latest change is dropped (a count of edits), so it cannot land on keys typed after it. The visible difference
from Android: while you keep typing, the finished word stays in the field until you pause or press Return. Android
takes it out on the space. `LabelsAndCaptureUITests` types the whole line in one go again, as it did before
98e15c9's three-goes workaround, and adds two tests: two finished tags plus `!High` typed quickly in one go, and a
tag that leaves the field when typing stops. Two simulator runs on 16be65a, 52653371282 and 52657532944, each
passed 114 UI tests with 0 failures, including all three. Not yet tried on a phone.

**Proven on the simulator now:** the app starts and stays up on Home, a list, a smart view, a task page, the week,
search, the calendar, Focus, the Focus page, Settings, GitHub, Archive, the marks sheet, a drawing and a running clock;
and every UI test in 19 of the 21 files in `ios/UITests` (112 tests) passes on iOS 26.2. That covers the tick and its stay-in-place rule, capture
grammar and highlighting, `#` and `@` and `[[` suggestions, links, groups and pinning, the calendar's modes, rail,
placing and sittings, meetings read from the device calendar (asked first), focus start/pause/finish and the player,
the archive, labels and their colours, list icons, reminders, ink pages and zoom, the new sign-in and workspace
screens (refusals and confirmations, offline), the type bar, back swipes and row swipes, and `ImageImport`'s privacy
promises.

**Still needs a real iPhone** (or cannot be reached from a simulator):

- Hands: pinch, row swipes and scrolling feel, the Pencil. Synthetic gestures passed in September too, before a phone
  found three faults ("Found on a real phone" in `CLAUDE.md`).
- Sync against GitHub: `SyncLiveTests` and `TwoDeviceSyncTests` are skipped (a token and a human); the device flow's
  approval step; whether a refresh works with `client_id` alone.
- Notifications arriving and their actions (the running-clock screenshot shows the permission alert, unanswered);
  background sync (`BGTaskScheduler`); Live Activity; widgets on a home screen (only the quick-add link is tested);
  the share extension.
- A widget's link when the app is **not running** (the cold-launch path): untested, see the quick-add note above.
- Free signing on a device: no App Group, so widgets and the share sheet cannot see the workspace there.
- Real calendars and accounts, other keyboards (CJK composition, dictation), VoiceOver by ear, speed on old phones.
- A build with Xcode 26's SDK (`project.yml` names 26.0; the runner builds with 16.4).
- The checks in `docs/MAC_FIRST_HOUR.md` section 4 "First, on a copy": two devices, real data, and the Buddhist
  calendar setting.

## Waiting for a Mac

- **Try first (25 December fixes; app side never compiled).** Build, and if it fails look at the three files
  named under "A review of storage, sync and the app model". Then, on a throwaway copy:
  1. Start a clock on a task in a shared workspace, then one on a Personal task. The shared
     `.yantra/focus` log has a closing line for the first; Personal's has only the second.
  2. Move a task with notes and subtasks from Personal to a shared list and back, once with a sync running.
     One copy each time, notes intact.
  3. "Stop it here" for a clock running on Android: one closing line, one new session, no second alert.
  4. Write "call the bank" and "call at 6pm" under a day on the week: each line has that day after one write.
  5. Title a task "Meeting on:friday", tick it, sync, open on Android: "Meeting on: friday" in both.
  6. With VoiceOver on, stop the iPhone's clock from Android: "Stopped on another device" is spoken.

- **Screen code written without a screen: compiles, not run.** Nothing below has been launched, looked at or
  UI-tested; CI builds the app and runs no UI test. What to try, in order: `docs/MAC_FIRST_HOUR.md`.
  - **The `convert` bug**: `TaskPageView.convert(_:to:)` now calls `writer.convertBlock`.
  - **S3, `[[name]]` on a capture line** (`AppModel.capture`, `WorkspaceIndex.linkIds`): becomes a link when
    exactly one task has that title, as `linkIdsFor` does on Android. A view with no list to file into now shows
    no capture bar, as on Android.
  - **R2 and R3, one clock across devices**: `FocusTimer.start` asks `FocusLock.refusal` before every start
    (`SessionCommands.refusal` in `Shared/AppGroup.swift`); the root of the app shows "Running on …" with
    "Stop it here" / "Leave it running"; every 15 s and after a sync a clock closed elsewhere is put away with
    "Stopped on another device". A refused start from a widget is kept and asked about when the app is next
    opened (the widget itself can show nothing). Session lines written from the app are now filed for sync.
  - **R4 and R5, notifications**: `Notifications.swift` schedules `NotificationPlanner.upcoming`, planned again
    after every change and after a background sync, with Start focus / Open / Snooze 10 min / Done; Settings has
    a Notifications section in Android's words. The morning note's time is an inline picker, not Android's
    sheet; its expanded list of three lines is not shown (iOS shows the one-line body). A task ticked from a
    widget is not replanned until the app next runs.
  - **L1, rows** (`ListView.swift`, `MetaLine.swift`): the line under a title is `rowMetaParts`; the date left
    the title; titles take two lines; trailing tags give way to "+N" (`ViewThatFits`, not `tagsToDrop`).
    Widgets and notifications still say what they said.
  - **R6 and R7, the Focus page** (`StatsView.swift`): built from `FocusStats`, titled "Focus" as on Android.
    Its arc and the swap animation are not drawn; the running line is under the headline.
  - **S5 and S6, `#`** (`TaskPageView.swift`, `LinkSuggestions.swift`): tags typed in a task's row, and the
    strip over the capture bar. SwiftUI's field cannot say where its caret is before iOS 18, so it is read
    from each edit (`CaptureParse.caretAfter`): moving the caret without typing does not move the strip.
  - **P3, markdown at the start of a line** (`TaskPageView.swift`, `BlockRow.typed`). A line that changes
    kind gets a new field; the keyboard is asked back into it.
  - **H3 and H4, search** (`SearchView.swift`): reached from a field-shaped entry on Home. Match, order,
    snippets and the archive are the core's; matches are bold.
  - **H1 and H2, the week** (`WeekView.swift`): reached from "This week" on Home. **Home is still the arrival
    screen**, unlike Android: that waits until the week has been seen on a screen. Days, strip, Someday,
    writing on a day (with the suggestions the capture bar has), tick, open, swipe to start. Not written:
    dragging a task to another day, and the pager's finger-following swipe on the strip (a swipe steps a
    week).
  - **UI tests** were edited for the new row and stats wording (`ios/UITests`). CI does not compile or run
    them, so those edits are unchecked.
- **The calendar's gestures and pages (C1 to C3), not compiled.** UI tests: `ios/UITests/CalendarHoursUITests.swift`.
  By hand, on a phone, because a simulator's press is not a thumb's:
  - Scroll the day from the middle of a block, flick it, and hold a block: the first two scroll, the third lifts it.
    The hold never also opens the block when the finger comes up.
  - Hold near each end, and in the middle; then hold without moving, and pull the two rings. Try a 15-minute
    block, and one that starts at midnight.
  - Hold somebody else's meeting: nothing lifts. Take a call, or swipe to the app switcher, with a block held: it
    goes back, and the page's file has not changed.
  - Turn pages slowly, half way and back, fast several times over, and from the left edge (that one leaves the
    calendar). Each day opens at its own hour. Pinch, then turn a page.
  - Turn the month with the grid; the list under it stays on the chosen day.
  - VoiceOver on a block: the actions move it, and the new hours are spoken.

- **Batch 2 screen code, compiled, never run.** Try each by hand:
  - `ios/Yantra/Sources/SmartListBuilder.swift`, `save()` (F5): make a smart list on Android with a title or
    "has subtasks" rule and a chosen sort; open its rules on iOS, save without touching anything, and diff
    `.yantra/meta/smartlists/<id>.json`. Then change one thing and check the rest is still there.
  - `ios/Yantra/Sources/AppModel.swift`, `capture` (F6): in a view ruled on a label and "assigned to me", add a
    task from the bar. The line gets the label and your `@login`; what you type wins over the rule.
  - `ios/Shared/UITestFixture.swift` (F10): the fixture's picture line is now `![[image:<id>]]`; run the UI tests.
- F10 needs no change in `S/TaskPageView.swift`: `addImage` still passes `<uuid>.jpg` and the writer drops the
  `.jpg`; showing a picture already drops it before looking for the file. Check that a new picture and one
  added before this branch both show.
- **Batch 3 screen code, compiled, never run.** Try each by hand:
  - `ios/Shared/AppGroup.swift` (F7): new `import UIKit` and `deviceName`; `openWorkspaces()` now gives shared
    writers their `author`; `SessionCommands.start` and `end` go through `newSession` and `closingRow`. On a shared list, start and stop a session
    from the app, a widget and the Live Activity: each `.yantra/focus/<month>.log` line carries your login and
    the device name, and Android counts it as yours. In Personal there is no login.
  - `ios/Shared/Keychain.swift`, `engine()` (F13): passes the login to `GitHubTransport`. Sign in, add a task,
    sync, and look at the commit on GitHub: it is yours, and Android shows "added by" for it.
  - `ios/Yantra/Sources/TaskPageView.swift`, the `.bullet` and `.numbered` cases and the new `item` (F11): a
    bullet holding only a picture shows the picture; a tap shows the line to edit; deleting the line removes
    the file.
  - `ios/Yantra/Sources/AppModel.swift`, `capture` (F12): with a label `bug`, capture `x #Bug`. The line says
    `#bug` and no second label appears.
  - `ios/Yantra/Sources/Sheets.swift`, `LabelPicker` (F12): attach a new label typed with a space and `[]`, and
    one that exists in another capital. One label each, in the existing spelling.
  - `ios/Yantra/Sources/SmartListBuilder.swift`, creating a label (F12): create one with a space in its name;
    the rule picks it up.
  - F9 needs no app change (`Notifications.swift` already schedules offset 0, by reading): capture "x at 6pm"
    and check the notification arrives.
- **Batch 4, focus and player.** App code compiled and never run, then the wiring that is not written.
  - `ios/Yantra/Sources/AppModel.swift`, `rebuildRunning`, `FocusTimer.State.readingSecs`, and
    `ios/Yantra/Sources/Running.swift`, `NowPlayer` (R1). In a shared list the player shows only tasks
    that are yours or nobody's; a card for a sitting alone has no coloured ring; a session with a length
    counts down.
  - `ios/Shared/AppGroup.swift`, `SessionCommands.start` (R3): now marks the task. Start from the focus screen
    and from a widget: the line shows `[~]`, with your `on:` on a shared list.
  - `ios/Yantra/Sources/AppModel.swift`, `capture` (S3): in a smart list add `x #new ~other tomorrow 6pm`. The
    task lands in the view's list with the rule's labels and your login. A view with no home list shows no bar
    (`SmartListScreen.kt:370`).
- **Batch 4, the core of the task page.** The screens for these are still not written, except markdown as you
  type (above).
  - P5: wired with P4, through `moveRow(pageId:from:to:among:of:)`, which writes only when the page is still
    the one the row was picked up from.
  - P7: the Highlight and Underline chips are wired with P6. Without new code: a title holding `==x==` or
    `<u>x</u>` should read `x` in widgets, notifications and the player.
  - P9, for P8's screens: `copyTextRange`, `editTextRange` (`.delete`, `.highlight`, `.underline`), and for
    rows `copyLines`, `removeLines`, `completeTasks`, `moveLines`. Call each once per workspace with the ids
    that live there; join copies with a newline, skipping empty ones (`Repos.kt:320-334`). Do not offer Today
    or Inbox for delete. A move to another workspace is `WorkspaceMove.moveLines`, once per source.
- **Batch 5. App code compiled and never run.** The wiring it lacked is listed above.
  - `ios/Shared/AppGroup.swift`, `readIndex(_:)`, and `ios/Yantra/Sources/AppModel.swift`, `reindex` and
    `completedRows` (S1): the index now gets who you are (`Viewer(fallback: SyncSettings.login)`) and each
    workspace's `owner/name`. On Android make one view per new rule (in a list, title, has subtasks, is a
    subtask, time spent, due before or after a day, "assigned to me", in a workspace), sync, and open each on
    iOS: the same tasks in the same order, open and done. Check "assigned to me" signed in and signed out.
  - `ios/Yantra/Sources/StatsView.swift` (R6): counts your sessions only. On a shared list with another
    person's sessions, their time is not in it except under People.
- **Linux build support**, `1ee54ce`: checked on GitHub's Mac, it gets in nobody's way there.
- F2, F3, F4 and F14 need no app change. That is from reading `ios/Yantra/Sources`, `ios/Shared`,
  `ios/Widgets` and `ios/Share`; they compile, and none of it has been run.

## Decisions for the owners

Three places where iOS differs from Android on purpose. None has been changed since; each waits for an answer.
Android is the specification, so "match Android" is the default if the answer is only that they should agree.
`W` = `ios/YantraCore/Sources/YantraCore/WorkspaceWriter.swift`; `Kt` =
`app/src/main/java/ie/shoonya/yantra/data/workspace/WorkspaceWriter.kt`.

1. **A picture that is a list item, when the line goes.**
   - Kotlin: `Kt:389` takes a picture's file only for a picture line of its own (`ImageRef`); the same test at
     `Kt:547`, `:589`, `:718`, `WorkspaceStore.kt:403`, `:437` and `Workspaces.kt:246`. A bullet or numbered
     item's file stays.
   - Swift: `Block.picture` counts items too, so `removeBlock` and `dropFiles` delete the file once no
     line names it (`Workspace.swift` `deleteUnnamedPictures`). It also keeps a picture line's file while
     another line names it, where Android deletes it.
   - Keep: no unreachable pictures pile up in the repository; the two apps leave different files after the
     same action. Match Android: orphaned `.jpg` files stay in the repository until someone removes them.
2. **Sittings of deleted tasks.**
   - Kotlin: `Kt:362` `removeBlock` and `Kt:572` `removeLines` remove only the lines asked for; a sitting
     (`@ … for:<task>`) stays.
   - Swift: `removeBlock` (one line), `deletePage` (a page), `removeLines` (several), `editTextRange` (a text
     selection) and, since 25 December, `convertBlock` drop them.
     The single delete did this before this branch.
   - Keep: the calendar holds no block with nothing to name it; a delete on iOS also edits other pages, which
     then sync. Match Android: the lines stay, and Android raises no notification for them.
3. **Moving several lines where Android loses some.**
   - Kotlin: `Kt:509-515` `moveLines` strikes the lines after `appendLines` (`Kt:784-793`), which writes
     nothing when the destination has no page; and `pick` (`Kt:753-782`) can carry, inside a picked line's
     indented run, the line that owns the destination.
   - Swift: `moveLines` moves nothing when the destination cannot be opened; `pick` leaves a run that holds
     the destination where it is.
   - Keep: no line is lost; on such a move iOS does nothing where Android drops lines. Match Android: iOS
     loses the same lines. A fix on Android would settle it without that. Read from the code, not reproduced
     on a phone.

Two more, raised by a review. Both apps behave the same today, so neither was changed:

4. **"Done" on a notification for a task since moved to another time** finishes it (`ReminderReceiver.kt`,
   `ACTION_MARK_DONE`, checks nothing; iOS now only declines a task already finished).
5. **A markdown marker typed on a task that has notes** is eaten and the line stays a task
   (`NodePageViewModel.becomeBlock`: rename, then `convertBlock` declines). Keep, or leave the characters in.

Added by the 25 December review. In each, iOS was made safe and Android was not changed:

6. **`on:` and `by:` typed at the end of a title.** Android takes them for tokens and drops the word on the next
   write. iOS keeps a stranded `on:` unless the line is in progress and the word looks like a login, keeps a
   `by:` when the line already names another author after its id, and writes a typed one as `on: word` so
   Android keeps it too. One Kotlin status case differs, by name, in `ConformanceTests`. Still read as tokens by
   both: "Review by:friday" with no author, and an in-progress "… on:friday", when Android wrote them.
   Settling it on Android would let iOS drop the space.
7. **Ids with a path in them.** Android's `pageFile` and `inkFile` take any id, so a collaborator's line can
   make an Android phone remove or blank files outside the workspace. Worth fixing there.
8. **Moves.** Android reads the lines, copies, and picks them again without holding a lock between, and can
   strike a line it never copied. iOS holds both locks.
9. **Focus time after a move to another workspace** stops counting in both apps. Should the log lines follow?
10. **The device field** of a focus log: "iPhone" for every iPhone, so two cannot be told apart. Ask Apple for
    the entitlement (and publish the owner's device name), or use the hardware model?

## Found while doing batch 1

- Two tests in `ios/YantraCore/Tests/YantraCoreTests/CalendarTests.swift`
  (`testAllDayTaskSortsAfterEverythingTimed`, `testFinishedTasksSortLastRatherThanVanish`) fail on a machine
  whose zone is ahead of Dublin (seen: Paris, Kolkata), and the second crashes the rest of the run. An
  all-day task is turned into an instant in the machine's zone (`Workspace.swift` `Node.dueDate`) and bucketed
  in the zone the test passes. The app passes the machine's own, and Kotlin is built the same way
  (`data/time/Days.kt`, `ui/calendar/CalendarModel.kt`), so this is the tests, not the behaviour. Fixed
  25 December: the two tests bucket in the machine's zone, as the app does.
- `conformance/tools/oracle.sh` ignored a failed Kotlin compile and reused its output folder (fixed, `9412195`).

## Found while doing batch 2

Seen while porting; none of these is fixed unless it says so.

- **The new rule kinds are kept, not asked** (S1). Each matches everything, under `not` too, so an iOS view can
  show more than Android's. `in_workspace` is still matched by id only, never by `slug`; ids are per device,
  so a view narrowed to a workspace on Android can be **empty** on iOS. Closed in batch 5, `2bbd546`.
- The iOS rules builder dropped `scopeRootId` and replaced the saved sort on every edit. Fixed, `1a04b4f`.
- A rule names a label as `<workspace id>:label:<name>`. Workspace ids differ between devices (Personal's is
  empty on both), so a rule naming a shared workspace's label, made on another device, attaches nothing on
  capture. Android does the same, by reading `data/label/`.
- "Assigned to me" with no login: Android writes a bare `@`, which reads back as part of the title. iOS writes
  nothing. The one place capture deliberately differs.
- `~list` typed in a smart list's capture bar: iOS filed the task there and skipped the rule; Android's
  `captureIntoSmartList` (`data/repo/Repos.kt`) applies the rule and has no move. Fixed in batch 4, `69fbe7a`.
- iOS reads smart list definitions from the local workspace only (`WorkspaceRegistry.swift`).
- `WorkspaceWriter.removeBlock` left a removed picture's file in `pages/`; Android deletes it. Fixed in batch
  3, `333be09`.
- Kotlin itself (both kept as they are on iOS): saving a rule that holds `NaN` or `Infinity` throws, and a
  whole number too large for 64 bits wraps silently instead of being refused.

## Found while doing batch 3

Seen while porting; none of these is fixed unless it says so. Those about Android are by reading, and Android
was not changed.

- **Android keeps the file of a picture that is a list item** when the line is deleted or the list moves to
  another workspace: only a picture line of its own is handled (`WorkspaceWriter.kt:389`,
  `WorkspaceStore.kt:403,437`, `Workspaces.kt:246`). iOS takes it in both cases. iOS also keeps a file that
  another line still names, where Android deletes it. See "Decisions for the owners".
- A new label is registered in the task's workspace on iOS; Android registers it in Personal (`Repos.kt`
  `getOrCreate`). Android recolours a label in every workspace that has it; iOS only in the task's.
- With several workspaces, iOS's index keeps one label per exact name, the local one first; Android's prefers
  one with a chosen colour.
- The final-sigma rule when lowercasing a Greek label: iOS follows Unicode. A desktop JVM differs when a digit
  follows the sigma (115 of 20,000 random names). What an Android phone does was not checked.
- Swift's `==` takes composed and decomposed accents as equal. The page merge now compares the bytes too;
  other comparisons on iOS were not looked at.
- A cross-workspace move on iOS does not copy event pages; Android's `subtreeFiles` does. (Fixed since: "Moves and writes that lose nothing".)
- The focus log's month came from `Calendar.current`, so a phone set to a non-Gregorian calendar would name
  the file differently. Fixed, with every `LocalDate` (see "Faults a review of this code found").
- The device field is `UIDevice.current.name`, which is just "iPhone" without the entitlement for the owner's
  name, so two iPhones are not told apart.
- iOS Stats still counted everyone's sessions (R6). Fixed in batch 5, `c274eb8`.

Checked against Kotlin with random input, same seed both sides, with no difference left: 50,000 focus log
merges, 30,000 page merges, 20,000 label registry merges (the fixtures keep 200 of each).

## Found while doing batch 4

Steps 4 and 5 of "Order of work". None of these is fixed unless it says so; those about Android are by
reading, and Android was not changed.

- iOS marked a task in progress only when started from the player; Android marks it on any start
  (`App.kt:836-845`). Fixed, `37f3c78`.
- The player ordered iOS's started tasks by a stamp they all shared. Fixed, `84fa67c`.
- Link reading in the core went through `NSString`, which on Linux moved a range off a combining mark and left
  a bracket behind, and `Links.draft` was placed wrong after an emoji. Fixed, `5345102`.
- `LinkedText` drew a line's words around a link with their markers in. Fixed with P6.
- The focus screen writes time as `%d:%02d` of whole minutes (`FocusView.swift:83`), past an hour too.
- **Android loses lines on two moves of several** (`WorkspaceWriter.kt`): `appendLines` writes nothing when
  the destination has no page, and the lines are struck anyway; and a picked line carries an indented line
  that owns the destination into its own contents. iOS leaves those lines where they are. See "Decisions for
  the owners".
- Android keeps the sittings of a deleted task; iOS removes them, from a multi-select delete too, as its
  single delete already did. The owner's call whether that stays. See "Decisions for the owners".
- "Move to list" for one task on iOS (`moveTask`) writes the line again from its fields; Android keeps the
  bytes it read. The new `moveLines` keeps them.

Checked against Kotlin with random input, same seed both sides, with no difference left (the fixtures keep
all of it): 300 lock stores, 500 typed lines, 720 lines of typed markers, 600 drags, 1,534 strings of inline
markdown, 600 selections. The writer's multi-select methods are tested with Android's own test expectations,
not by running its writer.

## Found while doing batch 5

Steps 6 and 7 of "Order of work". None of these is fixed unless it says so; those about Android are by
reading, and Android was not changed.

Written at the end of batch 5, before the screens: where it says a screen is missing or old, see "Waiting for a
Mac" for what has been written since.

Older iOS differences in rules, closed with S1 (`2bbd546`): `not` of an unreadable clause now shows nothing;
a comparison with nothing to compare is no condition (one old test said otherwise,
`FilterCompiler.kt:208-209,103-107`); text compares ignore ASCII case only; a task's "created" is its page's
`modified_at`; an event line's priority and labels are matched; the done half used the view's sort.

Left as they are:

- Rules: iOS and Android can still differ for a nested page whose frontmatter `parent` or `type` disagrees
  with the line that holds it, for a parentless page that a line names, and when two pages claim one system
  key (Android ignores the older). The only login iOS knows is `SyncSettings.login`. Whether a phone's SQLite
  folds only ASCII was not checked. The iOS widget's done half still sorts as the view does; Android's Today
  widget sorts it by last change.
- Rows: iOS rows still draw their own line, and put a branched tag first, which Android's does not. A new
  label typed on iOS is registered in the task's workspace (batch 3); the row facts follow either way.
- Week: the iOS rail (`TimelineLayout.swift`, `railShelves`) lacks Android's "day" shelf (`RailBuckets.kt`)
  and sorts titles its own way. iOS has no week screen (H1).
- Search: iOS had no search at all, and its page rows had no "last changed" time (fixed, `6a6a629`).
- Stats: the app's screen is still the first cut (seven days, by task), now counting only your sessions. Two
  logins that differ only in capitals make two rows under People with one key, as on Android.
- Notifications: iOS has to write them ahead, so it arms a morning note for each of the next seven days and
  applies Android's checks at planning time; after a week with the app never opened there are none. Only an
  event line's own start reminds, not later repeats, as on Android. Tasks due at the same instant are listed
  by id in the morning note; Android's order there is whatever its database gives. The app's
  `Notifications.swift` still schedules task reminders only, in other words.
- `conformance/README.md` says the fixtures come from Android 0.7.5; those of batch 5 come from the same tree.

Checked against Kotlin with random input, same seed both sides, with no difference left (the fixtures keep a
small share): 120,000 views, 150,000 row lines, 200,000 label drafts, 30,000 weeks, 60,000 searches, 5,000
focus logs, 10,000 sets of pages for notifications. The app screens that would show any of it were not built.

## Found while wiring the screens

Found by reading; nothing was seen on a screen.

- SwiftUI's `TextField` gives no caret or selection before iOS 18, so `#` completion reads the caret from each
  edit. The lines of a page have a UIKit text view for this (`LineField.swift`).
- One `draft` serves every line of a task page. Without a check, loading one line's text into it could be read as
  typing on another and change that line's kind. Guarded in `BlockRow.typed`; try it on the Mac.
- Android opens on the week. iOS still opens on the old Home, with the week one tap away, until somebody has
  seen the week screen.
- A task ticked from a widget does not replan notifications until the app next runs.
- A start refused from a widget can only be asked about when the app is opened.

### Faults a review of this code found, fixed since (compiles, not run)

A second model reviewed the screen code by reading it. Fixed:

- A task page wrote to lines by position, so a sync that moved them while one was open could put the words, a
  conversion or a delete on another line, taking its page. The writer is now given the line (`LineRef`) and
  finds it again inside the edit (core, tested). Words whose line has gone are kept as a note; Android has no
  such message.
- Leaving a task page, or writing on the week and then moving to another day, lost what was typed.
- A `#tag` could leave the title without landing on the task.
- A `LocalDate` was counted in the phone's calendar: on a Buddhist one, files would get the year 2569. Now ISO's
  always (core, tested), the focus log's month with it.
- A notification answered off the main thread; Back on an empty path; search stale while open; "Done" on an old
  notification rewriting the day a task was done.

Looked at and left: a marker typed on a task with notes never removed the notes (the writer declines, as
Android's does); `labelClosedBy` already refused a caret outside the text (now tested); tasks have no repeats,
so "Done" cannot finish a next occurrence; the login is already in the App Group the widgets read.

Still open: a start, the 15-second check for a clock stopped elsewhere and the Focus page all read files on
the main thread. Not measured.

## A review of storage, sync and the app model (25 December)

A second reviewer read only that code, and no screen. Each finding was checked against the code, and against
the Kotlin where it turns on Android. The fixes are on `ios/fable-fixes`. Core changes have tests in
`ReviewFixTests.swift`, each seen failing first, except L3 and the out-of-range move, which already behaved.
**The app files changed here (`Shared/AppGroup.swift`, `AppModel.swift`, `YantraApp.swift`) have only been
parsed on Linux: no Apple compiler has seen them.**

| # | Finding | Outcome |
|---|---|---|
| B1 | The app has never been launched; CI runs no UI test and skips `ios/**` pushes | **Owed.** Needs a Mac: `docs/MAC_FIRST_HOUR.md` |
| H1 | Starting a second clock closed the first in the new task's workspace | Fixed. A closing line goes to the log that holds the session (`SessionHome`) |
| H2 | A move across workspaces could strike lines it never copied | Fixed. Both workspaces stay locked from the first read to the last removal. `moveTask` also removed a line by a number read before its lock: fixed |
| M1 | Several-line Delete, Move, Done, Copy and marks found unnamed lines by number | Fixed. They take what the screen held (`seen: [String: LineRef]`); a line that changed is left, a text range is refused. **P8's screens must pass it** |
| M2 | A cross-workspace move copied before checking either end | Fixed. Checked first; copies taken back on failure |
| M3 | "Stop it here" could write nothing and ask again for ever | Fixed. Found by session; on failure it says so and starts nothing |
| M4 | `yantra://focus/<id>` might start a clock | **Does not hold.** `FocusView` only starts from its own buttons; the link and the notification just open it, as Android does |
| M5 | Android may not merge events by id | **Does not hold.** `ConflictResolver.kt:217` keys `event:<id>`, the file is the one at `4ead5d7`, and `merge-random.json` has event lines with ids. The Swift header's old pin was corrected |
| M6 | A title ending `on:word` or `by:word` lost the word | Fixed, and **differs from Android**: see "Decisions for the owners", 6 |
| M7 | Ids from shared files used as file names | Fixed: an id with `/` or `..` names no file. **Android does not check either** (7) |
| M8 | Upkeep wrote `labels.json` outside the lock | Fixed: upkeep holds the workspace lock. It still calls no `onChange`, so the change goes with the next sync |
| L1 | Converting a task deleted its page before the line changed, and left its sittings | Fixed |
| L2 | A drawing's `.ink` file might never be removed | **Does not hold.** `deletePage(id)` removes `<id>.ink`; `SelectionTests` covers it |
| L3 | `commitLine` could pass -1 or an index past the end | **Does not hold.** `addBlock` clamps; now tested |
| L4 | A view's capture returned nil after writing | Fixed (no caller was harmed) |
| L5 | A line written under a day got the day in a second write | Fixed: one write (`WeekModel.lineDue`) |
| L6 | Focus time stays behind when a task moves to another workspace | **Not changed.** Android the same: the lines stay in the old log, nothing is deleted. Copying them would publish Personal history into a shared repository. See (9) |
| L7 | Starts read every workspace on the main thread | **Owed**: needs measuring on an old phone with a large repository |
| L8 | The device name goes into a shared log | **Not changed.** No target has the user-assigned-device-name entitlement, so iOS writes "iPhone". Android writes the phone's set name. See (10) |
| L9 | A refused widget start never expired | Fixed: asked about for 5 minutes only |
| L10 | "Stopped on another device" vanished unannounced | Fixed: every toast is announced to VoiceOver (not run) |
| L11 | Doc and comment disagreed about a view with no home | The doc was right; the comment is corrected |
| L12 | Stale line numbers | Now function names |
| L13 | Two calendar tests failed east of Dublin | Fixed; the suite passes in UTC, Kolkata, Auckland and Los Angeles |

Seen and left: `CommitSchedulerTests.testABurstOfTypingIsOneCommit` failed once on a loaded machine (its fake
sleep races the three edits) and passes alone. A move still trusts a destination write that fails silently
(a full disk), as every write in `WorkspaceStore` does. A cross-workspace move still leaves event pages
nested inside a moved task behind (noted under batch 3).

## The screens review: share sheet, widgets, notifications (29 December)

From `fable-ios-screens.md`; app side compiles only in CI, not run. Core: `SharedCapture`, `YantraLink`,
`WidgetRows`, `WorkspaceIndex.allLists`, `Notice.pinned`, `NotificationPlanner.reminderAdded`
(`ExtensionLogicTests`); UI: `ListsInGroupsUITests`.

- **Share sheet** says "Adding to Inbox…" until the task is on disk, then "Added to …" and the 3.2 s clock; a
  failure is said and the sheet stays. No timed close under VoiceOver or Switch Control. The picker scrolls
  (280 pt, as Android's) and has Back; a move that fails stays on the picker. The first of each attachment
  kind is kept; a file URL is loaded as a picture, never written as a path. One `ImageImport` (now in
  `Shared/`) for app and extension: ImageIO thumbnail at 2048 px, scale 1, no full decode. The picker offers
  top-level lists only, as Android's `ShareTargetActivity` (`nodes.topLevel()`).
- **Widgets**: rows are fitted before the view (a header costs half a row; medium holds 3 rows, large 7),
  medium titles one line, overflow cut at the bottom. The List widget's search finds lists in groups
  (`searchBindable`'s order); browsing stays top-level, as Android's picker. Links have no force-unwrap and
  none is drawn without a target. Lock-screen Today titles are `privacySensitive`. The List widget also
  refreshes at midnight.
- **Notifications**: a task due at a time, or an event kept in a zone, keeps its instant across a zone change;
  all-day ones and the morning note follow the clock. Foreground delivery stays in Notification Centre
  (`.list`). Permission is asked when a plan gains a reminder while the app is in front (event sheet, a
  captured time), not at launch. "Done" leaves the notification up if the write did not land.
- **`~list`** in capture and the week resolves lists inside groups (`allListsOnce`). `ListView`'s
  `QuickAddBar.lists` still offers top-level ones only: change it to `model.index.allLists`.
- Privacy manifests: UserDefaults gives 1C8F.1 (app group) and CA92.1; file metadata C617.1 for the
  diagnostics log size. The `ie.shoonya.yantra.task` drag type is declared in `UTExportedTypeDeclarations`.
  The bell's `.timeSensitive` still has no entitlement (needs the paid team), so it rings as active.

## A review of the iPhone screens (29 December)

A Fable review read the screens (`reviews/yantra/fable-ios-screens.md`, 45 findings). These are the in-app
screen findings; the share extension, widgets and notifications were fixed on their own branch. Each was
checked against the code and, where it turns on behaviour, against the Kotlin. Core changes are tested in
`ScreenFixTests.swift`; screen behaviour has UI tests in `ScreenFixUITests.swift`, **not yet run** (the
simulator job on GitHub is their first run). The app files have only been parsed on Linux.

| # | Finding | Outcome |
|---|---|---|
| F3 | The capture field replaced its text on every key, breaking CJK composition | Fixed: nothing is written while text is marked; attributes change on the text storage |
| F4 | Type-bar Delete, convert and event Delete took a page with one tap | Fixed for Delete: one tap as Android, but a task whose page holds something, or an event with notes, is asked about. **Convert does not hold**: the core already keeps a task that has anything on its page |
| F5 | Back on an empty path trapped | Fixed on the list and every other Back key |
| F6 | Round keys, "more", the chevron, send, swatches, the capture field had no names | Fixed (the widget's tick is the widgets branch's) |
| F7 | The task page band never shrank | Fixed: with a line open it folds to one line of title. The list page's part does not hold: its field sits above the keyboard |
| F8 | New events and tasks could land in a shared repository's Inbox | Fixed in the core: `node(systemKey:)` prefers the local workspace |
| F9 | Line breaks inside one-line records | Fixed: Return anywhere closes the line, a paste's breaks become spaces, and the writer turns any break into a space (`OneLine`). Android splits at the caret (P1), still to come |
| F10 | Ink and Image landed at the bottom | Fixed |
| F11 | A hand-written task line could not be ticked | Fixed in the core: a positional id finds an id-less line |
| F12 | A page stayed open on a node that had gone | Fixed: it closes |
| F13 | Sheets closed whether or not the write worked | Fixed for the event and create sheets and page delete |
| F14 | Done made a plain list with the smart toggle on | Fixed |
| F22, F23 | Newly added tasks jumped to Done; Home sections keyed by name | Fixed |
| F24 | Reads and decodes in `body` | Partly: the page is cached, pictures decode off the main thread, the list's query runs once a pass, Home's view ids once. Home's per-row smart counts and non-lazy stacks are left, unmeasured |
| F25 | No non-visual route for start, label removal, what capture understood | Fixed |
| F26 | 24 pt pills | Hit area is 44 pt. No undo for a detached label: Android has none |
| F27 | Fixed capture font, no scroll at the cap | Fixed |
| F29 | Numbering stops at an indented line | **Does not hold**: Android counts the same way on screen and in the file |
| F30 | No rename or delete for lists, smart lists, groups | Fixed with Android's words; Move to group written `dd81191` (H5, not compiled) |
| F31–F35, F37, F38, F42–F45 | Lows | Fixed. F33: the repeat rule was never at risk (it is on the event); a zone was, and is kept when the time is unchanged. F44: `-route` is debug-only |

## A review of sign-in, workspaces and sharing (29 December)

From `reviews/yantra/fable-ios-rest.md` (Fable, NOT READY), the part about the GitHub screen, adding and removing
workspaces, people and invites. Each finding was checked against the code and the Kotlin. Branch
`ios/signin-fixes`. Logic moved to YantraCore has tests in `SignInFlowTests.swift`; the screens have UI tests in
`ios/UITests/SignInAndWorkspaceUITests.swift` (`-uitest-shared` adds an unsynced second workspace). **The app files
(`SignInView`, `AddWorkspaceView`, `AssigneeSheet`, `People`, `WebSignIn`, `AppModel`, `Shared/AppGroup.swift`)
have only been parsed on Linux, not compiled, and the UI tests have not run.**

| # | Finding | Outcome |
|---|---|---|
| B-01 | Remove deletes a workspace's files without asking whether they reached GitHub | Fixed, **stricter than Android** (below) |
| H-01 | Token stored before `/user`; a dropped call left a token with no login and no Sign out | Fixed. `DeviceSignIn` hands a token back only with its login, asks `/user` three times on network errors; an orphan token from older builds is resolved or deleted when the screen opens |
| H-02 | Consent and invite texts understated the `repo` grant and push access | Fixed. The text follows the chosen method; invites say "everything in this repository, its code too" |
| H-03 | Only list rows said "public"; typed paths and Add a workspace linked public repositories silently | Fixed, **stricter than Android** (below) |
| H-08 | `busy` set after the first `await`; slugs compared case-sensitively | Fixed |
| M-01 | Repository list loaded once; "failed" read as "none" | Fixed. Reloads on returning to the app, has Refresh, says which |
| M-02 | The fork question sat at the bottom of the scroll; one tap replaced the phone's tasks | Fixed. An alert, with the task count on a destructive button (Android's dialog); comes back with the reason if joining fails; refreshes the roster |
| M-03 | The poll loop was never cancelled; no way to start over; GitHub's page stayed up | Fixed. One held task, cancelled on leaving and restarting; Start over; the sheet closes and cancels the session |
| M-04 | Sign out left per-account caches; Revoke signed out and only opened a page while saying it removed access | Fixed. Both confirmed; Revoke says GitHub keeps access until removed there; rosters and the repository list go. Repository links stay, as on Android |
| M-05 | GitHub's page might be in a web view; its address unchecked | **Half does not hold**: `WebSignIn` is `ASWebAuthenticationSession`, never a web view. The address is now checked (`https://github.com/...` only) |
| M-06 | A typed assignee was only trimmed | Fixed. `GitHubLogin.clean`, Android's capture rule |
| M-07 | One tap invited a typed login | Fixed. GitHub is asked who it is, and the name is confirmed |
| M-16 | Tapping a meeting copies it into a repository that may be shared | **Holds; not changed here** — `CalendarView.openMeeting` and the Settings calendar text belong to other work |
| M-22 | "Make it on GitHub" left a bare name in the field | Fixed: login prefixed |
| L-13 | The sign-in code went to the general pasteboard | Fixed: this device only, expires with the code |
| L-14, L-17, L-19 | Silent return with no token; ten rows, no search; wrong reason before the check | Fixed |
| L-16 | Notes marked by colour only, not announced | Fixed: "Problem:" label, announced. Still drawn where they were |
| L-15 | Status colour by `hasPrefix("Not")` | Holds, not changed: one source writes it |

### Where iOS is deliberately safer than Android

- **Removing a workspace.** Android's `forgetWorkspace` deletes the directory and says "Its tasks stay in the
  repository", which is false for anything written since the last push (airplane mode, a lapsed sign-in, a refused
  push). iOS compares the files with the sync base (`WorkspaceRemoval`, disk only), and if anything differs says
  how many changes exist only on this phone, offers "Sync, then remove" (removes only if the sync leaves nothing
  behind), and names the loss on the other button. Removal waits for a running pass (`SyncGate`).
- **Public repositories.** Android's `check` reads only push rights. iOS reads `private` too, and every path that
  links a repository (list, typed, Add a workspace) asks before linking a public one.
- **Sign-in code on the clipboard.** Android puts it on the clipboard plainly; iOS keeps it off Universal
  Clipboard and lets it expire with the code.

## Android 0.7.6: pictures and the line editor (1 January 2027)

Branch `ios/076-pictures-editor`, on `ios/parity-0.7.6`. Half of Android's 4ead5d7..1d7090c; the other half (task
order, smart-list builder, label colours) is on its own branch. Core: 760 tests, 18 opt-in skipped, 0 failures on
Linux. **The app files and UI tests are only parsed (`swiftc -parse`): not type-checked, compiled or run.**

| Android | iPhone |
|---|---|
| `af6a7bd` a tap opens a picture | Ported. `PictureViewer.swift`: black, 1x to 6x, double tap to 2.5x toward the finger and back, no bounce, the cross. A `UIScrollView` does the pinch and pan, so a pinch zooms about the fingers (Android zooms about the middle). VoiceOver's scrub closes it. Pictures on a page are held to 320 pt tall, as Android's are. A list item's picture used to open for editing on a tap; that is "Edit line" under a long press now, with Delete; a picture line has Delete there too (it had no way to be deleted) |
| `430814d` "1. " on an empty item; Enter found in the change | Ported: `BlockMarkdown.startsEmptyAgain`, `enterAt`, with the Kotlin tests. See below for what differs |
| `9e03f1e` Paste image for two minutes | iPhone had no Paste image at all (P12). Added to the type bar, with the same placing as Android (`WorkspaceWriter.pastePicture`). See below |
| `668f9a0` widget settings, only our widgets | Not applicable. Android's settings screens are exported activities any app can start with any widget id. iOS edits a widget in the system's own sheet (`AppIntentConfiguration`), which no app can open for another, and no `yantra://` route changes a widget |
| `14d44b9` exact alarms | Not applicable. iOS has no such permission: a `UNCalendarNotificationTrigger` needs only leave to notify, asked for when the first reminder is set, with the note in Settings when refused |
| `0625797` Recents icon | Not applicable. `setAlternateIconName` changes the icon for the system, the app switcher included |
| `25f8c5b` lint | One of the nine has an equivalent: a reminder refused between the check and the post. iOS cannot crash there, but the refusal was swallowed; it is logged now (`reminder.refused`, a count and a code). The locale fix does not apply (widget words are made fresh at each reload, and iOS restarts an app's processes when the language or region changes); nor do the StateFlow reads, `BoxWithConstraints` or the if/else |
| `3d388e5` Ready for Play | Privacy policy checked, below. Settings already links to it. Android also shows the **version** under "About"; iPhone does too since `8aaa9f2`. The App Bundle, Play text and art are Android's |

**The field is never rewritten while it has the keyboard.** A `#tag` used to leave the field 0.6 s after typing
stopped, and "1. " on the keystroke. Both set a focused field's text, which can replace keys queued below SwiftUI,
moves the caret to the end, and breaks a Japanese or Chinese composition. Now the label is attached and the line
changes kind at once, and the characters wait in `ClosedLabelWords` until the line is saved. What you see that
Android does not show: `#pets ` stays in the field, and a new list line reads "1. milk" in the field (the row does
not draw its own "1." beside it), until Return or leaving the line. A line also keeps one field through a change of
kind (`BlockRow.body`): a new field for each kind lost the keys typed while the keyboard moved across.

**Return** makes a line, as on Android (`PageLines.afterReturn`, `TaskPageView.typed`): the words after the caret, or
none, open below on a line of the same kind and depth, a note under a heading, with the caret in front of them, where
Return left it. **Android puts it after them** (`claimCaret`, NodePageScreen.kt), so what is typed next lands at the far
end of the words; worth fixing there. On an empty bullet or number it leaves the list; on any other empty line it does
nothing. Backspace on an empty line takes it away and goes on at the end of the line above, unless that is a picture or
the line is a task with a page (`PageLines.mergesBack`).

**Empty lines** stay while the page is open. On leaving it, those at the end go, and unnamed tasks wherever they are
(`removeLitter`, Android's `pruneTrailingBlanks`); one between others is a space somebody made. A tap under the page goes
to an empty last line instead of adding another. Two differences: an unnamed task is kept when its page has notes as well
as when it has tasks, and when it is being opened, where Android takes it from under the page just opened.

**The open line is one UIKit text view** (`LineField.swift`), and it stays the same one while Return moves it from line
to line. Keys typed straight after a Return are queued below SwiftUI. One SwiftUI field kept open would still have to be
emptied for the new line, and SwiftUI does that a turn late, over whatever came meanwhile: the fault of run 52642720402.
A field for each line leaves a moment with no field. UIKit hands keys over one at a time on the main thread, so the text
is changed inside the keystroke that asked for it and the next key finds the new line. The row with the open line has one
identity (`TaskPageView.RowID`), so SwiftUI moves the view and it never stops being the first responder. Nothing is read
or set while a Japanese, Chinese or accented letter is being composed; whatever saves the line or works on its text
takes the composition as it is first (`OpenLine.settle`), as if it had been confirmed then. Two or three breaks in one change, in a run of
typing, are still taken one at a time, and what follows each is read on its own line.

Return closed a line before, so the type bar has a **Done** key while one is open. Android uses its back gesture for that.

**Pasted words are not typed tags.** SwiftUI does not say what an insertion was. A change that comes within a second
of the app finishing with the last one is keys that were batched, and every tag in it counts. After a pause, only the
keyboard completing the one word whose `#` was already there does. The text view now also says when a change was its
own Paste (the menu or Command-V), which is never typing, however soon it comes.

**Leaving a line reads it** (`a3b64a4`, `readWrittenLine`). A task line made on the page in this sitting is read like
capture, once, when it is left: Return, Done, another line, Back. "call mom friday 6pm" is saved as "call mom", due
Friday at six, in one write with its priority, person and tags (`WorkspaceIndex.reading`, `WorkspaceWriter.closeLine`).
A line counts as written here when the Task key or Return made it, or when a blank line was turned into a task, with the
key or with "[] " (`WrittenLines`). Android leaves the "[] " one unread. An existing title is never read, nor the part of
one that Return moves to a new line; Android's `splitBlock` marks that line new and does read it. What would be read wears the accent while it
is typed; only its colour changes, never the letters. Three things to know:

- Nothing pasted is read, and all of it stays in the title; what is typed round it is read. Android reads pasted words
  too. Text dragged into the field is not told apart, and is read.
- iPhone tints all it will read (people, priority and tags too), Android the days and times and the tokens at the end.
- A `~name` leaves the title and moves nothing, on both. Android's comment says lists are not read; its parse still
  takes the word. Kept the same here, and worth fixing in both.

**A save that is refused loses nothing.** The line stays open with its words under the reason, and whatever asked for it
to close (Return, another line, a picture, Delete) does nothing more. Return in the middle is two writes: if only the
second is refused, both halves are back in the one field. A line nothing was typed on closes without a write, so one on a
read-only workspace can be let go of. Leaving the page, or the app, with a line that cannot be saved keeps its words on
this phone (`UnsavedLines`, in the app's preferences, each line on its own), says so, and puts them back when the
page is next opened: on their line if it still says what it said, as a note beside it if not, in the open field if the
save is refused again (one line; any others wait). They are dropped once they are saved and not before, and saving one
line drops no other's. Clearing the field and leaving, or deleting the line or the page, gives them up. With no page to
go to they stay kept, and nothing says they were saved. Leaving the app also saves the open line where it
is, unread, and a changed title.

What cannot be covered: a crash, or the battery going, while typing, which loses what was typed since the line was
opened; a full disk that refuses the preferences as well; a page deleted elsewhere while its line is open (the words have
no page to go to, and that is now said); and a changed page title refused on the way out, which is said and not kept.

**Run 53179996558** (`32c6639`, the first on a Mac with Return opening a line) failed two tests here, both by the test.
"Numbered" was off the right of the type bar because Paste stood in front of it: the Paste tests left a picture on the
simulator's clipboard, and each later test is a fresh app that offers it again. The Done key was not on the screen (no
line was open). And the tap meant for the second task's arrow fell under the fold, on the type bar's Bullet key. The
tests now scroll to what they tap (`PageHelp`), check which page opened, and clear the clipboard.

**Run 53184554695** (`e9aaa11`) failed `testALineThatCannotBeSavedStaysOpenAndComesBack`, by the test's own switch. The
words were not lost: the third launch had them in the open field, and kept. `-uitest-readonly` could not be undone: the
launch meant to make the workspace writable saved its manifest through the store, which refuses every write over a newer
format, and the refusal was swallowed. The switch now writes that file itself, and stops the app if it cannot.

**The review of 32c6639..cee5ae8, on this editor (F1 to F9)**

| # | Held? | What was done |
|---|---|---|
| F1 | Yes, if `unmarkText()` reports to the delegate, which is not documented | `OpenLine` is in the core now. It hears nothing while it changes the field and sets `seen` last, so an early, a late or no report is the same; tested with a stand-in field that does each. Same for a label chip tapped on an unconfirmed `#word` |
| F2 | Yes | A composition given up is told to the page |
| F3 | Yes | `settle` comes first in everything that saves or works on the text |
| F4 | The caret was at the end, as on Android | At the start now, above |
| F5 | In part. No page: the save threw, so the words were kept and nothing said they were saved. But what `saveUnsaved` returned was thrown away, and it ran before the index was read | `.gone` with no page and no line naming it; words are dropped and announced only once written; asked again when the index arrives |
| F6 | Yes | Each kept line has an id; only its own save, or giving it up, drops it. The limit of 50 went too |
| F7 | Yes | The line opens as the file has it (`PageLines.asItIsNow`); gone, nothing opens |
| F8 | Yes | Words moved down from a line not written in this sitting count as there before. What is typed beside them is read |
| F9 | Yes; it was Android's behaviour, kept on purpose | Read now |

Only an iPhone with a Japanese or Chinese keyboard can show F1 to F3 done: the order UIKit reports in, that
`unmarkText()` keeps the letters, and that the keyboard's own candidates go with them.

**A picture and its line** are written by one call (`addPicture`, `pastePicture(_:_:on:at:)`), the file inside the
workspace lock, and the file goes again when the line is refused.

**Paste for two minutes, without a timestamp.** iOS does not say when something was copied. Without asking the person
it says only how many times the clipboard has changed (`changeCount`) and whether it holds a picture (`hasImages`);
neither brings up "Allow Paste". `CopiedPicture` counts two minutes from when Yantra first saw that change, looking
each time the app becomes active and when a page opens, and remembers it across launches. That is what Android does for
a clip with no stamp. It cannot tell a picture copied an hour before coming back from one copied just now: that one is
offered once, for two minutes, and never again. The key is the system's `PasteButton`, because a tap on it is the
permission and a chip of our own would ask every time. The system writes its label, so it says "Paste" and not
"Paste image".

**The review of 813b571..22295fa (F1 to F10)**

| # | Held? | What was done |
|---|---|---|
| F1 | First case no: the name kept is the letters typed (`labelDraft` folds nothing; `attachLabel` does), now pinned by a test. Second case yes | Each word is followed through every edit and forgotten once changed or deleted |
| F2 | Not the bullet: `BlockMarkdown.typed` only fires when text was added. The caret being overwritten, yes | Gone with the delayed removal; a test holds `#home - call plumber` |
| F3 | Yes | Never rewritten while focused, above |
| F4 | Yes | Above |
| F5 | Yes for Return. No for `BlockMarkdown.typed`, which reads the start of the whole text | Above |
| F6 | Yes | Each label is attached and recorded on its own |
| F7 | Yes | A quick-add link is ignored while the sheet is open |
| F8 | Yes | `YantraLink.routeForLog`: a route the app knows, or "other" |
| F9 | Yes, all five | 60 minutes; anything but success fails the job; one list of suites, each checked to exist; the diagnostics file alone is uploaded; failed grants are warned about |
| F10 | Yes | The subtask test is renamed and its comments say what it asserts; `!High` staying in a row's title was confirmed in Kotlin at the time, and is no longer so on a line just written ("Leaving a line", below); `labelsClosedByInsertion` returns only what the app uses; the clock test takes "1 second" and whole minutes |

**The review of the port (fable-ios-port, F1 to F10 without F5)**

| # | Held? | What was done |
|---|---|---|
| F1 | Yes | `ClosedLabelWords.markerRefused`: a marker whose write was refused, or whose line had gone, is words again and is saved |
| F2 | Yes for paste, split, and a new line or picture under the open one. No for Delete, which finds its line again by what it is | Closing a line can put a note on the page, or find the line moved. `WorkspaceWriter.closeLine` says where the words are now, and what goes under them uses that |
| F3 | Yes | The tests ask the type bar what kind the open line is before Return, and look for the number on the new row |
| F4 | Yes | The second link names another list and a third opens a page under the sheet: the task is filed in the first list, and the page is there |
| F6 | The first test would have failed had the press detached the label, but it also chose a colour | A test that holds a label, chooses nothing, and finds it still on the task |
| F7 | Yes, both | A Return no longer counts as the key before a paste; keys that came with it are read on the new line |
| F8 | Yes. Android has it too: a numbered line saved as "2." is emptied by typing a space after it | On iPhone the rule is only for a line that has been empty since it was opened |
| F9 | Yes | A picture under a number that had none, or an uptime lower than last time, is a new copy. Left: the same number, a picture both times, in a phone on for longer than before |
| F10 | Yes | UI tests for Return in the middle of a line, keys typed straight after it, Delete on a picture, and Paste. `milk`, Return, `eggs and bread`, Return in one go is in `ReturnKeyUITests`, since Return opens a line |

Core after it: 879 tests, 18 opt-in skipped, 0 failures on Linux. The page's typing and line functions were also lifted
out of `TaskPageView.swift` and run on Linux against stand-ins for SwiftUI's state. The screens themselves and the UI
tests are only parsed.

**The privacy policy against the iPhone app.** `docs/PRIVACY.md` is written for Android and both apps link to it. True
on both: no collection, sync only to your repository, pictures shrunk with their metadata removed, `by:` only in
shared workspaces, calendars only read, notifications local. Not true of, or not said about, the iPhone; **not
changed here, for the owner to decide before an App Store release:**

1. "Uninstalling the app removes every local file and the stored token." The token is in the Keychain, which iOS
   keeps after an uninstall, and nothing clears it on a fresh install. Either clear it on first launch or say so.
2. Backups. The policy says what Android excludes. On iPhone the token is this-device-only and never restored
   elsewhere, but the workspaces are not excluded, so they are in the person's iCloud or computer backup. The table
   says they leave the device only to GitHub.
3. "Encrypted with a key held in the Android Keystore": the iPhone's is the Keychain.
4. "Pairing a laptop" is not in the iPhone app (W5). Signing in with a pasted token is, since `aad95a0` (W3, not compiled).
5. Revoking calendars is in iOS's Settings › Privacy & Security › Calendars.
6. The diagnostics log "stays on your device": the iPhone's Settings has a key to share it, which sends it wherever
   the person chooses.

**To try on a phone:** the pinch (a hand lands one finger first); typing "1. " and "- " fast and with a Japanese
keyboard; Paste after copying in Photos and in Safari, and that no "Allow Paste" appears; the long press on a picture.

## Moves and writes that lose nothing (1 January 2027)

Branch `ios/safe-moves`, on `ios/parity-0.7.6`. The review of Android's `fix/android-paths-and-moves` (08f13cd,
398d165, 8d69fdc) pointed at the same code here. All but 5, 18 and 23 were reproduced by tests that failed first
(18 is tested only through the decision in the core; 23 and 31 cannot be tested here, and 33 was found by reading). Core:
974 tests, 18 opt-in skipped, 0 failures on Linux. **The app files are only parsed
(`swiftc -parse`).**

| # | Fault | Now |
|---|---|---|
| 1 | `WorkspaceStore` swallowed write errors, so on a full disk a move deleted originals whose copies were never made | Writes throw (`NotSaved`, which says "the phone is out of storage"). A move copies, puts the line down, flushes and reads back every file it wrote, and only then takes anything away. A failure before that puts both workspaces back byte for byte |
| 1 | The same pattern elsewhere | Fixed: archive and restore, deleting a drawing, a selection or a range, convert, deleting a group, moves within a workspace, the `pomodoro/` log, and the writer's fallback that deleted the target before copying over it. An edit, a drawing, a picture or a session that could not be saved now says so; the `write...` names that stay silent are for seeding and tests |
| 2 | A move wrote over files of the same name, and undo did not restore them | Android's `clashAt`: refused before anything is copied. Repeating a half-finished move finishes it, with one line |
| 3 | `isFileName` allowed control characters and any length | Android's rule, read from `conformance/ids/file-names.json`. It also looks at scalars, because to Swift a slash with an accent is not `"/"`. Sync's temporary name no longer contains the file's own, or the longest allowed id could not be synced |
| 4 | An event's notes page did not go with the task holding it | It goes, with its drawings. What is removed is exactly the list of what was copied |
| 5 | The GitHub token survived deleting the app | `FirstLaunch`: no marker, no workspace and no preferences is a new install, and Yantra's Keychain items go before anything reads them. Any sign of earlier use is an update, and stays signed in. See also 18 |
| 6 | A sync took a file it could not read for a deleted one, and pushed the deletion | The sync stops, pushes nothing and names the file. The same for a folder that cannot be listed, a workspace whose folder has gone, and a file that turns up unreadable during the pass (it was written over). Removing a workspace counts such a file as not yet pushed |
| 7 | Adopting a repository deleted what was written while it was being fetched | `Adoption` compares with what was here when the decision was made. A line added to the Inbox goes to the repository's Inbox with everything under it; any other page made or changed stays, with the pages it is on; labels, properties and focus lines are added to the repository's files. It goes up on the next sync |
| 8 | A page whose file says it is a page of the other workspace, moved there | The move already copied to the file's own name, so that page was not written over at once, but there were then two pages with one id and the next edit wrote over the real one. Refused now, as on Android (6a0b8be), for a page at any depth and for the list moved to |
| 9 | A line added to a page whose file says it is another page was saved to that other page | `WorkspaceStore.ownPage`: nothing is written to such a page, and the app says why. By the same route, moving or deleting a line on it took the line at the same number from the other page, deleting a label wrote it over the other page, and deleting its task deleted what the other page held |
| 10 | Deleting a page left the pages of the events on it, which went on syncing | They go, as on Android since 792ea5a; so does the page of an event deleted by itself, and of time set aside for a task that is deleted |
| 11 | Archiving a task wrote its page over a different one already in the archive | `canArchive`, as on Android since b5dab9c: the task stays on its list |
| 12 | A sweep that stopped before the task's page moved was never finished, and the page stayed live with no line | The next sweep finishes it (`finishSweep`), unless the page has open work on it. Putting back is page, line, archive, and can be asked for again |
| 13 | Archiving a line whose `^id` another line also has took the page from both | Such a task stays where it is |
| 14 | Deleting one of two lines with one `^id`, which is how a person tidies up after a move that stopped, deleted the page and the time set aside for both | `WorkspaceStore.drop`: what a line owned goes only when no line that stays has its id. While a page cannot be read it is left |
| 15 | A line with the id of a list took the list with it: when deleted or moved, when a task above it was, and into the archive when ticked | A line can own a task's page or an event's, nothing else. A move across is refused when something under it is a list, or has a line here that stays |
| 16 | Adopting a repository that failed half way (full disk, a folder in the way) left some of each | `AtomicFile.swap`: every new file is written beside its place first, and a failure puts back what was there. The base is saved in the same hold of the lock |
| 17 | Labels, rules, drawings, pictures, sessions, new lists and the archive setting were written without the workspace's lock, so a sync or an adoption could write over one just made | They take it. A label that cannot be taken off every line stays a label and can be deleted again |
| 18 | The old sign-in came back when the share sheet was used before the app was opened, and when the Keychain refused to delete it | An extension that finds nothing of Yantra's leaves a note before it makes a workspace; so does a refusal. While the note is there the sign-in is not used and every launch tries again. Signing in removes it. It is never left where there is any sign of earlier use, so an update is never signed out |
| 19 | Adoption put a line added under a task that was given up under the repository's last task, took a second "milk" for the first, and lost a line archived during the fetch | Lines keep only the indent of a line that came along; compared with what was here by count; the Inbox's archive is carried to the repository's Inbox |
| 20 | What `linkDecision` saw was kept in the engine, and a new engine is made for every call | It returns what it saw, and `adoptRemote(replacing:)` is given it |
| 21 | A workspace without its manifest was synced, and everything missing from it was deleted for everybody | The sync stops, as for a folder that has gone. A workspace made anew forgets what it last agreed with a repository |
| 22 | A picture on lines of two pages stayed behind when both were moved together | Cleaned up once, after the last line has gone |
| 23 | `fsync` on iOS does not wait for the drive's own cache | `F_FULLFSYNC`, and `fsync` where a file system has none |
| 24 | A stopped sweep told nobody what it had written; a task reworded before the next was in the archive twice | It tells. The new line takes the place of the older one with its id |
| 25 | A line with no id could not be put back from the archive, or only with every other one | It is asked for by its exact text |
| 26 | A writer called with the workspace's lock held waited for ever, and the widgets behind it. No caller does that today | `WorkspaceLock.reentered`: a debug or test build stops and says so, and the whole suite runs that way. A release build writes it in the log and goes on under the lock that is held |
| 27 | The base could say a file was here that was only in memory: after a power cut, a deletion or an empty page for everybody | `saveBase` puts every file that differs from the last base, and its folders, on the disk first, and writes the base last. An adoption drops the old base before the first rename and puts it back if everything else went back. If something could not be put back there is no base, and `NotPutBack` says so |
| 28 | A workspace made again after its folder had gone pushed its starter set into the repository still recorded for it: a second Inbox for everybody | With no base, and an Inbox the repository does not have, a pass merges nothing. An untouched starter set takes the repository's tasks; one that was written on asks to be disconnected and connected again, which asks which to keep |
| 29 | Deleting or moving a task deleted drawings that a page of it in the archive still shows | They stay, and so does every drawing while an archived page cannot be read |
| 30 | The note of fault 18 counted for more than the app's own marker, so where a folder was away for a moment somebody was signed out | The marker counts for more, and the note goes |
| 31 | A new token was put in the Keychain by deleting the old one first | The old one is replaced in place |
| 32 | A workspace that had lost only its manifest stopped syncing for good, and the phone's own was given a second starter set | The manifest is put back as it was last agreed. With nothing to put it back from, a new one is written and nothing else |
| 33 | `closeLine` said where a line went from a page read before the write | From the write itself |
| 34 | A move between workspaces that finished one killed a moment earlier trusted its copies without putting them on the disk, and then deleted the originals. The workspace's own folder, which names `pages/`, was not put there either | Every file the other workspace is to hold, written now or already there, with `pages/` and the folder above it, before anything is removed |
| 35 | A page deleted while a sync was saving its base failed that sync | It is passed over, and its deletion goes up on the next one. Any other error still fails the sync |

**The rule for a line that looks the same** (both apps, 1 January 2027): a line is removed, or not written, only when its
id proves that it is safe elsewhere. Otherwise both are kept. So after a crash a line with no id can be there twice: one
archived, put back or moved to another workspace by something that was killed and then repeated. What was indented under a
task goes in under that task again. A move within one workspace never looks at another.

**Putting back a task that is live** changes nothing: when its id is on a line of any page, or its live page is not the
archived one, line and page stay in the archive and the app says so. The one exception is the same line, id and words, on
the list it goes back to, which is a putting back that stopped: that is finished.

Found on the way and fixed: a page or drawing that is there but cannot be read was taken for no file, left out of the
copy, and deleted (now it stops the move, or is carried as bytes); archiving a finished line with no `^id` removed
every other line with no id from the page; a finished subtask archived after its task left a page behind; restoring
from the archive replaced a live page.

Not fixed:

- **Killed in the middle of an adoption** the phone holds some of each. Nothing syncs it, since the repository is recorded
  only when the adoption has finished, and connecting again asks which to keep. The same when a failed adoption could not
  be taken back.
- **What a deleted line owned, left because a page could not be read,** is not looked for again. The log names the page
  (`files.unreadable`). Removing it later needs a sweep for files that no line names, which has to be sure that no other
  phone is about to send the line.
- **A move between workspaces that stopped, when the screen shows the copy:** moving it again is a move within that
  workspace, and the original stays in the other until a person deletes one. The index has one row for the two.
- **A task whose live page differs from an archived one of its id** can be neither archived nor put back until a person
  settles it.
- **The note of fault 18 on a full disk** cannot be written; if the Keychain refused as well, the old sign-in stays.
- **A sync stays stopped while a file cannot be read.** Before the first unlock after a restart that passes by itself; a
  damaged file needs a person.
- **A page whose file says it is another page** is shown and cannot be edited until its `id:` is put right. Ticking or
  editing a line on it says the task is not in this workspace; deleting a selection on it does nothing. A page with no
  `id:` at all is taken for the one its file names, and can be edited; Android refuses that one too.
- **Nothing is archived in a workspace while one of its pages cannot be read**, since that page may hold the other line
  of an id. The next sweep tries again. Android skips the page. The sweep here also looks for open work in the files,
  because the index it is given is from before the lock.
- `TaskPageView` and the picture screens still save some pictures through the store, without the lock (new files of random
  names, so nothing is written over).

**For Android:** the three faults described here before (an event's page left behind by a move, every line with no id
archived with one, a live page replaced by the archived one) are fixed there in b5dab9c and 792ea5a. By reading, at 792ea5a
Android has 14 and 15 (`deletePage` and `subtreeFiles` follow any id), 22's opposite (a picture's file is deleted while
another line shows it), the registry-first order of `deleteLabel` from 17, and moves with no flush to the disk before the
originals go.

## Android 0.7.6: task order, the smart-list builder, label colours (1 January 2027)

Branch `ios/076-order-lists`, on `ios/parity-0.7.6` at 3c34144. The other half of Android's 4ead5d7..1d7090c. Core: 801
tests, 18 opt-in skipped, 0 failures on Linux (879 on 5c7a71b, after the review's fixes). **The app files and UI tests have not been compiled or run on a Mac.**
All are parsed (`swiftc -parse`); the builder's three files and the label picker were also type-checked on Linux
against a small stand-in for SwiftUI, which catches a wrong call into YantraCore and not a wrong one into SwiftUI.

| Android | iPhone |
|---|---|
| `e88ae40` one task order | Ported. `TaskOrder.swift`; "Order tasks by" in Settings; used by lists, smart lists, the week, Someday, the calendar's days and rail, and the list, Today and calendar widgets |
| `3b92b0e` the builder of chips | Ported. `RuleForm`, `RuleSets`, `RuleQuery` in the core replace `SmartListRule`; `SmartListBuilder`, `RuleChips`, `RuleLineEditor` in the app. A smart list's page says its rule in words where it said "SMART VIEW" and "N rules"; pressing that opens the builder |
| `0446308` nine label colours | Ported. A new label gets the colour fewest labels wear; the picker's chips wrap and scroll in a bounded height; swatches are in hue order; a row says `#bug` |
| `3d388e5` the version | A Version row under "Privacy policy" in Settings |

**One rule for order, not two.** `Node.byRank` (rank, then id) is the order of the file, and the only place ranks are
compared. `TaskOrdering.sort` is stable and is given rows in that order, so started, priority and date decide first and
what they leave equal stays as written. "As written" is that order alone. The two places that compared ranks
themselves (`ListView`, `ListWidgets`) no longer do. The order is a setting of the phone, never written to a file.

**Recolouring a label** on a task's page (hold its pill) was a menu, which cannot wrap. It is now a small sheet with the
picker's swatches, `LabelPalette.inHueOrder` in a `YFlow`, and "No colour" last, as Android's `LabelSwatchRow`. Done in
the merge into `ios/safe-moves`; parsed only.

**The files.** `conformance/tools/oracle.sh fixtures` has Android's own Kotlin write `meta/rules-random.json` (400 rules
read, drawn as chips, said in words and saved again, byte for byte, and 1,200 typed ones), `labels/palette.json`, and the
orders in `meta/views-random.json` and `calendar/week-random.json`. Larger runs of the same comparison, not kept:
40,000 typed rules, 10,000 weeks and 12,000 views, no difference.

**Where the iPhone differs, on purpose**

- A row ticked while its list is open stays where it was drawn (`TaskOrdering.holding`), since an order with the
  finished task in another half would move it from under the finger.
- "New tasks land in" starts on this phone's own Inbox. Android takes the first list, which with a shared workspace open
  can be somebody else's.
  Editing a list changes its home only when one is chosen; Android gives a list that has none the first list.
- "Type instead" holds every part of the rule that its own words would not bring back as it was (`TypedRule`), shown as
  `{…}`, one to a part, for as long as the field is open. So two parts that read alike stay two, and a list stays itself
  beside another of the same name. Typed by hand, a name two lists share is refused.
- Save is off while the typed words do not read, since what would be saved is the rule before them.
- A clause the builder would write back differently is kept as it is: an assignee that is empty or has an `@` or spaces,
  a title that is empty or has spaces round it, open beside done, one workspace beside another.
- A length too long to hold (`focus:>=99999999999m`) is refused, not read as no time at all.
- The days field takes 1 (tomorrow) and 0 (today), and is never rewritten while it is typed in.
- An iPhone keyboard types curly quotes; in "Type instead" they are made straight, since only those open a title.
- "Recent" labels in the builder are those on the pages changed last: the files hold no time for a label.
- `due:in-99999999999-days` crashes Android; here it is a word rules do not know.
- On a calendar day, an event sharing a task's minute keeps its place, and the tasks trade only among their own slots.
  Android's comparison there is not consistent with itself. With no such event the two agree.

**Faults in Android's builder** found by comparing (`fable-ios-smartlists.md`), each losing or changing a rule but 7, all
fixed here and not there:

1. `SmartListBuilder.kt`, `raws = … associateBy`: kept clauses are found by the words they show. With two that read alike,
   any key pressed in "Type instead" makes both the last one. A `}` in the words ends the piece early.
2. The same place, `lists.firstOrNull`: a rule on the second of two lists with one name moves to the first. A list called
   "Milk, eggs" is read as the two lists Milk and eggs.
3. Save stays on while the typed words do not read, and saves the rule from before them.
4. `RuleForm.kt`: an assignee of `""` is dropped, and the list shows everybody's tasks; `@bob` and titles with spaces round
   them are rewritten; of open and done the last is kept; two workspaces that must both hold become either.
5. `NumberField`: clearing 7 and typing 14 gives 24, because the days are held to 2 or more and written back.
6. `RuleQuery.kt`, `minutes`: a length too long to hold is 0, which every task has. `due:in-99999999999-days` ends the app.
7. Not a loss, but "Type instead" refuses the rule as it stands: any status, with "is started" alone as its first set; or an
   or-chip alone in one set of several.
8. Opening and saving a list with no home gives it the first list as one.

**Left out**

- The list widget that scrolls to 20 rows: an iOS widget cannot scroll.
- The message on dragging a row in a sorted list: done since, with P4.
- Holding a label in the picker to delete it everywhere (not part of these commits; iPhone never had it).
- The rail's shelf for the day being planned (not part of these commits).

**For the owner:** the Version row reads `Info.plist`, which says 1.0, while `project.yml` says `MARKETING_VERSION`
0.1.0. Neither is Android's number.

**UI tests.** `SmartListBuilderUITests` is rewritten: the form it drove is gone. It checks which set each chip is in, and
opens a rule with parts made elsewhere (`-uitest-kept-rule`). Its old "saving keeps the hidden clause"
test relaunched with a reset, so it looked at a fresh fixture and could not fail; the new one relaunches without.
`ScreenFixUITests` looks for the new builder. New: `TaskOrderUITests` (the default order, As written, the version).

**To try on a phone:** the builder's sheets at half height with the keyboard up, a long rule wrapping inside a chip, and a
tick in a list ordered by date.

## Missing, by area

Ordered by what it costs a person using both apps side by side.

### 1. Home and search

| # | Item | Android | iOS files | Size | Verify |
|---|---|---|---|---|---|
| H1 partly written `5ea3ecf` (compiles, not run; not the arrival screen, no drag) | Home is two sides, **Week** and **Lists**, swiped or tabbed. Week is the arrival screen: days, write line, someday, today's events, swipe to start | `a:ui/home/HomeScreen.kt:352-399,1399`; `WeekHome.kt:217-1340`; `ui/calendar/WeekModel.kt` | `S/HomeView.swift`, new week view | L | eyes |
| H2 core done `db6c17b`; screen `5ea3ecf` compiles, not run | Week model: what falls on which day, ordering, someday, booked time | `a:ui/calendar/WeekModel.kt` | new `C/WeekModel.swift` | M | core |
| H3 written `5ea3ecf` (compiles, not run) | Search over tasks, notes and archive, from a field under "Lists", with recents | `a:data/search/`, `ui/search/SearchScreen.kt:102` | new `S/SearchView.swift` | M | eyes |
| H4 core done `6a6a629`; used by search `5ea3ecf`, compiles, not run | Search matching and ranking | `a:data/search/SearchEngine.kt`, `SearchText.kt` | new `C/Search.swift` | M | core |
| H5 written `dd81191` (not compiled) | List long-press: Pin, Rename, Icon and colour, Move to group, Delete. Group long-press: Rename, Delete group. The line a move leaves on the group's page carries the list's name; Android's is blank, which blanks the name there. "New group…" makes it in the list's own workspace; Android makes it in this phone's own, where that list cannot go | `HomeScreen.kt:658-670,1081-1232` | `S/HomeView.swift`, `S/MoveToGroupSheet.swift`, `C/WorkspaceWriter.swift` | M | compile |

### 2. Task page

| # | Item | Android | iOS files | Size | Verify |
|---|---|---|---|---|---|
| P1 written, not compiled (Android merges back only from an empty line, and so does this) | Enter splits at the caret (empty bullet leaves the list); Backspace at the start merges, refused with children | `a:ui/node/NodePageScreen.kt:935-938,2801-2814`; `NodePageViewModel.kt:779` | `S/TaskPageView.swift` (likely a UIKit text view) | L | eyes |
| P2 written, not compiled | Caret hand-off between blocks, kept in view with 28dp of air | `NodePageScreen.kt:3023-3025` | with P1 | M | eyes |
| P3 core done `6b6c1d2`; wired `f861715`; the field no longer rewritten, not compiled | Markdown as you type (`- `, `# ` and friends) | `a:ui/node/BlockMarkdown.kt:16`; `NodePageScreen.kt:2770` | `C/` new, `S/TaskPageView.swift` | S | core |
| P4 written, not compiled on a Mac | Long-press to lift and reorder; a line **carries its indented children**; 72dp auto-scroll | `NodePageScreen.kt:844-997`; `a:data/format/BlockRuns.kt` | `C/RowLift.swift`, `S/RowLifter.swift`, `S/TaskPageView.swift`, `S/ListView.swift` | L | eyes |
| P5 done `7e31d75` | `BlockRuns` (move a run, slot among shown rows) | `BlockRuns.kt` | `C/WorkspaceWriter.swift` `moveBlock` | S | core |
| P6 written, not compiled on a Mac | Inline bold, italic, code, **`==highlight==`, `<u>underline</u>`** and links drawn in the field, markers hidden except under the caret; Highlight and Underline chips | `a:ui/components/InlineText.kt:248`, `InlineMarks.kt` | `C/InlineLook.swift`, `S/InlineText.swift`, `S/LineField.swift` | L | eyes |
| P7 done `5345102` (chips drawn with P6) | The same parsing, `toggleMark`, and `plain()` stripping marks from titles and widgets | `a:data/format/Markdown.kt:71-213` | `C/PageCodec.swift` (inline section) | S | core |
| P8 lines chosen: written, not compiled on a Mac; text across blocks not started | Text selection across blocks, and multi-select on lists (Copy, Done, Move, Delete, "Whole page") | `a:ui/node/PageTextSelection.kt`; `NodePageScreen.kt:534-544,3647-3814` | `C/LineChoice.swift`, `S/LineChoosing.swift`, `S/TaskPageView.swift`, `S/ListView.swift` | L | eyes |
| P9 done `98c1837` | The arithmetic for P8: slice, join, delete, mark; bulk move, delete, complete, copy | `a:data/format/PageText.kt`; `WorkspaceWriter.kt:509-701` | new `C/PageText.swift`, `C/WorkspaceWriter.swift` | M | core |
| P10 written, not compiled on a Mac | `[[` strip on page blocks (iOS has it on the capture bar only) and "Links to" chips | `NodePageScreen.kt:954,3898` | `S/TaskPageView.swift`, `S/LinkSuggestions.swift` | S | compile |
| P11 written, not compiled on a Mac | Deadline pill, generic property pills, PropertySheet | `a:ui/node/PropertyPills.kt:503`, `PropertySheet.kt` | `S/TaskPageView.swift` | M | eyes |
| P12 bar done, not compiled; keyboard and text menu left | Paste an image (keyboard, menu, bar), as a list item on a list line | `NodePageScreen.kt:1218,3642` | `S/TaskPageView.swift` | M | eyes |

### 3. Reminders, players and focus

| # | Item | Android | iOS files | Size | Verify |
|---|---|---|---|---|---|
| R1 done `84fa67c` (app compiled, not run) | **The player carries only your tasks** (`on:` empty or you); a sitting alone does not mark a task started; a committed session's card counts **down** | `a:domain/RunningTask.kt` `isMineToPlay`, `readingSecs` | `C/Running.swift`, `S/Running.swift` | S | core |
| R2 core done `d3cbe05`; wired `4a5e075`, compiles, not run | One clock across devices: refuse a start while yours runs elsewhere, "Stop it here", "Stopped on another device"; stale at planned end, stopwatch after 90 min | `a:domain/FocusLock.kt`, `FocusTimer.kt` | new `C/FocusLock.swift` (test on `focus/lock.json`) | M | core |
| R3 core done `37f3c78`; prompt and notice `4a5e075`, compiles, not run | The prompt and notice for R2 | `FocusTimer.kt` `Elsewhere` | `S/AppModel.swift`, `S/FocusView.swift` | S | compile |
| R4 core done `a634b97`; wired `4a5e075`, compiles, not run | Notifications for starting now, planned for today, deadlines, a morning note; actions on tasks and events; snooze | `a:reminders/NotificationPlanner.kt:77-225` | new `C/NotificationPlanner.swift` | M | core |
| R5 written `4a5e075` (compiles, not run) | Scheduling those (64 pending cap), actions, settings page | `a:reminders/`, `ui/settings/NotificationSettings.kt` | `S/Notifications.swift`, `S/SettingsView.swift` | M | eyes |
| R6 core done `c274eb8`; screen `f861715`, compiles, not run | Stats: yours only; This week / All time; cuts Tasks, Lists, Workspaces, People with drill-in; week review | `a:ui/focus/StatsScreen.kt:182-267,469` | move maths to `C/` | M | core |
| R7 written `f861715` (compiles, not run; no arc, no swap animation) | The stats screen for R6 (iOS: seven days by task) | `StatsScreen.kt:444-540` | `StatsView` in `S/SettingsView.swift` | M | eyes |

### 4. Smart lists and capture

| # | Item | Android | iOS files | Size | Verify |
|---|---|---|---|---|---|
| S1 done `2bbd546` (app compiled, not run) | Evaluate the new rules: in list, title, subtasks, time spent, before/after/between, relative days, "me" as the viewer, workspaces by slug | `a:data/filter/FilterCompiler.kt`, `Filter.kt:474` | `C/Workspace.swift` `SmartListQuery`, after F5 | M | core |
| S2 written `1070c2e` (not compiled) | The rebuilt rules page: any/all groups, sort choice, "Look in", presets This week, Overdue, Assigned to me | `a:ui/smart/SmartListBuilder.kt:199-430`; `a:data/filter/RuleForm.kt` | `S/SmartListBuilder.swift`, `S/RuleChips.swift`, `S/RuleLineEditor.swift`, `C/RuleForm.swift` | L | eyes |
| S3 done `e52bf6d`, `69fbe7a` (app compiled, not run) | A task added from a view gets the rule's labels and assignee and the typed date | `Repos.kt:535-560,1064` | `S/AppModel.swift` `capture` | S | core |
| S4 written (the words `8aaa9f2`, the notes `44db700`, not compiled) | Above its tasks, a view says which workspaces its rule names and this phone does not have, in Android's sentences. UI test on `smart.absent`. "DONE always open" is out of date: Android's is closed until opened, and so is this one | `a:ui/smart/SmartListScreen.kt:436`; `Filter.kt:520` | `S/AbsentWorkspacesNote.swift`, `S/ListView.swift`, `C/AbsentWorkspaces.swift` | S | compile |
| S5 core done `eaefded`; wired `f861715`, compiles, not run | `#` completion wherever a task is typed; a row's `#word` becomes a label on space or Enter | `a:data/capture/CaptureParse.kt` `labelDraft`, `labelClosedBy` | `C/CaptureParse.swift` | S | core |
| S6 written `f861715` (compiles, not run) | Its strip above the keyboard | `a:ui/components/LabelSuggestions.kt` | `S/LinkSuggestions.swift`, `S/TaskPageView.swift` | S | compile |
| S7 | A line typed on a list page is read for date and time when you leave it | `Repos.kt:571` | `S/TaskPageView.swift`, `S/AppModel.swift` | S | compile |

### 5. Calendar

| # | Item | Android | iOS files | Size | Verify |
|---|---|---|---|---|---|
| C1 core done `33febd5`; screen `7cd2dc6`, not compiled, not run | Long-press drag to move, edge handles to resize, 15-minute snap, write on release; device events refuse | `a:ui/calendar/TimelineView.kt:685,798-1044` | `S/HoursTouch.swift`, `S/DayTimeline.swift`, `C/BlockDrag.swift` | L | eyes |
| C2 core done `33febd5`, `71c2c06`; screen `71c2c06`, not compiled, not run | Month, days and day are pagers; tray chips follow the day, "Still today" under them; strip above the hours holds all-day events only | `a:ui/calendar/CalendarScreen.kt:922`, `DayWithRail.kt:250`, `RailBuckets.kt` | `S/Pager.swift`, `S/CalendarView.swift`, `S/DayTimeline.swift`, `C/CalendarNav.swift`, `C/RailTray.swift` | L | eyes |
| C3 written `a1fe796`, not compiled, not run | After marking a range, ask what goes in it (PickForRange) | `CalendarScreen.kt:575-640` | `S/RangeSheet.swift`, `S/CalendarView.swift` | S | compile |

Checked against Android's own Kotlin by `conformance/calendar/timeline-random.json`: where a drag lands, the
line it writes, a sitting's line, the strip and the blocks, and the tray's shelves, chips and words.

**Different from Android on purpose:**

- A block dragged to the foot of the day takes the last quarter hour it fits in. Android's snap can run it past
  midnight, and it leaves the hours for the strip.
- A drag is measured from where the finger went down. Android drops the part of a minute left over from each touch
  event, so a slow drag lags behind the finger.
- A range may be pulled upward as well as down, and one may begin in the last quarter hour of the day.
- VoiceOver moves a block, or either end of it, by a quarter hour with its actions.

**Android has, the iPhone does not yet:**

- A plain tap on an empty hour starts an event there. On the iPhone it places a task in hand and is otherwise nothing.
- Tapping a day's heading in the several-days view chooses that day. On the iPhone it opens it.
- The tray's rows show a task's date and marks under its words (L2).
- A pinch keeps the hour between the fingers in place. On the iPhone the hours grow from the top.

### 6. Rows and look

| # | Item | Android | iOS files | Size | Verify |
|---|---|---|---|---|---|
| L1 core done `a373800`; app rows `f861715`, compiles, not run | One meta line everywhere: chip only for overdue, today, and "You" in a shared workspace; coloured list name, workspace dot only with two or more open | `a:ui/format/RowMeta.kt:116-196` | new `C/RowMeta.swift` | M | core |
| L2 app rows only, `f861715` (compiles, not run); rail and widgets not done | Rows, rail and widgets drawn from L1 | `a:ui/components/TaskRow.kt:61` | `S/ListView.swift`, `ios/Widgets/` | M | eyes |
| L3 written `440ea59` (not compiled) | Accents Neel (default), Rani, Panna, Firozi, retired names mapped as Android maps them; Day and Night icons drawn from Android's own vectors. Words in light are a shade deeper than Android's, for contrast on iOS's tinted wash. No picture of the icon on a wallpaper. Somebody who wore one of the four icons that are gone is given its successor at launch, once, with iOS's own alert | `a:ui/theme/AccentColor.kt` | `C/AccentInk.swift`, `S/AppearanceSettings.swift`, asset catalog | M | eyes |
| L4 | Design system: one ground, no hairlines, round pressables, one container corner, large titles that fold | `a:ui/components/Page.kt`, `Chrome.kt:279-440`, `ui/theme/Space.kt`; `docs/design-system.md` | most of `S/` | L | eyes |

### 7. Widgets, settings and the rest

| # | Item | Android | iOS files | Size | Verify |
|---|---|---|---|---|---|
| W1 written `19669b3` (not compiled) | Today widget draws today's meetings and events in clock order. The iPhone widget cannot scroll, so an event that is over gives up its row when a task needs it | `a:widget/TodayEvents.kt` | `C/TodayEvents.swift`, `ios/Widgets/ListWidgets.swift` | M | eyes |
| W2 | "Added by" from git history for unstamped tasks | `a:data/sync/TaskOrigins.kt` | `C/GitHub.swift` (REST needs its own design) | L | core |
| W3 written `aad95a0` (not compiled) | "Use an access token instead". Refused, not reached and not a token are told apart | `a:ui/sync/SignInScreen.kt:752` | `C/SignInFlow.swift`, `S/SignInView.swift` | S | compile |
| W4 written `ff3c361` (not compiled) | Always-on view of a running session: a screen of the app's, dim and awake while it is open. Going to the background closes it, where Android's is still there, and so do five minutes of a paused session, where Android's stays lit | `a:ui/focus/AmbientFocusActivity.kt`; `domain/AmbientFrame.kt` | `C/AmbientFrame.swift`, `S/AmbientFocusView.swift` | M | eyes, a phone |
| W5 | Pair a laptop by QR (vector in `conformance/pair/`) | `a:ui/pair/` | new crypto in `C/`, scanner in `S/` | L | eyes |

## The September list, re-checked

- **Done:** one rank order for lists and groups; workspace sections; "Next"; the "N open · booked" tally;
  capture highlighting with `~ @ [[` suggestions; AssigneeSheet; "Move to…" (Android says "Move to list…");
  event rows and MeetingHeader; row salience; tap-to-place from the rail; calendar swipe; pull to refresh
  (Home and lists); NetworkPulse; multiple workspaces; Add a workspace; "already has tasks / Keep both";
  started tasks first in smart lists; link tap.
- **Still missing:** text selection across blocks (P8); header fold and the rest of the design system (L4);
  "Added by" from git history (W2); pairing a laptop by QR (W5).
- **Changed on Android since:** the rules
  builder (S2); row grammar (L1); stats cuts and People (R6); the page bar now shows only the parent, as a
  key (`NodePageScreen.kt:1826`; iOS shows the whole trail; add to L4). The September "Props chip, Focus chip,
  indent gating" item: iOS shows Indent and Outdent whenever a line is being edited; Android's current gating
  was not re-read.
- **Written since, not compiled:** list and group long-press (H5), the accents and icons (L3), the Today
  widget's events (W1), a pasted access token (W3), the always-on focus view (W4).
- **Written since, not compiled:** block drag and resize (C1), the calendar's pagers and the tray that follows the
  day (C2), PickForRange (C3).
- **Written since, not compiled on a Mac:** carrying a line with its children (P4), inline markdown and marks
  (P6), `[[` on pages and "Links to" (P10), deadline pill and PropertySheet (P11).
- **Written since, compiles, not run:** markdown as you type (P3), stats (R6, R7), row grammar in the app's
  rows (L1).

## Order of work

About a day each, core first. Each batch ends with `swift test` green in CI.

1. **Fixtures and line format:** F1, F2, F3, F4, the `convert` bug. *Done on Linux, green in CI, not yet run.*
2. **Data loss and crash:** F5, F6, F10, F14. *Done on Linux, green in CI, not yet run.*
3. **Sync and log:** F7, F8, F9, F11, F12, F13. *Done on Linux, green in CI, not yet run.*
4. **Focus and player:** R1, R2, R3, S3. *Green in CI, not yet run; R2 and R3 wired since, compiles, not run.*
5. **Core for the page:** P3, P5, P7, P9. *Green in CI, not yet run; all wired since; not run.*
6. **Core for rows, rules and capture:** L1, S1, S5. *Green in CI, not yet run; rows and `#` wired since, compiles, not run.*
7. **Core for week, search, stats, notifications:** H2, H4, R6, R4. *Green in CI, not yet run; screens written since, compiles, not run.*
8. **Compile-only wiring:** S6, S7. *H5, P10, S4, C3 and W3 written, not compiled.*
9. **From here a simulator is needed:** first run what is written (`docs/MAC_FIRST_HOUR.md`), then the rest of H1,
   L2 and L4.

## Could not be determined by reading

- Whether the app works when run: it compiles and the core tests pass on Apple's Foundation. F14 did crash (a 2,000-line
  page on Linux, before the fix; by the arithmetic the limit was 769 lines). F10 is tested on files written
  by the tests, not on a repository both apps have used.
- Not read in detail, so their rows rest on commit messages, signatures and greps: `WeekHome.kt`,
  `RuleForm.kt`, the new
  widgets, DueSheet, InkScreen/PenKit, SettingsScreen, SignInScreen, the splash, page transitions and motion.
  **Ink, settings, the date sheet and animation may have gaps not listed here.**
- Whether iOS's UI tests still pass, and how anything looks or feels on a device.
- Sync: the device flow's final approval step, and whether a real token refresh works with `client_id` alone.
- Release: free personal signing cannot grant App Groups, so widgets and the share extension read another
  container on such a build; `yantra://` links have no Universal Links (deliberate).

## The task page and lists: lines carried, chosen, marked and linked (2027-01-01)

P4, P8, P6, P10 and P11 against Android's `NodePageScreen.kt`. Nothing here has been built on a Mac yet: the
changed screens were type-checked on Linux against stand-ins for SwiftUI and UIKit, which finds a wrong name or
type and not how anything looks or feels.

**P4, a line carried to another place**

- `RowLift` (core, tested) is the arithmetic: which row is under the finger, when two change places (the
  leading edge past the neighbour's middle), and how fast the page goes along near its edges (the last 72
  points, 14 points a frame at most). `RowLifter` is the finger. `WorkspaceWriter.moveRow` writes once, on
  letting go, and the line takes what is indented under it. If the page is no longer the one the line was picked
  up from, nothing is written and the app says so. Nothing is written when the system takes the touch away.
- On a page: tasks, sketches and pictures. Writing is not carried, as on Android. On a list: its open tasks; a smart list
  is not arranged by hand. A list in another order than As written lifts the row, leaves it, and says why.
- Different from Android: a hold in the words of the **open** line stays iOS's own (caret, Paste), so that line
  is carried from its edge or after Done. Lifting any line saves and closes the open one; Android keeps it open.
  The handle shows only while a line is carried.
- **Needs a hand:** the hold beside a scroll and beside a row's swipe; the ticks; the page running at its edges.

**P8, several lines chosen**

- Hold a task, sketch or picture and let go: the page is choosing, with that one ticked. Every row then steps
  right and a tap ticks it, notes too. The top says how many, with a way out and Select all; the bottom has
  Move to…, Copy, Done and Delete, dimmed where they do not apply. A list does the same with its open and its
  shown finished rows. A smart list does not, as on Android. With words selected in the open line, **Whole
  page** chooses every line.
- `LineChoice` and `ChosenLines` (core, tested) hold the choice, what may be done to it, and the words. Every
  change goes through `WorkspaceWriter`'s calls for several lines with what the screen held, so a line that a
  sync changed is left alone, and the app says some were.
- Different from Android: a choice stays on a note when a sync puts lines above it (Android knows it by its
  number, and the tick moves to another line). The swipe from the edge leaves choosing first, as Android's Back.
- A picture's long press was a menu with Delete and, on a list item, Edit line. It is this now, as on Android,
  so Delete asks first, and the words of a picture's own line are not edited.
- Finished rows of a list are held to be chosen and are not carried; Android carries them too.
- **Left out whole: text selected across blocks** (Copy · Cut · Delete · Highlight · Underline over part of
  several lines). Only the open line is a text view; the rest are drawn by SwiftUI, which does not say which
  letter is under a finger. It needs every line of the page in one UIKit text view, or a second drawing of each
  line to measure. Its core (`copyTextRange`, `editTextRange`) is done and tested.
- **Needs a hand:** the hold on a picture before a scroll; choosing with VoiceOver; a picture copied here and
  pasted into another app.

**P6, emphasis, marks and links drawn in the field**

- `InlineLook` (core, tested at every caret position of its sample lines) says which letters of a line are
  bold, italic, code, highlighted, underlined or a link, and which are hidden: every marker but those of the
  run the caret touches, and all of a link but its name. **The field's text is the file's, always.** Hidden
  letters are still there, set too small to see; only attributes change, never a letter, and none while a word
  is being composed.
- The caret goes over a link in one step, a selection takes a link whole, Backspace after a link takes all of
  it, and a tap on one goes to its task. With words selected in a note, heading or list item, **Highlight** and
  **Underline** come after Whole page; each is lit when the words wear it. A task's title is a name and has
  links only.
- Lines nobody is writing on are drawn by the same rules. They used to show the words with no emphasis. Words
  longer than a line, beside a link, ran off the screen and now wrap.
- Different from Android: a highlight is a wash the height of the line (Android: the lower half) and an
  underline is straight (Android: drawn by hand). In the **open** line a link reads by the label in the file,
  and by its task's name now once it is closed: a UIKit field draws the text it has, and changing it would be
  changing the file. A mark is saved when the line is left, as typing is; Android writes it at once.
- Still missing: a link in the page's own title field is shown as it is written in the file.
- **Needs eyes:** the letters set too small to see, on a line that wraps at one; the height of the caret beside
  a link; italic, which is the upright face leaned; VoiceOver, which reads the open line with its markers.

**P10, links on a page**

- `[[` in the open line offers tasks above the keys, in Android's order (beginning with it, then open, then the
  shorter), never the page or the line itself. With nothing to offer it says so, in Android's words. The link
  takes the place of what was typed, with the caret after it.
- **Links to**, under a task's properties: everything the title and the page's lines point at, in the order it is
  said. A link to something this phone does not have is left out.
- Different from Android: none in the page. The capture bar's own strip still offers lists too.

**P11, the deadline pill and the property sheet**

- Before this there were pills for Due, Priority, the labels and the assignee; no deadline, and no sheet.
- The row is in Android's order: what the task has (Assignee, Deadline, Due, Priority), its labels, then offers
  for the rest and **+ Label**. **Deadline** counts down ("3d left", "Due today", "2d over") and opens Change
  date… and Clear. **Priority** opens its options, from the workspace's own file; it used to step to the next one
  at each tap. A late Due says "overdue" and is red by its own date, not the deadline's. An assignee who cannot
  push says "no access".
- **Props** and **Focus** on the type bar, for a task line. Props saves and closes the line, then opens
  **Properties**: the four fields and the labels, each change written as it is made.
- Different from Android: a set Due opens its sheet at once, which has Clear in it (Android: a menu first), as
  the existing UI tests require; the deadline's calendar starts on today and not on nothing, since the system's
  always has a day; Props closes the line, so that nothing is being written under the sheet.
- Android's editors for number, tick and free-text properties are not built: its page and its sheet list only
  the four fixed fields (`builtInDefs`), so nobody can reach them there.
- A long press on a label in the picker does not delete it everywhere, as Android's does: not part of this work.
