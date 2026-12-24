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
