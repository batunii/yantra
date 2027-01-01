import SwiftUI
import YantraCore

/// One surface for date, optional time and reminder — `DueSheet`.
struct DueSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Environment(\.dismiss) private var dismiss
    let node: Node
    @State private var date: Date
    @State private var hasTime: Bool
    /// Every offset chosen, not one. Kept canonical so what the sheet shows is what the file gets.
    @State private var reminders: [Int]

    static let onTheDay = -540   // 09:00 on the day, for an all-day due

    init(node: Node) {
        self.node = node
        let d = node.dueDate ?? LocalDate.today().startOfDay()
        _date = State(initialValue: d)
        _hasTime = State(initialValue: node.dueHasTime)
        _reminders = State(initialValue: node.due?.reminders ?? [])
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Due").font(Face.display(22)).foregroundStyle(y.ink)
            HStack(spacing: 8) {
                quick("Today", .today()); quick("Tomorrow", LocalDate.today().adding(days: 1)); quick("Next week", LocalDate.today().adding(days: 7))
            }
            DatePicker("", selection: $date, displayedComponents: hasTime ? [.date, .hourAndMinute] : [.date])
                .datePickerStyle(.graphical).tint(y.accent).labelsHidden()
            Toggle(isOn: $hasTime) { Label { Text("Time") } icon: { YantraIcon(mark: .clock, size: YantraIcons.small, tint: y.secondary) }.font(Face.text(14, .medium)).foregroundStyle(y.ink) }.tint(y.accent)
                .onChange(of: hasTime) { _, on in
                    // The offsets that make sense change with the shape of the due date: "30 min
                    // before" needs a time to be before, and "on the day at nine" only means
                    // anything without one. Keeping a stale offset would schedule a reminder the
                    // sheet no longer offers and cannot show.
                    if on {
                        reminders = reminders.filter { $0 != Self.onTheDay }
                        if reminders.isEmpty { reminders = [0] }
                    } else {
                        reminders = reminders.contains(Self.onTheDay) ? [Self.onTheDay] : []
                    }
                }
            // Reminders are chips rather than a menu, because there can be several now and a menu
            // that has to say "1 day before, 30 min before" in its own label is a control that
            // cannot show what it is set to. Each one toggles; what is on is what is lit.
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Label { Text("Reminders") } icon: { YantraIcon(mark: .alarm, size: YantraIcons.small, tint: y.secondary) }.font(Face.text(14, .medium)).foregroundStyle(y.ink)
                    Spacer()
                    Text(remindersLabel).font(Face.text(12)).foregroundStyle(y.muted)
                }
                HStack(spacing: 6) {
                    ForEach(offered, id: \.0) { offset, label in
                        SelectChip(label: label, selected: reminders.contains(offset), stretch: true) {
                            reminders = DueSpec.reminders(reminders.contains(offset)
                                                          ? reminders.filter { $0 != offset }
                                                          : reminders + [offset])
                        }
                    }
                }
            }
            HStack(spacing: 10) {
                YantraButton(label: "Cancel", tone: .quiet) { dismiss() }
                if node.due != nil { YantraButton(label: "Clear", tone: .quiet) { model.write { try model.writerFor(node.id).setDue(node.id, nil) }; dismiss() } }
                YantraButton(label: "Set", tone: .soft) {
                    let value: DueValue = hasTime ? .at(date) : .allDay(.of(date))
                    model.write { try model.writerFor(node.id).setDue(node.id, DueSpec(value, reminders: reminders)) }
                    if !reminders.isEmpty { Task { _ = await Notifications.shared.requestPermission() } }
                    dismiss()
                }
            }
        }
        .padding(22).background(y.cardBg.ignoresSafeArea())
        .presentationDetents([.large])
    }

    /// The offsets worth offering, which depend on whether the due date has a time in it.
    private var offered: [(Int, String)] {
        hasTime
            ? [(0, "On time"), (30, "30 min"), (60, "1 hour"), (1440, "1 day")]
            : [(Self.onTheDay, "On the day")]
    }

    private var remindersLabel: String {
        if reminders.isEmpty { return "None" }
        return reminders.count == 1 ? "1 set" : "\(reminders.count) set"
    }

    private func quick(_ label: String, _ d: LocalDate) -> some View {
        SelectChip(label: label, selected: LocalDate.of(date) == d, stretch: true) {
            let c = Calendar.current.dateComponents([.hour, .minute], from: date)
            date = Calendar.current.date(bySettingHour: c.hour ?? 0, minute: c.minute ?? 0, second: 0, of: d.startOfDay()) ?? d.startOfDay()
        }
    }
}

/// Add a label: search or create — `LabelPickerDialog`.
///
/// The labels are the chips they become on the task, `#bug` with the hash in the label's colour: one look
/// for a label everywhere. They wrap, and scroll inside a bounded height, so what follows them stays on
/// screen however many there are.
struct LabelPicker: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Environment(\.dismiss) private var dismiss
    let node: Node
    @State private var query = ""
    /// Touching a swatch pins it, after which typing on does not move it back.
    @State private var picked: Int64?
    @State private var tall: CGFloat = 0
    @FocusState private var focused: Bool

    /// What typing would make, which is a single word: "work trips" is the tag `work-trips`, and comparing
    /// the raw text would offer to create a tag that is already there.
    private var word: String { LabelCanon.wordFor(query) }

    private func on(_ name: String) -> Bool { node.labels.contains { LabelCanon.key($0) == LabelCanon.key(name) } }

    var body: some View {
        let all = model.index.labelTags
        let matches = all.filter { !on($0.name) && (word.isEmpty || $0.name.localizedCaseInsensitiveContains(word)) }
        let exact = all.contains { LabelCanon.key($0.name) == LabelCanon.key(word) }
        VStack(alignment: .leading, spacing: 14) {
            Text("Add label").font(Face.display(22)).foregroundStyle(y.ink)
            TextField("Search or create…", text: $query).font(Face.text(15)).foregroundStyle(y.ink).focused($focused).autocorrectionDisabled()
                .padding(14).background(RoundedRectangle(cornerRadius: 12).fill(y.surfaceHigh)).overlay(RoundedRectangle(cornerRadius: 12).stroke(y.tileBorder, lineWidth: 1))
                .accessibilityIdentifier("label.query")
            if !matches.isEmpty {
                ScrollView {
                    YFlow(spacing: 8) { ForEach(matches, id: \.id) { chip($0) } }
                        .background(GeometryReader { g in
                            Color.clear.onAppear { tall = g.size.height }.onChange(of: g.size.height) { _, h in tall = h }
                        })
                }
                .frame(height: min(max(tall, 32), 280))
            }
            if !word.isEmpty, on(word) {
                // A tag already on this task is not offered, so without this its exact name left the sheet
                // empty with no explanation.
                Text("\"\(word)\" is already on this task").font(Face.text(12.5)).foregroundStyle(y.muted)
            } else if !word.isEmpty, !exact {
                create
            }
            Spacer(minLength: 0)
        }
        .padding(22).background(y.cardBg.ignoresSafeArea())
        .presentationDetents([.medium, .large])
        .onAppear { focused = true }
    }

    private func chip(_ tag: MetaTag) -> some View {
        let hue = tag.colour.map { Color(argb: UInt32(truncatingIfNeeded: LabelPalette.display($0, dark: y.dark))) } ?? y.dim
        return Button { attach(tag.name) } label: {
            (Text("#").foregroundColor(hue) + Text(tag.name).foregroundColor(y.ink)).font(Face.text(13, .semibold))
                .padding(.horizontal, 12).padding(.vertical, 8)
                .background(RoundedRectangle(cornerRadius: Layout.chipRadius).fill(y.neutralChipBg))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(tag.name)
        .accessibilityIdentifier("label.pick.\(tag.name)")
    }

    /// What creating would give it unasked is the colour fewest labels wear.
    @ViewBuilder
    private var create: some View {
        let colour = picked ?? model.index.freshColour(for: word)
        YFlow(spacing: 12) {
            ForEach(LabelPalette.inHueOrder, id: \.name) { s in
                let chosen = s.light == colour || s.dark == colour
                Button { picked = s.light } label: {
                    Circle().fill(LabelPalette.swatchColor(s.name, dark: y.dark) ?? y.dim).frame(width: 26, height: 26)
                        .overlay(Circle().stroke(chosen ? y.ink : .clear, lineWidth: 2).padding(-4))
                        .padding(4).contentShape(Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(s.name)
                .accessibilityAddTraits(chosen ? [.isSelected] : [])
                .accessibilityIdentifier("label.colour.\(s.name)")
            }
        }
        Button { make(word, colour) } label: {
            HStack(spacing: 8) {
                YantraIcon(mark: .add, size: YantraIcons.small, tint: y.secondary)
                Text("Create \"\(word)\"").font(Face.text(15, .bold)).foregroundStyle(y.ink)
            }
            .padding(.vertical, 10).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("label.create")
    }

    private func make(_ name: String, _ colour: Int64) {
        let done = model.write {
            let writer = model.writerFor(node.id)
            try writer.upsertLabel(name, color: colour, known: model.index)
            try writer.attachLabel(node.id, name, known: model.index)
        }
        if done { dismiss() }
    }

    private func attach(_ name: String) {
        let done = model.write {
            try model.writerFor(node.id).attachLabel(node.id, name, known: model.index)
        }
        if done { dismiss() }
    }
}

