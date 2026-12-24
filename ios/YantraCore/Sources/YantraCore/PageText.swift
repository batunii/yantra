import Foundation

/// Text selected across the blocks of a page, and what Copy, Delete and the marks do to it —
/// `data/format/PageText.kt`.
///
/// A point is a block's position on the page and an offset, in UTF-16 units as a text field counts,
/// into its **stored** text: the string with its `==` and `<u>` in it. Sketches, pictures and events
/// have no text: they are whole units, in or out.
///
/// **Markers stay balanced.** A selection that starts or ends inside a highlight or an underline cuts
/// through a pair of markers, and the half left behind would show them as characters. Every cut goes
/// through `slice`, which closes what it leaves open and reopens what it enters, and a join cancels a
/// close and an open of the same kind that end up touching.
public enum PageText {

    public struct Point: Equatable, Comparable, Sendable {
        public var block: Int, offset: Int
        public init(block: Int, offset: Int) { self.block = block; self.offset = offset }
        public static func < (a: Point, b: Point) -> Bool { (a.block, a.offset) < (b.block, b.offset) }
    }

    /// A delete: what the page becomes, and the blocks that left it (whose files go too).
    public struct Deleted { public let blocks: [Block]; public let removed: [Block] }

    /// The text a block carries, or nil for the ones that are whole units.
    public static func textOf(_ b: Block) -> String? {
        switch b {
        case let .prose(t, _, _), let .heading(t, _, _), let .bullet(t, _, _), let .numbered(t, _, _): return t
        case let .task(t): return t.title
        case .ink, .image, .event: return nil
        }
    }

    private static func withText(_ b: Block, _ text: String) -> Block {
        switch b {
        case let .prose(_, i, _): return .prose(text, indent: i)
        case let .heading(_, i, _): return .heading(text, indent: i)
        case let .bullet(_, i, _): return .bullet(text, indent: i)
        case let .numbered(_, i, _): return .numbered(text, indent: i)
        case var .task(t): t.title = text; t.raw = nil; return .task(t)
        case .ink, .image, .event: return b
        }
    }

    private static func isTask(_ b: Block) -> Bool { if case .task = b { return true }; return false }
    private static func length(_ s: String) -> Int { s.utf16.count }
    private static func clamp(_ i: Int, _ upper: Int) -> Int { min(max(i, 0), upper) }

    /// What a selection covers of block `k`: a half-open range into its text.
    private static func span(_ k: Int, _ text: String, _ start: Point, _ end: Point) -> (from: Int, to: Int) {
        let from = k == start.block ? clamp(start.offset, length(text)) : 0
        let to = k == end.block ? clamp(end.offset, length(text)) : length(text)
        return (from, max(from, to))
    }

    private static func ordered(_ a: Point, _ b: Point) -> (Point, Point) { b < a ? (b, a) : (a, b) }

    // MARK: cutting text without breaking its marks

    /// One cut: the text kept, with the markers it had to close or reopen to stay whole.
    private struct Cut {
        var lead = "", open: [(Markdown.Kind, String)] = [], body = "", close: [(Markdown.Kind, String)] = [], trail = ""
        var text: String { lead + open.map(\.1).joined() + body + close.map(\.1).joined() + trail }
    }

    private static func cut(_ text: String, _ from: Int, _ to: Int) -> Cut {
        let units = Array(text.utf16)
        func piece(_ a: Int, _ b: Int) -> String { String(decoding: units[a..<b], as: UTF16.self) }
        var a = clamp(from, units.count), b = clamp(to, units.count)
        let runs = Markdown.runs(text)
        // A cut that falls *inside* a marker is moved to its edge: half of `==` is not a thing.
        for _ in 0..<2 {
            for r in runs {
                let outerStart = r.outer.location, outerEnd = NSMaxRange(r.outer)
                let innerStart = r.inner.location, innerEnd = NSMaxRange(r.inner)
                if a > outerStart && a <= innerStart { a = innerStart }
                if a >= innerEnd && a < outerEnd && innerEnd < outerEnd { a = outerEnd }
                if b > outerStart && b <= innerStart { b = outerStart }
                if b > innerEnd && b < outerEnd { b = innerEnd }
            }
        }
        if a >= b { return Cut() }
        let raw = piece(a, b)
        // Runs the slice starts inside (its opening marker left behind) and ends inside (its closing
        // one left behind), and that it actually holds some of the words of.
        func stably(_ found: [Markdown.Run], _ before: (Int, Int) -> Bool) -> [Markdown.Run] {
            found.enumerated().sorted {
                let x = $0.element.outer.location, y = $1.element.outer.location
                return x == y ? $0.offset < $1.offset : before(x, y)
            }.map(\.element)
        }
        let opens = stably(runs.filter { a > $0.outer.location && a < NSMaxRange($0.inner) && b > $0.inner.location }, <)
            .map { ($0.kind, piece($0.outer.location, $0.inner.location)) }
        let closes = stably(runs.filter {
            b <= NSMaxRange($0.inner) && b < NSMaxRange($0.outer) && a < NSMaxRange($0.inner) && b > $0.inner.location
        }, >).map { ($0.kind, piece(NSMaxRange($0.inner), NSMaxRange($0.outer))) }
        if KText.isBlank(raw) || (opens.isEmpty && closes.isEmpty) { return Cut(body: raw) }
        // Markers sit against words, never against a space: `== word==` is not a highlight.
        var words = raw.unicodeScalars[...]
        var lead = String.UnicodeScalarView(), trail = String.UnicodeScalarView()
        if !opens.isEmpty {
            while let c = words.first, KText.isWhitespace(c) { lead.append(c); words = words.dropFirst() }
        }
        if !closes.isEmpty {
            var n = 0
            while n < words.count, KText.isWhitespace(words[words.index(words.endIndex, offsetBy: -n - 1)]) { n += 1 }
            trail = String.UnicodeScalarView(words.suffix(n))
            words = words.dropLast(n)
        }
        return Cut(lead: String(lead), open: opens, body: String(String.UnicodeScalarView(words)), close: closes, trail: String(trail))
    }

    /// `text` from `from` to `to`, with every mark it cuts through closed or reopened.
    public static func slice(_ text: String, _ from: Int, _ to: Int) -> String { cut(text, from, to).text }

    /// `text` up to `from` joined to `other` from `to`: a delete across one or two blocks. Where the
    /// left half closes a mark and the right half reopens the same kind, touching, the pair goes, so
    /// the mark the deletion went through stays one mark.
    public static func join(_ text: String, _ from: Int, _ other: String, _ to: Int) -> String {
        var left = cut(text, 0, from)
        var right = cut(other, to, length(other))
        if left.trail.isEmpty && right.lead.isEmpty {
            // The outermost close of the left meets the outermost open of the right first.
            while let last = left.close.last, let first = right.open.first, last.0 == first.0 {
                left.close.removeLast()
                right.open.removeFirst()
            }
        }
        return left.text + right.text
    }

    // MARK: the three actions

    /// The selection as blocks, for the clipboard. A block entered mid-text is plain text (copying
    /// the end of a bullet copies words, not a bullet) and one entered from its start keeps its kind,
    /// cut where the selection ends. Whole units in the middle come as they are.
    public static func copy(_ blocks: [Block], _ from: Point, _ to: Point) -> [Block] {
        let (start, end) = ordered(from, to)
        var out: [Block] = []
        for k in stride(from: start.block, through: end.block, by: 1) where blocks.indices.contains(k) {
            let b = blocks[k]
            guard let text = textOf(b) else { out.append(b); continue }
            let s = span(k, text, start, end)
            let words = slice(text, s.from, s.to)
            if words.isEmpty && (k == start.block || k == end.block) && start.block != end.block { continue }
            out.append(s.from > 0 ? .prose(words, indent: b.indent) : withText(b, words))
        }
        return out
    }

    /// Removes what the selection covers, as an editor does. Within one block, the words go. Across
    /// blocks the first keeps what precedes the selection, the last keeps what follows it, everything
    /// between goes, and the two remainders are joined into the first.
    ///
    /// **A task is not joined.** Its line is its identity, so a task at either end keeps its line,
    /// trimmed, and is removed only when the selection covers its whole title.
    public static func delete(_ blocks: [Block], _ from: Point, _ to: Point) -> Deleted {
        let (start, end) = ordered(from, to)
        if start == end { return Deleted(blocks: blocks, removed: []) }
        if start.block == end.block {
            var out = blocks
            let b = blocks[start.block]
            guard let text = textOf(b) else {
                out.remove(at: start.block)
                return Deleted(blocks: out, removed: [b])
            }
            let s = span(start.block, text, start, end)
            out[start.block] = withText(b, join(text, s.from, text, s.to))
            return Deleted(blocks: out, removed: [])
        }
        let a = blocks[start.block], z = blocks[end.block]
        let aText = textOf(a), zText = textOf(z)
        // nil: the block goes.
        let first: Block? = aText == nil || (isTask(a) && start.offset <= 0) ? nil : a
        let last: Block? = zText.map { isTask(z) && end.offset >= length($0) } != false ? nil : z
        let joinable = first.map { !isTask($0) } == true && last.map { !isTask($0) } == true
        var keptFirst: Block?, keptLast: Block?
        if let first, let aText {
            if joinable, let zText {
                keptFirst = withText(first, join(aText, clamp(start.offset, length(aText)), zText, clamp(end.offset, length(zText))))
            } else {
                keptFirst = withText(first, slice(aText, 0, start.offset))
            }
        }
        if !joinable, let last, let zText { keptLast = withText(last, slice(zText, end.offset, length(zText))) }

        var result: [Block] = [], removed: [Block] = []
        for (k, b) in blocks.enumerated() {
            if k < start.block || k > end.block { result.append(b) }
            else if k == start.block { if let keptFirst { result.append(keptFirst) } else { removed.append(b) } }
            else if k == end.block { if let keptLast { result.append(keptLast) } else if !joinable { removed.append(b) } }
            else { removed.append(b) }
        }
        return Deleted(blocks: result, removed: removed)
    }

    /// Highlights or underlines what the selection covers, block by block: prose only, as a task
    /// title is a name and carries no mark. One decision for the whole selection: if every covered
    /// span already wears the mark it comes off them all, otherwise it goes on the ones without it.
    public static func mark(_ blocks: [Block], _ from: Point, _ to: Point, _ kind: Markdown.Kind) -> [Block] {
        let (start, end) = ordered(from, to)
        var spans: [(k: Int, text: String, from: Int, to: Int)] = []
        for k in stride(from: start.block, through: end.block, by: 1) where blocks.indices.contains(k) {
            guard !isTask(blocks[k]), let text = textOf(blocks[k]) else { continue }
            let s = span(k, text, start, end)
            if !KText.isBlank(Links.slice(Array(text.utf16), NSRange(location: s.from, length: s.to - s.from))) {
                spans.append((k, text, s.from, s.to))
            }
        }
        if spans.isEmpty { return blocks }
        let allOn = spans.allSatisfy { Markdown.isMarked($0.text, $0.from, $0.to, kind) }
        var out = blocks
        for s in spans where Markdown.isMarked(s.text, s.from, s.to, kind) == allOn {
            if let toggled = Markdown.toggleMark(s.text, s.from, s.to, kind) { out[s.k] = withText(out[s.k], toggled.text) }
        }
        return out
    }

    // MARK: the clipboard

    /// Lines as the clipboard gets them (`WorkspaceWriter.forClipboard`): flush left against the
    /// shallowest, in the file's own words, without the identities that would make a pasted line
    /// claim to be the original, and without sketches and pictures, whose line only names a file.
    public static func clipboard(_ chosen: [Block]) -> String {
        let kept = chosen.filter { block in
            switch block {
            case .ink, .image: return false
            default: return true
            }
        }
        guard let base = kept.map(\.indent).min() else { return "" }
        let lines = kept.map { b -> Block in
            switch b.shifted(by: -base) {
            case var .task(t): t.id = ""; t.author = nil; t.external = nil; t.raw = nil; return .task(t)
            case var .event(e): e.id = ""; e.author = nil; e.external = nil; e.forTaskId = nil; e.raw = nil; return .event(e)
            case let other: return other
            }
        }
        return trimNewlines(PageCodec.encodeLines(lines))
    }

    static func trimNewlines(_ s: String) -> String {
        var out = s.unicodeScalars[...]
        while out.last == "\n" { out = out.dropLast() }
        return String(String.UnicodeScalarView(out))
    }
}

extension Block {
    /// This line moved `delta` steps deeper. A line that does not move keeps the bytes it was read
    /// from, which `withIndent` would not.
    func shifted(by delta: Int) -> Block { delta == 0 ? self : withIndent(indent + delta) }
}
