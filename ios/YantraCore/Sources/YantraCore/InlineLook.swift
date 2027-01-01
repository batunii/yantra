import Foundation

/// How a line's own text is drawn, without a letter of it being changed: `InlineTransformation` in
/// InlineText.kt.
///
/// **Markers show only at the caret.** Every emphasis and mark marker is hidden and its look drawn,
/// except those of the run the caret is in or touches at either edge, which show, dim. So a caret is
/// never beside something that cannot be seen, and Backspace always takes a letter the person can see.
///
/// **A link is always its name.** What is round the name is an id, and nobody would go on writing in a
/// line that showed it. The caret goes over a link in one step (`Links.beside`), and Backspace after one
/// takes it whole (`Links.ending`).
///
/// Android draws another text and keeps a table between the two. A UIKit field draws the text it has, so
/// this says which of its letters to hide, in its own offsets (UTF-16). In an open line a link therefore
/// reads by the label in the file, and by its task's name now once the line is closed (`pieces`).
public struct InlineLook: Equatable {
    public enum Style: Hashable, Sendable { case bold, italic, code, highlight, underline, marker, link, brokenLink, hidden }
    public struct Span: Equatable, Sendable { public let range: NSRange; public let style: Style }
    public struct Name: Equatable, Sendable { public let range: NSRange; public let targetId: String }

    public let spans: [Span]
    /// Apart from each other, in order.
    public let hidden: [NSRange]
    /// Each link's name, where it is drawn.
    public let links: [Name]

    /// `emphasis` is for prose: a task's title is a name, shown in places that can draw nothing. `caret`
    /// is the caret or selection, or nil with the keyboard elsewhere. `isOpen`, whether an id is known.
    public init(_ text: String, emphasis: Bool, caret: NSRange?, isOpen: (String) -> Bool) {
        let count = text.utf16.count
        let found = Links.links(text)
        var gone = [Bool](repeating: false, count: count)
        var names: [Name] = [], spans: [Span] = []
        for l in found {
            let name = NSRange(location: l.range.location + 2, length: l.label.utf16.count)
            for i in l.range.location..<NSMaxRange(l.range) where !NSLocationInRange(i, name) { gone[i] = true }
            if name.length > 0 { names.append(Name(range: name, targetId: l.targetId)) }
        }
        if emphasis {
            // Runs are looked for in what is read, where a link is its name: an id has no markers in it.
            let kept = (0..<count).filter { !gone[$0] }
            let units = Array(text.utf16)
            let body = String(decoding: kept.map { units[$0] }, as: UTF16.self)
            func stored(_ r: NSRange) -> NSRange? {
                guard r.length > 0, NSMaxRange(r) <= kept.count else { return nil }
                let from = kept[r.location], last = kept[NSMaxRange(r) - 1]
                return NSRange(location: from, length: last + 1 - from)
            }
            let runs = Markdown.runs(body)
            for run in runs {
                let open = NSRange(location: run.outer.location, length: run.inner.location - run.outer.location)
                let close = NSRange(location: NSMaxRange(run.inner), length: NSMaxRange(run.outer) - NSMaxRange(run.inner))
                for m in [open, close] { if let r = stored(m) { spans.append(Span(range: r, style: .marker)) } }
                guard let inner = stored(run.inner) else { continue }
                spans += Self.styles(run.kind).map { Span(range: inner, style: $0) }
            }
            // The caret among the letters that are read.
            func read(_ at: Int) -> Int { kept.firstIndex { $0 >= at } ?? kept.count }
            let touch = caret.map { (read($0.location), read(NSMaxRange($0))) }
            for run in Markdown.unwrapped(runs) {
                if let (a, b) = touch, run.outer.location <= b, a <= NSMaxRange(run.outer) { continue }
                for i in run.outer.location..<NSMaxRange(run.outer) where !NSLocationInRange(i, run.inner) { gone[kept[i]] = true }
            }
        }
        for name in names { spans.append(Span(range: name.range, style: isOpen(name.targetId) ? .link : .brokenLink)) }
        self.spans = spans
        links = names
        hidden = Self.ranges(of: gone)
    }

    private static func styles(_ kind: Markdown.Kind) -> [Style] {
        switch kind {
        case .code: return [.code]
        case .bold: return [.bold]
        case .italic: return [.italic]
        case .boldItalic: return [.bold, .italic]
        case .highlight: return [.highlight]
        case .underline: return [.underline]
        }
    }

    private static func ranges(of on: [Bool]) -> [NSRange] {
        var out: [NSRange] = [], from: Int?
        for i in 0...on.count {
            if i < on.count, on[i] { from = from ?? i } else if let a = from { out.append(NSRange(location: a, length: i - a)); from = nil }
        }
        return out
    }

    /// The letters that are not plain, each with all it is, in order and apart from each other. Hidden is
    /// all that a hidden one is.
    public var stretches: [Stretch] {
        let end = (spans.map(\.range) + hidden).map(NSMaxRange).max() ?? 0
        var styles = [Set<Style>](repeating: [], count: end)
        for s in spans { for i in s.range.location..<NSMaxRange(s.range) { styles[i].insert(s.style) } }
        for r in hidden { for i in r.location..<NSMaxRange(r) { styles[i] = [.hidden] } }
        var out: [Stretch] = [], from = 0
        for i in 0..<end where i + 1 == end || styles[i + 1] != styles[i] {
            if !styles[i].isEmpty { out.append(Stretch(range: NSRange(location: from, length: i + 1 - from), styles: styles[i])) }
            from = i + 1
        }
        return out
    }

    public struct Stretch: Equatable, Sendable { public let range: NSRange; public let styles: Set<Style> }

    // MARK: a line nobody is writing on

    /// Letters that look the same, one after another.
    public struct Piece: Hashable, Sendable {
        public let text: String
        public let styles: Set<Style>
        /// The task a link goes to.
        public let link: String?
        public init(_ text: String, _ styles: Set<Style>, link: String? = nil) { self.text = text; self.styles = styles; self.link = link }
    }

    /// The line as it reads when nobody is writing on it (`inlineAnnotated`): the markers taken out, and
    /// each link by the name its task has now. `title` is that name, or nil for one this phone does not
    /// know, which reads by the label in the file.
    public static func pieces(_ text: String, emphasis: Bool, title: (String) -> String?) -> [Piece] {
        // Each link stands in the line as one private-use letter, so nothing in its name is taken for a
        // marker and no marker has to be looked for inside it.
        let found = Links.links(text)
        let units = Array(text.utf16)
        var body: [UInt16] = [], linkAt: [Int: Links.Link] = [:], at = 0
        for l in found {
            body += units[at..<l.range.location]
            linkAt[body.count] = l
            body.append(0xE000)
            at = NSMaxRange(l.range)
        }
        body += units[at...]

        var styles = [Set<Style>](repeating: [], count: body.count)
        var gone = [Bool](repeating: false, count: body.count)
        if emphasis {
            for run in Markdown.unwrapped(Markdown.runs(String(decoding: body, as: UTF16.self))) {
                for i in run.outer.location..<NSMaxRange(run.outer) {
                    if NSLocationInRange(i, run.inner) { styles[i].formUnion(Self.styles(run.kind)) } else { gone[i] = true }
                }
            }
        }
        var out: [Piece] = [], run: [UInt16] = [], look: Set<Style> = []
        func end() {
            if !run.isEmpty { out.append(Piece(String(decoding: run, as: UTF16.self), look)) }
            run = []
        }
        for i in body.indices where !gone[i] {
            if let l = linkAt[i] {
                end()
                let now = title(l.targetId).map { inlinePlain($0) }
                out.append(Piece(now ?? l.label, styles[i].union([now == nil ? .brokenLink : .link]), link: l.targetId))
                continue
            }
            if styles[i] != look { end(); look = styles[i] }
            run.append(body[i])
        }
        end()
        return out
    }
}

extension Links {
    /// Where a caret or a selection that has come to `now` belongs. A caret inside a link, where only part
    /// of what is there can be seen, goes on over it the way it was going. A selection takes a link whole:
    /// with half of one deleted, the other half would be left in the file.
    public static func beside(_ now: NSRange, was: NSRange, in text: String) -> NSRange {
        let found = links(text).map(\.range)
        if now.length == 0 {
            guard let link = found.first(where: { $0.location < now.location && now.location < NSMaxRange($0) }) else { return now }
            return NSRange(location: was.location >= NSMaxRange(link) ? link.location : NSMaxRange(link), length: 0)
        }
        var from = now.location, to = NSMaxRange(now)
        for link in found where link.location < to && from < NSMaxRange(link) {
            from = min(from, link.location)
            to = max(to, NSMaxRange(link))
        }
        return NSRange(location: from, length: to - from)
    }

    /// The link that ends where the caret is: what one Backspace takes.
    public static func ending(at caret: Int, in text: String) -> NSRange? {
        links(text).map(\.range).first { NSMaxRange($0) == caret }
    }
}
