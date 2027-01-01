import SwiftUI
import UIKit

/// The field of the line being written on a page.
///
/// **One text view for the whole page, for as long as any line is open.** Return saves a line and opens
/// the next, and the keys typed straight after it are already queued below SwiftUI. Giving the next
/// line a field of its own leaves a gap with no field to take them, and setting a SwiftUI field's text
/// reaches it a turn later and replaces what came meanwhile (run 52642720402). So:
///
/// - the row holding the open line has one identity wherever it is on the page (`TaskPageView.RowID`),
///   and SwiftUI moves this view with it. It stays the first responder and the keyboard never goes;
/// - what the field shows is changed by `OpenLine.show`, inside the very keystroke that asked for it.
///   UIKit hands keys over one at a time on the main thread, so the next one finds the new text.
///
/// Nothing else writes the text. `updateUIView` sets how the line looks and never what it says.
struct LineField: UIViewRepresentable {
    let line: OpenLine
    /// What the line says when the field is first put on the screen.
    let text: String
    let caret: Int
    let placeholder: String
    let font: UIFont
    let color: UIColor
    let dim: UIColor
    let accent: UIColor
    /// The parts of a text to draw in the accent: what will be read when the line is left.
    let said: (String) -> [NSRange]
    /// The text went from one thing to another, with the caret here (UTF-16), and whether by a paste.
    let onTyped: (String, String, Int, Bool) -> Void
    /// A composition (Japanese, Chinese, an accent) is under way: this is what the field says so far.
    let onComposing: (String) -> Void
    /// Backspace with nothing on the line.
    let onBackspace: () -> Void

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> LineTextView {
        let view = LineTextView()
        view.delegate = context.coordinator
        view.backgroundColor = .clear
        view.textContainerInset = .zero
        view.textContainer.lineFragmentPadding = 0
        view.isScrollEnabled = false
        view.adjustsFontForContentSizeCategory = true
        view.accessibilityIdentifier = "page.line"
        view.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        view.setContentHuggingPriority(.required, for: .vertical)
        view.onBackspace = { [weak coordinator = context.coordinator] in coordinator?.owner.onBackspace() }
        line.view = view
        line.show(text, caret: caret)
        return view
    }

    func updateUIView(_ view: LineTextView, context: Context) {
        context.coordinator.owner = self
        line.view = view
        if view.font != font { view.font = font }
        if view.textColor != color { view.textColor = color }
        view.say(placeholder, font: font, color: dim)
        view.tint(said(view.text ?? ""), accent, over: color, font)
        // After this pass has laid the line out where it is now.
        DispatchQueue.main.async { [weak view] in view?.keepCaretInSight() }
    }

    func sizeThatFits(_ proposal: ProposedViewSize, uiView: LineTextView, context: Context) -> CGSize? {
        // Asked with no width, or any: the frame round it takes the row's.
        let width = proposal.width.flatMap { $0.isFinite ? $0 : nil } ?? 320
        let fits = uiView.sizeThatFits(CGSize(width: max(width, 1), height: .greatestFiniteMagnitude))
        return CGSize(width: width, height: ceil(fits.height))
    }

    final class Coordinator: NSObject, UITextViewDelegate {
        var owner: LineField
        init(_ owner: LineField) { self.owner = owner }

        func textViewDidChange(_ textView: UITextView) {
            guard let view = textView as? LineTextView else { return }
            let was = owner.line.seen, now = view.text ?? ""
            view.changed()
            // Nothing is read from a word still being composed, and nothing set under it.
            if view.markedTextRange != nil { owner.onComposing(now); return }
            guard now != was else { return }
            owner.line.seen = now
            owner.onTyped(was, now, view.selectedRange.location, view.tookPaste())
        }
    }
}

/// The page's hold on its open field: how it changes what the field shows.
@MainActor
final class OpenLine {
    weak var view: LineTextView?
    /// The text as the page last knew it: what it set, or what was last typed.
    var seen = ""

    nonisolated init() {}

    /// Shows a line's text, at once. Before there is a field it is only remembered; the field is made
    /// with it.
    func show(_ text: String, caret: Int) {
        seen = text
        guard let view else { return }
        if view.markedTextRange != nil { view.unmarkText() }
        if view.text != text {
            view.text = text
            // An undo from another line would be applied to this one. After this keystroke, whose own
            // undo group is still open.
            DispatchQueue.main.async { [weak view] in view?.undoManager?.removeAllActions() }
        }
        view.selectedRange = NSRange(location: max(0, min(caret, (text as NSString).length)), length: 0)
        view.changed()
        if view.window != nil, !view.isFirstResponder { view.becomeFirstResponder() }
    }
}

final class LineTextView: UITextView {
    var onBackspace: (() -> Void)?
    private let placeholder = UILabel()
    private var watching = false
    private var pastedAt: TimeInterval?
    private var tinted: [NSRange] = []

    /// A field on the screen is a line somebody opened, so it takes the keyboard.
    override func didMoveToWindow() {
        super.didMoveToWindow()
        guard window != nil else { return }
        if !watching {
            watching = true
            NotificationCenter.default.addObserver(self, selector: #selector(keyboardCame),
                                                   name: UIResponder.keyboardDidShowNotification, object: nil)
        }
        // Next turn: this one is SwiftUI putting the view there.
        DispatchQueue.main.async { [weak self] in
            guard let self, self.window != nil, !self.isFirstResponder else { return }
            self.becomeFirstResponder()
        }
    }

    @objc private func keyboardCame() { if isFirstResponder { keepCaretInSight() } }

    override func deleteBackward() {
        // With nothing to delete UIKit tells nobody.
        if text.isEmpty, markedTextRange == nil { onBackspace?() } else { super.deleteBackward() }
    }

    /// The Paste menu and Command-V both come here, and the change they make follows.
    override func paste(_ sender: Any?) {
        pastedAt = ProcessInfo.processInfo.systemUptime
        super.paste(sender)
    }

    /// Whether the change just made was that paste. One that put nothing in is over in a second.
    func tookPaste() -> Bool {
        defer { pastedAt = nil }
        return pastedAt.map { ProcessInfo.processInfo.systemUptime - $0 < 1 } ?? false
    }

    /// Colours the text in place. Only its look: the letters, the caret and the undo stack are as they
    /// were (`CaptureField.restyle`).
    func tint(_ ranges: [NSRange], _ accent: UIColor, over color: UIColor, _ font: UIFont) {
        // Left alone while a letter is being composed, and on a line with nothing to colour.
        guard markedTextRange == nil, !(ranges.isEmpty && tinted.isEmpty) else { return }
        tinted = ranges
        let base: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: color]
        textStorage.beginEditing()
        textStorage.setAttributes(base, range: NSRange(location: 0, length: textStorage.length))
        for range in ranges where range.location + range.length <= textStorage.length {
            textStorage.addAttribute(.foregroundColor, value: accent, range: range)
        }
        textStorage.endEditing()
        typingAttributes = base
    }

    func say(_ words: String, font: UIFont, color: UIColor) {
        if placeholder.superview == nil {
            placeholder.translatesAutoresizingMaskIntoConstraints = false
            placeholder.isAccessibilityElement = false
            addSubview(placeholder)
            NSLayoutConstraint.activate([placeholder.leadingAnchor.constraint(equalTo: leadingAnchor),
                                         placeholder.topAnchor.constraint(equalTo: topAnchor)])
        }
        placeholder.text = words; placeholder.font = font; placeholder.textColor = color
        placeholder.isHidden = !text.isEmpty
        // On the view itself: SwiftUI's modifiers on a representable are applied once (CLAUDE.md).
        accessibilityLabel = words
    }

    /// The text is not what it was: the placeholder, the height and the place on the screen follow.
    func changed() {
        placeholder.isHidden = !text.isEmpty
        invalidateIntrinsicContentSize()
    }

    /// Scrolls the page so the caret is on it, with air under it: a line opened at the bottom of a page
    /// came up under the keyboard. 28 pt, as `caretView` in NodePageScreen.kt.
    func keepCaretInSight() {
        guard isFirstResponder, let end = selectedTextRange?.end else { return }
        var page = superview
        while let v = page, !(v is UIScrollView) { page = v.superview }
        guard let scroll = page as? UIScrollView else { return }
        var caret = caretRect(for: end)
        guard !caret.isNull, !caret.isInfinite else { return }
        caret.size.width = max(caret.width, 1)
        caret.size.height += 28
        scroll.scrollRectToVisible(convert(caret, to: scroll), animated: true)
    }
}
