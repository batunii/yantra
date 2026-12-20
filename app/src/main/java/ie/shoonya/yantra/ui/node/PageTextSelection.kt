package ie.shoonya.yantra.ui.node

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.unit.dp

/**
 * Text selected across the blocks of a task's page — the selection a document editor has.
 *
 * Every block is its own field, so the phone's own selection stops at the edge of one. This picks
 * it up there: a word long-pressed in a block and dragged on past the block's top or bottom becomes
 * a selection of the *page*, from where the field's selection began to the character under the
 * finger, through whatever blocks lie between. It is drawn here (the field's own is let go of) and
 * acted on through [ie.shoonya.yantra.data.format.PageText], in one write.
 *
 * A point is a block id and an offset into the block's **stored** text — the string with its
 * markers in it — so what is drawn and what is written agree. Sketches and pictures are whole
 * units; their offset only says which side of them a point is.
 */
internal data class TextPoint(val id: String, val offset: Int)

/**
 * Where the blocks of the page are, for a selection to find text under a finger. Rows put
 * themselves in while they are composed and take themselves out when the list lets them go, so only
 * what is on screen (and a little beyond) is ever here — which is all a finger can point at.
 */
internal class BlockGeometry {
    class TextGeo(
        val coords: () -> LayoutCoordinates?,
        val layout: () -> TextLayoutResult?,
        /** Drawn offsets ↔ stored ones; markers are hidden when drawn. Built only when asked for. */
        val mapping: () -> OffsetMapping,
        val length: () -> Int,
    )

    val text = HashMap<String, TextGeo>()
    val rows = HashMap<String, () -> LayoutCoordinates?>()
}

/** The page's [BlockGeometry], or null where rows are not on a page (a smart list). */
internal val LocalBlockGeometry = staticCompositionLocalOf<BlockGeometry?> { null }

/**
 * Bumped after a write that rewrote blocks' text from outside their fields (a range Delete or mark).
 * A field keeps its own text and never re-reads the row, so without this it would go on showing —
 * and on the next keystroke write back — the text from before.
 */
internal val LocalPageRewrite = staticCompositionLocalOf { 0 }

@Stable
internal class PageTextSelection(val geometry: BlockGeometry, val listState: LazyListState) {
    enum class End { START, END }

    var anchor by mutableStateOf<TextPoint?>(null)
        private set
    var focus by mutableStateOf<TextPoint?>(null)
        private set
    val live: Boolean get() = anchor != null && focus != null

    /** True while a finger is extending it — the auto-scroll runs for exactly this long. */
    var dragging by mutableStateOf(false)

    /** The finger, in [container] coordinates. */
    var pointer = Offset.Zero

    /** Snap to whole words, as the phone does while a long-press drag first extends a selection. */
    var snapWords = false

    /** The box the list sits in. Every position here is in its coordinates. */
    var container: LayoutCoordinates? = null

    /** The page's block ids in order. Set by the screen each time it composes. */
    var order: List<String> = emptyList()

    /** Pixel sizes, set by [PageTextSelectionLayer] from the density. */
    var handleRadius = 0f
    var handleReach = 0f

    fun start(at: TextPoint, to: TextPoint = at) { anchor = at; focus = to }

    fun clear() { anchor = null; focus = null; dragging = false }

    private fun index(id: String) = order.indexOf(id)

    private fun before(a: TextPoint, b: TextPoint): Boolean {
        val ia = index(a.id)
        val ib = index(b.id)
        return ia < ib || (ia == ib && a.offset < b.offset)
    }

    /** Start and end in page order, whichever way it was drawn out. */
    fun ordered(): Pair<TextPoint, TextPoint>? {
        val a = anchor ?: return null
        val f = focus ?: return null
        return if (before(f, a)) f to a else a to f
    }

    /** Whether the selection covers anything at all. */
    val nonEmpty: Boolean get() = ordered()?.let { (s, e) -> s != e } == true

    /** Makes the end being dragged the focus, so the other one stays where it is. */
    fun grab(end: End) {
        val (s, e) = ordered() ?: return
        if (end == End.START) { anchor = e; focus = s } else { anchor = s; focus = e }
    }

    private fun box(coords: LayoutCoordinates?): Rect? {
        val c = container?.takeIf { it.isAttached } ?: return null
        val of = coords?.takeIf { it.isAttached } ?: return null
        return c.localBoundingBoxOf(of, clipBounds = false)
    }

    fun rowBounds(id: String): Rect? = box(geometry.rows[id]?.invoke())

    fun fieldBounds(id: String): Rect? = box(geometry.text[id]?.coords?.invoke())

    /** The block and offset under [pos], or the nearest block's edge when the finger is between. */
    fun pointAt(pos: Offset): TextPoint? {
        val rows = order.mapNotNull { id -> rowBounds(id)?.let { id to it } }
        if (rows.isEmpty()) return null
        val (id, row) = rows.firstOrNull { pos.y >= it.second.top && pos.y < it.second.bottom }
            ?: when {
                pos.y < rows.first().second.top -> rows.first()
                pos.y >= rows.last().second.bottom -> rows.last()
                else -> rows.minBy { minOf(kotlin.math.abs(pos.y - it.second.top), kotlin.math.abs(pos.y - it.second.bottom)) }
            }
        val geo = geometry.text[id]
        val coords = geo?.coords?.invoke()?.takeIf { it.isAttached }
        val layout = geo?.layout?.invoke()
        val c = container?.takeIf { it.isAttached }
        if (geo == null || coords == null || layout == null || c == null) {
            return TextPoint(id, if (pos.y < row.center.y) 0 else 1)
        }
        val shown = when {
            pos.y < row.top -> 0
            pos.y >= row.bottom -> layout.layoutInput.text.length
            else -> {
                val local = coords.localPositionOf(c, pos)
                layout.getOffsetForPosition(Offset(local.x, local.y.coerceIn(0f, layout.size.height - 1f)))
            }
        }
        return TextPoint(id, geo.mapping().transformedToOriginal(shown).coerceIn(0, geo.length()))
    }

    /** Moves the focus to the finger. True when it moved. */
    fun settle(): Boolean {
        val a = anchor ?: return false
        var p = pointAt(pointer) ?: return false
        if (snapWords) {
            val geo = geometry.text[p.id]
            val layout = geo?.layout?.invoke()
            if (geo != null && layout != null) {
                val map = geo.mapping()
                val shown = map.originalToTransformed(p.offset).coerceIn(0, layout.layoutInput.text.length)
                val word = runCatching { layout.getWordBoundary(shown) }.getOrNull()
                if (word != null) {
                    val forward = !before(p, a)
                    p = TextPoint(p.id, map.transformedToOriginal(if (forward) word.end else word.start).coerceIn(0, geo.length()))
                }
            }
        }
        if (p == focus) return false
        focus = p
        return true
    }

    /**
     * Where a point is drawn: the foot of the caret there, in [container] coordinates. A whole unit
     * is its bottom-left corner as a start and its bottom-right as an end.
     */
    fun caretFoot(p: TextPoint, asEnd: Boolean): Offset? {
        val geo = geometry.text[p.id]
        val layout = geo?.layout?.invoke()
        val c = container?.takeIf { it.isAttached }
        val coords = geo?.coords?.invoke()?.takeIf { it.isAttached }
        if (geo != null && layout != null && c != null && coords != null) {
            val shown = geo.mapping().originalToTransformed(p.offset).coerceIn(0, layout.layoutInput.text.length)
            val r = layout.getCursorRect(shown)
            return c.localPositionOf(coords, Offset(r.left, r.bottom))
        }
        val row = rowBounds(p.id) ?: return null
        return if (asEnd) row.bottomRight else row.bottomLeft
    }

    /** Which handle is under [pos], if either — measured from the middle of its drop. */
    fun handleAt(pos: Offset): End? {
        val (s, e) = ordered() ?: return null
        val r = handleRadius
        val start = caretFoot(s, asEnd = false)?.let { Offset(it.x - r, it.y + r) }
        val end = caretFoot(e, asEnd = true)?.let { Offset(it.x + r, it.y + r) }
        val ds = start?.let { (it - pos).getDistance() }?.takeIf { it <= handleReach }
        val de = end?.let { (it - pos).getDistance() }?.takeIf { it <= handleReach }
        return when {
            ds != null && (de == null || ds <= de) -> End.START
            de != null -> End.END
            else -> null
        }
    }

    /** Roughly where the selection is, for the floating toolbar to stand clear of. */
    fun bounds(): Rect? {
        val (s, e) = ordered() ?: return null
        val a = caretFoot(s, false)
        val b = caretFoot(e, true)
        val pts = listOfNotNull(a, b)
        if (pts.isEmpty()) return null
        val lineAbove = handleRadius * 3
        return Rect(
            left = pts.minOf { it.x },
            top = pts.minOf { it.y } - lineAbove,
            right = maxOf(pts.maxOf { it.x }, pts.minOf { it.x } + 1f),
            bottom = pts.maxOf { it.y } + handleRadius * 2,
        )
    }
}

/**
 * The selection, drawn over the page: the selection colour over each covered line, a whole-block
 * tint over a covered sketch or picture, and the platform's two teardrop handles. Takes no touches.
 */
@Composable
internal fun PageTextSelectionLayer(sel: PageTextSelection, modifier: Modifier = Modifier) {
    val colors = LocalTextSelectionColors.current
    with(LocalDensity.current) {
        sel.handleRadius = 11.dp.toPx()
        sel.handleReach = 26.dp.toPx()
    }
    Spacer(
        modifier.drawBehind {
            // Read so a scroll redraws the selection where the rows went.
            sel.listState.firstVisibleItemIndex
            sel.listState.firstVisibleItemScrollOffset
            val (s, e) = sel.ordered() ?: return@drawBehind
            val c = sel.container?.takeIf { it.isAttached } ?: return@drawBehind
            val from = sel.order.indexOf(s.id)
            val to = sel.order.indexOf(e.id)
            if (from < 0 || to < 0) return@drawBehind
            for (k in from..to) {
                val id = sel.order[k]
                val geo = sel.geometry.text[id]
                val layout = geo?.layout?.invoke()
                val coords = geo?.coords?.invoke()?.takeIf { it.isAttached }
                if (geo != null && layout != null && coords != null) {
                    val map = geo.mapping()
                    val n = layout.layoutInput.text.length
                    val a = if (k == from) map.originalToTransformed(s.offset).coerceIn(0, n) else 0
                    val b = if (k == to) map.originalToTransformed(e.offset).coerceIn(0, n) else n
                    if (a >= b) continue
                    val at = c.localPositionOf(coords, Offset.Zero)
                    val path = layout.getPathForRange(a, b)
                    translate(at.x, at.y) { drawPath(path, colors.backgroundColor) }
                } else {
                    val row = sel.rowBounds(id) ?: continue
                    // A whole unit counts only if the selection takes it in.
                    val inside = (k != from || s.offset == 0) && (k != to || e.offset > 0)
                    if (inside) drawRect(colors.backgroundColor, row.topLeft, row.size)
                }
            }
            val r = sel.handleRadius
            sel.caretFoot(s, asEnd = false)?.let { p ->
                drawCircle(colors.handleColor, r, Offset(p.x - r, p.y + r))
                drawRect(colors.handleColor, Offset(p.x - r, p.y), Size(r, r))
            }
            sel.caretFoot(e, asEnd = true)?.let { p ->
                drawCircle(colors.handleColor, r, Offset(p.x + r, p.y + r))
                drawRect(colors.handleColor, Offset(p.x, p.y), Size(r, r))
            }
        },
    )
}

/**
 * The finger, for the selection: taking a native selection over when it is dragged out of its
 * block, dragging the handles, and letting go on a tap.
 *
 * On the box around the list and on the Initial pass, so it hears the finger before the list or a
 * field does — and so it hears a long-press drag in a field at all, which the field keeps to itself
 * otherwise. It watches without consuming until it takes over; a plain scroll or a tap goes on to
 * whatever it was meant for.
 *
 * **What it cannot see** is a drag of the phone's own selection handles: those are popups, separate
 * windows, and their touches never pass through this box. So the way into a page selection is the
 * long-press drag (hold a word, keep the finger down, move into the next block), or Whole page.
 */
internal fun Modifier.pageTextGestures(
    sel: PageTextSelection,
    /** The focused block and its field's selection, or null. */
    nativeSelection: () -> Pair<String, TextRange>?,
    onTakeover: () -> Unit,
    onSettled: () -> Unit,
    onCleared: () -> Unit,
    onStep: () -> Unit,
): Modifier = pointerInput(sel) {
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)

        /** Follows the finger, consuming it, until it lifts. */
        suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.extend() {
            sel.pointer = down.position
            sel.dragging = true
            try {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val c = e.changes.firstOrNull { it.id == down.id } ?: break
                    e.changes.forEach { it.consume() }
                    if (!c.pressed) break
                    sel.pointer = c.position
                    if (sel.settle()) onStep()
                }
            } finally {
                sel.dragging = false
            }
            if (sel.nonEmpty) onSettled() else { sel.clear(); onCleared() }
        }

        if (sel.live) {
            val handle = sel.handleAt(down.position)
            if (handle != null) {
                down.consume()
                sel.grab(handle)
                sel.snapWords = false
                extend()
                return@awaitEachGesture
            }
            // Anywhere else: a drag is a scroll and leaves the selection be; a tap lets it go, and
            // goes on to whatever it landed on.
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                val c = e.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if ((c.position - down.position).getDistance() > slop) return@awaitEachGesture
                if (!c.pressed) {
                    sel.clear()
                    onCleared()
                    return@awaitEachGesture
                }
            }
        }

        // Not selecting yet: watch a finger that went down in the focused block for the moment its
        // field's selection is dragged out of the block's top or bottom.
        // The block the finger went down in. Not "the focused block": a first long-press focuses
        // its field partway through the gesture, so at the touch there may be no focus at all.
        val startId = sel.order.firstOrNull { sel.fieldBounds(it)?.contains(down.position) == true }
            ?: return@awaitEachGesture
        val holdFor = viewConfiguration.longPressTimeoutMillis
        var scrolled = false
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val c = e.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            if (!c.pressed) return@awaitEachGesture
            // A finger that moved before a long-press could have happened is scrolling, and is not
            // extending anything, whatever it crosses. Timed rather than read off the list: the
            // field scrolls the page itself to keep its caret in view while a selection grows.
            if (!scrolled && c.uptimeMillis - down.uptimeMillis < holdFor &&
                (c.position - down.position).getDistance() > slop
            ) scrolled = true
            if (scrolled) return@awaitEachGesture
            val (id, range) = nativeSelection() ?: continue
            if (scrolled || id != startId || range.collapsed) continue
            val bounds = sel.fieldBounds(startId) ?: continue
            val below = c.position.y >= bounds.bottom
            val above = c.position.y < bounds.top
            if (!below && !above) continue
            // Out of the block, words selected: the page takes over. The anchor is the end of the
            // field's selection the finger is leaving from.
            sel.start(TextPoint(startId, if (below) range.min else range.max))
            sel.snapWords = true
            onTakeover()
            sel.pointer = c.position
            if (sel.settle()) onStep()
            extend()
            return@awaitEachGesture
        }
    }
}

/** Scrolls the page while a selection is being dragged near its top or bottom edge. */
@Composable
internal fun PageTextAutoScroll(sel: PageTextSelection, onStep: () -> Unit) {
    val band = with(LocalDensity.current) { 72.dp.toPx() }
    val step = with(LocalDensity.current) { 14.dp.toPx() }
    LaunchedEffect(sel.dragging) {
        if (!sel.dragging) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val viewport = sel.listState.layoutInfo.viewportSize.height.toFloat()
            if (viewport <= 0f) continue
            val y = sel.pointer.y
            val push = when {
                y < band -> -(1f - y / band)
                y > viewport - band -> (y - (viewport - band)) / band
                else -> 0f
            }.coerceIn(-1f, 1f)
            val canGo = (push < 0f && sel.listState.canScrollBackward) || (push > 0f && sel.listState.canScrollForward)
            if (push != 0f && canGo) {
                sel.listState.scrollBy(push * step)
                if (sel.settle()) onStep()
            }
        }
    }
}
