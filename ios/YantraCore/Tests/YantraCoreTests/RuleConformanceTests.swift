import XCTest
@testable import YantraCore

/// Opening a rule and saving it writes what Android writes, and says what Android says.
///
/// `conformance/meta/rules-random.json` is Android's own answer (`tools/Rules.kt`). A bigger run:
///
///     bash conformance/tools/oracle.sh rules conformance/tools/filter-sources.json /tmp/rules.json 50000
///     YANTRA_RULES=/tmp/rules.json swift test --filter RuleConformanceTests
final class RuleConformanceTests: XCTestCase {

    private struct Rule: Decodable {
        var input: String; var saved: String; var sort: String; var chips: [String]; var words: [String]
        var typed: String; var brief: String; var reread: String
    }
    private struct Query: Decodable { var typed: String; var saved: String?; var wrong: String?; var back: String? }
    private struct Cases: Decodable {
        var now: Int64; var zone: String; var me: String; var slugs: [String: String]
        var labels: [[String]]; var lists: [[String]]; var priorities: [String]; var rules: [Rule]; var queries: [Query]
    }

    private func cases() throws -> Cases {
        let file = ProcessInfo.processInfo.environment["YANTRA_RULES"].map(URL.init(fileURLWithPath:))
            ?? ConformanceTests.root.appendingPathComponent("meta/rules-random.json")
        return try JSONDecoder().decode(Cases.self, from: Data(contentsOf: file))
    }

    private func setUp(_ c: Cases) throws -> (RuleForm.Saving, RuleNames, ([[RuleLine]]) -> QueryContext) {
        let saving = RuleForm.Saving(now: Date(timeIntervalSince1970: Double(c.now) / 1000), zone: try XCTUnwrap(TimeZone(identifier: c.zone)),
                                     me: c.me, slugs: c.slugs)
        let labels = c.labels.map { (id: $0[0], name: $0[1]) }, lists = c.lists.map { (id: $0[0], name: $0[1]) }
        let names = RuleNames(label: { id in labels.first { $0.id == id }?.name }, list: { id in lists.first { $0.id == id }?.name })
        return (saving, names, { QueryContext(labels: labels, lists: lists, priorities: c.priorities, sets: $0, names: names) })
    }

    func testEveryRuleIsSavedAndSaidAsAndroidDoes() throws {
        let c = try cases()
        let (saving, names, context) = try setUp(c)
        var wrong: [String] = []
        for r in c.rules {
            let form = RuleForm(reading: parseFilter(r.input), priorities: c.priorities)
            let sets = form.sets
            var said: [String] = []
            func check(_ what: String, _ got: String, _ want: String) {
                if !KText.same(got, want) { said.append("  \(what)\n    got  \(got)\n    want \(want)") }
            }
            check("saved", FilterJSON.encode(form.with(sets: sets).filter(saving)), r.saved)
            check("sort", FilterJSON.encode(form.with(sets: sets).defaultSort), r.sort)
            check("chips", "\(sets.flatMap { $0 }.map { $0.chipWords(names) })", "\(r.chips)")
            check("words", "\(sets.flatMap { $0 }.map { $0.words(names).joined(separator: " · ") })", "\(r.words)")
            let typed = ruleText(ruleWords(form.show, sets, names))
            check("typed", typed, r.typed)
            check("brief", ruleBrief(form.show, sets, names), r.brief)
            switch readRule(typed, context(sets)) {
            case let .read(show, sets): check("reread", FilterJSON.encode(RuleForm(show: show).with(sets: sets).filter(saving)), r.reread)
            case let .wrong(why): check("reread", why, r.reread)
            }
            if !said.isEmpty { wrong.append(r.input + "\n" + said.joined(separator: "\n")) }
        }
        XCTAssertGreaterThanOrEqual(c.rules.count, 400)
        XCTAssertEqual(wrong.count, 0, "of \(c.rules.count); first:\n" + wrong.prefix(6).joined(separator: "\n"))
    }

    func testEveryTypedRuleReadsAsAndroidReadsIt() throws {
        let c = try cases()
        let (saving, names, context) = try setUp(c)
        var wrong: [String] = [], read = 0
        for q in c.queries {
            switch readRule(q.typed, context([])) {
            case let .read(show, sets):
                read += 1
                let got = FilterJSON.encode(RuleForm(show: show).with(sets: sets).filter(saving)), back = ruleText(ruleWords(show, sets, names))
                if got != q.saved || back != q.back { wrong.append("\(q.typed.debugDescription)\n  got  \(got) \(back)\n  want \(q.saved ?? "-") \(q.back ?? "-") \(q.wrong ?? "")") }
            case let .wrong(why):
                if why != q.wrong { wrong.append("\(q.typed.debugDescription)\n  got  \(why)\n  want \(q.wrong ?? q.saved ?? "-")") }
            }
        }
        XCTAssertGreaterThan(read, c.queries.count / 10)
        XCTAssertEqual(wrong.count, 0, "of \(c.queries.count); first:\n" + wrong.prefix(12).joined(separator: "\n"))
    }
}
