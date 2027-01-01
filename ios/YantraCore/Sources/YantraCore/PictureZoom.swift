import Foundation

/// How a picture opened to be looked at zooms: the numbers in `ui/components/PictureViewer.kt`.
///
/// The screen hosts a `UIScrollView`, which pinches and pans by itself, so what is left to work out
/// is the double tap.
public enum PictureZoom {
    public static let smallest: Double = 1, largest: Double = 6, doubleTap: Double = 2.5

    /// Where a double tap at `at` goes: back to the whole picture from any zoom, otherwise in, toward
    /// the finger and not the middle of the screen.
    ///
    /// `offset` is how far the picture's top left corner is scrolled off, so what was under the finger
    /// stays under it. Never past the picture's own edge.
    public static func doubleTapped(scale: Double, at: CGPoint, in box: CGSize) -> (scale: Double, offset: CGPoint) {
        guard scale <= smallest else { return (smallest, .zero) }
        let more = doubleTap - 1
        func along(_ p: CGFloat, _ length: CGFloat) -> CGFloat { min(max(p, 0), length) * CGFloat(more) }
        return (doubleTap, CGPoint(x: along(at.x, box.width), y: along(at.y, box.height)))
    }

    /// The zoom in words, for VoiceOver.
    public static func spoken(_ scale: Double) -> String { "\(Int((scale * 100).rounded())) percent" }
}
