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
/// **Both workspaces stay locked from the first read to the last removal.** Android reads the lines,
/// copies, and then picks them again, so a sync or a widget that writes in between can have a line
/// struck that was never copied. Nothing is copied until both ends are known to take the move, and
/// copies are taken back when it fails part-way.
public enum WorkspaceMove {

    public struct Refused: Error, CustomStringConvertible {
        public let reason: String
        public var description: String { reason }
    }

    /// Copies a node's files into `destination`, re-homes its line, then removes the originals.
    ///
    /// **Ordered so that a failure in the middle leaves two copies rather than none.** The files are
    /// copied in first, then the line changes hands, and only then are the originals removed. A
    /// duplicate is something a person can delete; a page that stopped existing half way through a
    /// move is not.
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
        try source.guardWritable()
        try destination.guardWritable()
        try locked(source, destination) {
            guard destination.store.readPage(listId) != nil else {
                throw Refused(reason: "that list is not in the workspace being moved to")
            }
            guard let (home, index) = source.writerLocate(nodeId) else {
                throw Refused(reason: "the task is not where the index says it is")
            }
            guard let line = source.store.readPage(home)?.blocks[safeIndex: index] else {
                throw Refused(reason: "the task's line has gone")
            }

            // 1. The files, first. A node's own page, its descendants' pages, and the sidecars they own.
            var copies = Copies()
            copies.tree(nodeId, from: source.store, to: destination.store)
            // 2. The line, into the destination list.
            guard destination.put([line.strippingRaw], on: listId) else {
                copies.undo()
                throw Refused(reason: "that list is not in the workspace being moved to")
            }
            // 3. The originals, last.
            source.remove(at: index, from: home)
            source.store.deletePage(nodeId)
        }
        destination.onChange(.structural)
        source.onChange(.structural)
    }

    /// Several lines, each with what is indented under it, to the end of a page of another
    /// workspace: `Workspaces.moveNodes` for the lines of one source. Files are copied first, then
    /// the lines are put down, and only then is anything removed, so a failure in the middle leaves
    /// two copies rather than none. Lines from the destination's own workspace are one `moveLines`.
    ///
    @discardableResult
    public static func moveLines(_ nodeIds: [String], seen: [String: LineRef], to targetId: String,
                                 from source: WorkspaceWriter, to destination: WorkspaceWriter) throws -> Int {
        try carry(nodeIds, seen: seen, to: targetId, from: source, to: destination)
    }

    /// Android's form, which believes a line's number: for the ported tests. `afterCopy` is for tests
    /// too, the moment between the two halves, with the lock held.
    @discardableResult
    static func moveLines(_ nodeIds: [String], to targetId: String,
                          from source: WorkspaceWriter, to destination: WorkspaceWriter,
                          afterCopy: () -> Void = {}) throws -> Int {
        try carry(nodeIds, seen: nil, to: targetId, from: source, to: destination, afterCopy: afterCopy)
    }

    private static func carry(_ nodeIds: [String], seen: [String: LineRef]?, to targetId: String,
                              from source: WorkspaceWriter, to destination: WorkspaceWriter,
                              afterCopy: () -> Void = {}) throws -> Int {
        guard source.store.id != destination.store.id else { return try destination.move(nodeIds, seen: seen, to: targetId) }
        try source.guardWritable()
        try destination.guardWritable()
        let moved: Int = try locked(source, destination) {
            let going = source.leaving(nodeIds, seen: seen)
            if going.lines.isEmpty { return 0 }
            let refused = Refused(reason: "that list is not in the workspace being moved to")
            guard destination.canOpen(targetId) else { throw refused }
            var copies = Copies()
            for line in going.lines {
                switch line {
                case let .task(t) where !t.id.isEmpty: copies.tree(t.id, from: source.store, to: destination.store)
                case let .event(e) where !e.id.isEmpty: copies.tree(e.id, from: source.store, to: destination.store)
                default: copies.files(of: line, from: source.store, to: destination.store)
                }
            }
            guard destination.put(going.lines, on: targetId) else {
                copies.undo()
                throw refused
            }
            afterCopy()
            going.remove()
            return going.heads
        }
        if moved > 0 {
            destination.onChange(.structural)
            source.onChange(.structural)
        }
        return moved
    }

    /// Both locks, always taken in the same order, so that two moves in opposite directions cannot
    /// each hold the one the other is waiting for.
    private static func locked<T>(_ a: WorkspaceWriter, _ b: WorkspaceWriter, _ body: () throws -> T) rethrows -> T {
        let (first, second) = a.store.root.path < b.store.root.path ? (a, b) : (b, a)
        return try first.locked { try second.locked(body) }
    }

    /// The files a move has written at the other end, so that one that fails can take them back.
    private struct Copies {
        private var made: [URL] = []

        /// Remembers `file` if it is about to be new: one that was there before is not ours to remove.
        private mutating func note(_ file: URL) {
            if !FileManager.default.fileExists(atPath: file.path) { made.append(file) }
        }

        func undo() { for file in made { try? FileManager.default.removeItem(at: file) } }

        /// The picture and the strokes one line owns.
        mutating func files(of block: Block, from source: WorkspaceStore, to destination: WorkspaceStore) {
            if let uri = block.picture {
                let id = source.pictureId(uri)
                if let bytes = try? Data(contentsOf: source.imageFile(id)) {
                    note(destination.imageFile(id))
                    destination.writeImage(id, bytes)
                }
            }
            if case let .ink(inkId, _, _) = block {
                let strokes = source.readInk(inkId)
                if !strokes.isEmpty {
                    note(destination.inkFile(inkId))
                    destination.writeInk(inkId, strokes)
                }
            }
        }

        /// A page, everything filed under it, and the sidecars its blocks own.
        mutating func tree(_ pageId: String, from source: WorkspaceStore, to destination: WorkspaceStore) {
            guard let page = source.readPage(pageId) else { return }     // a line with no page of its own
            note(destination.pageFile(page.id))
            destination.writePage(page)
            for block in page.blocks {
                files(of: block, from: source, to: destination)
                if case let .task(t) = block, !t.id.isEmpty { tree(t.id, from: source, to: destination) }
            }
        }
    }
}

extension Array {
    subscript(safeIndex i: Int) -> Element? { indices.contains(i) ? self[i] : nil }
}

public extension WorkspaceWriter {
    /// `locate(taskId:)` under a name that says it may be any node, not only a task — a list being
    /// moved is located the same way.
    func writerLocate(_ nodeId: String) -> (String, Int)? { locate(taskId: nodeId) }
}
