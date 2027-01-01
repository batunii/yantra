import SwiftUI
import UIKit
import YantraCore

/// The row being carried on a page or a list: hold one, and it follows the finger up and down
/// (`PageRow` in NodePageScreen.kt). Where it goes is `RowLift`'s, in the core; this is the finger.
///
/// Nothing is written until the finger goes up, and nothing at all when the system takes the touch
/// away: a call, the app switcher, a page that changed underneath.
final class RowLifter: ObservableObject {
    /// The rows as they read under the finger. Nil when none is carried.
    @Published fileprivate(set) var lift: RowLift<String>?
    /// Where each row is laid out, in the column's own space.
    fileprivate var frames: [String: CGRect] = [:]
    /// From the moment a row is picked up until just after it is let go. The touch that carried it also
    /// ends as a tap on whatever is under it, and that must do nothing.
    fileprivate(set) var busy = false
    /// A finger has a row up.
    fileprivate(set) var carrying = false
    fileprivate var stop: () -> Void = {}

    static let space = "rows"

    /// Puts the row back and writes nothing.
    func cancel() { stop() }

    /// The page has been drawn in its new order, so the picture of it is not needed.
    func settled() { if !carrying, lift != nil { lift = nil } }

    /// A row's own tap, when it is one.
    func tap(_ action: () -> Void) { if !busy { action() } }
}

/// What a page says about its rows.
struct LiftRules {
    /// The rows that change places with each other, as drawn.
    let keys: [String]
    /// How long to hold this row to pick it up. Nil for one that stays where it is.
    let hold: (String) -> TimeInterval?
    /// A row is about to be picked up: what it is called once whatever was open has been saved, or nil
    /// when it must stay. `true` when the page has changed and has to be laid out first.
    let begin: (String) -> (key: String, wait: Bool)?
    /// Let go, and now this far down the rows. True when the page will be drawn in the new order a
    /// moment from now, and false when it is already, or nothing was moved.
    let drop: (String, Int) -> Bool
    /// Held and let go where it was.
    let held: (String) -> Void
    /// Set when the page is ordered by something other than the hand: the row lifts and does not
    /// travel, and this says why.
    let sorted: (() -> Void)?

    /// Android picks a row up at three quarters of the system's long press, to be ahead of the field
    /// in it, and a picture at the whole of it: a finger rests on a picture before it scrolls.
    static let row: TimeInterval = 0.375, picture: TimeInterval = 0.5
}

private struct RowFrames: PreferenceKey {
    static var defaultValue: [String: CGRect] = [:]
    static func reduce(value: inout [String: CGRect], nextValue: () -> [String: CGRect]) {
        value.merge(nextValue()) { _, new in new }
    }
}

extension View {
    /// On the column holding the rows, inside its scroll view.
    func carriesRows(_ lifter: RowLifter, _ rules: LiftRules) -> some View {
        coordinateSpace(name: RowLifter.space)
            .onPreferenceChange(RowFrames.self) { lifter.frames = $0 }
            .background(LiftSurface(lifter: lifter, rules: rules).accessibilityHidden(true))
    }

    /// On each row. `grip`, whether it can be carried, and so shows its handle while one is.
    func liftable(_ key: String, _ lifter: RowLifter, grip: Bool) -> some View {
        modifier(Liftable(lifter: lifter, key: key, grip: grip))
    }
}

/// A row, drawn where it is being carried to. Only its place on the screen: its layout stays as it was
/// until the page is written, so an open field or a loading picture in it is never rebuilt.
private struct Liftable: ViewModifier {
    @ObservedObject var lifter: RowLifter
    let key: String
    let grip: Bool
    @Environment(\.y) private var y

    func body(content: Content) -> some View {
        let lift = lifter.lift
        let mine: Bool = lift?.key == key
        let offset: CGFloat = lift.map { CGFloat($0.offset(of: key)) } ?? 0
        // The ones that step aside do it smoothly; the carried one stays on the finger, which does not.
        let motion: Animation? = mine || lift == nil ? nil : .spring(response: 0.3, dampingFraction: 0.85)
        content
            .background { if mine { raised } }
            .overlay(alignment: .leading) { if grip, lift != nil { handle(mine) } }
            .scaleEffect(mine ? 1.02 : 1)
            .offset(y: offset)
            .animation(motion, value: offset)
            .background(GeometryReader { g in
                Color.clear.preference(key: RowFrames.self, value: [key: g.frame(in: .named(RowLifter.space))])
            })
            .zIndex(mine ? 1 : 0)
    }

    /// Height, not an outline (`Modifier.carried`).
    private var raised: some View {
        RoundedRectangle(cornerRadius: 16).fill(y.cardBg).shadow(color: .black.opacity(0.28), radius: 12, y: 4)
    }

    private func handle(_ mine: Bool) -> some View {
        YantraIcon(mark: .drag, size: YantraIcons.small, tint: mine ? y.accent : y.dim)
            .opacity(mine ? 1 : 0.35)
            .offset(x: -16)
            .allowsHitTesting(false).accessibilityHidden(true)
    }
}

/// Hangs the press on the scroll view the rows are in.
///
/// UIKit's, for the reason `PageSwipe` gives: a page has representables in it, and a SwiftUI gesture
/// round one never fires. On the scroll view, which is above everything in it and which has to be
/// stopped while a row is carried.
private struct LiftSurface: UIViewRepresentable {
    let lifter: RowLifter
    let rules: LiftRules

    func makeUIView(context: Context) -> Marker {
        let view = Marker()
        // A measure of where the rows are. It takes no touch from them.
        view.isUserInteractionEnabled = false
        view.coordinator = context.coordinator
        context.coordinator.marker = view
        return view
    }

    func updateUIView(_ view: Marker, context: Context) { context.coordinator.rules = rules }

    static func dismantleUIView(_ view: Marker, coordinator: Coordinator) { coordinator.detach() }

    func makeCoordinator() -> Coordinator { Coordinator(lifter: lifter, rules: rules) }

    final class Marker: UIView {
        weak var coordinator: Coordinator?
        override func didMoveToWindow() {
            super.didMoveToWindow()
            if window == nil { coordinator?.detach() } else { coordinator?.attach(from: self) }
        }
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        let lifter: RowLifter
        var rules: LiftRules
        weak var marker: UIView?
        private weak var scroll: UIScrollView?
        private var press: UILongPressGestureRecognizer?
        private var link: CADisplayLink?
        /// Picked up, and waiting for the page to be laid out again before it is carried.
        private var waiting: (key: String, turns: Int)?
        /// Where the finger went down across, which the row does not follow.
        private var startX: CGFloat = 0
        private var strayed = false
        private let tick = UISelectionFeedbackGenerator()

        init(lifter: RowLifter, rules: LiftRules) { self.lifter = lifter; self.rules = rules }

        func attach(from view: UIView) {
            var up = view.superview
            while let v = up, !(v is UIScrollView) { up = v.superview }
            guard let found = up as? UIScrollView, found !== scroll else { return }
            detach()
            let g = UILongPressGestureRecognizer(target: self, action: #selector(pressed(_:)))
            g.delegate = self
            g.minimumPressDuration = LiftRules.row
            found.addGestureRecognizer(g)
            press = g
            scroll = found
            lifter.stop = { [weak self] in self?.interrupt() }
        }

        func detach() {
            finish()
            if let press { press.view?.removeGestureRecognizer(press) }
            press = nil
            scroll = nil
        }

        /// The finger is still down and the touch is no longer a carry.
        private func interrupt() {
            guard lifter.lift != nil || waiting != nil else { return }
            // Turned off it reports itself cancelled, which is what puts the row back.
            press?.isEnabled = false
            press?.isEnabled = true
            finish()
        }

        private func row(at point: CGPoint) -> String? {
            rules.keys.first { key in
                guard let f = lifter.frames[key] else { return false }
                return point.y >= f.minY && point.y < f.maxY
            }
        }

        func gestureRecognizer(_ g: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            // One finger, one row; and a hold in the words being written belongs to them.
            guard lifter.lift == nil, waiting == nil, let marker else { return false }
            var view = touch.view
            while let v = view, v !== scroll {
                if v is UITextView || v is UITextField { return false }
                view = v.superview
            }
            guard let key = row(at: touch.location(in: marker)), let hold = rules.hold(key) else { return false }
            (g as? UILongPressGestureRecognizer)?.minimumPressDuration = hold
            return true
        }

        /// Alongside everything, as `PageSwipe` is: what else the touch was going to do is stopped by
        /// `RowLifter.busy`, which does not depend on who wins. Not with a row's own swipe: a row is
        /// carried or swiped, whichever came first.
        func gestureRecognizer(_ g: UIGestureRecognizer,
                               shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
            !(other is UIPanGestureRecognizer) || other === scroll?.panGestureRecognizer
        }

        @objc func pressed(_ g: UILongPressGestureRecognizer) {
            guard let marker else { return }
            let at = g.location(in: marker)
            switch g.state {
            case .began: pickUp(at)
            case .changed:
                if abs(at.x - startX) > CGFloat(RowLift<String>.slop) { strayed = true }
                follow()
            case .ended: letGo()
            default: finish()
            }
        }

        private func pickUp(_ at: CGPoint) {
            guard let key = row(at: at), rules.hold(key) != nil, let begun = rules.begin(key) else { return }
            startX = at.x
            strayed = false
            lifter.busy = true
            lifter.carrying = true
            // The page must not go with the finger.
            scroll?.panGestureRecognizer.isEnabled = false
            tick.prepare()
            tick.selectionChanged()
            waiting = (begun.key, begun.wait ? 2 : 0)
            if !begun.wait { carry() }
            let link = CADisplayLink(target: self, selector: #selector(frame(_:)))
            link.add(to: .main, forMode: .common)
            self.link = link
        }

        /// The row is where it was laid out, and from now on where the finger is.
        private func carry() {
            guard let held = waiting, let marker, let press else { return }
            waiting = nil
            let rows: [RowLift<String>.Row] = rules.keys.compactMap { key in
                lifter.frames[key].map { .init(key: key, top: Double($0.minY), height: Double($0.height)) }
            }
            guard rows.count == rules.keys.count else { return }
            let y = Double(press.location(in: marker).y)
            lifter.lift = RowLift(held.key, of: rows, at: y)
        }

        private func follow() {
            guard var lift = lifter.lift, let marker, let press else { return }
            let y = Double(press.location(in: marker).y)
            guard rules.sorted == nil else {
                // It lifts, so that a hold still selects, and stays.
                if abs(y - lift.origin) > RowLift<String>.slop { strayed = true }
                return
            }
            let changed = lift.move(to: y)
            lifter.lift = lift
            if changed { tick.selectionChanged() }
        }

        /// Sixty times a second or more: the page goes along under a finger near its edge.
        @objc private func frame(_ link: CADisplayLink) {
            if let held = waiting {
                if held.turns > 0 { waiting = (held.key, held.turns - 1) } else { carry() }
                return
            }
            guard rules.sorted == nil, let lift = lifter.lift, let scroll, let press else { return }
            let inset = scroll.adjustedContentInset
            let y = press.location(in: scroll).y - scroll.contentOffset.y - inset.top
            let height = scroll.bounds.height - inset.top - inset.bottom
            let push = lift.push(at: Double(y), of: Double(height))
            guard push != 0 else { return }
            let first = -inset.top
            let last = max(first, scroll.contentSize.height - scroll.bounds.height + inset.bottom)
            // 14 points a frame at the most, at sixty frames a second.
            let step = CGFloat(push * 14 * min((link.targetTimestamp - link.timestamp) * 60, 2))
            let next = min(max(scroll.contentOffset.y + step, first), last)
            guard next != scroll.contentOffset.y else { return }
            scroll.contentOffset.y = next
            follow()
        }

        private func letGo() {
            // Let go before the page was laid out again: still held, and not moved.
            if waiting != nil { carry() }
            follow()
            guard let lift = lifter.lift else { finish(); return }
            let travelled: Bool = strayed || lift.moved || lift.travel > RowLift<String>.slop
            guard travelled else {
                finish()
                rules.held(lift.key)
                return
            }
            if let why = rules.sorted {
                finish()
                why()
                return
            }
            guard let to = lift.target else { finish(); return }
            UIImpactFeedbackGenerator(style: .rigid).impactOccurred(intensity: 0.7)
            let waits = rules.drop(lift.key, to)
            finish(keeping: waits)
            guard waits else { return }
            // The new order is on its way. If it never comes, the page is not left in a picture of it.
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { [weak lifter] in lifter?.settled() }
        }

        private func finish(keeping: Bool = false) {
            link?.invalidate()
            link = nil
            waiting = nil
            lifter.carrying = false
            scroll?.panGestureRecognizer.isEnabled = true
            if !keeping, lifter.lift != nil { lifter.lift = nil }
            guard lifter.busy else { return }
            // After the tap that the same touch may end as.
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) { [weak self] in
                guard let self, self.link == nil else { return }
                self.lifter.busy = false
            }
        }
    }
}
