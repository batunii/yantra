import XCTest
@testable import YantraCore

/// The Focus page's sums and words are Android's.
///
/// `conformance/stats/random.json` is Android's own answer (`tools/Stats.kt`): `StatsViewModel.build`
/// and the words of `StatsScreen.kt` over random logs. A bigger run:
///
///     bash conformance/tools/oracle.sh stats /tmp/stats.json 5000
///     YANTRA_STATS=/tmp/stats.json swift test --filter StatsTests
final class StatsTests: XCTestCase {

    private struct Ws: Decodable { var id: String; var name: String }
    private struct N: Decodable { var id: String; var ws: String; var type: String; var title: String?; var parent: String?; var done: Bool; var inProgress: Bool }
    private struct S: Decodable { var id: String; var node: String; var started: Int64; var ended: Int64?; var planned: Int; var actual: Int?; var outcome: String; var by: String? }
    private struct Row: Decodable, Equatable {
        var key: String; var title: String; var sessions: Int; var secs: Int; var done: Bool; var inProgress: Bool
        var tasks: Int; var place: String?; var ws: String?; var note: String
    }
    private struct Cut: Decodable, Equatable {
        var tasks: [Row]; var lists: [Row]; var workspaces: [Row]; var tasksInList: [String: [Row]]; var tasksInWorkspace: [String: [Row]]
        var people: [Row]; var tasksByPerson: [String: [Row]]; var secs: Int; var count: Int; var taskCount: Int
    }
    private struct Case: Decodable {
        var today: String; var open: [Ws]; var nodes: [N]; var sessions: [S]
        var todaySecs: Int; var todayCount: Int; var weekSecs: Int; var weekCount: Int; var days: [String]
        var week: Cut; var all: Cut; var others: Bool; var activeDays: Int; var strata: [Int]; var opening: String; var cuts: [String]
        var weekWords: [String]; var allWords: [String]; var length: Int; var figure: [String]
    }

    private func rows(_ g: [GroupStat], isTask: Bool) -> [Row] {
        g.map {
            Row(key: $0.key, title: $0.title, sessions: $0.sessions, secs: $0.totalSecs, done: $0.done, inProgress: $0.inProgress,
                tasks: $0.tasks, place: $0.place, ws: $0.workspaceId, note: $0.note(isTask: isTask))
        }
    }

    private func cut(_ b: Breakdown) -> Cut {
        Cut(tasks: rows(b.tasks, isTask: true), lists: rows(b.lists, isTask: false), workspaces: rows(b.workspaces, isTask: false),
            tasksInList: b.tasksInList.mapValues { rows($0, isTask: true) }, tasksInWorkspace: b.tasksInWorkspace.mapValues { rows($0, isTask: true) },
            people: rows(b.people, isTask: false), tasksByPerson: b.tasksByPerson.mapValues { rows($0, isTask: true) },
            secs: b.secs, count: b.count, taskCount: b.taskCount)
    }

    func testTheFocusPageSaysWhatAndroidsSays() throws {
        let file = ProcessInfo.processInfo.environment["YANTRA_STATS"].map(URL.init(fileURLWithPath:))
            ?? ConformanceTests.root.appendingPathComponent("stats/random.json")
        let cases = try JSONDecoder().decode([Case].self, from: Data(contentsOf: file))
        var kolkata = Calendar(identifier: .gregorian)
        kolkata.timeZone = TimeZone(identifier: "Asia/Kolkata")!
        let posix = Locale(identifier: "en_US_POSIX")
        var wrong: [String] = []
        for (n, c) in cases.enumerated() {
            var ix = WorkspaceIndex()
            for x in c.nodes {
                ix.nodes[x.id] = Node(id: x.id, workspaceId: x.ws, parentId: x.parent, type: x.type, title: x.title, rank: "a",
                                      done: x.done, inProgress: x.inProgress, indent: 0, systemKey: nil, createdAt: 0, labels: [])
            }
            let log = c.sessions.map {
                FocusSession(id: $0.id, nodeId: $0.node, startedAt: $0.started, endedAt: $0.ended, plannedSecs: $0.planned,
                             actualSecs: $0.actual, outcome: $0.outcome, by: $0.by)
            }
            // The logins `FocusRepository.isMine` is given in the oracle.
            let s = FocusStats.build(sessions: log, index: ix, open: c.open.map { ($0.id, $0.name) }, logins: ["sai", "Sai-Work"],
                                     today: LocalDate(c.today)!, calendar: kolkata)
            var off: [String] = []
            func check<T: Equatable>(_ what: String, _ ours: T, _ theirs: T) { if ours != theirs { off.append("\(what) \(ours) != \(theirs)") } }
            check("today", [s.todaySecs, s.todayCount, s.weekSecs, s.weekCount], [c.todaySecs, c.todayCount, c.weekSecs, c.weekCount])
            check("days", s.days.map { "\($0.date) \($0.completed) \($0.totalSecs)" }, c.days)
            check("week", cut(s.week), c.week)
            check("all", cut(s.allTime), c.all)
            check("others", s.others, c.others)
            check("review", [s.review.activeDays, s.review.todayCount] + s.review.strataDayCounts, [c.activeDays, c.todayCount] + c.strata)
            check("opening", s.openingSpan.label, c.opening)
            check("cuts", s.cutsOffered.map(\.label), c.cuts)
            check("week words", s.words(.week, locale: posix), c.weekWords)
            check("all words", s.words(.allTime, locale: posix), c.allWords)
            let figure = FocusStats.figure(c.length)
            check("figure \(c.length)", [figure.text, figure.spoken, Durations.ofSeconds(c.length)], c.figure)
            if !off.isEmpty { wrong.append("case \(n): \(off.joined(separator: "; ").prefix(400))") }
        }
        XCTAssertFalse(cases.isEmpty)
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count) of \(cases.count) differ\n" + wrong.prefix(4).joined(separator: "\n"))
    }
}
