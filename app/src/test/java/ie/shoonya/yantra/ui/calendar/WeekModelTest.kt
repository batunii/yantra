package ie.shoonya.yantra.ui.calendar

import ie.shoonya.yantra.ui.format.Dates
import ie.shoonya.yantra.data.db.RailTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

/**
 * The week Home, as lines.
 *
 * Everything here fails quietly rather than loudly. A week cut on the wrong day still looks like a
 * week. A line drawn twice for the few frames a write takes looks like a flicker nobody can
 * reproduce. A task that flashes through Someday on its way to Thursday looks like the app changing
 * its mind. A strip that names the wrong month across New Year looks plausible. None of them
 * throws, so each is pinned here.
 */
class WeekModelTest {

    private val wednesday = LocalDate.of(2026, 12, 16)
    private val week = weekOf(wednesday)

    private fun task(id: String, day: LocalDate, done: Boolean = false) = DayItem.Task(
        nodeId = id,
        title = id,
        at = day.atStartOfDay(),
        hasTime = false,
        done = done,
        sortKey = 0,
    )

    private fun event(day: LocalDate, cancelled: Boolean = false) = DayItem.Event(
        nodeId = "e", title = "Standup", start = day.atTime(9, 0), end = day.atTime(9, 15),
        allDay = false, location = null, repeating = false, cancelled = cancelled, sortKey = 1,
    )

    private fun loose(id: String) = RailTask(id, id, dueMillis = null, deadlineMillis = null, sittings = 0)

    // ---- which seven days, and what they are called ----

    @Test
    fun `a week runs Monday to Sunday and holds the day it was asked for`() {
        assertEquals(LocalDate.of(2026, 12, 14), week.first())
        assertEquals(LocalDate.of(2026, 12, 20), week.last())
        assertEquals(7, week.size)
        assertTrue(week.all { it.dayOfWeek == DayOfWeek.of(week.indexOf(it) + 1) })
    }

    /** The month grid draws the same weeks, so a day tapped there is in the week Home shows. */
    @Test
    fun `every week of a month grid is a week of Home`() {
        monthGrid(LocalDate.of(2026, 12, 1)).chunked(7).forEach { row -> assertEquals(row, weekOf(row[3])) }
    }

    /** A week across New Year is named by its Thursday, the day ISO files a week under. */
    @Test
    fun `a week across two months is named by its Thursday`() {
        val acrossNewYear = weekOf(LocalDate.of(2026, 12, 28))
        assertEquals(LocalDate.of(2026, 12, 31), namingDay(acrossNewYear))
        assertEquals("December", monthTitle(acrossNewYear, wednesday, Locale.ENGLISH))
    }

    /** "Tomorrow" has given up its weekday to be called that, so its date gives it back. */
    @Test
    fun `a day named for today carries its weekday in its date`() {
        assertEquals("Wed 16 Dec", Dates.besideName(wednesday, wednesday, Locale.ENGLISH))
        assertEquals("Thu 17 Dec", Dates.besideName(wednesday.plusDays(1), wednesday, Locale.ENGLISH))
        assertEquals("Tue 15 Dec", Dates.besideName(wednesday.minusDays(1), wednesday, Locale.ENGLISH))
        // Already called "Friday" and "Monday": the weekday twice would be noise.
        assertEquals("18 Dec", Dates.besideName(wednesday.plusDays(2), wednesday, Locale.ENGLISH))
        assertEquals("14 Dec", Dates.besideName(wednesday.minusDays(2), wednesday, Locale.ENGLISH))
    }

    @Test
    fun `today says how much of it is left`() {
        assertEquals("2 to go", leftToday(listOf(task("a", wednesday), task("b", wednesday), task("c", wednesday, done = true))))
        assertEquals("All done", leftToday(listOf(task("a", wednesday, done = true))))
        // Nothing to be done with: no tasks at all, or only things that happen.
        assertEquals(null, leftToday(emptyList()))
        assertEquals(null, leftToday(listOf(event(wednesday))))
    }

    @Test
    fun `the weeks beside this one have names, and the rest are known by their dates`() {
        fun name(daysAway: Long) = weekName(weekOf(wednesday.plusDays(daysAway)), wednesday)
        assertEquals("This week", name(0))
        // Sunday is still this week and Monday is the next: the name turns where the week does.
        assertEquals("This week", name(4))
        assertEquals("Next week", name(5))
        assertEquals("Last week", name(-3))
        // Nobody says "in three weeks" and means a week: further off than next, it is its dates.
        assertEquals(null, name(21))
        assertEquals(null, name(-14))
    }

    @Test
    fun `a week's dates name a month once unless it holds two`() {
        assertEquals("14 – 20 Dec", Dates.weekSpan(weekOf(wednesday), Locale.ENGLISH))
        assertEquals("28 Dec – 3 Jan", Dates.weekSpan(weekOf(LocalDate.of(2026, 12, 30)), Locale.ENGLISH))
    }

    @Test
    fun `the month carries its year only when it is not this one`() {
        assertEquals("December", monthTitle(week, wednesday, Locale.ENGLISH))
        assertEquals("Jan 2027", monthTitle(weekOf(LocalDate.of(2027, 1, 6)), wednesday, Locale.ENGLISH))
    }

    @Test
    fun `days are called what you would call them out loud`() {
        assertEquals("Today", Dates.dayName(wednesday, wednesday, Locale.ENGLISH))
        assertEquals("Tomorrow", Dates.dayName(wednesday.plusDays(1), wednesday, Locale.ENGLISH))
        assertEquals("Yesterday", Dates.dayName(wednesday.minusDays(1), wednesday, Locale.ENGLISH))
        assertEquals("Friday", Dates.dayName(wednesday.plusDays(2), wednesday, Locale.ENGLISH))
        // Next Wednesday is a Wednesday, not Today.
        assertEquals("Wednesday", Dates.dayName(wednesday.plusDays(7), wednesday, Locale.ENGLISH))
    }

    // ---- the days Home can scroll through ----

    @Test
    fun `the window is whole weeks, with today inside it`() {
        val days = weekWindow(wednesday)
        assertEquals(DayOfWeek.MONDAY, days.first().dayOfWeek)
        assertEquals(DayOfWeek.SUNDAY, days.last().dayOfWeek)
        assertEquals(0, days.size % 7)
        assertTrue(wednesday in days)
        assertEquals(days, days.sorted().distinct())
    }

    /** Opening on a Sunday must not leave the week you are in half outside the window. */
    @Test
    fun `the window starts the same number of weeks back whatever day it is`() {
        val fromSunday = weekWindow(LocalDate.of(2026, 12, 20))
        val fromMonday = weekWindow(LocalDate.of(2026, 12, 14))
        assertEquals(fromMonday, fromSunday)
    }

    // ---- the dot under a date ----

    @Test
    fun `a day has something on it until every task is done`() {
        assertFalse(hasOpen(emptyList()))
        assertTrue(hasOpen(listOf(task("a", wednesday))))
        assertFalse(hasOpen(listOf(task("a", wednesday, done = true), task("b", wednesday, done = true))))
        assertTrue(hasOpen(listOf(task("a", wednesday, done = true), task("b", wednesday))))
    }

    @Test
    fun `something that happens counts, unless it was cancelled`() {
        assertTrue(hasOpen(listOf(event(wednesday))))
        assertFalse(hasOpen(listOf(event(wednesday, cancelled = true))))
    }

    // ---- the shape of the page ----

    @Test
    fun `a day with nothing on it is not on the page, and nor is a week of them`() {
        assertEquals(emptyList<PageLine>(), dayLines(week, emptyMap()))
        // Three weeks, and something in the last: the two before it leave no line behind.
        val later = weekOf(wednesday.plusWeeks(2))
        val lines = dayLines(week + weekOf(wednesday.plusWeeks(1)) + later, mapOf(later[2] to listOf(task("a", later[2]))))
        assertEquals(PageLine.Week(later.first()), lines.first())
        assertEquals(listOf(later.first()), lines.filterIsInstance<PageLine.Week>().map { it.start })
    }

    @Test
    fun `a week holds only the days that have something on them`() {
        val monday = week.first()
        val friday = week[4]
        val items = mapOf(monday to listOf(task("a", monday)), friday to listOf(event(friday)))
        val lines = dayLines(week, items)
        assertEquals(PageLine.Week(monday), lines.first())
        // A task counts and so does something that only happens; Tuesday to Thursday are not there.
        assertEquals(listOf(monday, friday), lines.filterIsInstance<PageLine.Head>().map { it.section })
        // A finished task is still a thing on the day.
        val done = dayLines(week, mapOf(monday to listOf(task("a", monday, done = true))))
        assertEquals(listOf(monday), done.filterIsInstance<PageLine.Head>().map { it.section })
    }

    @Test
    fun `today is on the page with nothing on it, and so is a day that was asked for`() {
        val friday = week[4]
        val lines = dayLines(week, emptyMap(), today = wednesday, opened = friday)
        assertEquals(
            listOf(
                PageLine.Head(wednesday), PageLine.Blank(wednesday),
                PageLine.Head(friday), PageLine.Blank(friday),
            ),
            lines,
        )
        // A day asked for in another week makes that week one with something in it.
        val next = weekOf(wednesday.plusWeeks(1))
        val ahead = dayLines(week + next, emptyMap(), today = wednesday, opened = next[1])
        assertEquals(
            listOf(PageLine.Week(next.first()), PageLine.Head(next[1]), PageLine.Blank(next[1])),
            ahead.takeLast(3),
        )
    }

    /** Today is already the large word there, and "This week" stacked on it is two of them. */
    @Test
    fun `the week you are in goes unnamed when today is the first thing in it`() {
        val monday = week.first()
        val bare = dayLines(week, emptyMap(), today = wednesday)
        assertEquals(listOf(PageLine.Head(wednesday), PageLine.Blank(wednesday)), bare)
        // With something earlier in the week above today, the name has a day to sit over.
        val named = dayLines(week, mapOf(monday to listOf(task("a", monday))), today = wednesday)
        assertEquals(PageLine.Week(monday), named.first())
        // Every other week with something in it is named.
        val next = weekOf(wednesday.plusWeeks(1))
        assertEquals(
            listOf(
                PageLine.Head(wednesday), PageLine.Blank(wednesday),
                PageLine.Week(next.first()), PageLine.Head(next[0]), PageLine.Dated(next[0], task("b", next[0])),
                PageLine.Blank(next[0]),
            ),
            dayLines(week + next, mapOf(next[0] to listOf(task("b", next[0]))), today = wednesday),
        )
    }

    @Test
    fun `a day keeps exactly one blank line however full it is`() {
        val monday = week.first()
        val items = mapOf(monday to listOf(task("a", monday), task("b", monday), task("c", monday)))
        val lines = dayLines(week, items).filter { it.section == monday && it !is PageLine.Week }
        assertEquals(1, lines.count { it is PageLine.Blank })
        assertTrue(lines.last() is PageLine.Blank)
        assertEquals(listOf("a", "b", "c"), lines.filterIsInstance<PageLine.Dated>().map { it.item.nodeId })
    }

    @Test
    fun `a cancelled occurrence is not a line`() {
        val monday = week.first()
        val lines = dayLines(week, mapOf(monday to listOf(event(monday, cancelled = true))))
        assertFalse(lines.any { it is PageLine.Dated })
    }

    @Test
    fun `keys are unique, which is what lets the list tell lines apart`() {
        val monday = week.first()
        val items = mapOf(monday to listOf(task("a", monday)), wednesday to listOf(task("b", wednesday)))
        val lines = dayLines(week, items, listOf(PendingLine(1, monday, "new"))) +
            somedayLines(listOf(loose("x")), listOf(PendingLine(2, null, "later")))
        assertEquals(lines.size, lines.map { it.key }.toSet().size)
    }

    @Test
    fun `a heading is found by its day, and a day off the page is not found`() {
        val lines = dayLines(week, mapOf(wednesday to listOf(task("a", wednesday))))
        assertEquals(PageLine.Head(wednesday), lines[headIndex(lines, wednesday)])
        assertEquals(-1, headIndex(lines, wednesday.plusDays(30)))
        // Nor is a day in the window with nothing on it — which is what tells the page to open it.
        assertEquals(-1, headIndex(lines, week.first()))
    }

    @Test
    fun `a week is found by its name, or by its first day when it has none`() {
        val next = weekOf(wednesday.plusWeeks(1))
        val after = weekOf(wednesday.plusWeeks(2))
        val lines = dayLines(week + next + after, mapOf(after[3] to listOf(task("a", after[3]))), today = wednesday)
        assertEquals(PageLine.Head(wednesday), lines[weekIndex(lines, week.first())])
        assertEquals(PageLine.Week(after.first()), lines[weekIndex(lines, after.first())])
        // An empty week is not on the page: the strip shows it without the list going anywhere.
        assertEquals(-1, weekIndex(lines, next.first()))
    }

    // ---- a line in flight ----

    @Test
    fun `a line just written is held on its day, above the blank line`() {
        val thursday = week[3]
        val held = PendingLine(1, thursday, "Call Sam")
        // The line is also what keeps an otherwise empty day on the page while it is being saved.
        val lines = dayLines(week, emptyMap(), listOf(held)).filter { it.section == thursday }
        assertEquals(listOf(PageLine.Head(thursday), PageLine.Written(held), PageLine.Blank(thursday)), lines)
    }

    @Test
    fun `the held line goes the moment the real one is there`() {
        val thursday = week[3]
        val pending = listOf(PendingLine(1, thursday, "Call Sam", nodeId = "t1"))
        val lines = dayLines(week, mapOf(thursday to listOf(task("t1", thursday))), pending)
            .filter { it.section == thursday }
        assertFalse(lines.any { it is PageLine.Written })
        assertEquals(1, lines.count { it is PageLine.Dated })
    }

    /**
     * Between being created and being given its date a task has none — so the index, asked right
     * then, files it under Someday. The page must not.
     */
    @Test
    fun `a task on its way to a day does not flash through Someday`() {
        val pending = listOf(PendingLine(1, week[3], "Call Sam", nodeId = "t1"))
        val lines = somedayLines(listOf(loose("t1"), loose("other")), pending)
        assertEquals(listOf("other"), lines.filterIsInstance<PageLine.Loose>().map { it.task.nodeId })
        assertFalse(lines.any { it is PageLine.Written })
    }

    @Test
    fun `a line written on Someday is held there and replaced there`() {
        val held = somedayLines(emptyList(), listOf(PendingLine(1, null, "Learn Rust", "t9")))
        assertEquals(1, held.count { it is PageLine.Written })

        val landed = somedayLines(listOf(loose("t9")), listOf(PendingLine(1, null, "Learn Rust", "t9")))
        assertFalse(landed.any { it is PageLine.Written })
        assertEquals(1, landed.count { it is PageLine.Loose })
    }

    @Test
    fun `Someday is a heading, what has no date, and one blank line`() {
        assertEquals(
            listOf(PageLine.Head(null), PageLine.Loose(loose("x")), PageLine.Blank(null)),
            somedayLines(listOf(loose("x"))),
        )
    }

    // ---- picking up, and where the page is ----

    @Test
    fun `only a task of ours can be picked up`() {
        val monday = week.first()
        assertEquals(Lifted("a", "a", monday), PageLine.Dated(monday, task("a", monday)).liftable)
        assertEquals(Lifted("x", "x", null), PageLine.Loose(loose("x")).liftable)
        assertEquals(null, PageLine.Dated(monday, event(monday)).liftable)
        assertEquals(null, PageLine.Blank(monday).liftable)
        assertEquals(null, PageLine.Head(monday).liftable)
        assertEquals(null, PageLine.Week(monday).liftable)
    }

    @Test
    fun `the page is on the day whose heading has reached the top`() {
        val thursday = week[3]
        val monday = week.first()
        fun head(day: LocalDate) = PageLine.Head(day)
        val row = PageLine.Dated(wednesday, task("a", wednesday))
        // Wednesday's last line is still showing, and Thursday's heading has arrived under it.
        assertEquals(Place(monday, thursday), placeInView(firstVisible = row, nearTop = listOf(row, head(thursday))))
        // Mid-day, with no heading near the top: whichever day the top line belongs to.
        assertEquals(Place(monday, wednesday), placeInView(firstVisible = row, nearTop = listOf(row)))
        // Two short days' headings both near the top: the lower one is where you have got to.
        assertEquals(
            Place(monday, thursday),
            placeInView(firstVisible = head(wednesday), nearTop = listOf(head(wednesday), head(thursday))),
        )
        assertEquals(null, placeInView(firstVisible = null, nearTop = emptyList()))
        // Someday is not a place among the days.
        assertEquals(null, placeInView(firstVisible = PageLine.Head(null), nearTop = listOf(PageLine.Head(null))))
    }

    @Test
    fun `at a week's name the page is on that week and not yet on a day in it`() {
        val next = PageLine.Week(week.first().plusWeeks(1))
        assertEquals(Place(next.start, null), placeInView(firstVisible = next, nearTop = listOf(next)))
        // Its first day takes over from the name as it arrives.
        val tuesday = PageLine.Head(next.start.plusDays(1))
        assertEquals(
            Place(next.start, next.start.plusDays(1)),
            placeInView(firstVisible = next, nearTop = listOf(next, tuesday)),
        )
    }

    // ---- a task and its planned time are one line ----

    @Test
    fun `a sitting for a task on the same day becomes that task's time`() {
        val sitting = DayItem.Event(
            nodeId = "s", title = "things", start = wednesday.atTime(19, 45), end = wednesday.atTime(20, 15),
            allDay = false, location = null, repeating = false, cancelled = false, sortKey = 1, forTaskId = "t",
        )
        val folded = withSittingsFolded(listOf(sitting, task("t", wednesday)))
        assertEquals(1, folded.size)
        val t = folded.single() as DayItem.Task
        assertTrue(t.hasTime)
        assertEquals(wednesday.atTime(19, 45), t.at)
    }

    @Test
    fun `a sitting whose task is not on the day stays, and appointments are untouched`() {
        val sitting = DayItem.Event(
            nodeId = "s", title = "other", start = wednesday.atTime(10, 0), end = wednesday.atTime(10, 30),
            allDay = false, location = null, repeating = false, cancelled = false, sortKey = 1, forTaskId = "x",
        )
        val on = listOf(sitting, event(wednesday), task("t", wednesday))
        assertEquals(on, withSittingsFolded(on))
    }
}

/** The calendar's week title across a month end said "28 – 3 Jan"; it is Dates.weekSpan now. */
class CalendarWeekTitleTest {
    @org.junit.Test
    fun aWeekAcrossAMonthEndNamesBothMonths() {
        val (title, note) = ie.shoonya.yantra.ui.calendar.heading(
            ie.shoonya.yantra.ui.calendar.CalendarMode.WEEK,
            java.time.YearMonth.of(2026, 12),
            java.time.LocalDate.of(2026, 12, 30),
            7,
            java.util.Locale.ENGLISH,
        )
        org.junit.Assert.assertEquals("28 Dec – 3 Jan", title)
        org.junit.Assert.assertEquals(null, note)
    }
}
