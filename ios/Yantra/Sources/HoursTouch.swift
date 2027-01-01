import SwiftUI
import UIKit
import YantraCore

/// Everything a held finger does on a day's hours: picks a block up, or marks out a range of the
/// bare ones. And the plain tap on the bare hours, which puts down a task in hand.
///
/// **Why this is UIKit and not a SwiftUI gesture.** A `DragGesture` attached to content inside a
/// `ScrollView` takes the touch, and it takes it whether or not it ends up doing anything —
/// including when it is sequenced behind a `LongPressGesture`, which looks like it should hand the
/// touch back and does not. The result was a day that could only be scrolled by the narrow strip of
/// hour labels down the left. A `UILongPressGestureRecognizer` does nothing until the press ripens, a
/// finger that moves first fails it and belongs to the scroll view, and after it fires it keeps
/// reporting movement: the hold and the drag that follows are one gesture.
///
/// **Where the hold hangs.** On the scroll view around the day, not on this view. This view is behind
/// the blocks, so that a tap on a block is the block's; a press on a block therefore never reaches
/// it, while the scroll view is an ancestor of both. It is one recogniser for blocks and bare hours
/// together, so one touch cannot be both, and it answers only for touches that are on this column.
///
/// **What it may run beside.** Not the scrolling and not the paging: whichever of them starts first
/// has the touch, and the other never begins. It may run beside SwiftUI's own recogniser, which has
/// the press on the block's button from the moment the finger lands and would otherwise keep a hold
/// from ever starting. That button must then not also open the block: see `DayHands.ateTouch`.
struct HoursTouch: UIViewRepresentable {
    /// A new finger on this column.
    var onTouch: () -> Void
    /// Whether there is anything at this point for a hold to take. Said no to, the press is never
    /// ours, and a hold on somebody else's meeting is only a slow tap on it.
    var mayHold: (CGPoint, CGFloat) -> Bool
    /// The press ripened here; the second value is how wide the column is.
    var onHold: (CGPoint, CGFloat) -> Void
    var onMove: (CGFloat) -> Void
    /// True when the finger was lifted, false when the system took the gesture away.
    var onEnd: (Bool) -> Void
    var onTap: (CGFloat) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> Surface {
        let view = Surface()
        view.backgroundColor = .clear
        view.hold = context.coordinator.hold
        context.coordinator.surface = view
        let tap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.tapped(_:)))
        view.addGestureRecognizer(tap)
        return view
    }

    func updateUIView(_ view: Surface, context: Context) { context.coordinator.owner = self }

    static func dismantleUIView(_ view: Surface, coordinator: Coordinator) { coordinator.letGo() }

    /// The column's own rectangle, and what hangs the hold on the scroll view around it.
    final class Surface: UIView {
        weak var hold: UIGestureRecognizer?

        override func didMoveToWindow() {
            super.didMoveToWindow()
            guard window != nil, let hold, hold.view == nil else { return }
            (enclosingScroll ?? self).addGestureRecognizer(hold)
        }
    }

    @MainActor
    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var owner: HoursTouch
        weak var surface: Surface?
        private var holding = false

        init(_ owner: HoursTouch) { self.owner = owner }

        lazy var hold: UILongPressGestureRecognizer = {
            let press = UILongPressGestureRecognizer(target: self, action: #selector(held(_:)))
            press.minimumPressDuration = 0.35
            // Generous, because a thumb is never still. Below about this the press fails on the tremor
            // of holding still and the gesture feels broken rather than strict.
            press.allowableMovement = 14
            press.delegate = self
            return press
        }()

        @objc func tapped(_ g: UITapGestureRecognizer) {
            guard g.state == .ended else { return }
            owner.onTap(g.location(in: surface).y)
        }

        @objc func held(_ g: UILongPressGestureRecognizer) {
            guard let surface else { return }
            let at = g.location(in: surface)
            switch g.state {
            case .began:
                holding = true
                UIImpactFeedbackGenerator(style: .rigid).impactOccurred(intensity: 0.6)
                owner.onHold(at, surface.bounds.width)
            case .changed:
                owner.onMove(at.y)
            case .ended:
                holding = false
                // Where the finger left, which need not have been reported as a move first.
                owner.onMove(at.y)
                owner.onEnd(true)
            // The system taking the gesture away — a call arriving, the app leaving. Writing what had
            // been reached by then would move something in a day nobody finished moving.
            case .cancelled, .failed:
                guard holding else { return }
                holding = false
                owner.onEnd(false)
            default:
                break
            }
        }

        /// The column has gone from the screen, perhaps with a finger still on it.
        func letGo() {
            hold.view?.removeGestureRecognizer(hold)
            guard holding else { return }
            holding = false
            let end = owner.onEnd
            // Not now: this is called while SwiftUI is taking the view apart.
            DispatchQueue.main.async { end(false) }
        }

        func gestureRecognizer(_ g: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            guard let surface, surface.bounds.contains(touch.location(in: surface)) else { return false }
            // An edge handle has its own (`EdgePuck`), and it is drawn over the blocks.
            if touch.view is EdgePuck.Pad { return false }
            if !holding { owner.onTouch() }
            return true
        }

        func gestureRecognizerShouldBegin(_ g: UIGestureRecognizer) -> Bool {
            guard let surface else { return false }
            return owner.mayHold(g.location(in: surface), surface.bounds.width)
        }

        func gestureRecognizer(_ g: UIGestureRecognizer,
                               shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
            // Nor beside the tap on this very surface: lifting after a hold would be a tap as well, and
            // one touch would mark a range and put a task down in it.
            !(other is UIPanGestureRecognizer) && !(other is UILongPressGestureRecognizer)
                && !(other is UITapGestureRecognizer)
        }
    }
}

extension UIView {
    /// The nearest scroll view this is inside: the day's, for anything drawn on the hours.
    var enclosingScroll: UIScrollView? {
        var up = superview
        while let v = up {
            if let scroll = v as? UIScrollView { return scroll }
            up = v.superview
        }
        return nil
    }
}

/// One end of the block that is picked out, as something a finger can take hold of.
///
/// On the edge, half above the line and half below, so its size has nothing to do with how long the
/// block is. It drags at once, with no hold to wait through: a hold is what you pay to prove you did
/// not mean to scroll, and aiming at a ring that is only there because you picked this block is proof
/// enough. The recogniser begins on the touch itself, so the scrolling under it never starts.
struct EdgePuck: UIViewRepresentable {
    let grab: BlockGrab
    /// "9:30", said as the handle's value.
    let value: String
    /// Where the finger is, down from the top of the day.
    var onHold: (CGFloat) -> Void
    var onMove: (CGFloat) -> Void
    var onEnd: (Bool) -> Void
    /// A quarter hour later, or earlier: what VoiceOver's swipe up and down do.
    var onStep: (Int) -> Void

    static let side: CGFloat = 34

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> Pad {
        let view = Pad()
        view.backgroundColor = .clear
        let press = UILongPressGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.held(_:)))
        press.minimumPressDuration = 0
        view.addGestureRecognizer(press)
        view.isAccessibilityElement = true
        view.accessibilityTraits = .adjustable
        view.accessibilityLabel = grab == .top ? "Start" : "End"
        view.accessibilityIdentifier = grab == .top ? "calendar.grip.top" : "calendar.grip.bottom"
        return view
    }

    func updateUIView(_ view: Pad, context: Context) {
        context.coordinator.owner = self
        // On the view itself: SwiftUI's own accessibility modifiers reach a representable once.
        view.accessibilityValue = value
        view.step = onStep
    }

    static func dismantleUIView(_ view: Pad, coordinator: Coordinator) { coordinator.letGo() }

    final class Pad: UIView {
        var step: (Int) -> Void = { _ in }
        override func accessibilityIncrement() { step(TimelineLayout.snapMinutes) }
        override func accessibilityDecrement() { step(-TimelineLayout.snapMinutes) }
    }

    @MainActor
    final class Coordinator: NSObject {
        var owner: EdgePuck
        private var holding = false
        init(_ owner: EdgePuck) { self.owner = owner }

        @objc func held(_ g: UILongPressGestureRecognizer) {
            // The pad travels with the finger, so it cannot be what the finger is measured against.
            let y = g.location(in: g.view?.enclosingScroll).y
            switch g.state {
            case .began:
                holding = true
                UIImpactFeedbackGenerator(style: .rigid).impactOccurred(intensity: 0.5)
                owner.onHold(y)
            case .changed:
                owner.onMove(y)
            case .ended:
                holding = false
                owner.onMove(y)
                owner.onEnd(true)
            case .cancelled, .failed:
                guard holding else { return }
                holding = false
                owner.onEnd(false)
            default:
                break
            }
        }

        func letGo() {
            guard holding else { return }
            holding = false
            let end = owner.onEnd
            DispatchQueue.main.async { end(false) }
        }
    }
}

/// What is being done to the hours on screen right now, wherever the finger is — `Editing` in
/// `TimelineView.kt`.
///
/// Above the columns rather than inside one: several days are several columns, and only one of them
/// can be under a finger at a time.
@MainActor
final class DayHands: ObservableObject {
    /// The block in hand.
    @Published var hold: BlockHold?
    /// Where a finger just left a block, drawn there until the index says the same thing. The write
    /// and the reindex are a moment behind, and without this the block sprang back and then jumped.
    @Published var settling: BlockDrag?
    /// The block a hold picked out. Its ends get handles you can actually hit.
    @Published var selected: String?
    /// The range being marked on bare hours, and whose hours they are.
    @Published var mark: RangeMark?
    @Published var markDay: LocalDate?

    /// Which recogniser has the finger that `hold` and `mark` are about. A second finger on a handle
    /// while the first holds a block hears nothing and moves nothing.
    enum Holder { case hours, top, bottom }
    private(set) var holder: Holder?

    private var endedAt: CFTimeInterval = 0

    var idle: Bool { hold == nil && mark == nil }

    /// Whether the touch that is ending was a hold, so that the button under it must not also open
    /// the block. Both hear about the same lift, in an order nobody promises.
    var ateTouch: Bool { !idle || CACurrentMediaTime() - endedAt < 0.4 }

    func newTouch() { if idle { endedAt = 0 } }

    func take(_ block: BlockHold?, by who: Holder) {
        guard idle, let block else { return }
        holder = who
        hold = block
    }

    func take(_ range: RangeMark, on day: LocalDate) {
        guard idle else { return }
        holder = .hours
        mark = range
        markDay = day
    }

    func move(to y: CGFloat, hourHeight: CGFloat, by who: Holder) {
        guard holder == who else { return }
        hold?.move(to: Double(y), hourHeight: Double(hourHeight))
        mark?.move(to: Double(y), hourHeight: Double(hourHeight))
    }

    func finish() {
        holder = nil
        hold = nil
        mark = nil
        markDay = nil
        endedAt = CACurrentMediaTime()
    }

    /// The days under the hands have changed: nothing that was going on is about these.
    func letGo() {
        finish()
        settling = nil
        selected = nil
    }

    /// Where a block is drawn: in the hand, where the hand left it, or nil for where the file has it.
    func shown(_ nodeId: String) -> BlockDrag? {
        if let drag = hold?.drag, drag.nodeId == nodeId { return drag }
        if let settling, settling.nodeId == nodeId { return settling }
        return nil
    }
}
