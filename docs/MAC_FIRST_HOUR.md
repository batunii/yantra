# First hour on a Mac

Branch `ios/parity-2026-12`. Batches 1 to 4 were written and tested on Linux (Swift 6.4.4): core only,
never on Apple's Foundation, and the app was never built.

## 1. Core tests (10 min)

```bash
cd ios/YantraCore && swift test
```

Linux gave 605 tests, 18 opt-in skipped, 0 failures, in UTC and Europe/Dublin. If your Mac's zone is ahead of Dublin,
use `TZ=Europe/Dublin swift test`: two calendar tests depend on the zone (see `docs/IOS_PARITY.md`).

The first commit, `1ee54ce`, is Linux build support. On a Mac, `Package.swift` should resolve with **no
dependencies** and no `CZlib` target. If anything it touches behaves differently, revert it
(`git revert 1ee54ce`; the core then no longer builds on Linux).

## 2. The app (20 min)

```bash
cd ios && xcodegen generate
xcodebuild -project Yantra.xcodeproj -scheme Yantra -destination 'id=<SIM-UDID>' -derivedDataPath build build
```

Batches 2 and 3 changed files that no compiler has seen: `Yantra/Sources/SmartListBuilder.swift`,
`Yantra/Sources/AppModel.swift`, `Yantra/Sources/TaskPageView.swift`, `Yantra/Sources/Sheets.swift`,
`Shared/AppGroup.swift`, `Shared/Keychain.swift` and `Shared/UITestFixture.swift`. Errors are most likely
there; `AppGroup.swift` now imports UIKit and is built into the widgets and share extension too. Batch 4
changed `AppModel.swift` and `AppGroup.swift` again, and `Yantra/Sources/Running.swift`. What to try in each
is in `docs/IOS_PARITY.md`, "Waiting for a Mac".

Then make the `TaskPageView.convert` change in `docs/IOS_PARITY.md`, "Waiting for a Mac", and build again.
The first wiring to do after that is the focus lock (R2, R3): until then iOS starts a second clock while one
runs on another device.

## 3. UI tests (20 min)

```bash
xcodebuild ... build-for-testing
xcodebuild ... test-without-building -skip-testing:YantraUITests/SyncLiveTests
```

One destination at a time.

## 4. Where Apple's Foundation could differ

- `WorkspaceWriter.setInProgress` compares logins with `caseInsensitiveCompare`.
- `WorkspaceWriter.convertBlock` deletes an empty task page through `WorkspaceStore.deletePage`.
- `registry.json`'s first write: Linux takes a move, Apple keeps `replaceItemAt` (`WorkspaceRegistry.swift`).
- Smart-list rules: `KotlinElement.swift` turns numbers to and from text with Swift's own `Double`, which has
  only run on Linux. `ConformanceTests` and `SmartListPreservationTests` compare the results with Kotlin's.
- Inline markdown and links: `Markdown` and `Links` use `NSRegularExpression` and cut by UTF-16 units.
  `InlineMarkdownTests` and `SelectionTests` compare them with Kotlin's.

## 5. Check the two apps agree (10 min)

```bash
bash conformance/tools/oracle.sh fixtures && git diff --exit-code conformance
conformance/tools/roundtrip.sh <a clone of a real workspace>
```

The fixtures here were written with a JDK and `kotlinc` under `~/.local` (versions in
`conformance/README.md`). The script's other path, the Gradle cache, was rewritten and **has not been run**.

On a shared list with an Android phone: start a task on each, stop one, and check the other is still started
and the line ends `on:<login> by:<login>`. Then run a focus session on each and check both show in the
`.yantra/focus/` log with a login and a device, and that the iPhone's commits are under your login.
