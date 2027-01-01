import Foundation

/// The fixed fields of a task, in the order Android lists them: by name.
public enum TaskProperty: String, CaseIterable, Sendable {
    case assignee, deadline, due, priority

    public var name: String { rawValue.prefix(1).uppercased() + rawValue.dropFirst() }

    public func isSet(on n: Node) -> Bool {
        switch self {
        case .assignee: return n.assignee?.isEmpty == false
        case .deadline: return n.deadline != nil
        case .due: return n.due != nil
        case .priority: return n.priority?.isEmpty == false
        }
    }

    /// What the task has is information. What it could have is an offer, and comes after.
    public static func row(of n: Node) -> (set: [TaskProperty], unset: [TaskProperty]) {
        (allCases.filter { $0.isSet(on: n) }, allCases.filter { !$0.isSet(on: n) })
    }

    // MARK: dates

    /// How a date reads today. A date is coloured only when it says something.
    public enum Standing: Sendable { case none, due, warn, overdue }

    public static func standing(due day: LocalDate, today: LocalDate = .today()) -> Standing {
        day < today ? .overdue : day == today ? .due : .none
    }

    /// Distance and not alarm, until the day it lands.
    public static func standing(deadline day: LocalDate, today: LocalDate = .today()) -> Standing {
        day < today ? .overdue : day == today ? .warn : .none
    }

    /// "3d left", "Due today", "2d over".
    public static func countdown(to day: LocalDate, today: LocalDate = .today()) -> String {
        let days = today.days(until: day)
        return days > 0 ? "\(days)d left" : days == 0 ? "Due today" : "\(-days)d over"
    }

    // MARK: priority

    /// The priorities a workspace has, from its own file, or the usual three when that says none.
    public static func priorities(in defs: [PropertyDef]) -> [SelectOption] {
        func options(_ defs: [PropertyDef]) -> [SelectOption] {
            guard let config = defs.first(where: { $0.id == BuiltIns.priority })?.config else { return [] }
            return (try? JSONDecoder().decode(SelectConfig.self, from: Data(config.utf8)))?.options ?? []
        }
        let own = options(defs)
        return own.isEmpty ? options(WorkspaceStore.builtInProperties()) : own
    }

    /// As the option is spelled, however the file has it: `!high` is High.
    public static func spelled(_ priority: String, _ options: [SelectOption]) -> String {
        options.first { $0.name.lowercased() == priority.lowercased() }?.name ?? priority
    }
}
