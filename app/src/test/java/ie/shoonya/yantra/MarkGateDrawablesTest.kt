package ie.shoonya.yantra

import ie.shoonya.yantra.domain.MarkGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * The gate (bhupura) is described once, in [MarkGate.build]. The widget and launcher drawables
 * cannot call it — a vector drawable is a string — so they carry a transcription. This test is what
 * stops a transcription drifting from the description: every drawable that draws the gate must
 * draw *this* gate, point for point (R22).
 *
 * The widget marks draw it in the 28-unit design space; the launcher foregrounds in their 72-unit
 * tile, where the wall runs 16.5..55.5 (`x72 = 16.5 + (x28 - 4) × 39/20`).
 */
class MarkGateDrawablesTest {

    private val res = listOf(File("src/main/res/drawable"), File("app/src/main/res/drawable")).first { it.isDirectory }

    /** MarkGate's points, in emission order: M x y, L x y, Q cx cy x y. */
    private fun gate(): List<Float> {
        val out = mutableListOf<Float>()
        MarkGate.build(
            1f,
            moveTo = { x, y -> out += listOf(x, y) },
            lineTo = { x, y -> out += listOf(x, y) },
            quadTo = { cx, cy, x, y -> out += listOf(cx, cy, x, y) },
            close = {},
        )
        return out
    }

    private fun gatePath(name: String): List<Float>? {
        val xml = File(res, "$name.xml").readText()
        return Regex("pathData=\"([^\"]*)\"").findAll(xml).map { it.groupValues[1] }
            .firstOrNull { it.contains('Q') && !it.contains('A') && !it.contains('a') }
            ?.let { p -> Regex("-?\\d+(?:\\.\\d+)?").findAll(p).map { it.value.toFloat() }.toList() }
    }

    private fun assertSameGate(name: String, map: (Float) -> Float, tolerance: Float) {
        val drawn = gatePath(name)
        assertNotNull("$name draws no gate", drawn)
        // Compared as points, with a point repeated in place dropped: the launcher files draw a
        // zero-length line at each corner, which is the same drawing.
        val expected = points(gate().map(map))
        val got = points(drawn!!).take(expected.size)
        assertEquals("$name: point count", expected.size, got.size)
        expected.zip(got).forEachIndexed { i, (e, g) ->
            if (abs(e - g) > tolerance) throw AssertionError("$name drifts from MarkGate at value $i: drawn $g, gate $e")
        }
    }

    private fun points(values: List<Float>): List<Float> {
        val out = mutableListOf<Float>()
        values.chunked(2).forEach { (x, y) ->
            if (out.size < 2 || abs(out[out.size - 2] - x) > 0.001f || abs(out[out.size - 1] - y) > 0.001f) {
                out += listOf(x, y)
            }
        }
        return out
    }

    @Test
    fun widgetMarksDrawMarkGate() {
        listOf(
            "ic_widget_bhupura_outline", "ic_widget_bhupura_solid", "ic_widget_check_idle",
            "ic_widget_mark", "ic_widget_mark_paused",
        ).forEach { assertSameGate(it, { v -> v }, 0.002f) }
    }

    @Test
    fun launcherForegroundsDrawMarkGate() {
        listOf(
            "ic_launcher_foreground", "ic_launcher_fg_day", "ic_launcher_fg_night_cobalt",
            "ic_launcher_fg_night_emerald", "ic_launcher_fg_night_ocean", "ic_launcher_fg_night_rani",
        ).forEach { assertSameGate(it, { v -> 16.5f + (v - 4f) * 39f / 20f }, 0.01f) }
    }
}
