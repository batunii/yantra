import XCTest
@testable import YantraCore

/// `RuleSetsTest.kt`. The chip builder reads a rule as sets and writes sets back. That is the one place
/// it could change what a saved rule matches, so the property held here is `RuleForm`'s own: read, then
/// write straight back, and the stored filter is the same.
final class RuleSetsTests: XCTestCase {

    private let saving = RuleForm.Saving(now: Date(timeIntervalSince1970: 1_798_588_800), zone: TimeZone(identifier: "Europe/Dublin")!, me: "batunii")

    private let overdue = RuleLine.date(RuleDate(BuiltIns.due, .overdue))
    private let week = RuleLine.date(RuleDate(BuiltIns.due, .within, span: .thisWeek))
    private let high = RuleLine.priority(.isOne, ["High"])
    private let bug = RuleLine.labels(.any, ["bug"])
    private let notSomeday = RuleLine.labels(.none, ["someday"])
    private let mine = RuleLine.assignee(.me)
    private let started = RuleLine.started(true)

    private func roundTrip(_ form: RuleForm, line: UInt = #line) {
        XCTAssertEqual(form.with(sets: form.sets).filter(saving), form.filter(saving), line: line)
    }

    func testAPlainRuleIsOneSet() {
        let form = RuleForm(lines: [week, high, bug])
        XCTAssertEqual(form.sets, [[week, high, bug]])
        roundTrip(form)
        XCTAssertEqual(RuleForm().sets, [[]])
    }

    func testAnAnyOfRuleOfGroupsIsOneSetPerGroup() {
        let form = RuleForm(match: .any, lines: [.group([overdue, notSomeday]), .group([high, week, mine])])
        XCTAssertEqual(form.sets, [[overdue, notSomeday], [high, week, mine]])
        roundTrip(form)
    }

    func testTodaysShapeIsOneSetPerLine() {
        let due = RuleLine.date(RuleDate(BuiltIns.due, .onOrBefore)), deadline = RuleLine.date(RuleDate(BuiltIns.deadline, .onOrBefore))
        let form = RuleForm(match: .any, lines: [due, deadline])
        XCTAssertEqual(form.sets, [[due], [deadline]])
        roundTrip(form)
    }

    func testAGroupInsideAPlainRuleStaysOneChip() {
        let form = RuleForm(lines: [bug, .group([overdue, started])])
        XCTAssertEqual(form.sets.count, 1)
        roundTrip(form)
    }

    func testTwoSetsAreWrittenAsAnOrOfAnds() {
        guard case let .all(parts) = RuleForm(show: .open).with(sets: [[overdue, notSomeday], [high, mine]]).filter(saving),
              case let .anyOf(arms)? = parts.last else { return XCTFail() }
        XCTAssertEqual(arms.count, 2)
        for arm in arms { guard case .all = arm else { return XCTFail() } }
    }

    func testALoneOrChipMovedBesideAnotherSetStillMeansOr() {
        // One set holding the chip "overdue or started", then a second set added.
        let orChip = RuleLine.group([overdue, started])
        guard case let .all(before) = RuleForm(lines: [orChip]).filter(saving),
              case let .all(after) = RuleForm().with(sets: [[orChip], [high]]).filter(saving),
              case let .anyOf(arms)? = after.last else { return XCTFail() }
        // The first arm is the chip's own OR, not an AND of its two lines.
        XCTAssertEqual(arms.first, before.last)
    }

    func testEmptySetsAreDroppedAndOneSetLeftIsPlainAgain() {
        let form = RuleForm().with(sets: [[bug], []])
        XCTAssertEqual(form.match, .all)
        XCTAssertEqual(form.lines, [bug])
    }

    func testChipsSayItShortly() {
        let names = RuleNames(label: { $0 }, list: { $0 == "l1" ? "Inbox" : nil })
        XCTAssertEqual(week.chipWords(names), "Due this week")
        XCTAssertEqual(overdue.chipWords(names), "Overdue")
        XCTAssertEqual(notSomeday.chipWords(names), "Not #someday")
        XCTAssertEqual(RuleLine.labels(.all, ["bug", "ui"]).chipWords(names), "#bug and #ui")
        XCTAssertEqual(RuleLine.priority(.isNot, ["Low"]).chipWords(names), "Not Low")
        XCTAssertEqual(RuleLine.lists(.none, ["l1"]).chipWords(names), "Not in Inbox")
        XCTAssertEqual(mine.chipWords(names), "Assigned to me")
    }

    func testTheRuleInQuickAddWords() {
        let names = RuleNames(label: { $0 })
        func said(_ sets: [[RuleLine]]) -> String { ruleWords(.open, sets, names).map(\.text).joined(separator: " ") }
        XCTAssertEqual(said([[week, .priority(.isOne, ["High", "Medium"]), bug]]), "is:open due:week !high,medium #bug")
        XCTAssertEqual(said([[overdue, notSomeday], [high, week, mine]]), "is:open ( overdue -#someday ) OR ( !high due:week @me )")
        XCTAssertEqual(ruleText(ruleWords(.open, [[overdue, notSomeday], [high]], names)), "is:open (overdue -#someday) OR !high")
    }

    func testPresetsAreRecognisedAndCustomDatesAreNot() {
        XCTAssertEqual(WhenPreset.of(RuleDate(BuiltIns.due, .within, span: .thisWeek)), .thisWeek)
        XCTAssertEqual(WhenPreset.of(RuleDate(BuiltIns.due, .on)), .today)
        XCTAssertNil(WhenPreset.of(RuleDate(BuiltIns.due, .before, .days(3))))
        for p in WhenPreset.allCases { XCTAssertEqual(WhenPreset.of(p.date(BuiltIns.deadline)), p) }
    }

    // MARK: typing: what the readout writes reads back to the same chips

    private let tags = [(id: "bug", name: "bug"), (id: "someday", name: "someday"), (id: "l-ui", name: "user interface")]
    private let lists = [(id: "l1", name: "Inbox"), (id: "l2", name: "Napkin OS")]
    private var names: RuleNames {
        RuleNames(label: { id in self.tags.first { $0.id == id }?.name }, list: { id in self.lists.first { $0.id == id }?.name })
    }
    private func context(_ sets: [[RuleLine]] = []) -> QueryContext {
        QueryContext(labels: tags, lists: lists, priorities: ["High", "Medium", "Low"], sets: sets, names: names)
    }

    private func typedBack(_ show: RuleForm.Show, _ sets: [[RuleLine]], line: UInt = #line) {
        let text = ruleText(ruleWords(show, sets, names))
        XCTAssertEqual(readRule(text, context(sets)), .read(show, sets), text, line: line)
    }

    func testEveryKindOfChipTypesBackAsItself() {
        typedBack(.open, [[week, .priority(.isOne, ["High", "Medium"]), bug]])
        typedBack(.open, [[overdue, notSomeday], [high, week, mine]])
        typedBack(.done, [[.labels(.all, ["bug", "l-ui"]), .lists(.none, ["l2"])]])
        typedBack(.all, [[
            .date(RuleDate(BuiltIns.deadline, .onOrBefore, .days(3))),
            .assignee(.person, name: "octocat", not: true),
            .title("photo"),
            .subtasks(.hasNone),
            .time(.atLeast, minutes: 90),
            .priority(.isNot, ["Low"]),
        ]])
        typedBack(.open, [[.date(RuleDate(BuiltIns.due, .between, .today, until: .weekday(5)))]])
        typedBack(.open, [[.date(RuleDate(BuiltIns.due, .on, .on(LocalDate("2027-01-15")!)))]])
        // An or-chip inside one set.
        typedBack(.open, [[bug, .group([overdue, started])]])
        // A clause from elsewhere, carried by the text it shows.
        typedBack(.open, [[.raw(.type("note")), bug]])
    }

    // MARK: "Type instead": what has no words of its own is kept, and never mistaken for another

    private func read(_ text: String, _ typed: TypedRule) -> [[RuleLine]]? {
        if case let .read(_, sets) = readRule(text, typed.context) { return sets }
        return nil
    }

    func testTwoKeptClausesThatSayTheSameStayTwo() {
        let one = RuleLine.raw(.type("note")), two = RuleLine.raw(.type("event"))
        let typed = TypedRule(.open, [[one, two]], context(), names)
        XCTAssertEqual(typed.text, "is:open {A condition written elsewhere} {A condition written elsewhere 2}")
        XCTAssertEqual(read(typed.text + " !high", typed), [[one, two, high]])
        // Cut and pasted elsewhere, a clause is still itself: what it stands for was settled at the start.
        XCTAssertEqual(read("is:open {A condition written elsewhere 2}", typed), [[two]])
        XCTAssertEqual(read("is:open {A condition written elsewhere 2} {A condition written elsewhere}", typed), [[two, one]])
    }

    func testAKeptClauseWithABraceInItsWordsCanBeTypedAround() {
        let odd = RuleLine.raw(.prop(defId: "custom", op: .eq, text: "a } b { c"))
        let typed = TypedRule(.open, [[odd, bug]], context(), names)
        XCTAssertEqual(read(typed.text + " !high", typed), [[odd, bug, high]], typed.text)
    }

    /// Two lists by one name: the rule keeps the one it has, and the name alone is refused, not guessed at.
    func testAListIsNotSwappedForAnotherOfTheSameName() {
        let lists = [(id: "first", name: "Work Out"), (id: "second", name: "workout"), (id: "l1", name: "Inbox")]
        let names = RuleNames(label: self.names.label, list: { id in lists.first { $0.id == id }?.name })
        let context = QueryContext(labels: tags, lists: lists, priorities: ["High", "Medium", "Low"])
        let typed = TypedRule(.open, [[.lists(.any, ["second"])]], context, names)
        XCTAssertEqual(read(typed.text + " !high", typed), [[.lists(.any, ["second"]), high]], typed.text)
        XCTAssertEqual(readRule("~workout", context), .wrong("More than one list is called ~workout. Choose it from the chips."))
        XCTAssertEqual(readRule("~inbox", context), .read(.all, [[.lists(.any, ["l1"])]]))
    }

    /// Anything whose own words would read as something else, or not at all.
    func testWordsThatWouldReadDifferentlyAreKept() {
        let lists = [(id: "both", name: "Milk, eggs"), (id: "milk", name: "Milk"), (id: "eggs", name: "eggs")]
        let names = RuleNames(label: self.names.label, list: { id in lists.first { $0.id == id }?.name })
        let context = QueryContext(labels: tags, lists: lists, priorities: ["High", "Medium", "Low"])
        for line in [RuleLine.lists(.any, ["both"]), .lists(.none, ["gone"]), .labels(.any, ["gone"]), .title("say \"hi\" now"),
                     .assignee(.person, name: "a b"), .date(RuleDate(BuiltIns.due, .before, DayRef(rel: .monthEnd, n: -1))),
                     .group([bug, .labels(.all, ["bug", "l-ui"])])] {
            let typed = TypedRule(.all, [[line, high]], context, names)
            XCTAssertEqual(read(typed.text, typed), [[line, high]], typed.text)
            let two = TypedRule(.all, [[line], [high]], context, names)
            XCTAssertEqual(read(two.text, two), [[line], [high]], two.text)
        }
    }

    /// An or-chip alone in a set among others, and "started" as a condition of a rule of any status.
    func testBracketsAndStatusReadBack() {
        let orChip = RuleLine.group([overdue, started])
        for (show, sets) in [(RuleForm.Show.open, [[orChip], [high]]), (.all, [[started]]), (.all, [[started, bug]]), (.all, [[started], [high]]),
                             (.open, [[orChip]]), (.all, [[orChip, bug]])] {
            let typed = TypedRule(show, sets, context(), names)
            XCTAssertEqual(readRule(typed.text, typed.context), .read(show, sets), typed.text)
        }
    }

    /// A chip with nothing chosen yet, still there while its sheet slides away, asks nothing and says nothing.
    func testAChipWithNothingChosenIsNotInTheWords() {
        for blank in [RuleLine.labels(.any, []), .title(""), .priority(.isOne, [])] {
            XCTAssertEqual(TypedRule(.open, [[bug, blank]], context(), names).text, "is:open #bug")
            XCTAssertEqual(TypedRule(.open, [[blank], [bug]], context(), names).text, "is:open #bug")
        }
        XCTAssertEqual(TypedRule(.open, [[.labels(.any, [])]], context(), names).text, "is:open")
    }

    func testTypingByHandIsForgivingAboutCaseAndBrackets() {
        XCTAssertEqual(readRule("is:open overdue OR !HIGH due:week", context()), .read(.open, [[overdue], [high, week]]))
        XCTAssertEqual(readRule("~napkinos", context()), .read(.all, [[.lists(.any, ["l2"])]]))
        XCTAssertEqual(readRule("DUE:20-dec-2026", context()), .read(.all, [[.date(RuleDate(BuiltIns.due, .on, .on(LocalDate("2026-12-20")!)))]]))
        XCTAssertEqual(readRule("", context()), .read(.all, [[]]))
    }

    func testWrongWordsSayWhy() {
        func why(_ text: String) -> String { if case let .wrong(w) = readRule(text, context()) { return w }; return "" }
        XCTAssertEqual(why("#nope"), "There is no label called #nope.")
        XCTAssertTrue(why("due:week OR").contains("OR needs"))
        XCTAssertTrue(why("(overdue").contains("never closed"))
        XCTAssertTrue(why("banana").contains("isn't a word"))
        XCTAssertTrue(why("due:someday-maybe").contains("isn't a day"))
        // Android's `toInt` throws here; no number a person types should end the app.
        XCTAssertTrue(why("due:in-99999999999-days").contains("isn't a day"))
        // A length too long to hold was read as none at all, which every task has.
        XCTAssertTrue(why("focus:>=99999999999m").contains("isn't a length"))
        XCTAssertTrue(why("focus:<99999999h").contains("isn't a length"))
    }

    func testTheLineOverAListsNameUsesTheChipsWords() {
        XCTAssertEqual(ruleBrief(.open, [[week, high, bug]], names), "Due this week · High · #bug")
        XCTAssertEqual(ruleBrief(.open, [[.date(RuleDate(BuiltIns.due, .onOrBefore))], [.date(RuleDate(BuiltIns.deadline, .onOrBefore))]], names),
                       "Either due today or earlier, or deadline today or earlier")
        XCTAssertEqual(ruleBrief(.started, [[mine]], names), "Started · Assigned to me")
        XCTAssertEqual(ruleBrief(.open, [[]], names), "")
    }

    func testCurlyQuotesTypedByTheKeyboardAreStraightenedAndATitlesOwnAreNot() {
        XCTAssertEqual(straightQuotes("#bug “", was: "#bug "), "#bug \"")
        XCTAssertEqual(straightQuotes("#bug \"photo”", was: "#bug \"photo"), "#bug \"photo\"")
        XCTAssertEqual(straightQuotes("\"say “hi”\" #bug", was: "\"say “hi”\" #bu"), "\"say “hi”\" #bug")
        XCTAssertEqual(straightQuotes("", was: "“"), "")
    }

    // MARK: on this phone

    func testAListsRuleIsNamedFromTheIndex() {
        var ix = WorkspaceIndex()
        ix.places = [Place(id: ""), Place(id: "here", slug: "owner/shared")]
        ix.labels = [LabelDef(id: ":label:bug", name: "bug")]
        ix.labelRows = [":label:bug": "bug"]
        ix.labelHues = [":label:bug": LabelHue(color: nil, stamp: 0)]
        ix.nodes["l1"] = Node(id: "l1", workspaceId: "", parentId: nil, type: NodeType.list, title: "**Home**", rank: "a", done: false,
                              inProgress: false, indent: 0, systemKey: nil, createdAt: 0)
        let rule = RuleForm(workspaces: ["there"], lines: [.labels(.any, ["far:label:bug"]), .lists(.none, ["l1", "gone"])])
        let def = SmartListDef(nodeId: "s", filterJson: FilterJSON.encode(rule.filter(.init(slugs: ["there": "Owner/Shared"]))))
        XCTAssertEqual(ix.ruleBrief(def), "#bug · Not in Home, a deleted list")
        // The workspace another phone named is this one's.
        XCTAssertEqual(ix.ruleForm(def).workspaces, ["here"])
        XCTAssertEqual(ix.priorityLevels, ["High", "Medium", "Low"])
    }
}
