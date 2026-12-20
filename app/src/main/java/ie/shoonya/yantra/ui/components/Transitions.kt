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
            else -> drillIn(forward = true)
        }
    }

    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        when {
            initialState.isSplash() -> fadeOut(fadeAway)
            targetState.isTool() -> underOut
            else -> drillOut(forward = true)
        }
    }

    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        if (initialState.isTool()) underIn else drillIn(forward = false)
    }

    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        if (initialState.isTool()) sinkOut else drillOut(forward = false)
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
    if (!enabled || !LocalTitlesTravel.current || !TitleTravel.pageMove) return this
    val shared = LocalSharedTransitionScope.current ?: return this
    val scope = LocalNavAnimatedScope.current ?: return this
    return with(shared) {
        this@sharedTitle.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = scope,
            enter = ScreenMotion.titleIn,
            exit = ScreenMotion.titleOut,
            boundsTransform = ScreenMotion.titleBounds,
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillHeight, Alignment.TopStart),
        )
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
