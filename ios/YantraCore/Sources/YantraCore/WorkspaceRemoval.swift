import Foundation

/// Whether taking a workspace off this device would lose anything.
///
/// **Here iOS is deliberately stricter than Android.** Android's `forgetWorkspace` deletes the
/// directory without looking, and its dialog promises "Its tasks stay in the repository" — true only
/// when the last sync got everything up. In airplane mode, or with a sign-in that has lapsed, or a
/// repository that refuses pushes, the tasks written since the last pass exist only in that
/// directory, and forgetting it deletes the only copy. So before removing, iOS compares the
/// workspace with the last tree both sides agreed on (the sync base) and, if anything differs, says
/// how much and offers to sync first.
public enum WorkspaceRemoval {
    public enum Verdict: Equatable {
        /// Everything here is already in the repository. Removing loses nothing.
        case safe
        /// This many files differ from what the repository was last seen to hold. `connected` says
        /// whether there is a repository to sync them to at all.
        case onlyHere(changes: Int, connected: Bool)
    }

    /// Paths whose bytes here differ from the sync base — added, edited or deleted since the last
    /// pass that reached the repository. Every file, when there has never been a pass.
    ///
    /// Reads only the disk: no network, no token, so it answers the same in airplane mode and after
    /// signing out, which are exactly the cases where it matters. What cannot be read is counted: it
    /// may be anything.
    public static func unpushedPaths(root: URL, stateDir: URL) -> [String] {
        let tree = SyncEngine.tree(under: root), local = tree.files.mapValues(gitBlobSha), unread = tree.unread.map(\.path)
        let baseFile = stateDir.appendingPathComponent("base.json")
        guard let data = try? Data(contentsOf: baseFile),
              let base = try? JSONDecoder().decode(SyncEngine.Base.self, from: data) else {
            return (local.keys + unread).sorted()
        }
        return Set(local.keys).union(base.shas.keys).filter { local[$0] != base.shas[$0] }.union(unread).sorted()
    }

    public static func assess(unpushed: [String], connected: Bool) -> Verdict {
        unpushed.isEmpty ? .safe : .onlyHere(changes: unpushed.count, connected: connected)
    }

    /// What the confirmation says, so the words are tested with the rule.
    public static func warning(_ verdict: Verdict, slug: String?) -> String? {
        guard case let .onlyHere(n, connected) = verdict else { return nil }
        let what = n == 1 ? "1 change exists" : "\(n) changes exist"
        if connected, let slug {
            return "\(what) only on this phone — they have not reached \(slug) yet. Removing now deletes them. Sync first to keep them."
        }
        return "\(what) only on this phone, and this workspace is not connected to a repository. Removing it deletes them for good."
    }
}
