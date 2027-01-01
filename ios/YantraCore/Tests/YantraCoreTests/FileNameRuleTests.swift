import XCTest
@testable import YantraCore

/// The ids both apps refuse as file names, from the cases they share (`conformance/ids/file-names.json`,
/// read on Android by `AnIdIsNeverAPathTest`).
final class FileNameRuleTests: XCTestCase {
    private struct Shared: Decodable { struct Case: Decodable { let id: String; let fileName: Bool }; let cases: [Case] }

    func testTheSharedCasesAreAnsweredAsAndroidAnswersThem() throws {
        let file = ConformanceTests.root.appendingPathComponent("ids/file-names.json")
        let cases = try JSONDecoder().decode(Shared.self, from: Data(contentsOf: file)).cases
        XCTAssertGreaterThan(cases.count, 20)
        let store = WorkspaceStore(root: URL(fileURLWithPath: "/tmp/ws"))
        for c in cases {
            XCTAssertEqual(WorkspaceStore.isFileName(c.id), c.fileName, "\(c.id.debugDescription.prefix(60))")
            for f in [store.pageFile(c.id), store.inkFile(c.id), store.imageFile(c.id), store.archiveFile(c.id),
                      store.archivedPageFile(c.id), store.smartListFile(c.id)] {
                XCTAssertEqual(f.path.hasPrefix("/tmp/ws/"), c.fileName, f.path)
            }
        }
    }

    /// Swift joins a mark to the character before it, so a slash with an accent is not `"/"` to
    /// `contains`. It is still a slash in a path, and to Android.
    func testASlashWithAnAccentIsStillASlash() {
        XCTAssertFalse(WorkspaceStore.isFileName("a/\u{301}b"))
        XCTAssertFalse(WorkspaceStore.isFileName("a..\u{301}b"))
        XCTAssertFalse(WorkspaceStore.isFileName("a\r\nb"))
    }

    /// The longest id allowed has to be writable by everything that writes it, a sync included.
    func testTheLongestIdCanBeWrittenByAnEditAndByASync() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let s = WorkspaceStore(root: root.appendingPathComponent("ws")), id = String(repeating: "x", count: 240)
        s.scaffold(name: "t", now: 0)
        s.writePage(PageDoc(id: id, type: NodeType.list, parent: nil, title: "t", modifiedAt: Date(), device: nil, blocks: []))
        XCTAssertNotNil(s.readPage(id))
        XCTAssertNoThrow(try AtomicFile.write(Data([1]), to: s.pageFile(id)))
        XCTAssertNoThrow(try AtomicFile.write(Data([1]), to: s.smartListFile(id)))
    }
}
