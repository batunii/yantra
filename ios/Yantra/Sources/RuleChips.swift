import SwiftUI
import YantraCore

/// What the sheet is open on: one chip of one set, or one of the rule-wide questions.
private struct RuleTarget: Equatable, Identifiable {
    enum Ask: Equatable { case status, place, add, more, chip(ChipKind?) }
    var set = 0
    /// Nil until the line says something and is put on the page.
    var index: Int?
    var ask: Ask = .status
    /// Which opening this is, so a sheet's own state starts fresh each time.
    var opening = UUID()
    /// The sheet it is drawn on. From "Add" to what is added is another opening on the same sheet.
    var id = UUID()
}

/// The name over a chip's sheet. It remembers the one it was first drawn with, for the UI tests: they look
/// once the page is still, and by then a wrong first name has faded away.
private struct RuleSheetTitle: View {
    let words: String
    @State private var first: String
    @Environment(\.y) private var y

    init(_ words: String) {
        self.words = words
        _first = State(initialValue: words)
    }

    var body: some View {
        Text(words).font(Face.display(22)).foregroundStyle(y.ink)
            .accessibilityIdentifier("smart.sheet.title")
        #if DEBUG
            .accessibilityValue(CommandLine.arguments.contains("-uitest") ? first : "")
        #endif
    }
}

/// The rule as chips, for everyone: no simple mode and pro mode, one builder that grows — `RuleChips` in
/// `SmartListBuilder.kt`.
///
///     one set       every question on the page as a chip — set ones in the accent, the rest quiet — so a
///                   first-timer sees what can be asked without opening anything
///     "none of"     inside each chip's sheet, so leaving things out is a tap, not a minus sign
///     more sets     "Or another set": each set a tile of what it asks; a task shows if it fits any
///
/// Every edit is live: the count under the chips moves as a chip changes, sheet open or not. A chip that
/// ends up saying nothing (no labels left chosen) is dropped when its sheet closes.
struct RuleChips: View {
    @Binding var form: RuleForm
    @Binding var sets: [[RuleLine]]
    let lists: [Node]
    let count: Int
    /// Why the typed words don't read, or nil. The builder's, because what is saved is the last rule that
    /// did, and that is not what the field says.
    @Binding var typedWrong: String?
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y

    @State private var target = RuleTarget()
    /// The sheet that is up, as it was opened. It is handed its first target, because state only the sheet
    /// reads is a frame behind when it is first drawn, and the sheet came up as "Status" and then changed.
    @State private var sheet: RuleTarget?
    /// "Type instead": the rule as words in a field, read back into chips as it is typed.
    @State private var typing: String?
    /// What the words stand for, settled when typing starts.
    @State private var context: QueryContext?

    var body: some View {
        Group {
            if let text = typing { typedRule(text) } else { chips }
        }
        .sheet(item: $sheet, onDismiss: {
            // Not when another chip was pressed while the sheet was going: it points at a place in `sets`.
            if sheet == nil { sets = pruned(sets) }
        }) { opened in asking(target.id == opened.id ? target : opened) }
    }

    // MARK: the page

    private var names: RuleNames { model.index.ruleNames }
    private var priorities: [String] { model.index.priorityLevels }
    private var workspaces: [(id: String, name: String)] { model.allStores.map { ($0.id, model.workspaceName($0.id)) } }
    /// Workspaces the rule names and this phone does not have.
    private func strangers(_ open: [(id: String, name: String)]) -> [String] {
        form.workspaces.filter { id in !open.contains { $0.id == id } }.sorted()
    }

    private func pruned(_ all: [[RuleLine]]) -> [[RuleLine]] {
        let said = all.map { $0.filter(\.saysSomething) }
        guard said.count > 1 else { return said }
        let kept = said.filter { !$0.isEmpty }
        return kept.isEmpty ? [[]] : kept
    }

    private func ask(_ what: RuleTarget.Ask, set: Int = 0, index: Int? = nil) {
        show(RuleTarget(set: set, index: index, ask: what))
    }

    private func show(_ next: RuleTarget) {
        var next = next
        if let sheet { next.id = sheet.id } else { sheet = next }
        target = next
    }

    /// Opens a kind nothing asks about yet. One whose first state is already a condition ("assigned to
    /// me") is added by that; the others are added by the first thing chosen.
    private func open(_ kind: ChipKind, in set: Int) {
        var next = RuleTarget(set: set, ask: .chip(kind))
        if ChipKind.addedOnOpen.contains(kind), sets.indices.contains(set) {
            next.index = sets[set].count
            sets[set].append(kind.blank)
        }
        show(next)
    }

    /// Writes `line` where the sheet points — a new chip when it has no place yet — and points there.
    private func put(_ line: RuleLine) {
        guard sets.indices.contains(target.set) else { return }
        if let at = target.index, sets[target.set].indices.contains(at) {
            sets[target.set][at] = line
        } else {
            target.index = sets[target.set].count
            sets[target.set].append(line)
        }
    }

    private var chips: some View {
        let names = self.names
        return VStack(alignment: .leading, spacing: 10) {
            if sets.count <= 1 {
                let set = sets.first ?? []
                SectionLabel(text: "Show tasks that are")
                YFlow(spacing: 8) {
                    ruleWide
                    lines(set, 0, names)
                    ForEach(ChipKind.common.filter { k in !set.contains { $0.kind == k } }, id: \.self) { k in
                        SelectChip(label: k.label, selected: false) { open(k, in: 0) }
                            .accessibilityIdentifier("smart.add.\(k.label)")
                    }
                    SelectChip(label: "More", selected: false, mark: .add) { ask(.more) }
                        .accessibilityIdentifier("smart.more")
                }
            } else {
                SectionLabel(text: "Show")
                YFlow(spacing: 8) { ruleWide }
                ForEach(sets.indices, id: \.self) { s in tile(s, names) }
            }
            anotherSet
            words(names)
            WordKey(label: "Type instead") {
                startTyping()
            }
            .accessibilityIdentifier("smart.type")
        }
    }

    /// Status and, with more than one workspace, where to look.
    @ViewBuilder
    private var ruleWide: some View {
        SelectChip(label: form.show == .all ? "Any status" : form.show.label, selected: form.show != .all) { ask(.status) }
            .accessibilityIdentifier("smart.status")
        let open = workspaces
        let away = strangers(open)
        if open.count > 1 || !away.isEmpty {
            let named = open.filter { form.workspaces.contains($0.id) }.map(\.name) + away.map { form.slugs[$0] ?? "Unknown workspace" }
            SelectChip(label: named.isEmpty ? "Everywhere" : named.joined(separator: ", "), selected: !named.isEmpty) { ask(.place) }
                .accessibilityIdentifier("smart.where")
        }
    }

    private func lines(_ set: [RuleLine], _ s: Int, _ names: RuleNames) -> some View {
        ForEach(Array(set.enumerated()), id: \.offset) { i, line in
            SelectChip(label: line.chipWords(names), selected: true) { ask(.chip(line.kind), set: s, index: i) }
                .accessibilityIdentifier("smart.chip.\(s).\(i)")
        }
    }

    private func tile(_ s: Int, _ names: RuleNames) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                SectionLabel(text: s == 0 ? "Tasks that are" : "Or tasks that are")
                Spacer()
                Button {
                    var left = sets
                    left.remove(at: s)
                    sets = pruned(left)
                } label: {
                    YantraIcon(mark: .close, size: YantraIcons.small, tint: y.dim).frame(width: 44, height: 32).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Remove this set")
                .accessibilityIdentifier("smart.removeSet.\(s)")
            }
            YFlow(spacing: 8) {
                lines(sets.indices.contains(s) ? sets[s] : [], s, names)
                SelectChip(label: "Add", selected: false, mark: .add) { ask(.add, set: s) }
                    .accessibilityIdentifier("smart.addTo.\(s)")
            }
        }
        .ruleTile()
    }

    private var anotherSet: some View {
        HStack {
            WordKey(label: "Or another set", mark: .add) {
                let now = pruned(sets)
                let grown = now.count == 1 && now[0].isEmpty ? now : now + [[]]
                sets = grown
                ask(.add, set: grown.count - 1)
            }
            .accessibilityIdentifier("smart.anotherSet")
            Spacer(minLength: 8)
            Text(sets.count > 1 ? "A task shows if it fits any set" : "For “this, or else that”")
                .font(Face.text(12)).foregroundStyle(y.dim).multilineTextAlignment(.trailing)
        }
    }

    // MARK: the words

    /// The rule in quick-add words, coloured as quick add colours them.
    @ViewBuilder
    private func words(_ names: RuleNames) -> some View {
        let said = ruleWords(form.show, sets, names)
        if !said.isEmpty {
            coloured(said).font(Face.text(12.5, .bold)).lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("smart.words")
        }
    }

    private func coloured(_ said: [RuleWord]) -> Text {
        let tags = model.index.labelTags
        var out = Text("In words: ").foregroundColor(y.dim)
        for (i, w) in said.enumerated() {
            if i > 0, said[i - 1].text != "(", w.text != ")" { out = out + Text(" ") }
            out = out + Text(w.text).foregroundColor(ink(w, tags))
        }
        return out
    }

    private func ink(_ w: RuleWord, _ tags: [MetaTag]) -> Color {
        switch w.kind {
        case .status, .join: return y.muted
        case .date: return y.due
        case .priority: return y.overdue
        case .list: return y.accentText
        case .person: return y.secondary
        case .plain: return y.ink
        case .label:
            let tag = w.labelId.flatMap { id in tags.first { LabelCanon.sameTag($0.id, id) } }
            guard let stored = tag?.colour else { return y.secondary }
            return Color(argb: UInt32(truncatingIfNeeded: LabelPalette.display(stored, dark: y.dark)))
        }
    }

    /// The rule as words to edit. Each keystroke that reads as a rule changes the chips, and the count,
    /// at once; one that doesn't says why, under the field, and changes nothing.
    private func typedRule(_ text: String) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionLabel(text: "Show tasks matching")
            TextField("", text: Binding(get: { typing ?? text }, set: read), axis: .vertical)
                .font(Face.text(15, .bold)).foregroundStyle(y.ink).tint(y.accent)
                .autocorrectionDisabled().textInputAutocapitalization(.never).keyboardType(.asciiCapable)
                .padding(.horizontal, 14).padding(.vertical, 13)
                .background(RoundedRectangle(cornerRadius: Layout.cardRadius).fill(y.cardBg))
                .accessibilityLabel("The rule in words")
                .accessibilityIdentifier("smart.typed")
            if let why = typedWrong {
                Text(why).font(Face.text(12.5)).foregroundStyle(y.secondary).fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("smart.wrong")
            } else {
                QuietText("Space means all of these, a comma any of them, - leaves out, and OR joins sets. #label ~list @person !priority due:week")
            }
            WordKey(label: "Back to chips") {
                typing = nil
                typedWrong = nil
                sets = pruned(sets)
            }
            .accessibilityIdentifier("smart.chips")
        }
    }

    private func startTyping() {
        let ix = model.index
        let known = QueryContext(labels: ix.labelTags.map { (id: $0.id, name: $0.name) },
                                 lists: lists.map { (id: $0.id, name: ix.ruleListName($0)) }, priorities: priorities)
        let typed = TypedRule(form.show, sets, known, names)
        context = typed.context
        typedWrong = nil
        typing = typed.text
    }

    private func read(_ raw: String) {
        let text = straightQuotes(raw, was: typing ?? "")
        guard text != typing else { return }
        typing = text
        guard let context else { return }
        switch readRule(text, context) {
        case let .read(show, read):
            typedWrong = nil
            form.show = show
            sets = read
        case let .wrong(why):
            typedWrong = why
        }
    }

    // MARK: the sheet

    private func line(_ target: RuleTarget) -> RuleLine? {
        guard let at = target.index, sets.indices.contains(target.set), sets[target.set].indices.contains(at) else { return nil }
        return sets[target.set][at]
    }

    private func title(_ target: RuleTarget) -> String {
        switch target.ask {
        case .status: return "Status"
        case .place: return "Look in"
        case .add: return "Add to this set"
        case .more: return "More"
        case .chip(.title?): return "Title has"
        case let .chip(kind): return kind?.label ?? "Condition"
        }
    }

    private func asking(_ target: RuleTarget) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            RuleSheetTitle(title(target)).padding(.bottom, 14)
            ScrollViewReader { scroll in
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) { asked(target) }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .id(target.opening)
                        .padding(.bottom, 16)
                }
                .scrollDismissesKeyboard(.interactively)
                .environment(\.reveal, Reveal { place in withAnimation { scroll.scrollTo(place) } })
            }
            HStack(spacing: 10) {
                if line(target) != nil {
                    YantraButton(label: "Remove", tone: .quiet) { remove() }
                        .accessibilityIdentifier("smart.sheet.remove")
                }
                YantraButton(label: "Show \(count)", tone: .soft) { sheet = nil }
                    .accessibilityIdentifier("smart.sheet.done")
            }
            .padding(.top, 10)
        }
        .padding(.horizontal, Layout.pageMargin).padding(.top, 24).padding(.bottom, 12)
        .background(y.cardBg.ignoresSafeArea())
        .presentationDetents([.medium, .large])
    }

    private func remove() {
        if let at = target.index, sets.indices.contains(target.set), sets[target.set].indices.contains(at) {
            sets[target.set].remove(at: at)
        }
        target.index = nil
        sheet = nil
    }

    @ViewBuilder
    private func asked(_ target: RuleTarget) -> some View {
        switch target.ask {
        case .status:
            YFlow(spacing: 8) {
                ForEach(RuleForm.Show.allCases, id: \.self) { s in
                    SelectChip(label: s.label, selected: form.show == s) { form.show = s }
                        .accessibilityIdentifier("smart.show.\(s.label)")
                }
            }
            QuietText("Open hides finished tasks. Started is what you have swiped to start.")
        case .place:
            places
        case .add, .more:
            offers(target)
        case let .chip(kind):
            let line = self.line(target)
            if let line, line.kind == nil {
                Text(line.chipWords(names)).font(Face.text(15, .bold)).foregroundStyle(y.ink)
                QuietText("Made elsewhere, so it has no chips of its own. It is kept exactly as it is; remove it to change it.")
                    .accessibilityIdentifier("smart.madeElsewhere")
            } else if let kind {
                RuleLineEditor(line: line ?? kind.blank, chosen: line != nil, lists: lists, onChange: put)
            }
        }
    }

    @ViewBuilder
    private var places: some View {
        let open = workspaces
        YFlow(spacing: 8) {
            SelectChip(label: "Everywhere", selected: form.workspaces.isEmpty) { form.workspaces = [] }
            ForEach(open, id: \.id) { w in
                SelectChip(label: w.name, selected: form.workspaces.contains(w.id)) { toggle(w.id) }
                    .accessibilityIdentifier("smart.place.\(w.id)")
            }
            ForEach(strangers(open), id: \.self) { id in
                SelectChip(label: form.slugs[id] ?? "Unknown workspace", selected: true) { toggle(id) }
            }
        }
    }

    private func toggle(_ id: String) {
        if form.workspaces.contains(id) { form.workspaces.remove(id) } else { form.workspaces.insert(id) }
    }

    @ViewBuilder
    private func offers(_ target: RuleTarget) -> some View {
        let present = sets.indices.contains(target.set) ? sets[target.set].compactMap(\.kind) : []
        let adding = target.ask == .add
        let offer = adding ? ChipKind.common.filter { !present.contains($0) } + ChipKind.more : ChipKind.more
        YFlow(spacing: 8) {
            ForEach(offer, id: \.self) { k in
                SelectChip(label: k.label, selected: false, mark: .add) { open(k, in: target.set) }
                    .accessibilityIdentifier("smart.offer.\(k.label)")
            }
        }
        QuietText(adding ? "Every chip in a set must match. Sets are joined by or." : "Rarely needed. Each becomes a chip of its own.")
    }
}
