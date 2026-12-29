import Foundation

/// What the share sheet makes of what it was handed — `ShareTargetActivity.onCreate` at 17d0beb.
///
/// The title is the subject, else the first line of the text (120 characters), else "Picture". The
/// text itself, a browser's URL most often, goes on the task's page when it is not the title. None
/// of it goes through the capture grammar: a web page's words are not a command.
public enum SharedCapture {
    public struct Result: Equatable, Sendable {
        public var title: String
        /// The paragraph for the task's page, or nil when it would only repeat the title.
        public var note: String?
    }

    /// `link` is a web address only: a file's URL is the file, not something to write down.
    public static func compose(subject: String?, text: String?, link: URL?, picture: Bool) -> Result? {
        let subject = trimmed(subject)
        let text = trimmed(text) ?? link.flatMap { $0.isFileURL ? nil : $0.absoluteString }
        let first = text?.split(whereSeparator: \.isNewline).first.map { String($0.prefix(120)) }
        guard let title = subject.map(oneLine) ?? first ?? (picture ? "Picture" : nil) else { return nil }
        return Result(title: title, note: text == title ? nil : text)
    }

    private static func trimmed(_ s: String?) -> String? {
        guard let t = s?.trimmingCharacters(in: .whitespacesAndNewlines), !t.isEmpty else { return nil }
        return t
    }

    /// A title is one line of a plain-text file; a subject with a break in it would split the record.
    private static func oneLine(_ s: String) -> String {
        s.split(whereSeparator: \.isNewline).joined(separator: " ")
    }
}
