import SwiftUI
import UIKit
import YantraCore

/// The colours a line's look is drawn in, and the letters it is set in. What is drawn where is
/// `InlineLook`'s, in the core.
struct InlinePaint: Equatable {
    let size: CGFloat
    let weight: Font.Weight
    let ink: Color
    let marker: Color
    let link: Color
    let brokenLink: Color
    /// Android runs the band of "Today" through the lower half of the words, and draws the underline by
    /// hand. Here they are the system's own: a wash the height of the line, and a straight line in the
    /// accent. They are part of the text, so they follow it over a line's end in a field and out of one.
    let highlight: Color
    let underline: Color

    init(size: CGFloat, weight: Font.Weight, ink: Color, _ y: YantraColors) {
        self.size = size; self.weight = weight; self.ink = ink
        marker = y.dim; link = y.accentText; brokenLink = y.muted
        highlight = y.accent.opacity(y.dark ? 0.55 : 0.30); underline = y.accent
    }

    // MARK: in a field

    private func bold(_ styles: Set<InlineLook.Style>) -> Bool { !styles.isDisjoint(with: [.bold, .link, .brokenLink]) }

    var base: [NSAttributedString.Key: Any] { [.font: Face.uiText(size, weight), .foregroundColor: UIColor(ink)] }

    func attributes(_ styles: Set<InlineLook.Style>) -> [NSAttributedString.Key: Any] {
        // No letter is taken out of the text. These are too small to see, and have no colour.
        if styles.contains(.hidden) { return [.font: UIFont.systemFont(ofSize: 0.01), .foregroundColor: UIColor.clear] }
        var out: [NSAttributedString.Key: Any] = base
        out[.font] = face(styles)
        if styles.contains(.link) { out[.foregroundColor] = UIColor(link) }
        if styles.contains(.brokenLink) { out[.foregroundColor] = UIColor(brokenLink) }
        if styles.contains(.marker) { out[.foregroundColor] = UIColor(marker) }
        if styles.contains(.highlight) { out[.backgroundColor] = UIColor(highlight) }
        if styles.contains(.underline) {
            out[.underlineStyle] = NSUnderlineStyle.single.rawValue
            out[.underlineColor] = UIColor(underline)
        }
        return out
    }

    private func face(_ styles: Set<InlineLook.Style>) -> UIFont {
        var font: UIFont = Face.uiText(size, bold(styles) ? .bold : weight)
        if styles.contains(.code) { font = .monospacedSystemFont(ofSize: font.pointSize, weight: bold(styles) ? .bold : .regular) }
        guard styles.contains(.italic) else { return font }
        // The app's face has no italic, so its letters are leaned.
        let lean = CGAffineTransform(a: 1, b: 0, c: 0.2, d: 1, tx: 0, ty: 0)
        return UIFont(descriptor: font.fontDescriptor.withMatrix(lean), size: font.pointSize)
    }

    // MARK: on a line nobody is writing on

    func text(_ piece: InlineLook.Piece) -> AttributedString {
        var out = AttributedString(piece.text)
        let styles = piece.styles
        if styles.contains(.italic) || styles.contains(.code) {
            out.font = Font(face(styles) as CTFont)
        } else {
            out.font = Face.text(size, bold(styles) ? .bold : weight)
        }
        out.foregroundColor = styles.contains(.link) ? link : styles.contains(.brokenLink) ? brokenLink : ink
        if styles.contains(.highlight) { out.backgroundColor = highlight }
        if styles.contains(.underline) { out.underlineStyle = Text.LineStyle(pattern: .solid, color: underline) }
        // A link that goes nowhere this phone knows of says so without its colour alone.
        else if styles.contains(.brokenLink) { out.underlineStyle = Text.LineStyle(pattern: .solid, color: nil) }
        return out
    }

    func text(_ pieces: [InlineLook.Piece]) -> AttributedString {
        pieces.reduce(into: AttributedString()) { $0.append(text($1)) }
    }
}
