import XCTest
@testable import YantraCore

/// L3: the four accents, what a retired one becomes, and that each can be read where this app puts it.
final class AccentInkTests: XCTestCase {
    func testTheSetItsOrderAndItsNames() {
        XCTAssertEqual(AccentInk.allCases.map(\.rawValue), ["RANI", "COBALT", "EMERALD", "OCEAN"])
        XCTAssertEqual(AccentInk.allCases.map(\.label), ["Rani", "Neel", "Panna", "Firozi"])
        XCTAssertEqual(AccentInk.standard, .cobalt)
    }

    /// Nobody's chosen colour breaks: what this app stored, and what Android stores.
    func testARetiredAccentBecomesItsNeighbour() {
        let now: [String: AccentInk] = [
            "Coral": .cobalt, "Jade": .emerald, "Azure": .cobalt, "Indigo": .cobalt, "Orchid": .rani,
            "CORAL": .cobalt, "JADE": .emerald, "AZURE": .cobalt, "INDIGO": .cobalt, "ORCHID": .rani, "JAMUN": .cobalt,
            "RANI": .rani, "COBALT": .cobalt, "EMERALD": .emerald, "OCEAN": .ocean, "": .cobalt, "mauve": .cobalt,
        ]
        for (name, accent) in now { XCTAssertEqual(AccentInk.from(name), accent, name) }
        XCTAssertEqual(AccentInk.from(nil), .cobalt)
    }

    func testTheIconsNames() {
        XCTAssertNil(IconStyle.asset(.cobalt, .day), "the icon the app is installed with")
        XCTAssertEqual(IconStyle.asset(.cobalt, .night), "AppIcon-Neel-Night")
        XCTAssertEqual(IconStyle.asset(.ocean, .day), "AppIcon-Firozi-Day")
        XCTAssertEqual(IconStyle.from("NIGHT"), .night)
        XCTAssertEqual(IconStyle.from(nil), .day)
    }

    // MARK: contrast

    private typealias RGB = (r: Double, g: Double, b: Double)
    private func rgb(_ argb: UInt32) -> RGB {
        (Double(argb >> 16 & 0xFF) / 255, Double(argb >> 8 & 0xFF) / 255, Double(argb & 0xFF) / 255)
    }
    private func linear(_ v: Double) -> Double { v <= 0.04045 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4) }
    private func luminance(_ c: RGB) -> Double { 0.2126 * linear(c.r) + 0.7152 * linear(c.g) + 0.0722 * linear(c.b) }
    private func contrast(_ a: RGB, _ b: RGB) -> Double {
        let l = [luminance(a), luminance(b)].sorted()
        return (l[1] + 0.05) / (l[0] + 0.05)
    }
    private func over(_ top: RGB, _ alpha: Double, _ ground: RGB) -> RGB {
        (top.r * alpha + ground.r * (1 - alpha), top.g * alpha + ground.g * (1 - alpha), top.b * alpha + ground.b * (1 - alpha))
    }

    /// `YantraColors` in Theme.swift and `SharedPalette` in Mark.swift, as they come out in sRGB.
    private let lightGrounds: [(String, UInt32)] = [
        ("page", 0xFFF8F5F1), ("surface", 0xFFFEFDFB), ("surfaceHigh", 0xFFF4F1EC), ("widget page", 0xFFF8F6F2), ("widget surface", 0xFFFFFFFF),
    ]
    private let darkGrounds: [(String, UInt32)] = [
        ("page", 0xFF110F0D), ("surface", 0xFF1B1916), ("surfaceHigh", 0xFF26231E), ("black page", 0xFF000000), ("black surface", 0xFF151310),
        ("black surfaceHigh", 0xFF1F1D19), ("widget page", 0xFF1A1917), ("widget surface", 0xFF252422),
    ]

    /// Words in the accent, 4.5:1 or better: on the bare ground, and on the strongest wash of the accent
    /// words are put on (`accentChipBg` in light, `accentFill` in dark, 15% both). A mark needs 3:1.
    func testEveryAccentCanBeReadOnEveryGround() {
        for a in AccentInk.allCases {
            for (dark, grounds) in [(false, lightGrounds), (true, darkGrounds)] {
                let ink = rgb(a.ink(dark: dark)), text = rgb(a.text(dark: dark))
                for (name, hex) in grounds {
                    let ground = rgb(hex), wash = over(ink, 0.15, ground)
                    XCTAssertGreaterThanOrEqual(contrast(text, ground), 4.5, "\(a.label) on \(name)")
                    XCTAssertGreaterThanOrEqual(contrast(text, wash), 4.5, "\(a.label) on its wash over \(name)")
                    XCTAssertGreaterThanOrEqual(contrast(ink, wash), 3, "\(a.label)'s mark on its wash over \(name)")
                    XCTAssertGreaterThanOrEqual(contrast(ink, ground), 4.4, "\(a.label)'s ink on \(name)")
                }
            }
        }
    }

    /// Words on the accent: `onAccent`, white in light and near-black in dark.
    func testWordsOnTheAccentCanBeRead() {
        for a in AccentInk.allCases {
            XCTAssertGreaterThanOrEqual(contrast(rgb(0xFFFFFFFF), rgb(a.ink(dark: false))), 4.5, a.label)
            XCTAssertGreaterThanOrEqual(contrast(rgb(0xFF100D09), rgb(a.ink(dark: true))), 4.5, a.label)
        }
    }

    /// The icon is a shape, which needs 3:1.
    func testTheIconsMarkStandsOut() {
        for a in AccentInk.allCases {
            XCTAssertGreaterThanOrEqual(contrast(rgb(0xFFFFFFFF), rgb(a.tile)), 3, a.label)
            XCTAssertGreaterThanOrEqual(contrast(rgb(a.glow), rgb(IconStyle.nightTile)), 3, a.label)
        }
    }

    /// An update took four icons away. The one to wear instead is put on once, and only for somebody who
    /// wore one of them.
    func testAnIconThatIsGoneIsReplacedOnce() {
        func repair(_ worn: String?, _ stored: String?, _ style: IconStyle = .day, tried: Bool = false) -> IconStyle.Repair {
            IconStyle.repair(worn: worn, storedAccent: stored, style: style, tried: tried)
        }
        XCTAssertEqual(repair("AppIcon-Jade", "Jade"), .wear("AppIcon-Panna-Day"))
        XCTAssertEqual(repair(nil, "Orchid"), .wear("AppIcon-Rani-Day"), "the phone may say nothing of an icon that is gone")
        XCTAssertEqual(repair("AppIcon-Azure", "Azure"), .wear(nil), "Neel by day is the app's own")
        XCTAssertEqual(repair("AppIcon-Jade", "Jade", tried: true), .leave)
        XCTAssertEqual(repair(nil, "Indigo"), .leave, "it shows the right one already")
        XCTAssertEqual(repair(nil, "Coral"), .leave)
        XCTAssertEqual(repair(nil, nil), .leave)
        // One that is here was chosen, or refused, by the person. It is not this rule's to correct.
        XCTAssertEqual(repair("AppIcon-Rani-Night", "EMERALD"), .leave)
        XCTAssertEqual(repair(nil, "RANI"), .leave)
    }
}
