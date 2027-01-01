import Foundation

/// Moving a node, and everything under it, from one workspace to another —
/// `Workspaces.moveAcross` on Android.
///
/// **Why this cannot be `WorkspaceWriter.moveTask`.** A writer owns one store. `moveTask` looks the
/// destination page up in its own, so across workspaces it finds nothing: the older code appended
/// the line to a page it had just invented in the *source* repository and left the node in neither
/// place a person could reach. `moveTask` now refuses a destination it does not hold, and this is
/// what to call instead.
///
/// **Both workspaces stay locked from the first read to the last removal**, or a sync or a widget that
/// writes in between can have a line struck that was never copied.
///
/// The order is the point, and every step throws when it did not happen:
///
/// 1. What the lines own is read, and the other workspace is asked whether it can take it: the list is
///    there, and none of the ids is used for something else. A refusal has changed nothing.
/// 2. The files are copied, then the lines are put down, then all of it is read back from the disk.
/// 3. The lines are taken from here, and last of all the files they owned.
///
/// A failure before the first line is taken puts the other workspace back as it was. Being killed
/// leaves two copies rather than none, and asking again finishes the move.
public enum WorkspaceMove {

    public struct Refused: Error, CustomStringConvertible {
        public let reason: String
        public var description: String { reason }
    }

    private static let noList = Refused(reason: "that list is not in the workspace being moved to")
    private static let misfiledList = Refused(reason: "not moved: the file of that list says it is another page")

    /// One node's line, and the files of it and of everything under it, to a list of another workspace.
    ///
    /// The ids do not change. They are UUIDs, they are what every link and every focus row refers
    /// to, and rewriting them would turn a move into a copy that quietly orphans its own history.
    public static func move(nodeId: String,
                            toList listId: String,
                            from source: WorkspaceWriter,
                            to destination: WorkspaceWriter) throws {
        guard source.store.id != destination.store.id else {
            try source.moveTask(nodeId, toList: listId)
            return
        }
        _ = try carry(to: listId, from: source, to: destination) {
            guard destination.store.ownPage(listId) != nil else { throw destination.store.readPage(listId) == nil ? noList : misfiledList }
            guard let (home, index) = source.writerLocate(nodeId) else {
                throw Refused(reason: "the task is not where the index says it is")
            }
            guard let line = source.store.ownPage(home)?.blocks[safeIndex: index] else {
                throw Refused(reason: "the task's line has gone")
            }
            return [WorkspaceWriter.Leaving(page: home, at: [index], lines: [line.strippingRaw], heads: 1)]
        }
    }

    /// Several lines, each with what is indented under it, to the end of a page of another
    /// workspace: `Workspaces.moveNodes` for the lines of one source. Lines from the destination's own
    /// workspace are one `moveLines`.
    @discardableResult
    public static func moveLines(_ nodeIds: [String], seen: [String: LineRef], to targetId: String,
                                 from source: WorkspaceWriter, to destination: WorkspaceWriter) throws -> Int {
        try several(nodeIds, seen: seen, to: targetId, from: source, to: destination)
    }

    /// Android's form, which believes a line's number: for the ported tests. `afterCopy` is for tests
    /// too, the moment between the two halves, with the lock held.
    @discardableResult
    static func moveLines(_ nodeIds: [String], to targetId: String,
                          from source: WorkspaceWriter, to destination: WorkspaceWriter,
                          afterCopy: () -> Void = {}) throws -> Int {
        try several(nodeIds, seen: nil, to: targetId, from: source, to: destination, afterCopy: afterCopy)
    }

    private static func several(_ nodeIds: [String], seen: [String: LineRef]?, to targetId: String,
                                from source: WorkspaceWriter, to destination: WorkspaceWriter,
                                afterCopy: () -> Void = {}) throws -> Int {
        guard source.store.id != destination.store.id else { return try destination.move(nodeIds, seen: seen, to: targetId) }
        return try carry(to: targetId, from: source, to: destination, afterCopy: afterCopy) {
            let going = source.pick(nodeIds, nil, seen)
            if try !going.isEmpty && !destination.canOpen(targetId) { throw noList }
            return going
        }
    }

    private static func carry(to targetId: String, from source: WorkspaceWriter, to destination: WorkspaceWriter,
                              afterCopy: () -> Void = {}, _ pick: () throws -> [WorkspaceWriter.Leaving]) throws -> Int {
        try source.guardWritable()
        try destination.guardWritable()
        var changed = false
        // After the locks are let go, and also when a later page could not be written.
        defer { if changed { destination.onChange(.structural); source.onChange(.structural) } }
        return try locked(source, destination) {
            let going = try pick()
            guard let first = going.first else { return 0 }
            var load = Load(source: source.store)
            let owned = try going.map { leaving in
                let before = load.files.count
                for line in leaving.lines { try load.add(line, topmost: true) }
                return Array(load.files[before...])
            }
            try load.owned(after: going)
            guard try !load.clashes(with: destination.store, onto: targetId) else {
                throw Refused(reason: "not moved: the other workspace already has something else under the same id, or a copy changed since")
            }
            var copies = Copies(store: destination.store)
            do {
                try copies.carry(load, to: targetId, by: destination)
                try copies.put(going.flatMap(\.lines), on: targetId, by: destination)
                try copies.settle()
                afterCopy()
                try source.strike(first)
            } catch {
                copies.undo()
                throw error
            }
            changed = true
            let shown = source.store.inkOnArchivedPages()
            for (leaving, files) in zip(going, owned) {
                if leaving.page != first.page { try source.strike(leaving) }
                for file in files where !file.picture && (file.page || shown?.contains(file.stem) == false) {
                    try? FileManager.default.removeItem(at: file.url)
                }
            }
            // Once every line has gone: another one here may still show the same picture.
            source.store.deleteUnnamedPictures(load.files.filter(\.picture).map { $0.url.deletingPathExtension().lastPathComponent })
            return going.reduce(0) { $0 + $1.heads }
        }
    }

    /// Both locks, always taken in the same order, so that two moves in opposite directions cannot
    /// each hold the one the other is waiting for.
    private static func locked<T>(_ a: WorkspaceWriter, _ b: WorkspaceWriter, _ body: () throws -> T) rethrows -> T {
        let (first, second) = a.store.root.path < b.store.root.path ? (a, b) : (b, a)
        return try first.locked { try second.locked(body) }
    }

    /// What lines own, at the end they leave: every page under them, a task's or an event's, and the
    /// strokes and pictures on those. Exactly these are copied, and exactly these are removed.
    ///
    /// By name and as bytes, so a drawing this build cannot read is carried as it is. A file that is
    /// there and cannot be read throws.
    fileprivate struct Load {
        struct File {
            let url: URL
            var page = false, topmost = false, picture = false
            var stem: String { url.deletingPathExtension().lastPathComponent }
        }

        let source: WorkspaceStore
        private(set) var files: [File] = []
        /// The lines themselves, and those on every page that goes.
        private var lines: [Block] = []
        private var seen = Set<String>()

        init(source: WorkspaceStore) { self.source = source }

        mutating func add(_ line: Block, topmost: Bool = false) throws {
            lines.append(line)
            if let uri = line.picture { try add(File(url: source.pictureFile(uri), picture: true)) }
            guard let id = WorkspaceWriter.ownName(line) else { return }
            try add(File(url: source.inkFile(id)))
            if case .ink = line { return }
            let page = source.pageFile(id)
            // The names seen are also what stops a page that is its own descendant.
            guard let bytes = try source.contents(of: page), try add(File(url: page, page: true, topmost: topmost)) else { return }
            let read = PageCodec.decode(WorkspaceStore.decodeText(bytes))
            // It would be that other page there, beside the real one or instead of it.
            if WorkspaceStore.isFileName(read.id), read.id != id { throw Refused(reason: "not moved: the file of a page under it says it is another page") }
            guard WorkspaceStore.canBelongToALine(read) else { throw Refused(reason: "not moved: a line under it has the id of a list") }
            for block in read.blocks { try add(block) }
        }

        @discardableResult
        private mutating func add(_ file: File) throws -> Bool {
            guard try source.contents(of: file.url) != nil, seen.insert(file.url.lastPathComponent).inserted else { return false }
            files.append(file)
            return true
        }

        /// Throws when a line that stays has the id of a page or a drawing that would go: what it names
        /// is that line's too, and would be gone from under it.
        func owned(after going: [WorkspaceWriter.Leaving]) throws {
            let taking = Set(files.filter { !$0.picture }.map { $0.url.deletingPathExtension().lastPathComponent })
            guard let pages = source.everyPage() else { throw Refused(reason: "not moved: a page here could not be read, and it may have a line for the same task") }
            for page in pages where !(taking.contains(page.id) && files.contains { $0.url == source.pageFile(page.id) }) {
                let leaving = going.first { $0.page == page.id }?.at ?? []
                for (i, line) in page.blocks.enumerated() where !leaving.contains(i) {
                    if let id = WorkspaceWriter.ownName(line), taking.contains(id) { throw Refused(reason: "not moved: another line here has the same id as it, or as one under it") }
                }
            }
        }

        /// Whether `there` uses a name or an id of these for something else — Android's `clashAt`.
        ///
        /// Ids are random, so it is one of two things. A move that stopped half way left a copy, and
        /// it has been edited since: copying over it would lose the edit. Or a shared file here wears
        /// the id of somebody's page there, and the line would arrive owning that page. A copy that
        /// still says the same is no clash, which is how asking again finishes the move.
        func clashes(with there: WorkspaceStore, onto targetId: String) throws -> Bool {
            for file in files {
                guard let mine = try there.contents(of: there.beside(file.url)), let theirs = try source.contents(of: file.url), mine != theirs else { continue }
                if !file.page || says(mine) != says(theirs) { return true }
            }
            let coming = Set(files.map { $0.url.lastPathComponent })
            let ids = Set(lines.compactMap(WorkspaceWriter.ownName))
            for id in ids {
                let own = [there.pageFile(id), there.inkFile(id), there.imageFile(id), there.archivedPageFile(id)]
                if own.contains(where: { FileManager.default.fileExists(atPath: $0.path) && !coming.contains($0.lastPathComponent) }) { return true }
            }
            let arriving = Set(lines.compactMap(WorkspaceWriter.asArrived))
            return there.readPages().contains { page in
                !coming.contains("\(page.id).md") && page.blocks.contains { line in
                    guard let id = WorkspaceWriter.ownName(line), ids.contains(id) else { return false }
                    return page.id != targetId || !arriving.contains(WorkspaceWriter.asArrived(line)!)
                }
            }
        }

        /// A page without where it hangs and when it was saved, which a move itself writes.
        private func says(_ bytes: Data) -> String {
            var page = source.tidied(PageCodec.decode(WorkspaceStore.decodeText(bytes)))
            page.parent = nil; page.device = nil; page.modifiedAt = Date(timeIntervalSince1970: 0)
            return PageCodec.encode(page)
        }
    }

    /// What a move has written where it goes: what it takes back when it fails, and what it reads
    /// again before anything is removed. `WorkspaceWriter` moves lines within a workspace with it too.
    struct Copies {
        let store: WorkspaceStore
        private var made: [URL] = []
        private var replaced: [(file: URL, was: Data)] = []
        /// What has to be there before anything goes: what was written, and what was there already.
        private var needed: [URL: String] = [:]

        init(store: WorkspaceStore) { self.store = store }

        /// Noted before it is written, so that a copy which fails part-way is taken back too.
        private mutating func write(_ file: URL, _ bytes: Data) throws {
            if let was = try store.contents(of: file) {
                if !made.contains(file) { replaced.append((file, was)) }
            } else { made.append(file) }
            try store.write(file, bytes)
            needed[file] = gitBlobSha(bytes)
        }

        /// The files. One that is there already says the same (`clashes`) and is left alone, but for
        /// which page it hangs under.
        fileprivate mutating func carry(_ load: Load, to targetId: String, by writer: WorkspaceWriter) throws {
            for file in load.files {
                guard let bytes = try load.source.contents(of: file.url) else { throw Refused(reason: "a file of it has gone") }
                let there = store.beside(file.url), old = try store.contents(of: there)
                // Left by a move that was killed, perhaps a moment ago, and never put on the disk.
                if let old { needed[there] = gitBlobSha(old) }
                if !file.topmost {
                    if old == nil { try write(there, bytes) }
                    continue
                }
                var page = PageCodec.decode(WorkspaceStore.decodeText(old ?? bytes))
                if old != nil, page.parent == targetId { continue }
                page.parent = targetId
                try write(there, Data(PageCodec.encode(writer.stamped(load.source.tidied(page))).utf8))
            }
        }

        /// The lines, at the end of `targetId`: a list, or a task or event that may have no page yet.
        mutating func put(_ lines: [Block], on targetId: String, by writer: WorkspaceWriter) throws {
            let file = store.pageFile(targetId)
            if try store.contents(of: file) == nil { made.append(file) }
            guard try writer.openPage(targetId), var page = store.ownPage(targetId) else { throw noList }
            let next = WorkspaceWriter.arrivals(page.blocks, lines)
            if next == page.blocks {
                if let old = try store.contents(of: file) { needed[file] = gitBlobSha(old) }
                return
            }
            page.blocks = next
            try write(store.pageFile(page.id), Data(PageCodec.encode(writer.stamped(page)).utf8))
        }

        /// The pages `lines` own, filed under `targetId`.
        mutating func hang(_ lines: [Block], under targetId: String, by writer: WorkspaceWriter) throws {
            for id in lines.compactMap(WorkspaceWriter.ownName) {
                guard var page = store.ownPage(id), WorkspaceStore.canBelongToALine(page), page.parent != targetId else { continue }
                page.parent = targetId
                try write(store.pageFile(page.id), Data(PageCodec.encode(writer.stamped(page)).utf8))
            }
        }

        /// Returns only when everything needed is on the disk, with the folders that name it, and reads
        /// back as what it should be.
        func settle() throws {
            // Pages, strokes and pictures are all in `pages/` (`beside`).
            let paths: [String] = needed.keys.map { "pages/" + $0.lastPathComponent }
            try AtomicFile.settle(AtomicFile.places(paths, under: store.root))
            for (file, sha) in needed {
                guard try store.contents(of: file).map(gitBlobSha) == sha else { throw Refused(reason: "not moved: a copy did not reach the disk") }
            }
        }

        /// The new files first: on a full disk that is what makes room to put the others back.
        func undo() {
            for file in made { try? FileManager.default.removeItem(at: file) }
            for (file, was) in replaced.reversed() where (try? Data(contentsOf: file)) != was { try? store.write(file, was) }
        }
    }
}

private extension WorkspaceStore {
    /// The file of the same name here: pages, strokes and pictures are all in `pages/`.
    func beside(_ theirs: URL) -> URL { pagesDir.appendingPathComponent(theirs.lastPathComponent) }
}

extension Array {
    subscript(safeIndex i: Int) -> Element? { indices.contains(i) ? self[i] : nil }
}

public extension WorkspaceWriter {
    /// `locate(taskId:)` under a name that says it may be any node, not only a task — a list being
    /// moved is located the same way.
    func writerLocate(_ nodeId: String) -> (String, Int)? { locate(taskId: nodeId) }
}
