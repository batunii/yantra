import XCTest
@testable import YantraCore

/// The same files and the same saved rules show the same tasks, in the same order, as on Android.
///
/// `conformance/meta/views-random.json` is Android's own answer (`tools/Views.kt`,
/// `tools/run-views.py`): pages written by its codec, indexed by its `WorkspaceReconciler`, each
/// rule compiled by its `FilterCompiler` and run against the tables Room exports. A bigger run:
///
///     bash conformance/tools/oracle.sh views /tmp/views.json 300 100
///     YANTRA_VIEWS=/tmp/views.json swift test --filter SmartListViewsTests
final class SmartListViewsTests: XCTestCase {

    private struct Store: Decodable { var id: String; var slug: String?; var files: [String: String] }
    private struct View: Decodable { var filterJson: String; var sortJson: String; var scopeRootId: String?; var order: String; var ids: [String]; var doneIds: [String]? }
    private struct World: Decodable {
        var zone: String; var now: Int64; var logins: [String: String]; var fallback: String?
        var stores: [Store]; var views: [View]
    }

    private static var conformance: URL {
        var u = URL(fileURLWithPath: #filePath)
        for _ in 0..<5 { u.deleteLastPathComponent() }
        return u.appendingPathComponent("conformance")
    }

    func testEveryViewShowsWhatAndroidShows() throws {
        let file = ProcessInfo.processInfo.environment["YANTRA_VIEWS"].map(URL.init(fileURLWithPath:))
            ?? Self.conformance.appendingPathComponent("meta/views-random.json")
        let worlds = try JSONDecoder().decode([World].self, from: Data(contentsOf: file))
        var asked = 0, wrong: [String] = []
        for (w, world) in worlds.enumerated() {
            let root = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("views-\(UUID())")
            defer { try? FileManager.default.removeItem(at: root) }
            let registry = WorkspaceRegistry(root: root)
            var stores: [WorkspaceStore] = [], slugs: [String: String] = [:]
            for store in world.stores {
                let dir = registry.dir(for: store.id)
                for (path, text) in store.files {
                    let f = dir.appendingPathComponent(path)
                    try FileManager.default.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true)
                    try Data(text.utf8).write(to: f)
                }
                if store.id.isEmpty { slugs[""] = store.slug }
                else { registry.add(WorkspaceEntry(id: store.id, name: store.id, slug: store.slug)) }
                stores.append(WorkspaceStore(root: dir, id: store.id))
            }
            let ix = WorkspaceIndex.read(stores, viewer: Viewer(logins: world.logins, fallback: world.fallback), slugs: slugs)
            let now = Date(timeIntervalSince1970: Double(world.now) / 1000)
            let zone = try XCTUnwrap(TimeZone(identifier: world.zone))
            for (v, view) in world.views.enumerated() {
                let def = SmartListDef(nodeId: "s", scopeRootId: view.scopeRootId, filterJson: view.filterJson, sortJson: view.sortJson)
                let order = try XCTUnwrap(TaskOrder(rawValue: view.order))
                let ids = SmartListQuery.run(def, in: ix, now: now, zone: zone, order: order).map(\.id)
                let done = SmartListQuery.completed(def, in: ix, now: now, zone: zone, order: order)?.map(\.id)
                asked += 1
                if ids != view.ids || done != view.doneIds {
                    wrong.append("world \(w) view \(v) \(view.filterJson) \(view.sortJson) scope \(view.scopeRootId ?? "-") \(view.order)\n  got  \(ids) \(done ?? [])\n  want \(view.ids) \(view.doneIds ?? [])")
                }
            }
        }
        XCTAssertGreaterThanOrEqual(asked, 900)
        XCTAssertEqual(wrong.count, 0, "of \(asked) views; first:\n" + wrong.prefix(5).joined(separator: "\n"))
    }
}
