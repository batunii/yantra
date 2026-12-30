import Foundation

/// The `#words` a task's row has made labels of, attached to the task but still in its field.
///
/// iOS only, with no Kotlin twin. Android's row takes the word out of the field on the keystroke
/// that finishes it. On iOS that meant setting a SwiftUI field's text from its own change handler,
/// and a text set while keys are still arriving replaces them: on the simulator (run 52642720402),
/// typing `Call the vet tomorrow #pets !High` and Return in one go left the field at
/// "Call the vet tomorrow ", with `!High` and the Return gone. The write in the handler is not
/// late by our clock; the keys after it are queued below SwiftUI, where the app cannot see them.
///
/// So the label is attached at once, as before, and the word waits here. It is taken out of the
/// text as the text is when that happens, never as it was when the word was finished:
/// - when the line is saved (Return, another line, leaving the page): `take`;
/// - when the field has been still for a moment: `settle`, which does nothing if any change came
///   after it was asked for (`edits`), so a write cannot land on keys typed after it.
public struct ClosedLabelWords: Equatable {
    public struct Word: Equatable {
        public let name: String
        /// Where the word was when it was finished, in UTF-16 units: the nearest copy is taken.
        public let near: Int
    }

    public private(set) var words: [Word] = []
    /// Bumped by every change to the field. Never reset, so an old request cannot match a new line.
    public private(set) var edits = 0

    public init() {}

    public var isEmpty: Bool { words.isEmpty }

    /// The field changed: anything asked for before this is now stale.
    public mutating func edited() { edits &+= 1 }

    /// `#name` was finished and its label attached.
    public mutating func closed(_ name: String, near: Int) { words.append(Word(name: name, near: near)) }

    /// A new line, or one closed without saving: its words are no longer this field's.
    public mutating func reset() { words = [] }

    /// The text to save: the words taken out, whatever has been typed since.
    public mutating func take(from text: String, caret: Int) -> (text: String, caret: Int) {
        defer { words = [] }
        return Self.without(words, in: text, caret: caret)
    }

    /// For a quiet field: the words taken out of `text`, if nothing changed since `edits` was
    /// `mark`. Nil when that request is stale (the words stay for the next one) or there are none.
    public mutating func settle(_ text: String, caret: Int, ifStill mark: Int) -> (text: String, caret: Int)? {
        guard mark == edits, !words.isEmpty else { return nil }
        return take(from: text, caret: caret)
    }

    /// `text` with each word taken out as `CaptureParse.withoutToken` takes one: the nearest copy of
    /// `#name` standing as a word of its own (a space or an end on both sides), with the one space
    /// it rode on. A word no longer there, deleted or changed since, is left alone. The caret
    /// keeps its place among the words that stay.
    public static func without(_ words: [Word], in text: String, caret: Int) -> (text: String, caret: Int) {
        let units = Array(text.utf16)
        var spans: [NSRange] = []
        for w in words {
            let token = Array(("#" + w.name).utf16)
            guard !w.name.isEmpty, token.count <= units.count else { continue }
            var best: Int?
            for p in 0...(units.count - token.count) where units[p..<(p + token.count)].elementsEqual(token) {
                let end = p + token.count
                guard p == 0 || isSpace(units[p - 1]), end == units.count || isSpace(units[end]),
                      !spans.contains(where: { $0.location == p }) else { continue }
                if best.map({ abs(p - w.near) < abs($0 - w.near) }) ?? true { best = p }
            }
            if let best { spans.append(NSRange(location: best, length: token.count)) }
        }
        var out = text, at = max(0, min(caret, units.count))
        // From the end, so the spans still to go keep their places.
        for span in spans.sorted(by: { $0.location > $1.location }) {
            let before = out.utf16.count
            let (rest, from) = CaptureParse.withoutToken(out, span)
            let gone = before - rest.utf16.count
            if at >= from + gone { at -= gone } else if at > from { at = from }
            out = rest
        }
        return (out, at)
    }

    private static func isSpace(_ u: UInt16) -> Bool { Unicode.Scalar(u).map(KText.isWhitespace) ?? false }
}
