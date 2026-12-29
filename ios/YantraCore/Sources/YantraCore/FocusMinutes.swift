import Foundation

/// The "how long" field on the focus setup — `FocusScreen.kt`'s custom minutes.
///
/// Android keeps the digits and the first three of them (`filter { it.isDigit() }.take(3)`) and
/// reads them with `toIntOrNull`, both of which take any script's digits. Swift's `Int(_:)` takes
/// only ASCII, so on an Arabic-Indic or Devanagari keyboard the field filled and "Set" stayed off.
public enum FocusMinutes {
    /// What the field keeps of what was typed: digits only, at most three of them.
    public static func clean(_ typed: String) -> String {
        String(typed.filter(isDigit).prefix(3))
    }

    /// Kotlin's `Char.isDigit`: Unicode category Nd, a decimal digit in any script — not "²" or "Ⅻ".
    static func isDigit(_ c: Character) -> Bool {
        c.unicodeScalars.count == 1 && c.unicodeScalars.first!.properties.numericType == .decimal
    }

    /// The minutes the field asks for, or nil when it holds no positive number.
    public static func parse(_ typed: String) -> Int? {
        var n = 0
        var any = false
        for c in clean(typed) {
            guard let v = c.wholeNumberValue else { continue }
            n = n * 10 + v
            any = true
        }
        return any && n > 0 ? n : nil
    }
}
