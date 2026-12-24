# First hour on a Mac

Branch `ios/parity-2026-12`. Batches 1 to 5 were written and tested on Linux (Swift 6.4.4). On 24 December 2026
GitHub's Mac (Xcode 16.4) built the branch: the core tests pass and the app compiles for the simulator
([run 51599295545](https://github.com/batunii/yantra/actions/runs/51599295545)). **It has never been run or
looked at.** The item codes (S1, L1 ...) are those of `docs/IOS_PARITY.md`, whose "Waiting for a Mac" section
has the code to paste and what to try.

## 1. Get the branch

The branch is on GitHub since 24 December 2026:

```bash
git fetch origin
git checkout ios/parity-2026-12
```

Pushes to this branch do not start CI on their own (the workflow runs for `main`, `feature/**`, `fix/**`,
`release/**`, pull requests and manual runs). To have GitHub's Mac build it: Actions, "iOS", "Run workflow",
choose this branch; or `gh workflow run ios.yml --ref ios/parity-2026-12`.

## 2. Core tests

```bash
cd ios/YantraCore && swift test
```

Linux and GitHub's Mac both give 620 tests, 18 opt-in skipped, 0 failures. Two older calendar tests depend on
the zone: if your Mac is ahead of Dublin, use `TZ=Europe/Dublin swift test`.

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

## 4. Run the app and try what changed

CI compiles these nine app files and nothing has run them (`git diff --stat e2ef250..HEAD -- ios/Yantra
ios/Shared ios/Widgets ios/Share`). "Waiting for a Mac" says what to try for each.

| # | File | What changed | Batch and items |
|---|---|---|---|
| 1 | `ios/Shared/Keychain.swift` | the login goes to the transport | 3: F13 |
| 2 | `ios/Shared/AppGroup.swift` | new `import UIKit` and `deviceName`; session start and end; `readIndex(_:)` | 3, 4, 5: F7, R3, S1 |
| 3 | `ios/Shared/UITestFixture.swift` | the picture line | 2: F10 |
| 4 | `ios/Yantra/Sources/AppModel.swift` | capture, the running session, `reindex`, `completedRows` | 2 to 5: F6, F12, R1, S3, S1 |
| 5 | `ios/Yantra/Sources/Running.swift` | the player | 4: R1 |
| 6 | `ios/Yantra/Sources/SmartListBuilder.swift` | `save()`, creating a label | 2, 3: F5, F12 |
| 7 | `ios/Yantra/Sources/Sheets.swift` | `LabelPicker` | 3: F12 |
| 8 | `ios/Yantra/Sources/TaskPageView.swift` | bullet and numbered pictures | 3: F11 |
| 9 | `ios/Yantra/Sources/SettingsView.swift` | stats count your sessions | 5: R6 |

First make the `TaskPageView.convert` change under "Waiting for a Mac" (a live bug: it orphans a task's page),
build again, then try the screens by hand and run the UI tests, one destination at a time:

```bash
xcodebuild ... build-for-testing
xcodebuild ... test-without-building -skip-testing:YantraUITests/SyncLiveTests
```

## 5. Wire what the core already does, most useful first

Until these are wired, using both apps side by side shows real differences.

1. **R2, R3 — one clock across devices.** iOS still starts a second clock while one runs elsewhere.
2. **R4, R5 — notifications.** Today only task reminders are scheduled; no event, sitting, deadline or
   morning note. `NotificationPlanner.upcoming` writes them all.
3. **L1, L2 — rows.** `rowMetaParts`, in `ListView.swift`, then widgets and notifications.
4. **R6, R7 — the stats screen.** `FocusStats`.
5. **S5, S6 — `#` in a row and its strip.** `CaptureParse.labelDraft` and friends.
6. **P3, P7 — markdown as you type, highlight and underline chips.** `BlockMarkdown.typed`, `Markdown.toggleMark`.
7. **H3, H4 — search.** A new screen over `SearchEngine`.
8. **H1, H2 — the week.** The largest screen; `WeekModel`.
9. **P8, P9 and P4, P5 — selection, multi-select, drag to reorder.** `WorkspaceWriter`.

Smart-list rules (S1) need no wiring: after the build, make views on Android and compare them on iOS.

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
