import SwiftUI
import UIKit
import UniformTypeIdentifiers
import YantraCore

/// Choosing lines on a page or a list, drawn: `SelectionBar`, `SelectionActionBar` and `SelectionCheck`
/// in NodePageScreen.kt. Which lines, and what can be done to them, is `LineChoice` and `ChosenLines` in
/// the core.

/// Where Back was: a way out, how many, and Select all. The same height as the row it stands in for, so
/// the page under it does not move.
struct ChoiceHeader: View {
    @Binding var choice: LineChoice
    /// What can be seen, which is what Select all means.
    let shown: [String]
    @Environment(\.y) private var y

    var body: some View {
        let count: Int = choice.ids.count
        HStack {
            NavCircle(mark: .close, label: "Stop selecting") { choice.stop() }
                .accessibilityIdentifier("choose.stop")
            Text("\(count) selected").font(Face.display(17)).foregroundStyle(count == 0 ? y.muted : y.ink)
                .lineLimit(1).frame(maxWidth: .infinity)
                .accessibilityIdentifier("choose.count")
            Button { choice.all(shown) } label: {
                Text(choice.hasAll(shown) ? "Select none" : "Select all")
                    .font(Face.text(13, .bold)).foregroundStyle(y.accentText)
                    .padding(.horizontal, 8).frame(minHeight: 38).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("choose.all")
        }
        // Ticking a row by ear is confirmed by ear.
        .onChange(of: count) { _, now in
            UIAccessibility.post(notification: .announcement, argument: "\(now) selected")
        }
    }
}

/// What can be done to them, where the type bar was. What does not apply is dimmed and not taken away:
/// the bar keeps its shape as lines are ticked, and "why can't I move this" has an answer on the screen.
struct ChoiceBar: View {
    /// The page as the screen holds it: what the numbers of its lines mean.
    let page: PageDoc
    @Binding var choice: LineChoice
    /// A task's page, and not a list.
    let onPage: Bool

    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @State private var asking = false
    @State private var moving = false

    var body: some View {
        let chosen = ChosenLines(choice.blocks(on: page), onPage: onPage)
        keys(chosen)
            .background(y.page)
            .alert(chosen.question, isPresented: $asking) {
                Button("Delete", role: .destructive, action: delete)
                Button("Keep", role: .cancel) {}
            } message: {
                Text(chosen.warning)
            }
    }

    private func keys(_ chosen: ChosenLines) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                key("Move to\u{2026}", .forward, chosen.canMove) { moving = true }
                key("Copy", .copy, chosen.copies != .nothing) { copy(chosen.copies) }
                if chosen.showsDone { key("Done", .check, chosen.canFinish, finish) }
                key("Delete", .delete, chosen.canDelete) { asking = true }
            }
            .padding(.horizontal, Layout.pageMargin).padding(.vertical, 10)
        }
        // Not beside the question: one presentation a view (see `PropertyPills`).
        .sheet(isPresented: $moving) {
            MoveToListSheet(nodeIds: choice.inOrder(on: page), from: page.id, heading: chosen.count, onPick: move)
        }
    }

    private func key(_ word: String, _ mark: YantraMark, _ works: Bool, _ action: @escaping () -> Void) -> some View {
        SelectChip(label: word, selected: false, mark: mark, action: action)
            .opacity(works ? 1 : 0.4).disabled(!works)
            .accessibilityIdentifier("choose.\(word)")
    }

    // MARK: what the keys do. Each reads the choice when it is pressed, or answered.

    /// One change for all of them, and how many of those asked for it reached. Refused, they stay chosen.
    private func change(_ asked: Int, _ op: (WorkspaceWriter, [String], [String: LineRef]) throws -> Int) {
        let ids = choice.inOrder(on: page), seen = WorkspaceWriter.seen(on: page)
        var reached = 0
        guard model.write({ reached = try op(model.writerFor(page.id), ids, seen) }) else { return }
        if reached < asked { model.refusal = "Some of those lines changed meanwhile, and were left as they are" }
        choice.stop()
    }

    private func delete() {
        change(choice.inOrder(on: page).count) { try $0.removeLines($1, seen: $2) }
    }

    private func finish() {
        let open = choice.blocks(on: page).filter { ChosenLines([$0], onPage: onPage).canFinish }.count
        change(open) { try $0.completeTasks($1, seen: $2) }
    }

    private func move(_ listId: String) {
        let there = model.writerFor(listId)
        change(choice.inOrder(on: page).count) { try WorkspaceMove.moveLines($1, seen: $2, to: listId, from: $0, to: there) }
    }

    /// Words go as words. Pictures alone go as the pictures, so they paste into another page, or another
    /// app, as pictures.
    private func copy(_ what: ChosenLines.Copies) {
        switch what {
        case .nothing: return
        case .words:
            let words = model.writerFor(page.id).copyLines(choice.inOrder(on: page), seen: WorkspaceWriter.seen(on: page))
            if !words.isEmpty { UIPasteboard.general.string = words }
        case let .pictures(names):
            let store = model.storeFor(page.id)
            let all: [Data] = names.compactMap { try? Data(contentsOf: store.pictureFile($0)) }
            guard !all.isEmpty else { model.refusal = "That picture is not on this phone yet"; return }
            UIPasteboard.general.items = all.map { [UTType.jpeg.identifier: $0] }
        }
        choice.stop()
    }
}

extension View {
    /// A row while lines are being chosen: the whole of it is one target that ticks it, so a tap cannot
    /// open the task, finish it or put a caret in it. Every row steps right by the same, and the ticks
    /// stand in one column.
    func tickable(_ on: Bool, picked: Bool, name: @autoclosure () -> String, flip: @escaping () -> Void) -> some View {
        modifier(Tickable(on: on, picked: picked, name: on ? name() : "", flip: flip))
    }

    /// Back leaves a mode before it leaves the page, as Android's does.
    func backLeavesFirst(_ on: Bool, _ leave: @escaping () -> Void) -> some View {
        onChange(of: on) { _, now in BackSwipe.first = now ? leave : nil }
            .onDisappear { BackSwipe.first = nil }
    }
}

private struct Tickable: ViewModifier {
    let on: Bool
    let picked: Bool
    let name: String
    let flip: () -> Void
    @Environment(\.y) private var y

    func body(content: Content) -> some View {
        content
            .padding(.leading, on ? 32 : 0)
            .allowsHitTesting(!on)
            .accessibilityHidden(on)
            .overlay { if on { target } }
            .animation(.easeOut(duration: 0.18), value: on)
    }

    private var target: some View {
        Button(action: flip) {
            RoundedRectangle(cornerRadius: Layout.chipRadius).fill(picked ? y.accentFill : .clear)
                .overlay(alignment: .leading) { check.padding(.leading, 5) }
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(name)
        .accessibilityAddTraits(picked ? [.isSelected] : [])
        .accessibilityIdentifier("choose.line.\(name)")
    }

    private var check: some View {
        Circle().fill(picked ? y.accent : y.ink.opacity(0.12)).frame(width: 20, height: 20)
            .overlay { if picked { YantraIcon(mark: .check, size: YantraIcons.small, tint: y.onAccent) } }
    }
}
