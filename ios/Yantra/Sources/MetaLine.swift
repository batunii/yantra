import SwiftUI
import YantraCore

/// A task row's one line under its title, from `rowMetaParts` — `MetaLine` in Common.kt: the square
/// chips first, then the words with faint " · " between them.
///
/// One line, never two. When it does not fit, trailing tags give way and "+N" says how many; past
/// that the words are cut short. `ViewThatFits` takes the first that fits, which is `tagsToDrop`'s
/// rule without measuring anything here.
struct MetaLine: View {
    let parts: [MetaPart]
    @Environment(\.y) private var y

    private var chips: [MetaPart] { parts.filter { $0.kind == .chip } }
    private var words: [MetaPart] { parts.filter { $0.kind == .text } }

    var body: some View {
        if !parts.isEmpty {
            let tags = words.filter { $0.role == .tag }.count
            ViewThatFits(in: .horizontal) {
                ForEach(0...tags, id: \.self) { dropped in
                    line(dropped).fixedSize(horizontal: true, vertical: false)
                }
                line(tags)
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(rowMetaText(parts))
        }
    }

    private func line(_ dropped: Int) -> some View {
        HStack(spacing: 8) {
            ForEach(Array(chips.enumerated()), id: \.offset) { _, part in chip(part) }
            if !words.isEmpty {
                text(dropped).font(Face.text(12.5, .medium)).lineLimit(1).truncationMode(.tail)
            }
        }
    }

    private func chip(_ part: MetaPart) -> some View {
        let ink: Color
        let ground: Color
        switch part.tone {
        case .late: ink = y.overdue; ground = y.overdueChipBg
        case .today: ink = y.due; ground = y.dueChipBg
        case .plain: ink = y.secondary; ground = y.neutralChipBg
        }
        return HStack(spacing: 4) {
            YantraIcon(mark: part.role == .person ? .person : .calendar, size: YantraIcons.small, tint: ink)
            Text(part.text).font(Face.text(12, .semibold)).foregroundStyle(ink).lineLimit(1)
        }
        .padding(.horizontal, 7).padding(.vertical, 3)
        .background(RoundedRectangle(cornerRadius: 5).fill(ground))
    }

    private func text(_ dropped: Int) -> Text {
        var out = Text("")
        for (i, part) in words.dropLast(dropped).enumerated() {
            if i > 0 { out = out + Text(" · ").foregroundColor(y.dim.opacity(0.55)) }
            // The workspace's dot, there only while more than one is open.
            if part.role == .list, let dot = colour(part.dot) {
                out = out + Text("● ").font(.system(size: 8)).foregroundColor(dot)
            }
            out = out + Text(part.text).foregroundColor(ink(part))
        }
        if dropped > 0 {
            out = out + Text(" +\(dropped)").foregroundColor(y.dim)
        }
        return out
    }

    private func ink(_ part: MetaPart) -> Color {
        switch part.role {
        case .list: return colour(part.colour) ?? y.secondary
        case .tag: return colour(part.colour) ?? y.dim
        case .date, .person: return y.dim
        }
    }

    private func colour(_ stored: Int64?) -> Color? {
        stored.map { Color(argb: UInt32(truncatingIfNeeded: LabelPalette.display($0, dark: y.dark))) }
    }
}
