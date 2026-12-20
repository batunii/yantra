package ie.shoonya.yantra.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import ie.shoonya.yantra.data.format.Markdown
import ie.shoonya.yantra.ui.theme.YantraColors

/**
 * Highlight and underline, drawn.
 *
 * Both are *marks* rather than styles (see [Markdown]): the letters are untouched and something is
 * drawn beside them, so neither can be a `SpanStyle`. The words a mark covers travel as a
 * [MARK_TAG] string annotation on the text that is laid out — put there by `inlineAnnotated` on a
 * read-only row and by `InlineTransformation` in a field — and [inlineMarks] reads them back off the
 * [TextLayoutResult] the text actually produced. One drawing path for both surfaces, and it is the
 * layout's own geometry, so a mark follows its words across a line wrap: each line the words reach
 * gets its own segment, measured from that line's glyphs.
 *
 * **Highlight is the Today wash.** The same band [Heading] runs through "Today" on the week — the
 * lower half of the line, 3dp proud on the left, 6dp past the end, 3dp corners — in the same accent
 * at the same strength ([highlighterInk]). A highlight in a note means what Today's means: look here.
 *
 * **Underline is the finishing pen.** The hand-drawn line [InkStrike] puts through a done task,
 * moved under the words: same path ([inkStrikePath]), same 2.2dp round-capped stroke, just below the
 * baseline instead of through the x-height. In the accent rather than the text colour: in the text
 * colour it reads as a typographic underline — which a broken link already wears — and the point
 * of drawing it by hand is that it is *your* mark, which in this app is the accent's job.
 *
 * The wobble is seeded from the words under it and the line they are on, never from anything that
 * changes on recomposition, so a line does not shimmer while a neighbouring word is typed.
 *
 * Everything is read in the draw phase through [layout], and cached until the layout changes:
 * nothing here recomposes or relays out anything.
 */

/** The annotation tag the mark ranges ride on. Its value is [markName]. */
const val MARK_TAG = "yantra.mark"

internal fun markName(kind: Markdown.Kind): String = when (kind) {
    Markdown.Kind.HIGHLIGHT -> "highlight"
    Markdown.Kind.UNDERLINE -> "underline"
    else -> error("$kind is not a mark")
}

/** The marks in [text] as it is stored, over their words (markers excluded). For a live field. */
internal fun markRanges(text: String): List<AnnotatedString.Range<String>> =
    Markdown.runs(text)
        .filter { it.kind.isMark && !it.inner.isEmpty() }
        .map { AnnotatedString.Range(markName(it.kind), it.inner.first, it.inner.last + 1) }

/**
 * The highlighter's ink: the accent, strong enough to read as a mark and not as a tint. Shared with
 * [Heading], whose Today band this is.
 */
fun highlighterInk(y: YantraColors): Color = y.accent.copy(alpha = if (y.isDark) 0.55f else 0.30f)

/** The band's geometry, shared with [Heading] so the two cannot drift apart. */
internal object HighlighterBand {
    /** How far the band starts before the first letter. */
    val lead = 3.dp
    /** How much wider than the words the band is, in all (lead included). */
    val extra = 9.dp
    /** Top of the band, as a fraction of the line's height. */
    const val TOP = 0.50f
    /** The band's height, as a fraction of the line's height. */
    const val HEIGHT = 0.40f
    val corner = 3.dp
}

/**
 * One line's share of a range: [line], and the offsets [start] until [end] on it.
 *
 * [lines] is each line's first offset and its visible end (trailing spaces excluded), so a mark
 * that wraps at a space does not draw a band over the gap at the end of the line.
 */
internal data class LineSlice(val line: Int, val start: Int, val end: Int)

internal fun lineSlices(start: Int, end: Int, lines: List<IntRange>): List<LineSlice> =
    lines.mapIndexedNotNull { i, r ->
        val a = maxOf(start, r.first)
        val b = minOf(end, r.last + 1)
        if (b > a) LineSlice(i, a, b) else null
    }

/** Draws the marks in whatever text [layout] currently holds. Colours come from the caller. */
fun Modifier.inlineMarks(
    layout: () -> TextLayoutResult?,
    highlight: Color,
    underline: Color,
): Modifier = drawWithCache {
    val l = layout()
    val text = l?.layoutInput?.text
    val marks = text?.getStringAnnotations(MARK_TAG, 0, text.length).orEmpty()
    if (l == null || marks.isEmpty()) return@drawWithCache onDrawBehind { }

    val lines = (0 until l.lineCount).map { l.getLineStart(it) until l.getLineEnd(it, visibleEnd = true) }
    val bands = ArrayList<Pair<Offset, Size>>()
    val pens = ArrayList<Pair<Offset, Path>>()
    val lead = HighlighterBand.lead.toPx()
    val extra = HighlighterBand.extra.toPx()
    val below = 2.5.dp.toPx()
    val length = text!!.length

    marks.forEach { mark ->
        lineSlices(mark.start.coerceIn(0, length), mark.end.coerceIn(0, length), lines).forEach { s ->
            // Edges from the glyphs' own boxes: the start of the first letter and the end of the
            // last. Asking for the horizontal position *at* a wrap offset answers for the next line.
            val first = l.getBoundingBox(s.start)
            val last = l.getBoundingBox(s.end - 1)
            val left = minOf(first.left, last.left)
            val right = maxOf(first.right, last.right)
            if (right <= left) return@forEach
            val top = l.getLineTop(s.line)
            val height = l.getLineBottom(s.line) - top
            when (mark.item) {
                "highlight" -> bands += Offset(left - lead, top + height * HighlighterBand.TOP) to
                    Size(right - left + extra, height * HighlighterBand.HEIGHT)
                "underline" -> {
                    val seed = text.text.substring(s.start, s.end) + "#" + s.line
                    pens += Offset(left, 0f) to inkStrikePath(seed, right - left, l.getLineBaseline(s.line) + below)
                }
            }
        }
    }
    val corner = CornerRadius(HighlighterBand.corner.toPx())
    val stroke = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)
    onDrawBehind {
        bands.forEach { (at, size) -> drawRoundRect(highlight, topLeft = at, size = size, cornerRadius = corner) }
        pens.forEach { (at, path) -> translate(at.x, at.y) { drawPath(path, underline, style = stroke) } }
    }
}
