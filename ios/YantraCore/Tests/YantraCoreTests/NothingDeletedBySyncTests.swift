import XCTest
@testable import YantraCore

/// A sync that cannot see a file says so. It never tells everyone else to delete it.
final class UnreadableFileTests: XCTestCase {
    private typealias FakeRemote = SyncEngineTests.FakeRemote
    private typealias Device = SyncEngineTests.Device
    private let fm = FileManager.default
    private var root: URL!
    private var remote: FakeRemote!
    private var shut: [URL] = []

    override func setUpWithError() throws {
        root = fm.temporaryDirectory.appendingPathComponent("unreadable-\(UUID().uuidString)")
        try fm.createDirectory(at: root, withIntermediateDirectories: true)
        remote = FakeRemote()
    }
    override func tearDown() {
        for url in shut { open(url) }
        try? fm.removeItem(at: root)
    }

    private func close(_ url: URL) { shut.append(url); try? fm.setAttributes([.posixPermissions: 0], ofItemAtPath: url.path) }
    private func open(_ url: URL) { try? fm.setAttributes([.posixPermissions: 0o755], ofItemAtPath: url.path) }

    /// A device that has synced a list, and what the branch holds.
    private func synced() async -> (device: Device, tree: [String: String]) {
        let a = Device("a", remote: remote, root: root)
        a.store.scaffold(name: "Shared", now: 1_000)
        a.store.writePage(PageDoc(id: "list", type: NodeType.list, parent: nil, title: "List", modifiedAt: Date(timeIntervalSince1970: 1), device: "a",
                                  blocks: [.task(TaskRef(id: "t1", title: "Original"))]))
        let r = await a.engine.sync()
        XCTAssertNil(r.error)
        return (a, remote.commits[remote.head!]!)
    }

    func testAFileThatCannotBeReadIsNotADeletion() async throws {
        let (a, tree) = await synced(), page = a.store.pageFile("list")
        // Something else has changed, so that there is a push for the deletion to go with.
        a.store.writePage(PageDoc(id: "other", type: NodeType.list, parent: nil, title: "Other", modifiedAt: Date(), device: "a", blocks: []))
        for (what, url) in [("the file", page), ("its folder", a.store.pagesDir)] {
            close(url)
            let r = await a.engine.sync()
            XCTAssertEqual(remote.commits[remote.head!], tree, "\(what): something was pushed")
            XCTAssertTrue(r.error?.contains("pages") == true && r.error?.contains("could not be read") == true, "\(what): \(r.error ?? "no error")")
            XCTAssertFalse(r.pushed, what)
            open(url)
            XCTAssertEqual(a.page("list")?.blocks.count, 1, what)
        }
        // And nothing is in the way once it can be read.
        let r = await a.engine.sync()
        XCTAssertNil(r.error)
        XCTAssertEqual(Set(remote.commits[remote.head!]!.keys), Set(tree.keys).union(["pages/other.md"]))
    }

    func testAWorkspaceWhoseFolderHasGoneIsNotEveryFileDeleted() async throws {
        let (a, tree) = await synced()
        try fm.removeItem(at: a.store.root)
        let r = await a.engine.sync()
        XCTAssertNotNil(r.error)
        XCTAssertEqual(remote.commits[remote.head!], tree)
    }

    /// Made again by whoever opened it: there is a folder, and next to nothing in it.
    func testAWorkspaceThatIsThereWithoutItsManifestIsNotEveryFileDeleted() async throws {
        let (a, tree) = await synced()
        try fm.removeItem(at: a.store.root)
        try AtomicFile.write(Data("x".utf8), to: a.store.root.appendingPathComponent("focus/2026-01.log"))
        let r = await a.engine.sync()
        XCTAssertNotNil(r.error)
        XCTAssertEqual(remote.commits[remote.head!], tree)
    }

    func testAFileDeletedHereIsStillADeletion() async throws {
        let (a, _) = await synced()
        try fm.removeItem(at: a.store.pageFile("list"))
        let r = await a.engine.sync()
        XCTAssertNil(r.error)
        XCTAssertNil(remote.commits[remote.head!]!["pages/list.md"])
    }

    /// One that arrives during the pass and cannot be read was taken for no file, and written over.
    func testAFileThatCannotBeReadIsNotWrittenOver() async throws {
        let (a, _) = await synced(), b = Device("b", remote: remote, root: root)
        b.store.scaffold(name: "b", now: 1)
        let page = b.store.pageFile("list")
        remote.duringBlob = { [self] _ in
            guard !fm.fileExists(atPath: page.path) else { return }
            try? AtomicFile.write(Data("mine".utf8), to: page)
            close(page)
        }
        let r = await b.engine.sync()
        open(page)
        XCTAssertNotNil(r.error)
        XCTAssertEqual(try? Data(contentsOf: page), Data("mine".utf8))
        XCTAssertNotNil(a.page("list"))
    }

    func testAFileThatCannotBeReadCountsAsOneThatMayNotHaveBeenPushed() async throws {
        let (a, _) = await synced(), new = a.store.pageFile("new")
        try AtomicFile.write(Data("x".utf8), to: new)
        close(new)
        XCTAssertEqual(WorkspaceRemoval.unpushedPaths(root: a.store.root, stateDir: a.engine.stateDir), ["pages/new.md"])
        open(new)
        close(a.store.pagesDir)
        XCTAssertFalse(WorkspaceRemoval.unpushedPaths(root: a.store.root, stateDir: a.engine.stateDir).isEmpty)
    }
}

/// What somebody writes while a repository is being fetched outlives the starter set it replaces.
final class CapturedDuringAdoptionTests: XCTestCase {
    private typealias FakeRemote = SyncEngineTests.FakeRemote
    private typealias Device = SyncEngineTests.Device
    private let fm = FileManager.default
    private var root: URL!
    private var remote: FakeRemote!

    override func setUpWithError() throws {
        root = fm.temporaryDirectory.appendingPathComponent("adopt-\(UUID().uuidString)")
        try fm.createDirectory(at: root, withIntermediateDirectories: true)
        remote = FakeRemote()
    }
    override func tearDown() { try? fm.removeItem(at: root) }

    private func inbox(_ d: Device) -> String { WorkspaceIndex.read(d.store).node(systemKey: SystemKey.inbox)?.id ?? "none" }
    private func words(_ d: Device, _ page: String) -> [String] { (d.page(page)?.blocks ?? []).map { $0.text ?? "·" } }
    private func titles(_ d: Device) -> [String] { d.store.readPages().compactMap(\.title).sorted() }
    private let theirs = ["Getting started", "High Priority", "Inbox", "Today"]

    /// A repository with a task on its Inbox and a label, and a device that has only its starter set.
    private func ends() async throws -> (a: Device, b: Device) {
        let a = Device("a", remote: remote, root: root), b = Device("b", remote: remote, root: root)
        for d in [a, b] { d.store.scaffold(name: d.name, now: 1); WorkspaceSeeder.seed(d.store) }
        _ = try a.writer.addBlock(to: inbox(a), type: NodeType.task, text: "theirs", labels: ["work"])
        try a.writer.upsertLabel("work")
        let r = await a.engine.sync()
        XCTAssertNil(r.error)
        return (a, b)
    }

    /// Runs `write` once, in the middle of the fetch.
    private func during(_ write: @escaping () throws -> Void) {
        var done = false
        remote.duringBlob = { _ in
            if done { return }
            done = true
            do { try write() } catch { XCTFail("\(error)") }
        }
    }

    func testAnUntouchedStarterSetIsReplacedExactly() async throws {
        let (a, b) = try await ends()
        let r = try await b.engine.adoptRemote()
        XCTAssertNil(r.error)
        XCTAssertEqual(r.problems, [])
        XCTAssertEqual(try b.engine.localFiles(), try a.engine.localFiles())
    }

    func testATaskCapturedDuringTheFetchLandsOnTheInboxOfTheRepository() async throws {
        let (a, b) = try await ends()
        let mine = inbox(b)
        during {
            _ = try b.writer.addBlock(to: mine, type: NodeType.task, text: "captured", labels: ["errand"])
            try b.writer.upsertLabel("errand")
        }
        let r = try await b.engine.adoptRemote()
        XCTAssertNil(r.error)
        XCTAssertEqual(words(b, inbox(a)), ["theirs", "captured"])
        XCTAssertNil(b.page(mine), "a second Inbox")
        XCTAssertEqual(titles(b), theirs)
        XCTAssertEqual(b.store.readLabels().map(\.name), ["work", "errand"])

        for d in [b, a] { let r = await d.engine.sync(); XCTAssertNil(r.error); XCTAssertEqual(r.conflicts.count, 0) }
        XCTAssertEqual(words(a, inbox(a)), ["theirs", "captured"])
        XCTAssertEqual(a.store.readLabels().map(\.name), ["work", "errand"])
        XCTAssertEqual(a.store.readManifest()?.name, "a")
    }

    /// The answer was "nothing here is anybody's", and then somebody wrote something.
    func testATaskCapturedBetweenTheDecisionAndTheFetch() async throws {
        let (a, b) = try await ends()
        let link = try await b.engine.linkDecision()
        XCTAssertEqual(link.decision, .adopt)
        _ = try b.writer.addBlock(to: inbox(b), type: NodeType.task, text: "captured")
        // Another engine: one is built for every call.
        let engine = SyncEngine(store: b.store, transport: remote, device: "b", stateDir: b.engine.stateDir)
        _ = try await engine.adoptRemote(replacing: link.seen)
        XCTAssertEqual(words(b, inbox(a)), ["theirs", "captured"])
    }

    func testWhatACapturedTaskHoldsGoesWithIt() async throws {
        let (a, b) = try await ends()
        let mine = inbox(b)
        var task = "", child = ""
        during {
            task = try b.writer.addBlock(to: mine, type: NodeType.task, text: "captured")
            child = try b.writer.addBlock(to: task, type: NodeType.task, text: "child")
            _ = try b.writer.addBlock(to: child, type: NodeType.paragraph, text: "a note")
            try b.store.saveImage("pic", Data([9]))
            _ = try b.writer.addBlock(to: task, type: NodeType.image, text: "pic")
        }
        _ = try await b.engine.adoptRemote()
        XCTAssertEqual(words(b, inbox(a)), ["theirs", "captured"])
        XCTAssertEqual(words(b, task), ["child", "·"])
        XCTAssertEqual(b.page(task)?.parent, inbox(a))
        XCTAssertEqual(words(b, child), ["a note"])
        XCTAssertEqual(try? Data(contentsOf: b.store.imageFile("pic")), Data([9]))
    }

    func testAListMadeDuringTheFetchIsKept() async throws {
        let (a, b) = try await ends()
        let mine = inbox(b)
        var list = "", smart = ""
        during {
            list = try b.writer.createTopLevel(type: NodeType.list, title: "Mine")
            _ = try b.writer.addBlock(to: list, type: NodeType.task, text: "on it")
            smart = try b.writer.createTopLevel(type: NodeType.smartList, title: "Smart")
            try b.writer.writeSmartList(WorkspaceSeeder.highPriorityDef(nodeId: smart, inbox: mine))
        }
        _ = try await b.engine.adoptRemote()
        XCTAssertEqual(titles(b), (theirs + ["Mine", "Smart"]).sorted())
        XCTAssertEqual(words(b, list), ["on it"])
        XCTAssertEqual(b.store.readSmartLists().first { $0.nodeId == smart }?.homeParentId, inbox(a))
    }

    /// A page of the starter set that somebody wrote on is no longer only a starter page.
    func testAPageWrittenOnDuringTheFetchIsKeptWithWhatIsAroundIt() async throws {
        let (_, b) = try await ends()
        let started = b.store.readPages().first { $0.title == "Getting started" }!
        guard case let .task(sample) = started.blocks[0] else { return XCTFail("no sample") }
        during { _ = try b.writer.addBlock(to: sample.id, type: NodeType.paragraph, text: "my note") }
        _ = try await b.engine.adoptRemote()
        XCTAssertEqual(words(b, sample.id).last, "my note")
        XCTAssertEqual(words(b, started.id), started.blocks.map { $0.text ?? "·" })
    }

    /// The person said to take the repository's. That is an answer about what was here when they
    /// said it.
    func testWhatWasHereWhenThePersonChoseTheRepositoryGoesAndWhatCameAfterStays() async throws {
        let (a, b) = try await ends()
        _ = try b.writer.addBlock(to: inbox(b), type: NodeType.task, text: "given up")
        let old = FocusSession(id: "s1", nodeId: "n", startedAt: 1_700_000_000_000, plannedSecs: 0)
        let new = FocusSession(id: "s2", nodeId: "n", startedAt: 1_700_000_100_000, plannedSecs: 0)
        try b.writer.appendFocus(old.line, month: old.monthKey)
        let mine = inbox(b)
        during {
            _ = try b.writer.addBlock(to: mine, type: NodeType.task, text: "captured")
            try b.writer.appendFocus(new.line, month: new.monthKey)
        }
        _ = try await b.engine.adoptRemote()
        XCTAssertEqual(words(b, inbox(a)), ["theirs", "captured"])
        XCTAssertEqual(FocusLedger.read(b.store).map(\.id), ["s2"])
    }

    /// The same repository seen twice: one page, on both sides, with a line added meanwhile.
    func testALineAddedToAPageTheRepositoryAlsoHasIsKept() async throws {
        let (a, b) = try await ends()
        for (path, data) in try a.engine.localFiles() { try AtomicFile.write(data, to: b.store.root.appendingPathComponent(path)) }
        _ = try a.writer.addBlock(to: inbox(a), type: NodeType.task, text: "newer"); _ = await a.engine.sync()
        let page = inbox(a)
        during { _ = try b.writer.addBlock(to: page, type: NodeType.task, text: "captured") }
        _ = try await b.engine.adoptRemote()
        XCTAssertEqual(Set(words(b, page)), ["theirs", "newer", "captured"])
    }

    func testAFileThatCannotBeReadStopsTheAdoption() async throws {
        let (_, b) = try await ends()
        let before = try b.engine.localFiles(), page = b.store.pageFile(inbox(b))
        try fm.setAttributes([.posixPermissions: 0], ofItemAtPath: page.path)
        do { _ = try await b.engine.adoptRemote(); XCTFail("it was taken for no file") } catch {}
        try fm.setAttributes([.posixPermissions: 0o644], ofItemAtPath: page.path)
        XCTAssertEqual(try b.engine.localFiles(), before)
    }

    // MARK: an adoption that fails part-way

    /// The disk fills, or a folder will not take a file, when half of it is written.
    func testAnAdoptionThatFailsPartWayLeavesWhatWasHereAndCanBeAskedAgain() async throws {
        let (a, b) = try await ends()
        for shut in ["pages", ".yantra/meta/smartlists"] {
            let before = try b.engine.localFiles(), dir = b.store.root.appendingPathComponent(shut)
            try fm.setAttributes([.posixPermissions: 0o555], ofItemAtPath: dir.path)
            do { _ = try await b.engine.adoptRemote(); XCTFail("\(shut): it was not noticed") } catch {}
            try fm.setAttributes([.posixPermissions: 0o755], ofItemAtPath: dir.path)
            XCTAssertEqual(try b.engine.localFiles(), before, shut)
            XCTAssertNil(b.engine.loadBase(), shut)
            let again = try await b.engine.linkDecision().decision
            XCTAssertEqual(again, .adopt, "\(shut): it is no longer taken for a starter set")
        }
        _ = try await b.engine.adoptRemote()
        XCTAssertEqual(try b.engine.localFiles(), try a.engine.localFiles())
        let left = try fm.subpathsOfDirectory(atPath: b.store.root.path).filter { $0.hasSuffix(".tmp") }
        XCTAssertEqual(left, [])
    }

    /// A folder in the way of one file is met only when the others are in place.
    func testAnAdoptionThatFailsBetweenTwoFilesPutsTheFirstBack() async throws {
        let (a, b) = try await ends()
        let last = try XCTUnwrap(a.engine.localFiles().keys.filter { $0.hasPrefix("pages/") }.max())
        let there = b.store.root.appendingPathComponent(last)
        try fm.createDirectory(at: there, withIntermediateDirectories: true)
        let before = try b.engine.localFiles()
        do { _ = try await b.engine.adoptRemote(); XCTFail("it was not noticed") } catch {}
        XCTAssertEqual(try b.engine.localFiles(), before)
        XCTAssertNil(b.engine.loadBase())
        try fm.removeItem(at: there)
        _ = try await b.engine.adoptRemote()
        XCTAssertEqual(try b.engine.localFiles(), try a.engine.localFiles())
    }

    /// The base is the last thing written, and without it the next pass merges the two.
    func testAnAdoptionWhoseBaseCouldNotBeSavedIsTakenBackToo() async throws {
        let (_, b) = try await ends()
        let before = try b.engine.localFiles()
        try Data().write(to: b.engine.stateDir)     // a file where its folder should be
        do { _ = try await b.engine.adoptRemote(); XCTFail("it was not noticed") } catch {}
        XCTAssertEqual(try b.engine.localFiles(), before)
    }

    // MARK: what was written, line by line

    /// Under a task that was given up, and appended as it was, it became a child of their last one.
    func testALineCapturedUnderAnotherIsNotPutUnderTheirLastTask() async throws {
        let (a, b) = try await ends()
        _ = try b.writer.addBlock(to: inbox(b), type: NodeType.task, text: "given up")
        let mine = inbox(b)
        during {
            _ = try b.writer.addBlock(to: mine, type: NodeType.task, text: "under it", indent: 1)
            _ = try b.writer.addBlock(to: mine, type: NodeType.paragraph, text: "and its note", indent: 2)
        }
        _ = try await b.engine.adoptRemote()
        XCTAssertEqual(words(b, inbox(a)), ["theirs", "under it", "and its note"])
        XCTAssertEqual(b.page(inbox(a))?.blocks.map(\.indent), [0, 0, 1])
    }

    func testALineThatSaysWhatAnotherAlreadySaidIsStillANewLine() async throws {
        let (a, b) = try await ends()
        let mine = inbox(b)
        _ = try b.writer.addBlock(to: mine, type: NodeType.paragraph, text: "milk")
        during { _ = try b.writer.addBlock(to: mine, type: NodeType.paragraph, text: "milk") }
        _ = try await b.engine.adoptRemote()
        XCTAssertEqual(words(b, inbox(a)), ["theirs", "milk"])
    }

    func testALineArchivedFromTheInboxDuringTheFetchStaysInTheArchive() async throws {
        let (a, b) = try await ends()
        let mine = inbox(b), long = LocalDate("2026-01-01")!
        a.store.writeArchivedLines(inbox(a), ["- [x] theirs, archived ^old"]); _ = await a.engine.sync()
        var task = ""
        during {
            task = try b.writer.addBlock(to: mine, type: NodeType.task, text: "done")
            _ = try b.writer.addBlock(to: task, type: NodeType.paragraph, text: "its note")
            try b.writer.completeTasks([task], today: long)
            _ = try b.writer.archiveFinished(before: LocalDate("2026-06-01")!) { _ in false }
        }
        _ = try await b.engine.adoptRemote()
        XCTAssertEqual(b.store.readArchivedLines(inbox(a)).map { PageCodec.decodeBlock($0).text }, ["theirs, archived", "done"])
        XCTAssertTrue(fm.fileExists(atPath: b.store.archivedPageFile(task).path))
        XCTAssertEqual(b.store.archivedPageIds(), [inbox(a)])
    }

    // MARK: a workspace made again, with its repository still recorded

    /// Its folder went, and whoever opened it next made a starter set. That is not a second workspace.
    func testAStarterSetWithNothingAgreedTakesTheRepositoryAndAddsNothing() async throws {
        let (a, b) = try await ends()
        let r = await b.engine.sync()
        XCTAssertNil(r.error)
        XCTAssertEqual(try b.engine.localFiles(), try a.engine.localFiles())
        XCTAssertEqual(remote.counter, 1, "nothing was pushed")
        XCTAssertNotNil(b.engine.loadBase())
    }

    /// Something was written on it. Which to keep is asked when it is connected again.
    func testOneThatHasBeenWrittenOnIsNotMergedIntoTheRepository() async throws {
        let (_, b) = try await ends()
        _ = try b.writer.addBlock(to: inbox(b), type: NodeType.task, text: "captured")
        let before = try b.engine.localFiles()
        let r = await b.engine.sync()
        XCTAssertEqual(r.error, SyncEngine.Unrelated().description)
        XCTAssertEqual(try b.engine.localFiles(), before)
        XCTAssertEqual(remote.counter, 1, "nothing was pushed")
        XCTAssertNil(b.engine.loadBase())
        let again = try await b.engine.linkDecision().decision
        XCTAssertEqual(again, .ask)
    }

    /// The same workspace that has only lost what was agreed is merged as before.
    func testTheSameWorkspaceWithNothingAgreedStillSyncs() async throws {
        let (a, b) = try await ends()
        _ = try await b.engine.adoptRemote()
        try fm.removeItem(at: b.engine.stateDir)
        _ = try b.writer.addBlock(to: inbox(b), type: NodeType.task, text: "since")
        for d in [b, a] { let r = await d.engine.sync(); XCTAssertNil(r.error) }
        XCTAssertEqual(words(a, inbox(a)), ["theirs", "since"])
    }

    // MARK: a workspace that has lost only its manifest

    func testALostManifestIsPutBackAndNothingIsStartedAgain() async throws {
        for opened in [false, true] {
            try? fm.removeItem(at: root); remote = FakeRemote()
            let (a, _) = try await ends()
            let before = try a.engine.localFiles()
            try fm.removeItem(at: a.store.root.appendingPathComponent(WorkspaceStore.manifestPath))
            if opened {
                SyncEngine.restoreManifest(of: a.store, stateDir: a.engine.stateDir)
                XCTAssertFalse(a.store.open(name: "Personal", now: 5))
            }
            let r = await a.engine.sync()
            XCTAssertNil(r.error)
            XCTAssertEqual(try a.engine.localFiles(), before)
            XCTAssertEqual(remote.counter, 1, "nothing was pushed")
        }
    }

    /// With nothing to put it back from, it is written anew, and what is there stays as it is.
    func testAWorkspaceWithPagesAndNoManifestIsNotStartedAgain() async throws {
        let (a, _) = try await ends()
        let manifest = a.store.root.appendingPathComponent(WorkspaceStore.manifestPath)
        var before = try a.engine.localFiles()
        try fm.removeItem(at: manifest)
        XCTAssertFalse(a.store.open(name: "Personal", now: 5), "it would be given a second starter set")
        XCTAssertEqual(a.store.readManifest()?.name, "Personal")
        var after = try a.engine.localFiles()
        before[WorkspaceStore.manifestPath] = nil; after[WorkspaceStore.manifestPath] = nil
        XCTAssertEqual(after, before)
    }

    // MARK: what the base says is here is on the disk

    /// Everything that arrived, and the folders that name it, before the base; the base last.
    func testTheBaseIsSavedLastAndOnlyWhenTheFilesAreOnTheDisk() async throws {
        let (a, b) = try await ends()
        var steps: [(files: Set<String>, commit: String?)] = []
        AtomicFile.settling = { urls in steps.append((Set(urls.map(\.lastPathComponent)), b.engine.loadBase()?.commit)) }
        defer { AtomicFile.settling = { _ in } }

        _ = try await b.engine.adoptRemote()
        let arrived = Set(try a.engine.localFiles().keys.map { ($0 as NSString).lastPathComponent })
        XCTAssertEqual(steps.count, 2)
        XCTAssertNil(steps.first?.commit, "the base was there before the files were")
        XCTAssertTrue(steps.first?.files.isSuperset(of: arrived.union(["pages", b.store.root.lastPathComponent])) == true)
        XCTAssertEqual(steps.last?.files, ["base.json", b.engine.stateDir.lastPathComponent])
        XCTAssertEqual(steps.last?.commit, "c1")

        // A page that arrives in an ordinary sync, and one that goes.
        AtomicFile.settling = { _ in }
        _ = try a.writer.createTopLevel(type: NodeType.list, title: "New")
        let going = try XCTUnwrap(a.store.readPages().first { $0.title == "Getting started" }).id
        try a.writer.deletePage(going)
        let sent = await a.engine.sync()
        XCTAssertNil(sent.error)
        steps = []
        AtomicFile.settling = { urls in steps.append((Set(urls.map(\.lastPathComponent)), b.engine.loadBase()?.commit)) }
        let r = await b.engine.sync()
        XCTAssertNil(r.error)
        let new = try XCTUnwrap(b.store.readPages().first { $0.title == "New" }).id
        XCTAssertEqual(steps.first?.commit, "c1")
        XCTAssertTrue(steps.first?.files.isSuperset(of: ["\(new).md", "pages"]) == true)
        XCTAssertFalse(steps.first?.files.contains("\(going).md") == true)
        XCTAssertEqual(steps.last?.commit, remote.head)
    }

    private struct Stopped: Error {}

    /// Killed when the files are in place and the base is not: the two are asked about, not merged.
    func testAnAdoptionKilledBeforeItsBaseIsAskedAboutAgain() async throws {
        let (_, b) = try await ends()
        let phone = root.appendingPathComponent("killed")
        b.engine.beforeBase = { [root] in try FileManager.default.copyItem(at: root!.appendingPathComponent("b"), to: phone) }
        _ = try await b.engine.adoptRemote()
        let store = WorkspaceStore(root: phone, id: "b")
        let engine = SyncEngine(store: store, transport: remote, device: "b", stateDir: root.appendingPathComponent("killed-sync"))
        XCTAssertNil(engine.loadBase())
        let again = try await engine.linkDecision().decision
        XCTAssertEqual(again, .ask)
        XCTAssertEqual(remote.counter, 1)
    }

    func testAnAdoptionTakenBackKeepsWhatWasAgreedBefore() async throws {
        let (_, b) = try await ends()
        _ = try await b.engine.adoptRemote()
        _ = try b.writer.addBlock(to: inbox(b), type: NodeType.task, text: "since")
        let before = try b.engine.localFiles(), agreed = b.engine.loadBase()?.shas
        var during: SyncEngine.Base?
        b.engine.beforeBase = { during = b.engine.loadBase(); throw Stopped() }
        do { _ = try await b.engine.adoptRemote(); XCTFail("it was not noticed") } catch { XCTAssertTrue(error is Stopped) }
        XCTAssertNil(during, "the old base was there while the files were another repository's")
        XCTAssertEqual(try b.engine.localFiles(), before)
        XCTAssertEqual(b.engine.loadBase()?.shas, agreed)
    }

    /// Nothing is said to be agreed, the person is told, and nothing is sent.
    func testAnAdoptionThatCannotBeTakenBackLeavesNoBaseAndSaysSo() async throws {
        try XCTSkipIf(geteuid() == 0, "root writes anywhere")
        let (_, b) = try await ends()
        _ = try await b.engine.adoptRemote()
        _ = try b.writer.addBlock(to: inbox(b), type: NodeType.task, text: "since")
        let pages = b.store.pagesDir
        b.engine.beforeBase = {
            try FileManager.default.setAttributes([.posixPermissions: 0o555], ofItemAtPath: pages.path)
            throw Stopped()
        }
        do { _ = try await b.engine.adoptRemote(); XCTFail("it was not noticed") } catch {
            XCTAssertTrue(error is AtomicFile.NotPutBack, "\(error)")
            XCTAssertTrue(SyncEngine.readable(error).contains("could not be put back"))
        }
        try fm.setAttributes([.posixPermissions: 0o755], ofItemAtPath: pages.path)
        XCTAssertNil(b.engine.loadBase())
        XCTAssertEqual(remote.counter, 1)
    }

    /// An ordinary pass does not hold the lock while it saves the base, so a page can be deleted between
    /// being listed and being put on the disk. That is an edit for the next pass, not a failure of this one.
    func testAPageDeletedWhileTheBaseIsSavedDoesNotFailTheSync() async throws {
        let (a, b) = try await ends()
        _ = try await b.engine.adoptRemote()
        defer { AtomicFile.settling = { _ in } }
        for pushes in [false, true] {
            let id = try (pushes ? b : a).writer.createTopLevel(type: NodeType.list, title: "New")
            if !pushes { let sent = await a.engine.sync(); XCTAssertNil(sent.error) }
            AtomicFile.settling = { urls in
                if urls.contains(where: { $0.lastPathComponent == "\(id).md" }) { try? b.writer.deletePage(id) }
            }
            let r = await b.engine.sync()
            AtomicFile.settling = { _ in }
            XCTAssertNil(r.error, "pushes: \(pushes)")
            XCTAssertNil(b.page(id))
            XCTAssertEqual(b.engine.loadBase()?.commit, remote.head)
            let next = await b.engine.sync()
            XCTAssertNil(next.error)
            XCTAssertNil(remote.commits[remote.head!]!["pages/\(id).md"], "the deletion was not sent")
        }
    }

    /// Anything else that stops a file reaching the disk does fail it, and the base is as it was.
    func testAFileThatCannotBePutOnTheDiskStillFailsTheSync() async throws {
        try XCTSkipIf(geteuid() == 0, "root opens anything")
        let (a, b) = try await ends()
        _ = try await b.engine.adoptRemote()
        let id = try a.writer.createTopLevel(type: NodeType.list, title: "New")
        let sent = await a.engine.sync()
        XCTAssertNil(sent.error)
        let agreed = b.engine.loadBase()?.commit, file = b.store.pageFile(id).path
        AtomicFile.settling = { _ in try? FileManager.default.setAttributes([.posixPermissions: 0o000], ofItemAtPath: file) }
        defer { AtomicFile.settling = { _ in } }
        let r = await b.engine.sync()
        XCTAssertNotNil(r.error)
        XCTAssertEqual(b.engine.loadBase()?.commit, agreed)
    }
}
