import Foundation

/// Search — `data/search/` on Android: `SearchText` (what a word is), `SearchCorpus` (everything
/// searchable, cut into words once), `SearchEngine` (what matches and what comes first) and
/// `SearchArchive`. No screen asks it yet. Every position is in UTF-16 units, as `NSRange` counts.

// MARK: - words

/// One word of a searchable string: `folded` is what a query is compared against (lower case, accents
/// off); `start` and `end` are where it sits in the string that is shown.
public struct SearchWord: Sendable {
    let folded: [UInt16]
    let start: Int
    let end: Int
    /// For each unit of `folded`, the offset just past the shown character it came from; nil when
    /// the two line up one for one.
    let ends: [Int]?

    /// Where `term` matches, as an offset into `folded`: the start of the word, or anywhere in a
    /// script that does not put spaces between words.
    func find(_ term: SearchTerm) -> Int? {
        let t = term.folded
        if t.count > folded.count { return nil }
        if !term.infix { return folded.starts(with: t) ? 0 : nil }
        return (0...(folded.count - t.count)).first { folded[$0..<($0 + t.count)].elementsEqual(t) }
    }

    /// The shown units that folded units `from..<to` came from.
    func shown(_ from: Int, _ to: Int) -> Range<Int> {
        let first = from == 0 ? start : ends.map { $0[from - 1] } ?? start + from
        let last = ends.map { $0[to - 1] } ?? start + to
        return first..<max(first, last)
    }
}

/// One word of what was typed.
public struct SearchTerm: Sendable {
    let folded: [UInt16]
    let infix: Bool
}

/// A string as it is shown, and the words in it.
public struct Searchable: Sendable {
    public let text: String
    let words: [SearchWord]
    static let empty = Searchable(text: "", words: [])

    /// Which of `terms` are found here, a bit per term.
    func mask(_ terms: [SearchTerm]) -> Int {
        let all = (1 << terms.count) - 1
        var found = 0
        for word in words {
            for (i, term) in terms.enumerated() where found & (1 << i) == 0 && word.find(term) != nil { found |= 1 << i }
            if found == all { break }
        }
        return found
    }

    /// The parts of `text` that `terms` matched: one range a word, the longest term's.
    func marks(_ terms: [SearchTerm]) -> [Range<Int>] {
        words.compactMap { word in
            var at = 0, length = 0
            for term in terms {
                if let found = word.find(term), term.folded.count > length { at = found; length = term.folded.count }
            }
            return length > 0 ? word.shown(at, at + length) : nil
        }
    }
}

public enum SearchText {
    static let maxTerms = 8

    /// `raw` as the app shows it where it cannot style anything: links as their target's current
    /// name, emphasis, highlight and underline markers gone.
    public static func shown(_ raw: String, title: (String) -> String? = { _ in nil }) -> String {
        var text = raw
        if KText.contains(text, "[[") { text = Links.plain(text, title: title) }
        if ["*", "`", "==", "<u>"].contains(where: { KText.contains(text, $0) }) { text = Markdown.plain(text) }
        return text
    }

    static func of(_ raw: String?, title: (String) -> String? = { _ in nil }) -> Searchable {
        guard let raw, !KText.isBlank(raw) else { return .empty }
        let text = KText.trim(shown(raw, title: title))
        return Searchable(text: text, words: words(text))
    }

    /// What was typed, as the distinct words in it, cut and folded exactly as the text is.
    static func terms(_ query: String) -> [SearchTerm] {
        var seen = Set<[UInt16]>(), out: [SearchTerm] = []
        for word in words(query) where seen.insert(word.folded).inserted {
            out.append(SearchTerm(folded: word.folded, infix: word.folded.contains(where: unspaced)))
            if out.count == maxTerms { break }
        }
        return out
    }

    /// Each run of letters and digits; a combining mark continues a word and never starts one.
    static func words(_ text: String) -> [SearchWord] {
        var out: [SearchWord] = []
        var folded: [UInt16] = [], ends: [Int] = []
        var start = -1, at = 0

        func flush(_ end: Int) {
            if !folded.isEmpty {
                let aligned = folded.count == end - start && ends.enumerated().allSatisfy { $0.element == start + $0.offset + 1 }
                out.append(SearchWord(folded: folded, start: start, end: end, ends: aligned ? nil : ends))
            }
            start = -1
            folded.removeAll(keepingCapacity: true)
            ends.removeAll(keepingCapacity: true)
        }

        for u in text.unicodeScalars {
            let width = u.value > 0xFFFF ? 2 : 1
            let inWord = start >= 0
            if isLetterOrDigit(u) || (inWord && isMark(u)) {
                if !inWord { start = at }
                let added = fold(u)
                if added.isEmpty {
                    // An accent that was taken off still belongs to the letter before it.
                    if !ends.isEmpty { ends[ends.count - 1] = at + width }
                } else {
                    folded += added
                    ends += repeatElement(at + width, count: added.count)
                }
            } else if inWord {
                flush(at)
            }
            at += width
        }
        if start >= 0 { flush(at) }
        return out
    }

    /// One code point: compatibility-decomposed, lower-cased, stripped of the Latin, Greek and
    /// Cyrillic accents (U+0300–U+036F). Other scripts' marks are letters in all but name.
    private static func fold(_ u: Unicode.Scalar) -> [UInt16] {
        if u.value < 0x80 {
            return [UInt16((65...90).contains(u.value) ? u.value + 32 : u.value)]
        }
        let decomposed = String(u).decomposedStringWithCompatibilityMapping
        return KText.lowercase(decomposed).utf16.compactMap { c in
            if (0x300...0x36F).contains(c) { return nil }
            return c == 0x3C2 ? 0x3C3 : c
        }
    }

    private static func isLetterOrDigit(_ u: Unicode.Scalar) -> Bool {
        switch u.properties.generalCategory {
        case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter, .decimalNumber: return true
        default: return false
        }
    }

    private static func isMark(_ u: Unicode.Scalar) -> Bool {
        switch u.properties.generalCategory {
        case .nonspacingMark, .spacingMark, .enclosingMark: return true
        default: return false
        }
    }

    private static let runTogether = try! NSRegularExpression(
        pattern: #"[\p{sc=Han}\p{sc=Hiragana}\p{sc=Katakana}\p{sc=Thai}\p{sc=Lao}\p{sc=Khmer}\p{sc=Myanmar}]"#)

    /// Whether a UTF-16 unit belongs to a script that runs its words together; half a pair does not.
    private static func unspaced(_ c: UInt16) -> Bool {
        guard c >= 0x0E00, let u = Unicode.Scalar(c) else { return false }
        return runTogether.firstMatch(in: String(u), range: NSRange(location: 0, length: 1)) != nil
    }
}

// MARK: - what there is to search

/// A row of the index as search reads it (`SearchDao.nodes`).
public struct SearchNode: Sendable {
    public var id: String, workspaceId: String, parentId: String?, type: String, title: String?, done: Bool, rank: String, updatedAt: Int64
    public init(id: String, workspaceId: String, parentId: String?, type: String, title: String?, done: Bool, rank: String, updatedAt: Int64) {
        self.id = id; self.workspaceId = workspaceId; self.parentId = parentId; self.type = type; self.title = title
        self.done = done; self.rank = rank; self.updatedAt = updatedAt
    }
}

/// One tag on one node, by name.
public struct SearchTag: Sendable {
    public var nodeId: String, name: String
    public init(nodeId: String, name: String) { self.nodeId = nodeId; self.name = name }
}

/// A finished task that has left the working set, as its archive files describe it.
public struct ArchivedEntry: Sendable {
    public var workspaceId: String
    /// The page it was archived from, which is still in the index.
    public var fromPageId: String
    public var id: String, title: String
    public var doneAt: LocalDate?
    public var labels: [String]
    /// What was written on the task's own page.
    public var lines: [String]
}

/// What a result is, which decides how it is described and where a tap on it goes.
public enum SearchKind: String, Sendable { case list = "LIST", smartList = "SMART_LIST", task = "TASK", event = "EVENT" }

/// Where a result stands, in the order results are shown.
public enum SearchState: Int, Sendable { case open, done, archived }

struct SearchLine: Sendable { let id: String?; let text: Searchable }

struct SearchDoc: Sendable {
    let id: String, workspaceId: String
    let kind: SearchKind, state: SearchState
    let updatedAt: Int64
    let title: Searchable
    let lines: [SearchLine]
    let tags: [Searchable]
    let listTitle: String?, parentTitle: String?
    /// The words of where it lives: matched, but never enough on their own.
    let context: Searchable
}

/// Everything searchable, cut into words once. A pure function of the rows it was given.
public struct SearchCorpus: Sendable {
    let docs: [SearchDoc]

    private static let lineTypes: Set<String> = [NodeType.paragraph, NodeType.heading, NodeType.bullet, NodeType.numbered]

    private static func kind(_ type: String) -> SearchKind? {
        switch type {
        case NodeType.task: return .task
        case NodeType.list: return .list
        case NodeType.smartList: return .smartList
        case NodeType.event: return .event
        default: return nil
        }
    }

    /// The rows the index holds, as `SearchDao` selects them: what opens as a page and what is
    /// written on one. A tag goes by its workspace's spelling.
    public static func build(_ index: WorkspaceIndex, archived: [ArchivedEntry] = []) -> SearchCorpus {
        var nodes: [SearchNode] = [], tags: [SearchTag] = []
        for n in index.nodes.values.sorted(by: { $0.id < $1.id }) where kind(n.type) != nil || lineTypes.contains(n.type) {
            nodes.append(SearchNode(id: n.id, workspaceId: n.workspaceId, parentId: n.parentId, type: n.type, title: n.title,
                                    done: n.done, rank: n.rank, updatedAt: n.updatedAt))
            guard n.event == nil else { continue }
            var seen = Set<String>()
            for written in n.labels {
                let row = WorkspaceWriter.labelId(workspace: n.workspaceId, name: LabelCanon.key(written))
                if let name = index.labelRows[row], seen.insert(row).inserted { tags.append(SearchTag(nodeId: n.id, name: name)) }
            }
        }
        return build(nodes, tags: tags, archived: archived)
    }

    public static func build(_ nodes: [SearchNode], tags: [SearchTag] = [], archived: [ArchivedEntry] = []) -> SearchCorpus {
        var byId: [String: SearchNode] = [:]
        for n in nodes { byId[n.id] = n }
        // A link is shown, and found, by what its target is called now.
        let title: (String) -> String? = { id in byId[id]?.title.flatMap { KText.isBlank($0) ? nil : $0 } }

        var linesOf: [String: [SearchNode]] = [:]
        for n in nodes {
            if let parent = n.parentId, lineTypes.contains(n.type), !KText.isBlank(n.title ?? "") { linesOf[parent, default: []].append(n) }
        }
        var tagsOf: [String: [String]] = [:]
        for t in tags { tagsOf[t.nodeId, default: []].append(t.name) }

        struct Place { let list: String?, parent: String?, words: Searchable }
        var places: [String: Place] = [:]
        func name(_ node: SearchNode) -> String? {
            node.title.flatMap { KText.isBlank($0) ? nil : KText.trim(SearchText.shown($0, title: title)) }
        }
        // The task whose page this is, and the list above them both, up to twelve levels.
        func place(_ pageId: String?) -> Place {
            guard let pageId else { return Place(list: nil, parent: nil, words: .empty) }
            if let known = places[pageId] { return known }
            let page = byId[pageId]
            let parent = page.flatMap { $0.type == NodeType.task || $0.type == NodeType.event ? $0 : nil }
            var at = page, depth = 0
            while let node = at, node.type != NodeType.list, depth < 12 {
                at = node.parentId.flatMap { byId[$0] }
                depth += 1
            }
            let list = at.flatMap { $0.type == NodeType.list ? name($0) : nil }
            let parentName = parent.flatMap(name)
            let words = [list, parentName].compactMap { $0 }.joined(separator: " ")
            let found = Place(list: list, parent: parentName, words: words.isEmpty ? .empty : SearchText.of(words))
            places[pageId] = found
            return found
        }

        var docs: [SearchDoc] = []
        for n in nodes {
            guard let kind = kind(n.type) else { continue }
            let written = (linesOf[n.id] ?? []).sorted { $0.rank.utf16.lexicographicallyPrecedes($1.rank.utf16) }
            // Nothing to be found by: a sitting, usually.
            if KText.isBlank(n.title ?? ""), written.isEmpty { continue }
            let at = place(n.parentId)
            docs.append(SearchDoc(
                id: n.id, workspaceId: n.workspaceId, kind: kind, state: kind == .task && n.done ? .done : .open,
                // The later of the page it is written on and its own page.
                updatedAt: max(n.updatedAt, written.map(\.updatedAt).max() ?? 0),
                title: SearchText.of(n.title, title: title),
                lines: written.map { SearchLine(id: $0.id, text: SearchText.of($0.title, title: title)) },
                tags: (tagsOf[n.id] ?? []).map { SearchText.of($0) },
                listTitle: at.list, parentTitle: at.parent, context: at.words))
        }

        for (i, a) in archived.enumerated() {
            let from = byId[a.fromPageId]
            let at = place(a.fromPageId)
            docs.append(SearchDoc(
                id: a.id.isEmpty ? "\(a.fromPageId)~archived~\(i)" : a.id,
                workspaceId: a.workspaceId.isEmpty ? from?.workspaceId ?? "" : a.workspaceId,
                kind: .task, state: .archived,
                updatedAt: a.doneAt.map { Int64($0.epochDay) * 86_400_000 } ?? 0,
                title: SearchText.of(a.title, title: title),
                lines: a.lines.filter { !KText.isBlank($0) }.map { SearchLine(id: nil, text: SearchText.of($0, title: title)) },
                tags: a.labels.map { SearchText.of($0) },
                listTitle: at.list, parentTitle: at.parent, context: at.words))
        }
        return SearchCorpus(docs: docs)
    }
}

// MARK: - matching and ranking

/// The line a content match was found on, cut down to the part round the match.
public struct SearchSnippet: Sendable {
    public var text: String
    public var marks: [Range<Int>]
    /// The line's node, or nil for a tag or an archived line.
    public var lineId: String?
}

/// One result, ready to draw.
public struct SearchHit: Sendable, Identifiable {
    public var id: String, workspaceId: String
    public var kind: SearchKind, state: SearchState
    public var title: String
    public var titleMarks: [Range<Int>]
    /// Present when the title alone did not account for the query.
    public var snippet: SearchSnippet?
    public var listTitle: String?, parentTitle: String?
    public var updatedAt: Int64

    /// Where this is, as the parts of one quiet line. `workspaceNames` is empty while only one
    /// workspace is open; a smart list lives in none.
    public func place(_ workspaceNames: [String: String]) -> [String] {
        let workspace = workspaceNames[workspaceId].flatMap { KText.isBlank($0) ? nil : $0 }
        switch kind {
        case .list: return ["List"] + [workspace].compactMap { $0 }
        case .smartList: return ["Smart list"]
        case .task, .event: return [workspace, listTitle, parentTitle].compactMap { $0 }
        }
    }
}

public struct SearchResults: Sendable {
    public var query: String
    /// The best of them, in order, at most the limit asked for.
    public var hits: [SearchHit]
    /// How many matched in all.
    public var total: Int
    public var truncated: Bool { total > hits.count }
}

extension SearchText {
    /// Whether there is anything here to look for: punctuation alone is not a question, and the
    /// screen goes on showing what an empty field shows.
    public static func asks(_ query: String) -> Bool { !terms(query).isEmpty }

    /// `text` cut where its marks begin and end, for drawing the marked parts by weight. Marks are
    /// UTF-16 ranges; one that runs outside the text is clipped, and one that overlaps the last is
    /// read from where the last ended.
    public static func pieces(_ text: String, _ marks: [Range<Int>]) -> [(text: String, marked: Bool)] {
        let units = Array(text.utf16)
        var out: [(text: String, marked: Bool)] = []
        var at = 0
        func add(_ to: Int, _ marked: Bool) {
            guard to > at else { return }
            out.append((String(decoding: units[at..<to], as: UTF16.self), marked))
            at = to
        }
        for mark in marks.sorted(by: { $0.lowerBound < $1.lowerBound }) {
            add(min(max(mark.lowerBound, 0), units.count), false)
            add(min(mark.upperBound, units.count), true)
        }
        add(units.count, false)
        return out
    }
}

/// The last few things searched for — `ui/search/RecentSearches.kt`. Kept on the device, not in a
/// workspace: what you went looking for is about you, not about the work.
public enum RecentSearches {
    public static let kept = 6

    /// `recent` with `query` at the front: one entry a search, whatever its capitals.
    public static func remember(_ recent: [String], _ query: String) -> [String] {
        let q = KText.trim(query.replacingOccurrences(of: "\n", with: " "))
        if q.isEmpty { return recent }
        return Array(([q] + recent.filter { !KText.sameIgnoringCase($0, q) }).prefix(kept))
    }
}

/// Every word typed has to be found, each at the start of some word, anywhere in the thing — its
/// title, its lines, its tags, or (for the rest) where it lives. Open comes before done before
/// archived; then how it matched, in six coarse steps; then what changed last.
public enum SearchEngine {
    /// More results than this is a query that needs another word.
    public static let limit = 50

    private enum Step: Int { case wholeTitle, titleStart, inTitle, titleAndPlace, oneLine, spread }
    private struct Match { let doc: SearchDoc; let step: Step; let line: Int?; let byTag: Bool }

    /// `abandoned` is asked every few hundred documents, so a query that has been typed past stops
    /// costing anything; an abandoned search finds nothing.
    public static func search(_ corpus: SearchCorpus, _ query: String, limit: Int = limit,
                              abandoned: () -> Bool = { false }) -> SearchResults {
        let terms = SearchText.terms(query)
        if terms.isEmpty { return SearchResults(query: query, hits: [], total: 0) }
        let all = (1 << terms.count) - 1
        var matches: [Match] = []
        for (i, doc) in corpus.docs.enumerated() {
            if i & 0xFF == 0xFF, abandoned() { return SearchResults(query: query, hits: [], total: 0) }
            if let m = match(doc, terms, all) { matches.append(m) }
        }
        matches.sort(by: before)
        return SearchResults(query: query, hits: matches.prefix(max(0, limit)).map { hit($0, terms) }, total: matches.count)
    }

    private static func before(_ a: Match, _ b: Match) -> Bool {
        if a.doc.state != b.doc.state { return a.doc.state.rawValue < b.doc.state.rawValue }
        if a.step != b.step { return a.step.rawValue < b.step.rawValue }
        if a.doc.updatedAt != b.doc.updatedAt { return a.doc.updatedAt > b.doc.updatedAt }
        // Past here nothing is being decided; the order only has to be Android's.
        let x = a.doc.title.text.utf16, y = b.doc.title.text.utf16
        if x.count != y.count { return x.count < y.count }
        if !x.elementsEqual(y) { return x.lexicographicallyPrecedes(y) }
        return a.doc.id.utf16.lexicographicallyPrecedes(b.doc.id.utf16)
    }

    private static func match(_ doc: SearchDoc, _ terms: [SearchTerm], _ all: Int) -> Match? {
        let inTitle = doc.title.mask(terms)
        if inTitle == all {
            let words = doc.title.words
            let step: Step = words.allSatisfy { w in terms.contains { w.find($0) != nil } } ? .wholeTitle
                : terms.contains { words[0].find($0) != nil } ? .titleStart : .inTitle
            return Match(doc: doc, step: step, line: nil, byTag: false)
        }

        let rest = all & ~inTitle
        var inLines = 0, best: Int?, bestMask = 0
        for (i, line) in doc.lines.enumerated() {
            let m = line.text.mask(terms)
            if m == 0 { continue }
            inLines |= m
            // The line that answers the most of what the title did not; the first such wins.
            if best == nil || (m & rest).nonzeroBitCount > (bestMask & rest).nonzeroBitCount { best = i; bestMask = m }
        }
        let inTags = doc.tags.reduce(0) { $0 | $1.mask(terms) }

        let own = inTitle | inLines | inTags
        if own == 0 { return nil }
        let inPlace = doc.context.mask(terms) & rest
        if own | inPlace != all { return nil }

        // Everything the title lacked is answered by where it lives: still a title match.
        if inTitle != 0, rest & ~inPlace == 0 { return Match(doc: doc, step: .titleAndPlace, line: nil, byTag: false) }
        // A line is shown if one says anything the title did not; failing that it was the tags.
        let useLine = best != nil && bestMask & rest != 0
        let shownMask = useLine ? bestMask : inTags
        let step: Step = inTitle | shownMask | inPlace == all ? .oneLine : .spread
        return Match(doc: doc, step: step, line: useLine ? best : nil, byTag: !useLine)
    }

    private static func hit(_ m: Match, _ terms: [SearchTerm]) -> SearchHit {
        let doc = m.doc
        var snippet: SearchSnippet?
        if let i = m.line {
            let line = doc.lines[i]
            snippet = around(line.text.text, line.text.marks(terms), line.id)
        } else if m.byTag {
            snippet = tagSnippet(doc, terms)
        }
        return SearchHit(id: doc.id, workspaceId: doc.workspaceId, kind: doc.kind, state: doc.state, title: doc.title.text,
                         titleMarks: doc.title.marks(terms), snippet: snippet, listTitle: doc.listTitle,
                         parentTitle: doc.parentTitle, updatedAt: doc.updatedAt)
    }

    /// A task found by its tags: the tags, written the way they are typed.
    private static func tagSnippet(_ doc: SearchDoc, _ terms: [SearchTerm]) -> SearchSnippet? {
        if doc.tags.isEmpty { return nil }
        var text: [UInt16] = [], marks: [Range<Int>] = []
        for tag in doc.tags {
            if !text.isEmpty { text.append(0x20) }
            text.append(0x23)
            let offset = text.count
            text += tag.text.utf16
            marks += tag.marks(terms).map { ($0.lowerBound + offset)..<($0.upperBound + offset) }
        }
        return SearchSnippet(text: String(decoding: text, as: UTF16.self), marks: marks, lineId: nil)
    }

    /// How much of a line is kept before its first match, and how much in all.
    private static let lead = 24, snippetMax = 160

    /// `text` cut to the part round its first match, landing on a word boundary.
    static func around(_ text: String, _ marks: [Range<Int>], _ lineId: String?) -> SearchSnippet {
        let units = Array(text.utf16)
        let first = marks.first?.lowerBound ?? 0
        var from = 0
        if first > lead {
            from = first - lead
            if let space = units[from...].firstIndex(of: 0x20), space < first { from = space + 1 } else { from = first }
        }
        var to = min(units.count, from + snippetMax)
        if to < units.count, to > from, UTF16.isLeadSurrogate(units[to - 1]) { to -= 1 }
        let head = from > 0 ? "…" : "", tail = to < units.count ? "…" : ""
        let shift = head.utf16.count - from
        let kept = marks.compactMap { r -> Range<Int>? in
            if r.lowerBound < from || r.lowerBound >= to { return nil }
            return (r.lowerBound + shift)..<(min(r.upperBound, to) + shift)
        }
        return SearchSnippet(text: head + String(decoding: units[from..<to], as: UTF16.self) + tail, marks: kept, lineId: lineId)
    }
}

// MARK: - the archive

/// What a workspace has archived, read from its files: out of the index, still findable. Asked when
/// the search screen opens, not on every keystroke, and off the main thread.
public enum SearchArchive {
    public static func read(_ store: WorkspaceStore) -> [ArchivedEntry] {
        store.archivedPageIds().flatMap { pageId in
            store.readArchivedLines(pageId).compactMap { line -> ArchivedEntry? in
                guard case let .task(task) = PageCodec.decodeBlock(line) else { return nil }
                return ArchivedEntry(workspaceId: store.id, fromPageId: pageId, id: task.id, title: task.title, doneAt: task.doneAt,
                                     labels: task.labels, lines: task.id.isEmpty ? [] : pageLines(store, task.id))
            }
        }
    }

    /// The words on an archived task's own page, its subtasks' names among them.
    private static func pageLines(_ store: WorkspaceStore, _ taskId: String) -> [String] {
        guard let data = try? Data(contentsOf: store.archivedPageFile(taskId)) else { return [] }
        return PageCodec.decode(WorkspaceStore.decodeText(data)).blocks.compactMap { block in
            switch block {
            case let .task(t): return t.title
            case let .event(e): return e.title
            default: return lineTypes.contains(block.nodeType) ? block.text : nil
            }
        }
    }

    private static let lineTypes: Set<String> = [NodeType.paragraph, NodeType.heading, NodeType.bullet, NodeType.numbered]
}
