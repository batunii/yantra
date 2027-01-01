import Foundation
import UIKit
import YantraCore

/// Where the workspace lives so the app, the widgets, the Live Activity intents and the share sheet
/// all read and write the same files — the iOS counterpart of one process owning one directory.
public enum AppGroup {
    public static let id = "group.ie.shoonya.yantra"

    public static var container: URL {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: id)
            ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
    }

    public static var workspaceRoot: URL { container.appendingPathComponent("workspaces/local", isDirectory: true) }

    public static var defaults: UserDefaults { UserDefaults(suiteName: id) ?? .standard }

    /// How this phone orders tasks, in every view and widget (`TaskOrderStore`). Kept here and never in a
    /// file: how a person likes to read a list is a fact about them on this phone, and the pages stay
    /// exactly as written whatever is chosen.
    public static var taskOrder: TaskOrder {
        get { TaskOrder.from(defaults.string(forKey: "task_order")) }
        set { defaults.set(newValue.rawValue, forKey: "task_order") }
    }

    /// The sync engine's tiebreak identity — the GitHub login once signed in, else a fixed name.
    /// Not what goes on a page: see `pageDevice`.
    public static var device: String {
        defaults.string(forKey: "github_login") ?? "iphone"
    }

    /// The `device:` line on every page this phone writes: the hardware model, lowercased, as
    /// Android writes `Build.MODEL.lowercase()` (`sm-s921b`). It names the machine, not the person —
    /// a login here made two of one person's devices indistinguishable in the file and put an
    /// account name where Android puts a model. See `DeviceModel`.
    public static var pageDevice: String { DeviceModel.pageStamp }

    /// What this phone is called, for the focus log's device field (`ThisDevice.name`). iOS gives
    /// the model's plain name ("iPhone") unless the app is entitled to the owner's own.
    public static var deviceName: String { UIDevice.current.name }

    /// Where the list of linked workspaces lives, beside their directories.
    public static var registry: WorkspaceRegistry {
        WorkspaceRegistry(root: container.appendingPathComponent("workspaces", isDirectory: true))
    }

    /// Once in a process: what was left undone because a file could not be read goes in the log.
    private static let listening: Void = {
        WorkspaceStore.leftUndone = { file in Diagnostics.log("files.unreadable", ["file": file]) }
    }()

    /// Where a workspace's sync keeps what it last agreed with the repository.
    public static func syncState(_ workspaceId: String) -> URL {
        container.appendingPathComponent("sync/\(workspaceId.isEmpty ? "local" : workspaceId)", isDirectory: true)
    }

    /// A store + writer over the shared workspace, scaffolded and seeded on first use.
    ///
    /// This is the **local** workspace — the empty id, the one that existed before any repository
    /// was linked and the one that is always there. Extensions (the share sheet, widget intents)
    /// want exactly this one and nothing else: they capture into the inbox, which lives here.
    public static func openWorkspace() -> (WorkspaceStore, WorkspaceWriter) {
        // Before anything is made here: a workspace is how the app's first launch knows an update.
        if Bundle.main.bundleURL.pathExtension == "appex" { Keychain.extensionOpens() }
        resetIfAsked()
        connectIfAsked()
        sharedIfAsked()
        calendarsIfAsked()
        _ = listening
        let store = WorkspaceStore(root: workspaceRoot, id: "")
        SyncEngine.restoreManifest(of: store, stateDir: syncState(""))
        // `Workspaces.open`: scaffold a new directory (and seed it, because this device just made
        // it), or catch an existing one up — built-in properties, format version, `.gitignore`.
        if store.open(name: "Personal", now: Int64(Date().timeIntervalSince1970 * 1000)) {
            // What it last agreed with a repository was about files that have gone. Kept, it would have
            // the next sync read them all as deleted here. Without it that sync takes the repository's
            // tasks in place of these, or asks to be connected again if something was written first.
            try? FileManager.default.removeItem(at: syncState(""))
            if CommandLine.arguments.contains("-uitest") { UITestFixture.seed(store) }
            else { WorkspaceSeeder.seed(store) }
        }
        readOnlyIfAsked(store)
        return (store, WorkspaceWriter(store: store, device: pageDevice))
    }

    /// Every workspace this device has, local first — `Workspaces.open` on Android.
    ///
    /// A registered workspace whose directory has gone is skipped rather than scaffolded. It is
    /// somebody's repository, and making an empty workspace where their tasks used to be would push
    /// that emptiness up to it on the next pass.
    public static func openWorkspaces() -> [(WorkspaceStore, WorkspaceWriter)] {
        var out = [openWorkspace()]
        let registry = registry
        for entry in registry.entries() where !entry.id.isEmpty {
            let store = WorkspaceStore(root: registry.dir(for: entry.id), id: entry.id)
            SyncEngine.restoreManifest(of: store, stateDir: syncState(entry.id))
            guard store.exists else { continue }
            store.upkeep()
            let writer = WorkspaceWriter(store: store, device: pageDevice)
            // A shared workspace's tasks and focus sessions say who made them, from a widget or the
            // Live Activity as much as from the app; Personal's never do.
            writer.author = { SyncSettings.login }
            out.append((store, writer))
        }
        return out
    }

    /// Every workspace's files, read as one index — what a widget, an intent or the share sheet
    /// should see.
    ///
    /// A task in a shared workspace is still a task. A widget that read only the local workspace
    /// would leave half of Today off the home screen, and a Live Activity button would refuse to
    /// tick a task that is plainly on the screen above it.
    public static func readIndex() -> WorkspaceIndex {
        readIndex(openWorkspaces().map(\.0))
    }

    /// The same over stores already open, with what a smart list asks besides the files: who "me"
    /// is, and the local workspace's `owner/name`.
    public static func readIndex(_ stores: [WorkspaceStore]) -> WorkspaceIndex {
        WorkspaceIndex.read(stores, viewer: Viewer(fallback: SyncSettings.login),
                            slugs: SyncSettings.repo.map { ["": $0.slug] } ?? [:])
    }

    /// The store and writer that own a node, for the processes that have no `AppModel` to ask.
    ///
    /// Falls back to the local workspace for an id that names nothing, which is what a write to a
    /// task that has since been deleted should do: land somewhere harmless rather than nowhere.
    public static func owning(_ nodeId: String?) -> (WorkspaceStore, WorkspaceWriter) {
        let all = openWorkspaces()
        guard let nodeId else { return all[0] }
        let workspaceId = WorkspaceIndex.read(all.map(\.0)).nodes[nodeId]?.workspaceId
        return all.first { $0.0.id == workspaceId } ?? all[0]
    }

    /// `-uitest-connect <owner/name> <token>` signs a simulator in without the device flow.
    ///
    /// **Debug builds only**, and deliberately so: this installs a live credential from a launch
    /// argument, which is a thing a release binary must not be able to do at all, whatever it is
    /// guarded on. `#if DEBUG` is the only guard strong enough — the code is not in the shipped
    /// binary to be reached.
    ///
    /// It exists because sync between two devices cannot otherwise be tested end to end: the device
    /// flow needs a human at github.com, and "two devices agreeing" is exactly the property that
    /// cannot be checked with one.
    private static func connectIfAsked() {
        #if DEBUG
        let args = CommandLine.arguments
        guard let i = args.firstIndex(of: "-uitest-connect"), i + 2 < args.count,
              let ref = RepoRef.parse(args[i + 1]) else { return }
        SyncSettings.repo = ref
        Keychain.accountToken = GitHubAuth.Token(accessToken: args[i + 2])
        // The name on this device's commits and `device:` lines, and what makes the screen show as
        // signed in. Two devices sharing one must not happen here of all places — telling them
        // apart is the whole point of the exercise.
        let named = i + 3 < args.count && !args[i + 3].hasPrefix("-") ? args[i + 3] : "tester"
        SyncSettings.login = named
        #endif
    }

    /// `-uitest-shared` adds a second workspace, "Team", pointed at `tester/team`, holding one task
    /// that has never been synced — what removing a workspace with work only on this phone looks
    /// like. Debug builds only, like `-uitest-connect`: it writes a repository link.
    private static func sharedIfAsked() {
        #if DEBUG
        guard CommandLine.arguments.contains("-uitest-shared") else { return }
        let id = "fixture-shared"
        let registry = registry
        guard registry.entry(id) == nil else { return }
        let store = WorkspaceStore(root: registry.dir(for: id), id: id)
        let now = Date()
        _ = store.open(name: "Team", now: Int64(now.timeIntervalSince1970 * 1000))
        store.writePage(PageDoc(id: "fixture-shared-list", type: NodeType.list, parent: nil, title: "Team jobs",
                                modifiedAt: now, device: "uitest", blocks: [
            .task(TaskRef(id: "fixture-shared-task", title: "Unsynced thing")),
        ]))
        SyncSettings.setRepo(RepoRef(owner: "tester", name: "team"), for: id)
        registry.add(WorkspaceEntry(id: id, name: "Team", slug: "tester/team"))
        #endif
    }

    /// `-uitest-readonly` has the workspace written by a newer Yantra, so every save is refused; a launch
    /// without it puts that right again. Debug builds, and UI tests, only.
    private static func readOnlyIfAsked(_ store: WorkspaceStore) {
        #if DEBUG
        let args = CommandLine.arguments
        guard args.contains("-uitest"), var manifest = store.readManifest() else { return }
        let version = args.contains("-uitest-readonly") ? 999 : WorkspaceStore.formatVersion
        guard manifest.formatVersion != version, version == 999 || manifest.formatVersion == 999 else { return }
        manifest.formatVersion = version
        // Past the store, which writes nothing over a newer format, its own manifest included: asked to,
        // it refused the launch that puts this right, and the workspace stayed read-only for good.
        let file = store.root.appendingPathComponent(WorkspaceStore.manifestPath)
        do { try Data(manifest.compact().utf8).write(to: file, options: .atomic) }
        catch { fatalError("-uitest-readonly: \(error)") }
        #endif
    }

    /// `-uitest-calendars` turns the device-calendar area on before anything reads the preference.
    ///
    /// Needed because `-uitest-reset` wipes every preference, including this one, on **every**
    /// launch — so a test that turns the switch on in Settings and then relaunches to look at the
    /// calendar finds it off again. Turning it on is a thing a person does once; a test has to be
    /// able to say it in the launch.
    ///
    /// Only the preference. The permission itself is the system's, and is granted to the simulator
    /// with `simctl privacy grant calendar`.
    private static func calendarsIfAsked() {
        guard CommandLine.arguments.contains("-uitest-calendars") else { return }
        CalendarChoice.enabled = true
    }

    /// `-uitest-reset` empties the workspace and the preferences before anything reads them.
    ///
    /// UI tests need a known starting point, and the app group survives a reinstall of the app, so
    /// "delete the app between runs" does not give them one. Guarded on the argument so it can only
    /// happen when a test harness asks: nothing a person can do reaches this.
    private static var didReset = false
    private static func resetIfAsked() {
        guard !didReset, CommandLine.arguments.contains("-uitest-reset") else { return }
        didReset = true
        try? FileManager.default.removeItem(at: container.appendingPathComponent("workspaces"))
        for (k, _) in defaults.dictionaryRepresentation() { defaults.removeObject(forKey: k) }
    }
}

/// The running session as both processes see it. Persisted in the App Group defaults — not in the
/// repository, like Android's in-memory pause — so a Live Activity button in the extension and the
/// ticker in the app agree. The ledger row (start line, end line) is what survives; this is the
/// clock's scratch state.
public struct LiveSession: Codable, Equatable {
    public var sessionId: String
    public var nodeId: String
    public var title: String
    public var startedAt: Date
    /// 0 = open stopwatch.
    public var plannedSecs: Int
    public var pausedAt: Date?
    /// Seconds spent paused before `pausedAt`.
    public var pausedTotal: TimeInterval

    public init(sessionId: String, nodeId: String, title: String, startedAt: Date, plannedSecs: Int, pausedAt: Date? = nil, pausedTotal: TimeInterval = 0) {
        self.sessionId = sessionId; self.nodeId = nodeId; self.title = title; self.startedAt = startedAt; self.plannedSecs = plannedSecs
        self.pausedAt = pausedAt; self.pausedTotal = pausedTotal
    }

    public var isOpen: Bool { plannedSecs <= 0 }
    public var isPaused: Bool { pausedAt != nil }
    public func elapsed(at now: Date = Date()) -> Int {
        let end = pausedAt ?? now
        return max(0, Int(end.timeIntervalSince(startedAt) - pausedTotal))
    }
    public func remaining(at now: Date = Date()) -> Int { max(0, plannedSecs - elapsed(at: now)) }
    public var isSpent: Bool { !isOpen && remaining() <= 0 }
    /// The instant the countdown reaches zero if it runs from now uninterrupted.
    public func endDate(at now: Date = Date()) -> Date? { isOpen ? nil : now.addingTimeInterval(TimeInterval(remaining(at: now))) }
    /// The instant a running clock started from, adjusted for pauses — what a timer text counts from.
    public func effectiveStart(at now: Date = Date()) -> Date { now.addingTimeInterval(-TimeInterval(elapsed(at: now))) }

    static let key = "live_session"
    public static func load() -> LiveSession? {
        guard let d = AppGroup.defaults.data(forKey: key) else { return nil }
        return try? JSONDecoder().decode(LiveSession.self, from: d)
    }
    public func save() { AppGroup.defaults.set(try? JSONEncoder().encode(self), forKey: LiveSession.key) }
    public static func clear() { AppGroup.defaults.removeObject(forKey: key) }
}

/// The three ways a session ends, and the one way it starts — shared so a widget button and the
/// focus screen do exactly the same thing to the ledger.
public enum SessionCommands {
    /// Asked before a start: your clock running on another device, or nil to go ahead. Only what
    /// this device has synced is known.
    public static func refusal(nodeId: String, title: String, plannedSecs: Int) -> FocusLock.Elsewhere? {
        let stores = AppGroup.openWorkspaces().map(\.0)
        return FocusLock.refusal(wantNodeId: nodeId, wantTitle: title, wantPlannedSecs: plannedSecs, stores,
                                 index: AppGroup.readIndex(stores), hereId: LiveSession.load()?.sessionId,
                                 logins: [SyncSettings.login].compactMap { $0 },
                                 now: Int64(Date().timeIntervalSince1970 * 1000))
    }

    private static let wantedKey = "refused_start"

    public static func keepRefused(nodeId: String, title: String, plannedSecs: Int) {
        let wanted = RefusedStart(nodeId: nodeId, title: title, plannedSecs: plannedSecs,
                                  askedAt: Int64(Date().timeIntervalSince1970 * 1000))
        AppGroup.defaults.set(try? JSONEncoder().encode(wanted), forKey: wantedKey)
    }

    /// The kept start, once: nil when there is none, it was asked too long ago (`RefusedStart`) or
    /// the other clock has since stopped.
    public static func takeRefused() -> FocusLock.Elsewhere? {
        guard let data = AppGroup.defaults.data(forKey: wantedKey) else { return nil }
        AppGroup.defaults.removeObject(forKey: wantedKey)
        guard let w = try? JSONDecoder().decode(RefusedStart.self, from: data),
              w.isFresh(now: Int64(Date().timeIntervalSince1970 * 1000)) else { return nil }
        return refusal(nodeId: w.nodeId, title: w.title, plannedSecs: w.plannedSecs)
    }

    /// The last session this device ended itself. A widget ends one in another process, and the app
    /// must not read that closing line as somebody else's "Stop it here".
    public static var endedHere: String? { AppGroup.defaults.string(forKey: "ended_here") }

    public static func start(nodeId: String, title: String, plannedSecs: Int) {
        // The ledger row belongs beside the task it is about, so a session on a shared task syncs
        // to the repository that task lives in rather than to this device's own workspace.
        let (_, writer) = AppGroup.owning(nodeId)
        if let live = LiveSession.load() { end(live, outcome: FocusOutcome.interrupted) }
        let now = Date()
        // The row, and the task marked in progress.
        let id = UUID().uuidString.lowercased()
        _ = try? writer.startSession(id: id, nodeId: nodeId, startedAt: Int64(now.timeIntervalSince1970 * 1000),
                                     plannedSecs: plannedSecs, device: AppGroup.deviceName)
        LiveSession(sessionId: id, nodeId: nodeId, title: inlinePlain(title), startedAt: now, plannedSecs: plannedSecs).save()
        AppGroup.defaults.set(nodeId, forKey: "last_focus_node")
        AppGroup.defaults.set(inlinePlain(title), forKey: "last_focus_title")
    }

    public static func pause() { guard var s = LiveSession.load(), s.pausedAt == nil else { return }; s.pausedAt = Date(); s.save() }
    public static func resume() {
        guard var s = LiveSession.load(), let p = s.pausedAt else { return }
        s.pausedTotal += Date().timeIntervalSince(p); s.pausedAt = nil; s.save()
    }

    /// Stop: the session ends `stopped` (or `ran_out` if its promise was already met); the task stays as it was.
    public static func stop() {
        guard let s = LiveSession.load() else { return }
        end(s, outcome: s.isSpent ? FocusOutcome.ranOut : FocusOutcome.stopped)
    }

    /// Done: stop the clock and finish the task.
    public static func done() {
        let node = LiveSession.load()?.nodeId
        stop()
        if let node { let (_, writer) = AppGroup.owning(node); try? writer.setDone(node, true) }
    }

    /// Closes a session that reached its end while nobody was running — the lazy `ran_out`.
    public static func settleIfSpent() -> Bool {
        guard let s = LiveSession.load(), s.isSpent else { return false }
        end(s, outcome: FocusOutcome.ranOut)
        return true
    }

    /// The closing line goes to the log the opening one is in (`SessionHome`).
    static func end(_ s: LiveSession, outcome: String) {
        let writers = AppGroup.openWorkspaces().map(\.1)
        let writer = SessionHome.writer(of: s.sessionId, nodeId: s.nodeId, among: writers) ?? writers[0]
        let actual = outcome == FocusOutcome.ranOut ? s.plannedSecs : s.elapsed()
        let clock = FocusSession(id: s.sessionId, nodeId: s.nodeId, startedAt: Int64(s.startedAt.timeIntervalSince1970 * 1000), plannedSecs: s.plannedSecs)
        let row = writer.closingRow(clock, device: AppGroup.deviceName)
        let settled = FocusLedger.settle(row, actualSecs: actual, outcome: outcome, now: Int64(Date().timeIntervalSince1970 * 1000))
        AppGroup.defaults.set(s.sessionId, forKey: "ended_here")
        try? writer.appendFocus(settled.line, month: settled.monthKey)
        LiveSession.clear()
        // Tell the app, if it is alive, that the ledger moved.
        AppGroup.defaults.set(Date().timeIntervalSince1970, forKey: "ledger_changed_at")
    }
}
