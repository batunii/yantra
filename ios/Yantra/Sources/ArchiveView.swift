import SwiftUI
import YantraCore

/// Finished tasks that left your lists, grouped by the list they came from, each one tap from coming
/// back exactly where it was — `ArchiveScreen`. Reads the archive files directly: archived tasks are
/// deliberately not indexed.
struct ArchiveView: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Binding var path: NavigationPath
    @State private var groups: [ArchivedGroup] = []

    /// One list's archived tasks, and the workspace they are in — `ArchivedGroup` in `App.kt`.
    /// The store travels with the group so a restore is written through *that* workspace's writer,
    /// not one looked up through the index by a page id the index may have lost.
    struct ArchivedGroup: Identifiable {
        let store: WorkspaceStore
        let pageId: String
        let title: String
        /// Each with its line as the archive holds it, which is what to ask for it back by: it may
        /// have no id, and two may have one.
        let tasks: [(line: String, task: TaskRef)]
        var id: String { store.id + "/" + pageId }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack { NavCircle(mark: .back) { if !path.isEmpty { path.removeLast() } }; Spacer() }
                Text("Archive").font(Face.display(32)).tracking(-0.6).foregroundStyle(y.ink).padding(.top, 18)
                Text("Finished tasks that left your lists. They are still in the repository — putting one back returns it exactly where it was.")
                    .font(Face.text(12.5)).foregroundStyle(y.muted).padding(.top, 6).padding(.bottom, 20)
                if groups.isEmpty { ComposedEmpty(line: "Nothing archived yet") }
                ForEach(groups) { g in
                    SectionLabel(text: g.title).padding(.bottom, 8)
                    // By position: two archived lines can carry one id (a line restored and swept
                    // again on two phones), and a duplicate id in a ForEach is undefined.
                    ForEach(Array(g.tasks.enumerated()), id: \.offset) { _, row in
                        let t = row.task
                        let title = inlinePlain(t.title).isEmpty ? "Untitled task" : inlinePlain(t.title)
                        HStack(spacing: 12) {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(title).font(Face.text(14, .semibold)).foregroundStyle(y.secondary).lineLimit(2)
                                // The record a finished row carries everywhere: its list, and the
                                // day it was done — `rowMetaParts` with `history`, as Android draws it.
                                MetaLine(parts: rowMetaParts(RowMetaTask(list: g.title, workspaceId: g.store.id, done: true, doneOn: t.doneAt),
                                                             RowMetaContext(today: .today(), history: true)))
                            }
                            .accessibilityElement(children: .combine)
                            Spacer()
                            // Not the accent: putting a thing back is housekeeping (Android's C22).
                            // Android's size too — it was squeezed to 34 inside a 38 circle.
                            NavCircle(mark: .undo, label: "Put back \(title)") {
                                var back = 0
                                let went = model.write { back = try model.writerIn(g.store.id).restoreArchived(pageId: g.pageId, which: [row.line]) }
                                if went, back == 0 {
                                    // It is live already, so both are left as they are.
                                    Diagnostics.log("archive.notPutBack", ["task": t.id])
                                    model.refusal = "Not put back: this task is on a list already, or its page has changed since."
                                }
                                load()
                            }
                            // A workspace this version cannot write would refuse; say so by not offering.
                            .disabled(g.store.isReadOnly)
                            .opacity(g.store.isReadOnly ? 0.4 : 1)
                        }
                        .padding(.horizontal, 16).padding(.vertical, 13)
                        .background(RoundedRectangle(cornerRadius: Layout.cardRadius).fill(y.cardBg)).padding(.bottom, 8)
                    }
                    Spacer().frame(height: 12)
                }
                Spacer().frame(height: 40)
            }.padding(.horizontal, Layout.pageMargin).padding(.top, 8).readableColumn()
        }
        .background(y.page.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .onAppear(perform: load)
    }

    /// Every workspace's archive, not only this device's own.
    ///
    /// A task archived out of a shared list was archived from a repository, and looking for it in
    /// the one place it cannot be is how somebody concludes it is gone.
    ///
    /// Android's order: lists by name, and in each the most recently finished first.
    private func load() {
        groups = model.allStores.flatMap { store in
            store.archivedPageIds().compactMap { pageId -> ArchivedGroup? in
                var tasks: [(line: String, task: TaskRef)] = []
                for line in store.readArchivedLines(pageId) { if case let .task(t) = PageCodec.decodeBlock(line) { tasks.append((line, t)) } }
                if tasks.isEmpty { return nil }
                let never = LocalDate(year: 1, month: 1, day: 1)
                let name = inlinePlain(model.index.nodes[pageId]?.title ?? "")
                return ArchivedGroup(store: store, pageId: pageId,
                                     title: name.trimmingCharacters(in: .whitespaces).isEmpty ? "Untitled list" : name,
                                     tasks: tasks.sorted { ($0.task.doneAt ?? never) > ($1.task.doneAt ?? never) })
            }
        }.sorted { $0.title < $1.title }
    }
}
