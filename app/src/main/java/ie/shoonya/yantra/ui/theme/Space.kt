package ie.shoonya.yantra.ui.theme

import androidx.compose.ui.unit.dp

/**
 * The distances the app is laid out in.
 *
 * Seven of them, because space is most of what this design is made of: with nothing drawn round or
 * under anything, the gap between two things is the only thing saying whether they belong together.
 * That only works if the same relationship is always the same distance — a group is always this far
 * from the next group, a screen's edge is always this far from its words — so the distances have
 * names and a screen picks one, it does not invent one.
 *
 * Roughly a doubling scale on a 4dp grid, with one deliberate off-grid value: the page margin, 22dp,
 * which was tuned by eye against the display face's left side bearing so a large title and a row of
 * small text under it look aligned and not merely *are*.
 */
object YantraSpace {
    /** Between a glyph and its own label; inside a control. */
    val xs = 4.dp

    /** Between two things that are one thing: a title and its note, a label and its group. */
    val s = 8.dp

    /** Between sibling controls: two chips, two keys. */
    val m = 12.dp

    /** Between a control and the next different thing. */
    val l = 16.dp

    /** From the edge of the screen to anything on it. The same value as `PAGE_MARGIN`. */
    val page = 22.dp

    /** Above a group. What a divider used to say. */
    val group = 28.dp

    /** Above a landmark: a new day, a new week, a new part of the screen. */
    val part = 48.dp
}
