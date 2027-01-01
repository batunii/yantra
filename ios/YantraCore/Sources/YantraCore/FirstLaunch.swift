import Foundation

/// Whether this launch is the first since the app was installed, and what goes if it is.
///
/// Deleting an app takes its files and its preferences and leaves its Keychain items, so the sign-in of
/// whoever had the phone before came back with a reinstall. The app leaves a file in its own container
/// to say it has run here. No file means a new install **or** an update from a version that never left
/// one, and only the second has anything of Yantra's lying about: a workspace is made at the first
/// launch, and signing in writes the login to the preferences. Any doubt is an update, because signing
/// somebody out for updating is the worse mistake.
///
/// A second file, `waiting`, says that there is an old sign-in still to be forgotten. It is only ever
/// left where there was nothing of Yantra's at all, so never for an update, and it goes when the old
/// sign-in does or when somebody signs in over it. Until then the sign-in is not to be used. The app's
/// own file outranks it: where the app has run, an extension that found nothing was mistaken.
/// - The share sheet can be used before the app is opened, and makes the workspace that would pass
///   for an update's. It says so first (`openedByAnExtension`).
/// - The Keychain can refuse, and by the next launch there is a workspace.
public struct FirstLaunch {
    public enum Verdict: Equatable { case seenBefore, update, newInstall }

    let marker: URL, waiting: URL
    private let used: () -> Bool

    /// `own` is the container only the app sees and `group` the one its extensions share; a build signed
    /// without the group has one for both, and its workspaces there. `domain` is the name `defaults`
    /// are kept under.
    public init(own: URL, group: URL, defaults: UserDefaults, domain: String) {
        marker = own.appendingPathComponent("installed")
        waiting = group.appendingPathComponent("forget-sign-in")
        let places = [own, group].map { $0.appendingPathComponent("workspaces") }
        used = {
            let fm = FileManager.default
            // There and not listable is there.
            for place in places where fm.fileExists(atPath: place.path) {
                if (try? fm.contentsOfDirectory(atPath: place.path))?.isEmpty != true { return true }
            }
            // The app's own keys, not the system's, which `dictionaryRepresentation` mixes in.
            if defaults.persistentDomain(forName: domain)?.isEmpty == false { return true }
            return ["github_login", "sync_repo"].contains { defaults.object(forKey: $0) != nil }
        }
    }

    /// The app's, once per launch and before anything reads the Keychain or opens a workspace. Calls
    /// `clear` on a new install, which says whether the old sign-in has gone; until it has, every
    /// launch asks again.
    ///
    /// `clear` comes before the marker: stopped between, the next launch finds the same and clears
    /// again, before anybody can have signed in. A marker that cannot be written (a full disk) does no
    /// harm either, since by the next launch there is a workspace.
    @discardableResult
    public func settle(clear: () -> Bool) -> Verdict {
        if hasRun { signedIn(); return .seenBefore }
        if !isWaiting, used() { leave(marker); return .update }
        if clear() { leave(marker); signedIn() } else { leave(waiting) }
        return .newInstall
    }

    /// An extension's, before it opens a workspace, which makes one where there is none.
    public func openedByAnExtension() { if !isWaiting, !used() { leave(waiting) } }

    /// Whether the sign-in in the Keychain is one to be forgotten, and not to be used.
    public var isWaiting: Bool { !hasRun && FileManager.default.fileExists(atPath: waiting.path) }

    /// Only the app can tell: an extension has a container of its own, where the file never is.
    private var hasRun: Bool { FileManager.default.fileExists(atPath: marker.path) }

    /// The old sign-in has gone, or a new one is in its place.
    public func signedIn() { try? FileManager.default.removeItem(at: waiting) }

    private func leave(_ file: URL) { try? AtomicFile.write(Data(), to: file) }
}
