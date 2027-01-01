import Foundation

/// A workspace a rule names, as the rule has it: another device's id, and the `owner/name` if the rule
/// was saved since rules carried names.
public struct NamedWorkspace: Equatable, Sendable {
    public var id: String
    public var slug: String?
    public init(id: String, slug: String? = nil) { self.id = id; self.slug = slug }
}

public extension Filter {
    /// The workspaces this rule names that none open here answers to, each once, in the order the rule
    /// has them: `workspacesAbsent`.
    func workspacesAbsent(_ open: [Place]) -> [NamedWorkspace] {
        let ids = Set(open.map { Array($0.id.utf16) })
        var seen = Set<[UInt16]>(), out: [NamedWorkspace] = []
        func go(_ f: Filter) {
            switch f {
            case let .inWorkspace(id, slug):
                if ids.contains(Array(id.utf16)) { return }
                if seen.insert(Array((slug.map(KText.lowercase) ?? id).utf16)).inserted { out.append(NamedWorkspace(id: id, slug: slug)) }
            case let .all(fs), let .anyOf(fs): fs.forEach(go)
            case let .not(x): go(x)
            default: return
            }
        }
        go(inPlaces(open))
        return out
    }
}

/// What to tell somebody whose view cannot see everything its rule names, in Android's words
/// (`absenceNotes`). None when it can.
///
/// Two sentences for two facts. A workspace known by name is not on this phone, and adding it is the
/// way to see it. One known by an id alone was meant by another device, and only choosing it again in
/// the rules can say which it was.
public func absenceNotes(_ absent: [NamedWorkspace]) -> [String] {
    let named: [String] = absent.compactMap(\.slug).filter { !KText.isBlank($0) }
    let unnamed = absent.count - named.count
    var out: [String] = []
    if named.count == 1 { out.append("\(named[0]) isn't on this device — tasks from it aren't shown here.") }
    if named.count > 1 { out.append("\(named.joined(separator: ", ")) aren't on this device — tasks from them aren't shown here.") }
    if unnamed == 1 {
        out.append("This view was made on another device and names a workspace by an id this phone doesn't use. "
            + "Open the rules and pick the workspace again.")
    }
    if unnamed > 1 {
        out.append("This view was made on another device and names \(unnamed) workspaces by ids this phone doesn't use. "
            + "Open the rules and pick the workspaces again.")
    }
    return out
}

public extension WorkspaceIndex {
    /// What the view `id` has to say about workspaces that are not here, as one text. Nil for nothing.
    func absence(ofView id: String) -> String? {
        guard let def = smartLists[id] else { return nil }
        let notes: [String] = absenceNotes(parseFilter(def.filterJson).workspacesAbsent(places))
        return notes.isEmpty ? nil : notes.joined(separator: " ")
    }
}
