import XCTest
@testable import YantraCore

/// The sign-in does not come back with a reinstall, and an update never signs anybody out.
final class FirstLaunchTests: XCTestCase {
    private var phone: URL!
    private var marker: URL { phone.appendingPathComponent("app/Application Support/installed") }
    private var group: URL { phone.appendingPathComponent("group/workspaces") }
    private var own: URL { phone.appendingPathComponent("app/Application Support/workspaces") }
    private var token: String?

    override func setUp() { phone = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString); token = "gho_kept" }
    override func tearDown() { try? FileManager.default.removeItem(at: phone) }

    private func launch(defaults: Set<String> = []) -> FirstLaunch.Verdict {
        FirstLaunch.settle(marker: marker, workspaces: [own, group], defaults: defaults) { token = nil }
    }
    private func makeWorkspace(in place: URL) { WorkspaceStore(root: place.appendingPathComponent("local")).scaffold(name: "Personal", now: 0) }

    func testTheFirstLaunchAfterAReinstallForgetsTheSignInAndLaterOnesDoNot() {
        XCTAssertEqual(launch(), .newInstall)
        XCTAssertNil(token)
        token = "gho_new"
        XCTAssertEqual(launch(), .seenBefore)
        makeWorkspace(in: group)
        XCTAssertEqual(launch(defaults: ["github_login"]), .seenBefore)
        XCTAssertEqual(token, "gho_new")
        // Deleted and installed again: the container is new and the Keychain is not.
        try? FileManager.default.removeItem(at: phone)
        XCTAssertEqual(launch(), .newInstall)
        XCTAssertNil(token)
    }

    func testAnUpdateFromAVersionThatLeftNoMarkerStaysSignedIn() {
        for evidence in ["group", "own", "defaults"] {
            try? FileManager.default.removeItem(at: phone)
            if evidence == "group" { makeWorkspace(in: group) }
            if evidence == "own" { makeWorkspace(in: own) }
            XCTAssertEqual(launch(defaults: evidence == "defaults" ? ["github_login"] : []), .update, evidence)
            XCTAssertEqual(launch(), .seenBefore, evidence)
            XCTAssertEqual(token, "gho_kept", evidence)
        }
    }

    func testAnEmptyDirectoryIsNotAWorkspace() throws {
        try FileManager.default.createDirectory(at: group, withIntermediateDirectories: true)
        XCTAssertEqual(launch(), .newInstall)
    }

    /// The marker could not be written. By the next launch the app has made its workspace.
    func testAFullDiskDoesNotSignAnybodyOutLater() throws {
        try FileManager.default.createDirectory(at: phone, withIntermediateDirectories: true)
        try Data().write(to: phone.appendingPathComponent("app"))      // a file where the container should be
        XCTAssertEqual(launch(), .newInstall)
        token = "gho_new"
        makeWorkspace(in: group)
        XCTAssertEqual(launch(), .update)
        XCTAssertEqual(token, "gho_new")
    }
}
