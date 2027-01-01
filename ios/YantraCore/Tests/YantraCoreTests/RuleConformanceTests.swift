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

    /// The few shapes Android's builder writes back as a different rule, or drops. Here every clause of
    /// them is kept, so its answer is not the one to match.
    private func androidChanges(_ f: Filter) -> Bool {
        func any(_ f: Filter) -> Bool {
            switch f {
            case let .title(words, _): return words.isEmpty || KText.trim(words) != words
            case let .prop(defId, .eq, text?, _, _, _, _, _, false) where defId == BuiltIns.assignee: return text.isEmpty || RuleLine.login(text) != text
            case let .all(fs), let .anyOf(fs): return fs.contains(where: any)
            case let .not(x): return any(x)
            default: return false
            }
        }
        guard case let .all(fs) = f else { return any(f) }
        func places(_ f: Filter) -> Bool {
            if case .inWorkspace = f { return true }
            if case let .anyOf(ws) = f { return !ws.isEmpty && ws.allSatisfy { if case .inWorkspace = $0 { return true }; return false } }
            return false
        }
        return any(f) || (fs.contains(.done(true)) && fs.contains(.done(false))) || fs.filter(places).count > 1
    }

    /// A rule's clauses, out of their brackets; workspaces without the slug, which a save may fill in.
    private func pieces(_ f: Filter) -> [Filter] {
        switch f {
        case let .all(fs), let .anyOf(fs): return fs.flatMap(pieces)
        case let .inWorkspace(w, _): return [.inWorkspace(w, slug: nil)]
        default: return [f]
        }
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
        var wrong: [String] = [], differs = 0
        for r in c.rules {
            let form = RuleForm(reading: parseFilter(r.input), priorities: c.priorities)
            if androidChanges(parseFilter(r.input)) {
                differs += 1
                let kept = pieces(form.with(sets: form.sets).filter(saving))
                for clause in pieces(parseFilter(r.input)) where !kept.contains(clause) { wrong.append("\(r.input)\n  lost \(clause)") }
                continue
            }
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
        XCTAssertLessThan(differs, c.rules.count / 20, "too many rules are left out of the comparison")
        XCTAssertEqual(wrong.count, 0, "of \(c.rules.count); first:\n" + wrong.prefix(6).joined(separator: "\n"))
    }

    func testEveryTypedRuleReadsAsAndroidReadsIt() throws {
        let c = try cases()
        let (saving, names, context) = try setUp(c)
        var wrong: [String] = [], read = 0
        for q in c.queries {
            // Android reads a length too long to hold as none at all, which every task has.
            if q.typed.contains("99999999999m") {
                guard case .wrong = readRule(q.typed, context([])) else { wrong.append(q.typed); continue }
                continue
            }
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

    /// "Type instead" on every one of those rules: the words read back as the same rule, and a word typed
    /// after them changes nothing that was there.
    func testEveryRuleCanBeTypedWithoutChangingIt() throws {
        let c = try cases()
        let (saving, names, context) = try setUp(c)
        /// What each set asks, with labels one by one: `#a #b` is one chip or two and means the same.
        func asked(_ sets: [[RuleLine]]) -> [Set<String>] {
            sets.filter { !$0.isEmpty }.map { set in
                Set(set.flatMap { line -> [String] in
                    switch line {
                    case let .labels(.all, ids): return ids.map { "has \($0)" }
                    case let .labels(.any, ids) where ids.count == 1: return ids.map { "has \($0)" }
                    case let .labels(.none, ids): return ids.map { "not \($0)" }
                    default: return [line.filter(.all, saving).map { FilterJSON.encode($0) } ?? ""]
                    }
                })
            }
        }
        var wrong: [String] = []
        for r in c.rules {
            let form = RuleForm(reading: parseFilter(r.input), priorities: c.priorities)
            let typed = TypedRule(form.show, form.sets, context([]), names)
            if readRule(typed.text, typed.context).sets.map(asked) != asked(form.sets) || readRule(typed.text, typed.context).show != form.show {
                wrong.append("\(r.input)\n  \(typed.text)\n  \(readRule(typed.text, typed.context))")
            }
            guard form.sets.count == 1 else { continue }
            var more = asked(form.sets).first ?? []
            more.insert("not \(c.labels[0][0])")
            if readRule(typed.text + " -#" + typedName(c.labels[0][1]), typed.context).sets.map(asked) != [more] {
                wrong.append("\(r.input)\n  \(typed.text) + a word")
            }
        }
        XCTAssertEqual(wrong.count, 0, "of \(c.rules.count); first:\n" + wrong.prefix(8).joined(separator: "\n"))
    }
}

private extension QueryResult {
    var sets: [[RuleLine]]? { if case let .read(_, sets) = self { return sets }; return nil }
    var show: RuleForm.Show? { if case let .read(show, _) = self { return show }; return nil }
}
