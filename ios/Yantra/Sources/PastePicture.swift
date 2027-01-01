import SwiftUI
import UIKit
import UniformTypeIdentifiers
import YantraCore

/// Watches the clipboard for a picture worth offering to paste. The rule, and what iOS can and cannot
/// say about a copy, is `CopiedPicture`.
///
/// Only `changeCount` and `hasImages` are read. Neither shows the clipboard's contents, and neither
/// brings up "Allow Paste" or the pasted-from banner; reading a picture would do both.
@MainActor
final class CopiedPictureWatch: ObservableObject {
    static let shared = CopiedPictureWatch()

    @Published private(set) var offers = false
    private var started = false
    private var expiry: Task<Void, Never>?

    private static let key = "clipboard_picture_seen"
    /// Kept across launches, or the same picture would be offered afresh by each one.
    private var seen: CopiedPicture {
        get {
            AppGroup.defaults.data(forKey: Self.key)
                .flatMap { try? JSONDecoder().decode(CopiedPicture.self, from: $0) } ?? CopiedPicture()
        }
        set { AppGroup.defaults.set(try? JSONEncoder().encode(newValue), forKey: Self.key) }
    }

    func start() {
        guard !started else { return }
        started = true
        // A picture is usually copied in another app, while this one could not be told.
        for name in [UIApplication.didBecomeActiveNotification, UIPasteboard.changedNotification] {
            NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main) { _ in
                MainActor.assumeIsolated { CopiedPictureWatch.shared.look() }
            }
        }
    }

    /// Also asked when a page opens: beside another app in Split View this one stays active, and is
    /// not told of a copy made there.
    func look() {
        guard UIApplication.shared.applicationState == .active else { return }
        let board = UIPasteboard.general
        var now = seen
        // Told every time, not only when the number is new: after a restart it may be an old one.
        now.looked(count: board.changeCount, hasPicture: board.hasImages, at: Date(),
                   uptime: ProcessInfo.processInfo.systemUptime)
        seen = now
        expiry?.cancel()
        let left = now.timeLeft(at: Date())
        if offers != (left != nil) { offers = left != nil }
        guard let left else { return }
        // Then the key goes away by itself.
        expiry = Task { [weak self] in
            try? await Task.sleep(for: .seconds(left))
            if !Task.isCancelled { self?.offers = false }
        }
    }
}

/// The type bar's key for the picture on the clipboard, there only while it is fresh.
///
/// The system's own Paste button, not one of Yantra's chips: tapping it *is* the permission, so iOS
/// asks nothing, where a chip that read the clipboard would bring up "Allow Paste" every time. It
/// costs Android's words: the system writes "Paste", and an app may not.
struct PastePictureKey: View {
    @ObservedObject private var watch = CopiedPictureWatch.shared
    @Environment(\.y) private var y
    /// The picture's bytes, or nil for one that would not open.
    let onPaste: (Data?) -> Void

    var body: some View {
        if watch.offers {
            PasteButton(supportedContentTypes: [.image]) { providers in
                let provider = providers.first
                Task { @MainActor in
                    var bytes: Data?
                    if let provider { bytes = await Self.picture(provider) }
                    onPaste(bytes)
                }
            }
            .labelStyle(.titleAndIcon)
            .buttonBorderShape(.roundedRectangle(radius: Layout.chipRadius))
            .tint(y.accent)
            .accessibilityIdentifier("page.pastePicture")
            Rectangle().fill(y.hairline).frame(width: 1, height: 22)
        }
    }

    /// The picture as it was copied, whatever kind it is; `ImageImport.prepare` reads them all.
    private static func picture(_ provider: NSItemProvider) async -> Data? {
        let type = provider.registeredTypeIdentifiers.first { UTType($0)?.conforms(to: .image) == true }
        guard let type else { return nil }
        return await withCheckedContinuation { done in
            _ = provider.loadDataRepresentation(forTypeIdentifier: type) { data, _ in done.resume(returning: data) }
        }
    }
}
