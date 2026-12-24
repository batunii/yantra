import SwiftUI
import YantraCore

/// The Focus page — `ui/focus/StatsScreen.kt`. Every number and word on it is `FocusStats`'s.
struct StatsView: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Binding var path: NavigationPath

    /// Nil until the log has been read: every sentence here is about your history, and none of it
    /// is said before the history has been looked at.
    @State private var stats: FocusStats?
    @State private var spanPick: StatsSpan?
    @State private var cutPick = StatsCut.tasks
    /// The list, workspace or person whose tasks are being shown, and its name.
    @State private var opened: (key: String, title: String)?
    /// The task that already has the clock, while the person decides. Its presence is the dialog.
    @State private var occupiedBy: String?
    @State private var wanted: GroupStat?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack { NavCircle(mark: .back) { if !path.isEmpty { path.removeLast() } }.accessibilityIdentifier("nav.back"); Spacer() }
                Text("Focus").font(Face.display(32)).tracking(-0.6).foregroundStyle(y.ink).padding(.top, 18)
                    .accessibilityIdentifier("stats.title")
                if let stats {
                    if stats.allTime.isEmpty { nothingYet } else { page(stats) }
                }
                Spacer().frame(height: 40)
            }
            .padding(.horizontal, Layout.pageMargin).padding(.top, 8).readableColumn()
        }
        .background(y.page.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .task(id: model.sessions) { read() }
        .modifier(SwitchHereDialog(runningTitle: $occupiedBy) {
            if let w = wanted { model.switchTimingTo(w.key, title: w.title) }
            wanted = nil
        })
    }

    private func read() {
        let open = model.allStores.map { (id: $0.id, name: model.workspaceName($0.id)) }
        stats = FocusStats.build(sessions: FocusStats.log(model.allStores, index: model.index), index: model.index,
                                 open: open, logins: [SyncSettings.login].compactMap { $0 })
    }

    private var nothingYet: some View {
        VStack(spacing: 8) {
            FocusGlyph(dayCounts: [], progress: nil).frame(width: 112, height: 112)
            Text("No focus yet").font(Face.text(16, .semibold)).foregroundStyle(y.ink)
            Text("Start the clock on any task and the time gathers here.")
                .font(Face.text(13)).foregroundStyle(y.muted).multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity).padding(.top, 60)
    }

    @ViewBuilder
    private func page(_ stats: FocusStats) -> some View {
        // Unpicked, the week, unless it is empty and there is a history.
        let span = spanPick ?? stats.openingSpan
        let cut = stats.cutsOffered.contains(cutPick) ? cutPick : StatsCut.tasks
        HStack(spacing: 8) {
            ForEach(StatsSpan.allCases, id: \.self) { s in
                SelectChip(label: s.label, selected: s == span) { spanPick = s; opened = nil }
            }
        }
        .padding(.top, 14)
        hero(stats, span)
        StatsLiveLine { path.append(Route.focus(nil)) }
        if !stats.breakdown(span).isEmpty {
            HStack(spacing: 8) {
                ForEach(stats.cutsOffered, id: \.self) { c in
                    SelectChip(label: c.label, selected: c == cut) { cutPick = c; opened = nil }
                }
            }
            .padding(.top, 18).padding(.bottom, 4)
            section(stats.breakdown(span), cut)
        }
    }

    private func hero(_ stats: FocusStats, _ span: StatsSpan) -> some View {
        let figure = FocusStats.figure(stats.breakdown(span).secs)
        let words = stats.words(span)
        return HStack(alignment: .center, spacing: 14) {
            VStack(alignment: .leading, spacing: 4) {
                Text(figure.text).font(Face.display(56)).tracking(-1).foregroundStyle(y.ink)
                    .lineLimit(1).minimumScaleFactor(0.5).accessibilityLabel(figure.spoken)
                ForEach(words, id: \.self) { line in
                    Text(line).font(Face.text(13)).foregroundStyle(y.muted)
                }
            }
            Spacer(minLength: 0)
            FocusGlyph(dayCounts: stats.review.strataDayCounts, progress: nil).frame(width: 116, height: 116)
        }
        .padding(.top, 14)
    }

    @ViewBuilder
    private func section(_ breakdown: Breakdown, _ cut: StatsCut) -> some View {
        let showing = opened.map { breakdown.inside(cut, $0.key) } ?? breakdown.of(cut)
        let top = max(showing.map(\.totalSecs).max() ?? 1, 1)
        let colours = model.workspaceColours
        if let opened {
            Button { self.opened = nil } label: {
                HStack(spacing: 6) {
                    YantraIcon(mark: .back, size: YantraIcons.small, tint: y.muted)
                    Text(opened.title).font(Face.text(13, .bold)).foregroundStyle(y.ink).lineLimit(1)
                    Spacer()
                }
                .frame(minHeight: 44).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Back to all \(cut.label.lowercased())")
        }
        if showing.isEmpty {
            Text(opened != nil ? "Nothing focused here in this period." : "Nothing to show here yet.")
                .font(Face.text(13)).foregroundStyle(y.muted).padding(.top, 18)
        }
        // Inside an opened list, workspace or person every row is a task again.
        let isTask = cut == .tasks || opened != nil
        ForEach(showing) { row in
            line(row, isTask: isTask, share: Double(row.totalSecs) / Double(top), colours: colours)
        }
    }

    private func line(_ row: GroupStat, isTask: Bool, share: Double, colours: [String: Int64]) -> some View {
        let parts = isTask ? history(row.key, colours) : []
        let place = isTask && !parts.isEmpty ? nil : row.place
        let more = !parts.isEmpty || place != nil
        let running = model.timingId == row.key
        return HStack(alignment: .center, spacing: 12) {
            if isTask {
                YantraCheckbox(state: row.done ? .done : row.inProgress ? .inProgress : .open, size: 20) {}
                    .allowsHitTesting(false)
            }
            VStack(alignment: .leading, spacing: 3) {
                HStack {
                    Text(row.title).font(Face.text(15, .medium)).foregroundStyle(y.ink).lineLimit(1)
                    Spacer(minLength: 8)
                    Text(Durations.ofSeconds(row.totalSecs)).font(Face.text(14, .semibold)).monospacedDigit().foregroundStyle(y.ink)
                }
                HStack(spacing: 0) {
                    Text(row.note(isTask: isTask) + (more ? " · " : "")).font(Face.text(12)).foregroundStyle(y.muted).lineLimit(1)
                    if !parts.isEmpty {
                        MetaLine(parts: parts)
                    } else if let place {
                        dot(row.workspaceId.flatMap { colours[$0] })
                        Text(place).font(Face.text(12)).foregroundStyle(y.muted).lineLimit(1)
                    }
                }
                GeometryReader { g in
                    Capsule().fill(y.accent.opacity(0.55)).frame(width: g.size.width * share)
                }
                .frame(height: 3).padding(.top, 4)
            }
            .contentShape(Rectangle())
            .onTapGesture {
                if isTask { path.append(Route.focus(row.key)) } else { opened = (row.key, row.title) }
            }
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isButton)
            if isTask {
                Button { toggle(row) } label: {
                    YantraIcon(mark: running ? .stop : .play, size: YantraIcons.medium, tint: running ? y.accent : y.muted)
                        .frame(width: 44, height: 44)
                        .background(Circle().fill(running ? y.accentFill : .clear))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(running ? "Stop the clock on \(row.title)" : "Start the clock on \(row.title)")
            }
        }
        .padding(.vertical, 10)
    }

    @ViewBuilder
    private func dot(_ stored: Int64?) -> some View {
        if let stored {
            Circle().fill(Color(argb: UInt32(truncatingIfNeeded: LabelPalette.display(stored, dark: y.dark))))
                .frame(width: 7, height: 7).padding(.trailing, 4)
        }
    }

    /// A task's line read as a record: where it lives and its tags, and nothing that asks.
    private func history(_ id: String, _ colours: [String: Int64]) -> [MetaPart] {
        guard let n = model.index.nodes[id] else { return [] }
        let task = model.index.rowMetaTask(n, list: model.index.owningList(of: n), workspaceColour: colours[n.workspaceId])
        return rowMetaParts(task, RowMetaContext(today: .today(), history: true))
    }

    private func toggle(_ row: GroupStat) {
        if model.timingId == row.key { model.stopTiming(); return }
        switch model.startTiming(row.key, title: row.title) {
        case .started, .elsewhere: break
        case let .occupied(_, byTitle): wanted = row; occupiedBy = byTitle
        }
    }
}

/// The running session, said under the headline. Its own view, so only this line redraws each second.
private struct StatsLiveLine: View {
    @EnvironmentObject private var timer: FocusTimer
    @Environment(\.y) private var y
    let open: () -> Void

    var body: some View {
        if let s = timer.state, !s.isFinished {
            Button(action: open) {
                HStack(spacing: 0) {
                    Text(sessionClock(s.readingSecs)).font(Face.mono(12, bold: true)).foregroundStyle(y.accent)
                    Text(" · " + (inlinePlain(s.nodeTitle).isEmpty ? "Untitled task" : inlinePlain(s.nodeTitle)))
                        .font(Face.text(12.5)).foregroundStyle(y.secondary).lineLimit(1)
                }
                .padding(.top, 10)
            }
            .buttonStyle(.plain)
            .accessibilityHint("Open the running session")
        }
    }
}
