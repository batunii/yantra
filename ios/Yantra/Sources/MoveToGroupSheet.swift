import SwiftUI
import YantraCore

/// Which group a list is filed in: `MoveToGroupDialog`, its words and its order.
///
/// Only the groups of the list's own workspace. A group is a page in one repository, and a list whose
/// `parent:` names a page in another has no home on a device that does not have both.
struct MoveToGroupSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Environment(\.dismiss) private var dismiss
    let node: Node
    /// "New group…". The sheet has gone by the time the question it leads to is asked.
    var onNewGroup: () -> Void

    private var groups: [Node] {
        model.index.children(of: nil).filter { $0.type == NodeType.group && $0.workspaceId == node.workspaceId }
    }

    var body: some View {
        let current: String? = model.index.nodes[node.id]?.parentId
        VStack(alignment: .leading, spacing: 0) {
            Text("Move to group").font(Face.display(24)).foregroundStyle(y.ink).padding(.bottom, 10)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    place("Top level (no group)", id: nil, current: current)
                    ForEach(groups, id: \.id) { g in place(name(g), id: g.id, current: current) }
                    newGroup
                }
            }
        }
        .padding(22).padding(.top, 14)
        .background(y.cardBg.ignoresSafeArea())
        .presentationDetents([.medium, .large])
    }

    private func name(_ g: Node) -> String {
        let title: String = inlinePlain(g.title ?? "")
        return title.isEmpty ? "Untitled group" : title
    }

    /// One place it could go. Where it is now carries the tick at the far edge, and says so.
    private func place(_ label: String, id: String?, current: String?) -> some View {
        let here: Bool = id == current
        return Button { move(to: id) } label: {
            HStack(spacing: 10) {
                Text(label).font(Face.text(15)).foregroundStyle(y.ink).lineLimit(1)
                Spacer(minLength: 0)
                if here { YantraIcon(mark: .check, size: YantraIcons.small, tint: y.accent) }
            }
            .frame(minHeight: 46).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(here ? [.isSelected] : [])
    }

    private var newGroup: some View {
        Button { onNewGroup(); dismiss() } label: {
            HStack(spacing: 10) {
                YantraIcon(mark: .add, size: YantraIcons.small, tint: y.secondary)
                Text("New group…").font(Face.text(15, .semibold)).foregroundStyle(y.ink)
                Spacer(minLength: 0)
            }
            .frame(minHeight: 46).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func move(to group: String?) {
        // Refused, the sheet stays and `write` has said why.
        guard model.write({ try model.writerFor(node.id).moveToGroup(node.id, group) }) else { return }
        dismiss()
    }
}

/// What the new group is called: `TextFieldDialog`.
struct NewGroupQuestion: View {
    @Binding var asked: Bool
    var onCreate: (String) -> Void
    @State private var name = ""

    var body: some View {
        Color.clear
            .onChange(of: asked) { _, now in if now { name = "" } }
            .alert("New group", isPresented: $asked) {
                TextField("Group name — e.g. Work", text: $name)
                Button("Create") { onCreate(name) }
                Button("Cancel", role: .cancel) {}
            }
    }
}
