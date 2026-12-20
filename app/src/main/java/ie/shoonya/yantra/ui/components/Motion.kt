package ie.shoonya.yantra.ui.components

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/*
 * Motion inside a screen — the small cousin of [ScreenMotion].
 *
 * Two shapes, both built from [ARRIVE_MS] and [LEAVE_MS] so they read as the same hand as the rows
 * that arrive and the pages that change:
 *
 *  - **Swap** ([swapThrough]): one state of a region gives way to another — a timer that finishes,
 *    a search that finds nothing, a calendar that changes from month to day. The old state is gone
 *    (fast, linear) before the new one shows, and the new one rises a few dp as it fades up. Two
 *    states' words are never legible on top of each other, which is the rule the nav keeps too.
 *  - **Reveal** ([revealIn]/[revealOut]): a part opens beneath what you pressed — a section, an
 *    editor. Height is a spring (spatial things travel on springs), the contents fade up once there
 *    is room for them.
 *
 * Nothing repeats and nothing bounces; the system's animator scale applies to all of it.
 */

/** Where a region's size travels while its contents swap: soft, no visible overshoot. */
val SizeSpring = spring(
    dampingRatio = 0.9f,
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = IntSize.VisibilityThreshold,
)

/**
 * Out, then in: the old contents fade away in [LEAVE_MS]; the new fade up after them, rising
 * [rise]px. [sizeAnimated] false leaves the region its own size (for one that fills the screen anyway).
 */
fun swapThrough(rise: Int = 0, sizeAnimated: Boolean = true): ContentTransform {
    val enter = fadeIn(tween(ARRIVE_MS, delayMillis = LEAVE_MS, easing = LinearOutSlowInEasing)) +
        if (rise != 0) {
            slideInVertically(tween(ARRIVE_MS, delayMillis = LEAVE_MS, easing = LinearOutSlowInEasing)) { rise }
        } else {
            EnterTransition.None
        }
    val exit = fadeOut(tween(LEAVE_MS, easing = LinearEasing))
    return ContentTransform(
        targetContentEnter = enter,
        initialContentExit = exit,
        sizeTransform = if (sizeAnimated) SizeTransform(clip = false) { _, _ -> SizeSpring } else null,
    )
}

/** A part opening beneath what you pressed: height on a spring, then the words fade up. */
val revealIn: EnterTransition =
    expandVertically(
        spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntSize.VisibilityThreshold),
        expandFrom = Alignment.Top,
    ) + fadeIn(tween(ARRIVE_MS, delayMillis = 40, easing = LinearOutSlowInEasing))

/** …and closing: the words go first and fast, the height follows. */
val revealOut: ExitTransition =
    fadeOut(tween(LEAVE_MS, easing = LinearEasing)) +
        shrinkVertically(
            spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium, visibilityThreshold = IntSize.VisibilityThreshold),
            shrinkTowards = Alignment.Top,
        )

/** A thing that appears in place without moving anything else (an overlay, a chip row). */
val appearIn: EnterTransition = fadeIn(tween(ARRIVE_MS, easing = LinearOutSlowInEasing))
val appearOut: ExitTransition = fadeOut(tween(LEAVE_MS, easing = LinearEasing))

/** The placement spring rows use in [arrives], for things that move but are not lazy items. */
val PlaceSpring = spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold)
