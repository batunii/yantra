import Foundation

/// A line of a page is one line of a plain-text file. A line break inside a task's title, a note or
/// a heading would end that record early and start an unmarked one under it, which the next read
/// takes as a paragraph of its own.
///
/// Android never writes one because its fields split on Enter; iOS has places a break can still get
/// in — a paste, Return with the caret mid-line, dictation. So every break becomes a space, one for
/// one in UTF-16, so a caret held in the text stays where it was.
public enum OneLine {
    /// Line feed, carriage return, the Unicode line and paragraph separators, and NEL.
    static func isBreak(_ u: Unicode.Scalar) -> Bool {
        switch u.value {
        case 0x0A, 0x0B, 0x0C, 0x0D, 0x85, 0x2028, 0x2029: return true
        default: return false
        }
    }

    public static func hasBreak(_ s: String) -> Bool { s.unicodeScalars.contains(where: isBreak) }

    /// `s` with each break replaced by a space. Every break is a single UTF-16 unit, so lengths and
    /// offsets are unchanged.
    public static func spaces(_ s: String) -> String {
        guard hasBreak(s) else { return s }
        var out = String.UnicodeScalarView()
        for u in s.unicodeScalars { out.append(isBreak(u) ? " " : u) }
        return String(out)
    }
}
