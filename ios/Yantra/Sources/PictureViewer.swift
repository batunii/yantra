import SwiftUI
import UIKit
import YantraCore

/// A picture opened from a page. Its own identity, so opening the same one twice is two openings.
struct OpenedPicture: Identifiable {
    let id = UUID()
    let image: UIImage
}

/// A picture, the whole screen, to look at — `ui/components/PictureViewer.kt`.
///
/// A picture on a page is capped so the page stays a page, which leaves a screenshot's words too
/// small to read. Pinch or double-tap to zoom, drag to look around, and the cross to close.
///
/// Black behind it whatever the theme: a photograph is judged against no colour, and the page's
/// warm tile would tint it.
struct PictureViewer: View {
    let image: UIImage
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ZStack(alignment: .topTrailing) {
            Color.black.ignoresSafeArea()
            // Every gesture on the picture is in the UIKit view: a SwiftUI one on a stack holding a
            // representable never fires (CLAUDE.md, the SwiftUI/UIKit seam). The cross is beside it,
            // not around it, so its tap is its own.
            ZoomingPicture(image: image).ignoresSafeArea()
            Button { dismiss() } label: {
                YantraIcon(mark: .close, tint: .white)
                    .frame(width: 48, height: 48)
                    .background(Circle().fill(Color.black.opacity(0.45)))
                    .contentShape(Circle())
            }
            .buttonStyle(.plain)
            .padding(12)
            .accessibilityLabel("Close picture")
            .accessibilityIdentifier("picture.close")
        }
        .statusBarHidden(true)
        // VoiceOver's two-finger scrub, which is its Back.
        .accessibilityAction(.escape) { dismiss() }
    }
}

private struct ZoomingPicture: UIViewRepresentable {
    let image: UIImage
    func makeUIView(context: Context) -> PictureScrollView { PictureScrollView(image: image) }
    func updateUIView(_ view: PictureScrollView, context: Context) {}
}

/// `UIScrollView` does the pinch and the pan. A real hand lands one finger before the other, and its
/// recognisers already sort that out. No bounce either way, as on Android: the picture stops at its
/// edges and at its smallest and largest.
final class PictureScrollView: UIScrollView, UIScrollViewDelegate {
    private let picture = UIImageView()
    /// The size the picture was last laid out for.
    private var laidOut = CGSize.zero

    init(image: UIImage) {
        super.init(frame: .zero)
        backgroundColor = .black
        delegate = self
        minimumZoomScale = CGFloat(PictureZoom.smallest)
        maximumZoomScale = CGFloat(PictureZoom.largest)
        bounces = false
        bouncesZoom = false
        showsHorizontalScrollIndicator = false
        showsVerticalScrollIndicator = false
        contentInsetAdjustmentBehavior = .never
        picture.image = image
        picture.contentMode = .scaleAspectFit
        addSubview(picture)
        let twice = UITapGestureRecognizer(target: self, action: #selector(doubleTapped(_:)))
        twice.numberOfTapsRequired = 2
        addGestureRecognizer(twice)
        // On the view itself: SwiftUI's accessibility modifiers on a representable are applied once
        // and never refreshed, and the zoom changes.
        isAccessibilityElement = true
        accessibilityTraits = .image
        accessibilityIdentifier = "picture.viewer"
        accessibilityLabel = "Picture"
        sayZoom()
    }

    required init?(coder: NSCoder) { fatalError("made in code only") }

    override func layoutSubviews() {
        super.layoutSubviews()
        // `layoutSubviews` runs on every scroll; only a new size lays the picture out again, whole.
        guard bounds.size != laidOut, bounds.width > 0, bounds.height > 0 else { return }
        laidOut = bounds.size
        zoomScale = minimumZoomScale
        picture.frame = CGRect(origin: .zero, size: laidOut)
        contentSize = laidOut
        contentOffset = .zero
    }

    func viewForZooming(in scrollView: UIScrollView) -> UIView? { picture }
    func scrollViewDidZoom(_ scrollView: UIScrollView) { sayZoom() }

    @objc private func doubleTapped(_ tap: UITapGestureRecognizer) {
        // A scroll view's own coordinates start at what is scrolled to; the screen's do not.
        let p = tap.location(in: self)
        let finger = CGPoint(x: p.x - bounds.minX, y: p.y - bounds.minY)
        let to = PictureZoom.doubleTapped(scale: Double(zoomScale), at: finger, in: bounds.size)
        zoomScale = CGFloat(to.scale)
        contentOffset = to.offset
    }

    private func sayZoom() { accessibilityValue = PictureZoom.spoken(Double(zoomScale)) }
}
