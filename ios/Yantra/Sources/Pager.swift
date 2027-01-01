import SwiftUI
import UIKit

/// Pages side by side, pulled in with a finger: the month, the days or the day before and after.
///
/// **Why this is UIKit.** SwiftUI's paged `TabView` wants every page there is, and a calendar has no
/// last one. `UIPageViewController` asks for the next page when it is needed, so there are three at a
/// time however far somebody goes; and its scrolling is a real scroll view's, which already settles
/// with the day's own up-and-down scrolling and with a held block whose touch is whose
/// (`HoursTouch`). What was here before, a swipe noticed after it had ended, moved nothing under the
/// finger.
///
/// A page is a number, `step` apart from the next: see `CalendarNav.page`.
struct Pager<Page: View>: UIViewControllerRepresentable {
    /// The page that should be on screen.
    let at: Int
    let step: Int
    /// A page a finger pulled in has settled.
    let onTurn: (Int) -> Void
    @ViewBuilder let page: (Int) -> Page

    @Environment(\.accessibilityReduceMotion) private var still

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIViewController(context: Context) -> PageController {
        let pages = PageController(transitionStyle: .scroll, navigationOrientation: .horizontal)
        let c = context.coordinator
        c.pages = pages
        pages.dataSource = c
        pages.delegate = c
        pages.view.backgroundColor = .clear
        pages.setViewControllers([c.sheet(at)], direction: .forward, animated: false)
        return pages
    }

    func updateUIViewController(_ pages: PageController, context: Context) {
        let c = context.coordinator
        c.pager = self
        c.redraw()
        c.follow(animated: !still)
    }

    /// One page.
    final class Sheet: UIHostingController<AnyView> {
        let number: Int
        init(_ number: Int, _ page: AnyView) {
            self.number = number
            super.init(rootView: page)
            view.backgroundColor = .clear
            // The screen around the pager has made room for the bars already.
            safeAreaRegions = []
        }
        @available(*, unavailable) required init?(coder: NSCoder) { fatalError() }
    }

    final class PageController: UIPageViewController {
        private var tied = false

        /// The scroll view the pages are in.
        var scroll: UIScrollView? { view.subviews.lazy.compactMap { $0 as? UIScrollView }.first }

        override func viewDidAppear(_ animated: Bool) {
            super.viewDidAppear(animated)
            guard !tied, let pan = scroll?.panGestureRecognizer else { return }
            tied = true
            // One finger. Two are a pinch, and the hours are listening for it.
            pan.maximumNumberOfTouches = 1
            // The left edge is the way back. One swipe must not both leave the screen and turn the
            // page under it, so the page waits to hear that it is not one.
            if let back = navigationController?.interactivePopGestureRecognizer { pan.require(toFail: back) }
        }
    }

    @MainActor
    final class Coordinator: NSObject, UIPageViewControllerDataSource, UIPageViewControllerDelegate {
        var pager: Pager
        weak var pages: PageController?
        /// The page that is on screen, or that an animation is on its way to.
        private var shown: Int
        /// An animation of ours is running. Setting another page under it is how this controller is
        /// made to lose track of its pages.
        private var turning = false
        /// Every page that exists, on screen or waiting beside it.
        private let sheets = NSHashTable<Sheet>.weakObjects()

        init(_ pager: Pager) {
            self.pager = pager
            shown = pager.at
        }

        func sheet(_ number: Int) -> Sheet {
            let sheet = Sheet(number, face(number))
            sheets.add(sheet)
            sheet.view.accessibilityElementsHidden = number != shown
            return sheet
        }

        /// The pages waiting at the sides are not on the screen, to VoiceOver or to a test. Said to
        /// SwiftUI and to the view both: the pages are one and the views around them the other.
        private func face(_ number: Int) -> AnyView {
            AnyView(pager.page(number).accessibilityHidden(number != shown))
        }

        /// What a page is given comes from the screen around it, so it is given again when that
        /// changes, and when a page comes on screen or leaves it.
        func redraw() {
            for sheet in sheets.allObjects {
                sheet.rootView = face(sheet.number)
                sheet.view.accessibilityElementsHidden = sheet.number != shown
            }
        }

        /// Goes where the screen says, when something other than a finger on the pages moved it: the
        /// heading's swipe, Today, a day chosen. The next page slides in; a far one is simply there.
        func follow(animated: Bool) {
            guard let pages, pager.at != shown, !turning else { return }
            // Under a finger, or still coasting: `didFinishAnimating` comes back here.
            if let scroll = pages.scroll, scroll.isTracking || scroll.isDecelerating { return }
            let forward = pager.at > shown
            let near = abs(pager.at - shown) == pager.step
            let slide = near && animated && pages.view.window != nil
            shown = pager.at
            let sheet = self.sheet(pager.at)
            turning = slide
            pages.setViewControllers([sheet], direction: forward ? .forward : .reverse, animated: slide) { [weak self] _ in
                guard slide else { return }
                // On the next turn: inside this call the controller is still finishing.
                DispatchQueue.main.async {
                    guard let self else { return }
                    self.turning = false
                    self.forgetNeighbours()
                    self.follow(animated: animated)
                }
            }
            if !slide { forgetNeighbours() }
            redraw()
        }

        /// The controller keeps the pages it asked for before the jump and would show one of them at
        /// the next pull. Given its data source again, it asks again.
        private func forgetNeighbours() {
            pages?.dataSource = nil
            pages?.dataSource = self
        }

        func pageViewController(_ c: UIPageViewController, viewControllerBefore v: UIViewController) -> UIViewController? {
            (v as? Sheet).map { sheet($0.number - pager.step) }
        }

        func pageViewController(_ c: UIPageViewController, viewControllerAfter v: UIViewController) -> UIViewController? {
            (v as? Sheet).map { sheet($0.number + pager.step) }
        }

        func pageViewController(_ c: UIPageViewController, didFinishAnimating finished: Bool,
                                previousViewControllers: [UIViewController], transitionCompleted completed: Bool) {
            guard let now = (c.viewControllers?.first as? Sheet)?.number else { return }
            if completed, now != shown {
                shown = now
                redraw()
                pager.onTurn(now)
            } else {
                DispatchQueue.main.async { [weak self] in self?.follow(animated: false) }
            }
        }
    }
}
