import Foundation

/// Block-level markdown: the marker you type at the start of a line, and what the line becomes —
/// `ui/node/BlockMarkdown.kt`.
///
/// Only the *block* shapes are here. Inline emphasis is rendered from the markers stored in the text
/// and never changes what kind of block this is.
public enum BlockMarkdown {
    /// What a line has just become, and what is left of its text once the marker is eaten.
    public struct Become: Equatable, Sendable {
        public var type: String
        public var rest: String
        public init(type: String, rest: String) { self.type = type; self.rest = rest }
    }

    /// The marker `text` starts with, if it names a kind this block is not already.
    ///
    /// Nil for everything else, including a marker that names the kind the block already has: typing
    /// `- ` in a bullet is someone writing a dash, not asking for a bullet again.
    public static func match(_ text: String, currentType: String) -> Become? {
        // By code point, as `java.util.regex` reads it: a combining mark after the space is part of
        // the text, not of the marker.
        let s = Array(text.unicodeScalars)
        guard let (length, type) = marker(s), type != currentType else { return nil }
        return Become(type: type, rest: String(String.UnicodeScalarView(s[length...])))
    }

    /// Asked on every change to a line's text. Fires only when text was added, so deleting back
    /// through a marker cannot set it off again.
    public static func typed(old: String, new: String, currentType: String) -> Become? {
        new.utf16.count > old.utf16.count ? match(new, currentType: currentType) : nil
    }

    /// The text left once the marker is eaten, when `new` starts with the marker of the kind an
    /// *empty* line already is, or nil (`BlockMarkdown.startsEmptyAgain`).
    ///
    /// On an empty "1." line, typing "1. " is starting the list, not writing a number into it: it
    /// stayed as text and the line read "1. 1. gh". With words already on the line the marker is
    /// still just typing; see `match`.
    public static func startsEmptyAgain(old: String, new: String, currentType: String) -> String? {
        let s = Array(new.unicodeScalars), was = Array(old.unicodeScalars)
        guard let (length, type) = marker(s), type == currentType else { return nil }
        // Empty apart from the marker being typed: "1" then "." then the space arrives one key at a
        // time, so by the space the line already holds "1.".
        guard was.count <= length, s[..<length].starts(with: was) else { return nil }
        return String(String.UnicodeScalarView(s[length...]))
    }

    /// Where Enter landed: the UTF-16 index in `new` of a line break the keyboard just added, or nil.
    ///
    /// Looked for in the span that actually changed, the text between what the two values share at
    /// the start and at the end, and not only at the first changed character. A keyboard often makes
    /// Enter one edit with a correction to the word before it (an automatic space, an autocorrect),
    /// so the first change was that and not the break (`BlockMarkdown.enterAt`).
    public static func enterAt(old: String, new: String) -> Int? {
        let a = Array(old.utf16), b = Array(new.utf16), lf = UInt16(0x0A)
        guard b.filter({ $0 == lf }).count > a.filter({ $0 == lf }).count else { return nil }
        let changed = TextChange(a, b)
        return (changed.head..<(b.count - changed.tail)).first { b[$0] == lf }
    }

    /// The Return in a change to a line, as the text before it and the text after it, or nil when
    /// there is none to act on.
    ///
    /// Found wherever it is in the change, not only at its end: SwiftUI hands keys that arrive close
    /// together over as one change, so `milk`, Return, `B` can come as `\nB`, and that Return was
    /// read as a pasted break and lost. Exactly one new break is a Return. More than one is a paste
    /// of several lines, whose breaks become spaces when the line is saved (`OneLine`).
    ///
    /// `inBurst`, the change is a run of typed keys (`ClosedLabelWords.inBurst`): a few breaks are as
    /// many Returns, and this is the first. `typed` is how many units after it came with it, before
    /// the words that were already there.
    public static func returnTyped(old: String, new: String, inBurst: Bool = false) -> (before: String, after: String, at: Int, typed: Int)? {
        func breaks(_ s: String) -> Int { s.unicodeScalars.filter(OneLine.isBreak).count }
        let added = breaks(new) - breaks(old)
        guard added == 1 || (inBurst && added > 1 && added <= mostReturns), let at = enterAt(old: old, new: new) else { return nil }
        let parts = split(new, at: at)
        let tail = TextChange(Array(old.utf16), Array(new.utf16)).tail
        return (parts.before, parts.after, at, new.utf16.count - tail - at - 1)
    }

    /// The most Returns one run of keys is taken to hold. More is a paste made with Command-V straight
    /// after typing, and each would be a line written on its own.
    private static let mostReturns = 3

    /// `text` on either side of the one unit at `at`.
    public static func split(_ text: String, at: Int) -> (before: String, after: String) {
        let units = Array(text.utf16)
        guard units.indices.contains(at) else { return (text, "") }
        return (String(decoding: units[..<at], as: UTF16.self), String(decoding: units[(at + 1)...], as: UTF16.self))
    }

    /// What Return makes below a line: another of its kind, or a note under a heading, since what
    /// follows a heading is body text (`NodePageViewModel.splitBlock`).
    public static func kindAfterReturn(_ type: String) -> String { type == NodeType.heading ? NodeType.paragraph : type }

    /// `#{1,4} `, `[-*+] `, `\d+[.)] ` and `\[[ xX]?] `, with Java's ASCII `\d`.
    private static func marker(_ s: [Unicode.Scalar]) -> (Int, String)? {
        func at(_ i: Int) -> Unicode.Scalar? { i < s.count ? s[i] : nil }
        var i = 0
        while i < 4, at(i) == "#" { i += 1 }
        if i > 0 { return at(i) == " " ? (i + 1, NodeType.heading) : nil }
        if let c = at(0), c == "-" || c == "*" || c == "+" { return at(1) == " " ? (2, NodeType.bullet) : nil }
        while let c = at(i), KText.isAsciiDigit(c) { i += 1 }
        if i > 0 { return (at(i) == "." || at(i) == ")") && at(i + 1) == " " ? (i + 2, NodeType.numbered) : nil }
        guard at(0) == "[" else { return nil }
        let box = at(1) == " " || at(1) == "x" || at(1) == "X" ? 2 : 1
        return at(box) == "]" && at(box + 1) == " " ? (box + 2, NodeType.task) : nil
    }
}

/// What one edit to a text left alone: how much the two values share at the start, and at the end of
/// what remains. Everything between is the change. In UTF-16 units.
struct TextChange {
    let head: Int
    let tail: Int

    init(_ a: [UInt16], _ b: [UInt16]) {
        let shortest = min(a.count, b.count)
        var h = 0
        while h < shortest, a[h] == b[h] { h += 1 }
        var t = 0
        while t < shortest - h, a[a.count - 1 - t] == b[b.count - 1 - t] { t += 1 }
        head = h
        tail = t
    }
}
