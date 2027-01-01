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
        let decision = try await b.engine.linkDecision()
        XCTAssertEqual(decision, .adopt)
        _ = try b.writer.addBlock(to: inbox(b), type: NodeType.task, text: "captured")
        _ = try await b.engine.adoptRemote()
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

    /// A screen that was about to add to a page that has just been replaced is told.
    func testALineForAPageThatHasGoneIsNotReportedAsAdded() throws {
        let b = Device("b", remote: remote, root: root)
        b.store.scaffold(name: "b", now: 1)
        XCTAssertThrowsError(try b.writer.addBlock(to: "gone", type: NodeType.task, text: "x"))
    }
}
