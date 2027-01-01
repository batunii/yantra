import Foundation

/// A rule as the text "Type instead" opens with, and what each piece of it stands for.
///
/// A rule holds ids and whole clauses; words hold neither. Two lists can share a name, a label can be gone,
/// and a clause made elsewhere says only "A condition written elsewhere". Every key pressed reads the whole
/// text again, so a word that does not read back as what it was written for would change a part of the rule
/// nobody touched. So each line is written and read here, once, when typing starts: one that comes back as
/// itself is words, and any other is `{…}`, one to a clause, kept for as long as the field is open.
///
/// Android looks kept clauses up by the words they show, on every key, and takes the first list of a name.
public struct TypedRule {
    public let text: String
    /// What the text is read with: the names it was made with, and its `{…}` pieces.
    public let context: QueryContext

    public init(_ show: RuleForm.Show, _ sets: [[RuleLine]], _ context: QueryContext, _ names: RuleNames) {
        var context = context
        context.raws = [:]
        func keep(_ line: RuleLine) -> String {
            // Brackets of its own would close the piece early.
            let says = String(line.chipWords(names).map { $0 == "{" ? "(" : $0 == "}" ? ")" : $0 })
            var piece = "{\(says)}", n = 1
            while context.raws[piece] != nil { n += 1; piece = "{\(says) \(n)}" }
            context.raws[piece] = line
            return piece
        }
        let reader = context
        /// The line's own words, when they read back as that line and nothing else.
        func plain(_ line: RuleLine) -> String? {
            let said = ruleText(ruleWords(.all, [[line]], names))
            guard case let .read(.open, read) = readRule("is:open " + said, reader), read.count == 1, read[0].count == 1,
                  read[0][0].asksTheSame(as: line) else { return nil }
            return said
        }
        // A chip with nothing chosen yet is still there while its sheet slides away. It asks nothing.
        let said = sets.map { $0.filter(\.saysSomething) }.filter { !$0.isEmpty }
        let written = said.map { set -> String in
            let pieces = set.map { line -> String in
                // Brackets go one deep, and here the set has its own.
                if said.count > 1, line.isGroup { return keep(line) }
                return plain(line) ?? keep(line)
            }
            let all = pieces.joined(separator: " ")
            return said.count > 1 && (pieces.count > 1 || ruleWords(.all, [set], names).count > 1) ? "(\(all))" : all
        }.joined(separator: " OR ")
        var status = ruleText(ruleWords(show, []))
        // "Started" said first is the whole rule's status; as a condition it needs one said before it.
        if show == .all, written.hasPrefix("is:started") { status = "is:all" }
        text = [status, written].filter { !$0.isEmpty }.joined(separator: " ")
        self.context = context
    }
}

private extension RuleLine {
    /// Whether two lines ask for the same tasks. A label is the tag it spells, whichever workspace's row
    /// was remembered, and "all of" one label is "any of" it.
    func asksTheSame(as other: RuleLine) -> Bool {
        func tags(_ ids: [String]) -> Set<String> { Set(ids.map { LabelCanon.nameKey(of: $0) ?? $0 }) }
        func pick(_ p: LabelPick, _ ids: [String]) -> LabelPick { p == .all && ids.count == 1 ? .any : p }
        switch (self, other) {
        case let (.labels(p, a), .labels(q, b)): return pick(p, a) == pick(q, b) && tags(a) == tags(b)
        case let (.group(a), .group(b)): return a.count == b.count && zip(a, b).allSatisfy { $0.asksTheSame(as: $1) }
        default: return filter(.all, .fixed) == other.filter(.all, .fixed)
        }
    }
}

private extension RuleForm.Saving {
    static let fixed = RuleForm.Saving(now: Date(timeIntervalSince1970: 0), zone: TimeZone(secondsFromGMT: 0) ?? .current)
}
