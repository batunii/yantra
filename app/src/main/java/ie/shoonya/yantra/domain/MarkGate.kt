package ie.shoonya.yantra.domain

/**
 * The app mark's gate — the bhupura the launcher icon draws — in the 28-unit design space.
 *
 * The launcher drawables (`ic_launcher_fg_*`) carry this drawing in their own 72-unit tile, where
 * the wall runs 16.5..55.5. Scaled by 20/39 onto the 28-unit space the wall lands on 4..24, the same
 * box the task glyph's frame uses, so every surface that draws the mark can size it the same way.
 *
 * Square corners, four shallow gates whose bends are softly curved, drawn light. This is the *mark*
 * — icon, splash, empty states, focus glyph, widgets, notifications — and the frame of the task
 * tick and the player too ([ie.shoonya.yantra.ui.components.markGatePath]): one gate everywhere.
 *
 * Kept free of any graphics type so the Compose canvas and `android.graphics` draw from one
 * description instead of two transcriptions that can drift.
 */
object MarkGate {
    const val UNITS = 28f

    /** The icon's 2.8 on a 39-unit wall, in 28-unit terms: ≈1.436. */
    const val STROKE = 2.8f * 20f / 39f

    /**
     * The weight on a page — the focus mark, the splash, an empty state. Lighter than the icon's
     * ([STROKE]): the mock the mark was chosen from drew it 1.8 against the icon's 2.8, because a
     * tile needs the weight to hold on a wallpaper and a page does not. Scaled up, the icon's
     * weight came to about 9dp on the 180dp focus mark — a wall, not a line.
     */
    const val STROKE_PAGE = 1.8f * 20f / 39f

    /**
     * For renderings around 16–24dp (status-bar icon, widget marks): a touch heavier than [STROKE]
     * so the light gate does not dissolve into the pixel grid.
     */
    const val STROKE_SMALL = 1.6f

    private const val WALL_NEAR = 4f
    private const val WALL_FAR = 24f
    private const val GATE_FROM = 11f
    private const val GATE_TO = 17f
    /** How far a gate stands out from the wall: the icon's 3.1 × 20/39. */
    private const val RISE = 3.1f * 20f / 39f
    /** The radius of each softened bend: the icon's 1.55 × 20/39. */
    private const val BEND = 1.55f * 20f / 39f

    /**
     * Emit the closed gate, scaled by [u] px per design unit, clockwise from the top-left corner.
     * Each side is the top side turned a quarter about the centre.
     */
    fun build(
        u: Float,
        moveTo: (Float, Float) -> Unit,
        lineTo: (Float, Float) -> Unit,
        quadTo: (Float, Float, Float, Float) -> Unit,
        close: () -> Unit,
    ) {
        // Top side, left to right, in design units. A side's quad is (cx, cy, x, y).
        val top = topSide()
        moveTo(WALL_NEAR * u, WALL_NEAR * u)
        for (turn in 0 until 4) {
            for (seg in top) {
                val (x, y) = rotate(seg[seg.size - 2], seg[seg.size - 1], turn)
                if (seg.size == 2) {
                    lineTo(x * u, y * u)
                } else {
                    val (cx, cy) = rotate(seg[0], seg[1], turn)
                    quadTo(cx * u, cy * u, x * u, y * u)
                }
            }
        }
        close()
    }

    /** One side: lines are [x, y], bends are [cx, cy, x, y]. Ends on the next corner. */
    private fun topSide(): List<FloatArray> {
        val w = WALL_NEAR
        val out = WALL_NEAR - RISE
        return listOf(
            floatArrayOf(GATE_FROM - BEND, w),
            floatArrayOf(GATE_FROM, w, GATE_FROM, w - BEND),
            floatArrayOf(GATE_FROM, out, GATE_FROM + BEND, out),
            floatArrayOf(GATE_TO - BEND, out),
            floatArrayOf(GATE_TO, out, GATE_TO, out + BEND),
            floatArrayOf(GATE_TO, w, GATE_TO + BEND, w),
            floatArrayOf(WALL_FAR, w),
        )
    }

    /** A quarter turn clockwise about the centre, [turns] times. */
    private fun rotate(x: Float, y: Float, turns: Int): Pair<Float, Float> {
        var px = x
        var py = y
        repeat(turns) {
            val nx = UNITS - py
            py = px
            px = nx
        }
        return px to py
    }
}
