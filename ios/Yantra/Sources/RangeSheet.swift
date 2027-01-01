import SwiftUI
import YantraCore

/// A range somebody has just marked on an empty day, and the question it raises — `PickForRange` in
/// `CalendarScreen.kt`.
///
/// Most of the hours you block out are for something already written down, so the tray is what it
/// offers, the same one as under the day: there are two ways in and not two interfaces. Here a tap is
/// the whole answer. An event of its own is the other one, a word at the foot.
struct RangeSheet: View {
    @ObservedObject var cal: CalendarModel
    let day: LocalDate
    let from: LocalDateTime
    let to: LocalDateTime
    let onTask: (Node) -> Void
    let onEvent: () -> Void
    @Environment(\.y) private var y

    private var hours: String {
        Clock.range(from.hour * 3600 + from.minute * 60, to.hour * 3600 + to.minute * 60)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            VStack(alignment: .leading, spacing: 4) {
                Text("What is this time for?").font(Face.display(19, .bold)).foregroundStyle(y.ink)
                    .accessibilityAddTraits(.isHeader)
                Text(hours).font(Face.mono(12)).foregroundStyle(y.muted)
                    .accessibilityIdentifier("calendar.range")
            }
            .padding(.horizontal, Layout.pageMargin).padding(.top, 26).padding(.bottom, 6)
            CalendarTaskRail(cal: cal, day: day, onPick: onTask)
                .frame(maxHeight: .infinity)
            Divider().frame(height: 0.5).overlay(y.hairline)
            Button(action: onEvent) {
                Text("Something else — make an event")
                    .font(Face.text(14, .semibold)).foregroundStyle(y.secondary)
                    .frame(maxWidth: .infinity, minHeight: 52)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
        .background(y.rail.ignoresSafeArea())
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
    }
}
