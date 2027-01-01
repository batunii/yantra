import SwiftUI
import YantraCore

/// What a pill or the property sheet asks to have opened (`PillRequest`, PropertyPills.kt). One `.sheet`
/// for all of them: of two on one view, SwiftUI honours one and silently drops the rest.
enum PropertyAsk: Identifiable {
    case due, deadline, label, assignee, recolour(String)
    var id: String {
        switch self {
        case .due: return "due"
        case .deadline: return "deadline"
        case .label: return "label"
        case .assignee: return "assignee"
        case let .recolour(name): return "recolour." + name
        }
    }
}

struct PropertyAskView: View {
    let node: Node
    let ask: PropertyAsk
    var body: some View {
        switch ask {
        case .due: DueSheet(node: node)
        case .deadline: DeadlineSheet(node: node)
        case .label: LabelPicker(node: node)
        case .assignee: AssigneeSheet(node: node)
        case let .recolour(name): LabelColourSheet(node: node, label: name)
        }
    }
}

/// A day and nothing else: no time, and no reminder of its own (`DateSheet`, Sheets.kt).
private struct DeadlineSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Environment(\.dismiss) private var dismiss
    let node: Node
    @State private var date: Date

    init(node: Node) {
        self.node = node
        _date = State(initialValue: (node.deadline ?? .today()).startOfDay())
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Deadline").font(Face.display(22)).foregroundStyle(y.ink)
                DatePicker("", selection: $date, displayedComponents: [.date])
                    .datePickerStyle(.graphical).tint(y.accent).labelsHidden()
                HStack(spacing: 10) {
                    YantraButton(label: "Cancel", tone: .quiet) { dismiss() }
                    YantraButton(label: "Set", tone: .soft) {
                        if model.write({ try model.writerFor(node.id).setDeadline(node.id, .of(date)) }) { dismiss() }
                    }
                    .accessibilityIdentifier("deadline.set")
                }
            }
            .padding(22)
        }
        .background(y.cardBg.ignoresSafeArea())
        .presentationDetents([.large])
    }
}

/// One pill: what a task has, in its colour, or an offer, in the quiet ink.
struct PillFace: View {
    let text: String
    let color: Color
    var mark: YantraMark? = nil
    var ghost = false
    @Environment(\.y) private var y

    var body: some View {
        HStack(spacing: 5) {
            if let mark { YantraIcon(mark: mark, size: YantraIcons.small, tint: color) }
            Text(text).font(Face.text(11.5, .semibold)).foregroundStyle(color).lineLimit(1)
        }
        .padding(.horizontal, 9).padding(.vertical, 5)
        .background(RoundedRectangle(cornerRadius: 5).fill(ghost ? y.neutralChipBg : color.opacity(0.14)))
        // The pill is drawn 24 pt tall; the place a finger can land is 44, so a tap aimed at
        // the row of pills lands on the one under it rather than the gap.
        .frame(minHeight: 44)
        .contentShape(Rectangle())
    }
}

/// A label on a task. Tap detaches, as on Android; a long press recolours (`LabelChip`'s `onLongClick`).
/// Only one of the two is ever heard, so holding a label to recolour it cannot also take it off the task.
/// A `Button` cannot be held without also being tapped when the finger lifts, so this is not one.
struct LabelPill: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    let node: Node
    let label: String
    let recolour: () -> Void

    var body: some View {
        PillFace(text: "#\(label)", color: LabelPalette.color(label, registry: model.index.labels, dark: y.dark, neutral: y.secondary))
            .onTapGesture(perform: detach)
            .onLongPressGesture(perform: recolour)
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { detach() }
            .accessibilityIdentifier("task.label.\(label)")
            .accessibilityValue(colourName)
            .accessibilityHint("Removes the label from this task")
            .accessibilityAction(named: "Change colour", recolour)
    }

    private func detach() {
        model.write {
            try model.writerFor(node.id).editTask(node.id) { t in var x = t; x.labels.removeAll { $0 == label }; return x }
        }
    }

    /// What a label is wearing, in words — the colour is otherwise the only way it is said.
    private var colourName: String {
        guard let stored = LabelPalette.stored(label, registry: model.index.labels) else { return "No colour" }
        return LabelPalette.swatches.first { $0.light == stored || $0.dark == stored }?.name ?? "Custom colour"
    }
}

/// Everything one task line has, edited without leaving the page it is on (`PropertySheet.kt`). Each
/// change is written as it is made.
struct PropertySheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Environment(\.dismiss) private var dismiss
    let taskId: String
    @State private var asked: PropertyAsk?
    @State private var priorities: [SelectOption] = []

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Properties").font(Face.display(22)).foregroundStyle(y.ink)
                if let n = model.index.nodes[taskId] {
                    ForEach(TaskProperty.allCases, id: \.self) { p in
                        VStack(alignment: .leading, spacing: 6) {
                            SectionLabel(text: p.name)
                            editor(p, n)
                        }
                    }
                    SectionLabel(text: "Labels").padding(.top, 8)
                    YFlow(spacing: 8) {
                        ForEach(n.labels, id: \.self) { l in LabelPill(node: n, label: l) { asked = .recolour(l) } }
                        Button { asked = .label } label: { PillFace(text: "+ Label", color: y.muted, ghost: true) }
                            .buttonStyle(.plain)
                            .accessibilityIdentifier("props.label")
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(22)
        }
        .background(y.cardBg.ignoresSafeArea())
        .presentationDetents([.large])
        .sheet(item: $asked) { ask in
            if let n = model.index.nodes[taskId] { PropertyAskView(node: n, ask: ask) }
        }
        .onAppear { priorities = TaskProperty.priorities(in: model.storeFor(taskId).readProperties()) }
        // Taken away by a sync: there is nothing to edit.
        .onChange(of: model.index.nodes[taskId] == nil) { _, gone in if gone { dismiss() } }
    }

    @ViewBuilder
    private func editor(_ p: TaskProperty, _ n: Node) -> some View {
        switch p {
        case .assignee: line(p, n, n.assignee.map { "@\($0)" } ?? "Assign to someone") { asked = .assignee }
        case .deadline: line(p, n, n.deadline.map { dateLabel($0) } ?? "Set date") { asked = .deadline }
        case .due: line(p, n, n.due.map { dueLabel($0) } ?? "Set date") { asked = .due }
        case .priority:
            YFlow(spacing: 8) {
                ForEach(priorities, id: \.name) { option in
                    let on: Bool = n.priority?.lowercased() == option.name.lowercased()
                    SelectChip(label: option.name, selected: on) { setPriority(on ? nil : option.name) }
                        .accessibilityIdentifier("props.priority.\(option.name)")
                }
            }
        }
    }

    private func line(_ p: TaskProperty, _ n: Node, _ words: String, open: @escaping () -> Void) -> some View {
        HStack(spacing: 12) {
            YantraButton(label: words, tone: .quiet, action: open)
                .accessibilityIdentifier("props.\(p.rawValue)")
            if p.isSet(on: n) {
                Button("Clear") { model.clear(p, of: taskId) }
                    .font(Face.text(12.5, .bold)).foregroundStyle(y.accentText)
                    .accessibilityIdentifier("props.\(p.rawValue).clear")
            }
        }
    }

    private func setPriority(_ name: String?) {
        model.write { try model.writerFor(taskId).setPriority(taskId, name) }
    }
}

extension AppModel {
    func clear(_ p: TaskProperty, of taskId: String) {
        write {
            let writer = writerFor(taskId)
            switch p {
            case .assignee: try writer.setAssignee(taskId, nil)
            case .deadline: try writer.setDeadline(taskId, nil)
            case .due: try writer.setDue(taskId, nil)
            case .priority: try writer.setPriority(taskId, nil)
            }
        }
    }
}
