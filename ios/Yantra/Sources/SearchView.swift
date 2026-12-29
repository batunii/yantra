import SwiftUI
import YantraCore

/// Search over everything — `SearchScreen.kt`. The matching and the order are `SearchEngine`'s.
struct SearchView: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Binding var path: NavigationPath

    @State private var query = ""
    /// Everything searchable, cut into words once each time the screen is shown.
    @State private var corpus: SearchCorpus?
    /// Counts the corpora, so a query typed before the first was ready is asked once it is.
    @State private var read = 0
    /// Counts the changes to the index while the screen is up, so a sync's are searched too.
    @State private var changes = 0
    @State private var results: SearchResults?
    @State private var recent = AppGroup.defaults.stringArray(forKey: SearchView.recentKey) ?? []
    @FocusState private var typing: Bool
    /// Once, on arrival: coming back from a result, the keyboard stays down.
    @State private var arrived = false

    private static let recentKey = "search_recent"
    /// Long enough to span the gap between two keys, short enough to feel like typing.
    private static let pause = Duration.milliseconds(140)

    private struct Asked: Equatable { var query: String; var read: Int }

    var body: some View {
        VStack(spacing: 0) {
            header
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if !SearchText.asks(query) {
                        recents
                    } else if let results {
                        found(results)
                    } else if corpus == nil {
                        // The first gathering of a large workspace takes a moment; a blank screen
                        // under a typed word read as "nothing found".
                        HStack(spacing: 10) {
                            ProgressView()
                            Text("Reading your workspaces…").font(Face.text(13)).foregroundStyle(y.muted)
                        }
                        .padding(.top, 18)
                        .accessibilityElement(children: .combine)
                    }
                }
                .padding(.horizontal, Layout.pageMargin).readableColumn()
            }
            .scrollDismissesKeyboard(.interactively)
            field
        }
        .background(y.page.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .onReceive(model.$index.dropFirst()) { _ in changes += 1 }
        .task(id: changes) {
            if !arrived { arrived = true; typing = true }
            // One gathering for a run of writes, not one each.
            if corpus != nil { try? await Task.sleep(for: .milliseconds(300)) }
            guard !Task.isCancelled else { return }
            let next = await Self.gather(model.index, model.allStores)
            guard !Task.isCancelled else { return }
            corpus = next
            read += 1
        }
        .task(id: Asked(query: query.trimmingCharacters(in: .whitespaces), read: read)) { await ask() }
    }

    private nonisolated static func gather(_ index: WorkspaceIndex, _ stores: [WorkspaceStore]) async -> SearchCorpus {
        SearchCorpus.build(index, archived: stores.flatMap(SearchArchive.read))
    }

    /// Off the main thread, and given up as soon as another key has been typed.
    private nonisolated static func match(_ corpus: SearchCorpus, _ query: String) async -> SearchResults {
        SearchEngine.search(corpus, query, abandoned: { Task.isCancelled })
    }

    private func ask() async {
        let words = query.trimmingCharacters(in: .whitespaces)
        guard SearchText.asks(words) else { results = nil; return }
        try? await Task.sleep(for: Self.pause)
        guard !Task.isCancelled, let corpus else { return }
        let next = await Self.match(corpus, words)
        if !Task.isCancelled { results = next }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack { NavCircle(mark: .back) { if !path.isEmpty { path.removeLast() } }.accessibilityIdentifier("nav.back"); Spacer() }
            Text("Search").font(Face.display(32)).tracking(-0.6).foregroundStyle(y.ink)
        }
        .padding(.horizontal, Layout.pageMargin).padding(.top, 8).padding(.bottom, 8)
        .readableColumn()
    }

    private var field: some View {
        HStack(spacing: 8) {
            TextField("Tasks, lists and notes", text: $query)
                .font(Face.text(15)).foregroundStyle(y.ink).focused($typing).submitLabel(.search)
                // Results come as you type; the Search key puts the keyboard away to read them.
                .onSubmit { typing = false }
                .autocorrectionDisabled()
                .padding(.horizontal, 16).padding(.vertical, 12)
                .background(RoundedRectangle(cornerRadius: Layout.barRadius).fill(y.cardBg))
                .overlay(RoundedRectangle(cornerRadius: Layout.barRadius).stroke(y.tileBorder, lineWidth: 1))
                .accessibilityIdentifier("search.field")
            if !query.isEmpty {
                NavCircle(mark: .close, label: "Clear") { query = "" }
            }
        }
        .padding(.horizontal, Layout.pageMargin).padding(.top, 8).padding(.bottom, 12)
        .readableColumn()
    }

    @ViewBuilder
    private var recents: some View {
        if !recent.isEmpty {
            HStack {
                SectionLabel(text: "Recent")
                Spacer()
                Button("Clear") { keep([]) }.font(Face.text(12, .bold)).foregroundStyle(y.accentText)
            }
            .padding(.top, 12).padding(.bottom, 4)
            ForEach(recent, id: \.self) { q in
                Button { query = q } label: {
                    Text(q).font(Face.text(15)).foregroundStyle(y.ink)
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
    }

    @ViewBuilder
    private func found(_ results: SearchResults) -> some View {
        if results.hits.isEmpty {
            Text("Nothing matches \u{201C}\(String(results.query.prefix(40)))\u{201D}")
                .font(Face.text(13)).foregroundStyle(y.muted).padding(.top, 18)
        }
        let names = workspaceNames
        let colours = model.workspaceColours
        ForEach(Array(results.hits.enumerated()), id: \.element.id) { i, hit in
            // Open first, then done, then archived: the heading is said where each begins.
            if hit.state != .open, i == 0 || results.hits[i - 1].state != hit.state {
                SectionLabel(text: hit.state == .done ? "Done" : "Archived").padding(.top, 24).padding(.bottom, 4)
            }
            row(hit, names, colours)
        }
        if results.truncated {
            Text("The first \(results.hits.count) of \(results.total). Another word will narrow it.")
                .font(Face.text(13)).foregroundStyle(y.dim).padding(.vertical, 16)
        }
    }

    /// Empty while one workspace is open, so no row names the only place there is.
    private var workspaceNames: [String: String] {
        guard model.allStores.count >= 2 else { return [:] }
        return Dictionary(model.allStores.map { ($0.id, model.workspaceName($0.id)) }, uniquingKeysWith: { a, _ in a })
    }

    private func row(_ hit: SearchHit, _ names: [String: String], _ colours: [String: Int64]) -> some View {
        let open = hit.state == .open
        let meta = parts(hit, colours)
        let place = hit.place(names).joined(separator: " · ")
        return Button { follow(hit) } label: {
            VStack(alignment: .leading, spacing: 2) {
                title(hit)
                    .foregroundColor(hit.title.isEmpty || !open ? y.muted : y.ink)
                    .strikethrough(hit.kind == .task && !open)
                    .lineLimit(2).multilineTextAlignment(.leading)
                if let snippet = hit.snippet {
                    weighed(snippet.text, snippet.marks, size: 13, plain: .regular).foregroundColor(y.muted).lineLimit(1)
                }
                if !meta.isEmpty {
                    MetaLine(parts: meta)
                } else if !place.isEmpty {
                    Text(place).font(Face.text(12)).foregroundStyle(y.dim).lineLimit(1)
                }
            }
            .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
            .padding(.vertical, 6)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func title(_ hit: SearchHit) -> Text {
        if !hit.title.isEmpty { return weighed(hit.title, hit.titleMarks, size: 15, plain: .medium) }
        let untitled: String
        switch hit.kind {
        case .list, .smartList: untitled = "Untitled list"
        case .task: untitled = "Untitled task"
        case .event: untitled = "Untitled event"
        }
        return Text(untitled).font(Face.text(15, .medium))
    }

    /// A match is shown by weight, not colour.
    private func weighed(_ text: String, _ marks: [Range<Int>], size: CGFloat, plain: Font.Weight) -> Text {
        var out = Text("")
        for piece in SearchText.pieces(text, marks) {
            let weight: Font.Weight = piece.marked ? .heavy : plain
            out = out + Text(piece.text).font(Face.text(size, weight))
        }
        return out
    }

    /// A task hit's line is a smart list's, the list included. An archived one has no row left.
    private func parts(_ hit: SearchHit, _ colours: [String: Int64]) -> [MetaPart] {
        guard hit.kind == .task, let n = model.index.nodes[hit.id] else { return [] }
        var task = model.index.rowMetaTask(n, list: model.index.owningList(of: n), workspaceColour: colours[n.workspaceId])
        task.done = hit.state != .open
        return rowMetaParts(task, RowMetaContext(today: .today(), now: RowContext.now(), me: SyncSettings.login))
    }

    private func follow(_ hit: SearchHit) {
        // A search is remembered when it found something, not as it is typed.
        keep(RecentSearches.remember(recent, query))
        typing = false
        if hit.state == .archived { path.append(Route.archive) }
        else if hit.kind == .smartList { path.append(Route.smart(hit.id)) }
        else { path.append(Route.node(hit.id)) }
    }

    private func keep(_ next: [String]) {
        recent = next
        AppGroup.defaults.set(next, forKey: Self.recentKey)
    }
}
