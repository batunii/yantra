import Foundation
import Security
import YantraCore

/// Tokens in the Keychain, shared across the App Group, readable after first unlock so a background
/// refresh can sync with the screen locked — the iOS counterpart of Android's Keystore-sealed prefs.
public enum Keychain {
    static let service = "ie.shoonya.yantra"
    static let group = "group.ie.shoonya.yantra"

    /// In the place of what is there, so that one that cannot be put there (the Keychain refuses, a token
    /// being renewed) does not take the old one with it. False then.
    @discardableResult
    public static func set(_ data: Data, for key: String) -> Bool {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: key]
        let new: [String: Any] = [kSecValueData as String: data,
                                  kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly]
        let changed: OSStatus = SecItemUpdate(q as CFDictionary, new as CFDictionary)
        if changed != errSecItemNotFound { return changed == errSecSuccess }
        let item: [String: Any] = q.merging(new) { _, b in b }
        return SecItemAdd(item as CFDictionary, nil) == errSecSuccess
    }
    /// None while what is there is left from an earlier install.
    public static func get(_ key: String) -> Data? {
        if firstLaunch.isWaiting { return nil }
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: key,
                                kSecReturnData as String: true, kSecMatchLimit as String: kSecMatchLimitOne]
        var out: CFTypeRef?
        return SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess ? out as? Data : nil
    }
    public static func remove(_ key: String) {
        SecItemDelete([kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: key] as CFDictionary)
    }

    private static var firstLaunch: FirstLaunch {
        let own = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        return FirstLaunch(own: own, group: AppGroup.container, defaults: AppGroup.defaults, domain: AppGroup.id)
    }

    /// iOS keeps an app's Keychain items when the app is deleted, so the GitHub token came back with a
    /// reinstall. Called once per launch, by the app and before anything else: on the first launch
    /// after an install, every item of Yantra's goes. `FirstLaunch` decides, and someone who is only
    /// updating stays signed in.
    public static func forgetAfterReinstall() {
        let verdict = firstLaunch.settle {
            let all: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service]
            let status: OSStatus = SecItemDelete(all as CFDictionary)
            return status == errSecSuccess || status == errSecItemNotFound
        }
        if verdict != .seenBefore { Diagnostics.log("install", ["first": verdict == .newInstall]) }
    }

    /// An extension is about to open the workspaces, and may be the first of Yantra's to run here.
    static func extensionOpens() { firstLaunch.openedByAnExtension() }

    /// The signed-in account's token — `Credentials.ACCOUNT` on Android. The only thing Yantra has ever
    /// kept in the Keychain, so signing in leaves nothing of an earlier install's there.
    public static var accountToken: GitHubAuth.Token? {
        get { get("token:@account").flatMap { try? JSONDecoder().decode(GitHubAuth.Token.self, from: $0) } }
        set {
            if let t = newValue { store(t) } else { remove("token:@account") }
        }
    }

    /// False when the Keychain would not take it. What was there before is then still there.
    @discardableResult
    public static func store(_ token: GitHubAuth.Token) -> Bool {
        guard let d = try? JSONEncoder().encode(token), set(d, for: "token:@account") else { return false }
        firstLaunch.signedIn()
        return true
    }
}

/// Which repository the local workspace pushes to, and the last sync's outcome — device-local state.
public enum SyncSettings {
    /// The repository a given workspace pushes to.
    ///
    /// Keyed by workspace id, with the local workspace keeping the bare `sync_repo` key it has
    /// always had — an upgrade must not silently disconnect the one workspace everybody already
    /// has, and a key that changes shape between builds is exactly how that happens.
    public static func repo(for workspaceId: String) -> RepoRef? {
        AppGroup.defaults.string(forKey: repoKey(workspaceId)).flatMap(RepoRef.parse)
    }
    public static func setRepo(_ ref: RepoRef?, for workspaceId: String) {
        AppGroup.defaults.set(ref?.slug, forKey: repoKey(workspaceId))
    }
    private static func repoKey(_ id: String) -> String { id.isEmpty ? "sync_repo" : "sync_repo:\(id)" }

    /// The local workspace's repository — what the GitHub screen and every one-workspace caller mean.
    public static var repo: RepoRef? {
        get { repo(for: "") }
        set { setRepo(newValue, for: "") }
    }
    /// Which registration the stored credential came from.
    ///
    /// Kept beside the token because everything downstream depends on it: which client id renews
    /// it, whether it can create a repository, whether it needs installing somewhere before it can
    /// see anything, and which application page revokes it. A token whose method is forgotten is a
    /// token the app has to guess about, and both guesses are wrong half the time.
    public static var method: GitHubAuth.Method {
        get {
            AppGroup.defaults.string(forKey: GitHubAuth.methodKey)
                .flatMap(GitHubAuth.Method.init(rawValue:)) ?? .full
        }
        set { AppGroup.defaults.set(newValue.rawValue, forKey: GitHubAuth.methodKey) }
    }

    /// The token was made on GitHub and pasted here. `method` then reads `.full`, which is what Android's
    /// "no method" comes to: nothing to install first, and making a repository is at least tried.
    public static var isPasted: Bool { AppGroup.defaults.string(forKey: GitHubAuth.methodKey) == PastedToken.marker }

    /// Keeps a token GitHub has just named the owner of, and how it was come by: nil for one that was
    /// pasted, which has no refresh token, so nothing renews it. False, with nothing changed, when the
    /// Keychain would not take it.
    public static func signIn(_ token: GitHubAuth.Token, login who: String, with method: GitHubAuth.Method?) -> Bool {
        // The method first: it decides which client id renews this token, and a sync may ask at once.
        let before = AppGroup.defaults.string(forKey: GitHubAuth.methodKey)
        AppGroup.defaults.set(method?.rawValue ?? PastedToken.marker, forKey: GitHubAuth.methodKey)
        guard Keychain.store(token) else {
            AppGroup.defaults.set(before, forKey: GitHubAuth.methodKey)
            return false
        }
        login = who
        return true
    }

    public static var login: String? {
        get { AppGroup.defaults.string(forKey: "github_login") }
        set { AppGroup.defaults.set(newValue, forKey: "github_login") }
    }
    public static var lastStatus: String? {
        get { status(for: "") }
        set { setStatus(newValue, for: "") }
    }
    public static func status(for workspaceId: String) -> String? {
        AppGroup.defaults.string(forKey: statusKey(workspaceId))
    }
    public static func setStatus(_ s: String?, for workspaceId: String) {
        AppGroup.defaults.set(s, forKey: statusKey(workspaceId))
    }
    private static func statusKey(_ id: String) -> String { id.isEmpty ? "sync_last_status" : "sync_last_status:\(id)" }

    /// A token good for the next call, or why there is not one.
    ///
    /// A GitHub App issues user tokens that lapse after a few hours unless the App is registered
    /// with expiry switched off. Android already learned this the hard way — sync worked for an
    /// afternoon, then failed with "not authorized", and only signing in again fixed it, with
    /// nothing on screen saying why.
    public enum Credential: Equatable {
        case ok(String)
        /// Nobody is signed in, or the sign-in is scrap and only signing in again will fix it.
        case needsSignIn(String)
    }

    /// Renews the account token when it is close enough to lapsing to matter — **once**, however
    /// many callers ask at the same moment. See `TokenKeeper`: GitHub rotates the refresh token on
    /// every use, and two renewals racing spend it twice; the loser is refused, and a refusal signs
    /// the person out.
    ///
    /// Called before every sync pass, so it is cheap when there is nothing to do — a pasted personal
    /// token and a non-expiring App token both store no refresh token and return immediately with no
    /// request at all.
    public static func credential() async -> Credential {
        switch await keeper.credential() {
        case let .ok(t): return .ok(t)
        case let .needsSignIn(why): return .needsSignIn(why)
        }
    }

    private static let keeper = TokenKeeper(
        load: { Keychain.accountToken },
        save: { token in
            Keychain.accountToken = token
            // Refused, which is different from unreachable: the stored credential is scrap, and
            // keeping it would present a dead token on every sync while the screen still claimed
            // to be signed in.
            if token == nil { login = nil }
        },
        refresh: { token in await GitHubAuth.refresh(token, method) },
        note: { event in
            switch event {
            case .renewed: Diagnostics.log("token.renewed")
            case .couldNotAsk: Diagnostics.log("token.couldNotAsk")
            case let .refused(why): Diagnostics.log("token.refused", ["why": why])
            }
        })

    /// The access token alone, for a caller with nothing useful to do about the difference.
    public static func freshToken() async -> String? {
        if case let .ok(t) = await credential() { return t }
        return nil
    }

    /// Connects this device's own workspace to `repo`, deciding first whether to adopt or to push.
    ///
    /// The decision has to happen **before** the first merge, not during it. A device that seeded a
    /// starter workspace on first launch and is now joining a repository that already has one will,
    /// under the ordinary merge, keep both — two Inboxes, two Todays, both claiming the same system
    /// key. The merge is not wrong; it is being asked a question that should never have reached it.
    ///
    /// **The repository is recorded only once the answer is settled** — on a push, or on an adoption
    /// that worked. `.ask` hands the fork back with nothing written and nothing recorded: recording
    /// it first meant that backgrounding the app while the question was on screen ran an ordinary
    /// pass, which is the merge of both workspaces the question exists to prevent.
    public static func connect(store: WorkspaceStore, repo: RepoRef, message: String = "connect") async -> (WorkspaceLink.Decision, SyncResult) {
        guard case let .ok(token) = await credential() else {
            return (.push, SyncResult(error: "Sign in to sync"))
        }
        let engine = engine(store: store, repo: repo, token: token)
        return await SyncGate.shared.run(store.id) {
            let decision: WorkspaceLink.Decision, seen: [String: Data]
            do { (decision, seen) = try await engine.linkDecision() }
            catch { return (.push, SyncResult(error: SyncEngine.readable(error))) }

            switch decision {
            case .ask:
                return (.ask, SyncResult())
            case .adopt:
                var r = await adopt(engine, store: store, replacing: seen)
                if r.error == nil { setRepo(repo, for: store.id); r.pulled = true }
                return (.adopt, r)
            case .push:
                setRepo(repo, for: store.id)
                return (.push, await pass(engine, store: store, message: message))
            }
        }
    }

    /// Takes the repository as it stands, discarding this device's workspace, and connects to it —
    /// only ever because the person chose it after `.ask`, or because a new workspace is joining.
    public static func adoptRepository(store: WorkspaceStore, repo: RepoRef) async -> SyncResult {
        guard case let .ok(token) = await credential() else { return SyncResult(error: "Sign in to sync") }
        let engine = engine(store: store, repo: repo, token: token)
        return await SyncGate.shared.run(store.id) {
            let r = await adopt(engine, store: store)
            if r.error == nil { setRepo(repo, for: store.id) }
            return r
        }
    }

    private static func adopt(_ engine: SyncEngine, store: WorkspaceStore, replacing seen: [String: Data]? = nil) async -> SyncResult {
        do {
            let r = try await engine.adoptRemote(replacing: seen)
            setStatus(r.error.map { "Not synced: \($0)" } ?? "Joined the repository's tasks", for: store.id)
            return r
        } catch { return SyncResult(error: SyncEngine.readable(error)) }
    }

    /// The base snapshot a workspace merges against lives beside the workspace, one directory per
    /// workspace. Sharing one would have a second repository's tree treated as the first one's
    /// common ancestor, which is every file in both looking like a conflict.
    private static func engine(store: WorkspaceStore, repo: RepoRef, token: String) -> SyncEngine {
        SyncEngine(store: store, transport: GitHubTransport(repo: repo, token: token, login: login),
                   device: login ?? AppGroup.device,
                   stateDir: AppGroup.syncState(store.id))
    }

    /// One sync pass against the connected repository, if any.
    ///
    /// **One at a time per workspace, whoever asks** — the app's flushes, pull-to-sync, the
    /// background refresh, the sign-in and add-workspace screens all come through here, and a caller
    /// that arrives while a pass is running waits its turn rather than racing it. `repo` is for a
    /// workspace being linked, whose repository is not recorded until the link has worked.
    public static func syncNow(store: WorkspaceStore, repo explicit: RepoRef? = nil, message: String = "sync") async -> SyncResult {
        guard let repo = explicit ?? repo(for: store.id) else { return SyncResult(error: SyncError.noRemote.description) }
        let token: String
        switch await credential() {
        case let .ok(t): token = t
        // Said in the words GitHub used, because "sign in again" with no reason is the failure this
        // whole path exists to stop repeating.
        case let .needsSignIn(why):
            setStatus("Not synced: \(why)", for: store.id)
            Diagnostics.log("sync.needsSignIn", ["why": why])
            return SyncResult(error: "\(why) — sign in again")
        }
        let engine = engine(store: store, repo: repo, token: token)
        return await SyncGate.shared.run(store.id) { await pass(engine, store: store, message: message) }
    }

    /// The pass itself. Callers hold the gate.
    private static func pass(_ engine: SyncEngine, store: WorkspaceStore, message: String) async -> SyncResult {
        let began = Date()
        let result = await engine.sync(message: message)
        // The single most useful line in a week of logs: what a pass did, and what it cost. A sync
        // that silently stopped happening on Thursday is invisible without it.
        Diagnostics.log("sync.pass", [
            "workspace": store.id.isEmpty ? "local" : store.id,
            "reason": message,
            "seconds": Int(Date().timeIntervalSince(began) * 1000) / 1000,
            "pushed": result.pushed, "pulled": result.pulled,
            "conflicts": result.conflicts.count,
            "error": result.error ?? "",
        ])
        setStatus(result.error.map { "Not synced: \($0)" } ?? (result.conflicts.isEmpty ? (result.pushed || result.pulled ? "Synced" : "Nothing to sync")
                                                                    : "Synced · \(result.conflicts.count) conflict\(result.conflicts.count == 1 ? "" : "s") resolved"),
                  for: store.id)
        return result
    }
}
