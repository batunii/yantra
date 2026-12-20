package ie.shoonya.yantra.ui.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ie.shoonya.yantra.ui.components.priorityInk
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

class DatesTest {
    private val en = Locale.ENGLISH
    private val today = LocalDate.of(2026, 12, 20)

    @Test fun relativeDayIsTheOneCopyOfTodayTomorrowYesterday() {
        assertEquals("Today", Dates.relativeDay(today, today))
        assertEquals("Tomorrow", Dates.relativeDay(today.plusDays(1), today))
        assertEquals("Yesterday", Dates.relativeDay(today.minusDays(1), today))
        assertNull(Dates.relativeDay(today.plusDays(2), today))
    }

    @Test fun datesAreDayFirst() {
        assertEquals("22 Dec", Dates.label(today.plusDays(2), today, en))
        assertEquals("21 Dec", Dates.short(LocalDate.of(2026, 12, 21), today, en))
        assertEquals("21 Dec 2027", Dates.short(LocalDate.of(2027, 12, 21), today, en))
        assertEquals("Mon 21 Dec", Dates.withWeekday(LocalDate.of(2026, 12, 21), en))
        assertEquals("Mon 21 Dec 2026", Dates.withWeekdayAndYear(LocalDate.of(2026, 12, 21), en))
        assertEquals("Monday 21 Dec", Dates.weekdayLong(LocalDate.of(2026, 12, 21), en))
        assertEquals("Monday 21 December", Dates.long(LocalDate.of(2026, 12, 21), en))
        assertEquals("Dec 2026", Dates.monthYear(today, en))
        assertEquals("20 Dec 2026", Dates.absolute(today, en))
    }

    @Test fun aDayBesideItsName() {
        assertEquals("Sun 20 Dec", Dates.besideName(today, today, en))
        assertEquals("22 Dec", Dates.besideName(today.plusDays(2), today, en))
        assertEquals("Tuesday", Dates.dayName(today.plusDays(2), today, en))
    }

    @Test fun aWeekSpanNamesBothMonthsAcrossAMonthEnd() {
        val week = (0L until 7L).map { LocalDate.of(2026, 12, 28).plusDays(it) }
        assertEquals("28 Dec – 3 Jan", Dates.weekSpan(week, en))
        val inside = (0L until 7L).map { LocalDate.of(2026, 12, 14).plusDays(it) }
        assertEquals("14 – 20 Dec", Dates.weekSpan(inside, en))
    }

    @Test fun ago() {
        assertEquals("today", Dates.ago(today, today, en))
        assertEquals("yesterday", Dates.ago(today.minusDays(1), today, en))
        assertEquals("5 days ago", Dates.ago(today.minusDays(5), today, en))
        assertEquals("2 months ago", Dates.ago(today.minusDays(65), today, en))
        assertEquals("Dec 2025", Dates.ago(today.minusDays(370), today, en))
    }

    @Test fun countdown() {
        assertEquals("3d left", Dates.countdown(today.plusDays(3), today))
        assertEquals("Due today", Dates.countdown(today, today))
        assertEquals("2d over", Dates.countdown(today.minusDays(2), today))
    }
}

class ClockTest {
    @Test fun followsThePhonesTwelveOrTwentyFourHourSetting() {
        assertEquals("14:05", Clock.format(LocalTime.of(14, 5), is24 = true, locale = Locale.ENGLISH))
        assertEquals("09:00", Clock.format(LocalTime.of(9, 0), is24 = true, locale = Locale.ENGLISH))
        assertEquals("2:05 PM", Clock.format(LocalTime.of(14, 5), is24 = false, locale = Locale.ENGLISH))
        assertEquals("09:00 – 10:30", Clock.range(LocalTime.of(9, 0), LocalTime.of(10, 30), is24 = true))
    }
}

class DurationsTest {
    @Test fun oneSpelling() {
        assertEquals("0m", Durations.short(0))
        assertEquals("45m", Durations.short(45))
        assertEquals("1h", Durations.short(60))
        assertEquals("1h 30m", Durations.short(90))
        assertEquals("2h", Durations.short(120))
        assertEquals("42s", Durations.ofSeconds(42))
        assertEquals("1h 30m", Durations.ofSeconds(5400))
        assertEquals("1h 30m", Durations.of(java.time.Duration.ofMinutes(90)))
    }

    @Test fun spoken() {
        assertEquals("1 hour 30 minutes", Durations.spoken(90))
        assertEquals("2 hours", Durations.spoken(120))
        assertEquals("1 minute", Durations.spoken(1))
    }

    @Test fun progressHasOneVerb() {
        assertEquals("3 to go · 2 done", Progress.words(3, 2))
        assertEquals("All done", Progress.words(0, 5))
        assertEquals("3 to go", Progress.short(3))
        assertEquals("All done", Progress.short(0))
    }
}

class PriorityRuleTest {
    @Test fun oneRuleByName() {
        assertEquals(ie.shoonya.yantra.ui.components.PriorityLevel.HIGH, ie.shoonya.yantra.ui.components.priorityLevel("High"))
        assertEquals(ie.shoonya.yantra.ui.components.PriorityLevel.HIGH, ie.shoonya.yantra.ui.components.priorityLevel("high"))
        assertEquals(ie.shoonya.yantra.ui.components.PriorityLevel.MEDIUM, ie.shoonya.yantra.ui.components.priorityLevel(" Medium "))
        assertNull(ie.shoonya.yantra.ui.components.priorityLevel("Low"))
        assertNull(ie.shoonya.yantra.ui.components.priorityLevel(null))
        val y = ie.shoonya.yantra.ui.theme.YantraLight
        assertEquals(y.overdue, y.priorityInk("High"))
        assertEquals(y.warning, y.priorityInk("medium"))
        assertNull(y.priorityInk("Low"))
    }
}
