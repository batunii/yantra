package ie.shoonya.yantra

import ie.shoonya.yantra.domain.AmbientFrame
import ie.shoonya.yantra.domain.BurnIn
import ie.shoonya.yantra.domain.FocusTimer
import ie.shoonya.yantra.domain.ambientFrame
import ie.shoonya.yantra.domain.ambientNumeral
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.random.Random

/** The always-on view's minute frames and burn-in walk — see AmbientFrame.kt. */
class AmbientFrameTest {

    private fun countdown(planned: Int, elapsed: Int, running: Boolean = true) = FocusTimer.State(
        sessionId = "s", nodeId = "n", nodeTitle = "A task",
        plannedSecs = planned, remainingSecs = planned - elapsed, elapsedSecs = elapsed,
        isRunning = running,
    )

    private fun stopwatch(elapsed: Int, running: Boolean = true) = FocusTimer.State(
        sessionId = "s", nodeId = "n", nodeTitle = "A task",
        plannedSecs = 0, remainingSecs = 0, elapsedSecs = elapsed, isRunning = running,
    )

    /** What `distinctUntilChanged` would let through for a run of one-second ticks. */
    private fun framesOver(states: List<FocusTimer.State>): List<AmbientFrame?> =
        states.map(::ambientFrame).fold(mutableListOf()) { acc, f ->
            if (acc.isEmpty() || acc.last() != f) acc.add(f)
            acc
        }

    @Test fun `a 25 minute countdown makes one frame a minute, not one a second`() {
        val ticks = (0 until 25 * 60).map { countdown(25 * 60, it) }
        val frames = framesOver(ticks)
        assertEquals(25, frames.size)
        assertEquals(listOf("25", "24"), frames.take(2).map { it!!.numeral })
        assertEquals("1", frames.last()!!.numeral)
    }

    @Test fun `a stopwatch hour makes sixty frames`() {
        val frames = framesOver((0 until 3600).map { stopwatch(it) })
        assertEquals(60, frames.size)
        assertEquals("0", frames.first()!!.numeral)
        assertEquals("59", frames.last()!!.numeral)
    }

    @Test fun `the frame changes on the session's minute boundary`() {
        // 24:01 left still reads 25; 24:00 left reads 24.
        assertEquals("25", ambientFrame(countdown(1500, 59))!!.numeral)
        assertEquals("24", ambientFrame(countdown(1500, 60))!!.numeral)
        assertEquals("4", ambientFrame(stopwatch(299))!!.numeral)
        assertEquals("5", ambientFrame(stopwatch(300))!!.numeral)
    }

    @Test fun `the arc moves only in whole minutes`() {
        val a = ambientFrame(countdown(600, 60))!!.progress
        val b = ambientFrame(countdown(600, 119))!!.progress
        assertEquals(0.1f, a, 1e-6f)
        assertEquals(a, b, 0f)
        assertEquals(1f, ambientFrame(stopwatch(2 * 3600))!!.progress, 0f)
    }

    @Test fun `hours read H MM and drop the unit`() {
        Locale.setDefault(Locale.US)
        assertEquals("59", ambientNumeral(59))
        assertEquals("1:00", ambientNumeral(60))
        assertEquals("1:05", ambientNumeral(65))
        assertEquals("", ambientFrame(stopwatch(65 * 60))!!.unit)
        assertEquals("min", ambientFrame(stopwatch(5 * 60))!!.unit)
    }

    @Test fun `captions say what the number is, or that it is paused`() {
        assertEquals("left", ambientFrame(countdown(600, 10))!!.caption)
        assertEquals("focused", ambientFrame(stopwatch(10))!!.caption)
        assertEquals(AmbientFrame.PAUSED, ambientFrame(stopwatch(10, running = false))!!.caption)
    }

    @Test fun `nothing to show once a session is over or gone`() {
        assertNull(ambientFrame(null))
        assertNull(ambientFrame(countdown(600, 600).copy(isFinished = true, isRunning = false)))
    }

    @Test fun `the burn-in walk never leaves its box and keeps moving`() {
        val random = Random(42)
        var s = BurnIn.Shift()
        val seen = mutableSetOf<BurnIn.Shift>()
        repeat(10_000) {
            s = BurnIn.step(s, random)
            assertTrue(s.xDp in -BurnIn.BOUND_DP..BurnIn.BOUND_DP)
            assertTrue(s.yDp in -BurnIn.BOUND_DP..BurnIn.BOUND_DP)
            seen += s
        }
        // A 2dp walk in ±8dp has 9×9 positions; a walk that parks would visit a handful.
        assertTrue("visited ${seen.size}", seen.size > 60)
    }

    @Test fun `a step at the edge reflects rather than sticking`() {
        // Every random draw, from a corner: the result is always inside, and never more than one
        // step from where it was.
        for (seed in 0 until 200) {
            val from = BurnIn.Shift(BurnIn.BOUND_DP, -BurnIn.BOUND_DP)
            val to = BurnIn.step(from, Random(seed))
            assertTrue(to.xDp <= BurnIn.BOUND_DP && to.yDp >= -BurnIn.BOUND_DP)
            assertTrue(kotlin.math.abs(to.xDp - from.xDp) <= BurnIn.STEP_DP)
            assertTrue(kotlin.math.abs(to.yDp - from.yDp) <= BurnIn.STEP_DP)
        }
    }
}
