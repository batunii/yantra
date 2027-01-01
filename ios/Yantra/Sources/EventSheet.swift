import SwiftUI
import YantraCore

/// What the sheet opened on: an event to change, or a range waiting to be told what goes in it.
enum EventSheetTarget: Identifiable {
    case editing(String)
    /// A day, and optionally the range marked out on it.
    case creating(LocalDate, (LocalDateTime, LocalDateTime)?)

    var id: String {
        switch self {
        case let .editing(id): return "edit:\(id)"
        case let .creating(d, range): return "new:\(d)\(range.map { ":\($0.0)" } ?? "")"
        }
    }
}

/// Making or changing an event.
///
/// One sheet for both, because they are the same set of questions and a separate "new event" screen
/// is how the two drift into offering different fields.
struct EventSheet: View {
    let target: EventSheetTarget
    @ObservedObject var cal: CalendarModel
    let onDone: () -> Void

    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Environment(\.dismiss) private var dismiss

    @State private var title = ""
    @State private var allDay = false
    @State private var start = Date()
    @State private var end = Date().addingTimeInterval(3600)
    @State private var location = ""
    @State private var color: String?
    @State private var reminder: Int?
    @State private var loaded = false
    /// An event with notes on its page is asked about before it goes: they go with it.
    @State private var confirmingDelete = false

    private var editingId: String? { if case let .editing(id) = target { return id }; return nil }
    /// The task this is time for, when it is a sitting. A sitting has no title of its own by design —
    /// it borrows the task's — so the sheet offers no field for one: a blank box above somebody's
    /// task would look like a name waiting to be typed, and typing in it would give a second title
    /// to a thing that already has one.
    private var sittingFor: String? { editingId.flatMap { model.index.nodes[$0]?.event?.forTaskId } }
    private var sitting: Bool { sittingFor != nil }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    if let task = sittingFor {
                        VStack(alignment: .leading, spacing: 3) {
                            Text("TIME FOR").font(Face.mono(12, bold: true)).tracking(1.2).foregroundStyle(y.muted)
                            Text(inlinePlain(model.index.nodes[task]?.title ?? "").isEmpty ? "a task"
                                 : inlinePlain(model.index.nodes[task]?.title ?? ""))
                                .font(Face.display(19, .bold)).foregroundStyle(y.ink)
                        }
                        .padding(.top, 8)
                    } else {
                        field("What") {
                            TextField("New event", text: $title)
                                .font(Face.text(16, .medium)).foregroundStyle(y.ink)
                                .textFieldStyle(.plain)
                        }
                    }

                    field("When") {
                        VStack(alignment: .leading, spacing: 10) {
                            // An all-day sitting is a claim to the whole day rather than time set
                            // aside, and a place is a property of an appointment. Neither is what a
                            // sitting is for.
                            if !sitting {
                                Toggle(isOn: $allDay) {
                                    Text("All day").font(Face.text(14)).foregroundStyle(y.secondary)
                                }
                                .tint(y.accent)
                            }
                            DatePicker("Starts", selection: $start,
                                       displayedComponents: allDay ? [.date] : [.date, .hourAndMinute])
                                .font(Face.text(14))
                            DatePicker("Ends", selection: $end, in: start...,
                                       displayedComponents: allDay ? [.date] : [.date, .hourAndMinute])
                                .font(Face.text(14))
                        }
                        // Moving the start past the end carries the end along, keeping how long it
                        // was: the picker's range only drew the end clamped, and the save wrote a
                        // zero-length event.
                        .onChange(of: start) { old, new in
                            // Strictly past: an event that is a moment (start equal to end) is
                            // loaded as one, and must not grow an hour on opening.
                            guard end < new else { return }
                            let length = end.timeIntervalSince(old)
                            end = new.addingTimeInterval(length > 0 ? length : (allDay ? 0 : 3600))
                        }
                    }

                    if !sitting {
                        field("Where") {
                            TextField("Optional", text: $location)
                                .font(Face.text(14)).foregroundStyle(y.ink).textFieldStyle(.plain)
                        }
                    }

                    field("Colour") {
                        // A closed set, and "none" is a real choice: an uncoloured event wears the
                        // accent, which is what an uncoloured thing looks like everywhere else.
                        YFlow(spacing: 8) {
                            swatchButton(nil)
                            ForEach(LabelPalette.inHueOrder, id: \.name) { s in swatchButton(s.name) }
                        }
                    }

                    field("Remind") {
                        // Five chips are wider than a 375 pt phone, and wider still at a large text
                        // size: the row scrolls rather than squeezing or running off the edge.
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 6) {
                                ForEach([nil, 0, 5, 15, 60] as [Int?], id: \.self) { m in
                                    SelectChip(label: m == nil ? "Never" : m == 0 ? "At time" : "\(m!)m",
                                               selected: reminder == m) { reminder = m }
                                }
                            }
                        }
                    }

                    if let id = editingId {
                        Button(role: .destructive) {
                            // A sitting is only time set aside, and an event with nothing written
                            // under it takes nothing with it: one tap, as on Android. Notes are asked about.
                            if !sitting, model.storeFor(id).readPage(id)?.blocks.isEmpty == false {
                                confirmingDelete = true
                            } else {
                                deleteEvent(id)
                            }
                        } label: {
                            // Removing a sitting gives the time back; it does not touch the task. A
                            // bare "Delete" over somebody's work is a sentence read the wrong way.
                            Text(sitting ? "Remove from calendar" : "Delete").font(Face.text(14, .bold)).foregroundStyle(y.crimson)
                                .frame(maxWidth: .infinity).padding(.vertical, 13)
                                .background(RoundedRectangle(cornerRadius: Layout.buttonRadius).stroke(y.crimson.opacity(0.4), lineWidth: 1))
                        }.buttonStyle(.plain)
                        .alert("Delete this event and its notes?", isPresented: $confirmingDelete) {
                            Button("Delete", role: .destructive) { deleteEvent(id) }
                            Button("Keep it", role: .cancel) {}
                        } message: {
                            Text("What is written on its page will be deleted with it.")
                        }
                    }
                    Spacer().frame(height: 30)
                }
                .padding(Layout.pageMargin)
            }
            .background(y.page.ignoresSafeArea())
            .navigationTitle(editingId == nil ? "New event" : "Event")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }.foregroundStyle(y.secondary)
                }
                ToolbarItem(placement: .confirmationAction) {
                    // Never disabled, as on Android: a sitting has no title to type, and an untitled
                    // appointment is still an appointment.
                    Button("Save") { save() }.font(Face.text(15, .bold)).foregroundStyle(y.accentText)
                }
            }
        }
        .task { load() }
    }

    private func field<C: View>(_ label: String, @ViewBuilder _ content: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 7) {
            SectionLabel(text: label)
            content()
                .padding(.horizontal, 13).padding(.vertical, 11)
                .background(RoundedRectangle(cornerRadius: Layout.cardRadius).fill(y.surface))
                .overlay(RoundedRectangle(cornerRadius: Layout.cardRadius).stroke(y.tileBorder, lineWidth: 1))
        }
    }

    private func swatchButton(_ name: String?) -> some View {
        Button { color = name } label: {
            Circle()
                .fill(name.flatMap { swatchColor($0, dark: y.dark) } ?? y.accent)
                .frame(width: 22, height: 22)
                .overlay(Circle().stroke(color == name ? y.ink : .clear, lineWidth: 2))
        }.buttonStyle(.plain)
        // The ring is the only sign of which is chosen; say it, and say the colour.
        .accessibilityLabel(name ?? "No colour")
        .accessibilityAddTraits(color == name ? [.isSelected] : [])
    }

    /// Closes only once the event is gone; refused, the sheet stays under the reason.
    private func deleteEvent(_ id: String) {
        guard model.write({ try model.writerFor(id).deleteEvent(id) }) else { return }
        onDone(); dismiss()
    }

    private func load() {
        guard !loaded else { return }
        loaded = true
        switch target {
        case let .editing(id):
            guard let e = model.index.nodes[id]?.event else { return }
            title = e.title
            allDay = e.time.allDay
            start = e.time.start.instant()
            // All-day ends are exclusive in the model and inclusive on screen, because the second is
            // what somebody picking "the 11th to the 13th" means.
            end = (e.time.allDay ? e.time.end.adding(days: -1) : e.time.end).instant()
            location = e.location ?? ""
            color = e.color
            reminder = e.reminderMin
        case let .creating(day, range):
            if let (from, to) = range {
                start = from.instant(); end = to.instant()
            } else {
                start = LocalDateTime(date: day, hour: 9).instant()
                end = LocalDateTime(date: day, hour: 10).instant()
            }
        }
    }

    private func save() {
        let t = title.trimmingCharacters(in: .whitespaces)
        let s = LocalDateTime.of(start)
        // Back the other way: inclusive on screen, exclusive in the model.
        let e = allDay ? LocalDateTime(date: LocalDate.of(end)).adding(days: 1)
                       : LocalDateTime.of(end)
        let time = EventTime(start: allDay ? LocalDateTime(date: s.date) : s,
                             end: max(e, allDay ? LocalDateTime(date: s.date).adding(days: 1) : s),
                             allDay: allDay)
        let loc = location.trimmingCharacters(in: .whitespaces)
        var filed = true
        let wrote = model.write {
            if let id = editingId {
                try model.writerFor(id).editEvent(id) { old in
                    var x = old
                    x.title = t
                    // A time left as it was keeps its zone: the sheet reads and writes the phone's
                    // clock, and rebuilding the time dropped a zone the line carried. The repeat
                    // rule lives on the event, not the time, and is kept either way.
                    if old.time.start != time.start || old.time.end != time.end || old.time.allDay != time.allDay {
                        x.time = time
                    }
                    x.location = loc.isEmpty ? nil : loc
                    x.color = color; x.reminderMin = reminder
                    return x
                }
            } else {
                // An event belongs on a page like everything else. Inbox is where a thing with no
                // home goes, which is the same answer capture gives.
                guard let home = model.index.node(systemKey: SystemKey.inbox)?.id
                        ?? model.index.children(of: nil).first(where: { $0.type == NodeType.list })?.id else { filed = false; return }
                _ = try model.writerFor(home).addEvent(to: home, title: t, time: time,
                                              location: loc.isEmpty ? nil : loc,
                                              color: color, reminderMin: reminder)
            }
        }
        // Closed only once it is written. Refused — a read-only workspace, nowhere to put it — the
        // sheet stays, with what was typed still in it, under the reason.
        guard wrote else { return }
        guard filed else { model.refusal = "There is no list to put the event on"; return }
        onDone()
        dismiss()
    }
}
