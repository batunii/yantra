import XCTest
@testable import YantraCore

/// The logic under the share sheet, the widgets and the notifications, which cannot be run here
/// themselves (fable-ios-screens F15, F16, F19, F21, F39, share F1/F17).
final class ExtensionLogicTests: XCTestCase {

    private func workspace(_ pages: [String: String]) throws -> WorkspaceIndex {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("ext-\(UUID().uuidString)")
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        try FileManager.default.createDirectory(at: dir.appendingPathComponent("pages"), withIntermediateDirectories: true)
        for (name, text) in pages { try Data(text.utf8).write(to: dir.appendingPathComponent("pages/\(name).md")) }
        return WorkspaceIndex.read(WorkspaceStore(root: dir))
    }

    // MARK: F15 — a list filed in a group is still a list

    func testAllListsReachesIntoGroups() throws {
        let ix = try workspace([
            "top": "---\nid: top\ntype: list\ntitle: Groceries\n---\n- [ ] Milk ^t1\n",
            "g": "---\nid: g\ntype: group\ntitle: Work\n---\n",
            "inner": "---\nid: inner\ntype: list\nparent: g\ntitle: Errands\n---\n",
            "smart": "---\nid: smart\ntype: smart_list\nparent: g\ntitle: Soon\n---\n",
        ])
        XCTAssertEqual(Set(ix.children(of: nil).filter { $0.type == NodeType.list }.map(\.id)), ["top"],
                       "what the widget, ~list and capture used to see")
        XCTAssertEqual(Set(ix.allLists.map(\.id)), ["top", "inner", "smart"])
        XCTAssertFalse(ix.allLists.contains { $0.type == NodeType.group || $0.type == NodeType.task })
    }

    // MARK: share sheet — what a shared thing becomes

    func testSharedTitleIsSubjectThenFirstLineThenPicture() {
        let page = URL(string: "https://example.com/a")!
        XCTAssertEqual(SharedCapture.compose(subject: " A headline ", text: nil, link: page, picture: false),
                       .init(title: "A headline", note: "https://example.com/a"))
        XCTAssertEqual(SharedCapture.compose(subject: nil, text: "\n  first line\nsecond", link: nil, picture: false),
                       .init(title: "first line", note: "first line\nsecond"))
        XCTAssertEqual(SharedCapture.compose(subject: nil, text: "just this", link: nil, picture: false),
                       .init(title: "just this", note: nil), "a note that only repeats the title is left out")
        XCTAssertEqual(SharedCapture.compose(subject: nil, text: String(repeating: "x", count: 300), link: nil, picture: false)?.title.count, 120)
        XCTAssertEqual(SharedCapture.compose(subject: nil, text: nil, link: nil, picture: true), .init(title: "Picture", note: nil))
        XCTAssertNil(SharedCapture.compose(subject: "  ", text: "\n", link: nil, picture: false))
    }

    func testASharedFileIsNotWrittenDownAsItsPath() {
        let file = URL(fileURLWithPath: "/private/var/mobile/photo.jpg")
        XCTAssertEqual(SharedCapture.compose(subject: nil, text: nil, link: file, picture: true), .init(title: "Picture", note: nil))
        XCTAssertNil(SharedCapture.compose(subject: nil, text: nil, link: file, picture: false))
    }

    func testASubjectWithABreakStaysOneLine() {
        XCTAssertEqual(SharedCapture.compose(subject: "Two\nlines", text: nil, link: nil, picture: false)?.title, "Two lines")
    }

    // MARK: F39 — widget links

    func testLinksNameSomethingOrAreNotMade() {
        XCTAssertNil(YantraLink.open(""))
        XCTAssertNil(YantraLink.open(nil))
        XCTAssertNil(YantraLink.quickAdd(""))
        XCTAssertEqual(YantraLink.open("fixture-today")?.absoluteString, "yantra://open/fixture-today")
        XCTAssertEqual(YantraLink.quickAdd("abc")?.absoluteString, "yantra://quickadd/abc")
        // An id read from a hand-edited file can hold anything; it still comes back whole, as the
        // app's `follow` reads it (`YantraLink.id`; `pathComponents` cut `a/b` at the slash on a Mac).
        for id in ["a b", "a/b", "ü?#", "x|y"] {
            let url = try? XCTUnwrap(YantraLink.open(id))
            XCTAssertEqual(url?.host, "open")
            XCTAssertEqual(url.flatMap(YantraLink.id(of:)), id, id)
        }
        XCTAssertNil(YantraLink.id(of: URL(string: "yantra://quickadd")!))
    }

    /// Any app can open a link, so only a route the app knows is written to the log.
    func testTheLogSaysWhichRouteAndNothingElse() {
        XCTAssertEqual(YantraLink.routeForLog(URL(string: "yantra://quickadd/abc")!), "quickadd")
        XCTAssertEqual(YantraLink.routeForLog(URL(string: "yantra://my-bank-pin-is-1234")!), "other")
        XCTAssertEqual(YantraLink.routeForLog(URL(string: "yantra:open")!), "other")
    }

    // MARK: F16 — rows that fit

    func testRowsAreCappedAcrossSectionsBeforeTheView() {
        let today = [WidgetRows.Section(rows: 4, headed: true), .init(rows: 5, headed: true), .init(rows: 3, headed: true)]
        // Medium: a header, two overdue rows; Today's header alone would not fit with a row under it.
        XCTAssertEqual(WidgetRows.fit(today, budget: WidgetRows.medium), [2, 0, 0])
        XCTAssertEqual(WidgetRows.fit([.init(rows: 1, headed: true), .init(rows: 5, headed: true), .init(rows: 3, headed: true)],
                                      budget: WidgetRows.medium), [1, 1, 0])
        XCTAssertEqual(WidgetRows.fit([.init(rows: 9, headed: false)], budget: WidgetRows.medium), [3])
        XCTAssertEqual(WidgetRows.fit([.init(rows: 9, headed: false)], budget: WidgetRows.large), [7])
        // Done never shows while Today is cut short of its first row.
        XCTAssertEqual(WidgetRows.fit([.init(rows: 2, headed: true), .init(rows: 1, headed: true), .init(rows: 1, headed: true)],
                                      budget: 6), [2, 0, 0])
        XCTAssertEqual(WidgetRows.fit([.init(rows: 0, headed: true), .init(rows: 2, headed: false)], budget: 6), [0, 2])
        for budget in 0...20 {
            let shown = WidgetRows.fit(today, budget: budget)
            let cost = zip(today, shown).reduce(0) { $0 + ($1.1 > 0 ? ($1.0.headed ? 1 : 0) + 2 * $1.1 : 0) }
            XCTAssertLessThanOrEqual(cost, budget)
        }
    }

    // MARK: F19 — which reminders keep their instant across a zone change

    func testATimedReminderIsPinnedAndADayOneFollowsTheClock() throws {
        let ix = try workspace(["p": """
        ---
        id: p
        type: list
        title: L
        ---
        - [ ] Timed ^t1 due:2026-12-24T12:00:00Z+r60
        - [ ] All day ^t2 due:2026-12-24+r0 deadline:2026-12-26
        @ 2026-12-24T14:00[Europe/Dublin]/PT30M Zoned ^e1 remind:10
        @ 2026-12-24T15:00/PT30M Floating ^e2 remind:10
        """])
        let utc = TimeZone(identifier: "UTC")!
        let out = NotificationPlanner.upcoming(ix, settings: NotifySettings(), now: 1_798_000_000_000, zone: utc, is24: true,
                                               locale: Locale(identifier: "en_US_POSIX"))
        func pinned(_ node: String, _ kind: AlarmKind = .remind) -> Bool? { out.first { $0.nodeId == node && $0.kind == kind }?.pinned }
        XCTAssertEqual(pinned("t1"), true)
        XCTAssertEqual(pinned("t2"), false)
        XCTAssertEqual(pinned("e1"), true)
        XCTAssertEqual(pinned("e2"), false)
        XCTAssertEqual(pinned("t2", .deadline), false)
        XCTAssertEqual(out.first { $0.kind == .summary }?.pinned, false)
    }

    // MARK: F21 — asking for permission when a reminder is turned on, from any screen

    func testPermissionIsAskedWhenAReminderAppearsNotAtLaunch() {
        XCTAssertFalse(NotificationPlanner.reminderAdded(before: nil, after: ["t1@60"]), "the first plan of a run")
        XCTAssertTrue(NotificationPlanner.reminderAdded(before: [], after: ["e1@10"]))
        XCTAssertTrue(NotificationPlanner.reminderAdded(before: ["t1@60"], after: ["t1@60", "t1@0"]))
        XCTAssertFalse(NotificationPlanner.reminderAdded(before: ["t1@60", "t2@0"], after: ["t1@60"]))
        XCTAssertFalse(NotificationPlanner.reminderAdded(before: ["t1@60"], after: ["t1@60"]))
    }

    func testOnlyRemindersCountTowardsAsking() throws {
        let ix = try workspace(["p": "---\nid: p\ntype: list\ntitle: L\n---\n- [ ] Due ^t1 deadline:2026-12-26\n- [ ] Timed ^t2 due:2026-12-24T12:00:00Z+r60\n"])
        let out = NotificationPlanner.upcoming(ix, settings: NotifySettings(), now: 1_798_000_000_000, zone: TimeZone(identifier: "UTC")!,
                                               is24: true, locale: Locale(identifier: "en_US_POSIX"))
        XCTAssertEqual(NotificationPlanner.reminderKeys(out), ["t2@60"])
    }
}
