# First hour on a Mac

Branch `ios/parity-2026-12`. Written and tested on Linux (Swift 6.4.4). GitHub's Mac (Xcode 16.4) builds the
branch: the core tests pass and the app compiles for the simulator. **Since 30 December it has also been launched
on GitHub's iPhone simulator (iOS 26.2), and the UI tests run there** (section 1a). Nobody has held it: the screens
have been seen only in screenshots and test recordings, never touched by a hand, and never on a phone. The item codes
(S1, L1 ...) are those of `docs/IOS_PARITY.md`, whose "What the simulator proved" and "Waiting for a Mac" sections say
more about each.

## 1. Get the branch

The branch is on GitHub since 24 December 2026:

```bash
git fetch origin
git checkout ios/parity-2026-12
```

The 25 December review fixes are on `ios/fable-fixes`, which was **not pushed**: it exists only in the local
clone on the Linux machine until somebody pushes or merges it. No Apple compiler has seen it.

Pushes to this branch do not start CI on their own (the workflow runs for `main`, `feature/**`, `fix/**`,
`release/**`, pull requests and manual runs). To have GitHub's Mac build it: Actions, "iOS", "Run workflow",
choose this branch; or `gh workflow run ios.yml --ref ios/parity-2026-12`.

## 1a. The simulator on GitHub, without a Mac

```bash
gh workflow run ios.yml --ref ios/parity-2026-12      # the sim job runs on manual runs only
gh run watch <run id>
gh run download <run id> -n sim-a                     # shots/, logs, the app's diagnostics; sim-b the rest
```

Two machines, one iPhone 16 simulator each, about 35 minutes. Shard `a` launches the app with
`-uitest-reset -uitest` on 16 routes and screenshots each (`scripts/ios-sim-shots.sh`, which runs as well on a
Mac with a booted simulator), then runs `YantraUITests.swift` and `WalkthroughUITests.swift`; shard `b` runs the
other files, less `SyncLiveTests` and `TwoDeviceSyncTests` (they need a token and a person). Each uploads its
`.xcresult`; failure recordings and hierarchies are inside it.

**What it proves:** the app starts and stays up on every main screen, and that 112 UI tests in 19 files pass on iOS 26.2 ([run 52647519721](https://github.com/batunii/yantra/actions/runs/52647519721), 30 December). **What it cannot:**
anything a hand, a phone or GitHub is needed for. The list is at the end of "What the simulator proved" in
`docs/IOS_PARITY.md`; the short version is gestures by hand, sync, notifications and background work, widgets
and the share sheet on a home screen, free signing on a device, and a widget's link when the app is not running.

## 2. Core tests

```bash
cd ios/YantraCore && swift test
```

Linux gives 676 tests, 18 opt-in skipped, 0 failures on `ios/fable-fixes`, in any time zone (641 on
`ios/parity-2026-12`, the last count GitHub's Mac confirmed). `testABurstOfTypingIsOneCommit` can fail on a
heavily loaded machine; run it again alone.

The first commit, `1ee54ce`, is Linux build support: on a Mac `Package.swift` resolves with no dependencies and
no `CZlib` target.

Apple's compiler gives up on long expressions that Linux's accepts ("unable to type-check this expression in
reasonable time"). Name the parts and give them types, as in `FocusSession.line` (`Focus.swift`).

## 3. Generate the project and build

```bash
brew install xcodegen          # if you do not have it
cd ios && xcodegen generate
xcrun simctl list devices available      # pick a simulator's UDID
xcodebuild -project Yantra.xcodeproj -scheme Yantra -destination 'id=<SIM-UDID>' -derivedDataPath build build
```

The simulator needs no signing team. `project.yml` is the truth; never edit the generated project.

## 4. Run the app and try the screens

### First, on a copy of the workspace

Connect the copy to a throwaway repository (or leave sync off except for 1) and keep an untouched second copy
to compare the files against. These five come from a review of the screen code by reading; where it found a
fault it has been fixed, and **none of the fixes has been run**.

1. **A sync while a line is open.** On a page with several sub-tasks that have notes, start editing a middle
   line. Add a line above it on Android and sync both. The field should move with its line. Type `- ` at the
   start, or change a few words and press Done: only that line changes, and every sub-task's page is still
   there. Then edit the same line on both sides: the iPhone should say the line changed elsewhere and keep what
   you typed as a note.
2. **Typing in a task's line.** Clear all the text; paste a sentence; type only `#home `; accept an
   autocorrection; press Enter after `#label`. Press Back with a line still open: it must be saved. Then `- `
   at the start of a sub-task that has notes: the marker goes and it stays a task, notes intact (as Android).
3. **Writing on the week.** Type under one day and tap another day's plus; repeat with "Someday", Back and a
   swipe of the dates. Each line should be in the file on its own day. A line that is only `#home` or
   `tomorrow` makes no task and should stay in the field. Save "Call 3pm" under Thursday and check the date and
   time in the file, once more with the phone set to the Buddhist calendar (the year must be 2026 or 2027).
4. **Notifications.** A reminder a few minutes ahead: tap it, Snooze and Done, with the app open, in the
   background and force-quit. Watch for a crash on completion. Done on a task already finished on Android
   should only clear the notification and leave its `done:` date.
5. **Two clocks.** Start on Android and sync. Start on the iPhone from a task, then from the widget. "Stop it
   here": one closing line for the old session and one new session in the log. Watch for freezes: a start
   rereads every page once or twice on the main thread, a running clock reads the focus logs there every 15 s,
   and the Focus page builds there.

6. **The 25 December review fixes** (`ios/fable-fixes`). Six short checks at the top of "Waiting for a Mac" in
   `docs/IOS_PARITY.md`: two workspaces and two clocks, moving a task with notes between workspaces, "Stop it
   here", writing under a day, a title ending `on:friday`, and the spoken "Stopped on another device".

Also try Back twice quickly on search, the week and the Focus page, and leave search open during a sync: what
arrives should be found, what was deleted should drop out.

### Then each screen

GitHub's simulator job runs the UI tests now (section 1a); on a Mac, run them again, one destination at a time,
and on an iPad too, which CI does not.

```bash
xcodebuild ... build-for-testing
xcodebuild ... test-without-building -skip-testing:YantraUITests/SyncLiveTests
```

Then launch with seeded data and try each by hand. `-route` also takes `search`, `week`, `stats`, `settings`
and `open:<id>`.

```bash
xcrun simctl launch <UDID> ie.shoonya.yantra -uitest-reset -uitest -route home
```

Use a throwaway or copied workspace until 1 and 2 pass: they write to files.

1. **A task's page** (`TaskPageView.swift`).
   - Make a task with a note and a sub-task on its page. From its parent's page, change its line to another kind
     and back to a task. Its page must still be there (the `convert` fix).
   - On a line type `- `, `* `, `1. `, `## `, `[] `. It changes kind, the marker goes, the keyboard stays.
   - Edit one line, then tap another of a different kind, several times. **No line may change kind or text by
     itself** (one draft serves all lines).
   - In a task's line type `call #wo`: a strip offers tags. Space or Enter after `#word` turns it into a tag.
2. **Capture bar** (`ListView.swift`, `LinkSuggestions.swift`).
   - `#` offers tags; picking one completes it.
   - `after [[name of exactly one task]]` saves a link. A name two tasks share stays as typed.
   - A view with no list to file into shows no bar. A view with one still files there with the rule's labels.
3. **Rows** (`MetaLine.swift`). The line under each title: overdue, today and "You" as chips, the list's name in
   its colour, tags, then "+N" when it does not fit. Long titles take two lines. Try large text and VoiceOver,
   and check that tick, tap to open and swipe to start still work.
4. **One clock** (`FocusTimer`, `YantraApp.swift`). Needs two devices on one repository. Start on Android, sync,
   start on iOS: "Running on ..." with "Stop it here" and "Leave it running". Stop on the other device: within
   15 s of a sync iOS puts its clock away and says "Stopped on another device". Start from a widget while
   another runs, then open the app: it asks.
5. **Notifications** (`Notifications.swift`, Settings). Allow them. A timed task a few minutes ahead: it arrives;
   try Start focus, Open, Snooze 10 min and Done, with the app closed too. Move the morning note's time to a
   minute ahead. Set a deadline for tomorrow. Turn each switch off and check nothing more of that kind comes.
6. **Focus page** (`-route stats`). This week and All time; Tasks, Lists, Workspaces, People (only when somebody
   else has sessions); drill into a row and back; play and stop from a row; the live line while a clock runs.
7. **Search** (Home, "Search tasks and notes"). Words from a title, a note line and a finished task; bold
   matches; "Done" and "Archived" sections; tap a hit; recents after leaving (six, newest first).
8. **The week** (Home, "This week"). Day headings, today's note, the seven-day strip (tap, swipe), "Today" and
   "Someday", scrolling a long way without jumps, "Write a task" on a day and on Someday (does the task land
   there?), tick, open, swipe right to start, a meeting from the device calendar.

Also compiled and never run, from the earlier batches: the login on commits and focus log lines, pictures in
lists, labels, smart-list rules and the builder's save. "Waiting for a Mac" says what to try for each. Smart
lists (S1): make views on Android and compare them on iOS.

## 5. What is still to write

Most of it needs a screen to get right: caret and selection in the block rows (P1, P2, P6, P7's chips, P8),
drag to reorder (P4) and between days (H1), the week as the arrival screen, widgets drawn like rows (L2),
the rules page (S2). The full list is under "Missing, by area".

Before changing any behaviour around deleting or moving, read "Decisions for the owners" in
`docs/IOS_PARITY.md`: three places differ from Android on purpose and wait for an answer.

## 6. Put it on an iPhone with a free Apple ID

1. In Xcode, Settings > Accounts, add your Apple ID. It makes a "Personal Team".
2. On the iPhone, Settings > Privacy & Security > Developer Mode, on.
3. `project.yml` names somebody else's team (`DEVELOPMENT_TEAM[sdk=iphoneos*]: 4WXM6V82MV`, in three
   targets). Use your own in a copy that is never committed. Your team id is the `OU` here (the certificate
   appears once Xcode has made one, under the account's "Manage Certificates"):

   ```bash
   security find-certificate -c "Apple Development" -p | openssl x509 -noout -subject
   ```

   ```bash
   cd ios
   sed 's/4WXM6V82MV/<YOURTEAMID>/' project.yml > project.local.yml
   echo /ios/project.local.yml >> ../.git/info/exclude
   xcodegen generate --spec project.local.yml
   open Yantra.xcodeproj
   ```

4. Plug in the phone, choose it as the destination, and run the `Yantra` scheme. If Xcode says a bundle
   identifier is not available, it is registered to the other team: change the prefix in your copy only
   (`sed -i '' 's/PRODUCT_BUNDLE_IDENTIFIER: ie.shoonya.yantra/PRODUCT_BUNDLE_IDENTIFIER: <your.prefix>.yantra/'
   project.local.yml`), generate again.
5. The first launch is refused until the phone trusts you: Settings > General > VPN & Device Management.

Run `xcodegen generate` without `--spec` to go back, and again with it after `project.yml` changes.

**What a free account cannot do** (the comments in `ios/project.yml` and `ios/Signing/`):

- No App Group. The device entitlements are deliberately empty, so **the widgets and the share extension
  cannot see your workspace** on the phone (they can on the simulator).
- No TestFlight and no App Store: submission needs a paid account (`docs/APP_STORE_SUBMISSION.md`).
- Apple's usual limits, not checked here: the app stops opening after 7 days until you run it from Xcode
  again, and only a few such apps can be on one phone.

## 7. Where Apple's Foundation could differ

The tests named here pass on GitHub's Mac. What they do not cover is still open.

- `WorkspaceWriter.setInProgress` and `FocusLock.isMine` compare logins with `caseInsensitiveCompare`.
- `WorkspaceWriter.convertBlock` deletes an empty task page through `WorkspaceStore.deletePage`.
- `registry.json`'s first write: Linux takes a move, Apple keeps `replaceItemAt` (`WorkspaceRegistry.swift`).
- Smart-list rules: `KotlinElement.swift` turns numbers to and from text with Swift's own `Double`
  (`ConformanceTests`, `SmartListPreservationTests`, `SmartListViewsTests`).
- Inline markdown and links use `NSRegularExpression` and cut by UTF-16 units (`InlineMarkdownTests`,
  `SelectionTests`).
- Time zones: a wall clock in a skipped or repeated hour, and all-day dates
  (`NotificationPlannerTests`, `WeekModelTests`, `StatsTests`).
- Search folds letters with `decomposedStringWithCompatibilityMapping` (`SearchTests`).

## 8. Check the two apps agree

```bash
bash conformance/tools/oracle.sh fixtures && git diff --exit-code conformance
conformance/tools/roundtrip.sh <a clone of a real workspace>
```

The fixtures were written with a JDK and `kotlinc` under `~/.local` (versions in `conformance/README.md`). The
script's other path, the Gradle cache, was rewritten and **has not been run**.

On a shared list with an Android phone: start a task on each, stop one, and check the other is still started
and the line ends `on:<login> by:<login>`. Run a focus session on each and check both show in the
`.yantra/focus/` log with a login and a device, and that the iPhone's commits are under your login.
