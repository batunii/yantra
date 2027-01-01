import SwiftUI
import YantraCore

/// What a chip opens into: the sheets of `SmartListBuilder.kt`, one per kind of line.
struct RuleLineEditor: View {
    let line: RuleLine
    /// Whether `line` is on the page, or only what this kind would start from.
    let chosen: Bool
    let lists: [Node]
    let onChange: (RuleLine) -> Void
    @EnvironmentObject var model: AppModel

    var body: some View {
        switch line {
        case let .date(d): RuleDateSheet(date: d, chosen: chosen) { onChange(.date($0)) }
        case let .priority(op, levels): PrioritySheet(op: op, levels: levels, scale: model.index.priorityLevels, onChange: onChange)
        case let .labels(pick, ids): RuleLabelsSheet(pick: pick, ids: ids, onChange: onChange)
        case let .lists(pick, ids): listsSheet(pick, ids)
        case let .assignee(who, name, not): assignee(who, name, not)
        case let .title(text, not): title(text, not)
        case let .subtasks(op): subtasks(op)
        case let .time(op, minutes): time(op, minutes)
        case let .started(value): started(value)
        case .group, .raw: EmptyView()
        }
    }

    @ViewBuilder
    private func listsSheet(_ pick: LabelPick, _ ids: [String]) -> some View {
        let out = pick == .none
        Ways([(false, "In any of"), (true, "In none of")], chosen: out) { onChange(.lists($0 ? .none : .any, ids)) }
        FindAndPick(items: lists.map { PickItem(id: $0.id, name: model.index.ruleListName($0), changed: $0.updatedAt) },
                    isOn: { ids.contains($0.id) }, noun: "list",
                    onToggle: { item in
                        onChange(.lists(pick, ids.contains(item.id) ? ids.filter { $0 != item.id } : ids + [item.id]))
                    },
                    shown: { (out && ids.contains($0.id) ? "Not " : "") + $0.name })
        QuietText(out ? "Everything outside these lists." : "A list includes its groups and subtasks.")
    }

    @ViewBuilder
    private func assignee(_ who: Who, _ name: String, _ not: Bool) -> some View {
        YFlow(spacing: 8) {
            SelectChip(label: "me", selected: who == .me && !not) { onChange(.assignee(.me)) }
            SelectChip(label: "not me", selected: who == .me && not) { onChange(.assignee(.me, not: true)) }
            SelectChip(label: "someone else", selected: who == .someoneElse) { onChange(.assignee(.someoneElse)) }
            SelectChip(label: "nobody", selected: who == .nobody) { onChange(.assignee(.nobody)) }
            SelectChip(label: "anybody", selected: who == .anybody) { onChange(.assignee(.anybody)) }
            SelectChip(label: "a person", selected: who == .person && !not) { onChange(.assignee(.person, name: name)) }
            SelectChip(label: "not a person", selected: who == .person && not) { onChange(.assignee(.person, name: name, not: true)) }
        }
        if who == .person {
            RuleField(text: Binding(get: { name }, set: { onChange(.assignee(.person, name: $0, not: not)) }),
                      placeholder: "GitHub login", plainWords: true)
        }
    }

    @ViewBuilder
    private func title(_ text: String, _ not: Bool) -> some View {
        YFlow(spacing: 8) {
            SelectChip(label: "contains", selected: !not) { onChange(.title(text, not: false)) }
            SelectChip(label: "doesn't contain", selected: not) { onChange(.title(text, not: true)) }
        }
        RuleField(text: Binding(get: { text }, set: { onChange(.title($0, not: not)) }), placeholder: "Words in the title", plainWords: true)
            .accessibilityIdentifier("smart.titleWords")
    }

    private func subtasks(_ op: SubtaskOp) -> some View {
        YFlow(spacing: 8) {
            ForEach(SubtaskOp.allCases, id: \.self) { o in
                SelectChip(label: o.label, selected: op == o) { onChange(.subtasks(o)) }
            }
        }
    }

    @ViewBuilder
    private func time(_ op: TimeOp, _ minutes: Int) -> some View {
        YFlow(spacing: 8) {
            ForEach(TimeOp.allCases, id: \.self) { o in
                SelectChip(label: o.label, selected: op == o) { onChange(.time(o, minutes: minutes)) }
            }
        }
        if op == .atLeast || op == .lessThan {
            YFlow(spacing: 8) {
                ForEach([15, 30, 60, 120, 240, 480], id: \.self) { m in
                    SelectChip(label: Durations.short(m), selected: minutes == m) { onChange(.time(op, minutes: m)) }
                }
            }
            NumberField(value: minutes, placeholder: "Minutes") { onChange(.time(op, minutes: $0)) }
        }
    }

    private func started(_ value: Bool) -> some View {
        YFlow(spacing: 8) {
            SelectChip(label: "is started", selected: value) { onChange(.started(true)) }
            SelectChip(label: "is not started", selected: !value) { onChange(.started(false)) }
        }
    }
}

/// Two or three named ways of one thing, as a segmented row.
private struct Ways<T: Hashable>: View {
    let ways: [(value: T, label: String)]
    let chosen: T
    let onPick: (T) -> Void
    init(_ ways: [(T, String)], chosen: T, onPick: @escaping (T) -> Void) {
        self.ways = ways.map { (value: $0.0, label: $0.1) }
        self.chosen = chosen
        self.onPick = onPick
    }
    var body: some View {
        HStack(spacing: 8) {
            ForEach(ways, id: \.value) { way in
                SelectChip(label: way.label, selected: chosen == way.value, stretch: true) { onPick(way.value) }
                    .accessibilityIdentifier("smart.way.\(way.label)")
            }
        }
    }
}

// MARK: - dates

private struct RuleDateSheet: View {
    let date: RuleDate
    let chosen: Bool
    let onChange: (RuleDate) -> Void
    /// Due or Deadline, before there is a line to hold it.
    @State private var field: String
    @State private var custom: Bool

    init(date: RuleDate, chosen: Bool, onChange: @escaping (RuleDate) -> Void) {
        self.date = date
        self.chosen = chosen
        self.onChange = onChange
        _field = State(initialValue: date.defId)
        _custom = State(initialValue: chosen && WhenPreset.of(date) == nil)
    }

    var body: some View {
        let preset = chosen ? WhenPreset.of(date) : nil
        Ways([(BuiltIns.due, "Due"), (BuiltIns.deadline, "Deadline")], chosen: chosen ? date.defId : field) { d in
            field = d
            if chosen { var moved = date; moved.defId = d; onChange(moved) }
        }
        YFlow(spacing: 8) {
            ForEach(WhenPreset.allCases, id: \.self) { p in
                SelectChip(label: p.label, selected: !custom && preset == p) { custom = false; onChange(p.date(field)) }
                    .accessibilityIdentifier("smart.when.\(p.label)")
            }
            SelectChip(label: "Custom…", selected: custom) {
                custom.toggle()
                if custom, !chosen { onChange(RuleDate(field, .onOrBefore, .today)) }
            }
            .accessibilityIdentifier("smart.when.Custom")
        }
        if custom {
            // The whole editor, once asked for: before, after, between, any day.
            DateEditor(date: chosen ? date : RuleDate(field, .onOrBefore, .today)) { field = $0.defId; onChange($0) }
        } else {
            QuietText("Custom… is for before, after or between particular days.")
        }
    }
}

private struct DateEditor: View {
    let date: RuleDate
    let onChange: (RuleDate) -> Void

    private func with(_ edit: (inout RuleDate) -> Void) { var d = date; edit(&d); onChange(d) }

    var body: some View {
        YFlow(spacing: 8) {
            ForEach(DateOp.allCases, id: \.self) { o in
                SelectChip(label: o.label, selected: date.op == o) { with { $0.op = o } }
                    .accessibilityIdentifier("smart.op.\(o.label)")
            }
        }
        if date.op == .within {
            YFlow(spacing: 8) {
                ForEach(DaySpan.allCases, id: \.self) { s in
                    SelectChip(label: s.label, selected: date.span == s) { with { $0.span = s } }
                }
            }
        } else if date.op == .between {
            SectionLabel(text: "From")
            DayPicker(day: date.day) { day in with { $0.day = day } }
            SectionLabel(text: "To")
            DayPicker(day: date.until) { day in with { $0.until = day } }
            QuietText("Both days are included.")
        } else if date.op.days == 1 {
            DayPicker(day: date.day) { day in with { $0.day = day } }
        }
    }
}

/// Choosing a day: one that moves (tomorrow, Friday, the end of next week, in 10 days) or one that does
/// not (a date off the calendar).
///
/// Its own small calendar rather than the due sheet: that one carries a time and a reminder, and a
/// condition wants a bare day.
private struct DayPicker: View {
    let day: DayRef
    let onPick: (DayRef) -> Void
    @State private var calendar = false
    /// Counting days: 1 for "in … days", -1 for "… days ago", 0 for neither. Its own state, because 1 and 0
    /// are days with names, and the field must not go away, or refuse them, on the way to typing 14.
    @State private var counting: Int
    /// What "in … days" and "a date" open, under the chips and so under the fold of the sheet.
    @State private var opened = UUID()
    @Environment(\.reveal) private var reveal

    init(day: DayRef, onPick: @escaping (DayRef) -> Void) {
        self.day = day
        self.onPick = onPick
        _counting = State(initialValue: day.rel == .day && day.n > 1 ? 1 : day.rel == .day && day.n < -1 ? -1 : 0)
    }

    private static let near: [DayRef] = [.today, .days(1), .days(-1)]
    private static let weekdays = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]
    private static let ends: [DayRef] = [DayRef(rel: .weekStart), DayRef(rel: .weekEnd), DayRef(rel: .weekStart, n: 1),
                                         DayRef(rel: .weekEnd, n: 1), DayRef(rel: .monthStart), DayRef(rel: .monthEnd)]

    private func pick(_ d: DayRef) { calendar = false; counting = 0; onPick(d) }
    /// What was counted stays when the direction changes; from a day with a name it starts at a week.
    private func count(_ way: Int) {
        let n = day.rel == .day && abs(day.n) > 1 ? abs(day.n) : 7
        calendar = false
        counting = way
        onPick(.days(way * n))
    }
    private func short(_ d: DayRef) -> String {
        let words = dayWords(d)
        return words.hasPrefix("the ") ? String(words.dropFirst(4)) : words
    }

    var body: some View {
        YFlow(spacing: 8) {
            ForEach(Self.near.indices, id: \.self) { i in chip(dayWords(Self.near[i]), Self.near[i]) }
            ForEach(Self.weekdays.indices, id: \.self) { i in chip(Self.weekdays[i], .weekday(i + 1)) }
            ForEach(Self.ends.indices, id: \.self) { i in chip(short(Self.ends[i]), Self.ends[i]) }
            SelectChip(label: "in … days", selected: counting > 0) { count(1) }
                .accessibilityIdentifier("smart.day.in")
            SelectChip(label: "… days ago", selected: counting < 0) { count(-1) }
                .accessibilityIdentifier("smart.day.ago")
            SelectChip(label: day.date != nil ? dayWords(day) : "a date", selected: day.date != nil || calendar) {
                withAnimation { calendar.toggle() }
            }
            .accessibilityIdentifier("smart.day.date")
        }
        .onChange(of: counting) { _, now in if now != 0 { show() } }
        .onChange(of: calendar) { _, now in if now { show() } }
        if counting != 0, !calendar {
            // As typed: 1 is tomorrow and 0 is today, and the rule says so.
            NumberField(value: abs(day.n), placeholder: "Days") { n in onPick(.days(counting * n)) }.id(opened)
        }
        if calendar {
            SmallMonth(selected: day.date.flatMap { LocalDate($0) }) { pick(.on($0)) }.id(opened)
        }
    }

    /// Once it has been laid out: until then there is nowhere to scroll to.
    private func show() { DispatchQueue.main.async { reveal(opened) } }

    private func chip(_ label: String, _ d: DayRef) -> some View {
        SelectChip(label: label, selected: counting == 0 && day == d) { pick(d) }
            .accessibilityIdentifier("smart.day.\(label)")
    }
}

/// Scrolls a chip's sheet to something that has just been opened in it.
struct Reveal {
    var to: (UUID) -> Void = { _ in }
    func callAsFunction(_ place: UUID) { to(place) }
}

private struct RevealKey: EnvironmentKey { static let defaultValue = Reveal() }

extension EnvironmentValues {
    var reveal: Reveal {
        get { self[RevealKey.self] }
        set { self[RevealKey.self] = newValue }
    }
}

/// One month of days to pick from. Not the system's picker, which says nothing when the day it opened on
/// is the one tapped.
private struct SmallMonth: View {
    let selected: LocalDate?
    let onPick: (LocalDate) -> Void
    @State private var month: LocalDate
    @Environment(\.y) private var y

    init(selected: LocalDate?, onPick: @escaping (LocalDate) -> Void) {
        self.selected = selected
        self.onPick = onPick
        let start = selected ?? LocalDate.today()
        _month = State(initialValue: LocalDate(year: start.year, month: start.month, day: 1))
    }

    var body: some View {
        let days = monthGrid(month)
        VStack(spacing: 4) {
            HStack {
                NavCircle(mark: .back, label: "Previous month") { month = CalendarNav.monthAdding(month, -1) }
                Spacer()
                Text("\(CalendarText.monthName(month)) \(String(month.year))").font(Face.text(14, .bold)).foregroundStyle(y.ink)
                Spacer()
                NavCircle(mark: .forward, label: "Next month") { month = CalendarNav.monthAdding(month, 1) }
            }
            ForEach(0..<6, id: \.self) { row in
                HStack(spacing: 0) {
                    ForEach(0..<7, id: \.self) { col in cell(days[row * 7 + col]) }
                }
            }
        }
        .ruleTile()
    }

    private func cell(_ day: LocalDate) -> some View {
        let on = day == selected
        let ink = on ? y.accentText : day.month == month.month ? y.ink : y.dim
        return Button { onPick(day) } label: {
            Text("\(day.day)").font(Face.text(14, on ? .bold : .medium)).foregroundStyle(ink)
                .frame(maxWidth: .infinity, minHeight: 40)
                .background(RoundedRectangle(cornerRadius: Layout.blockRadius).fill(on ? y.accentFill : .clear))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Dates.long(day))
        .accessibilityAddTraits(on ? [.isSelected] : [])
        .accessibilityIdentifier("smart.date.\(day)")
    }
}

/// A count. Its own text, so the field can be emptied on the way to typing a different number. What is typed
/// is never written back: `onValue` must take the number as it is, so the value only ever differs from the
/// text when something other than the field changed it, such as a chip for the same thing.
private struct NumberField: View {
    let value: Int
    let placeholder: String
    let onValue: (Int) -> Void
    @State private var text = ""
    var body: some View {
        RuleField(text: Binding(get: { text }, set: { typed in
            text = String(typed.filter { $0.isASCII && $0.isNumber }.prefix(5))
            if let n = Int(text) { onValue(n) }
        }), placeholder: placeholder)
        .keyboardType(.numberPad)
        .frame(width: 132)
        .onAppear { text = String(value) }
        .onChange(of: value) { _, now in if Int(text) != now { text = String(now) } }
        .accessibilityIdentifier("smart.number")
    }
}

// MARK: - priority

private struct PrioritySheet: View {
    let op: PriorityOp
    let levels: [String]
    let scale: [String]
    let onChange: (RuleLine) -> Void

    private func same(_ a: String, _ b: String) -> Bool { LabelCanon.key(a) == LabelCanon.key(b) }

    var body: some View {
        let leftOut = op == .isNot
        let held = op == .none || op == .any ? [] : levels
        Ways([(false, "Any of"), (true, "None of")], chosen: leftOut) { onChange(.priority($0 ? .isNot : .isOne, held)) }
        YFlow(spacing: 8) {
            ForEach(scale, id: \.self) { p in
                let on = held.contains { same($0, p) }
                SelectChip(label: leftOut && on ? "Not \(p)" : p, selected: on) {
                    onChange(.priority(leftOut ? .isNot : .isOne, on ? held.filter { !same($0, p) } : held + [p]))
                }
                .accessibilityIdentifier("smart.priority.\(p)")
            }
            SelectChip(label: "No priority", selected: op == .none) { onChange(.priority(.none)) }
                .accessibilityIdentifier("smart.priority.none")
        }
        QuietText(leftOut ? "Tasks with none of these priorities, including tasks with none at all." : "Pick more than one to show any of them.")
    }
}

// MARK: - labels

private struct RuleLabelsSheet: View {
    let pick: LabelPick
    let ids: [String]
    let onChange: (RuleLine) -> Void
    @EnvironmentObject var model: AppModel

    private func has(_ id: String) -> Bool { ids.contains { LabelCanon.sameTag($0, id) } }

    var body: some View {
        Ways([(LabelPick.any, "Any of"), (.all, "All of"), (.none, "None of")], chosen: pick) { onChange(.labels($0, ids)) }
        FindAndPick(items: items, isOn: { has($0.id) }, noun: "label",
                    onToggle: { item in
                        onChange(.labels(pick, has(item.id) ? ids.filter { !LabelCanon.sameTag($0, item.id) } : ids + [item.id]))
                    },
                    onMake: make,
                    // Left out, it says so: "None of" chosen chips must not read like "Any of" ones.
                    shown: { (pick == .none && has($0.id) ? "Not #" : "#") + $0.name })
        QuietText(note)
    }

    /// Android sorts by when the label's own row last changed. A label has no such time in the files, so
    /// here it is the last change to a page that wears it.
    private var items: [PickItem] {
        var changed: [String: Int64] = [:]
        for n in model.index.nodes.values {
            for l in n.labels { changed[LabelCanon.key(l)] = max(changed[LabelCanon.key(l)] ?? 0, n.updatedAt) }
        }
        return model.index.labelTags.map { PickItem(id: $0.id, name: $0.name, changed: changed[LabelCanon.key($0.name)] ?? 0) }
    }

    private var note: String {
        switch pick {
        case .any: return "Tasks with at least one of these labels."
        case .all: return "Only tasks that carry every one of these labels."
        case .none: return "Tasks without any of these labels."
        }
    }

    private func make(_ wanted: String) {
        model.write { _ = try model.writer.upsertLabel(wanted, known: model.index) }
        // The index follows a write a turn later, and the label is wanted now.
        model.reindex()
        let key = LabelCanon.key(LabelCanon.wordFor(wanted))
        guard let made = model.index.labelTags.first(where: { LabelCanon.key($0.name) == key }), !has(made.id) else { return }
        onChange(.labels(pick, ids + [made.id]))
    }
}

// MARK: - one of many

private struct PickItem: Identifiable {
    let id: String
    let name: String
    let changed: Int64
}

/// Pick some of many: what is chosen, a field to find the rest, and a short shelf of the likeliest.
///
/// Built for the day there are two hundred labels, not the day there are fifteen. Every option as a chip
/// is fine at fifteen and a wall at sixty, so the shelf never holds more than eight at rest:
///
///     chosen      always shown, first, so what the rule says is never off-screen
///     at rest     the most recently touched of the rest, up to the shelf, and "All N" to see every one
///     typing      only the matches, best first (starts-with before contains), capped the same way; past
///                 the cap it says how many more match, so the answer is "keep typing"
///
/// `onMake` adds "Make …" when what was typed matches nothing exactly; nil where making one is not a thing
/// (lists are made on Home, not from inside a rule).
private struct FindAndPick: View {
    let items: [PickItem]
    let isOn: (PickItem) -> Bool
    let noun: String
    let onToggle: (PickItem) -> Void
    var onMake: ((String) -> Void)? = nil
    /// The chip's words, where they differ from the searchable name ("Not #someday").
    let shown: (PickItem) -> String
    @Environment(\.y) private var y
    @State private var find = ""
    @State private var all = false

    /// At most this many at rest, chosen ones included: two or three rows of chips on a phone.
    private static let shelf = 8

    private func key(_ item: PickItem) -> String { LabelCanon.key(item.name) }

    private func candidates(_ q: String, _ rest: [PickItem]) -> [PickItem] {
        if q.isEmpty {
            return rest.sorted { $0.changed != $1.changed ? $0.changed > $1.changed : key($0) < key($1) }
        }
        return rest.filter { key($0).contains(q) }.sorted { a, b in
            let first = key(a).hasPrefix(q), second = key(b).hasPrefix(q)
            return first != second ? first : key(a) < key(b)
        }
    }

    var body: some View {
        let wanted = find.trimmingCharacters(in: .whitespaces)
        let q = LabelCanon.key(wanted)
        let chosen = items.filter(isOn)
        let rest = items.filter { !isOn($0) }
        let found = candidates(q, rest)
        let room = max(Self.shelf - chosen.count, 3)
        let offered = all && q.isEmpty ? found.sorted { key($0) < key($1) } : Array(found.prefix(room))
        let hidden = found.count - offered.count

        if items.count > Self.shelf || onMake != nil {
            RuleField(text: $find, placeholder: items.isEmpty ? "Name a new \(noun)" : onMake != nil ? "Find or make a \(noun)" : "Find a \(noun)",
                      plainWords: true)
                .accessibilityIdentifier("smart.find")
        }
        YFlow(spacing: 8) {
            ForEach(chosen) { item in chip(item, true) }
            ForEach(offered) { item in chip(item, false) }
            if let onMake, !q.isEmpty, !items.contains(where: { key($0) == q }) {
                SelectChip(label: "Make “\(wanted)”", selected: false, mark: .add) { onMake(wanted); find = "" }
                    .accessibilityIdentifier("smart.make")
            }
        }
        if !q.isEmpty, hidden > 0 {
            Text("\(hidden) more match — keep typing").font(Face.text(12.5)).foregroundStyle(y.dim)
        } else if !q.isEmpty, found.isEmpty, onMake == nil, !chosen.contains(where: { key($0).contains(q) }) {
            Text("No \(noun) called that").font(Face.text(12.5)).foregroundStyle(y.dim)
        } else if q.isEmpty, hidden > 0 || all {
            WordKey(label: all ? "Show fewer" : "All \(rest.count) \(noun)s") { all.toggle() }
        }
    }

    private func chip(_ item: PickItem, _ on: Bool) -> some View {
        SelectChip(label: shown(item), selected: on) { onToggle(item) }
            .accessibilityIdentifier("smart.pick.\(item.name)")
    }
}
