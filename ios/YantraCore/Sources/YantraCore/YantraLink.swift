import Foundation

/// The app's own links, built for widgets and notifications: `yantra://open/<id>`,
/// `yantra://quickadd/<list>`. Nil when there is nothing to name, so a caller draws no link rather
/// than one to `yantra://open/` — and never a force-unwrap over an id read from a hand-edited file.
public enum YantraLink {
    public static func open(_ id: String?) -> URL? { link("open", id) }
    public static func quickAdd(_ listId: String?) -> URL? { link("quickadd", listId) }

    /// The routes the app follows.
    public static let routes: Set<String> = ["open", "home", "focus", "calendar", "quickadd"]

    /// What the diagnostics log may say about a link: its route, or "other". Any app can open a
    /// `yantra://` link with anything in it, and the log is kept free of other people's text.
    public static func routeForLog(_ url: URL) -> String {
        url.host.flatMap { routes.contains($0) ? $0 : nil } ?? "other"
    }

    private static func link(_ host: String, _ id: String?) -> URL? {
        guard let id, !id.isEmpty else { return nil }
        var allowed = CharacterSet.urlPathAllowed
        allowed.remove("/")
        guard let escaped = id.addingPercentEncoding(withAllowedCharacters: allowed) else { return nil }
        return URL(string: "yantra://\(host)/\(escaped)")
    }

    /// The id a link names: its first path segment, decoded only after the path is split.
    ///
    /// Not `pathComponents`: Apple's Foundation decodes `%2F` before splitting, so an id holding a
    /// slash came back cut at it on the Mac (`a/b` read as `a`) while Linux kept it whole.
    public static func id(of url: URL) -> String? {
        guard let path = URLComponents(url: url, resolvingAgainstBaseURL: false)?.percentEncodedPath else { return nil }
        guard let segment = path.split(separator: "/", omittingEmptySubsequences: true).first else { return nil }
        return String(segment).removingPercentEncoding
    }
}
