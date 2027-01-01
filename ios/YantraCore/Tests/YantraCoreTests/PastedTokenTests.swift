import XCTest
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
@testable import YantraCore

/// W3: signing in with a token made on GitHub. Every token here is made up, and GitHub is a closure.
final class PastedTokenTests: XCTestCase {
    private final class Asked: @unchecked Sendable { var requests: [URLRequest] = [] }
    private let made = "github_pat_madeUp_123"

    private func check(_ typed: String, _ code: Int, _ body: String = "{}", _ asked: Asked = Asked()) async -> PastedToken.Outcome {
        await PastedToken.check(typed) { req in
            asked.requests.append(req)
            return (Data(body.utf8), HTTPURLResponse(url: req.url!, statusCode: code, httpVersion: nil, headerFields: nil)!)
        }
    }

    func testAGoodOneIsAskedAboutOnceAndNeverInTheAddress() async {
        let asked = Asked()
        let got = await check("  \(made)\n", 200, #"{"login":"tester","id":7}"#, asked)
        XCTAssertEqual(got, .signedIn(GitHubAuth.Token(accessToken: made), login: "tester"))
        XCTAssertEqual(asked.requests.map { $0.url?.absoluteString }, ["https://api.github.com/user"])
        XCTAssertEqual(asked.requests.first?.value(forHTTPHeaderField: "Authorization"), "Bearer \(made)")
        XCTAssertFalse(GitHubAuth.Token(accessToken: made).needsRenewal, "nothing can renew it")
    }

    func testRefusedAndNotReachedAreTwoAnswers() async {
        let refused = await check(made, 401)
        XCTAssertEqual(refused, .failed("GitHub rejected that token"))
        let down = await check(made, 503)
        XCTAssertEqual(down, .failed("GitHub returned 503 — try again in a while"))
        let limited = await check(made, 403)
        XCTAssertEqual(limited, .failed("GitHub returned 403 — try again in a while"))
        let nobody = await check(made, 200, "{}")
        XCTAssertEqual(nobody, .failed("GitHub did not say whose token that is"))
        let offline = await PastedToken.check(made) { _ in throw URLError(.notConnectedToInternet) }
        XCTAssertEqual(offline, .failed("Cannot reach GitHub — check the connection and try again"))
    }

    /// A line break inside would start a header of its own. GitHub is not asked, and the words do not repeat it.
    func testWhatCannotBeATokenIsNotSent() async {
        for typed in ["", "  \n", "two words", "abc\r\nX-Other: 1", "tökén"] {
            let asked = Asked()
            guard case let .failed(why) = await check(typed, 200, #"{"login":"tester"}"#, asked) else { XCTFail(typed); continue }
            XCTAssertTrue(asked.requests.isEmpty, typed)
            XCTAssertFalse(why.contains("X-Other") || why.contains("two words"))
        }
    }

    /// Left while GitHub was being asked: nothing to store.
    func testLeavingTheScreenKeepsNothing() async {
        let task = Task { () -> PastedToken.Outcome in
            await PastedToken.check("github_pat_madeUp") { req in
                withUnsafeCurrentTask { $0?.cancel() }
                return (Data(#"{"login":"tester"}"#.utf8), HTTPURLResponse(url: req.url!, statusCode: 200, httpVersion: nil, headerFields: nil)!)
            }
        }
        let got = await task.value
        XCTAssertEqual(got, .cancelled)
    }

    /// It is not one of the two sign-ins, so nothing may take it for one.
    func testItIsNeitherOfTheTwoSignIns() {
        XCTAssertNil(GitHubAuth.Method(rawValue: PastedToken.marker))
    }

    // MARK: a token with no login beside it

    /// Asks about `old` while `during` happens, and says what came of it.
    @MainActor private func settle(_ code: Int, _ body: String = "{}", signedIn: @escaping () -> Bool = { false },
                                   during: @escaping @Sendable () -> Void = {}, token: @escaping () -> GitHubAuth.Token?) async -> OrphanToken.Outcome {
        await OrphanToken.settle(token: token, signedIn: signedIn, http: { req in
            during()
            return (Data(body.utf8), HTTPURLResponse(url: req.url!, statusCode: code, httpVersion: nil, headerFields: nil)!)
        })
    }

    private final class Kept: @unchecked Sendable { var token: GitHubAuth.Token?; init(_ t: String) { token = .init(accessToken: t) } }

    /// The answer about the old one comes after a good one was stored. It is not about the good one.
    @MainActor func testAnAnswerThatComesLateIsNotAboutTheTokenStoredMeanwhile() async {
        let kept = Kept("old")
        let refused = await settle(401, during: { kept.token = .init(accessToken: "new") }, token: { kept.token })
        XCTAssertEqual(refused, .leave)
        kept.token = .init(accessToken: "old")
        let named = await settle(200, #"{"login":"before"}"#, during: { kept.token = .init(accessToken: "new") }, token: { kept.token })
        XCTAssertEqual(named, .leave, "nor is its owner")
        final class Flag: @unchecked Sendable { var on = false }
        let signed = Flag()
        kept.token = .init(accessToken: "old")
        let late = await settle(401, signedIn: { signed.on }, during: { signed.on = true }, token: { kept.token })
        XCTAssertEqual(late, .leave, "signed in meanwhile")
    }

    @MainActor func testOnlyARefusalRemovesIt() async {
        let kept = Kept("old")
        let refused = await settle(401, token: { kept.token })
        XCTAssertEqual(refused, .remove)
        let named = await settle(200, #"{"login":"tester"}"#, token: { kept.token })
        XCTAssertEqual(named, .belongs(to: "tester"))
        for code in [403, 500, 503] {
            let unclear = await settle(code, token: { kept.token })
            XCTAssertEqual(unclear, .leave, "\(code) says nothing about the token")
        }
        let nothing = await settle(401, token: { nil })
        XCTAssertEqual(nothing, .leave)
    }

    /// The same of a renewal: one that ends after the person signed in again, or out, changes nothing.
    func testARenewalThatEndsLateDoesNotReplaceTheTokenStoredMeanwhile() async {
        for after in [GitHubAuth.Token(accessToken: "pasted"), nil] {
            let kept = Kept("old")
            kept.token?.refreshToken = "r"
            let keeper = TokenKeeper(load: { kept.token }, save: { kept.token = $0 }, refresh: { _ in
                kept.token = after
                return .renewed(GitHubAuth.Token(accessToken: "renewed", refreshToken: "r2"))
            })
            let got = await keeper.credential()
            XCTAssertEqual(kept.token, after)
            XCTAssertEqual(got, after.map { .ok($0.accessToken) } ?? .needsSignIn("Sign in to sync"))
        }
    }
}
