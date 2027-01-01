import SwiftUI
import YantraCore

/// The app's icon and the accent: `AppearanceSection`, its words and its order.
///
/// Android's third part, the icon drawn on two stand-in wallpapers, is not here.
struct AppearanceSettings: View {
    @EnvironmentObject var theme: ThemeController
    @Environment(\.y) private var y

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            SectionLabel(text: "App icon").padding(.top, 28).padding(.bottom, 10)
            HStack(spacing: 12) {
                ForEach(IconStyle.allCases, id: \.self) { style in iconChoice(style) }
            }
            Text("The icon doesn't change with the theme. Pick the one you want on your home screen.")
                .font(Face.text(12.5)).foregroundStyle(y.muted)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 10)

            SectionLabel(text: "Colour").padding(.top, 28).padding(.bottom, 10)
            HStack(spacing: 8) {
                ForEach(Accent.allCases, id: \.self) { accent in colourChoice(accent) }
            }
        }
    }

    private func iconChoice(_ style: IconStyle) -> some View {
        let on: Bool = theme.iconStyle == style
        let shape = RoundedRectangle(cornerRadius: Layout.cardRadius)
        return Button { theme.iconRaw = style.rawValue; AppIconChoice.wear(theme) } label: {
            VStack(spacing: 0) {
                AppIconMark(accent: theme.accent, style: style, side: 60).padding(.bottom, 10)
                Text(style.label).font(Face.text(15, .bold)).foregroundStyle(y.ink)
                Text(style.summary).font(Face.text(12.5)).foregroundStyle(y.muted)
            }
            .padding(.top, 16).padding(.bottom, 14)
            .frame(maxWidth: .infinity)
            .background(shape.fill(y.cardBg))
            .overlay(shape.strokeBorder(on ? y.accent : Color.clear, lineWidth: 2))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("settings.icon.\(style.label)")
        .accessibilityAddTraits(on ? [.isSelected] : [])
    }

    private func colourChoice(_ accent: Accent) -> some View {
        let on: Bool = theme.accent == accent
        return Button { theme.accentRaw = accent.rawValue; AppIconChoice.wear(theme) } label: {
            VStack(spacing: 8) {
                // The ring stands off the disc by a gap, so it reads as a ring around the colour.
                Circle().fill(Color(argb: accent.tile)).padding(4)
                    .frame(width: 48, height: 48)
                    .overlay(Circle().strokeBorder(on ? y.accent : Color.clear, lineWidth: 2))
                Text(accent.label).font(Face.text(14, .bold)).foregroundStyle(y.ink)
            }
            .padding(.top, 12).padding(.bottom, 10)
            .frame(maxWidth: .infinity).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("settings.accent.\(accent.label)")
        .accessibilityAddTraits(on ? [.isSelected] : [])
    }

}

/// The icon on the home screen.
@MainActor
enum AppIconChoice {
    /// Puts the chosen one there. Only when it is not there already: the system says so with an alert
    /// each time.
    static func wear(_ theme: ThemeController) {
        set(IconStyle.asset(theme.accent, theme.iconStyle))
    }

    /// Called whenever the app comes to the front: an icon that an update took away is replaced, once.
    static func replaceRetired(_ theme: ThemeController) {
        let tried = "icon_replaced"
        guard !asking else { return }
        let repair = IconStyle.repair(worn: UIApplication.shared.alternateIconName, storedAccent: theme.accentRaw, style: theme.iconStyle,
                                      tried: AppGroup.defaults.bool(forKey: tried))
        guard case let .wear(icon) = repair, UIApplication.shared.supportsAlternateIcons else { return }
        asking = true
        set(icon) { done in
            // Once it has worked, never again, whatever name the phone then gives. A refusal shows no
            // alert, and iOS can refuse an app that has only just come to the front.
            if done { AppGroup.defaults.set(true, forKey: tried) }
            Task { @MainActor in asking = false }
        }
    }

    private static var asking = false

    private static func set(_ icon: String?, then: @escaping @Sendable (Bool) -> Void = { _ in }) {
        let app = UIApplication.shared
        guard app.supportsAlternateIcons, app.alternateIconName != icon else { return then(false) }
        app.setAlternateIconName(icon) { error in
            if let error { Diagnostics.log("settings.iconRefused", ["error": "\(error)"]) }
            then(error == nil)
        }
    }
}

/// The launcher icon, drawn: the geometry of Android's `AppIconMark` and of the icons themselves.
struct AppIconMark: View {
    let accent: Accent
    let style: IconStyle
    let side: CGFloat

    var body: some View {
        let u: CGFloat = side / 72
        let tile = Color(argb: style == .day ? accent.tile : IconStyle.nightTile)
        let circle: Color = style == .day ? .white : Color(argb: accent.glow)
        ZStack {
            tile
            Self.gate(u).stroke(Color.white, style: StrokeStyle(lineWidth: 2.8 * u, lineJoin: .round))
            Circle().fill(circle).frame(width: 27 * u, height: 27 * u)
            Circle().fill(tile).frame(width: 8.4 * u, height: 8.4 * u)
        }
        .frame(width: side, height: side)
        .clipShape(RoundedRectangle(cornerRadius: side * 0.34, style: .continuous))
        .accessibilityHidden(true)
    }

    /// The gate, in the icon's 72-unit space: one side, four times round.
    private static func gate(_ u: CGFloat) -> Path {
        var path = Path()
        func at(_ turn: Int, _ x: CGFloat, _ y: CGFloat) -> CGPoint {
            var p = CGPoint(x: x, y: y)
            for _ in 0..<turn { p = CGPoint(x: 72 - p.y, y: p.x) }
            return CGPoint(x: p.x * u, y: p.y * u)
        }
        path.move(to: at(0, 16.5, 16.5))
        for t in 0..<4 {
            path.addLine(to: at(t, 28.6, 16.5))
            path.addQuadCurve(to: at(t, 30.15, 14.95), control: at(t, 30.15, 16.5))
            path.addQuadCurve(to: at(t, 31.7, 13.4), control: at(t, 30.15, 13.4))
            path.addLine(to: at(t, 40.3, 13.4))
            path.addQuadCurve(to: at(t, 41.85, 14.95), control: at(t, 41.85, 13.4))
            path.addQuadCurve(to: at(t, 43.4, 16.5), control: at(t, 41.85, 16.5))
            path.addLine(to: at(t, 55.5, 16.5))
        }
        path.closeSubpath()
        return path
    }
}
