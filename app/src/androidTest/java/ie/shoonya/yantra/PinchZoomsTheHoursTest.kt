package ie.shoonya.yantra

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ie.shoonya.yantra.ui.calendar.DayTimeline
import ie.shoonya.yantra.ui.calendar.LocalHourHeight
import ie.shoonya.yantra.ui.theme.SuperTasksTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/**
 * A pinch on the hours changes how tall an hour is — inside the pager the day view now lives in,
 * which used to take two-finger gestures for itself, and frame after frame rather than trembling
 * around the height the gesture started with.
 */
class PinchZoomsTheHoursTest {

    @get:Rule val rule = createComposeRule()

    private fun setUp(start: Dp, onHeight: (Dp) -> Unit) {
        rule.setContent {
            var height by androidx.compose.runtime.remember { mutableStateOf(start) }
            SuperTasksTheme {
                CompositionLocalProvider(LocalHourHeight provides height) {
                    val pager = rememberPagerState(initialPage = 1) { 3 }
                    HorizontalPager(state = pager, modifier = Modifier.fillMaxSize().testTag("pager")) { page ->
                        DayTimeline(
                            day = LocalDate.now().plusDays((page - 1).toLong()),
                            items = emptyList(),
                            onOpen = {},
                            onEmptyTap = {},
                            onSpan = { _, _, _ -> },
                            onCreateRange = { _, _ -> },
                            scroll = rememberScrollState(),
                            onHourHeight = { height = it; onHeight(it) },
                            current = page == 1,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun spreading_two_fingers_makes_an_hour_taller() {
        var last = 0.dp
        setUp(60.dp) { last = it }
        rule.onNodeWithTag("pager").performTouchInput {
            pinch(
                start0 = Offset(centerX, centerY - 60f), end0 = Offset(centerX, centerY - 400f),
                start1 = Offset(centerX, centerY + 60f), end1 = Offset(centerX, centerY + 400f),
                durationMillis = 600,
            )
        }
        rule.waitForIdle()
        assertTrue("an hour should be taller than 60dp after spreading, was $last", last > 75.dp)
    }

    @Test
    fun pinching_two_fingers_makes_an_hour_shorter() {
        var last = 0.dp
        setUp(120.dp) { last = it }
        rule.onNodeWithTag("pager").performTouchInput {
            pinch(
                start0 = Offset(centerX, centerY - 400f), end0 = Offset(centerX, centerY - 60f),
                start1 = Offset(centerX, centerY + 400f), end1 = Offset(centerX, centerY + 60f),
                durationMillis = 600,
            )
        }
        rule.waitForIdle()
        assertTrue("an hour should be shorter than 120dp after pinching, was $last", last in 1.dp..100.dp)
    }

    @Test
    fun a_pinch_does_not_turn_the_page() {
        var page = -1
        rule.setContent {
            SuperTasksTheme {
                val pager = rememberPagerState(initialPage = 1) { 3 }
                page = pager.currentPage
                HorizontalPager(state = pager, modifier = Modifier.fillMaxSize().testTag("pager")) { p ->
                    DayTimeline(
                        day = LocalDate.now().plusDays((p - 1).toLong()),
                        items = emptyList(), onOpen = {}, onEmptyTap = {},
                        onSpan = { _, _, _ -> }, onCreateRange = { _, _ -> },
                        current = p == 1, modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        // A pinch that drifts sideways as it spreads, the way a hand does.
        rule.onNodeWithTag("pager").performTouchInput {
            pinch(
                start0 = Offset(centerX - 40f, centerY - 60f), end0 = Offset(centerX - 260f, centerY - 300f),
                start1 = Offset(centerX - 20f, centerY + 60f), end1 = Offset(centerX - 240f, centerY + 300f),
                durationMillis = 500,
            )
        }
        rule.waitForIdle()
        assertEquals(1, page)
    }
}
