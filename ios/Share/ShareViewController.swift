import SwiftUI
import UIKit
import UniformTypeIdentifiers
import WidgetKit
import YantraCore

/// Yantra as somewhere to share to — `ShareTargetActivity` at 17d0beb. The task is written into the
/// Inbox; the sheet is an acknowledgement with one control (change the list) and dismisses itself
/// 3.2 s after the write has landed.
///
/// One difference from Android, and it is the reason for the phases. Android writes in the app's own
/// scope, which outlives the screen, so it can say "Added" at once. An extension is torn down the
/// moment it completes its request, write or no write: so "Added" is said, and the clock started,
/// only once the task is on disk. A failure is said and the sheet stays until it is closed.
final class ShareViewController: UIViewController {
    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .clear
        let host = UIHostingController(rootView: ShareSheet(context: extensionContext, items: extensionContext?.inputItems as? [NSExtensionItem] ?? []))
        host.view.backgroundColor = .clear
        addChild(host)
        view.addSubview(host.view)
        host.view.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            host.view.leadingAnchor.constraint(equalTo: view.leadingAnchor), host.view.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            host.view.topAnchor.constraint(equalTo: view.topAnchor), host.view.bottomAnchor.constraint(equalTo: view.bottomAnchor),
        ])
        host.didMove(toParent: self)
    }
}

struct ShareSheet: View {
    let context: NSExtensionContext?
    let items: [NSExtensionItem]

    enum Phase: Equatable { case saving, saved, failed(String) }

    @State private var phase: Phase = .saving
    @State private var title = ""
    @State private var listId: String?
    @State private var listName = "Inbox"
    @State private var taskId: String?
    @State private var picking = false
    @State private var moveError: String?
    @State private var lists: [(String, String)] = []
    /// Bumped each time the acknowledgement is shown afresh: after the write, and after a move.
    @State private var settle = 0

    /// Long enough to read where it went, short enough not to be in the way (`SETTLE_MS`).
    private static let settleSeconds = 3.2

    var body: some View {
        let p = SharedPalette()
        VStack {
            Spacer()
            VStack(alignment: .leading, spacing: 10) {
                switch phase {
                case .saving:
                    Text("Adding to Inbox…").font(SharedFace.text(16, bold: true)).foregroundStyle(p.ink)
                    if !title.isEmpty { Text(title).font(SharedFace.text(13)).foregroundStyle(p.secondary).lineLimit(1) }
                case let .failed(why):
                    Text("Not added").font(SharedFace.text(16, bold: true)).foregroundStyle(p.ink)
                    Text(why).font(SharedFace.text(13)).foregroundStyle(p.secondary).fixedSize(horizontal: false, vertical: true)
                    HStack {
                        Spacer()
                        Button("Close") { finish() }.font(SharedFace.text(13, bold: true)).foregroundStyle(p.secondary)
                            .frame(minHeight: 44)
                    }
                case .saved where picking:
                    Text("MOVE TO").font(SharedFace.mono(10.5, bold: true)).kerning(1.4).foregroundStyle(p.dim)
                    // Scrolls, at most 280 pt high, as Android's LazyColumn does: twenty lists on a
                    // small phone would otherwise push the top ones off the screen.
                    ScrollView {
                        VStack(alignment: .leading, spacing: 0) {
                            ForEach(lists, id: \.0) { id, name in
                                Button { move(to: id, name: name) } label: {
                                    HStack {
                                        Text(name.isEmpty ? "Untitled list" : name).font(SharedFace.text(15, bold: true)).foregroundStyle(p.ink)
                                        Spacer()
                                        if id == listId { MarkIcon(mark: .check, size: YantraIcons.medium, color: p.accent) }
                                    }
                                    .frame(minHeight: 48)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .accessibilityAddTraits(id == listId ? [.isSelected] : [])
                            }
                        }
                    }
                    .frame(maxHeight: 280)
                    .fixedSize(horizontal: false, vertical: true)
                    if let moveError { Text(moveError).font(SharedFace.text(13)).foregroundStyle(p.overdue) }
                    HStack {
                        // No system back here, as Android has: this is the way out of the picker.
                        Button("Back") { picking = false; moveError = nil; settle += 1 }
                            .font(SharedFace.text(13, bold: true)).foregroundStyle(p.secondary).frame(minHeight: 44)
                        Spacer()
                    }
                case .saved:
                    Text("Added to \(listName)").font(SharedFace.text(16, bold: true)).foregroundStyle(p.ink)
                    Text(title).font(SharedFace.text(13)).foregroundStyle(p.secondary).lineLimit(1)
                    HStack {
                        Button("Change list") { picking = true }.font(SharedFace.text(13, bold: true))
                            .foregroundStyle(lists.isEmpty ? p.dim : p.accent).disabled(lists.isEmpty).frame(minHeight: 44)
                        Spacer()
                        Button("Done") { finish() }.font(SharedFace.text(13, bold: true)).foregroundStyle(p.secondary).frame(minHeight: 44)
                    }
                }
            }
            .padding(18)
            .background(RoundedRectangle(cornerRadius: 18).fill(p.surface))
            .padding(16)
        }
        .task { await capture() }
        .task(id: settle) {
            guard settle > 0 else { return }
            try? await Task.sleep(for: .seconds(Self.settleSeconds))
            // Opening the picker cancels it: someone reading a list of destinations has not finished.
            // Nor does a sheet leave on a timer under VoiceOver or Switch Control, which cannot
            // reach "Change list" in 3.2 s.
            guard !Task.isCancelled, phase == .saved, !picking,
                  !UIAccessibility.isVoiceOverRunning, !UIAccessibility.isSwitchControlRunning else { return }
            finish()
        }
    }

    // MARK: writing it down

    private func capture() async {
        let got = await gather()
        // Prepared before anything is written, so a picture that will not decode leaves no half task.
        let picture = got.image.flatMap(ImageImport.prepare)
        guard let made = SharedCapture.compose(subject: got.subject, text: got.text, link: got.link, picture: picture != nil) else {
            phase = .failed(got.image != nil ? "That picture could not be read." : "There was nothing here Yantra can keep.")
            return
        }
        title = made.title
        let (store, writer) = AppGroup.openWorkspace()
        let ix = WorkspaceIndex.read(store)
        // Top-level lists, as Android's share sheet offers (`nodes.topLevel()`).
        lists = ix.children(of: nil).filter { $0.type == NodeType.list }.map { ($0.id, inlinePlain($0.title ?? "")) }
        guard let inbox = ix.node(systemKey: SystemKey.inbox) else {
            phase = .failed("This workspace has no Inbox to add to.")
            return
        }
        do {
            let id = try writer.addBlock(to: inbox.id, type: NodeType.task, text: made.title)
            taskId = id
            listId = inbox.id
            if let note = made.note { _ = try writer.addBlock(to: id, type: NodeType.paragraph, text: note) }
            if let picture {
                // `![[image:<id>]]` and `pages/<id>.jpg`, Android's form, as the app writes it.
                let imageId = UUID().uuidString.lowercased()
                try writer.saveImage(imageId, picture)
                _ = try writer.addBlock(to: id, type: NodeType.image, text: imageId)
            }
            WidgetCenter.shared.reloadAllTimelines()
            phase = .saved
            settle += 1
        } catch {
            phase = .failed(taskId == nil ? "Could not add it: \(Self.reason(error))"
                                          : "The task is in the Inbox, but not all of what was shared: \(Self.reason(error))")
        }
    }

    private struct Gathered { var subject: String?; var text: String?; var link: URL?; var image: Data? }

    /// The first of each kind across every attachment, rather than the last one overwriting the rest.
    /// A file's URL is the file: loaded as a picture when it is one, never written down as a path.
    private func gather() async -> Gathered {
        var g = Gathered()
        for item in items {
            if g.subject == nil { g.subject = item.attributedTitle?.string }
            for provider in item.attachments ?? [] {
                if provider.hasItemConformingToTypeIdentifier(UTType.image.identifier) {
                    if g.image == nil { g.image = await Self.imageData(provider) }
                } else if provider.hasItemConformingToTypeIdentifier(UTType.url.identifier) {
                    guard let u = try? await provider.loadItem(forTypeIdentifier: UTType.url.identifier) as? URL else { continue }
                    if u.isFileURL {
                        if g.image == nil, UTType(filenameExtension: u.pathExtension)?.conforms(to: .image) == true {
                            g.image = try? Data(contentsOf: u)
                        }
                    } else if g.link == nil {
                        g.link = u
                    }
                } else if g.text == nil, provider.hasItemConformingToTypeIdentifier(UTType.plainText.identifier) {
                    g.text = try? await provider.loadItem(forTypeIdentifier: UTType.plainText.identifier) as? String
                }
            }
        }
        return g
    }

    private static func imageData(_ provider: NSItemProvider) async -> Data? {
        let item = try? await provider.loadItem(forTypeIdentifier: UTType.image.identifier)
        if let u = item as? URL { return try? Data(contentsOf: u) }
        if let d = item as? Data { return d }
        if let i = item as? UIImage { return i.jpegData(compressionQuality: 1) }
        return nil
    }

    private func move(to id: String, name: String) {
        guard let taskId else { return }
        let (_, writer) = AppGroup.openWorkspace()
        do {
            try writer.moveTask(taskId, toList: id)
        } catch {
            // Stay on the picker and say so: the sheet must not claim a list the task is not in.
            moveError = "Could not move it: \(Self.reason(error))"
            return
        }
        WidgetCenter.shared.reloadAllTimelines()
        listId = id
        listName = name.isEmpty ? "list" : name
        moveError = nil
        picking = false
        settle += 1
    }

    private static func reason(_ error: Error) -> String {
        if let e = error as? WorkspaceWriter.ReadOnly { return "this workspace needs a newer Yantra (format \(e.formatVersion))" }
        return "\(error)"
    }

    private func finish() { context?.completeRequest(returningItems: nil) }
}
