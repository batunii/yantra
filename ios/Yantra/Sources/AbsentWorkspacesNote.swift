import SwiftUI
import YantraCore

/// What a view says above its tasks when its rule names a workspace this phone does not have:
/// `AbsentWorkspaces` in `SmartListScreen.kt`. A sentence on the page, and nothing when there is none.
struct AbsentWorkspacesNote: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    let viewId: String

    var body: some View {
        if let words = model.index.absence(ofView: viewId) {
            Text(words)
                .font(Face.text(13)).lineSpacing(3)
                .foregroundStyle(y.secondary)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.bottom, 12)
                .accessibilityIdentifier("smart.absent")
        }
    }
}
