import Foundation

/// What the open line has already acted on but still shows in its field: the `#words` its task has
/// made labels of, and the block marker ("1. ", "- ", "# ") that gave the line its kind.
///
/// iOS only, with no Kotlin twin. Android's row takes both out of the field on the keystroke that
/// finishes them. On iOS that means setting a focused SwiftUI field's text, and a text set while keys
/// are still arriving replaces them: on the simulator (run 52642720402), typing
/// `Call the vet tomorrow #pets !High` and Return in one go left the field at
/// "Call the vet tomorrow ", with `!High` and the Return gone. The keys are queued below SwiftUI,
/// where the app cannot see them, so no wait is long enough to be sure: setting it after a pause
/// only made the window smaller, moved the caret to the end, and would break a composition under a
/// Japanese or Chinese keyboard.
///
/// **So the field is never rewritten while it has focus.** The label is attached and the line changes
/// kind at once, and the characters wait here until the line is saved (Return, another line,
/// leaving the page), when `take` removes them from the text as it is then.
public struct ClosedLabelWords: Equatable {
    public struct Word: Equatable {
        public let name: String
        /// Where its `#` is, in UTF-16 units. Kept right through every edit by `edited`.
        public let near: Int
    }

    public private(set) var words: [Word] = []
    /// The marker at the very start of the field that the line's kind was read from. Empty for none.
    public private(set) var marker = ""
    private var markerKind = ""
    /// The marker as it was before the last one was recorded, for a write that is then refused.
    private var markerBefore = "", kindBefore = ""
    /// Whether the line has been empty since it was opened, so that what is in it was typed just now.
    private var beganEmpty = true
    /// Whether the last change came straight after the one before it. Keys typed close together are
    /// batched into one change; a paste comes after a pause, from a menu.
    public private(set) var inBurst = false
    private var handledAt: TimeInterval?
    /// What of the field was pasted. None of it is read when the line is left.
    private var pasted: [Range<Int>] = []
    /// What of the words Return took to the new line was pasted, or was there before this sitting: not
    /// typed on it, either way. For that line's `reset`.
    public private(set) var pastedBelow: [Range<Int>] = []

    /// The longest gap between the app finishing with one change and the next arriving for the two
    /// to be one run of typing. Keys are batched only while the app is busy, which is a fraction of
    /// this; reaching the Paste menu takes longer. A paste the field was told of is never one.
    public static let burst: TimeInterval = 1

    public init() {}

    public var isEmpty: Bool { words.isEmpty && marker.isEmpty }

    /// The field went from `old` to `new`. Each word moves with the text around it, and one that was
    /// changed or deleted is forgotten: `#pets` typed again later is a new word, not that one.
    ///
    /// `pasted`, the change was a paste.
    public mutating func edited(from old: String, to new: String, at now: TimeInterval, pasted isPaste: Bool = false) {
        inBurst = !isPaste && (handledAt.map { now - $0 < Self.burst } ?? false)
        let a = Array(old.utf16), b = Array(new.utf16)
        pasted = PastedText.edited(pasted, from: a, to: b, pasted: isPaste)
        if !b.starts(with: marker.utf16) { marker = "" }
        if new.isEmpty || Self.dropping(marker, from: old).isEmpty { beganEmpty = true }
        guard !words.isEmpty else { return }
        let change = TextChange(a, b), moved = b.count - a.count
        words = words.compactMap { w in
            let token = Self.token(w.name)
            // One edit leaves a word where it was or moves it by the edit's length. Which of the two
            // is known unless the edit touched it, or looks as if it did (a repeated letter).
            let places: [Int]
            if w.near + token.count <= change.head { places = [w.near] }
            else if w.near >= a.count - change.tail { places = [w.near + moved] }
            else { places = [w.near + moved, w.near] }
            return places.first { Self.stands(token, at: $0, in: b) }.map { Word(name: w.name, near: $0) }
        }
    }

    /// The app has finished with the last change: the next one's gap is counted from here, so the
    /// time it spent writing is not taken for a pause.
    public mutating func handled(at now: TimeInterval) { handledAt = now }

    /// `#name` was finished and its label attached.
    public mutating func closed(_ name: String, near: Int) {
        let word = Word(name: name, near: near)
        // Its space deleted and typed again: still the one word.
        if !words.contains(word) { words.append(word) }
        // Pasted, and finished by a typed space: it is a label now, and has to be found to leave.
        pasted = PastedText.without(near..<(near + Self.token(name).count), in: pasted)
    }

    /// Whether this change typed a marker that says what the line is. Returns the kind and the text
    /// without the marker, which is then left out of everything saved. Ask after `edited`.
    ///
    /// The kind is `currentType` when the marker was typed on an empty line that already is that
    /// kind ("1. " on an empty "1."): nothing to convert, only a marker not to keep. Not on a line
    /// opened with words in it: a numbered line saved as "2." keeps its "2." when a space is typed.
    ///
    /// The marker is recorded here, before the line has changed kind. Say so with `markerRefused` if
    /// that write then fails.
    public mutating func markerTyped(from old: String, to new: String, currentType: String) -> BlockMarkdown.Become? {
        // Android's field no longer holds the marker, so the rule is asked about the text without it.
        let was = Self.dropping(marker, from: old), now = Self.dropping(marker, from: new)
        guard now.utf16.count > was.utf16.count else { return nil }
        let become = BlockMarkdown.typed(old: was, new: now, currentType: currentType)
            ?? (beganEmpty ? BlockMarkdown.startsEmptyAgain(old: was, new: now, currentType: currentType) : nil)
                .map { .init(type: currentType, rest: $0) }
        guard let become else { return nil }
        let eaten = new.utf16.count - become.rest.utf16.count
        markerBefore = marker; kindBefore = markerKind
        marker = String(decoding: Array(new.utf16)[..<eaten], as: UTF16.self)
        markerKind = become.type
        pasted = PastedText.without(0..<eaten, in: pasted)
        return become
    }

    /// A new line, or one closed without saving: what waited here is no longer this field's.
    /// `text` is what the line says as it is opened, and `pasted` what of it was pasted on the line it
    /// came down from.
    public mutating func reset(holding text: String = "", pasted: [Range<Int>] = []) {
        self = ClosedLabelWords()
        beganEmpty = text.isEmpty
        self.pasted = pasted
    }

    /// The line did not become what its marker says: the write was refused, or the line has gone.
    /// The marker is words again, and is saved with the rest. It was left out, so the line lost it
    /// without becoming a list.
    public mutating func markerRefused() {
        // Empty when the line was saved meanwhile: nothing of it is waiting.
        guard !marker.isEmpty else { return }
        marker = markerBefore; markerKind = kindBefore
    }

    /// The text to save: the marker and the words taken out, whatever has been typed since.
    public mutating func take(from text: String, caret: Int) -> (text: String, caret: Int) {
        defer { words = []; marker = "" }
        return taken(from: text, caret: caret)
    }

    /// The same, with everything still waiting: for a write while the field stays open.
    public func taken(from text: String, caret: Int) -> (text: String, caret: Int) {
        let rest = Self.dropping(marker, from: text)
        let gone = text.utf16.count - rest.utf16.count
        return Self.without(words.map { Word(name: $0.name, near: $0.near - gone) }, in: rest, caret: max(0, caret - gone))
    }

    /// `text` with what was pasted in it hidden, character for character.
    public func hidingPasted(in text: String) -> String { PastedText.hiding(pasted, in: text) }

    /// What `taken` gives, with what was pasted hidden in it: for `WorkspaceIndex.reading`.
    public func typedPart(of text: String, caret: Int) -> String {
        taken(from: hidingPasted(in: text), caret: caret).text
    }

    /// Return was pressed at `at` in `text`: what to save on this line, and what goes to a new one
    /// under it, or nil when nothing was after it. Whatever waited here is taken out of both.
    ///
    /// The first `typed` units after the break came in the same change as it (`BlockMarkdown.returnTyped`).
    /// `stood` is the new line without them: the words that were there already.
    ///
    /// `written`, the line is one written in this sitting. Of any other, what goes down is somebody's
    /// words from before, and the new line must not read them: "Meeting at 6pm", split, keeps its time.
    public mutating func returned(_ text: String, at: Int, typed: Int = 0, written: Bool = true) -> (before: String, after: String?, stood: String) {
        // The caret rides along, so the break is found again once the words in front of it have gone.
        let seen = taken(from: hidingPasted(in: text), caret: at)
        let rest = take(from: text, caret: at)
        let halves = BlockMarkdown.split(seen.text, at: seen.caret)
        pasted = PastedText.ranges(in: halves.before)
        pastedBelow = PastedText.ranges(in: halves.after)
        let down: Int = halves.after.utf16.count
        if !written, typed < down { pastedBelow = [typed..<down] }
        let parts = BlockMarkdown.split(rest.text, at: rest.caret)
        if KText.isBlank(parts.after) {
            let spaces = parts.after.unicodeScalars.filter { !OneLine.isBreak($0) }
            return (parts.before + String(String.UnicodeScalarView(spaces)), nil, "")
        }
        return (parts.before, parts.after, String(decoding: parts.after.utf16.dropFirst(typed), as: UTF16.self))
    }

    /// Whether the field is showing the marker of a line of this kind, so the row need not draw it too.
    public func showsMarker(of type: String) -> Bool {
        !marker.isEmpty && markerKind == type
    }

    private static func dropping(_ marker: String, from text: String) -> String {
        let units = Array(text.utf16)
        guard !marker.isEmpty, units.starts(with: marker.utf16) else { return text }
        return String(decoding: units[marker.utf16.count...], as: UTF16.self)
    }

    private static func token(_ name: String) -> [UInt16] { Array(("#" + name).utf16) }

    /// Whether `token` is at `p` as a word of its own: a space or an end on both sides.
    private static func stands(_ token: [UInt16], at p: Int, in units: [UInt16]) -> Bool {
        let end = p + token.count
        guard p >= 0, end <= units.count, units[p..<end].elementsEqual(token) else { return false }
        return (p == 0 || isSpace(units[p - 1])) && (end == units.count || isSpace(units[end]))
    }

    /// `text` with each word taken out as `CaptureParse.withoutToken` takes one: the nearest copy of
    /// `#name` standing as a word of its own (a space or an end on both sides), with the one space
    /// it rode on. A word no longer there, deleted or changed since, is left alone. The caret
    /// keeps its place among the words that stay.
    public static func without(_ words: [Word], in text: String, caret: Int) -> (text: String, caret: Int) {
        let units = Array(text.utf16)
        var spans: [NSRange] = []
        for w in words {
            let token = Self.token(w.name)
            guard !w.name.isEmpty, token.count <= units.count else { continue }
            var best: Int?
            for p in 0...(units.count - token.count) where stands(token, at: p, in: units) {
                guard !spans.contains(where: { $0.location == p }) else { continue }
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
