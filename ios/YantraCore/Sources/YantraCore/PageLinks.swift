import Foundation

extension WorkspaceIndex {
    /// What a `[[` on a page's line could mean, best first. Tasks only: "this task depends on Today" is
    /// not a sentence anyone means, and a line of writing has a number for a name, which the next edit
    /// gives to another line. Every workspace's, since the index holds them all.
    public func linkTargets(_ typed: String, except: Set<String>, limit: Int = 12) -> [Node] {
        let query = typed.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        struct Hit { let node: Node, later: Bool, title: String }
        let hits: [Hit] = nodes.values.compactMap { n in
            guard n.type == NodeType.task, !except.contains(n.id), let title = n.title?.lowercased(), !title.isEmpty,
                  query.isEmpty || title.contains(query) else { return nil }
            return Hit(node: n, later: !query.isEmpty && !title.hasPrefix(query), title: title)
        }
        let sorted = hits.sorted { a, b in
            if a.later != b.later { return b.later }
            if a.node.done != b.node.done { return b.node.done }
            if a.title.count != b.title.count { return a.title.count < b.title.count }
            return (a.title, a.node.id) < (b.title, b.node.id)
        }
        return sorted.prefix(limit).map(\.node)
    }

    /// Everything a page's words point at that this phone knows, in the order it is first said.
    public func linked(from title: String?, _ blocks: [Block]) -> [Node] {
        var seen = Set<String>()
        let said: [String] = [title].compactMap { $0 } + blocks.compactMap { b in
            if case let .event(e) = b { return e.title }
            return b.text
        }
        return said.flatMap(Links.targets).filter { seen.insert($0).inserted }.compactMap { nodes[$0] }
    }
}
