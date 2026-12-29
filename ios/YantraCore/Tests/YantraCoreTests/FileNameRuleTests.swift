import XCTest
@testable import YantraCore

/// The ids both apps refuse as file names. Android's rule (WorkspaceStore.isFileName) refuses the
/// same ones; the shared cases live in conformance/ids/file-names.json on the Android fix branch.
final class FileNameRuleTests: XCTestCase {
    func testAPlainIdIsAFileName() {
        XCTAssertTrue(WorkspaceStore.isFileName("abc123"))
        XCTAssertTrue(WorkspaceStore.isFileName("a.b"))
    }

    func testPathsAndTheEmptyIdAreRefused() {
        for id in ["", "/", "a/b", "../x", "..", "x/..", "/etc/passwd", "../../b/pages/victim"] {
            XCTAssertFalse(WorkspaceStore.isFileName(id), "\(id) should be refused")
        }
    }
}
