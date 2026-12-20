@file:OptIn(ExperimentalSharedTransitionApi::class)

package ie.shoonya.yantra.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.scaleOut
import androidx.compose.animation.expandIn
import androidx.compose.animation.shrinkOut
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry

/**
 * How one screen gives way to another — every number for it, in one place.
 *
 * Two movements, chosen by where you are going rather than by where you came from:
 *
 *  - **Drill** (shared x-axis): into content — a list, a task, a view, a sketch — and back out of
 *    it. The page you are leaving steps a third of the way left; the one you are opening comes from
 *    a third of the way right. Back is the mirror, so the axis always says "deeper" or "shallower".
 *  - **Rise**: up onto a tool — the calendar, stats, search, settings, focus. The tool comes up a
 *    short way from below while what was under it simply fades, because nothing about the screen
 *    beneath moved; you put something over it. Back lets the tool sink, and the page beneath comes
 *    back to full size from a breath smaller.
 *
 * Both keep the one rule the old single transition was written for: the outgoing screen is gone
 * ([OUT_MS], fast and linear) before the incoming one starts to show ([IN_MS], after it), so at no
 * frame are two screens' words legible on top of each other. The spatial part is a spring, so a
 * predictive back gesture can seek it and a release finishes it from wherever the thumb left it.
 *
 * The system's animator scale applies to all of it — "remove animations" makes every one instant.
 */
object ScreenMotion {
    /** The outgoing screen's fade. Nobody watches a thing go. */
    const val OUT_MS = 90

    /** The incoming screen's fade, starting once [OUT_MS] has finished. */
    const val IN_MS = 210

    /** Where things travel: soft, never a bounce you could notice. */
    val slide = spring<IntOffset>(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)

    private val fadeAway = tween<Float>(OUT_MS, easing = LinearEasing)
    private val fadeUp = tween<Float>(IN_MS, delayMillis = OUT_MS, easing = LinearEasing)

    /** The routes that are tools rather than content: they rise over what you were on. */
    private val tools = listOf("calendar", "stats", "search", "settings", "focus")

    private fun NavBackStackEntry.isTool(): Boolean {
        val route = destination.route ?: return false
        return tools.any { route == it || route.startsWith("$it/") || route.startsWith("$it?") }
    }

    /** A task's or a smart list's page: opens out of its row (pageReveal). */
    private fun NavBackStackEntry.isPage(): Boolean =
        destination.route?.let { it.startsWith("node/") || it.startsWith("smart/") } == true

    private fun NavBackStackEntry.isSplash(): Boolean = destination.route == "splash"

    // ---- Drill: the shared x-axis -----------------------------------------------------------

    private fun drillIn(forward: Boolean): EnterTransition =
        slideInHorizontally(slide) { if (forward) it / 3 else -it / 3 } + fadeIn(fadeUp)

    private fun drillOut(forward: Boolean): ExitTransition =
        slideOutHorizontally(slide) { if (forward) -it / 3 else it / 3 } + fadeOut(fadeAway)

    // ---- Rise: a tool over the page ---------------------------------------------------------

    /** A tenth of the screen: far enough to read as "up", short enough not to be a sheet. */
    private val riseIn: EnterTransition = slideInVertically(slide) { it / 10 } + fadeIn(fadeUp)
    private val sinkOut: ExitTransition = slideOutVertically(slide) { it / 10 } + fadeOut(fadeAway)

    /** What is under a tool stays put and only fades — it did not go anywhere. */
    private val underOut: ExitTransition = fadeOut(fadeAway)

    /** …and comes back from a breath smaller, as though the tool had been lifted off it. */
    private val underIn: EnterTransition =
        fadeIn(fadeUp) + scaleIn(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.96f)

    // ---- The four NavHost hooks -------------------------------------------------------------

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        when {
            initialState.isSplash() -> fadeIn(tween(IN_MS, easing = LinearEasing))
            targetState.isTool() -> riseIn
            // A page draws its own opening (pageReveal); this only holds it on screen meanwhile.
            targetState.isPage() -> fadeIn(tween(PAGE_HOLD_MS, easing = LinearEasing), initialAlpha = 0.99f)
            else -> drillIn(forward = true)
        }
    }

    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        when {
            initialState.isSplash() -> fadeOut(fadeAway)
            targetState.isTool() -> underOut
            // What a page opens over stays exactly where it was until the page has opened.
            targetState.isPage() -> fadeOut(tween(PAGE_HOLD_MS, easing = LinearEasing), targetAlpha = 0.99f)
            else -> drillOut(forward = true)
        }
    }

    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        when {
            initialState.isTool() -> underIn
            initialState.isPage() -> fadeIn(tween(PAGE_CLOSE_HOLD_MS, easing = LinearEasing), initialAlpha = 0.99f)
            else -> drillIn(forward = false)
        }
    }

    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        when {
            initialState.isTool() -> sinkOut
            initialState.isPage() -> fadeOut(tween(PAGE_CLOSE_HOLD_MS, easing = LinearEasing), targetAlpha = 0.99f)
            else -> drillOut(forward = false)
        }
    }

    // ---- A name carried from a row to its page ----------------------------------------------

    /** The same spring the pages travel on, so the name and its page arrive together. */
    internal val titleBounds = BoundsTransform { _: Rect, _: Rect ->
        spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = Rect.VisibilityThreshold)
    }

    /** The small name lets go as the big one comes in; the same words, so the overlap reads as one. */
    internal val titleOut: ExitTransition = fadeOut(tween(140, easing = LinearEasing))
    internal val titleIn: EnterTransition = fadeIn(tween(180, delayMillis = 40, easing = LinearEasing))
}

/** The layout every screen's shared element is matched in. Null outside the app's NavHost. */
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** The NavHost destination's own enter/exit scope. Null outside the app's NavHost. */
val LocalNavAnimatedScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

private val Rect.Companion.VisibilityThreshold: Rect
    get() = Rect(0.5f, 0.5f, 0.5f, 0.5f)

/**
 * A name that is the same thing on two screens — a row's title and the page it opens.
 *
 * While the screens change, the name travels from where it was to where it is going and grows into
 * the page's large title: both drawings are scaled to the travelling box by height, pinned at their
 * top-left, so the first letters move together and the words never re-wrap mid-flight. The two
 * drawings crossfade on the way, which is what lets this be honest when the row shows the name
 * ellipsized and the page shows it whole.
 *
 * Keyed by [key] — "title-<node id>" by convention. Where there is no NavHost around it (a preview,
 * a widget, a test) or [enabled] is false, it is nothing at all.
 *
 * Put it on the words only, after any padding, so the box that travels is the text's own.
 */
@Composable
fun Modifier.sharedTitle(key: String, enabled: Boolean = true, text: String? = null): Modifier {
    // Remember the words even where nothing can travel, so the page opened from here can still
    // show its title on its first frame instead of an empty header while it reads the files.
    if (text != null && text.isNotBlank()) {
        androidx.compose.runtime.SideEffect { TitleHints.note(key, text) }
    }
    // The name no longer flies between screens (see RowOrigin): it only says where it is, so the
    // page it opens can grow out of that spot and shrink back into it.
    if (!enabled || !LocalTitlesTravel.current) return this
    return this.onGloballyPositioned { c ->
        val root = c.findRootCoordinates().size.height
        if (root > 0) RowOrigin.note(key, c.boundsInWindow().center.y / root)
    }
}

/**
 * Whether the screen change under way opens or leaves a page (a task's, a list's, a smart list's).
 *
 * Names travel between a row and its page, and only then. They are matched by key, and the Week and
 * the calendar's tray show the same tasks, so going from one to the other flew every name across —
 * drawn above the whole screen, as shared elements are in flight, and so over the calendar's bottom
 * bar until the move ended: a row that showed for a moment and was gone. Set by the NavHost as the
 * destination changes (AppNav).
 */
object TitleTravel {
    var pageMove by androidx.compose.runtime.mutableStateOf(true)

    /** The routes that are pages: what a row's name may travel to and back from. */
    fun isPage(route: String?): Boolean = route != null && (route.startsWith("node/") || route.startsWith("smart/"))
}

/** The key a node's name travels under, between its row and its page. */
fun titleKey(nodeId: String): String = "title-$nodeId"

/**
 * Whether titles in this part of the screen can travel. False on a page you can't see.
 *
 * Home's pager keeps the page beside the one on screen composed, so a swipe has something to show.
 * The same task is often on both — on the Week and inside Today — and a name travels from wherever
 * its key is found, so opening Today sent one of its tasks' names in from the left edge, out of
 * the Week page that was sitting there out of sight. Only the page you are looking at may send.
 */
val LocalTitlesTravel = androidx.compose.runtime.staticCompositionLocalOf { true }

/**
 * What each title last said where it was shown, by [titleKey].
 *
 * A page reads its node from the database, which takes a few frames — the whole of a screen
 * transition, on a slow phone. Until then it had no title, so the travelling title had nowhere to
 * land and the page arrived as an empty header with a placeholder word in it, the rows popped in,
 * and only then did the name fly over them. The row that was tapped already knew the words; this
 * is where it leaves them. A page shows [of] until its own node has loaded, then its own.
 *
 * Bounded, least recently seen first out: these are a few hundred short strings at most.
 */
object TitleHints {
    private val seen = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > 500
    }

    @Synchronized
    fun note(key: String, text: String) {
        seen[key] = text
    }

    @Synchronized
    fun of(key: String): String? = seen[key]
}


/**
 * Where on the screen each row last stood, so a page can open out of its row and close back into it.
 *
 * This replaced a title that flew from the row to the page in the shared-element overlay. That
 * flight could not survive the predictive back swipe: a swipe let go of halfway, or a fast one,
 * left the name stranded over the page or jumping across the Week, on navigation 2.8 and 2.9 alike.
 * Growing the page from the row's height keeps the sense of where it came from, and every frame of
 * it belongs to the page itself — so a swipe can scrub it, cancel it or finish it like any other
 * screen move, and nothing is ever left behind.
 *
 * Fractions of the window's height, 0 at the top. [opened] keeps the origin a page was opened from,
 * captured as it opens: by the time it closes, its own large title has reported a position under
 * the same key, and the row it came from is no longer laid out.
 */
object RowOrigin {
    private val at = HashMap<String, Float>()
    private val opened = HashMap<String, Float>()

    /**
     * Whether the screen change under way opened something (true) or closed it (false). Set by the
     * NavHost's destination listener (AppNav) before either screen is composed for the move.
     */
    private val shown = HashSet<String>()
    // Snapshot state, so a screen recomposes the moment a back gesture is committed.
    private var stack by androidx.compose.runtime.mutableStateOf(listOf<String>())

    /** True the first time an entry is drawn, false after. */
    fun firstShow(entryId: String): Boolean = shown.add(entryId)

    /** Whether an entry is still on the back stack: covered by another screen, not closed. */
    fun inStack(entryId: String): Boolean = entryId in stack

    /** Told by the NavHost's destination listener (AppNav) which entry is now on top. */
    fun arrived(entryId: String) {
        val i = stack.indexOf(entryId)
        stack = if (i >= 0) stack.subList(0, i + 1).toList() else stack + entryId
    }

    /** Whether this entry is the one on top: being left without having been closed is a back gesture. */
    fun onTop(entryId: String): Boolean = stack.lastOrNull() == entryId

    fun note(key: String, fraction: Float) { at[key] = fraction.coerceIn(0f, 1f) }

    /** Called as a page opens: where its row was, remembered for the way back. */
    fun opening(nodeId: String): Float = (at[titleKey(nodeId)] ?: 0.5f).also { opened[nodeId] = it }

    /** Where a page that is closing should shrink back to. */
    fun closing(nodeId: String): Float = opened[nodeId] ?: at[titleKey(nodeId)] ?: 0.5f
}


/**
 * A page opening out of the row it was tapped on, and closing back into it.
 *
 * The screen beneath stays exactly where it is. The page is drawn clipped to a card that starts as
 * a band at the row's height, inset from the sides with round corners, and opens to the whole
 * screen as the corners square off; going back folds it into that band again. Every frame belongs
 * to the page itself — nothing is drawn in an overlay — so the predictive back swipe can scrub it,
 * let go of it or finish it, and there is nothing to strand.
 */
@Composable
fun Modifier.pageReveal(
    transition: androidx.compose.animation.core.Transition<androidx.compose.animation.EnterExitState>,
    originY: Float,
    entryId: String,
): Modifier {
    // Both directions run on their own clock, started once a frame has been drawn. Drawing the
    // other screen — the page on the way in, the Week on the way out — can take a quarter of a
    // second, and an animation tied to the screen change had nearly finished before its first
    // frame showed: the page popped in and cut out. ScreenMotion holds both screens on screen
    // long enough for these to play (PAGE_HOLD_MS).
    // Only a page being opened opens, and only a page being closed folds. A list page that a task
    // opens over, or that a closed task returns to, never went anywhere: it used to fold away and
    // open again too, so going into a task from a list played the card twice.
    val root = androidx.compose.runtime.remember(transition) {
        generateSequence<androidx.compose.animation.core.Transition<*>>(transition) { it.parentTransition }.last()
    }
    // A back swipe composes the screen it reveals before the move is decided: that is not an opening.
    // An entry opens the first time it is ever drawn and never again: a list a task closes back
    // onto, or one a back swipe reveals, was drawn before.
    val openedNow = androidx.compose.runtime.remember { RowOrigin.firstShow(entryId) }
    val opening = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(if (openedNow) 0f else 1f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!openedNow) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        opening.animateTo(1f, tween(PAGE_OPEN_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    // A back swipe scrubs the screen change by hand. Then the fold follows the finger — the screen
    // beneath was drawn when the swipe began, so there is no long frame to lose — and a let-go
    // reverses it or finishes it from wherever it was. A swipe that began is remembered until the
    // page is gone, so its last stretch is not handed to the other clock mid-move.
    val scrubbed = androidx.compose.runtime.remember { BooleanArray(1) }
    if (root.isSeeking) scrubbed[0] = true
    // Covered by a page opening over it, as opposed to being closed or swiped away by hand.
    val goingOut = transition.targetState == androidx.compose.animation.EnterExitState.PostExit
    // Covered: something newer was opened over it. Previewing: a back gesture is under way and has
    // not been committed — the page is still on top, and the fold follows the system's back progress.
    val covered = goingOut && RowOrigin.inStack(entryId) && !RowOrigin.onTop(entryId)
    val previewing = goingOut && RowOrigin.onTop(entryId)
    val wasPreview = androidx.compose.runtime.remember { BooleanArray(1) }
    if (previewing || root.isSeeking) wasPreview[0] = true
    // Set once the fold's own clock has taken over from the gesture; until then the gesture's value
    // is drawn, so the frame between a commit and that hand-over doesn't flash the page back open.
    val handedOver = androidx.compose.runtime.remember { BooleanArray(1) }
    val byHand by transition.animateFloat(
        transitionSpec = { tween(PAGE_FOLD_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing) },
        label = "page fold",
    ) { if (it == androidx.compose.animation.EnterExitState.PostExit) 0f else 1f }
    val fold = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
    // Leaving because it was closed (a pop), not because something opened over it.
    val leaving = goingOut && !RowOrigin.inStack(entryId)
    // The finger drives the fold only while it is down. Once it lets go the fold finishes on its own
    // clock from wherever the finger left it — the screen change itself ends in a few frames after
    // a swipe, which cut the card off half-closed.
    val byFinger = previewing || root.isSeeking
    androidx.compose.runtime.LaunchedEffect(leaving, byFinger) {
        if (byFinger) return@LaunchedEffect
        if (leaving) {
            val from = if (wasPreview[0]) minOf(byHand, fold.value) else fold.value
            fold.snapTo(from)
            handedOver[0] = true
            if (!wasPreview[0]) androidx.compose.runtime.withFrameNanos { }
            fold.animateTo(0f, tween((PAGE_OWN_FOLD_MS * from).toInt().coerceAtLeast(120), easing = androidx.compose.animation.core.FastOutSlowInEasing))
        } else if (wasPreview[0]) {
            // Cancelled: open back up from where the finger left it.
            fold.snapTo(byHand)
            wasPreview[0] = false
            handedOver[0] = false
            fold.animateTo(1f, tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        } else fold.snapTo(1f)
    }
    val progress = {
        if (covered) 1f
        else minOf(opening.value, if (byFinger || (wasPreview[0] && !handedOver[0])) byHand else fold.value)
    }
    val y = ie.shoonya.yantra.ui.theme.Yantra.colors
    return this
        .graphicsLayer {
            val p = progress()
            if (p >= 0.999f) return@graphicsLayer
            val h = size.height
            val w = size.width
            val half = 36.dp.toPx()
            val cy = originY * h
            val top = androidx.compose.ui.util.lerp(cy - half, 0f, p).coerceAtLeast(0f)
            val bottom = androidx.compose.ui.util.lerp(cy + half, h, p).coerceAtMost(h)
            val inset = androidx.compose.ui.util.lerp(12.dp.toPx(), 0f, p)
            val radius = androidx.compose.ui.util.lerp(18.dp.toPx(), 0f, p)
            shape = object : androidx.compose.ui.graphics.Shape {
                override fun createOutline(
                    size: androidx.compose.ui.geometry.Size,
                    layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                    density: androidx.compose.ui.unit.Density,
                ) = androidx.compose.ui.graphics.Outline.Rounded(
                    androidx.compose.ui.geometry.RoundRect(
                        inset, top, w - inset, bottom,
                        androidx.compose.ui.geometry.CornerRadius(radius, radius),
                    ),
                )
            }
            clip = true
        }
        // The card itself is solid the whole way, a raised surface that becomes the page: it is
        // what you watch open out of the row and fold back into it.
        .drawBehind {
            val p = progress()
            // …and fades in the last stretch either way, so it never sits over the row it came from.
            if (p < 0.999f) drawRect(androidx.compose.ui.graphics.lerp(y.cardBg, y.page, p), alpha = (p / 0.18f).coerceIn(0f, 1f))
        }
        // Only the page's words fade: in once the card is well open, out before it closes.
        .graphicsLayer { alpha = ((progress() - 0.3f) / 0.45f).coerceIn(0f, 1f) }
}

/** How long a page takes to open out of its row. */
const val PAGE_OPEN_MS = 480

/**
 * How long either screen is kept while a page opens or folds — longer than the animation itself,
 * because its clock starts only after the first drawn frame (see pageReveal).
 */
const val PAGE_HOLD_MS = 700

/** The same on the way back: only as long as the fold, so the screen beneath answers taps at once. */
const val PAGE_CLOSE_HOLD_MS = 700

/**
 * The fold's own length, from fully open. The screen change is held PAGE_CLOSE_HOLD_MS from when a
 * back gesture begins; the finger's fold (PAGE_FOLD_MS) is over by about half of that, and whatever
 * is left of the card when the gesture is committed folds in this, well inside what remains.
 */
const val PAGE_OWN_FOLD_MS = 320

/** How long a page takes to fold back into its row. */
const val PAGE_FOLD_MS = 380
