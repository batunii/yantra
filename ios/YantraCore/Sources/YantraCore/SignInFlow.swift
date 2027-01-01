import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// A GitHub login, as GitHub allows one: letters, digits and single hyphens, 1 to 39 characters,
/// not starting with a hyphen — the same shape `CaptureParse.assigneeRe` reads back out of a line.
///
/// Typed logins end up in two places that both break on anything else: a task line (`@john smith`
/// reads back as a title ending "@john" and nobody assigned) and a URL path (`PUT
/// /repos/o/r/collaborators/<login>`). So both go through here first.
public enum GitHubLogin {
    /// The login with a leading `@` and surrounding spaces taken off, or nil when it cannot be one.
    public static func clean(_ typed: String) -> String? {
        var s = typed.trimmingCharacters(in: .whitespacesAndNewlines)
        while s.hasPrefix("@") { s.removeFirst() }
        guard (1...39).contains(s.count), let first = s.unicodeScalars.first,
              first != "-" else { return nil }
        let allowed = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-")
        guard s.unicodeScalars.allSatisfy(allowed.contains) else { return nil }
        return s
    }

    /// Why a typed login was refused, in words for the person who typed it.
    public static let refusal = "A GitHub login is letters, numbers and hyphens, with no spaces — up to 39 of them."
}

public extension GitHubAuth {
    /// The page GitHub's device-code answer says to open, **only** if it is GitHub's own.
    ///
    /// The answer arrives over TLS from github.com, so this is a second lock rather than the first
    /// one; but the page it names is where somebody types their GitHub password, and that page is
    /// opened from inside the app. Anything that is not `https://github.com/…` is refused rather than
    /// shown.
    static func verificationURL(_ code: DeviceCode) -> URL? {
        guard let url = URL(string: code.verificationUri), url.scheme?.lowercased() == "https",
              url.host?.lowercased() == "github.com", url.user == nil, url.password == nil else { return nil }
        return url
    }
}

public extension GitHubTransport {
    /// What GitHub knows about a login, asked before somebody is invited by it.
    enum Account: Equatable {
        case found(login: String, name: String?)
        case noSuchPerson
        case failed(String)
    }

    /// `GET /users/<login>` — so an invitation names the person it is about to reach, and a
    /// one-letter typo shows up as somebody else's name rather than as an invitation sent.
    func account(_ login: String) async -> Account {
        guard let name = GitHubLogin.clean(login) else { return .failed(GitHubLogin.refusal) }
        do {
            let (code, data) = try await request("GET", "/users/\(name)")
            switch code {
            case 200:
                let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
                let real = (obj["name"] as? String).flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 }
                return .found(login: (obj["login"] as? String) ?? name, name: real)
            case 404: return .noSuchPerson
            default: return .failed("GitHub returned \(code)")
            }
        } catch {
            return .failed(error.localizedDescription)
        }
    }
}

/// The device flow's waiting half: poll until GitHub answers, then find out who the token belongs
/// to — `SignInScreen`'s `LaunchedEffect(stage)` on Android, lifted out of the view so its outcomes
/// can be tested without a screen.
///
/// **Nothing is stored here.** The caller stores the token only on `.signedIn`, which comes only
/// after GitHub has said whose it is. Storing first (the old order) meant a dropped connection
/// between the poll and `/user` left a live token in the Keychain with no login beside it — and the
/// screen hides Sign out when there is no login, so there was no way to delete it from the app.
public enum DeviceSignIn {
    public enum Outcome: Equatable {
        case signedIn(GitHubAuth.Token, login: String)
        case failed(String)
        /// The person left or started again. Nothing is said and nothing is stored.
        case cancelled
    }

    /// Two misses before saying anything, six before giving up — Android's
    /// `QUIET_OFFLINE_POLLS` and `MAX_OFFLINE_POLLS`.
    public static let quietMisses = 2
    public static let maxMisses = 6
    /// How many times `/user` is asked when the network, not GitHub, is what failed.
    public static let viewerTries = 3

    /// - Parameters:
    ///   - poll: one exchange attempt with GitHub.
    ///   - viewer: the login a token belongs to. **Throws** when GitHub could not be reached (asked
    ///     again), and returns nil when GitHub answered and would not accept the token (not asked again).
    ///   - sleep: waits that many seconds; throwing (a cancelled task) ends the run as `.cancelled`.
    ///   - struggling: true once polls have missed twice in a row, false once one gets through.
    ///   - isolation: the caller's actor. The loop and every closure run there, so a screen on the
    ///     main actor can pass closures that touch its own state.
    public static func run(code: GitHubAuth.DeviceCode,
                           poll: () async -> GitHubAuth.Poll,
                           viewer: (String) async throws -> String?,
                           sleep: (Int) async throws -> Void = { try await Task.sleep(nanoseconds: UInt64(max($0, 0)) * 1_000_000_000) },
                           now: () -> Date = Date.init,
                           struggling: (Bool) -> Void = { _ in },
                           isolation: isolated (any Actor)? = #isolation) async -> Outcome {
        var interval = code.interval, offline = 0
        // Real elapsed time, as Android counts it: the app is suspended while the person is on
        // GitHub's page, so a count of intervals would think far less time had passed than had.
        let deadline = now().addingTimeInterval(TimeInterval(code.expiresIn))
        while now() < deadline {
            do { try await sleep(interval) } catch { return .cancelled }
            if Task.isCancelled { return .cancelled }
            switch await poll() {
            case .pending:
                offline = 0; struggling(false)
            case let .slowDown(i):
                // GitHub sets the floor and we take it.
                interval = i; offline = 0; struggling(false)
            case .offline:
                offline += 1
                if offline >= maxMisses { return .failed("Cannot reach GitHub — check the connection and try again") }
                if offline >= quietMisses { struggling(true) }
            case .expired: return .failed("The code expired. Start again for a fresh one")
            case .denied: return .failed("You declined on GitHub")
            case let .failed(why): return .failed(why)
            case let .token(token):
                struggling(false)
                if Task.isCancelled { return .cancelled }
                for attempt in 1...viewerTries {
                    do {
                        guard let login = try await viewer(token.accessToken), !login.isEmpty else {
                            return .failed("GitHub gave us a token it then would not accept")
                        }
                        if Task.isCancelled { return .cancelled }
                        return .signedIn(token, login: login)
                    } catch {
                        if attempt == viewerTries { break }
                        do { try await sleep(2) } catch { return .cancelled }
                    }
                }
                return .failed("Approved on GitHub, but the connection dropped before Yantra could finish. Start again — nothing was kept.")
            }
        }
        return .failed("The code expired. Start again for a fresh one")
    }
}

extension GitHubTransport {
    /// Whose token it was, in the body of `GET /user`. Empty when it does not say.
    static func login(in data: Data) -> String {
        (try? JSONSerialization.jsonObject(with: data) as? [String: Any])?["login"] as? String ?? ""
    }
}

/// A token on the phone with no login beside it, which earlier builds left when `/user` failed straight
/// after the poll. The screen hides Sign out without a login, so GitHub is asked whose it is.
public enum OrphanToken {
    public enum Outcome: Equatable {
        /// Nothing to do, no answer, or the person signed in meanwhile. Change nothing.
        case leave
        case belongs(to: String)
        /// GitHub refused this token, and it is still the one that is there.
        case remove
    }

    /// `token` is read again after the answer. The answer can take half a minute, and is about the token
    /// that was asked about: one stored in the meantime is not this one's to name or to remove.
    public static func settle(token: () -> GitHubAuth.Token?, signedIn: () -> Bool, http: GitHubTransport.HTTP? = nil,
                              isolation: isolated (any Actor)? = #isolation) async -> Outcome {
        guard !signedIn(), let asked = token() else { return .leave }
        let nobody = RepoRef(owner: "x", name: "x")
        let github = http.map { GitHubTransport(repo: nobody, token: asked.accessToken, http: $0) }
            ?? GitHubTransport(repo: nobody, token: asked.accessToken)
        guard let (code, data) = try? await github.request("GET", "/user"), !signedIn(), token() == asked else { return .leave }
        if code == 401 { return .remove }
        let login = code == 200 ? GitHubTransport.login(in: data) : ""
        return login.isEmpty ? .leave : .belongs(to: login)
    }
}

/// The other way in: an access token made on GitHub and pasted here (`Credentials.paste` on Android).
///
/// As with `DeviceSignIn`, nothing is stored here: the caller stores the token on `.signedIn` alone, which
/// comes only after GitHub has said whose it is. No sentence here repeats what was typed.
public enum PastedToken {
    public enum Outcome: Equatable {
        case signedIn(GitHubAuth.Token, login: String)
        case failed(String)
        case cancelled
    }

    /// What `GitHubAuth.methodKey` holds for one. Not a `Method`: it came from neither registration, so
    /// there is nothing to install, nothing to renew and no application page to revoke it on.
    public static let marker = "pasted"
    public static let makeURL = URL(string: "https://github.com/settings/personal-access-tokens/new")!
    /// Where its owner deletes it.
    public static let manageURL = URL(string: "https://github.com/settings/personal-access-tokens")!

    /// The token without the spaces and line ends copied around it, or nil when it cannot be one. It goes
    /// into a request header, where a line break in the middle would start another.
    public static func clean(_ typed: String) -> String? {
        let s = typed.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !s.isEmpty, s.unicodeScalars.allSatisfy({ (0x21...0x7E).contains($0.value) }) else { return nil }
        return s
    }

    /// Asks GitHub whose it is. Refused and not reached are two answers: a tunnel is no fault of the token.
    public static func check(_ typed: String, http: GitHubTransport.HTTP? = nil) async -> Outcome {
        guard let token = clean(typed) else { return .failed("That is not a token — it has a space or a letter in it that no token has") }
        let nobody = RepoRef(owner: "x", name: "x")
        let github = http.map { GitHubTransport(repo: nobody, token: token, http: $0) } ?? GitHubTransport(repo: nobody, token: token)
        do {
            let (code, data) = try await github.request("GET", "/user")
            if Task.isCancelled { return .cancelled }
            switch code {
            case 200:
                let login = GitHubTransport.login(in: data)
                return login.isEmpty ? .failed("GitHub did not say whose token that is") : .signedIn(GitHubAuth.Token(accessToken: token), login: login)
            case 401: return .failed("GitHub rejected that token")
            default: return .failed("GitHub returned \(code) — try again in a while")
            }
        } catch {
            return Task.isCancelled ? .cancelled : .failed("Cannot reach GitHub — check the connection and try again")
        }
    }
}
