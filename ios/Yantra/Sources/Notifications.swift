import UIKit
import UserNotifications
import WidgetKit
import YantraCore

/// Reminders, deadlines, the morning note and the completion bell — `ReminderManager`,
/// `ReminderReceiver` and `SessionNotification.showCompleted`.
///
/// iOS persists scheduled notifications across reboots, so there is no boot receiver. It runs no
/// code at delivery, so `NotificationPlanner.upcoming` writes every one ahead of time and they are
/// planned again after every change and every sync. The words and the choosing are all there.
@MainActor
final class Notifications: NSObject, UNUserNotificationCenterDelegate {
    static let shared = Notifications()
    nonisolated static let bellCategory = "focus-complete", markDone = "mark-done"
    /// Set by the app once it has a model to write through. A button pressed while the app is closed
    /// can arrive before that.
    var onMarkDone: ((String) -> Void)?
    /// Where a tapped notification leads. Kept rather than opened, so a launch from cold finds it.
    @Published var link: URL?

    func install() {
        let center = UNUserNotificationCenter.current()
        center.delegate = self
        var categories = Set(NotificationPlanner.actionSets.map { actions in
            UNNotificationCategory(identifier: NotificationPlanner.categoryId(actions),
                                   actions: actions.map(Self.button), intentIdentifiers: [])
        })
        let done = UNNotificationAction(identifier: Self.markDone, title: "Done", options: [])
        categories.insert(UNNotificationCategory(identifier: Self.bellCategory, actions: [done], intentIdentifiers: []))
        center.setNotificationCategories(categories)
    }

    private static func button(_ action: NoticeAction) -> UNNotificationAction {
        // Starting and opening need the app on screen; finishing and snoozing do not.
        let opens = action == .startFocus || action == .open
        return UNNotificationAction(identifier: action.rawValue, title: action.label, options: opens ? [.foreground] : [])
    }

    /// Asked at the moment it is honest to ask: a session started, a reminder or a switch turned on.
    func requestPermission() async -> Bool {
        (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])) ?? false
    }

    // MARK: what the person asked to be told about

    private static let summaryKey = "notify_summary", summaryAtKey = "notify_summary_at"
    private static let startingKey = "notify_starting", deadlinesKey = "notify_deadlines"

    static var settings: NotifySettings {
        get {
            let d = AppGroup.defaults
            return NotifySettings.stored(summary: d.object(forKey: summaryKey) as? Bool,
                                         summaryAt: d.object(forKey: summaryAtKey) as? Int,
                                         startingNow: d.object(forKey: startingKey) as? Bool,
                                         deadlines: d.object(forKey: deadlinesKey) as? Bool)
        }
        set {
            let d = AppGroup.defaults
            d.set(newValue.summary, forKey: summaryKey)
            d.set(newValue.summaryAt, forKey: summaryAtKey)
            d.set(newValue.startingNow, forKey: startingKey)
            d.set(newValue.deadlines, forKey: deadlinesKey)
        }
    }

    // MARK: planning

    /// The last plan under way. Each waits for the one before, so an older one cannot finish last.
    private var planning: Task<Void, Never>?
    /// The reminders the last plan held; nil until this run has planned once.
    private var plannedReminders: Set<String>?

    func syncReminders(_ index: WorkspaceIndex) {
        let before = planning
        planning = Task {
            await before?.value
            await plan(index)
        }
    }

    /// The same, waited for — for the moments the process may be suspended straight after.
    func replan(_ index: WorkspaceIndex) async {
        syncReminders(index)
        await planning?.value
    }

    private func plan(_ index: WorkspaceIndex) async {
        let center = UNUserNotificationCenter.current()
        let settings = Self.settings
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let notices = NotificationPlanner.upcoming(index, settings: settings, now: now)
        let requests = notices.map(Self.request)
        let wanted = Set(requests.map(\.identifier))

        // A reminder just turned on, from any screen (the event sheet, a captured "at 6pm", the due
        // sheet): the moment it is honest to ask, as Android's due sheet does. Only while the app is
        // in front, and only if never asked — a background sync bringing one in asks nobody.
        let reminders = NotificationPlanner.reminderKeys(notices)
        let added = NotificationPlanner.reminderAdded(before: plannedReminders, after: reminders)
        plannedReminders = reminders
        if added, UIApplication.shared.applicationState == .active,
           await center.notificationSettings().authorizationStatus == .notDetermined {
            _ = await requestPermission()
        }

        var gone: [String] = []
        for pending in await center.pendingNotificationRequests() {
            let id = pending.identifier
            // `reminder:` is what the first build named them.
            if id.hasPrefix("reminder:") || (NotificationPlanner.isPlanned(id) && !wanted.contains(id)) {
                gone.append(id)
            } else if NotificationPlanner.isSnooze(id) {
                let info = pending.content.userInfo
                let still = NotificationPlanner.reminderWanted(index, settings: settings, nodeId: info["nodeId"] as? String ?? "",
                                                               offsetMin: Self.number(info["offsetMin"]).map { Int($0) } ?? 0,
                                                               expectedAt: Self.number(info["at"]) ?? 0)
                if !still { gone.append(id) }
            }
        }
        center.removePendingNotificationRequests(withIdentifiers: gone)
        // Permission can be taken away between planning and here. A refusal is only missed unless it is
        // written down, as Android's receiver does; the code and a count, never the words.
        var refused = 0, code = 0
        for request in requests {
            do { try await center.add(request) } catch { refused += 1; code = (error as NSError).code }
        }
        if refused > 0 { Diagnostics.log("reminder.refused", ["count": refused, "code": code]) }

        let shown = await center.deliveredNotifications().map { n in
            let info = n.request.content.userInfo
            let node = info["nodeId"] as? String ?? ""
            return NotificationPlanner.Delivered(id: n.request.identifier, nodeId: node, tag: info["tag"] as? String ?? node)
        }
        center.removeDeliveredNotifications(withIdentifiers: NotificationPlanner.stale(shown, index, settings: settings, now: now))
    }

    private static func number(_ value: Any?) -> Int64? { (value as? NSNumber)?.int64Value }

    private static func request(_ n: Notice) -> UNNotificationRequest {
        let content = UNMutableNotificationContent()
        content.title = n.title
        content.body = n.body
        content.sound = .default
        content.threadIdentifier = n.tag
        if !n.actions.isEmpty { content.categoryIdentifier = NotificationPlanner.categoryId(n.actions) }
        var info: [String: Any] = ["nodeId": n.nodeId, "offsetMin": n.offsetMin, "at": NSNumber(value: n.at), "tag": n.tag]
        if let opens = n.opens { info["opens"] = opens }
        if let focus = n.focus { info["focus"] = focus }
        content.userInfo = info
        let fire = Date(timeIntervalSince1970: Double(n.at) / 1000)
        // A time on the local clock, unless the notice is pinned to its instant: a meeting at 15:00
        // in Dublin rings at 15:00 Dublin time after a flight to New York, not at 15:00 there. An
        // all-day one and the morning note follow the clock, as Android's re-arm on a zone change
        // makes them.
        var fields: Set<Calendar.Component> = [.year, .month, .day, .hour, .minute, .second]
        if n.pinned { fields.insert(.timeZone) }
        let parts = Calendar.current.dateComponents(fields, from: fire)
        return UNNotificationRequest(identifier: NotificationPlanner.requestId(n), content: content,
                                     trigger: UNCalendarNotificationTrigger(dateMatching: parts, repeats: false))
    }

    /// The bell, scheduled for the moment a committed session's promise comes due. Cancelled on pause
    /// or stop, rescheduled on resume. Rings whether or not the app is alive.
    func scheduleBell(for s: LiveSession?) {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: ["focus-bell"])
        guard let s, !s.isOpen, !s.isPaused, let end = s.endDate(), end > Date() else { return }
        let content = UNMutableNotificationContent()
        content.title = s.title.isEmpty ? "Untitled" : s.title
        content.subtitle = "Focus"
        content.body = "Focus complete · \(sessionClock(s.plannedSecs))"
        content.categoryIdentifier = Self.bellCategory
        content.userInfo = ["nodeId": s.nodeId]
        content.sound = .default
        content.interruptionLevel = .timeSensitive
        center.add(UNNotificationRequest(identifier: "focus-bell", content: content, trigger: UNTimeIntervalNotificationTrigger(timeInterval: max(1, end.timeIntervalSinceNow), repeats: false)))
    }

    // MARK: what comes back

    // Foreground delivery still shows the banner, and stays in Notification Centre afterwards, as
    // one that arrives with the app closed does.
    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                            withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.banner, .list, .sound])
    }

    // The completion-handler form, so the system's handler is called on the main thread: the `async`
    // form can finish off it, and UIKit traps there.
    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                            withCompletionHandler completionHandler: @escaping () -> Void) {
        let action = response.actionIdentifier, request = response.notification.request
        Task { @MainActor in
            await self.handle(action, request)
            completionHandler()
        }
    }

    private func handle(_ action: String, _ request: UNNotificationRequest) async {
        let info = request.content.userInfo
        let nodeId = info["nodeId"] as? String
        if request.content.categoryIdentifier == Self.bellCategory {
            if action == Self.markDone {
                SessionCommands.done()
                WidgetCenter.shared.reloadAllTimelines()
            } else if let url = YantraLink.open(nodeId) {
                link = url
            }
            return
        }
        switch action {
        case NoticeAction.done.rawValue:
            if let tag = info["tag"] as? String { await finish(tag) }
        case NoticeAction.snooze.rawValue:
            // The same words again, still carrying the instant they were first for, so a task that
            // moves or is finished in the meantime takes the snooze with it.
            let id = NotificationPlanner.snoozeId(nodeId: nodeId ?? "", offsetMin: Self.number(info["offsetMin"]).map { Int($0) } ?? 0)
            let trigger = UNTimeIntervalNotificationTrigger(timeInterval: Double(NotificationPlanner.snoozeMin * 60), repeats: false)
            try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: id, content: request.content, trigger: trigger))
        case NoticeAction.startFocus.rawValue:
            // Opens the focus screen on the task; the clock is started there, as on Android.
            if let focus = info["focus"] as? String { link = URL(string: "yantra://focus/\(focus)") }
        default:
            // A tap, or "Open". The morning note has nothing to open and goes Home.
            link = YantraLink.open(info["opens"] as? String) ?? URL(string: "yantra://home")
        }
    }

    /// "Done": the task, and every notification it has on screen.
    private func finish(_ taskId: String) async {
        // An old notification for a task finished since only goes away: the day it was done stays.
        let open = NotificationPlanner.doneApplies(AppGroup.readIndex(), tag: taskId)
        if !open {
            // Nothing to write.
        } else if let onMarkDone {
            onMarkDone(taskId)
        } else {
            try? AppGroup.owning(taskId).1.setDone(taskId, true)
        }
        WidgetCenter.shared.reloadAllTimelines()
        // A write that did not land (a read-only workspace, a failed save) leaves the notification
        // up: taking it down would lose the reminder while the task stays open.
        if open, NotificationPlanner.doneApplies(AppGroup.readIndex(), tag: taskId) {
            await replan(AppGroup.readIndex())
            return
        }
        let center = UNUserNotificationCenter.current()
        let mine = await center.deliveredNotifications().filter { $0.request.content.userInfo["tag"] as? String == taskId }
        center.removeDeliveredNotifications(withIdentifiers: mine.map(\.request.identifier))
        // The app may be suspended again before its own follow-up runs.
        await replan(AppGroup.readIndex())
    }
}
