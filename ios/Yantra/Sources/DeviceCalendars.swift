import Foundation
import EventKit
import YantraCore

/// Somebody else's calendars, read through EventKit — `data/device/DeviceCalendars.kt`.
///
/// **Read-only, and not by omission.** Nothing here writes: a calendar belongs to an account, not to
/// this workspace, and a repository that is promised to be plain files in git has no business
/// reaching into an account it does not own. What Yantra keeps about a meeting is a line of its own
/// that points at one — see `ExternalRef` — and the meeting itself stays the property of the app
/// that made it.
@MainActor
final class DeviceCalendars: ObservableObject {
    static let shared = DeviceCalendars()

    /// Shared, because a second `EKEventStore` is a second permission handshake and a second cache.
    let store = EKEventStore()

    /// The calendars this device can see, for the settings list.
    struct CalendarInfo: Identifiable, Equatable {
        let id: String, title: String, account: String
        let color: Int64?
        /// Whether the owning app itself shows it — the fallback when nobody has chosen here.
        let visibleInOwner: Bool
    }

    @Published private(set) var authorized = false
    /// Bumped whenever EventKit says its database changed — a meeting added or moved in another
    /// app while the calendar is open. Android re-reads on the provider's change notice the same way.
    @Published private(set) var changes = 0
    private var observer: NSObjectProtocol?
    /// Nil until a read has happened, so "no calendars" and "not asked yet" stay different.
    @Published private(set) var available: [CalendarInfo]?

    private init() {
        refreshAuthorization()
        observer = NotificationCenter.default.addObserver(forName: .EKEventStoreChanged, object: store, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.changes += 1 }
        }
    }

    func refreshAuthorization() { authorized = DeviceEvents.authorized }

    /// Asks once. Returns what the person said, and never asks again on its own: a screen that
    /// re-prompts is a screen that trains people to refuse.
    @discardableResult
    func requestAccess() async -> Bool {
        // iOS 17 is the floor (project.yml), so the older `requestAccess(to:)` branch is gone.
        let granted = (try? await store.requestFullAccessToEvents()) ?? false
        refreshAuthorization()
        if granted { loadCalendars() }
        return granted
    }

    func loadCalendars() {
        guard authorized else { available = nil; return }
        available = store.calendars(for: .event).map { c in
            CalendarInfo(id: c.calendarIdentifier, title: c.title, account: c.source?.title ?? "",
                         color: c.cgColor.map(DeviceEvents.argb), visibleInOwner: true)
        }.sorted { ($0.account, $0.title) < ($1.account, $1.title) }
    }

    /// Occurrences overlapping a window. The read itself is in `DeviceEvents`, shared with the
    /// widget, so both processes answer the same question the same way.
    func events(from: Date, to: Date, calendarIds: Set<String>?) -> [DeviceEvent] {
        DeviceEvents.read(from: from, to: to, calendarIds: calendarIds, store: store)
    }

    /// Hands a meeting back to the app that owns it, which is the only thing we do *to* one.
    ///
    /// `occurrence` is the start of the one that was tapped. `event(withIdentifier:)` answers with
    /// the *first* occurrence of a repeating event, so going by its date sent today's weekly
    /// meeting to the week the series began.
    func ownerURL(eventId: String, occurrence: Date? = nil) -> URL? {
        let start: Date
        if let occurrence { start = occurrence }
        else if let e = store.event(withIdentifier: eventId) { start = e.startDate }
        else { return nil }
        // `calshow:` takes seconds since the reference date, which is what opens the day it is on.
        return URL(string: "calshow:\(start.timeIntervalSinceReferenceDate)")
    }

}
