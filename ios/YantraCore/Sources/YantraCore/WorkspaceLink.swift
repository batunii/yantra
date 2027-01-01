import Foundation

/// Joining a repository that may already hold a workspace — `data/sync/WorkspaceLinker.kt`.
///
/// The mistake this exists to prevent, in Android's own words: *"seeding cannot run on a machine
/// that is joining an existing workspace — the mistake that would otherwise give every new device
/// its own second Inbox."*
///
/// iOS reaches the same problem by a different road. It has no local git, so there is no clone to
/// skip: `AppGroup.openWorkspace` scaffolds and seeds a starter workspace the first time the app
/// runs, before anyone has connected anything. When that device is then pointed at a repository
/// that already has tasks, the ordinary merge sees two sets of pages with different ids and no
/// common ancestor, and — correctly, by its own rules — keeps both. The result is two Inboxes, two
/// Todays, two of everything, and both Inboxes claiming `system_key: inbox` so that
/// `node(systemKey:)` picks one arbitrarily.
///
/// The merge is not wrong. The question was asked too late.
public enum WorkspaceLink {

    /// What should happen when a device connects to a repository.
    public enum Decision: Equatable, Sendable {
        /// Take the repository's workspace as it stands. What is on this device is a starter set
        /// nobody has touched, so there is nothing to lose and everything to gain.
        case adopt
        /// Nothing is up there yet: this device is the first to arrive, so its workspace becomes
        /// the repository's.
        case push
        /// **Two real workspaces.** Not a refusal — a fork in the road, and one only the person can
        /// take. They may be two genuine sets of work, in which case merging would interleave them
        /// into something nobody wrote; or they may be the same work seen twice — your own
        /// repository, and a device that has been reinstalled since it last saw it. Those look
        /// identical from here and want opposite things, so this asks rather than guessing.
        case ask
    }

    /// Whether this workspace is still the untouched starter set.
    ///
    /// The test is the `device:` stamp, and it is exact rather than a heuristic: `WorkspaceSeeder`
    /// writes every page with no device, and `WorkspaceWriter` stamps one on **every** write. So a
    /// page carrying a device is a page a person caused, and a workspace with none has never been
    /// written to on this device — whatever it contains.
    ///
    /// Focus sessions count too. Someone who has run a timer but not yet edited a page has still
    /// done something this device would be throwing away.
    public static func isPristine(_ store: WorkspaceStore) -> Bool {
        if store.readPages().contains(where: { $0.device != nil }) { return false }
        if !FocusLedger.read(store).isEmpty { return false }
        return true
    }

    /// The decision, kept pure so the interesting part is testable without a network.
    public static func decide(localIsPristine: Bool, remoteHasWorkspace: Bool) -> Decision {
        switch (localIsPristine, remoteHasWorkspace) {
        case (_, false): return .push
        case (true, true): return .adopt
        case (false, true): return .ask
        }
    }

    /// Does a set of remote paths amount to a workspace, rather than an empty or unrelated branch?
    ///
    /// The manifest is the marker: every Yantra workspace has one, and nothing else writes it.
    public static func looksLikeAWorkspace(_ paths: some Collection<String>) -> Bool {
        paths.contains(WorkspaceStore.manifestPath)
    }
}

public extension SyncEngine {

    /// Takes the repository's workspace wholesale, discarding what is here.
    ///
    /// Every remote file is written locally and every local file the remote does not have is
    /// removed, so the device ends up holding exactly the repository's workspace and a base that
    /// says so. The next ordinary sync then has a common ancestor and behaves like any other.
    ///
    /// **This deletes local files**, which is why nothing calls it without either having checked
    /// `WorkspaceLink.isPristine` or having been told to by the person. Both are about what was here at
    /// that moment, which is `seen`: what `linkDecision` returned with its answer, or nil for what is
    /// here as this is called. Whatever was written since, in the seconds the fetch takes, is kept
    /// (`Adoption`), differs from the base, and goes up on the next pass.
    ///
    /// When it throws, what was here is here, and so is what was agreed with the last repository. Unless
    /// it throws `NotPutBack`: then, as when it is killed half way, there is some of each and no base.
    /// Its callers record the repository only once this has returned, and a pass with no base does not
    /// merge another Inbox, so nothing syncs the mixture and connecting again asks.
    func adoptRemote(replacing seen: [String: Data]? = nil) async throws -> SyncResult {
        var result = SyncResult()
        let before = try seen ?? localFiles()
        guard let remote = try await transport.head(branch: Self.branch) else {
            result.error = "there is no workspace up there to adopt"
            return result
        }

        // Everything is fetched **before** anything is written. Writing as it fetched meant a dropped
        // connection halfway left a workspace that was part starter set, part repository, and no base
        // to say so — and the next ordinary pass merged the two, which is the duplicate Inbox this
        // whole path exists to prevent.
        var files: [String: Data] = [:]
        for (path, sha) in remote.tree { files[path] = try await transport.blob(sha: sha) }
        // One hold of the lock, so that nothing is written between what is looked at and what is removed.
        let kept = try lock.withLock { () -> Bool in
            let now = try localFiles()
            let want = Adoption(before: before, now: now, theirs: files, workspaceId: store.id).result
            // Until all of it is in place, nothing may say what is here.
            let agreed = try? Data(contentsOf: baseFile)
            try dropBase()
            do {
                try AtomicFile.swap(now, for: want, under: store.root) {
                    try beforeBase()
                    try saveBase(commit: remote.commit, files: files)
                }
            } catch {
                try? dropBase()
                if let agreed, !(error is AtomicFile.NotPutBack) { try? AtomicFile.write(agreed, to: baseFile) }
                throw error
            }
            return want != files
        }
        result.pulled = true
        if kept { result.problems.append(Self.leftForNextPass) }
        return result
    }

    /// What connecting to this repository should do, asked before anything is written, and the files
    /// the answer is about: what `adoptRemote` may replace, and no more.
    func linkDecision() async throws -> (decision: WorkspaceLink.Decision, seen: [String: Data]) {
        let remote = try await transport.head(branch: Self.branch)
        let hasWorkspace = remote.map { WorkspaceLink.looksLikeAWorkspace($0.tree.keys) } ?? false
        // Read first: what is written after this is either seen by `isPristine` or differs from it.
        let here = try localFiles()
        let decision = WorkspaceLink.decide(localIsPristine: WorkspaceLink.isPristine(store),
                                            remoteHasWorkspace: hasWorkspace)
        return (decision, here)
    }
}

/// What a workspace holds once a repository has been adopted over it: the repository's files, and
/// whatever somebody wrote here while they were being fetched.
///
/// - A line added to the Inbox goes to the repository's Inbox, or there would be two of them.
/// - Any other page that was made or changed stays, with the pages it is on and everything they hold.
/// - A file both have gets the difference and not the whole: this device's `labels.json` is the
///   starter's, and putting it in place of everybody's would take their colours.
struct Adoption {
    let before: [String: Data], now: [String: Data], theirs: [String: Data]
    let workspaceId: String

    var result: [String: Data] {
        let changed = now.filter { before[$0.key] != $0.value }.map(\.key).sorted()
        if changed.isEmpty { return theirs }
        var want: [String: Data] = theirs
        for path in changed { if let data = shared(path) { want[path] = data } }

        // The pages only this device has, and for each thing one of them names, the page that does.
        var pages: [String: PageDoc] = [:], holder: [String: String] = [:]
        for (path, data) in now where theirs[path] == nil { if let p = Self.page(path, data) { pages[p.id] = p } }
        for page in pages.values { for line in page.blocks { for id in Self.owned(line) { holder[id] = page.id } } }
        // The Inbox and the like, here and there.
        var system: [String: String] = [:]
        for (path, data) in theirs { if let p = Self.page(path, data), let key = p.systemKey { system[key] = p.id } }
        let replaced = pages.values.reduce(into: [String: String]()) { out, p in out[p.id] = p.systemKey.flatMap { system[$0] } }

        var kept = Set<String>(), queue: [String] = []
        for path in changed where theirs[path] == nil && !Self.isShared(path) { queue.append(Self.stem(path)) }
        var fresh: [String: Set<Int>] = [:]
        for id in replaced.keys {
            let path = "pages/\(id).md", blocks: [Block] = pages[id]!.blocks
            let old: PageDoc? = before[path].flatMap { Self.page(path, $0) }
            let had: [String] = (old?.blocks ?? []).map(Self.said)
            let new: [Int] = Self.added(blocks.map(Self.said), to: had)
            fresh[id] = Set(new)
            for i in new { queue += Self.owned(blocks[i]) }
        }
        while let id = queue.popLast() {
            if replaced[id] != nil || !kept.insert(id).inserted { continue }
            queue += (pages[id]?.blocks ?? []).flatMap(Self.owned)
            if let up = holder[id] { queue.append(up) }
            if let up = pages[id]?.parent { queue.append(up) }
        }

        for (path, data) in now where theirs[path] == nil && !Self.isShared(path) && kept.contains(Self.stem(path)) {
            want[path] = Self.renamed(data, replaced)
        }
        for (id, there) in replaced {
            let mine = pages[id]!, path = "pages/\(there).md"
            let archived = Self.archive(id)
            if now[archived] != before[archived] {
                let new: [String] = Self.newLines(now[archived], since: before[archived])
                let all: [String] = Self.newLines(theirs[Self.archive(there)], since: nil) + new
                if !new.isEmpty { want[Self.archive(there)] = Data((all.joined(separator: "\n") + "\n").utf8) }
            }
            let carried: [Int] = mine.blocks.indices.filter { i in
                fresh[id]!.contains(i) || Self.owned(mine.blocks[i]).contains(where: kept.contains)
            }
            let lines: [Block] = Self.flush(mine.blocks, carried)
            guard !lines.isEmpty, var page = want[path].flatMap({ Self.page(path, $0) }) else { continue }
            page.blocks = WorkspaceWriter.arrivals(page.blocks, lines.map(\.strippingRaw))
            page.modifiedInstant = mine.modifiedInstant
            page.device = mine.device
            want[path] = Data(PageCodec.encode(page).utf8)
        }
        return want
    }

    /// Which of `now` are not in `had`, counted: a second line that says what one already said is new.
    private static func added(_ now: [String], to had: [String]) -> [Int] {
        var left: [String: Int] = [:]
        for line in had { left[line, default: 0] += 1 }
        return now.indices.filter { i in
            guard let n = left[now[i]], n > 0 else { return true }
            left[now[i]] = n - 1
            return false
        }
    }

    /// The lines at `carried`, each as far under the one it was under as that one came along, and flush
    /// left without it: after somebody else's last task, an indent would make it a child of that.
    private static func flush(_ lines: [Block], _ carried: [Int]) -> [Block] {
        var depth: [Int: Int] = [:]
        for i in carried {
            let up: Int? = lines[..<i].lastIndex { $0.indent < lines[i].indent }
            depth[i] = up.flatMap { depth[$0] }.map { $0 + 1 } ?? 0
        }
        return carried.map { lines[$0].withIndent(depth[$0]!) }
    }

    private static func archive(_ pageId: String) -> String { "archive/\(pageId).md" }

    /// The lines of an archive as `WorkspaceStore.archivedLines` reads them, without those of `old`.
    private static func newLines(_ data: Data?, since old: Data?) -> [String] {
        func read(_ d: Data?) -> [String] {
            guard let d else { return [] }
            return KText.readLines(WorkspaceStore.decodeText(d)).filter { !KText.isBlank($0) }
        }
        let lines = read(data)
        return added(lines, to: read(old)).map { lines[$0] }
    }

    /// Files that are one per workspace, or that the repository has too. Nil leaves the repository's.
    private func shared(_ path: String) -> Data? {
        let mine = now[path]!, had = before[path], remote = theirs[path]
        if ConflictResolver.isLog(path) {
            let old = Set(had.map { ConflictResolver.lines(ConflictResolver.text($0)) } ?? [])
            let new = ConflictResolver.lines(ConflictResolver.text(mine)).filter { !old.contains($0) }
            return new.isEmpty ? nil : ConflictResolver.mergeLog(Data(new.joined(separator: "\n").utf8), remote ?? Data())
        }
        switch path {
        case Self.labels:
            return added(mine, had, remote) { (l: LabelDef) in LabelCanon.key(l.name) }
        case Self.properties:
            return added(mine, had, remote) { (p: PropertyDef) in p.id }
        default:
            guard let remote, !path.hasPrefix(".yantra/") || path.contains("/smartlists/") else { return nil }
            return ConflictResolver.resolve(path: path, local: mine, remote: remote, base: had).bytes
        }
    }

    /// The repository's list, and after it what was put in this one since.
    private func added<T: Codable>(_ mine: Data, _ had: Data?, _ remote: Data?, key: (T) -> String) -> Data? {
        func read(_ d: Data?) -> [T]? { d.flatMap { try? JSONDecoder().decode([T].self, from: $0) } }
        // One that cannot be read is not written over.
        guard let there = remote == nil ? [] : read(remote), let here = read(mine) else { return nil }
        let known = Set((there + (read(had) ?? [])).map(key)), new = here.filter { !known.contains(key($0)) }
        return new.isEmpty ? nil : Data(FilterJSON.encode(there + new).utf8)
    }

    private static let labels = ".yantra/meta/labels.json", properties = ".yantra/meta/properties.json"
    private static func isShared(_ path: String) -> Bool {
        ConflictResolver.isLog(path) || path == labels || path == properties || path == WorkspaceStore.manifestPath
    }

    /// What a file is named after: a page, and the drawing, picture, rules or archive of the same name.
    private static func stem(_ path: String) -> String {
        let name = path.split(separator: "/").last.map(String.init) ?? path
        return name.lastIndex(of: ".").map { String(name[..<$0]) } ?? name
    }

    private static func page(_ path: String, _ data: Data) -> PageDoc? {
        guard path.hasPrefix("pages/"), path.hasSuffix(".md") else { return nil }
        var page = PageCodec.decode(WorkspaceStore.decodeText(data))
        page.id = stem(path)
        return page
    }

    private static func owned(_ line: Block) -> [String] {
        [WorkspaceWriter.ownName(line), line.picture.map { $0.hasSuffix(".jpg") ? String($0.dropLast(4)) : $0 }].compactMap { $0 }
    }

    private static func said(_ line: Block) -> String { PageCodec.encodeBlock(line.strippingRaw) }

    /// The same bytes, naming the repository's Inbox where they named this one. Ids are random, so one
    /// is found in no other sense.
    private static func renamed(_ data: Data, _ ids: [String: String]) -> Data {
        guard var text = String(data: data, encoding: .utf8) else { return data }
        for (old, new) in ids where text.contains(old) { text = text.replacingOccurrences(of: old, with: new) }
        return Data(text.utf8)
    }
}
