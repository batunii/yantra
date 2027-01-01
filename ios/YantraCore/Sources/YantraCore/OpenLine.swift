import Foundation

/// The text view of the line being written, as far as the page needs to know it. `LineTextView` in the
/// app; a stand-in in the tests, which cannot have a Japanese keyboard.
@MainActor
public protocol LineSurface: AnyObject {
    /// What the field says, with any letters still being composed.
    var words: String { get }
    /// In UTF-16 units.
    var caretAt: Int { get }
    /// Letters are being composed (Japanese, Chinese, an accent): they can still become others, or go.
    var isComposing: Bool { get }
    /// Takes the letters being composed as they are.
    func endComposing()
    /// Shows a text, with the keyboard on it.
    func put(_ text: String, caret: Int)
    /// The caret or the words selected.
    var selection: NSRange { get }
    func select(_ range: NSRange)
}

/// The page's hold on its open field: what it was told the field says, and how it changes that.
///
/// The page saves from what it was told, so nothing may be in the field that it was not. Two things
/// could come between them, and both are settled here:
///
/// - **Letters being composed.** The page is shown them, but nothing is read from them and the places
///   it keeps (`ClosedLabelWords`) do not move. So before it saves, or works on the text in any way, it
///   calls `settle`, and what was composed arrives as typing.
/// - **Changes the page makes itself.** Whether UIKit reports the end of a composition it was asked to
///   end is not documented. Reported in the middle of `show`, the last line's words were taken for
///   typing on the next one. So nothing is heard while the page is changing the field, and `seen` is
///   set afterwards, when a late report finds nothing new.
@MainActor
public final class OpenLine {
    public weak var surface: LineSurface?
    /// The text as the page last knew it: what it set, or what was last typed.
    public private(set) var seen = ""
    /// What the page was last shown of a composition that has not ended.
    private var composed: (text: String, caret: Int)?
    private var changing = false

    /// What a change in the field is to the page.
    public enum News: Equatable, Sendable {
        case nothing
        /// What the field says for now, to show and not to act on.
        case composing(String, caret: Int)
        case typed(from: String, to: String, caret: Int)
    }

    public nonisolated init() {}

    /// The field reports a change.
    public func changed() -> News {
        guard !changing, let surface else { return .nothing }
        let now = surface.words
        if surface.isComposing {
            composed = (now, surface.caretAt)
            return .composing(now, caret: surface.caretAt)
        }
        // Cancelled, a composition leaves the words there were, and the page has others.
        if now == seen, let shown = composed, shown.text != now {
            composed = nil
            return .composing(now, caret: surface.caretAt)
        }
        return typed(now, caret: surface.caretAt)
    }

    /// Ends a composition, for what is about to be done with the text. `typed` is what it came to, for
    /// the page to take before it goes on.
    public func settle() -> News {
        guard let surface else {
            // The field has gone from the screen with it.
            guard let last = composed else { return .nothing }
            return typed(last.text, caret: last.caret)
        }
        guard surface.isComposing else { return .nothing }
        changing = true
        surface.endComposing()
        changing = false
        return typed(surface.words, caret: surface.caretAt)
    }

    /// Shows a line's text, at once. Before there is a field it is only remembered; the field is made
    /// with it.
    public func show(_ text: String, caret: Int) {
        changing = true
        if let surface {
            if surface.isComposing { surface.endComposing() }
            surface.put(text, caret: max(0, min(caret, text.utf16.count)))
        }
        changing = false
        seen = text
        composed = nil
    }

    /// Shows a text with these words of it selected, which they stay, for a second mark over them.
    public func show(_ text: String, selecting words: NSRange) {
        show(text, caret: NSMaxRange(words))
        guard NSMaxRange(words) <= text.utf16.count else { return }
        changing = true
        surface?.select(words)
        changing = false
    }

    /// What is selected in the field now, or nil when there is no field.
    public var selection: NSRange? { surface?.selection }

    private func typed(_ now: String, caret: Int) -> News {
        composed = nil
        guard now != seen else { return .nothing }
        let was = seen
        seen = now
        return .typed(from: was, to: now, caret: caret)
    }
}
