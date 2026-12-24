# First hour on a Mac

Branch `ios/parity-2026-12`. Batch 1 was written and tested on Linux (Swift 6.4.4): core only, never on
Apple's Foundation, and the app was never built.

## 1. Core tests (10 min)

```bash
cd ios/YantraCore && swift test
```

Linux gave 512 tests, 18 opt-in skipped, 0 failures, in GMT and UTC. If your Mac's zone is ahead of Dublin,
use `TZ=Europe/Dublin swift test`: two calendar tests depend on the zone (see `docs/IOS_PARITY.md`).

The first commit, `1ee54ce`, is Linux build support. On a Mac, `Package.swift` should resolve with **no
dependencies** and no `CZlib` target. If anything it touches behaves differently, revert it
(`git revert 1ee54ce`; the core then no longer builds on Linux).

## 2. The app (20 min)

```bash
cd ios && xcodegen generate
xcodebuild -project Yantra.xcodeproj -scheme Yantra -destination 'id=<SIM-UDID>' -derivedDataPath build build
```

Then make the `TaskPageView.convert` change in `docs/IOS_PARITY.md`, "Waiting for a Mac", and build again.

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

## 5. Check the two apps agree (10 min)

```bash
bash conformance/tools/oracle.sh fixtures && git diff --exit-code conformance
conformance/tools/roundtrip.sh <a clone of a real workspace>
```

The fixtures here were written with a JDK and `kotlinc` under `~/.local` (versions in
`conformance/README.md`). The script's other path, the Gradle cache, was rewritten and **has not been run**.

On a shared list with an Android phone: start a task on each, stop one, and check the other is still started
and the line ends `on:<login> by:<login>`.
