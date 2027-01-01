import SwiftUI
import UIKit
import UserNotifications
import YantraCore

struct SettingsView: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var theme: ThemeController
    @Environment(\.y) private var y
    @Binding var path: NavigationPath
    @State private var archiveNote: String?
    /// Read on appear and after the actions that change them, not on every redraw: the archive
    /// count opens every archive file of every workspace, and the log summary reads the log.
    /// `SyncSettings.login` is a static nothing publishes, so returning from sign-in re-reads it.
    @State private var archivedCount = 0
    @State private var logSummary: (lines: Int, bytes: Int) = (0, 0)
    @State private var login: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack { NavCircle(mark: .back) { if !path.isEmpty { path.removeLast() } }; Spacer() }
                Text("Settings").font(Face.display(32)).tracking(-0.6).foregroundStyle(y.ink).padding(.top, 18).padding(.bottom, 26)

                SectionLabel(text: "Theme").padding(.bottom, 10)
                HStack(spacing: 8) { ForEach(ThemeMode.allCases, id: \.self) { m in SelectChip(label: m.rawValue, selected: theme.mode == m, stretch: true) { theme.modeRaw = m.rawValue } } }

                // One order for every view that lists tasks — a list, a smart list, Today, the week, the
                // calendar's day and the widgets (TaskOrder). Started tasks lead whatever is chosen.
                SectionLabel(text: "Order tasks by").padding(.top, 28)
                Text(model.taskOrder.detail).font(Face.text(12.5)).foregroundStyle(y.muted).padding(.top, 2).padding(.bottom, 12)
                    .accessibilityIdentifier("settings.order.detail")
                HStack(spacing: 8) {
                    orderChip("Priority", .priorityThenDate)
                    orderChip("Date", .dateThenPriority)
                    orderChip("As written", .asWritten)
                }

                SectionLabel(text: "GitHub").padding(.top, 28).padding(.bottom, 10)
                Button { path.append(Route.github) } label: {
                    row(title: login ?? "Not signed in",
                        subtitle: login != nil ? "Signed in — tap to manage" : "Sync across devices, and share a list with other people", chevron: true)
                }.buttonStyle(.plain)

                SectionLabel(text: "Workspaces").padding(.top, 28)
                Text("Each one is a repository. Today spans all of them.").font(Face.text(12.5)).foregroundStyle(y.muted).padding(.top, 2).padding(.bottom, 10)
                ForEach(model.allStores, id: \.id) { store in
                    let linked = SyncSettings.repo(for: store.id)
                    let dot = LabelPalette.swatchColor(model.workspaceColorName(store.id), dark: y.dark) ?? y.dim
                    if store.id.isEmpty {
                        row(dot: dot, title: store.readManifest()?.name ?? "Workspace",
                            subtitle: store.isReadOnly ? "Read-only here — update Yantra to edit" : (linked?.slug ?? "On this device only"),
                            chevron: false)
                    } else {
                        // Tappable, because a linked workspace has something to say: where it
                        // points, when it last synced, and the one button that removes it.
                        Button { path.append(Route.workspace(store.id)) } label: {
                            row(dot: dot, title: model.registry.entry(store.id)?.name ?? store.readManifest()?.name ?? "Workspace",
                                subtitle: store.isReadOnly ? "Read-only here — update Yantra to edit" : (linked?.slug ?? "Not connected"),
                                chevron: true)
                        }.buttonStyle(.plain)
                    }
                }
                Button { path.append(Route.addWorkspace) } label: {
                    row(title: "Add a workspace", subtitle: "Join a repository, or start a shared one", chevron: true)
                }.buttonStyle(.plain)

                SectionLabel(text: "Sync").padding(.top, 28)
                Text(SyncSettings.lastStatus ?? "Every change is saved to a file and committed on its own").font(Face.text(12.5)).foregroundStyle(y.muted).padding(.top, 2).padding(.bottom, 10)
                YantraButton(label: model.syncing ? "Syncing…" : "Sync now", tone: .quiet,
                             enabled: model.allStores.contains { SyncSettings.repo(for: $0.id) != nil } && !model.syncing) { model.syncInBackground("asked to sync") }

                SectionLabel(text: "Archive").padding(.top, 28)
                Text("Finished tasks leave your lists after a while. They stay in the repository and can be brought back — this is about keeping lists short, not deleting anything.")
                    .font(Face.text(12.5)).foregroundStyle(y.muted).padding(.top, 2).padding(.bottom, 10)
                let days = model.store.readManifest()?.archiveAfterDays ?? 0
                HStack(spacing: 8) {
                    ForEach([(0, "Never"), (30, "30 days"), (90, "90 days"), (365, "A year")], id: \.0) { d, label in
                        SelectChip(label: label, selected: days == d, stretch: true) { model.setArchiveAfterDays(d) }
                    }
                }
                if days > 0 {
                    YantraButton(label: archiveNote ?? "Archive finished tasks now", tone: .quiet) {
                        let n = model.sweepArchive(); archiveNote = n == 0 ? "Nothing was old enough yet" : "\(n) moved out of your lists"
                        readCounts()
                    }.padding(.top, 8)
                }
                if archivedCount > 0 {
                    Button { path.append(Route.archive) } label: { row(title: "\(archivedCount) archived", subtitle: "See what left, and put any of it back", chevron: true) }.buttonStyle(.plain).padding(.top, 8)
                }

                // While the app is being lived with rather than tested: a week of use leaves a
                // record here, and this is how it gets off the phone. See `Diagnostics`.
                SectionLabel(text: "Diagnostics").padding(.top, 28)
                let log = logSummary
                Text("What the app has done — syncs, sign-ins, writes it refused. No task words are in it, only shapes: ids, counts and what GitHub said.")
                    .font(Face.text(12.5)).foregroundStyle(y.muted).padding(.top, 2).padding(.bottom, 10)
                if log.lines > 0 {
                    ShareLink(item: Diagnostics.file) {
                        row(title: "\(log.lines) entries · \(log.bytes / 1024) KB",
                            subtitle: "Send the log", chevron: true)
                    }.buttonStyle(.plain)
                    YantraButton(label: "Clear the log", tone: .quiet) { Diagnostics.clear(); readCounts() }
                } else {
                    row(title: "Nothing recorded yet", subtitle: "It fills as the app is used", chevron: false)
                }

                NotificationSetting()

                CalendarSetting()

                SectionLabel(text: "Privacy").padding(.top, 28)
                Text("Yantra collects nothing. There is no server, no analytics and no account with us — your files are yours, and sync pushes them to a repository you own.")
                    .font(Face.text(12.5)).foregroundStyle(y.muted).padding(.top, 2).padding(.bottom, 10)
                // Reachable from inside the app, not only from the store listing: 5.1.1 asks for
                // both, and the listing is the one place somebody who already installed it will
                // never look.
                Link(destination: URL(string: AppLinks.privacyPolicy)!) {
                    row(title: "Privacy policy", subtitle: "What is stored, and where it goes", chevron: true)
                }.buttonStyle(.plain)
                // The build this phone is running, which is the first thing a bug report needs.
                row(title: "Version", subtitle: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "?", chevron: false)
                    .accessibilityElement(children: .combine)
                    .accessibilityIdentifier("settings.version")

                SectionLabel(text: "Accent").padding(.top, 28)
                Text("The ink that means your effort").font(Face.text(12.5)).foregroundStyle(y.muted).padding(.top, 2).padding(.bottom, 12)
                HStack(spacing: 14) {
                    ForEach(Accent.allCases, id: \.self) { a in
                        Button {
                            let was = theme.accent
                            theme.accentRaw = a.rawValue
                            // The launcher icon follows the accent, as Android's activity-alias trick
                            // does. Only when it changes, and only where alternate icons exist: the
                            // system says so with an alert each time, even for the icon already set.
                            let icon = a == .coral ? nil : "AppIcon-\(a.rawValue)"
                            if was != a, UIApplication.shared.supportsAlternateIcons,
                               UIApplication.shared.alternateIconName != icon {
                                UIApplication.shared.setAlternateIconName(icon) { error in
                                    if let error { Diagnostics.log("settings.iconRefused", ["error": "\(error)"]) }
                                }
                            }
                        } label: {
                            Circle().fill(a.ink(dark: y.dark)).frame(width: 44, height: 44)
                                .overlay(Circle().stroke(theme.accent == a ? y.ink : .clear, lineWidth: 2).padding(-4))
                        }
                        .buttonStyle(.plain)
                        // A colour alone says nothing to VoiceOver, and the ring alone is the selection.
                        .accessibilityLabel(a.rawValue)
                        .accessibilityAddTraits(theme.accent == a ? .isSelected : [])
                    }
                }

                SectionLabel(text: "Ink").padding(.top, 28)
                Text("Each colour means one thing, so a glance is enough").font(Face.text(12.5)).foregroundStyle(y.muted).padding(.top, 2).padding(.bottom, 10)
                legend("Structure", "frames, tracks, text", y.secondary)
                legend("Your effort", "focus sessions, what you finished", y.accent)
                legend("High priority", "the world asking", y.crimson)
                legend("Medium priority", "the world, quieter", y.amber)

                SectionLabel(text: "The task glyph").padding(.top, 28)
                Text("Tap to complete · swipe a task right to mark what you are on").font(Face.text(12.5)).foregroundStyle(y.muted).padding(.top, 2).padding(.bottom, 12)
                HStack(spacing: 28) {
                    GlyphSample(label: "Open", initial: .open); GlyphSample(label: "On it", initial: .inProgress); GlyphSample(label: "Done", initial: .done)
                }

                Spacer().frame(height: 40)
            }
            .padding(.horizontal, Layout.pageMargin).padding(.top, 8).readableColumn()
        }
        .background(y.page.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        // Again on every return: from sign-in (the login), the archive (what was put back), and a
        // sync that brought archive files with it.
        .onAppear(perform: readCounts)
    }

    private func readCounts() {
        archivedCount = model.allStores.reduce(0) { total, store in
            total + store.archivedPageIds().reduce(0) { n, page in n + store.readArchivedLines(page).count }
        }
        let summary = Diagnostics.summary()
        logSummary = (summary.lines, summary.bytes)
        login = SyncSettings.login
    }

    private func orderChip(_ label: String, _ order: TaskOrder) -> some View {
        SelectChip(label: label, selected: model.taskOrder == order, stretch: true) { model.taskOrder = order }
            .accessibilityIdentifier("settings.order.\(order.rawValue)")
    }

    private func row(dot: Color? = nil, title: String, subtitle: String, chevron: Bool) -> some View {
        HStack {
            if let dot { Circle().fill(dot).frame(width: 10, height: 10).padding(.trailing, 2) }
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(Face.text(15.5, .semibold)).foregroundStyle(y.ink)
                Text(subtitle).font(Face.text(12.5)).foregroundStyle(y.muted)
            }
            Spacer()
            if chevron { YantraIcon(mark: .forward, size: YantraIcons.small, tint: y.dim) }
        }
        .padding(16).background(RoundedRectangle(cornerRadius: Layout.cardRadius).fill(y.cardBg)).padding(.bottom, 8)
    }

    private func legend(_ name: String, _ meaning: String, _ color: Color) -> some View {
        HStack(spacing: 12) {
            Circle().fill(color).frame(width: 12, height: 12)
            Text(name).font(Face.text(14, .semibold)).foregroundStyle(y.ink)
            Text(meaning).font(Face.text(12.5)).foregroundStyle(y.muted)
            Spacer()
        }.padding(.vertical, 6)
    }
}

struct GlyphSample: View {
    let label: String
    @State var initial: TaskGlyphState
    @Environment(\.y) private var y
    var body: some View {
        VStack(spacing: 8) {
            YantraCheckbox(state: initial, size: 26) { initial = initial == .done ? .open : .done }
            Text(label).font(Face.text(12)).foregroundStyle(y.muted)
        }
    }
}

/// Whether to draw the phone's own calendars, and which of them.
///
/// Off until somebody turns it on. Reading a person's meetings is not something to start doing
/// because an app was updated, and the permission prompt is asked for by this switch rather than
/// thrown at the first launch of a screen.
struct CalendarSetting: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    // Observed, not owned: it is the app's one instance, made long before this view.
    @ObservedObject private var calendars = DeviceCalendars.shared
    @Environment(\.scenePhase) private var phase
    @State private var on = CalendarChoice.enabled
    @State private var denied = false
    /// The stored choice, held here so a tick redraws. `CalendarChoice.chosen` is a static backed
    /// by defaults, which nothing publishes: writing it alone left the tick where it was, and a
    /// second tap silently put the calendar back.
    @State private var chosen: Set<String>? = CalendarChoice.chosen

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            SectionLabel(text: "Your calendars").padding(.top, 28)
            // Says what opening one does, as well as what is never done: a meeting's page is a copy
            // of its title, time and place in your Inbox, and the Inbox syncs (M-16).
            Text("Meetings from this device, drawn beside your tasks. Nothing is added to or changed in your calendars. Opening a meeting makes a page for it in your Inbox — its title, time and place — which syncs like any other page, after asking you first.")
                .font(Face.text(12.5)).foregroundStyle(y.muted).padding(.top, 2).padding(.bottom, 10)

            Toggle(isOn: Binding(get: { on }, set: { want in
                if want {
                    Task {
                        let ok = await calendars.requestAccess()
                        // A refusal is a refusal: the switch goes back rather than sitting on while
                        // nothing is drawn, which would read as the feature being broken.
                        on = ok; CalendarChoice.enabled = ok; denied = !ok
                    }
                } else {
                    on = false; CalendarChoice.enabled = false; denied = false
                }
            })) {
                Text("Show my calendars").font(Face.text(14.5)).foregroundStyle(y.ink)
            }
            .tint(y.accent)

            if denied {
                Text("Yantra was not given access. You can turn it on in Settings › Privacy & Security › Calendars.")
                    .font(Face.text(12)).foregroundStyle(y.warning).padding(.top, 8)
                YantraButton(label: "Open Settings", tone: .quiet) {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }.padding(.top, 8)
            }

            if on, let available = calendars.available, !available.isEmpty {
                Text("Which ones").font(Face.text(12.5, .bold)).foregroundStyle(y.secondary).padding(.top, 14).padding(.bottom, 6)
                // No stored choice is not the same as choosing none: until somebody ticks something,
                // everything the owning app shows is what "my calendar" means.
                ForEach(available) { c in
                    let picked = chosen?.contains(c.id) ?? true
                    Button {
                        var next = chosen ?? Set(available.map(\.id))
                        if picked { next.remove(c.id) } else { next.insert(c.id) }
                        CalendarChoice.chosen = next
                        chosen = next
                    } label: {
                        HStack(spacing: 10) {
                            Circle().fill(deviceColor(c.color, y: y)).frame(width: 10, height: 10)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(c.title).font(Face.text(14)).foregroundStyle(y.ink)
                                if !c.account.isEmpty {
                                    Text(c.account).font(Face.text(11.5)).foregroundStyle(y.dim)
                                }
                            }
                            Spacer()
                            YantraIcon(mark: picked ? .check : .ring, size: YantraIcons.medium,
                                       tint: picked ? y.accent : y.dim)
                        }
                        .padding(.vertical, 9)
                        // The whole row: a plain button takes taps only on what is drawn, and the
                        // middle of the row is a Spacer, so a tap there did nothing (seen on the
                        // simulator; a finger aims at the middle as often as at the tick).
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityElement(children: .combine)
                    .accessibilityAddTraits(picked ? .isSelected : [])
                    .accessibilityIdentifier("settings.calendar.\(c.id)")
                }
            }
        }
        // Again on resume: coming back from the Settings app is how access is given or taken.
        .task(id: phase) {
            calendars.refreshAuthorization()
            chosen = CalendarChoice.chosen
            if CalendarChoice.enabled { calendars.loadCalendars() }
            // A permission revoked in Settings has to be noticed here, or the switch would claim
            // something the app can no longer do.
            if CalendarChoice.enabled, !calendars.authorized { on = false; CalendarChoice.enabled = false }
            if calendars.authorized { denied = false }
        }
    }
}

/// What the person is told about — `NotificationSettings.kt`, in its words.
struct NotificationSetting: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Environment(\.scenePhase) private var phase
    @State private var settings = Notifications.settings
    @State private var status: UNAuthorizationStatus?

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            SectionLabel(text: "Notifications").padding(.top, 28).padding(.bottom, 10)
            if status == .denied || status == .notDetermined { banner }
            toggle("Planned for today", "A quiet note each morning: what is on today, and what is due", \.summary)
            if settings.summary {
                DatePicker("Morning note at", selection: summaryTime, displayedComponents: .hourAndMinute)
                    .font(Face.text(14.5)).foregroundStyle(y.ink).tint(y.accent).padding(.vertical, 6)
            }
            toggle("Starting now", "When a sitting, a timed task or an event begins — with Start focus and Snooze", \.startingNow)
            toggle("Deadlines", "The day before, and the morning of, at the morning note's time", \.deadlines)
        }
        .task(id: phase) { await readStatus() }
    }

    private var banner: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("YANTRA is not allowed to notify, so none of these will arrive.")
                .font(Face.text(12.5)).foregroundStyle(y.warning)
            YantraButton(label: status == .denied ? "Open notification settings" : "Allow notifications", tone: .quiet) {
                if status == .denied, let url = URL(string: UIApplication.openSettingsURLString) {
                    UIApplication.shared.open(url)
                } else {
                    ask()
                }
            }
        }
        .padding(.bottom, 10)
    }

    private func toggle(_ title: String, _ note: String, _ key: WritableKeyPath<NotifySettings, Bool>) -> some View {
        Toggle(isOn: Binding(get: { settings[keyPath: key] }, set: { on in
            settings[keyPath: key] = on
            keep()
            if on { ask() }
        })) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(Face.text(14.5)).foregroundStyle(y.ink)
                Text(note).font(Face.text(12)).foregroundStyle(y.muted)
            }
        }
        .tint(y.accent)
        .padding(.vertical, 6)
    }

    private var summaryTime: Binding<Date> {
        Binding(get: {
            Calendar.current.date(bySettingHour: settings.summaryAt / 60, minute: settings.summaryAt % 60, second: 0, of: Date()) ?? Date()
        }, set: { date in
            let parts = Calendar.current.dateComponents([.hour, .minute], from: date)
            settings.summaryAt = (parts.hour ?? 0) * 60 + (parts.minute ?? 0)
            keep()
        })
    }

    private func keep() {
        Notifications.settings = settings
        Notifications.shared.syncReminders(model.index)
    }

    private func ask() {
        Task {
            _ = await Notifications.shared.requestPermission()
            await readStatus()
            Notifications.shared.syncReminders(model.index)
        }
    }

    private func readStatus() async {
        status = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
    }
}

/// The addresses the app points at. One place, so the store listing and the app cannot drift.
enum AppLinks {
    /// Must stay reachable: App Store Connect requires the same URL, and a policy that 404s is a
    /// rejection under 5.1.1 whatever the app does.
    static let privacyPolicy = "https://github.com/batunii/YANTRA/blob/main/docs/PRIVACY.md"
}
