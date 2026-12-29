import XCTest
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
@testable import YantraCore

/// The sign-in, workspace and invite rules the iPhone screens lean on (review fable-ios-rest:
/// H-01, H-03, M-03, M-05, M-06, M-07, B-01, T-02).
final class SignInFlowTests: XCTestCase {

    // MARK: logins (M-06, M-07)

    func testALoginIsLettersDigitsAndHyphens() {
        XCTAssertEqual(GitHubLogin.clean("octocat"), "octocat")
        XCTAssertEqual(GitHubLogin.clean("  @Mona-Lisa "), "Mona-Lisa")
        XCTAssertEqual(GitHubLogin.clean(String(repeating: "a", count: 39))?.count, 39)
        XCTAssertNil(GitHubLogin.clean("john smith"), "a space would split the task line")
        XCTAssertNil(GitHubLogin.clean(""))
        XCTAssertNil(GitHubLogin.clean("@"))
        XCTAssertNil(GitHubLogin.clean("-lead"))
        XCTAssertNil(GitHubLogin.clean(String(repeating: "a", count: 40)))
        XCTAssertNil(GitHubLogin.clean("a/../../x"), "never part of a URL path")
        XCTAssertNil(GitHubLogin.clean("josé"))
    }

    /// What the sheet writes is what the capture grammar reads back as the assignee.
    func testACleanLoginReadsBackAsTheAssignee() {
        let login = GitHubLogin.clean("@Mona-Lisa")!
        XCTAssertEqual(CaptureParse.parse("Ring the bank @\(login)", people: [login]).assignee, login)
    }

    // MARK: the approval page (M-05)

    func code(uri: String = "https://github.com/login/device", expiresIn: Int = 900, interval: Int = 5) throws -> GitHubAuth.DeviceCode {
        let json = #"{"device_code":"dc","user_code":"ABCD-1234","verification_uri":"\#(uri)","expires_in":\#(expiresIn),"interval":\#(interval)}"#
        return try JSONDecoder().decode(GitHubAuth.DeviceCode.self, from: Data(json.utf8))
    }

    func testOnlyGitHubsOwnPageIsOpened() throws {
        XCTAssertEqual(GitHubAuth.verificationURL(try code())?.absoluteString, "https://github.com/login/device")
        XCTAssertNil(GitHubAuth.verificationURL(try code(uri: "http://github.com/login/device")))
        XCTAssertNil(GitHubAuth.verificationURL(try code(uri: "https://github.com.evil.example/login/device")))
        XCTAssertNil(GitHubAuth.verificationURL(try code(uri: "https://evil.example/login/device")))
        XCTAssertNil(GitHubAuth.verificationURL(try code(uri: "https://me@github.com/login/device")))
        XCTAssertNil(GitHubAuth.verificationURL(try code(uri: "javascript:alert(1)")))
    }

    // MARK: polling (H-01, M-03, T-02)

    /// A scripted run: the polls answer in order, `/user` answers in order, and time only moves
    /// when the flow sleeps.
    final class Script {
        var polls: [GitHubAuth.Poll]
        var viewers: [Result<String?, Error>]
        var clock = Date(timeIntervalSince1970: 0)
        var slept: [Int] = []
        var struggling: [Bool] = []
        var viewerCalls = 0
        var cancelAfterSleeps: Int?
        init(_ polls: [GitHubAuth.Poll], viewers: [Result<String?, Error>] = []) { self.polls = polls; self.viewers = viewers }

        func run(_ code: GitHubAuth.DeviceCode) async -> DeviceSignIn.Outcome {
            await DeviceSignIn.run(
                code: code,
                poll: { self.polls.isEmpty ? .pending : self.polls.removeFirst() },
                viewer: { _ in
                    self.viewerCalls += 1
                    return try self.viewers.removeFirst().get()
                },
                sleep: { secs in
                    if let n = self.cancelAfterSleeps, self.slept.count >= n { throw CancellationError() }
                    self.slept.append(secs); self.clock += TimeInterval(secs)
                },
                now: { self.clock },
                struggling: { self.struggling.append($0) })
        }
    }
    struct Offline: Error {}
    let token = GitHubAuth.Token(accessToken: "gho_x")

    func testATokenIsHandedBackOnlyWithTheLoginItBelongsTo() async throws {
        let s = Script([.pending, .token(token)], viewers: [.success("octocat")])
        let out = await s.run(try code())
        XCTAssertEqual(out, .signedIn(token, login: "octocat"))
    }

    /// H-01: Wi-Fi drops between the poll and `/user`. Asked again, and nothing is handed back to be
    /// stored unless an answer comes.
    func testANetworkFailureAfterTheTokenIsAskedAgain() async throws {
        let s = Script([.token(token)], viewers: [.failure(Offline()), .failure(Offline()), .success("octocat")])
        let out = await s.run(try code())
        XCTAssertEqual(out, .signedIn(token, login: "octocat"))
        XCTAssertEqual(s.viewerCalls, 3)
    }

    func testANetworkThatStaysDownAfterTheTokenFailsWithoutAToken() async throws {
        let s = Script([.token(token)], viewers: [.failure(Offline()), .failure(Offline()), .failure(Offline())])
        let out = await s.run(try code())
        guard case let .failed(why) = out else { return XCTFail("expected a failure, got \(out)") }
        XCTAssertTrue(why.contains("nothing was kept"))
        XCTAssertEqual(s.viewerCalls, DeviceSignIn.viewerTries)
    }

    func testATokenGitHubWillNotAcceptIsNotAskedAboutTwice() async throws {
        let s = Script([.token(token)], viewers: [.success(nil)])
        let out = await s.run(try code())
        XCTAssertEqual(out, .failed("GitHub gave us a token it then would not accept"))
        XCTAssertEqual(s.viewerCalls, 1)
    }

    func testTwoMissesSayStrugglingAndAnAnswerClearsIt() async throws {
        let s = Script([.offline, .offline, .pending, .token(token)], viewers: [.success("me")])
        _ = await s.run(try code())
        XCTAssertEqual(s.struggling.first(where: { $0 }), true)
        XCTAssertEqual(s.struggling.last, false)
        XCTAssertEqual(Array(s.struggling.prefix(3)), [true, false, false])
    }

    func testSixMissesGiveUp() async throws {
        let s = Script(Array(repeating: .offline, count: 6))
        let out = await s.run(try code())
        XCTAssertEqual(out, .failed("Cannot reach GitHub — check the connection and try again"))
    }

    func testSlowDownIsObeyed() async throws {
        let s = Script([.slowDown(11), .pending, .token(token)], viewers: [.success("me")])
        _ = await s.run(try code(interval: 5))
        XCTAssertEqual(Array(s.slept.prefix(3)), [5, 11, 11])
    }

    func testGitHubsRefusalsEndTheRun() async throws {
        let expired = await Script([.expired]).run(try code())
        XCTAssertEqual(expired, .failed("The code expired. Start again for a fresh one"))
        let denied = await Script([.denied]).run(try code())
        XCTAssertEqual(denied, .failed("You declined on GitHub"))
        let failed = await Script([.failed("bad client")]).run(try code())
        XCTAssertEqual(failed, .failed("bad client"))
    }

    func testTheCodeRunsOutOnTheClock() async throws {
        let s = Script([])
        let out = await s.run(try code(expiresIn: 20, interval: 5))
        XCTAssertEqual(out, .failed("The code expired. Start again for a fresh one"))
        XCTAssertEqual(s.slept.count, 4)
    }

    /// M-03: leaving the screen or starting again cancels the loop; a cancelled loop never comes
    /// back later with a token for somebody to store.
    func testACancelledRunHandsBackNothing() async throws {
        let s = Script([.pending, .token(token)], viewers: [.success("me")])
        s.cancelAfterSleeps = 1
        let out = await s.run(try code())
        XCTAssertEqual(out, .cancelled)
        XCTAssertEqual(s.viewerCalls, 0)
    }

    func testACancelledTaskStopsBeforeAskingWhoTheTokenIs() async throws {
        let c = try code()
        let task = Task { () -> DeviceSignIn.Outcome in
            withUnsafeCurrentTask { $0?.cancel() }
            return await DeviceSignIn.run(code: c, poll: { .token(GitHubAuth.Token(accessToken: "t")) },
                                          viewer: { _ in XCTFail("asked after cancel"); return "me" },
                                          sleep: { _ in }, now: { Date(timeIntervalSince1970: 0) })
        }
        let out = await task.value
        XCTAssertEqual(out, .cancelled)
    }

    // MARK: GitHub's answers (H-03, M-07)

    func transport(_ route: @escaping (String, String) -> (Int, Any)) -> (GitHubTransport, () -> [String]) {
        final class Calls: @unchecked Sendable { var list: [String] = [] }
        let calls = Calls()
        let t = GitHubTransport(repo: RepoRef(owner: "o", name: "r"), token: "t") { req in
            let path = String(req.url!.absoluteString.dropFirst("https://api.github.com".count))
            calls.list.append("\(req.httpMethod ?? "GET") \(path)")
            let (code, json) = route(req.httpMethod ?? "GET", path)
            return (try JSONSerialization.data(withJSONObject: json),
                    HTTPURLResponse(url: req.url!, statusCode: code, httpVersion: nil, headerFields: nil)!)
        }
        return (t, { calls.list })
    }

    func testTheCheckSaysWhetherTheRepositoryIsPublic() async {
        let (pub, _) = transport { _, _ in (200, ["private": false, "permissions": ["push": true]]) }
        let r1 = await pub.check()
        XCTAssertEqual(r1, .ok(canPush: true, isPublic: true))
        let (priv, _) = transport { _, _ in (200, ["private": true, "permissions": ["push": true]]) }
        let r2 = await priv.check()
        XCTAssertEqual(r2, .ok(canPush: true, isPublic: false))
        // Not said plainly: asked about rather than assumed private.
        let (unsaid, _) = transport { _, _ in (200, ["permissions": ["admin": true]]) }
        let r3 = await unsaid.check()
        XCTAssertEqual(r3, .ok(canPush: true, isPublic: true))
    }

    func testAnInvitationLooksThePersonUpFirst() async {
        let (t, calls) = transport { _, path in
            path == "/users/monalisa" ? (200, ["login": "MonaLisa", "name": "Mona Lisa Octocat"]) : (404, ["message": "Not Found"])
        }
        let r4 = await t.account("@monalisa")
        XCTAssertEqual(r4, .found(login: "MonaLisa", name: "Mona Lisa Octocat"))
        let r5 = await t.account("monalisz")
        XCTAssertEqual(r5, .noSuchPerson)
        let r6 = await t.account("mona lisa")
        XCTAssertEqual(r6, .failed(GitHubLogin.refusal))
        XCTAssertEqual(calls(), ["GET /users/monalisa", "GET /users/monalisz"], "a bad login never reaches GitHub")
    }

    func testABadLoginIsNeverInvited() async {
        let (t, calls) = transport { _, _ in (201, [:]) }
        let out = await t.invite("x/../../admin")
        XCTAssertEqual(out, .failed("That is not a GitHub login"))
        XCTAssertTrue(calls().isEmpty)
    }

    // MARK: removing a workspace (B-01)

    func dirs() throws -> (URL, URL) {
        let top = FileManager.default.temporaryDirectory.appendingPathComponent("removal-\(UUID().uuidString)")
        let root = top.appendingPathComponent("ws"), state = top.appendingPathComponent("sync")
        try FileManager.default.createDirectory(at: root.appendingPathComponent("pages"), withIntermediateDirectories: true)
        try FileManager.default.createDirectory(at: state, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: top) }
        return (root, state)
    }

    func write(_ text: String, _ path: String, in root: URL) throws {
        try Data(text.utf8).write(to: root.appendingPathComponent(path))
    }

    func agree(_ files: [String: String], in state: URL) throws {
        let base = SyncEngine.Base(commit: "c1", shas: files.mapValues { gitBlobSha(Data($0.utf8)) })
        try JSONEncoder().encode(base).write(to: state.appendingPathComponent("base.json"))
    }

    func testAWorkspaceThatNeverSyncedHasEverythingOnlyHere() throws {
        let (root, state) = try dirs()
        try write("- [ ] one", "pages/a.md", in: root)
        try write("{}", "manifest.json", in: root)
        let paths = WorkspaceRemoval.unpushedPaths(root: root, stateDir: state)
        XCTAssertEqual(paths, ["manifest.json", "pages/a.md"])
        XCTAssertEqual(WorkspaceRemoval.assess(unpushed: paths, connected: false), .onlyHere(changes: 2, connected: false))
    }

    func testAWorkspaceInStepWithItsRepositoryIsSafeToRemove() throws {
        let (root, state) = try dirs()
        try write("- [ ] one", "pages/a.md", in: root)
        try agree(["pages/a.md": "- [ ] one"], in: state)
        let paths = WorkspaceRemoval.unpushedPaths(root: root, stateDir: state)
        XCTAssertEqual(paths, [])
        XCTAssertEqual(WorkspaceRemoval.assess(unpushed: paths, connected: true), .safe)
        XCTAssertNil(WorkspaceRemoval.warning(.safe, slug: "o/r"))
    }

    /// The airplane-mode case: five tasks added since the last pass, and one page deleted.
    func testEditsAndDeletionsSinceTheLastSyncAreCounted() throws {
        let (root, state) = try dirs()
        try write("- [ ] one\n- [ ] two", "pages/a.md", in: root)
        try write("- [ ] new", "pages/new.md", in: root)
        try agree(["pages/a.md": "- [ ] one", "pages/gone.md": "x"], in: state)
        let paths = WorkspaceRemoval.unpushedPaths(root: root, stateDir: state)
        XCTAssertEqual(paths, ["pages/a.md", "pages/gone.md", "pages/new.md"])
        let verdict = WorkspaceRemoval.assess(unpushed: paths, connected: true)
        XCTAssertEqual(WorkspaceRemoval.warning(verdict, slug: "o/r"),
                       "3 changes exist only on this phone — they have not reached o/r yet. Removing now deletes them. Sync first to keep them.")
        XCTAssertEqual(WorkspaceRemoval.warning(.onlyHere(changes: 1, connected: false), slug: nil),
                       "1 change exists only on this phone, and this workspace is not connected to a repository. Removing it deletes them for good.")
    }
}
