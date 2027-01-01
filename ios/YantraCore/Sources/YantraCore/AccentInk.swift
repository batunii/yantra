import Foundation

/// Which ink means "your own effort", and which colour the app's icon wears: `AccentColor.kt`, its
/// values, its order and its names.
///
/// Shown as Neel, Rani, Panna and Firozi. What is stored is Android's constant, never the word.
public enum AccentInk: String, CaseIterable, Sendable {
    case rani = "RANI", cobalt = "COBALT", emerald = "EMERALD", ocean = "OCEAN"

    public static let standard = AccentInk.cobalt

    public var label: String {
        switch self {
        case .rani: return "Rani"
        case .cobalt: return "Neel"
        case .emerald: return "Panna"
        case .ocean: return "Firozi"
        }
    }

    /// Strokes, marks and the bindu, as 0xAARRGGBB. Words on the bare page too.
    public func ink(dark: Bool) -> UInt32 {
        switch self {
        case .rani: return dark ? 0xFFFF70B4 : 0xFFC4166F
        case .cobalt: return dark ? 0xFF86A8FF : 0xFF2456E6
        case .emerald: return dark ? 0xFF3ED6A0 : 0xFF067A55
        case .ocean: return dark ? 0xFF00C5EA : 0xFF007A92
        }
    }

    /// Words that may sit on a wash of the accent itself: a soft button, a chosen chip.
    ///
    /// Android uses `ink` there. Its page is white; this one is warm paper, and on the wash over it
    /// the light inks come to between 3.8 and 4.5 to one. These are the same hues, deep enough for 4.5.
    public func text(dark: Bool) -> UInt32 {
        if dark { return ink(dark: true) }
        switch self {
        case .rani: return 0xFFB41366
        case .cobalt: return 0xFF2252DC
        case .emerald: return 0xFF056E4D
        case .ocean: return 0xFF006A80
        }
    }

    /// The Day icon's ground. Not for text.
    public var tile: UInt32 {
        switch self {
        case .rani: return 0xFFDE1F84
        case .cobalt: return 0xFF2456E6
        case .emerald: return 0xFF0E9F6E
        case .ocean: return 0xFF00829C
        }
    }

    /// The Night icon's circle.
    public var glow: UInt32 {
        switch self {
        case .rani: return 0xFFFF5CA8
        case .cobalt: return 0xFF5B8CFF
        case .emerald: return 0xFF3EDDA6
        case .ocean: return 0xFF00B7DA
        }
    }

    /// The accent a stored name means. One that is no longer offered becomes the nearest that is, as
    /// Android has it; an unknown one is the standard.
    ///
    /// In any case, because this app stored the word it showed ("Jade") where Android stores "JADE".
    public static func from(_ name: String?) -> AccentInk {
        guard let key = name?.uppercased() else { return standard }
        // CORAL and JAMUN are the standard: neither has a neighbour here.
        return AccentInk(rawValue: key) ?? successors[key] ?? standard
    }

    /// The accents that are no longer offered and had an icon here, and what each is now.
    private static let successors: [String: AccentInk] = ["JADE": .emerald, "AZURE": .cobalt, "INDIGO": .cobalt, "ORCHID": .rani]

    static func isRetired(_ name: String?) -> Bool { name.map { successors[$0.uppercased()] != nil } ?? false }
}

/// Which of its two icons the app wears: a colour tile, or a black one (`IconStyle`). Chosen against a
/// wallpaper, so it is not the theme and does not follow it.
public enum IconStyle: String, CaseIterable, Sendable {
    case day = "DAY", night = "NIGHT"

    public static let standard = IconStyle.day
    public var label: String { self == .day ? "Day" : "Night" }
    /// The line under it in Settings.
    public var summary: String { self == .day ? "Colour tile" : "Black tile" }
    public static func from(_ name: String?) -> IconStyle { name.flatMap(IconStyle.init(rawValue:)) ?? standard }

    /// The Night icon's ground, one for every colour.
    public static let nightTile: UInt32 = 0xFF15171C

    /// The name this icon has in the asset catalogue, or nil for the one the app is installed with.
    public static func asset(_ accent: AccentInk, _ style: IconStyle) -> String? {
        accent == .standard && style == .standard ? nil : "AppIcon-\(accent.label)-\(style.label)"
    }

    public enum Repair: Equatable, Sendable {
        case leave
        /// The icon to put on, nil being the one the app is installed with.
        case wear(String?)
    }

    /// Whether the icon on the home screen has to be changed at launch, unasked.
    ///
    /// Only when it is one this app no longer has: an update took Jade, Azure, Indigo and Orchid away. What
    /// the phone then answers is not written down, so both are met: the old name, and no name beside an
    /// accent that had an icon. Never a second time (`tried`), because the phone says so with an alert.
    public static func repair(worn: String?, storedAccent: String?, style: IconStyle, tried: Bool) -> Repair {
        let ours = AccentInk.allCases.flatMap { a in IconStyle.allCases.compactMap { asset(a, $0) } }
        let gone = worn.map { !ours.contains($0) } ?? AccentInk.isRetired(storedAccent)
        let wanted = asset(AccentInk.from(storedAccent), style)
        return !tried && gone && wanted != worn ? .wear(wanted) : .leave
    }
}
