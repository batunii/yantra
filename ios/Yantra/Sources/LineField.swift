import SwiftUI
import UIKit
import YantraCore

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
    let dim: UIColor
    /// How its text is drawn, with the parts in the accent that will be read when the line is left.
    let brush: LineTextView.Brush
    /// The text went from one thing to another, with the caret here (UTF-16), and whether by a paste.
    let onTyped: (String, String, Int, Bool) -> Void
    /// A composition (Japanese, Chinese, an accent) is under way, or was given up: this is what the
    /// field says, and where the caret is.
    let onComposing: (String, Int) -> Void
    /// Backspace with nothing on the line.
    let onBackspace: () -> Void
    /// Words selected on the line, and an empty range when none are any more.
    let onSelect: (NSRange) -> Void
    /// A link tapped: the task it goes to.
    let onFollow: (String) -> Void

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
        // A tap on a link goes where it goes. Everywhere else the field has its taps to itself.
        let follow = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.follow(_:)))
        follow.delegate = context.coordinator
        view.addGestureRecognizer(follow)
        view.look(brush)
        line.surface = view
        line.show(text, caret: caret)
        return view
    }

    func updateUIView(_ view: LineTextView, context: Context) {
        context.coordinator.owner = self
        line.surface = view
        view.say(placeholder, font: Face.uiText(brush.paint.size, brush.paint.weight), color: dim)
        view.look(brush)
        // After this pass has laid the line out where it is now.
        DispatchQueue.main.async { [weak view] in view?.keepCaretInSight() }
    }

    func sizeThatFits(_ proposal: ProposedViewSize, uiView: LineTextView, context: Context) -> CGSize? {
        // Asked with no width, or any: the frame round it takes the row's.
        let width = proposal.width.flatMap { $0.isFinite ? $0 : nil } ?? 320
        let fits = uiView.sizeThatFits(CGSize(width: max(width, 1), height: .greatestFiniteMagnitude))
        return CGSize(width: width, height: ceil(fits.height))
    }

    final class Coordinator: NSObject, UITextViewDelegate, UIGestureRecognizerDelegate {
        var owner: LineField
        private var selected = NSRange(location: 0, length: 0)
        init(_ owner: LineField) { self.owner = owner }

        /// A turn later: the field is also changed while SwiftUI is drawing the page, where what is set
        /// is thrown away. A caret moving is not a selection, and says nothing.
        func textViewDidChangeSelection(_ textView: UITextView) {
            (textView as? LineTextView)?.moved()
            var now = textView.selectedRange
            // What a composition has under it is the keyboard's and not chosen.
            if now.length == 0 || textView.markedTextRange != nil { now = NSRange(location: 0, length: 0) }
            guard now != selected else { return }
            selected = now
            DispatchQueue.main.async { [weak self] in
                guard let self, self.selected == now else { return }
                self.owner.onSelect(now)
            }
        }

        func gestureRecognizer(_ g: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            guard let view = g.view as? LineTextView, view.markedTextRange == nil else { return false }
            return view.link(at: touch.location(in: view)) != nil
        }

        /// The field's own taps wait for this one, which has only the touches that are on a link.
        func gestureRecognizer(_ g: UIGestureRecognizer, shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool {
            other.view === g.view && other is UITapGestureRecognizer
        }

        @objc func follow(_ g: UITapGestureRecognizer) {
            guard let view = g.view as? LineTextView, let id = view.link(at: g.location(in: view)) else { return }
            owner.onFollow(id)
        }

        func textViewDidChange(_ textView: UITextView) {
            guard let view = textView as? LineTextView else { return }
            view.changed()
            switch owner.line.changed() {
            case .nothing: break
            // Nothing is read from a word still being composed, and nothing set under it.
            case let .composing(now, caret): owner.onComposing(now, caret)
            case let .typed(was, now, caret): owner.onTyped(was, now, caret, view.tookPaste())
            }
        }
    }
}

final class LineTextView: UITextView {
    var onBackspace: (() -> Void)?
    private let placeholder = UILabel()
    private var watching = false
    private var pastedAt: TimeInterval?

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
        if text.isEmpty, markedTextRange == nil { onBackspace?(); return }
        // A link is one thing to see, so it is one thing to delete: letter by letter, nothing would seem
        // to happen, and then half of it would be left in the file (`eatLink`, NodePageScreen.kt).
        if markedTextRange == nil, selectedRange.length == 0,
           let link = Links.ending(at: selectedRange.location, in: text) { selectedRange = link }
        super.deleteBackward()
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

    // MARK: how the text looks

    /// What the letters are drawn with. Set by the page; what they say is not its business.
    struct Brush {
        let paint: InlinePaint
        /// Prose has emphasis and marks. A task's title is a name, and has only links.
        let emphasis: Bool
        let isOpen: (String) -> Bool
        /// What leaving the line will read in this text, and the colour it wears until then.
        let said: (String) -> [NSRange]
        let accent: UIColor
    }

    private struct Painted: Equatable {
        let words: String, look: InlineLook, said: [NSRange], paint: InlinePaint
        /// The reader's text size, which the page's own numbers do not change with.
        let size: CGFloat
    }

    private var brush: Brush?
    private var painted: Painted?
    private var was = NSRange(location: 0, length: 0)
    private var moving = false

    func look(_ brush: Brush) {
        // Not compared with the view's own font: that is the font of the first letter, which may be one
        // that is hidden.
        let changed: Bool = self.brush?.paint != brush.paint
        self.brush = brush
        if changed {
            font = brush.paint.base[.font] as? UIFont
            textColor = brush.paint.base[.foregroundColor] as? UIColor
            painted = nil
        }
        restyle()
    }

    /// Draws the text as it reads, in place. Only its look: the letters, the caret and the undo stack are
    /// as they were (`CaptureField.restyle`).
    private func restyle() {
        // Left alone while a letter is being composed.
        guard markedTextRange == nil, let brush else { return }
        let words: String = text ?? "", base = brush.paint.base
        // What is typed next is plain until it is read. UIKit takes the look of the letter before the
        // caret, which may be hidden.
        defer { typingAttributes = base }
        let look = InlineLook(words, emphasis: brush.emphasis, caret: selectedRange, isOpen: brush.isOpen)
        let now = Painted(words: words, look: look, said: brush.said(words), paint: brush.paint,
                          size: (base[.font] as? UIFont)?.pointSize ?? 0)
        guard now != painted else { return }
        let plain: Bool = now.look.stretches.isEmpty && now.said.isEmpty
        let wasPlain: Bool = painted.map { $0.look.stretches.isEmpty && $0.said.isEmpty && $0.size == now.size } ?? false
        let moved: Bool = painted?.look.hidden != now.look.hidden
        painted = now
        if plain, wasPlain { return }
        let all = NSRange(location: 0, length: textStorage.length)
        textStorage.beginEditing()
        textStorage.setAttributes(base, range: all)
        for s in now.look.stretches where NSMaxRange(s.range) <= all.length {
            textStorage.setAttributes(brush.paint.attributes(s.styles), range: s.range)
        }
        for range in now.said where NSMaxRange(range) <= all.length && !now.look.hidden.contains(where: { NSIntersectionRange($0, range).length > 0 }) {
            textStorage.addAttribute(.foregroundColor, value: brush.accent, range: range)
        }
        textStorage.endEditing()
        // Markers shown or hidden can change where the line wraps. A turn later: this may be SwiftUI
        // drawing the page.
        if moved { DispatchQueue.main.async { [weak self] in self?.invalidateIntrinsicContentSize() } }
    }

    /// The caret has moved, or words were selected.
    func moved() {
        // What is under a composition is the keyboard's.
        guard !moving, markedTextRange == nil else { return }
        let to = Links.beside(selectedRange, was: was, in: text ?? "")
        if to != selectedRange {
            moving = true
            selectedRange = to
            moving = false
        }
        was = to
        // The markers it has come to show, and those it has left go. After UIKit is done with the caret.
        DispatchQueue.main.async { [weak self] in self?.restyle() }
    }

    /// The caret is as tall as the line. UIKit makes it as tall as the letter before it, and the last one
    /// of a link is hidden.
    override func caretRect(for position: UITextPosition) -> CGRect {
        var caret = super.caretRect(for: position)
        guard let font = brush?.paint.base[.font] as? UIFont, caret.height < font.lineHeight * 0.7,
              !caret.isNull, !caret.isInfinite else { return caret }
        caret.origin.y = caret.maxY - font.ascender
        caret.size.height = font.lineHeight
        return caret
    }

    /// The link drawn here, if one is.
    func link(at point: CGPoint) -> String? {
        painted?.look.links.first { name in
            guard let from = position(from: beginningOfDocument, offset: name.range.location),
                  let to = position(from: from, offset: name.range.length),
                  let range = textRange(from: from, to: to) else { return false }
            return selectionRects(for: range).contains { $0.rect.contains(point) }
        }?.targetId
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

/// What the page does to the field, and when, is `OpenLine`'s, in the core: it is tested there with a
/// field that composes, which no simulator's keyboard can be made to do.
extension LineTextView: LineSurface {
    var words: String { text ?? "" }
    var caretAt: Int { selectedRange.location }
    var isComposing: Bool { markedTextRange != nil }
    func endComposing() { unmarkText() }

    var selection: NSRange { selectedRange }
    func select(_ range: NSRange) { selectedRange = range }

    func put(_ words: String, caret: Int) {
        if text != words {
            // UIKit gives a new text the look of the first letter of the old one.
            if let base = brush?.paint.base {
                font = base[.font] as? UIFont
                textColor = base[.foregroundColor] as? UIColor
            }
            was = NSRange(location: caret, length: 0)
            text = words
            painted = nil
            // An undo from another line would be applied to this one. After this keystroke, whose own
            // undo group is still open.
            DispatchQueue.main.async { [weak self] in self?.undoManager?.removeAllActions() }
        }
        selectedRange = NSRange(location: caret, length: 0)
        restyle()
        changed()
        if window != nil, !isFirstResponder { becomeFirstResponder() }
    }
}
