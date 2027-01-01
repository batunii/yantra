import XCTest
@testable import YantraCore

/// The sign-in does not come back with a reinstall, and an update never signs anybody out.
///
/// With a real preferences suite and real directories, since what counts as used is the whole of it.
final class FirstLaunchTests: XCTestCase {
    private let fm = FileManager.default
    private var phone: URL!
    private var suite = ""
    private var token: String?
    private var keychainRefuses = false
    private var own: URL { phone.appendingPathComponent("app/Application Support") }
    private var group: URL { phone.appendingPathComponent("group") }

    override func setUp() { install(); token = "gho_kept"; keychainRefuses = false }
    override func tearDown() { uninstall() }

    /// The containers and the preferences go with the app, and the Keychain does not.
    private func uninstall() {
        try? fm.removeItem(at: phone)
        UserDefaults(suiteName: suite)?.removePersistentDomain(forName: suite)
    }
    private func install() {
        phone = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        suite = "test.\(UUID().uuidString)"
    }
    private var defaults: UserDefaults { UserDefaults(suiteName: suite)! }
    private var first: FirstLaunch { FirstLaunch(own: own, group: group, defaults: defaults, domain: suite) }

    private func launch() -> FirstLaunch.Verdict {
        first.settle { if keychainRefuses { return false }; token = nil; return true }
    }
    private func makeWorkspace(in place: URL) { WorkspaceStore(root: place.appendingPathComponent("workspaces/local")).scaffold(name: "Personal", now: 0) }
    private func share() { first.openedByAnExtension(); makeWorkspace(in: group) }
    private func signIn(_ new: String) { token = new; first.signedIn() }
    /// What the app reads: nothing while an old sign-in waits to be forgotten.
    private var usable: String? { first.isWaiting ? nil : token }

    func testTheFirstLaunchAfterAReinstallForgetsTheSignInAndLaterOnesDoNot() {
        XCTAssertEqual(launch(), .newInstall)
        XCTAssertNil(token)
        signIn("gho_new")
        XCTAssertEqual(launch(), .seenBefore)
        makeWorkspace(in: group)
        defaults.set("someone", forKey: "github_login")
        XCTAssertEqual(launch(), .seenBefore)
        XCTAssertEqual(usable, "gho_new")
        uninstall(); install()
        XCTAssertEqual(launch(), .newInstall)
        XCTAssertNil(token)
    }

    func testAnUpdateFromAVersionThatLeftNoMarkerStaysSignedIn() {
        let evidence: [(String, () -> Void)] = [
            ("group", { self.makeWorkspace(in: self.group) }),
            ("own", { self.makeWorkspace(in: self.own) }),
            ("login", { self.defaults.set("someone", forKey: "github_login") }),
            ("any preference", { self.defaults.set("due", forKey: "task_order") }),
        ]
        for (what, leave) in evidence {
            for widgetFirst in [false, true] {
                uninstall(); install(); leave()
                // The new version's widgets can run before the new version has been opened.
                if widgetFirst { first.openedByAnExtension() }
                XCTAssertEqual(usable, "gho_kept", what)
                XCTAssertEqual(launch(), .update, what)
                XCTAssertEqual(launch(), .seenBefore, what)
                XCTAssertEqual(usable, "gho_kept", what)
            }
        }
    }

    func testAnEmptyDirectoryIsNotAWorkspace() throws {
        try fm.createDirectory(at: group.appendingPathComponent("workspaces"), withIntermediateDirectories: true)
        XCTAssertEqual(launch(), .newInstall)
    }

    /// The marker could not be written. By the next launch the app has made its workspace.
    func testAFullDiskDoesNotSignAnybodyOutLater() throws {
        try fm.createDirectory(at: phone, withIntermediateDirectories: true)
        try Data().write(to: phone.appendingPathComponent("app"))      // a file where the container should be
        XCTAssertEqual(launch(), .newInstall)
        signIn("gho_new")
        makeWorkspace(in: group)
        XCTAssertEqual(launch(), .update)
        XCTAssertEqual(usable, "gho_new")
    }

    /// Shared to before it was ever opened: the workspace there is the share sheet's.
    func testAWorkspaceTheShareSheetMadeIsNotAnUpdate() {
        share()
        XCTAssertNil(usable, "the old sign-in is not the share sheet's either")
        share()
        defaults.set("x", forKey: "last_focus_node")
        XCTAssertEqual(launch(), .newInstall)
        XCTAssertNil(token)
        signIn("gho_new")
        XCTAssertEqual(launch(), .seenBefore)
        share()
        XCTAssertEqual(launch(), .seenBefore)
        XCTAssertEqual(usable, "gho_new")
    }

    func testASignInTheKeychainWouldNotDeleteIsNotUsedAndIsDeletedNextTime() {
        keychainRefuses = true
        XCTAssertEqual(launch(), .newInstall)
        XCTAssertNil(usable)
        makeWorkspace(in: group)
        XCTAssertEqual(launch(), .newInstall)
        XCTAssertNil(usable)
        keychainRefuses = false
        XCTAssertEqual(launch(), .newInstall)
        XCTAssertNil(token)
        XCTAssertFalse(first.isWaiting)
        XCTAssertEqual(launch(), .seenBefore)
    }

    func testSomebodyWhoSignedInMeanwhileStaysSignedIn() {
        keychainRefuses = true
        XCTAssertEqual(launch(), .newInstall)
        makeWorkspace(in: group)
        signIn("gho_new")
        keychainRefuses = false
        XCTAssertEqual(launch(), .update)
        XCTAssertEqual(usable, "gho_new")
    }

    /// The app has run here, whatever an extension made of it while a folder was away.
    func testTheNoteOfAnExtensionDoesNotOutrankTheAppsOwnMarker() {
        XCTAssertEqual(launch(), .newInstall)
        signIn("gho_new")
        first.openedByAnExtension()
        XCTAssertEqual(usable, "gho_new", "nor while the app is running")
        XCTAssertEqual(launch(), .seenBefore)
        XCTAssertEqual(usable, "gho_new")
        XCTAssertEqual(token, "gho_new")
        XCTAssertFalse(fm.fileExists(atPath: group.appendingPathComponent("forget-sign-in").path))
    }

    /// The share sheet came first, and then the Keychain refused.
    func testAWorkspaceTheShareSheetMadeAndAKeychainThatRefuses() {
        share()
        keychainRefuses = true
        for _ in 0..<2 {
            XCTAssertEqual(launch(), .newInstall)
            XCTAssertNil(usable)
        }
        keychainRefuses = false
        XCTAssertEqual(launch(), .newInstall)
        XCTAssertNil(token)
        XCTAssertEqual(launch(), .seenBefore)
    }
}
