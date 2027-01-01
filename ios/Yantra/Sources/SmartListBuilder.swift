import SwiftUI
import YantraCore

/// The page a smart list's rule is written on — `ui/smart/SmartListBuilder.kt`.
///
/// It edits a `RuleForm` held as sets of chips, not a `Filter`: a chip reads as what it means ("Due this
/// week", "Not #someday") and opens a sheet of its own. Everything the chips cannot draw is a chip of its
/// own, and is written back as it was; that, and every translation between chips and the stored rule, is
/// YantraCore's and is tested there. This file only draws.
///
/// Editing is not a second screen: the same controls decide the same things, so it cannot drift from the
/// one that made the list.
struct SmartListBuilder: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Environment(\.dismiss) private var dismiss

    var editing: Node? = nil
    @Binding var path: NavigationPath

    @State private var name: String
    /// Show and the workspaces. Its lines are `sets`.
    @State private var form = RuleForm()
    @State private var sets: [[RuleLine]] = [[]]
    @State private var homeId: String?
    @State private var pickingHome = false
    /// What the rule finds right now, so one that finds nothing is seen before it is saved.
    @State private var found: [Node] = []
    @State private var loaded = false
    /// Why the words in "Type instead" don't read as a rule, while they don't.
    @State private var typedWrong: String?
    /// The new list's page once it exists, so a second try at Save writes its rule and not another page.
    @State private var made: String?

    init(editing: Node? = nil, path: Binding<NavigationPath>, initialName: String = "") {
        self.editing = editing
        _path = path
        _name = State(initialValue: editing.flatMap { inlinePlain($0.title ?? "") } ?? initialName)
    }

    /// Those filed in groups too, as `allListsOnce`.
    private var lists: [Node] { model.index.allLists.filter { $0.type == NodeType.list } }
    private var old: SmartListDef? { editing.flatMap { model.index.smartLists[$0.id] } }
    /// Not while the typed words don't read: what would be saved is the rule before them.
    private var canSave: Bool { !name.trimmingCharacters(in: .whitespaces).isEmpty && typedWrong == nil }
    private var fromNewerYantra: Bool {
        sets.joined().contains { line in
            if case .raw(.unknown) = line { return true }
            return false
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            header
            ScrollView {
                VStack(alignment: .leading, spacing: 26) {
                    RuleField(text: $name, placeholder: "Name — e.g. This week")
                        .accessibilityIdentifier("smart.name")
                    RuleChips(form: $form, sets: $sets, lists: lists, count: found.count, typedWrong: $typedWrong)
                    if fromNewerYantra {
                        QuietText("One condition was written by a newer Yantra. It is kept exactly as it is, and until this phone is updated it filters nothing here.")
                            .accessibilityIdentifier("smart.newerNote")
                    }
                    RuleMatches(tasks: found)
                    if !lists.isEmpty { home }
                    YantraButton(label: editing == nil ? "Create smart list" : "Save changes", tone: .soft, enabled: canSave) { save() }
                        .accessibilityIdentifier("smart.create")
                }
                .padding(.horizontal, Layout.pageMargin).padding(.top, 8).padding(.bottom, 36)
                .readableColumn()
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .background(y.page.ignoresSafeArea())
        .presentationDetents([.large])
        .onAppear(perform: load)
        .onChange(of: rule) { _, _ in look(model.index) }
        // A task finished behind the sheet, a sync: the count is of what is there now.
        .onReceive(model.$index.dropFirst()) { look($0) }
    }

    /// Within reach however far down the page has been scrolled.
    private var header: some View {
        HStack(spacing: 12) {
            NavCircle(mark: .close) { dismiss() }
            Text(editing == nil ? "New smart list" : "Edit smart list")
                .font(Face.display(22)).foregroundStyle(y.ink).lineLimit(1).minimumScaleFactor(0.7)
            Spacer(minLength: 8)
            Button { save() } label: {
                Text("Save").font(Face.text(15, .bold)).foregroundStyle(y.accentText)
                    .padding(.horizontal, 14).frame(minHeight: 44).contentShape(Rectangle())
            }
            .buttonStyle(.plain).disabled(!canSave).opacity(canSave ? 1 : 0.5)
            .accessibilityIdentifier("smart.save")
        }
        .padding(.leading, Layout.pageMargin).padding(.trailing, 8).padding(.top, 14).padding(.bottom, 10)
    }

    private var home: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionLabel(text: "New tasks land in")
            VStack(alignment: .leading, spacing: 12) {
                Button { withAnimation { pickingHome.toggle() } } label: {
                    HStack {
                        Text(homeId.flatMap { model.index.nodes[$0] }.map { model.index.ruleListName($0) } ?? "Choose a list")
                            .font(Face.text(15, .bold)).foregroundStyle(y.ink)
                        Spacer()
                        YantraIcon(mark: pickingHome ? .up : .down, size: YantraIcons.small, tint: y.dim)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("smart.home")
                if pickingHome {
                    YFlow(spacing: 8) {
                        ForEach(lists) { l in
                            SelectChip(label: model.index.ruleListName(l), selected: homeId == l.id) {
                                homeId = l.id
                                withAnimation { pickingHome = false }
                            }
                            .accessibilityIdentifier("smart.home.\(l.id)")
                        }
                    }
                }
            }
            .ruleTile()
            QuietText("A task added from this view is filed there.")
        }
    }

    // MARK: load, look and save

    private func load() {
        guard !loaded else { return }
        loaded = true
        // This phone's own Inbox before the first list there is: with a shared workspace open the first may
        // be somebody else's, and a private task would be filed there unasked.
        homeId = model.index.node(systemKey: SystemKey.inbox)?.id ?? lists.first?.id
        if let old {
            // As it is, nowhere included, and a list that is not on this phone: only a choice changes it.
            homeId = old.homeParentId
            form = model.index.ruleForm(old)
            sets = form.sets
        }
        look(model.index)
    }

    private var saving: RuleForm.Saving {
        var slugs: [String: String] = [:]
        for p in model.index.places { slugs[p.id] = p.slug }
        return RuleForm.Saving(me: SyncSettings.login, slugs: slugs)
    }

    /// The rule as it would be written, which is also how it is told that anything changed.
    private var rule: RuleForm { form.with(sets: sets) }

    private func look(_ index: WorkspaceIndex) {
        let def = SmartListDef(nodeId: "", scopeRootId: old?.scopeRootId, filterJson: FilterJSON.encode(rule.filter(saving)))
        found = SmartListQuery.run(def, in: index, order: model.taskOrder)
    }

    private func save() {
        guard canSave else { return }
        let title = name.trimmingCharacters(in: .whitespaces)
        let before = old
        // Refused, the page stays up with everything still on it.
        let saved = model.write {
            // A list is edited in the workspace it lives in; a new one is made in the local one.
            let writer = editing.map { model.writerFor($0.id) } ?? model.writer
            let id: String
            if let e = editing {
                id = e.id
                try writer.renamePage(id, title)
            } else if let page = made {
                id = page
                try writer.renamePage(id, title)
            } else {
                id = try writer.createTopLevel(type: NodeType.smartList, title: title)
                made = id
            }
            try writer.writeSmartList(rule.definition(replacing: before, nodeId: id, homeParentId: homeId, saving: saving))
            if editing == nil { path.append(Route.smart(id)) }
        }
        if saved { dismiss() }
    }
}

/// The count, and the first few tasks the rule finds, so a rule is judged by what it shows.
private struct RuleMatches: View {
    let tasks: [Node]
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text("\(tasks.count)").font(Face.display(22)).foregroundStyle(y.ink)
                Text(tasks.count == 1 ? "task matches now" : "tasks match now").font(Face.text(12.5)).foregroundStyle(y.muted)
            }
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier("smart.count")
            ForEach(tasks.prefix(3)) { n in
                HStack(spacing: 10) {
                    // Drawn, not offered: a preview is not the place to finish a task.
                    YantraCheckbox(state: n.done ? .done : n.inProgress ? .inProgress : .open, size: 23,
                                   frameTint: n.done ? nil : y.priority(n.priority)) {}
                        .allowsHitTesting(false).accessibilityHidden(true)
                    let words = inlinePlain(n.title ?? "")
                    Text(words.isEmpty ? "Untitled" : words).font(Face.text(15, .medium)).foregroundStyle(y.ink).lineLimit(2)
                }
                .padding(.vertical, 8)
            }
            if tasks.count > 3 {
                Text("and \(tasks.count - 3) more").font(Face.text(12.5)).foregroundStyle(y.dim).padding(.leading, 33)
            }
        }
    }
}

// MARK: - the page's few shapes

struct QuietText: View {
    let text: String
    @Environment(\.y) private var y
    init(_ text: String) { self.text = text }
    var body: some View {
        Text(text).font(Face.text(12.5)).foregroundStyle(y.muted).lineSpacing(3).fixedSize(horizontal: false, vertical: true)
    }
}

private struct RuleTile: ViewModifier {
    @Environment(\.y) private var y
    func body(content: Content) -> some View {
        content.frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 14).padding(.vertical, 13)
            .background(RoundedRectangle(cornerRadius: Layout.panelRadius).fill(y.cardBg))
    }
}

extension View {
    /// A control's ground: the one fill that tells it from the page. No outline.
    func ruleTile() -> some View { modifier(RuleTile()) }
}

/// A word you press, in the secondary ink: not an accent link.
struct WordKey: View {
    let label: String
    var mark: YantraMark? = nil
    let action: () -> Void
    @Environment(\.y) private var y
    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let mark { YantraIcon(mark: mark, size: YantraIcons.small, tint: y.secondary) }
                Text(label).font(Face.text(13, .semibold)).foregroundStyle(y.secondary)
            }
            .frame(minHeight: 44).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// One line of typing. Full width, because sized-to-content leaves an empty field a few pixels wide and
/// only a tap at the very left edge reaches it.
struct RuleField: View {
    @Binding var text: String
    let placeholder: String
    var plainWords = false
    @Environment(\.y) private var y
    var body: some View {
        TextField(placeholder, text: $text)
            .font(Face.text(15)).foregroundStyle(y.ink).tint(y.accent)
            .submitLabel(.done)
            // A login, a label, part of a title: not for the phone to correct.
            .autocorrectionDisabled(plainWords)
            .textInputAutocapitalization(plainWords ? .never : .sentences)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 14).padding(.vertical, 13)
            .background(RoundedRectangle(cornerRadius: Layout.panelRadius).fill(y.surfaceHigh))
            .overlay(RoundedRectangle(cornerRadius: Layout.panelRadius).stroke(y.tileBorder, lineWidth: 1))
    }
}
