import SwiftUI
import YantraCore

/// The day, or several, and the tray beside them where there is room for it.
///
/// Named `DayTimeline` rather than `TimelineView`, which is SwiftUI's own.
struct DayTimeline: View {
    @ObservedObject var cal: CalendarModel
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Binding var path: NavigationPath
    let railOpen: Bool
    /// True once the window is wide enough for the rail to be a column beside the day.
    let wide: Bool
    let onOpenEvent: (String) -> Void
    /// Somebody else's meeting, opened as theirs — it has no node of ours to navigate to.
    let onOpenMeeting: (DayItem.DeviceItem) -> Void
    /// A range marked on an empty day, waiting to be told what goes in it.
    let onMark: (LocalDate, LocalDateTime, LocalDateTime) -> Void

    var body: some View {
        HStack(spacing: 0) {
            // Yield the width the rail needs rather than pushing it off the edge: a vertical
            // ScrollView will happily take every point offered, and the rail is a fixed column.
            pages.frame(maxWidth: .infinity)
            if railOpen, wide {
                Divider().frame(width: 0.5).overlay(y.hairline)
                CalendarTaskRail(cal: cal, day: cal.selected).frame(width: 248)
            }
        }
    }

    /// The day before and the day after are beside this one and come in under a finger, hours,
    /// headings, strip and all.
    private var pages: some View {
        Pager(at: cal.page, step: cal.pageStep, onTurn: { cal.turn(to: $0) }) { page in
            DayPage(cal: cal, days: cal.days(ofPage: page), onOpenEvent: onOpenEvent, onOpenMeeting: onOpenMeeting,
                    onOpenNode: { path.append(Route.node($0)) }, onMark: onMark)
                .environmentObject(model)
                .environment(\.y, y)
        }
        // A page's number means something else in another view of the days, so that is another pager.
        .id("\(cal.mode.rawValue)\(cal.daysAcross)")
    }
}

/// One page of the calendar's hours: the ruler and what sits against it, for one day or several.
struct DayPage: View {
    @ObservedObject var cal: CalendarModel
    let days: [LocalDate]
    let onOpenEvent: (String) -> Void
    let onOpenMeeting: (DayItem.DeviceItem) -> Void
    let onOpenNode: (String) -> Void
    let onMark: (LocalDate, LocalDateTime, LocalDateTime) -> Void

    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    /// The hour's height when the pinch began. A magnification is relative to the start of the
    /// gesture, so it has to multiply the height from then — not the height it has already produced.
    @State private var pinchBase: CGFloat?
    @StateObject private var hands = DayHands()
    /// Whether the page has been put at its opening hour. Once: coming back from a page pushed over
    /// the calendar is coming back to where you were.
    @State private var opened = false

    /// The width of the hour column. Wide enough for "00:00" and no wider.
    private let gutter: CGFloat = 44

    /// Puts down the task the rail picked up — the same sitting a drag would have made on an iPad.
    private func place(at start: LocalDateTime, taskId: String? = nil) {
        guard let id = taskId ?? cal.placing?.id else {
            Diagnostics.log("calendar.placeWithNothingInHand")
            return
        }
        Diagnostics.log("calendar.place", ["task": id, "at": "\(start)", "dropped": taskId != nil])
        // Added as time, so eleven at night runs to midnight: the hour used to be held at 23, which
        // put down a sitting with no length at all.
        let end = start.adding(seconds: TimelineLayout.defaultSittingMinutes * 60)
        // Put down only once the write landed. A refused one (read-only workspace, a task with no
        // page) keeps the task in hand, so the banner still says what a tap will do, and
        // `model.refusal` says why it did not.
        guard model.schedule(taskId: id, from: start, to: end) else {
            UINotificationFeedbackGenerator().notificationOccurred(.error)
            return
        }
        cal.placing = nil
        UINotificationFeedbackGenerator().notificationOccurred(.success)
    }

    /// Where the day opens — see `OpeningHour`. Today opens an hour before now; any other day opens
    /// at seven, having no "now" to show.
    private var openingHour: Double {
        OpeningHour.forDays(days, now: LocalDateTime(date: .today(), hour: Calendar.current.component(.hour, from: Date()),
                                                     minute: Calendar.current.component(.minute, from: Date())))
    }

    /// The picked-up block's new place, and where the file has it: what `settle` waits on.
    private struct Settling: Equatable { var put: BlockDrag?; var start: Int?; var end: Int? }

    private var settling: Settling {
        guard let put = hands.settling else { return Settling() }
        for day in days {
            let blocks = TimelineLayout.forDay(cal.items(day), day: day).blocks
            if let b = blocks.first(where: { $0.item.nodeId == put.nodeId }) {
                return Settling(put: put, start: b.startMinute, end: b.endMinute)
            }
        }
        return Settling(put: put)
    }

    /// The index catching up ends it, or failing that a moment's wait: a write that never arrives
    /// must not keep a block somewhere the file does not have it.
    private func settle(_ now: Settling) async {
        guard let put = now.put else { return }
        if now.start != put.startMinute || now.end != put.endMinute {
            try? await Task.sleep(nanoseconds: 1_500_000_000)
            guard !Task.isCancelled else { return }
        }
        if hands.settling == put { hands.settling = nil }
    }

    var body: some View {
        VStack(spacing: 0) {
            dayHeaders
            allDayBar
            hours
        }
        .frame(maxWidth: .infinity)
        // Pinch to zoom the hour. Clamped, so a pinch can be enthusiastic without producing a
        // timeline nobody can read.
        //
        // **Simultaneous, or it eats the scroll.** `.gesture` attached to a view that *contains*
        // a ScrollView takes priority over the scrolling inside it — with one finger as much as
        // two — so this one line is what stopped the day being scrollable at all, everywhere
        // except the hour gutter. A pinch and a scroll are not in competition: nobody pinches by
        // accident while dragging, and the two can be recognised together.
        //
        // **From the height the pinch started at.** It multiplied the stored height, and every
        // change re-stores it — so each frame of one pinch compounded the last, and a small
        // spread flung the day to its limit.
        .simultaneousGesture(MagnifyGesture()
            .onChanged { g in
                let base = pinchBase ?? cal.hourHeight
                if pinchBase == nil { pinchBase = base }
                let next = base * g.magnification
                cal.hourHeight = min(max(next, CalendarModel.minHourHeight), CalendarModel.maxHourHeight)
            }
            .onEnded { _ in pinchBase = nil })
        .task(id: settling) { await settle(settling) }
        .onChange(of: days) { _, _ in hands.letGo() }
    }

    private var hours: some View {
        ScrollViewReader { proxy in
            ScrollView {
                HStack(alignment: .top, spacing: 0) {
                    HourGutter(hourHeight: cal.hourHeight).frame(width: gutter)
                    ForEach(days, id: \.self) { day in
                        column(day)
                        if day != days.last { Divider().frame(width: 0.5).overlay(y.hairline) }
                    }
                }
                // One anchor per hour, so the opening scroll has something to land on.
                .overlay(alignment: .top) {
                    VStack(spacing: 0) {
                        ForEach(0..<24, id: \.self) { h in
                            Color.clear.frame(height: cal.hourHeight).id("h\(h)")
                        }
                    }
                    .allowsHitTesting(false)
                }
            }
            // Anchors are whole hours, so the fraction rounds down to the hour it falls in:
            // half past two opens at one rather than at half past one. The lead is what
            // matters — what you are in the middle of stays on screen — and half an hour of
            // extra context above it costs nothing.
            .onAppear {
                guard !opened else { return }
                opened = true
                let hour = "h\(Int(openingHour))"
                proxy.scrollTo(hour, anchor: .top)
                // And again once the page has been laid out: one made ahead, off the screen, appears
                // before its hours have a height, and there is nothing yet to scroll to.
                DispatchQueue.main.async { proxy.scrollTo(hour, anchor: .top) }
            }
            // Named, so a test can ask where the hours actually are rather than guess at a
            // fraction of the window: the day opens on the current hour, so which part of
            // it is on screen depends on what time the suite runs.
            .accessibilityIdentifier("calendar.timeline")
        }
    }

    private func column(_ day: LocalDate) -> some View {
        DayColumn(day: day, cal: cal, hands: hands, items: cal.items(day),
                  hourHeight: cal.hourHeight, compact: days.count > 1,
                  onOpenEvent: onOpenEvent,
                  onOpenMeeting: onOpenMeeting,
                  onOpenNode: onOpenNode,
                  onMark: { from, to in onMark(day, from, to) },
                  onPlace: { at, id in place(at: at, taskId: id) })
    }

    /// Which day each column is. A week with no dates on it is a grid of identical columns, and the
    /// heading above only names the span.
    @ViewBuilder
    private var dayHeaders: some View {
        if days.count > 1 {
            HStack(alignment: .top, spacing: 0) {
                Color.clear.frame(width: gutter, height: 1)
                ForEach(days, id: \.self) { day in
                    let isToday = day == .today()
                    VStack(spacing: 2) {
                        Text(weekdayLetter(day)).font(Face.mono(9.5, bold: true)).foregroundStyle(y.dim)
                        Text("\(day.day)")
                            .font(Face.text(14, isToday ? .bold : .regular))
                            .foregroundStyle(isToday ? y.accentText : y.ink)
                            .frame(width: 26, height: 26)
                            .background(Circle().fill(isToday ? y.accentFill : .clear))
                    }
                    .frame(maxWidth: .infinity)
                    .contentShape(Rectangle())
                    // Tapping a column heading is how you get from a week to that day.
                    .onTapGesture { cal.selected = day; cal.mode = .day }
                }
            }
            .padding(.vertical, 6)
            Divider().frame(height: 0.5).overlay(y.hairline)
        }
    }

    private func weekdayLetter(_ d: LocalDate) -> String {
        let f = DateFormatter(); f.dateFormat = "EEE"
        return f.string(from: d.startOfDay()).uppercased()
    }

    /// All-day and cross-day events as chips above the ruler, and only them: a day's tasks without an
    /// hour are on the tray's first chip.
    private var allDayBar: some View {
        let chips = days.flatMap { d in TimelineLayout.forDay(cal.items(d), day: d).allDay }
        return Group {
            if !chips.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(chips) { item in
                            HStack(spacing: 5) {
                                Text(inlinePlain(item.title) { model.index.title(of: $0) })
                                    .font(Face.text(11.5, .medium)).lineLimit(1)
                                    .foregroundStyle(y.ink)
                                if case let .device(d) = item, let name = d.calendarName {
                                    Text(name).font(Face.text(10.5, .semibold)).lineLimit(1)
                                        .foregroundStyle(y.accentText)
                                }
                            }
                                .padding(.horizontal, 9).padding(.vertical, 5)
                                .background(RoundedRectangle(cornerRadius: 7).fill(y.surfaceHigh))
                                .onTapGesture {
                                    if case let .event(e) = item { onOpenEvent(e.nodeId) }
                                    if case let .device(d) = item { onOpenMeeting(d) }
                                    if case let .task(t) = item { onOpenNode(t.nodeId) }
                                }
                        }
                    }
                    .padding(.horizontal, Layout.pageMargin).padding(.vertical, 7)
                }
                Divider().frame(height: 0.5).overlay(y.hairline)
            }
        }
    }
}

/// The hours down the left. Drawn once for every column, because a ruler per column would be a
/// ruler you have to check against its neighbour.
struct HourGutter: View {
    let hourHeight: CGFloat
    @Environment(\.y) private var y
    var body: some View {
        VStack(alignment: .trailing, spacing: 0) {
            ForEach(0..<24, id: \.self) { h in
                // The label sits at the top of its hour, which is the line it names.
                Text(String(format: "%02d:00", h))
                    .font(Face.mono(9.5)).foregroundStyle(y.dim)
                    .frame(height: hourHeight, alignment: .top)
                    .padding(.trailing, 6)
            }
        }
    }
}

struct DayColumn: View {
    let day: LocalDate
    /// The calendar, for the task being carried over the day out of the rail.
    @ObservedObject var cal: CalendarModel
    /// What a finger is doing to the hours on this page.
    @ObservedObject var hands: DayHands
    let items: [DayItem]
    let hourHeight: CGFloat
    /// One of several days: blocks too narrow to draw handles on, though their ends still pull.
    var compact = false
    let onOpenEvent: (String) -> Void
    let onOpenMeeting: (DayItem.DeviceItem) -> Void
    let onOpenNode: (String) -> Void
    let onMark: (LocalDateTime, LocalDateTime) -> Void
    /// Where a task is being put down, and which one — a drop names its own task, while a tap
    /// places whatever the rail picked up.
    var onPlace: (LocalDateTime, String?) -> Void = { _, _ in }

    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    /// Whether a drag is over this column right now.
    @State private var hovering = false

    private var minuteHeight: CGFloat { hourHeight / 60 }

    private func at(_ minute: Int) -> LocalDateTime { LocalDateTime(date: day).adding(seconds: minute * 60) }

    // MARK: what a finger does

    private func block(at p: CGPoint, _ width: CGFloat, in blocks: [TimedBlock]) -> TimedBlock? {
        TimelineLayout.block(atX: Double(p.x), y: Double(p.y), in: blocks,
                             laneWidth: Double(width), hourHeight: Double(hourHeight))
    }

    private func mayHold(_ p: CGPoint, _ width: CGFloat, _ blocks: [TimedBlock]) -> Bool {
        guard hands.idle else { return false }
        guard let b = block(at: p, width, in: blocks) else { return true }
        // Not one that is still settling: it is drawn where it was put, and the data has it elsewhere.
        return TimelineLayout.canMove(b.item) && hands.settling?.nodeId != b.item.nodeId
    }

    private func hold(_ p: CGPoint, _ width: CGFloat, _ blocks: [TimedBlock]) {
        guard let b = block(at: p, width, in: blocks) else {
            hands.take(RangeMark(at: Double(p.y), hourHeight: Double(hourHeight)), on: day)
            return
        }
        let frame = TimelineLayout.frame(start: b.startMinute, end: b.endMinute, column: b.column, columns: b.columns,
                                         laneWidth: Double(width), hourHeight: Double(hourHeight))
        let grab = TimelineLayout.grab(at: Double(p.y) - frame.y, height: frame.height)
        hands.take(BlockHold(b, grab: grab, at: Double(p.y), hourHeight: Double(hourHeight)), by: .hours)
    }

    private func end(_ lifted: Bool, _ blocks: [TimedBlock], by who: DayHands.Holder) {
        guard hands.holder == who else { return }
        let hold = hands.hold
        let mark = hands.markDay == day ? hands.mark : nil
        hands.finish()
        guard lifted else { return }
        if let mark {
            onMark(at(mark.landed.start), at(mark.landed.end))
            return
        }
        guard let hold else { return }
        switch hold.release(among: blocks) {
        case .select: hands.selected = hold.block.item.nodeId
        case let .write(landed): write(landed)
        case .nothing: break
        }
    }

    /// Written once, when the finger has gone. A write that is refused puts the block back, and
    /// `model.refusal` says why.
    private func write(_ drag: BlockDrag) {
        hands.settling = drag
        guard model.setSpan(drag.nodeId, from: at(drag.startMinute), to: at(drag.endMinute)) else {
            hands.settling = nil
            UINotificationFeedbackGenerator().notificationOccurred(.error)
            return
        }
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
    }

    /// The same change without a drag, for VoiceOver: a quarter hour, and the new hours said back.
    private func nudge(_ block: TimedBlock, _ grab: BlockGrab, _ minutes: Int) {
        guard hands.idle, hands.settling == nil, let drag = BlockHold.nudged(block, grab, by: minutes) else { return }
        write(drag)
        AccessibilityNotification.Announcement(Clock.range(drag.startMinute * 60, drag.endMinute * 60)).post()
    }

    // MARK: what is drawn

    var body: some View {
        let layout = TimelineLayout.forDay(items, day: day)
        GeometryReader { geo in
            ZStack(alignment: .topLeading) {
                surface(layout.blocks)
                // The ruler, laid out rather than offset. Twenty-four rules positioned by hand at
                // half-point heights land on different sub-pixels as the hour grows and some of
                // them stop being drawn at all; a stack gives every hour the same treatment.
                VStack(spacing: 0) {
                    ForEach(0..<24, id: \.self) { _ in
                        Rectangle().fill(y.hairline).frame(height: 0.5)
                        Spacer(minLength: 0)
                    }
                }
                .frame(height: CGFloat(24) * hourHeight)
                .allowsHitTesting(false)
                // Now, on today only. A line across a day that is not today is a line about nothing.
                if day == .today() {
                    let minute = LocalDateTime.of(Date()).secondOfDay / 60
                    Rectangle().fill(y.crimson).frame(height: 1.5)
                        .offset(y: CGFloat(minute) * minuteHeight)
                        .allowsHitTesting(false)
                }
                ForEach(layout.blocks) { block in drawn(block, laneWidth: geo.size.width) }
                // After every block, so a handle is never underneath one of its neighbours.
                if let picked = layout.blocks.first(where: { $0.item.nodeId == hands.selected }) {
                    puck(.top, of: picked, laneWidth: geo.size.width, layout.blocks)
                    puck(.bottom, of: picked, laneWidth: geo.size.width, layout.blocks)
                }
                if hands.markDay == day, let mark = hands.mark { marked(mark) }
            }
            .frame(height: CGFloat(24) * hourHeight)
            .contentShape(Rectangle())
            // Where a task dropped out of the rail lands.
            //
            // The location comes in this view's own coordinates, which is the whole reason a drop
            // beats a carried gesture here: no shared coordinate space to arrange, no frames to
            // report upwards, and it works the same whether the rail is a column beside the day or a
            // drawer under it.
            .dropDestination(for: CarriedTaskRef.self) { items, location in
                guard let item = items.first else { return false }
                let minute = TimelineLayout.dropMinute(offset: location.y, hourHeight: hourHeight)
                onPlace(at(minute), item.id)
                return true
            } isTargeted: { over in
                // What the day says back while something is over it. Without it a drop is a leap of
                // faith: you let go and hope it was the right column.
                hovering = over
            }
            .overlay {
                if hovering {
                    RoundedRectangle(cornerRadius: 8)
                        .strokeBorder(y.accent, style: StrokeStyle(lineWidth: 1.5, dash: [5, 4]))
                        .allowsHitTesting(false)
                }
            }
        }
        .frame(height: CGFloat(24) * hourHeight)
        .frame(maxWidth: .infinity)
    }

    /// Behind everything: the bare hours, and the recogniser for every hold on the column.
    private func surface(_ blocks: [TimedBlock]) -> some View {
        HoursTouch(
            onTouch: { hands.newTouch() },
            mayHold: { p, width in mayHold(p, width, blocks) },
            onHold: { p, width in hold(p, width, blocks) },
            onMove: { to in hands.move(to: to, hourHeight: hourHeight, by: .hours) },
            onEnd: { lifted in end(lifted, blocks, by: .hours) },
            // Putting down what the rail picked up. A tap, not a drag, so it costs nothing to aim and
            // nothing to change your mind. With nothing in hand it puts the picked-out block down: a
            // selection that survived a tap on the bare day would be a mode to remember being in.
            onTap: { down in
                guard !hands.ateTouch else { return }
                hands.selected = nil
                guard cal.placing != nil else { return }
                onPlace(at(TimelineLayout.dropMinute(offset: down, hourHeight: hourHeight)), nil)
            })
            .frame(height: CGFloat(24) * hourHeight)
    }

    private func drawn(_ block: TimedBlock, laneWidth: CGFloat) -> some View {
        let id = block.item.nodeId
        let live: BlockDrag? = hands.hold?.drag.nodeId == id ? hands.hold?.drag : nil
        let shown = hands.shown(id)
        let frame = TimelineLayout.frame(start: shown?.startMinute ?? block.startMinute,
                                         end: shown?.endMinute ?? block.endMinute,
                                         column: block.column, columns: block.columns,
                                         laneWidth: Double(laneWidth), hourHeight: Double(hourHeight))
        let selected: Bool = hands.selected == id
        return TimelineBlock(block: block, live: live, selected: selected,
                             handles: !compact && !selected && frame.height >= 34,
                             hands: hands,
                             onOpenEvent: onOpenEvent, onOpenMeeting: onOpenMeeting, onOpenNode: onOpenNode,
                             onNudge: { grab, minutes in nudge(block, grab, minutes) })
            .frame(width: CGFloat(frame.width), height: CGFloat(frame.height))
            .offset(x: CGFloat(frame.x), y: CGFloat(frame.y))
            .zIndex(live == nil ? 0 : 1)
    }

    private func puck(_ grab: BlockGrab, of block: TimedBlock, laneWidth: CGFloat, _ blocks: [TimedBlock]) -> some View {
        let shown = hands.shown(block.item.nodeId)
        let start: Int = shown?.startMinute ?? block.startMinute
        let end: Int = shown?.endMinute ?? block.endMinute
        let minute: Int = grab == .top ? start : end
        let frame = TimelineLayout.frame(start: start, end: end, column: block.column, columns: block.columns,
                                         laneWidth: Double(laneWidth), hourHeight: Double(hourHeight))
        let side = EdgePuck.side
        let who: DayHands.Holder = grab == .top ? .top : .bottom
        let x = CGFloat(frame.x + frame.width / 2) - side / 2
        let top = CGFloat(minute) * minuteHeight - side / 2
        return ZStack {
            Circle().fill(y.page).frame(width: 16, height: 16)
            Circle().stroke(y.accent, lineWidth: 2.5).frame(width: 16, height: 16)
            EdgePuck(grab: grab, value: Clock.format(minute * 60),
                     onHold: { down in
                         guard hands.settling == nil else { return }
                         let hold = BlockHold(block, grab: grab, at: Double(down), hourHeight: Double(hourHeight))
                         hands.take(hold, by: who)
                     },
                     onMove: { to in hands.move(to: to, hourHeight: hourHeight, by: who) },
                     onEnd: { lifted in self.end(lifted, blocks, by: who) },
                     onStep: { minutes in nudge(block, grab, minutes) })
        }
        .frame(width: side, height: side)
        .offset(x: x, y: top)
        .zIndex(2)
    }

    /// The range being marked out, while a finger is down: what it will be if let go here.
    private func marked(_ mark: RangeMark) -> some View {
        let top = CGFloat(mark.start) * minuteHeight
        let height = CGFloat(mark.end - mark.start) * minuteHeight
        return RoundedRectangle(cornerRadius: 6).fill(y.accentFill)
            .overlay(RoundedRectangle(cornerRadius: 6).stroke(y.accentBorder, lineWidth: 1))
            .overlay(alignment: .topLeading) {
                Text(mark.words).font(Face.text(11, .bold)).foregroundStyle(y.accentText)
                    .lineLimit(1).fixedSize()
                    .padding(.horizontal, 6).padding(.vertical, 2)
            }
            .frame(height: max(height, 8))
            .offset(y: top)
            .zIndex(1)
            .allowsHitTesting(false)
    }
}

struct TimelineBlock: View {
    let block: TimedBlock
    /// Where a finger has it, while one does.
    let live: BlockDrag?
    let selected: Bool
    /// Whether its two ends are drawn as something to pull.
    let handles: Bool
    let hands: DayHands
    let onOpenEvent: (String) -> Void
    let onOpenMeeting: (DayItem.DeviceItem) -> Void
    let onOpenNode: (String) -> Void
    /// A quarter hour one way or the other, by the whole block or one end.
    let onNudge: (BlockGrab, Int) -> Void
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y

    private var writable: Bool { TimelineLayout.canMove(block.item) }

    private func open() {
        // The finger that lifts here may have been holding the block, not tapping it.
        guard !hands.ateTouch else { return }
        hands.selected = nil
        switch block.item {
        case let .event(e): onOpenEvent(e.nodeId)
        // Their meeting opens as their meeting. It used to do nothing whatsoever unless a task
        // of yours happened to be attached to it — a block you can see and cannot touch.
        case let .device(d): onOpenMeeting(d)
        case let .task(t): onOpenNode(t.nodeId)
        }
    }

    var body: some View {
        Button(action: open) { face }
            .buttonStyle(.plain)
            .overlay(alignment: .top) { handle(.top) }
            .overlay(alignment: .bottom) { handle(.bottom) }
            .accessibilityValue(Clock.range(block.startMinute * 60, block.endMinute * 60))
            .accessibilityAddTraits(selected ? .isSelected : [])
            // What a drag does, for anyone who cannot make one.
            .accessibilityActions {
                if writable {
                    Button("Move 15 minutes later") { onNudge(.move, 15) }
                    Button("Move 15 minutes earlier") { onNudge(.move, -15) }
                    Button("End 15 minutes later") { onNudge(.bottom, 15) }
                    Button("End 15 minutes earlier") { onNudge(.bottom, -15) }
                    Button("Start 15 minutes later") { onNudge(.top, 15) }
                    Button("Start 15 minutes earlier") { onNudge(.top, -15) }
                }
            }
    }

    @ViewBuilder
    private func handle(_ grab: BlockGrab) -> some View {
        if handles, writable {
            let lit: Bool = live?.grab == grab
            Capsule().fill(accent.opacity(lit ? 1 : 0.55))
                .frame(width: lit ? 34 : 26, height: 3)
                .padding(.vertical, 2)
                .allowsHitTesting(false)
                .accessibilityHidden(true)
        }
    }

    private var face: some View {
        let short: Bool = block.endMinute - block.startMinute <= 30
        let border: Color = selected ? y.accent : accent.opacity(0.35)
        return HStack(alignment: .top, spacing: 6) {
            RoundedRectangle(cornerRadius: 1.5).fill(accent).frame(width: 3)
            words(short)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 5).padding(.vertical, 3)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(RoundedRectangle(cornerRadius: 6).fill(fill))
        .overlay(RoundedRectangle(cornerRadius: 6).stroke(border, lineWidth: selected ? 1.5 : 1))
        .contentShape(Rectangle())
    }

    private func words(_ short: Bool) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            HStack(spacing: 4) {
                // While it is held the hours are what you need to see, so they come first on a block
                // with one line to give.
                if short, let live { time(live) }
                Text(title).font(Face.text(short ? 11 : 12, .medium)).foregroundStyle(y.ink).lineLimit(short ? 1 : 2)
                // A short block has one line to give, so whose calendar it is rides on it
                // and is the first thing to go when the title needs the room.
                if short, let calendarName {
                    Text(calendarName).font(Face.text(10, .semibold)).foregroundStyle(y.accentText)
                        .lineLimit(1).layoutPriority(-1)
                }
            }
            if !short, let live { time(live) }
            if !short, let calendarName {
                Text(calendarName).font(Face.text(10, .semibold)).foregroundStyle(y.accentText).lineLimit(1)
            }
            if !short, let sub { Text(sub).font(Face.text(10)).foregroundStyle(y.dim).lineLimit(1) }
        }
    }

    private func time(_ drag: BlockDrag) -> some View {
        Text(drag.words).font(Face.text(11, .bold)).foregroundStyle(y.muted).lineLimit(1).fixedSize()
    }

    private var title: String {
        if case let .device(d) = block.item { return d.taskTitle ?? d.title }
        return inlinePlain(block.item.title) { model.index.title(of: $0) }
    }
    /// Whose calendar a meeting is in. Only theirs: your own events are in your repository, and the
    /// spine already says which one.
    private var calendarName: String? {
        if case let .device(d) = block.item { return d.calendarName }
        return nil
    }
    private var sub: String? {
        switch block.item {
        case let .event(e): return e.location
        case let .device(d): return d.location
        case .task: return nil
        }
    }
    private var accent: Color {
        switch block.item {
        case let .event(e): return e.tint.flatMap { swatchColor($0, dark: y.dark) } ?? y.accent
        case let .device(d): return deviceColor(d.color, y: y)
        case let .task(t): return t.done ? y.dim : y.secondary
        }
    }
    private var fill: Color { accent.opacity(y.dark ? 0.16 : 0.12) }
}

/// The tray of tasks beside the day, or under it.
///
/// `CalendarTaskRail` rather than `TaskRail`, which the task page already uses for the list of
/// siblings beside a page. Different rails, different questions.
///
/// The rail is what the day view is *for*: a calendar can only draw what already has a date, so the
/// task most in need of a time is the one it cannot show, and a rail you have to go and find does
/// not answer that.
///
/// What is on it and what it says are `RailTray`'s, in YantraCore.
struct CalendarTaskRail: View {
    @ObservedObject var cal: CalendarModel
    /// The day being planned: the first chip and its tasks are this day's.
    let day: LocalDate
    /// Folds the drawer away. Only a drawer has one — a column does not go anywhere.
    var onClose: (() -> Void)?
    /// Where a tap is the whole answer (`PickForRange`): the task goes to this, and is not picked up.
    var onPick: ((Node) -> Void)?
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y

    private var shelves: [RailBucket: [Node]] {
        let open = model.index.nodes.values.filter { $0.type == NodeType.task && !$0.done }
        return railShelves(Array(open), planning: day, order: model.taskOrder)
    }

    private func words(_ t: Node) -> String {
        let plain = inlinePlain(t.title ?? "") { model.index.title(of: $0) }
        return plain.isEmpty ? "Untitled" : plain
    }

    var body: some View {
        let all = shelves
        let runs = RailTray.runs(cal.shelf, all, day: day)
        VStack(alignment: .leading, spacing: 0) {
            chips(RailTray.chips(all, day: day))
            Divider().frame(height: 0.5).overlay(y.hairline)
            ScrollView {
                // Each task its own card, a little apart — `TaskRail`'s rows. They were bare lines
                // run edge to edge, which read as one block of text rather than things to pick up.
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(runs.indices, id: \.self) { i in run(runs[i]) }
                    Spacer().frame(height: 60)
                }
                .padding(.horizontal, 12).padding(.top, 6)
            }
            // A fresh list for each day and shelf: one kept where it was scrolled to would open
            // tomorrow with tomorrow's own tasks above the top.
            .id("\(day)|\(cal.shelf.rawValue)")
        }
        .background(y.rail)
    }

    /// Every shelf, including the empty ones, so the tabs do not move about as the day goes on. A
    /// control whose buttons change position depending on your data cannot be learned.
    private func chips(_ chips: [RailTray.Chip]) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 4) {
                ForEach(chips, id: \.bucket) { chip in self.chip(chip) }
            }
            .padding(.horizontal, 12).padding(.top, 8).padding(.bottom, 6)
        }
    }

    private func chip(_ chip: RailTray.Chip) -> some View {
        let on: Bool = cal.shelf == chip.bucket
        let ink: Color = on ? y.accentText : y.muted
        let countInk: Color = on ? y.accentText.opacity(0.7) : y.dim
        return Button { cal.shelf = chip.bucket } label: {
            // A tab is a control, not a column of data, so it reads at chip size —
            // and says how much is on its shelf, as `TaskRail` does.
            HStack(spacing: 4) {
                Text(chip.name).font(Face.text(12, on ? .bold : .medium)).foregroundStyle(ink)
                if chip.count > 0 {
                    Text("\(chip.count)").font(Face.mono(12)).foregroundStyle(countInk)
                }
            }
            .lineLimit(1).fixedSize()
            .padding(.horizontal, 8).padding(.vertical, 10)
            .background(RoundedRectangle(cornerRadius: 8).fill(on ? y.accentFill : .clear))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(on ? [.isSelected] : [])
    }

    @ViewBuilder
    private func run(_ run: RailTray.Run) -> some View {
        if let heading = run.heading {
            Text(heading).font(Face.text(12, .semibold)).foregroundStyle(y.dim)
                .padding(.top, 10).padding(.bottom, 2)
                .accessibilityAddTraits(.isHeader)
        }
        if let empty = run.empty {
            Text(empty).font(Face.text(12)).foregroundStyle(y.dim).padding(.vertical, 8)
        }
        ForEach(run.tasks) { t in row(t) }
    }

    @ViewBuilder
    private func row(_ t: Node) -> some View {
        if let onPick {
            Button { onPick(t) } label: { card(t) }.buttonStyle(.plain)
        } else {
            // Tap to pick up, hold to carry. Two ways to the same place, because a
            // drag is quick when you know it is there and invisible when you do not —
            // and because a hold-and-drag is hard work for anyone whose hands are not.
            Button { pickUp(t) } label: { card(t) }
                .buttonStyle(.plain)
                // The system's own drag, not a gesture of ours — see `CarriedTaskRef`. The
                // preview is the row, so what lifts is the thing you touched.
                .draggable(CarriedTaskRef(id: t.id, title: words(t))) { lifted(t) }
        }
    }

    private func card(_ t: Node) -> some View {
        HStack(spacing: 8) {
            Text(words(t))
                .font(Face.text(12, .semibold)).foregroundStyle(y.ink).lineLimit(2)
                .multilineTextAlignment(.leading)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 10).padding(.vertical, 9)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 8).fill(y.cardBg))
        .contentShape(Rectangle())
    }

    private func lifted(_ t: Node) -> some View {
        Text(words(t))
            .font(Face.text(12.5, .semibold)).foregroundStyle(y.ink).lineLimit(1)
            .padding(.horizontal, 12).padding(.vertical, 8)
            .background(RoundedRectangle(cornerRadius: 8).fill(y.accentFill))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(y.accentBorder, lineWidth: 1))
    }

    /// Picks a task up so a tap on the day can put it down.
    ///
    /// The sheet closes in the same breath: leaving it up would hide the thing being aimed at, and
    /// a calendar you cannot see is not a calendar you can drop onto.
    private func pickUp(_ task: Node) {
        cal.placing = .init(id: task.id, title: words(task))
        UIImpactFeedbackGenerator(style: .rigid).impactOccurred(intensity: 0.6)
        // The drawer folds away so the hours it was covering can be tapped. A column stays: it
        // covers nothing.
        onClose?()
    }
}
