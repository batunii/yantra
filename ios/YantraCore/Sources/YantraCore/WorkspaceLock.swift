import Foundation

/// A lock on one workspace's files that every **process** sees: the app, a widget intent and the
/// share extension all write the same App Group directory.
///
/// Held for exactly as long as it takes to read a file, decide, and rename a replacement over it —
/// never across a network call. That is what keeps L3 true ("capture is never blocked"): a keystroke
/// can wait a few milliseconds behind sync's rename, never behind a push. Android makes the same
/// separation by giving the writer and the git work different locks; here the git work has no local
/// lock at all (the transport is REST), so the only thing the two need to agree on is the moment a
/// file is swapped.
///
/// `flock(2)` on a file beside the workspace directory, not inside it, so it is never listed as a
/// workspace file and never pushed. A lock is taken per acquisition on a freshly opened descriptor:
/// flock excludes between open file descriptions, so that is also what makes it exclude between
/// threads of one process and between two `WorkspaceLock`s on the same workspace.
///
/// If the lock file cannot be opened at all, this degrades to an in-process lock rather than
/// refusing: a write that cannot be coordinated is still better than a write that cannot happen.
public final class WorkspaceLock: @unchecked Sendable {
    public let file: URL
    private let local = NSLock()
    private var fd: Int32 = -1

    public init(root: URL) {
        let r = root.standardizedFileURL
        file = r.deletingLastPathComponent().appendingPathComponent(r.lastPathComponent + ".lock")
    }

    public func lock() {
        local.lock()
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        fd = open(file.path, O_CREAT | O_RDWR | O_CLOEXEC, 0o644)
        if fd >= 0 {
            while flock(fd, LOCK_EX) != 0, errno == EINTR {}
        }
    }

    public func unlock() {
        if fd >= 0 {
            flock(fd, LOCK_UN)
            close(fd)
            fd = -1
        }
        local.unlock()
    }

    public func withLock<T>(_ body: () throws -> T) rethrows -> T {
        lock(); defer { unlock() }
        return try body()
    }
}

/// Swapping a file in place, the way a crash cannot tear.
public enum AtomicFile {
    /// Writes `data` beside `url` under a unique `.tmp` name, then renames it over `url`. A crash
    /// leaves either the old file or the new one, never half of either; the `.tmp` is excluded from
    /// sync exactly as Android's `*.tmp` gitignore line excludes its own.
    ///
    /// A unique name rather than `<file>.tmp`, because the writer uses that one: two processes
    /// writing the same page at once must not write into each other's temporary file. Without the
    /// file's own name in it, which may already be as long as a name can be.
    public static func write(_ data: Data, to url: URL) throws {
        let fm = FileManager.default
        try fm.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        let tmp = url.deletingLastPathComponent()
            .appendingPathComponent(".\(UUID().uuidString).tmp")
        do {
            try data.write(to: tmp)
            try rename(tmp, to: url)
        } catch {
            try? fm.removeItem(at: tmp)
            throw error
        }
    }

    /// `rename(2)`: `to` is replaced in one step, or is left as it was and this throws.
    static func rename(_ from: URL, to: URL) throws {
        if Foundation.rename(from.path, to.path) != 0 { throw posixError(to) }
    }

    /// Returns once `url` is on the disk and not only in memory. For a directory, the names in it.
    ///
    /// On an iPhone `fsync` hands the bytes to the drive, which may keep them in a cache of its own;
    /// `F_FULLFSYNC` waits for that too. A file system without it gets the plain one.
    static func settle(_ url: URL) throws {
        let fd = open(url.path, O_RDONLY | O_CLOEXEC)
        if fd < 0 { throw posixError(url) }
        defer { close(fd) }
        #if canImport(Darwin)
        if fcntl(fd, F_FULLFSYNC) != -1 { return }
        #endif
        if fsync(fd) != 0 { throw posixError(url) }
    }

    /// Makes the files under `root` that `now` lists into those `want` lists. All of it or none: when
    /// it throws, `now` is what is there. The caller holds the workspace's lock.
    ///
    /// Every new file is written beside its place first, so a full disk or a folder that takes no file
    /// is met before anything has changed. Being killed between two renames is the one thing this
    /// cannot put right; the caller must leave nothing that calls the half finished.
    static func swap(_ now: [String: Data], for want: [String: Data], under root: URL, andThen finish: () throws -> Void) throws {
        let fm = FileManager.default
        let put: [String] = want.keys.filter { now[$0] != want[$0] }.sorted()
        let drop: [String] = now.keys.filter { want[$0] == nil }.sorted()
        func place(_ path: String) -> URL { root.appendingPathComponent(path) }
        func remove(_ path: String) throws {
            do { try fm.removeItem(at: place(path)) } catch {
                // Gone already is gone.
                if fm.fileExists(atPath: place(path).path) { throw error }
            }
        }

        var staged: [(tmp: URL, path: String)] = []
        defer { for file in staged { try? fm.removeItem(at: file.tmp) } }
        for path in put {
            let dir = place(path).deletingLastPathComponent()
            try fm.createDirectory(at: dir, withIntermediateDirectories: true)
            let tmp = dir.appendingPathComponent(".\(UUID().uuidString).tmp")
            staged.append((tmp, path))
            try want[path]!.write(to: tmp)
        }

        var placed: [String] = []
        do {
            for file in staged {
                try rename(file.tmp, to: place(file.path))
                placed.append(file.path)
            }
            for path in drop { try remove(path) }
            try finish()
        } catch {
            // What is new goes first, which is the room the old needs.
            for path in placed where now[path] == nil { try? remove(path) }
            for path in placed + drop { if let old = now[path] { try? write(old, to: place(path)) } }
            throw error
        }
    }

    private static func posixError(_ url: URL) -> Error {
        NSError(domain: NSPOSIXErrorDomain, code: Int(errno), userInfo: [NSFilePathErrorKey: url.path])
    }
}
