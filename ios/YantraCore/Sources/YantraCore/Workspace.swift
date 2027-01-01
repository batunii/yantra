import Foundation

// MARK: - meta files

/// `.yantra/manifest.json` — `data class Manifest` in `WorkspaceStore.kt`.
///
/// **Every field at its default is left out**, `formatVersion` included, because that is what
/// `encodeDefaults = false` does: a current manifest is `{"name":…,"createdAt":…}` and nothing
/// else, and a missing `formatVersion` reads as 2. That makes the version gate unable to fire for
/// version 2 — an older Android build, whose default was 1, reads the same missing key as 1 — and
/// matching it is still right: a manifest that says `"formatVersion":2` is a byte Android would
/// rewrite. Only a version above 2 is ever written out, and that is the one the gate is for.
public struct Manifest: Codable, Equatable, Sendable {
    public var formatVersion: Int = WorkspaceStore.formatVersion
    public var name: String
    public var createdAt: Int64
    /// Bumped when history is rewritten, so other devices know to reclone rather than merge.
    public var epoch: Int = 1
    /// Days a finished task stays before it is archived. Zero is never.
    public var archiveAfterDays: Int = 0
    enum CodingKeys: String, CodingKey { case formatVersion, name, createdAt, epoch, archiveAfterDays = "archive_after_days" }
    public init(formatVersion: Int = WorkspaceStore.formatVersion, name: String, createdAt: Int64, epoch: Int = 1, archiveAfterDays: Int = 0) {
        self.formatVersion = formatVersion; self.name = name; self.createdAt = createdAt; self.epoch = epoch; self.archiveAfterDays = archiveAfterDays
    }
    public init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        formatVersion = try c.decodeIfPresent(Int.self, forKey: .formatVersion) ?? WorkspaceStore.formatVersion
        name = try c.decode(String.self, forKey: .name)
        createdAt = try c.decode(Int64.self, forKey: .createdAt)
        epoch = try c.decodeIfPresent(Int.self, forKey: .epoch) ?? 1
        archiveAfterDays = try c.decodeIfPresent(Int.self, forKey: .archiveAfterDays) ?? 0
    }
    public func encode(to e: Encoder) throws {
        var c = e.container(keyedBy: CodingKeys.self)
        if formatVersion != WorkspaceStore.formatVersion { try c.encode(formatVersion, forKey: .formatVersion) }
        try c.encode(name, forKey: .name)
        try c.encode(createdAt, forKey: .createdAt)
        if epoch != 1 { try c.encode(epoch, forKey: .epoch) }
        if archiveAfterDays != 0 { try c.encode(archiveAfterDays, forKey: .archiveAfterDays) }
    }
    /// The bytes Kotlin writes: this key order, defaults omitted, no trailing newline.
    public func compact() -> String { KotlinJSON.encode(self) }
    /// False when the repository was written by a newer app than this one.
    public var readable: Bool { formatVersion <= WorkspaceStore.formatVersion }
}

public struct PropertyDef: Codable, Equatable, Sendable {
    public var id: String, name: String, kind: String, config: String?
    public init(id: String, name: String, kind: String, config: String? = nil) { self.id = id; self.name = name; self.kind = kind; self.config = config }
}

/// One choice a select property offers.
public struct SelectOption: Codable, Equatable, Sendable {
    public var name: String
    /// ARGB, as both apps store it. Optional: an option is allowed to be just a word.
    public var color: Int64?
    public init(name: String, color: Int64? = nil) { self.name = name; self.color = color }
}

/// The options a select property holds, as stored in `PropertyDef.config`.
public struct SelectConfig: Codable, Equatable, Sendable {
    public var options: [SelectOption]
    public init(options: [SelectOption] = []) { self.options = options }
    enum CodingKeys: String, CodingKey { case options }
    public init(from d: Decoder) throws {
        options = try d.container(keyedBy: CodingKeys.self).decodeIfPresent([SelectOption].self, forKey: .options) ?? []
    }
    /// `options = emptyList()` is the default, so an empty one is not written — `{}`.
    public func encode(to e: Encoder) throws {
        var c = e.container(keyedBy: CodingKeys.self)
        if !options.isEmpty { try c.encode(options, forKey: .options) }
    }
}

public extension PropertyDef {
    /// The select options this def declares — empty for any other kind, and empty rather than a
    /// throw for config that will not decode. A malformed registry entry should cost you a picker
    /// with nothing in it, not the screen that draws it.
    var selectConfig: SelectConfig {
        config.flatMap { FilterJSON.decode(SelectConfig.self, $0) } ?? SelectConfig()
    }

    func optionColor(_ name: String) -> Int64? {
        selectConfig.options.first { $0.name == name }?.color
    }
}

public struct LabelDef: Codable, Equatable, Sendable {
    public var id: String, name: String, color: Int64?
    public init(id: String, name: String, color: Int64? = nil) { self.id = id; self.name = name; self.color = color }
}

public struct SmartListDef: Codable, Equatable, Sendable {
    public var nodeId: String
    public var scopeRootId: String?
    public var filterJson: String
    public var sortJson: String?
    public var homeParentId: String?
    public var applyOnCreateJson: String?
    public init(nodeId: String, scopeRootId: String? = nil, filterJson: String, sortJson: String? = nil, homeParentId: String? = nil, applyOnCreateJson: String? = nil) {
        self.nodeId = nodeId; self.scopeRootId = scopeRootId; self.filterJson = filterJson; self.sortJson = sortJson
        self.homeParentId = homeParentId; self.applyOnCreateJson = applyOnCreateJson
    }
    /// Never nil — a rule that cannot be read is "every task", as on Android (`parseFilter`).
    public var filter: Filter? { parseFilter(filterJson) }
    public var sort: [SortSpec] { sortJson.flatMap { FilterJSON.decode([SortSpec].self, $0) } ?? [] }
    public var applyOnCreate: [ApplyOnCreate] { applyOnCreateJson.flatMap { FilterJSON.decode([ApplyOnCreate].self, $0) } ?? [] }
}

// MARK: - the store

/// The on-disk shape of a workspace — `GIT_WORKSPACES_PLAN.md` §2. Plain files in a plain
/// directory; knows nothing about git or an index. Every write is temp-file plus rename.
public final class WorkspaceStore: @unchecked Sendable {
    /// The newest workspace format this build reads and writes.
    public static let formatVersion = 2
    public static let manifestPath = ".yantra/manifest.json"
    public static let focusDir = "focus", legacyFocusDir = "pomodoro"

    public let root: URL
    public let id: String
    private let fm = FileManager.default

    public init(root: URL, id: String = "") { self.root = root; self.id = id }

    var metaDir: URL { root.appendingPathComponent(".yantra") }
    var pagesDir: URL { root.appendingPathComponent("pages") }
    var manifestFile: URL { metaDir.appendingPathComponent("manifest.json") }
    var labelsFile: URL { metaDir.appendingPathComponent("meta/labels.json") }
    var propsFile: URL { metaDir.appendingPathComponent("meta/properties.json") }
    var smartDir: URL { metaDir.appendingPathComponent("meta/smartlists") }

    public var exists: Bool { fm.fileExists(atPath: manifestFile.path) }

    // MARK: lifecycle

    /// What a workspace's `.gitignore` must say — `WorkspaceStore.GITIGNORE`.
    ///
    /// One entry, the suffix every atomic write uses on its way to the real name, and a comment
    /// because the file is in the repository and somebody reading it on GitHub should not have to
    /// guess what `*.tmp` is doing there. A walk of the directory in the half-second a page spends
    /// as `<name>.tmp` is how Android's sync once died with ENOENT on a file that was never an edit.
    public static let gitignore = ["# Half-written files, mid-rename. Never a real edit.", "*.tmp"]

    /// Lays out an empty workspace: the directories, `.gitignore`, the manifest, the built-in
    /// properties and an empty label registry. Seeds **no** content — that is gated on this having
    /// just happened, never on an index being empty, or every clone would scaffold a second Inbox.
    public func scaffold(name: String, now: Int64) {
        try? fm.createDirectory(at: pagesDir, withIntermediateDirectories: true)
        try? fm.createDirectory(at: smartDir, withIntermediateDirectories: true)
        ensureGitignore()
        writeManifest(Manifest(name: name, createdAt: now))
        writeProperties(Self.builtInProperties())
        writeLabels([])
    }

    /// `Workspaces.open`: scaffold a directory that is new, and bring one that is not up to date
    /// with what this build writes — the built-in fields added since it was made, the manifest's
    /// format version, the `.gitignore`. Returns true if it scaffolded, which is when a starter set may
    /// be put in it.
    ///
    /// Pages with no manifest are somebody's workspace that has lost one file. It gets that, and is not
    /// started again: a second Inbox and an empty `labels.json` would go to everybody.
    @discardableResult
    public func open(name: String, now: Int64) -> Bool {
        if !exists {
            if !hasPages { scaffold(name: name, now: now); return true }
            WorkspaceLock(root: root).withLock { if !exists { writeManifest(Manifest(name: name, createdAt: now)) } }
        }
        upkeep()
        return false
    }

    /// Whether there is anything in `pages/`, or it cannot be looked at.
    var hasPages: Bool {
        fm.fileExists(atPath: pagesDir.path) && (try? fm.contentsOfDirectory(atPath: pagesDir.path))?.isEmpty != true
    }

    /// The four catch-ups Android runs every time it opens an existing workspace. Each writes only
    /// when something is missing, so an up-to-date workspace is not touched.
    ///
    /// Under the workspace lock: this runs from the app, the widgets and the intents whenever they
    /// open the workspaces, and a registry read before a sync swapped in another and written after
    /// would undo what arrived. Never call it with the lock held.
    public func upkeep() {
        WorkspaceLock(root: root).withLock {
            _ = ensureBuiltInProperties()
            _ = upgradeFormat()
            _ = ensureGitignore()
            _ = mergeDuplicateLabels()
        }
    }

    /// A registry that says one name twice is put right (`LabelRegistry`). Once: a clean one is not
    /// written.
    @discardableResult
    public func mergeDuplicateLabels() -> Bool {
        guard !isReadOnly, let merged = LabelRegistry.merged(workspaceId: id, readLabels()) else { return false }
        writeLabels(merged)
        return true
    }

    /// Appends whichever `gitignore` lines are missing (compared trimmed), and says whether it wrote.
    ///
    /// Appends rather than replaces: the file is in the repository, so it is the user's to add to.
    /// Rewritten as `lines.joinToString("\n", postfix = "\n")`, which also normalises the trailing
    /// newline exactly as Android does — and, like Android's, this write is not refused on a
    /// workspace from a newer build.
    @discardableResult
    public func ensureGitignore() -> Bool {
        let f = root.appendingPathComponent(".gitignore")
        let lines = (try? Data(contentsOf: f)).map { KText.readLines(Self.decodeText($0)) } ?? []
        let missing = Self.gitignore.filter { want in !lines.contains { KText.same(KText.trim($0), want) } }
        if missing.isEmpty { return false }
        try? fm.createDirectory(at: root, withIntermediateDirectories: true)
        try? Data(((lines + missing).joined(separator: "\n") + "\n").utf8).write(to: f)
        return true
    }

    /// The fixed fields every workspace has, and the only defs the app writes — `builtInProperties`.
    ///
    /// Priority carries its option colours in `config`, encoded the way Kotlin encodes a
    /// `SelectConfig`: High `0xFFFF4A1F`, Medium `0xFFFFB020`, Low `0xFF4A90D9`. (This used to be a
    /// hand-typed string whose High was `4294986271` — `0x1_0000_4A1F`, a number with a bit above the
    /// alpha byte and no red in it, written into every workspace iOS scaffolded.)
    public static func builtInProperties() -> [PropertyDef] {
        let cfg = FilterJSON.encode(SelectConfig(options: [
            SelectOption(name: "High", color: 0xFFFF_4A1F),
            SelectOption(name: "Medium", color: 0xFFFF_B020),
            SelectOption(name: "Low", color: 0xFF4A_90D9),
        ]))
        return [
            PropertyDef(id: BuiltIns.priority, name: "Priority", kind: "select", config: cfg),
            PropertyDef(id: BuiltIns.due, name: "Due", kind: "date"),
            PropertyDef(id: BuiltIns.deadline, name: "Deadline", kind: "date"),
            PropertyDef(id: BuiltIns.assignee, name: "Assignee", kind: "text"),
        ]
    }

    /// Adds any built-in this workspace's `properties.json` is missing, at the end. True if it wrote.
    ///
    /// Existing entries are left exactly as they are, including any a newer build wrote and this
    /// one does not recognise. Nothing here overwrites; it only fills gaps.
    @discardableResult
    public func ensureBuiltInProperties() -> Bool {
        let have = readProperties()
        let known = Set(have.map(\.id))
        let missing = Self.builtInProperties().filter { !known.contains($0.id) }
        if missing.isEmpty { return false }
        writeProperties(have + missing)
        return true
    }

    /// Stamps an older workspace up to the current format. True if it wrote. Because the current
    /// version is the default, the rewritten manifest carries no `formatVersion` at all.
    @discardableResult
    public func upgradeFormat() -> Bool {
        guard var m = readManifest(), m.formatVersion < Self.formatVersion else { return false }
        m.formatVersion = Self.formatVersion
        writeManifest(m)
        return true
    }

    // manifest
    public func readManifest() -> Manifest? {
        guard let d = try? Data(contentsOf: manifestFile) else { return nil }
        return try? JSONDecoder().decode(Manifest.self, from: d)
    }
    public func saveManifest(_ m: Manifest) throws { try write(manifestFile, Data(m.compact().utf8)) }
    public func writeManifest(_ m: Manifest) { try? saveManifest(m) }
    /// True when the files were written by a newer build than this one — `isAhead`. An unreadable or
    /// absent manifest is the current version, not version zero: a workspace we cannot identify is
    /// not a workspace from the future.
    public var isReadOnly: Bool { readManifest().map { !$0.readable } ?? false }

    // pages
    /// An id is a file name, and it comes from files anybody sharing the repository can write. One that
    /// is a path (`../../other/pages/x`) would reach outside its directory, so it names nothing:
    /// reads find no file there, and writes and deletes do nothing. An empty id would name the
    /// hidden file `.md` and is refused too, and so are a control character and a name too long to
    /// be a file. Android's `WorkspaceStore.isFileName` applies the same rule, and both answer
    /// `conformance/ids/file-names.json` alike.
    ///
    /// Asked of the scalars, as a path is read: to `contains("/")` a slash with an accent on it is
    /// another character.
    static func isFileName(_ id: String) -> Bool {
        let scalars = Array(id.unicodeScalars)
        return !scalars.isEmpty && id.utf8.count <= longestId
            && !scalars.contains { $0 == "/" || $0.properties.generalCategory == .control }
            && !zip(scalars, scalars.dropFirst()).contains { $0 == "." && $1 == "." }
    }
    /// A file name may be 255 bytes, and the longest thing added to an id is `.json.tmp`.
    private static let longestId = 240
    private static let nowhere = URL(fileURLWithPath: "/dev/null/yantra-refused-id")
    private func file(_ dir: URL, _ id: String, _ ext: String) -> URL {
        Self.isFileName(id) ? dir.appendingPathComponent("\(id).\(ext)") : Self.nowhere
    }

    public func pageFile(_ id: String) -> URL { file(pagesDir, id, "md") }
    public func readPage(_ id: String) -> PageDoc? {
        guard let d = try? Data(contentsOf: pageFile(id)) else { return nil }
        var page = PageCodec.decode(Self.decodeText(d))
        // A page is written to the file its `id:` names; one that names a path goes back where it was.
        if !Self.isFileName(page.id) { page.id = id }
        return page
    }

    /// `File.readText()`: UTF-8, a malformed sequence becoming U+FFFD rather than the whole file
    /// becoming nothing, and a BOM kept as the character it is (so, as on Android, a file that
    /// starts with one has no frontmatter). `String(contentsOf:encoding:)` returned nil for a single
    /// bad byte, which made the page vanish from the index while Android went on showing it.
    public static func decodeText(_ d: Data) -> String { String(decoding: d, as: UTF8.self) }

    /// Every page directly inside `pages/`, sorted by file name so two devices index in one order.
    public func readPages() -> [PageDoc] { pageNames().compactMap(readPage) }
    /// The same, or nil when one of them is there and cannot be read.
    func everyPage() -> [PageDoc]? {
        var pages: [PageDoc] = []
        for name in pageNames() where Self.isFileName(name) {
            guard let page = readPage(name) else { Self.leftUndone("pages/\(name).md"); return nil }
            pages.append(page)
        }
        return pages
    }

    /// Told the file that could not be read, when something was not done because of it: finished tasks
    /// stay on their lists, and what a deleted line owned stays on the disk. The app writes it down.
    public static var leftUndone: (String) -> Void = { _ in }

    /// The drawings that archived pages show, or nil when one of those cannot be read. A task that was
    /// archived here and written on by another phone has a page in both places.
    func inkOnArchivedPages() -> Set<String>? {
        let dir = archiveDir.appendingPathComponent("pages")
        if !fm.fileExists(atPath: dir.path) { return [] }
        guard let names = try? fm.contentsOfDirectory(atPath: dir.path) else { return nil }
        var ink = Set<String>()
        for name in names where name.hasSuffix(".md") {
            guard let data = try? Data(contentsOf: dir.appendingPathComponent(name)) else { return nil }
            for case let .ink(id, _, _) in PageCodec.decode(Self.decodeText(data)).blocks { ink.insert(id) }
        }
        return ink
    }
    private func pageNames() -> [String] {
        let names = ((try? fm.contentsOfDirectory(atPath: pagesDir.path)) ?? []).filter { name in
            var dir: ObjCBool = false
            return name.hasSuffix(".md") && fm.fileExists(atPath: pagesDir.appendingPathComponent(name).path, isDirectory: &dir) && !dir.boolValue
        }.sorted { Array($0.utf16).lexicographicallyPrecedes(Array($1.utf16)) }
        return names.map { String($0.dropLast(3)) }
    }
    /// The page `id` names, when its file says it is that page: one that can be written back.
    ///
    /// A file copied or edited by hand, or by whoever shares the repository, can carry the `id:` of
    /// another page. `savePage` writes to the file the page's own id names, so saving this one would
    /// write over the other. It is shown, and left for a person to put right: nothing is written to
    /// it, and the lines on it are not looked for on the page it claims to be.
    func ownPage(_ id: String) -> PageDoc? { readPage(id).flatMap { $0.id == id ? $0 : nil } }
    func ownPages() -> [PageDoc] { pageNames().compactMap(ownPage) }

    public func savePage(_ page: PageDoc) throws { try write(pageFile(page.id), Data(PageCodec.encode(page).utf8)) }
    public func writePage(_ page: PageDoc) { try? savePage(page) }

    /// Removes a page, and, if it was a smart list, its definition, with everything its lines own.
    public func deletePage(_ id: String) { drop([], page: id) }

    /// Deletes what lines that have just gone from their pages owned: a task's page, an event's, which
    /// holds its notes, everything on those in turn, and the strokes and pictures. Returns the ids that
    /// no line has any more.
    @discardableResult
    func dropFiles(of lines: [Block]) -> Set<String> { drop(lines, page: nil) }

    /// Whether a line with this id can own the page of that name: a task's or an event's. A list, a
    /// group and a smart list stand by themselves, whatever id somebody wrote on a line.
    static func canBelongToALine(_ page: PageDoc) -> Bool { [NodeType.task, NodeType.event, ""].contains(page.type) }

    /// **An id on a line is only a claim.** Anybody who shares the repository can write one, and a line
    /// copied by hand or by a move that stopped has the same one as another. So a page goes with the
    /// lines that have gone when it is of a kind a line can own and no line that stays has its id.
    /// While some page cannot be read nobody can say that, and what the lines owned is left.
    ///
    /// Sidecars are named after the *ink block*, not after the page, so deleting only `<page>.ink`
    /// would leave every stroke on disk with nothing referring to it.
    @discardableResult
    private func drop(_ lines: [Block], page root: String?) -> Set<String> {
        if isReadOnly { return [] }
        var pages: [String: PageDoc] = [:], all = true
        for name in pageNames() where Self.isFileName(name) {
            if let page = readPage(name) { pages[name] = page } else { all = false; Self.leftUndone("pages/\(name).md") }
        }
        func owned(_ blocks: [Block]) -> [String] {
            blocks.compactMap { b in if case .ink = b { return nil }; return WorkspaceWriter.ownName(b) }
        }

        var going = Set<String>(), staying = Set<String>(), kept = Set<String>()
        repeat {
            // What can be reached from the lines, a page being visited once: a malformed workspace can
            // name one as its own descendant. What a file says another page holds is that page's.
            going = []
            var next: [String] = all ? owned(lines) : []
            if let root {
                going.insert(root)
                if all, let page = pages[root], page.id == root { next += owned(page.blocks) }
            }
            while let id = next.popLast() {
                guard !kept.contains(id), let page = pages[id], Self.canBelongToALine(page), going.insert(id).inserted else { continue }
                if page.id == id { next += owned(page.blocks) }
            }
            staying = []
            for (id, page) in pages where !going.contains(id) {
                for line in page.blocks { if let name = WorkspaceWriter.ownName(line) { staying.insert(name) } }
            }
            var claimed: Set<String> = going.intersection(staying)
            if let root { claimed.remove(root) }
            kept.formUnion(claimed)
            if claimed.isEmpty { break }
        } while true

        var gone: [Block] = lines
        for id in going.sorted() { if let page = pages[id], page.id == id { gone += page.blocks } }
        var ink = going
        for case let .ink(id, _, _) in gone where all && !staying.contains(id) { ink.insert(id) }
        ink = ink.filter { fm.fileExists(atPath: inkFile($0).path) }
        if !ink.isEmpty, let shown = inkOnArchivedPages() {
            for id in ink where !shown.contains(id) { try? fm.removeItem(at: inkFile(id)) }
        }
        for id in going {
            try? fm.removeItem(at: pageFile(id))
            deleteSmartList(id)
        }
        // After the pages, so a line that is going does not count as still naming its picture.
        deleteUnnamedPictures(gone.compactMap(\.picture))
        return all ? Set(owned(lines)).subtracting(staying) : []
    }

    /// Deletes the files of pictures whose lines have gone, unless some other line, live or archived,
    /// still names one — a copied picture item is a second line for the same file.
    ///
    /// Android deletes a picture line's file (`WorkspaceWriter.removeBlock`) and leaves a picture
    /// item's where it is; taking an item's too, once nothing names it, is this build's own.
    public func deleteUnnamedPictures(_ uris: [String]) {
        if isReadOnly { return }
        // An id is a file name. One with a path in it came from a page nobody here wrote.
        // A page that is there and cannot be read may name any of them, so then none goes.
        let ids = uris.map(pictureId).filter { !$0.contains("/") && fm.fileExists(atPath: imageFile($0).path) }
        if ids.isEmpty { return }
        var named = Set<String>()
        for dir in [pagesDir, archiveDir, archiveDir.appendingPathComponent("pages")] {
            for name in (try? fm.contentsOfDirectory(atPath: dir.path)) ?? [] where name.hasSuffix(".md") {
                let file = dir.appendingPathComponent(name)
                var folder: ObjCBool = false
                guard fm.fileExists(atPath: file.path, isDirectory: &folder), !folder.boolValue else { continue }
                guard let data = try? Data(contentsOf: file) else { return }
                let text = Self.decodeText(data)
                for id in ids where KText.contains(text, ImageEmbed.of(id)) || KText.contains(text, ImageEmbed.of("\(id).jpg")) { named.insert(id) }
            }
        }
        for id in ids where !named.contains(id) { try? fm.removeItem(at: imageFile(id)) }
    }

    // ink and images
    public func inkFile(_ id: String) -> URL { file(pagesDir, id, "ink") }
    public func readInk(_ id: String) -> [Data] {
        guard let d = try? Data(contentsOf: inkFile(id)) else { return [] }
        return (try? InkSidecar.decode(d)) ?? []
    }
    public func saveInk(_ id: String, _ strokes: [Data]) throws {
        if isReadOnly { return }
        if strokes.isEmpty { try? fm.removeItem(at: inkFile(id)) } else { try write(inkFile(id), InkSidecar.encode(strokes)) }
    }
    public func writeInk(_ id: String, _ strokes: [Data]) { try? saveInk(id, strokes) }
    public func imageFile(_ id: String) -> URL { file(pagesDir, id, "jpg") }
    public func saveImage(_ id: String, _ bytes: Data) throws { try write(imageFile(id), bytes) }
    public func writeImage(_ id: String, _ bytes: Data) { try? saveImage(id, bytes) }

    /// The picture id a line means. `![[image:<id>]]` names `pages/<id>.jpg`, the whole of what is
    /// after the colon being the id (`ImageRef`, `WorkspaceStore.imageFile`). iOS once wrote
    /// `<id>.jpg` there; that is read as `<id>` only where Android's reading finds no file and the
    /// old one does.
    public func pictureId(_ uri: String) -> String {
        guard uri.hasSuffix(".jpg"), !fm.fileExists(atPath: imageFile(uri).path) else { return uri }
        let stem = String(uri.dropLast(4))
        return fm.fileExists(atPath: imageFile(stem).path) ? stem : uri
    }

    /// A picture line iOS wrote with `.jpg` in it is one Android cannot show. Put right while the page
    /// is being written anyway, never as a write of its own.
    func tidied(_ page: PageDoc) -> PageDoc {
        var page = page
        page.blocks = page.blocks.map { block in
            guard case let .image(uri, indent, _) = block, pictureId(uri) != uri else { return block }
            return .image(uri: pictureId(uri), indent: indent)
        }
        return page
    }

    /// Where the bytes of the picture a line names are.
    public func pictureFile(_ uri: String) -> URL { imageFile(pictureId(uri)) }

    // meta
    public func readLabels() -> [LabelDef] { readList(labelsFile) }
    public func saveLabels(_ l: [LabelDef]) throws { try write(labelsFile, Data(FilterJSON.encode(l).utf8)) }
    public func writeLabels(_ l: [LabelDef]) { try? saveLabels(l) }
    public func readProperties() -> [PropertyDef] { readList(propsFile) }
    public func writeProperties(_ p: [PropertyDef]) { try? write(propsFile, Data(FilterJSON.encode(p).utf8)) }
    public func readSmartLists() -> [SmartListDef] {
        let names = ((try? fm.contentsOfDirectory(atPath: smartDir.path)) ?? []).filter { $0.hasSuffix(".json") }.sorted()
        return names.compactMap { n in (try? Data(contentsOf: smartDir.appendingPathComponent(n))).flatMap { try? JSONDecoder().decode(SmartListDef.self, from: $0) } }
    }
    public func smartListFile(_ nodeId: String) -> URL { file(smartDir, nodeId, "json") }
    public func saveSmartList(_ def: SmartListDef) throws { try write(smartListFile(def.nodeId), Data(FilterJSON.encode(def).utf8)) }
    public func writeSmartList(_ def: SmartListDef) { try? saveSmartList(def) }
    public func deleteSmartList(_ nodeId: String) {
        if isReadOnly { return }
        try? fm.removeItem(at: smartListFile(nodeId))
    }

    // archive: one archived task LINE per line in archive/<pageId>.md; the task's own page moves to archive/pages/
    var archiveDir: URL { root.appendingPathComponent("archive") }
    public func archiveFile(_ pageId: String) -> URL { file(archiveDir, pageId, "md") }
    public func archivedPageFile(_ pageId: String) -> URL { file(archiveDir.appendingPathComponent("pages"), pageId, "md") }
    public func archivedPageIds() -> [String] {
        ((try? fm.contentsOfDirectory(atPath: archiveDir.path)) ?? []).filter { $0.hasSuffix(".md") }.map { String($0.dropLast(3)) }.sorted()
    }
    /// `readLines().filter { it.isNotBlank() }`.
    public func readArchivedLines(_ pageId: String) -> [String] { (try? archivedLines(pageId)) ?? [] }
    /// The same for whoever is about to write them back: a file that is there and cannot be read is
    /// not an empty one.
    func archivedLines(_ pageId: String) throws -> [String] {
        guard let d = try contents(of: archiveFile(pageId)) else { return [] }
        return KText.readLines(Self.decodeText(d)).filter { !KText.isBlank($0) }
    }
    public func saveArchivedLines(_ pageId: String, _ lines: [String]) throws {
        if isReadOnly { return }
        if lines.isEmpty { try? fm.removeItem(at: archiveFile(pageId)); return }
        try write(archiveFile(pageId), Data((lines.joined(separator: "\n") + "\n").utf8))
    }
    public func writeArchivedLines(_ pageId: String, _ lines: [String]) { try? saveArchivedLines(pageId, lines) }
    /// False when the archive holds a page of this id that says something else, which archiving the live
    /// one would write over, or when that cannot be told. Putting a task back leaves two when both
    /// were there.
    func canArchive(_ pageId: String) -> Bool {
        do {
            guard let live = try contents(of: pageFile(pageId)) else { return true }
            return try contents(of: archivedPageFile(pageId)).map { $0 == live } ?? true
        } catch { return false }
    }
    /// Moves a page out of the working set. Nothing happens when that would lose one: `canArchive`.
    public func moveToArchive(_ pageId: String) throws {
        if isReadOnly || !fm.fileExists(atPath: pageFile(pageId).path) || !canArchive(pageId) { return }
        try fm.createDirectory(at: archiveDir.appendingPathComponent("pages"), withIntermediateDirectories: true)
        try AtomicFile.rename(pageFile(pageId), to: archivedPageFile(pageId))
    }
    /// A page that is live, because another device wrote on it after it was archived here, is the
    /// newer one and stays; the archived one then stays where it is too, unless they are the same.
    public func restoreFromArchive(_ pageId: String) throws {
        if isReadOnly || !fm.fileExists(atPath: archivedPageFile(pageId).path) || !canArchive(pageId) { return }
        try AtomicFile.rename(archivedPageFile(pageId), to: pageFile(pageId))
    }

    // focus log

    /// One line, appended in place — the one write that is not temp-and-rename, because two
    /// devices appending offline produce two tails git takes both of. Refused on a workspace from a
    /// newer build, and it moves a legacy `pomodoro/` first, as Android's `appendFocus` does.
    public func appendFocus(_ line: String, month: String) { try? logFocus(line, month: month) }
    public func logFocus(_ line: String, month: String) throws {
        if isReadOnly { return }
        migrateLegacyFocusDir()
        let dir = root.appendingPathComponent(Self.focusDir)
        let f = dir.appendingPathComponent("\(month).log")
        // `line.trimEnd('\n') + "\n"`: exactly one newline, whatever the caller handed in.
        var body = line
        while body.unicodeScalars.last == "\n" { body.unicodeScalars.removeLast() }
        try append(Data((body + "\n").utf8), to: f)
    }

    /// Both directories, because a repository is shared and not every device renames at once — and
    /// read as **one list of files sorted by name**, as Android's `readFocus` reads them, so a month
    /// logged under both names comes out in one place rather than in two runs.
    public func readFocusLines() -> [String] {
        var files: [(String, URL)] = []
        for dir in [Self.focusDir, Self.legacyFocusDir] {   // this order breaks a tie on the name: focus/ first
            let d = root.appendingPathComponent(dir)
            for n in ((try? fm.contentsOfDirectory(atPath: d.path)) ?? []) where n.hasSuffix(".log") {
                files.append((n, d.appendingPathComponent(n)))
            }
        }
        // Stable, like Kotlin's sortedBy.
        let ordered = files.enumerated().sorted { a, b in
            let x = Array(a.element.0.utf16), y = Array(b.element.0.utf16)
            return x == y ? a.offset < b.offset : x.lexicographicallyPrecedes(y)
        }.map(\.element.1)
        return ordered.flatMap { f in
            (try? Data(contentsOf: f)).map { KText.readLines(Self.decodeText($0)).filter { !KText.isBlank($0) } } ?? []
        }
    }

    /// Moves `pomodoro/` to `focus/`: each log appended to the same-named file there if one exists,
    /// copied if not, then deleted; the directory goes once it is empty — and only then, so anything
    /// unexpected in it is left alone. Run on every reindex, like Android's. A log that could not be
    /// copied stays, and is still read from where it is.
    public func migrateLegacyFocusDir() {
        let legacy = root.appendingPathComponent(Self.legacyFocusDir)
        var isDir: ObjCBool = false
        guard fm.fileExists(atPath: legacy.path, isDirectory: &isDir), isDir.boolValue else { return }
        let focus = root.appendingPathComponent(Self.focusDir)
        for n in ((try? fm.contentsOfDirectory(atPath: legacy.path)) ?? []) where n.hasSuffix(".log") {
            let old = legacy.appendingPathComponent(n), dest = focus.appendingPathComponent(n)
            guard let bytes = try? Data(contentsOf: old) else { continue }
            do { try append(bytes, to: dest) } catch { continue }
            try? fm.removeItem(at: old)
        }
        if ((try? fm.contentsOfDirectory(atPath: legacy.path)) ?? ["?"]).isEmpty { try? fm.removeItem(at: legacy) }
    }

    // io
    private func readList<T: Decodable>(_ f: URL) -> [T] {
        guard let d = try? Data(contentsOf: f) else { return [] }
        return (try? JSONDecoder().decode([T].self, from: d)) ?? []
    }

    /// The bytes at `f`, or nil when there is no such file. One that is there and cannot be read
    /// throws: taking it for no file is how it comes to be left out of a copy and then deleted.
    func contents(of f: URL) throws -> Data? {
        guard fm.fileExists(atPath: f.path) else { return nil }
        do { return try Data(contentsOf: f) } catch { throw NotSaved(cause: error) }
    }

    /// Adds `data` to the end of `f`, all of it or none: what a full disk let through is taken back,
    /// or the next line would be joined to half of this one.
    private func append(_ data: Data, to f: URL) throws {
        do {
            try fm.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true)
            guard fm.fileExists(atPath: f.path) else { return try AtomicFile.write(data, to: f) }
            let h = try FileHandle(forWritingTo: f)
            defer { try? h.close() }
            let end = try h.seekToEnd()
            do { try h.write(contentsOf: data) } catch { try? h.truncate(atOffset: end); throw error }
        } catch { throw NotSaved(cause: error) }
    }

    /// Write to `<name>.tmp` beside the target and rename it over the target, so a reader sees the
    /// old file or the new one and never half of one.
    ///
    /// **Throws when it did not**, and then the old file is as it was. This used to say nothing, and
    /// whoever was about to delete an original went on to. It also had a fallback for a rename that
    /// failed, which removed the target and then copied over it: on a full disk, neither was left.
    ///
    /// Refused on a workspace from a newer build, as `writeBytesAtomically` is: writing the previous
    /// meaning of the format into files this build does not fully understand is the one thing worse
    /// than declining.
    func write(_ f: URL, _ data: Data) throws {
        if let m = readManifest(), !m.readable { throw WorkspaceWriter.ReadOnly(formatVersion: m.formatVersion) }
        let tmp = f.deletingLastPathComponent().appendingPathComponent(f.lastPathComponent + ".tmp")
        do {
            try fm.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true)
            try data.write(to: tmp)
            try AtomicFile.rename(tmp, to: f)
        } catch {
            try? fm.removeItem(at: tmp)
            throw NotSaved(cause: error)
        }
    }
}

/// A file that could not be written or read. Nothing was changed by the attempt.
public struct NotSaved: Error, CustomStringConvertible {
    public let cause: Error
    public var description: String {
        let why = SyncEngine.readable(cause)
        return "Not saved: \(why == SyncEngine.Words.noSpace ? "the phone is out of storage" : why)"
    }
}

// MARK: - seeding

public enum WorkspaceSeeder {
    /// Today: open tasks due or with a deadline by the end of today, soonest first, and a task made
    /// in it due today — exactly as `WorkspaceSeeder.kt` builds it, down to the bytes of each JSON.
    public static func todayDef(nodeId: String, inbox: String) -> SmartListDef {
        let todayFilter: Filter = .all([.type(NodeType.task), .done(false), .anyOf([
            .prop(defId: BuiltIns.due, op: .lte, dateRel: .todayEnd),
            .prop(defId: BuiltIns.deadline, op: .lte, dateRel: .todayEnd),
        ])])
        let apply = deriveApplyOnCreate(todayFilter)
        return SmartListDef(nodeId: nodeId, filterJson: FilterJSON.encode(todayFilter),
                            sortJson: FilterJSON.encode([SortSpec(by: .propDate, defId: BuiltIns.due)]), homeParentId: inbox,
                            // `takeIf { it.isNotEmpty() }` — an empty list is no key at all.
                            applyOnCreateJson: apply.isEmpty ? nil : FilterJSON.encode(apply))
    }

    /// High Priority: open tasks with priority exactly `High`, newest first.
    public static func highPriorityDef(nodeId: String, inbox: String) -> SmartListDef {
        SmartListDef(nodeId: nodeId,
                     filterJson: FilterJSON.encode(Filter.all([.type(NodeType.task), .done(false), .prop(defId: BuiltIns.priority, op: .eq, text: "High")])),
                     sortJson: FilterJSON.encode([SortSpec(by: .created, desc: true)]), homeParentId: inbox,
                     applyOnCreateJson: FilterJSON.encode([ApplyOnCreate(defId: BuiltIns.priority, text: "High")]))
    }

    /// Fresh local workspace content. Gated on having just scaffolded the directory, never on an
    /// empty index — otherwise every clone would make a second Inbox and Today.
    public static func seed(_ store: WorkspaceStore, now: Date = Date()) {
        func id() -> String { UUID().uuidString.lowercased() }
        let inbox = id()
        store.writePage(PageDoc(id: inbox, type: NodeType.list, parent: nil, title: "Inbox", systemKey: SystemKey.inbox, modifiedAt: now, device: nil, blocks: []))

        let sample = id(), started = id(), gettingStarted = id()
        store.writePage(PageDoc(id: gettingStarted, type: NodeType.list, parent: nil, title: "Getting started", modifiedAt: now, device: nil, blocks: [
            .task(TaskRef(id: sample, title: "Try opening this task as a page", due: DueSpec(.allDay(.today())), priority: "High")),
            .task(TaskRef(id: started, title: "Start a focus on any task", priority: "Medium")),
            .task(TaskRef(id: id(), title: "Add an ink block and scribble on it ✏️")),
        ]))
        store.writePage(PageDoc(id: sample, type: NodeType.task, parent: gettingStarted, title: nil, modifiedAt: now, device: nil, blocks: [
            .heading("Welcome 👋"),
            .prose("A list holds tasks. A task's own page holds anything — notes, headings, lists, ink sketches, images — and other tasks."),
            .task(TaskRef(id: id(), title: "Tasks can nest — this is a subtask")),
        ]))

        let today = id()
        store.writePage(PageDoc(id: today, type: NodeType.smartList, parent: nil, title: "Today", systemKey: SystemKey.today, modifiedAt: now, device: nil, blocks: []))
        store.writeSmartList(todayDef(nodeId: today, inbox: inbox))
        let high = id()
        store.writePage(PageDoc(id: high, type: NodeType.smartList, parent: nil, title: "High Priority", modifiedAt: now, device: nil, blocks: []))
        store.writeSmartList(highPriorityDef(nodeId: high, inbox: inbox))
    }
}

/// One workspace's row for a tag, as far as its colour goes.
public struct LabelHue: Equatable, Sendable {
    public var color: Int64?
    public var stamp: Int64
}

// MARK: - the index (in memory for now; Android keeps it in Room)

/// What a page's lines become: one node per block, plus the page nodes themselves.
public struct Node: Identifiable, Equatable, Sendable {
    public var id: String
    public var workspaceId: String
    public var parentId: String?
    public var type: String
    public var title: String?
    public var rank: String
    public var done: Bool
    public var inProgress: Bool
    public var indent: Int
    public var systemKey: String?
    public var createdAt: Int64
    /// For a line, its page's `modified_at` — `NodeEntity.updatedAt` as `PageMapper` sets it.
    public var updatedAt: Int64 = 0
    // The task-line values, denormalised (Android keeps them in property_value).
    public var due: DueSpec?
    public var deadline: LocalDate?
    public var priority: String?
    public var labels: [String]
    public var assignee: String?
    public var doneAt: LocalDate?
    /// Which page file holds this node's line (nil for top-level pages).
    public var homePageId: String?
    /// Index of the line on its home page.
    public var lineIndex: Int?
    /// The ink block id or image payload, for those block kinds.
    public var payload: String?
    /// The meeting in somebody else's calendar this line is about, when it is about one.
    public var external: ExternalRef?
    /// The emoji a list wears, and the palette name it wears — both only on a page node.
    public var icon: String?
    public var color: String?
    /// Whether the list sits at the top of Home — `PageMapper`: the page's own `pinned:` when it
    /// says, and otherwise the rule the section used to be, an ungrouped smart list.
    public var pinned: Bool = false
    /// Who added the task, from the line's `by:<login>`.
    public var addedBy: String?
    /// Who is on an in-progress task, once per person, from the line's `on:<login>`.
    public var onIt: [String] = []
    /// The whole event line, for an event node.
    ///
    /// Kept intact rather than spread across the fields above: an event's span, zone, rule and
    /// colour are not a due date with extras, and flattening them here would mean rebuilding an
    /// EventRef — badly — everywhere one is written back.
    public var event: EventRef?

    /// Rank order, and the id where ranks tie. Every top-level page has `Rank.first` (its rank is
    /// "first among its siblings in its parent's lines", and it has no parent), and `nodes` is a
    /// dictionary whose order Swift seeds anew in every process: Home's lists came up in a different
    /// order at each launch (seen on the simulator, Work above Projects and then below). The id is
    /// the page's file name, the order a fresh Android import inserts them in (`pages()` sorts by it).
    public static func byRank(_ a: Node, _ b: Node) -> Bool { a.rank != b.rank ? a.rank < b.rank : a.id < b.id }

    public init(id: String, workspaceId: String, parentId: String?, type: String, title: String?, rank: String,
                done: Bool, inProgress: Bool, indent: Int, systemKey: String?, createdAt: Int64,
                due: DueSpec? = nil, deadline: LocalDate? = nil, priority: String? = nil, labels: [String] = [],
                assignee: String? = nil, doneAt: LocalDate? = nil, homePageId: String? = nil, lineIndex: Int? = nil,
                payload: String? = nil, external: ExternalRef? = nil, event: EventRef? = nil,
                icon: String? = nil, color: String? = nil) {
        self.id = id; self.workspaceId = workspaceId; self.parentId = parentId; self.type = type; self.title = title
        self.rank = rank; self.done = done; self.inProgress = inProgress; self.indent = indent; self.systemKey = systemKey
        self.createdAt = createdAt; self.due = due; self.deadline = deadline; self.priority = priority; self.labels = labels
        self.assignee = assignee; self.doneAt = doneAt; self.homePageId = homePageId; self.lineIndex = lineIndex
        self.payload = payload; self.external = external; self.event = event
        self.icon = icon; self.color = color
    }

    /// Due as an instant for filtering and sorting: all-day is local midnight.
    public var dueDate: Date? {
        switch due?.value { case let .allDay(d)?: return d.startOfDay(); case let .at(t)?: return t; case nil: return nil }
    }
    public var dueHasTime: Bool { if case .at? = due?.value { return true }; return false }
}

/// The whole workspace, read from files. A pure function of the directory — `WorkspaceReconciler`.
public struct WorkspaceIndex: Sendable {
    public init() {}
    public var nodes: [String: Node] = [:]
    public var smartLists: [String: SmartListDef] = [:]
    public var labels: [LabelDef] = []
    /// Android's `label` table: `<workspace>:label:<name>` to the name as written, for every tag a
    /// registry or a line of that workspace holds. A rule names a label by this id.
    public var labelRows: [String: String] = [:]
    /// The colour of each of those rows, and its workspace's creation stamp: what decides which of
    /// one tag's rows speaks for it (`LabelCanon.byId`).
    public var labelHues: [String: LabelHue] = [:]
    public var properties: [PropertyDef] = []
    public var problems: [String] = []
    /// Seconds given to each task: its sessions that count (`time_spent`).
    public var spentSecs: [String: Int64] = [:]
    /// The workspaces read, each with its `owner/name` where it has one: how a rule that names a
    /// workspace by another device's id still finds it.
    public var places: [Place] = []
    /// Who "assigned to me" means here.
    public var viewer = Viewer()

    public static func blockId(pageId: String, index: Int) -> String { "\(pageId)~\(index)" }

    public static func read(_ store: WorkspaceStore) -> WorkspaceIndex {
        var ix = WorkspaceIndex()
        let ws = store.id
        let pages = store.readPages()
        // `created_at` in the index is the modified time of the page the row was read from: nothing
        // records when a line was written (`PageMapper.toRows`).
        func millis(_ p: PageDoc) -> Int64 { p.modifiedInstant.epochSecond * 1000 + Int64(p.modifiedInstant.nano / 1_000_000) }
        var lineNodes: [String: Node] = [:]     // nodes produced by lines, by id
        var pageDocs: [String: PageDoc] = [:]
        for p in pages { pageDocs[p.id] = p }

        for p in pages {
            for (i, b) in p.blocks.enumerated() {
                let rank = Rank.at(i)
                var n = Node(id: "", workspaceId: ws, parentId: p.id, type: b.nodeType, title: b.text, rank: rank, done: false, inProgress: false,
                             indent: b.indent, systemKey: nil, createdAt: millis(p), due: nil, deadline: nil, priority: nil, labels: [], assignee: nil,
                             doneAt: nil, homePageId: p.id, lineIndex: i, payload: nil)
                n.updatedAt = millis(p)
                switch b {
                case let .task(t):
                    n.id = t.id.isEmpty ? blockId(pageId: p.id, index: i) : t.id
                    n.done = t.status == .done; n.inProgress = t.status == .inProgress
                    n.due = t.due; n.deadline = t.deadline; n.priority = t.priority; n.labels = t.labels; n.assignee = t.assignee; n.doneAt = t.doneAt
                    n.external = t.external
                    n.addedBy = t.author
                    n.onIt = t.startedBy
                case let .event(e):
                    // Positional only when the line carries no id, exactly as a task line is: an
                    // event written by hand has no `^id` until something edits it.
                    n.id = e.id.isEmpty ? blockId(pageId: p.id, index: i) : e.id
                    n.event = e
                    n.priority = e.priority
                    n.labels = e.labels
                case let .ink(id, _, _): n.id = id; n.payload = id
                case let .image(uri, _, _): n.id = blockId(pageId: p.id, index: i); n.payload = uri
                default: n.id = blockId(pageId: p.id, index: i)
                }
                // A list, a view and a group stand by themselves. The one line that says anything about
                // them is on the group they are filed in (`PageMapper`: the page's row, not the line's).
                if let own = pageDocs[n.id], own.id == n.id, !WorkspaceStore.canBelongToALine(own), own.parent != p.id { continue }
                lineNodes[n.id] = n
            }
        }
        for p in pages {
            if p.parent == nil {
                ix.nodes[p.id] = Node(id: p.id, workspaceId: ws, parentId: nil, type: p.type, title: p.title, rank: Rank.first, done: false, inProgress: false,
                                      indent: 0, systemKey: p.systemKey, createdAt: millis(p), due: nil, deadline: nil, priority: nil, labels: [], assignee: nil,
                                      doneAt: nil, homePageId: nil, lineIndex: nil, payload: nil,
                                      icon: p.icon, color: p.color)
                ix.nodes[p.id]?.pinned = p.pinned ?? (p.type == NodeType.smartList)
                ix.nodes[p.id]?.updatedAt = millis(p)
            } else if let line = lineNodes[p.id] {
                // The page file supplies identity and body; the parent's line supplies title, status, indent, rank.
                var n = line; n.systemKey = p.systemKey
                if !WorkspaceStore.canBelongToALine(p) {
                    n.type = p.type
                    // Android writes that line without words, and then has no name to show.
                    if KText.isBlank(n.title ?? "") { n.title = p.title }
                }
                n.createdAt = millis(p)
                n.pinned = p.pinned ?? false
                // A grouped list's look is on its own page too, as `PageMapper` reads it.
                n.icon = p.icon ?? n.icon; n.color = p.color ?? n.color
                lineNodes[p.id] = n
            } else {
                ix.problems.append("page \(p.id) has a parent but no line names it")
                ix.nodes[p.id] = Node(id: p.id, workspaceId: ws, parentId: p.parent, type: p.type, title: p.title, rank: Rank.first, done: false, inProgress: false,
                                      indent: 0, systemKey: p.systemKey, createdAt: millis(p), due: nil, deadline: nil, priority: nil, labels: [], assignee: nil,
                                      doneAt: nil, homePageId: nil, lineIndex: nil, payload: nil,
                                      icon: p.icon, color: p.color)
                ix.nodes[p.id]?.pinned = p.pinned ?? false
                ix.nodes[p.id]?.updatedAt = millis(p)
            }
        }
        for (id, n) in lineNodes { ix.nodes[id] = n }
        for def in store.readSmartLists() { ix.smartLists[def.nodeId] = def }
        let registry = store.readLabels()
        ix.labels = LabelRegistry.merged(workspaceId: ws, registry) ?? registry
        // The registry's spelling first, then a task line's (`WorkspaceReconciler.resolveLabels`).
        let tagged = pages.flatMap { $0.blocks }.compactMap { block -> [String]? in
            if case let .task(t) = block { return t.labels }
            return nil
        }.joined()
        let stamp = store.readManifest()?.createdAt ?? 0
        let spelled = ix.labels.map { ($0.name, $0.color) } + tagged.map { ($0, Int64?(LabelPalette.defaultFor($0))) }
        for (name, color) in spelled {
            let key = LabelCanon.key(name)
            let id = WorkspaceWriter.labelId(workspace: ws, name: key)
            if !key.isEmpty, ix.labelRows[id] == nil {
                ix.labelRows[id] = name
                ix.labelHues[id] = LabelHue(color: color, stamp: stamp)
            }
        }
        ix.properties = store.readProperties()
        // `WorkspaceReconciler.readSessions`: a session naming a task that is not here is left out,
        // and one line per session counts.
        let known = store.readFocusLines().compactMap(FocusSession.parse).filter { ix.nodes[$0.nodeId] != nil }
        for s in FocusLog.collapse(known, id: \.id, endedAt: \.endedAt) where s.counts {
            ix.spentSecs[s.nodeId, default: 0] += Int64(s.actualSecs ?? 0)
        }
        // Linked workspaces sit beside the registry that names their repositories.
        let linked = WorkspaceRegistry(root: store.root.deletingLastPathComponent())
        ix.places = [Place(id: ws, slug: ws.isEmpty ? nil : linked.entry(ws)?.slug)]
        return ix
    }

    public func children(of parentId: String?) -> [Node] {
        nodes.values.filter { $0.parentId == parentId }.sorted(by: Node.byRank)
    }
    /// Every list and smart list at any depth, top level or inside a group, by rank: `allLists` in
    /// `Daos.kt`. What `~` names and what a widget can be pointed at; `children(of: nil)` misses
    /// every list filed in a group.
    public var allLists: [Node] {
        nodes.values.filter { $0.type == NodeType.list || $0.type == NodeType.smartList }.sorted(by: Node.byRank)
    }
    /// The node wearing a system key. With several workspaces open each may have its own Inbox, and
    /// a dictionary has no order, so this answered with any of them: a private event or task could be
    /// written into a shared repository's Inbox and pushed to other people. The local workspace's
    /// comes first — the one Home shows as the Inbox — then the rest in a fixed order.
    public func node(systemKey: String) -> Node? {
        nodes.values.filter { $0.systemKey == systemKey }.min { a, b in
            if a.workspaceId.isEmpty != b.workspaceId.isEmpty { return a.workspaceId.isEmpty }
            return (a.workspaceId, a.id) < (b.workspaceId, b.id)
        }
    }
    public func title(of id: String) -> String? { nodes[id]?.title }
    /// Root to parent, like Android's `ancestors`.
    public func ancestors(of id: String) -> [Node] {
        var out: [Node] = []; var cur = nodes[id]?.parentId
        while let c = cur, let n = nodes[c] { out.insert(n, at: 0); cur = n.parentId }
        return out
    }
    public func hasOpenChildren(_ id: String) -> Bool { children(of: id).contains { $0.type == NodeType.task && !$0.done } }
    public func openChildCount(_ id: String) -> Int { children(of: id).filter { $0.type == NodeType.task && !$0.done }.count }
}
