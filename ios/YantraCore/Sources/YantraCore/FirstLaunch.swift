import Foundation

/// Whether this launch is the first since the app was installed, and what goes if it is.
///
/// Deleting an app takes its files and its preferences and leaves its Keychain items, so the sign-in of
/// whoever had the phone before came back with a reinstall. The app leaves a file in its own container
/// to say it has run here. No file means a new install **or** an update from a version that never left
/// one, and only the second has anything of Yantra's lying about: a workspace is made at the first
/// launch, and signing in writes the login to the preferences. Any doubt is an update, because signing
/// somebody out for updating is the worse mistake.
public enum FirstLaunch {
    public enum Verdict: Equatable { case seenBefore, update, newInstall }

    /// Calls `clear` on a new install only, then leaves the marker. `workspaces` are the directories a
    /// workspace may be in; `defaults` the keys in the app's own preferences.
    ///
    /// `clear` comes first: if this is stopped between, the next launch finds the same and clears again,
    /// before anybody can have signed in. A marker that cannot be written (a full disk) does no harm
    /// either, since by the next launch there is a workspace.
    @discardableResult
    public static func settle(marker: URL, workspaces: [URL], defaults: Set<String>, clear: () -> Void) -> Verdict {
        let fm = FileManager.default
        if fm.fileExists(atPath: marker.path) { return .seenBefore }
        // There and not listable is there.
        let used = workspaces.contains { fm.fileExists(atPath: $0.path) && (try? fm.contentsOfDirectory(atPath: $0.path))?.isEmpty != true }
        let verdict: Verdict = used || !defaults.isEmpty ? .update : .newInstall
        if verdict == .newInstall { clear() }
        try? AtomicFile.write(Data(), to: marker)
        return verdict
    }
}
