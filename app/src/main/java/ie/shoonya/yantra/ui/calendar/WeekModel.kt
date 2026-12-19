package ie.shoonya.yantra.ui.calendar

import ie.shoonya.yantra.data.db.RailTask
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * The week Home — what is on it, as flat lists of lines.
 *
 * Home opens on a run of days you scroll through, one after another, with a strip of seven dates
 * above that follows wherever you have scrolled to. This file is everything about that screen
 * which is a decision rather than a drawing, kept apart so the rules that fail quietly can be
 * tested on the JVM: which seven days a week is, where a line you have just written sits while the
 * file catches up, and that nothing is ever on the page twice.
 */

/** The seven days of the week [day] falls in, Monday first — the same week [monthGrid] draws. */
fun weekOf(day: LocalDate): List<LocalDate> {
    val monday = mondayOf(day)
    return (0 until 7).map { monday.plusDays(it.toLong()) }
}

/** The Monday of the week [day] falls in — what a week is known by on the page. */
fun mondayOf(day: LocalDate): LocalDate = day.minusDays((day.dayOfWeek.value - 1).toLong())

/**
 * The day whose month names a week.
 *
 * A week that straddles two months has to be called one of them, and ISO already answers which: a
 * week belongs to the year that holds its Thursday. Using the same day for the month means the
 * title turns at the same moment every planner's week does, and never in the middle of one.
 */
fun namingDay(week: List<LocalDate>): LocalDate = week[3]

/**
 * The month above the strip: "December", and "Jan 2027" when the year is not this one.
 *
 * The year is noise for fifty weeks out of fifty-two, and the one thing you need to see the moment
 * you have scrolled across New Year. When it is there the month is shortened to make room for it:
 * the line also holds the way back to today and Someday, and at a large text size a full month
 * with a year does not fit beside them on a phone.
 */
fun monthTitle(week: List<LocalDate>, today: LocalDate, locale: Locale = Locale.getDefault()): String {
    val named = namingDay(week)
    return if (named.year == today.year) named.month.getDisplayName(TextStyle.FULL, locale)
    else "${named.month.getDisplayName(TextStyle.SHORT, locale)} ${named.year}"
}

/** What a day is called on the page: the way you would say it out loud. */
fun dayName(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String = when (day) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    today.minusDays(1) -> "Yesterday"
    else -> day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
}

/**
 * The date beside a day's name.
 *
 * A day called by what it is to today — Today, Tomorrow, Yesterday — has given up its weekday to
 * be called that, so its date gives it back: "Sun 20 Dec". A day already called by its weekday
 * needs only "21 Dec".
 */
fun dayDate(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String {
    val date = "${day.dayOfMonth} ${day.month.getDisplayName(TextStyle.SHORT, locale)}"
    val namedForToday = kotlin.math.abs(ChronoUnit.DAYS.between(today, day)) <= 1
    return if (namedForToday) "${day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)} $date" else date
}

/**
 * What today's heading says beside its name, in place of a date the top of the page already gives:
 * how much of today is left. "2 left" while there are tasks open, "All done" once the last one is
 * ticked, and nothing — the caller falls back to the date — on a day with no tasks at all, because
 * "All done" about an empty day is a pat on the back for nothing.
 *
 * Only tasks count. An event is not something you finish.
 */
fun leftToday(items: List<DayItem>): String? {
    val tasks = items.filterIsInstance<DayItem.Task>()
    val open = tasks.count { !it.done }
    return when {
        tasks.isEmpty() -> null
        open == 0 -> "All done"
        else -> "$open left"
    }
}

/**
 * What a week is called from where today is — "This week", "Next week", "Last week" — or null for
 * one further off than that, which is known by its dates ([weekSpan]) and nothing else.
 *
 * The three that have a name are the three anybody says. "In 7 weeks" was tried: it has to be
 * turned into a date before it means anything, and the date was already beside it.
 */
fun weekName(week: List<LocalDate>, today: LocalDate): String? =
    when (ChronoUnit.WEEKS.between(mondayOf(today), week.first()).toInt()) {
        0 -> "This week"
        1 -> "Next week"
        -1 -> "Last week"
        else -> null
    }

/** A week's dates, as short as they can be said: "21 – 27 Dec", or "28 Dec – 3 Jan" across a month's end. */
fun weekSpan(week: List<LocalDate>, locale: Locale = Locale.getDefault()): String {
    val from = week.first()
    val to = week.last()
    val toMonth = to.month.getDisplayName(TextStyle.SHORT, locale)
    return if (from.month == to.month) "${from.dayOfMonth} – ${to.dayOfMonth} $toMonth"
    else "${from.dayOfMonth} ${from.month.getDisplayName(TextStyle.SHORT, locale)} – ${to.dayOfMonth} $toMonth"
}

/**
 * The days Home can scroll through, around [today].
 *
 * Whole weeks, Monday to Sunday, so the strip never has a day with nothing under it: two behind,
 * the week you are in, and seventeen ahead. Behind is short on purpose — the past is for seeing
 * what was left over, and a fortnight of it is plenty; ahead is long enough that a date a few
 * months out can be dropped onto without leaving the screen.
 *
 * It is a window and not the whole calendar. A day outside it is reached from the month view,
 * which is what a month view is for.
 */
fun weekWindow(today: LocalDate): List<LocalDate> {
    val first = weekOf(today).first().minusWeeks(WEEKS_BEHIND)
    return (0 until (WEEKS_BEHIND + 1 + WEEKS_AHEAD) * 7).map { first.plusDays(it) }
}

const val WEEKS_BEHIND = 2L
const val WEEKS_AHEAD = 17L

/**
 * Whether a day still has something on it — the one dot under a date on the strip.
 *
 * Anything that happens counts, and so does any task not yet finished. A day whose tasks are all
 * done has nothing left on it, which is exactly what an empty dot says.
 */
fun hasOpen(items: List<DayItem>): Boolean = items.any { item ->
    when (item) {
        is DayItem.Task -> !item.done
        is DayItem.Event -> !item.cancelled
        is DayItem.Device -> true
    }
}

/**
 * What a task wears on its line, beyond its words.
 *
 * Home draws tasks from every list and every repository at once, so — unlike a list's own page —
 * nothing about a row is implied by the screen it is on. Each one therefore says where it lives:
 * [list] in words at the end of the line, and [workspace] as one small dot beside it (a stored
 * palette value, and null while only one repository is open, when a dot would distinguish
 * nothing).
 *
 * [priority] is the stored word (`High`, `Medium`); it reaches the glyph's frame and nowhere else,
 * which is the colour law. Labels are not here: a line on this page is one line, and they are a
 * tap away on the task itself.
 */
data class RowDress(
    val priority: String? = null,
    val list: String? = null,
    val workspace: Long? = null,
    val inProgress: Boolean = false,
)

/**
 * A line written on the page that the index has not caught up with yet.
 *
 * Writing a task is two file writes and a rebuild, and for those few frames the line would be
 * blank — the words you just typed gone, then back. This holds them where they were written until
 * the real row arrives. [nodeId] is filled in as soon as the task exists, which is what lets the
 * page stop drawing this the moment the real one is there, and not a frame before.
 */
data class PendingLine(
    val key: Long,
    /** The day it was written on, or null for Someday. */
    val section: LocalDate?,
    val title: String,
    val nodeId: String? = null,
)

/** One line of the page. [section] is the day it belongs to, or null for Someday. */
sealed interface PageLine {
    val key: String
    val section: LocalDate?

    data class Head(override val section: LocalDate?) : PageLine {
        override val key get() = "h|$section"
    }

    /** The name of a week, above the days of it that are on the page. [start] is its Monday. */
    data class Week(val start: LocalDate) : PageLine {
        /** Its Monday, so that a week sorts and is found among days. It is not a day to drop on. */
        override val section: LocalDate get() = start
        override val key get() = "k|$start"
    }

    /** Something with a date: a task, an event, or somebody else's meeting. */
    data class Dated(override val section: LocalDate, val item: DayItem) : PageLine {
        override val key get() = "d|$section|${item.nodeId}|${item.sortKey}"
    }

    /** A task with no date at all — the Someday list. */
    data class Loose(val task: RailTask) : PageLine {
        override val section: LocalDate? get() = null
        override val key get() = "s|${task.nodeId}"
    }

    data class Written(val line: PendingLine) : PageLine {
        override val section get() = line.section
        override val key get() = "w|${line.key}"
    }

    /** The empty ruled line at the foot of a section, where the next thing gets written. */
    data class Blank(override val section: LocalDate?) : PageLine {
        override val key get() = "b|$section"
    }

    /** The task a line can be picked up by, or null when it is not a task of ours. */
    val liftable: Lifted?
        get() = when (this) {
            is Dated -> (item as? DayItem.Task)?.let { Lifted(it.nodeId, it.title, section) }
            is Loose -> Lifted(task.nodeId, task.title.orEmpty(), null)
            else -> null
        }
}

/** A task picked up off the page, and where it was picked up from. */
data class Lifted(val nodeId: String, val title: String, val from: LocalDate?)

/**
 * Every line of the days, top to bottom.
 *
 * **A day with nothing on it is not on the page.** It used to be: every day was a heading and a
 * line to write on, so the page had the same shape full or empty — and a week with two things in
 * it was seven headings and seven empty lines to scroll through to find them. Now a day is here
 * when there is a reason for it to be: something is on it, something has just been written on it,
 * it is [today], or it has been [opened] — asked for by its date on the strip, which is how an
 * empty day is reached to be written on.
 *
 * **A week with nothing in it is not on the page either**, for the same reason. One line for each
 * empty week was tried, and most weeks further out than the next are empty: it was a list of
 * nothing, seventeen lines long. A week that is here is a [PageLine.Week] above its days. The week
 * you are in goes unnamed when today is the first thing in it: Today is already the large word
 * there, and a second one stacked on it is the crowding this page was rebuilt to be rid of.
 *
 * So the list is only what there is. The weeks that are not in it are reached from the strip,
 * which turns a week at a time on its own — see [weekIndex].
 *
 * A day that is here keeps exactly one blank line, however full it is.
 *
 * A [PendingLine] is dropped from its day the moment a real row with its id is there, which is
 * what keeps a line from being on the page twice while a write is in flight.
 */
fun dayLines(
    days: List<LocalDate>,
    items: CalendarDays,
    pending: List<PendingLine> = emptyList(),
    today: LocalDate? = null,
    opened: LocalDate? = null,
): List<PageLine> = buildList {
    for ((start, week) in days.groupBy(::mondayOf)) {
        var firstShown: LocalDate? = null
        val body = buildList {
            for (day in week) {
                val on = withSittingsFolded(
                    items[day].orEmpty()
                        // A cancelled occurrence is a line through somebody's week that says nothing happens.
                        .filterNot { it is DayItem.Event && it.cancelled }
                )
                val here = on.mapTo(HashSet()) { it.nodeId }
                val written = pending.filter { it.section == day && it.nodeId !in here }
                if (on.isEmpty() && written.isEmpty() && day != today && day != opened) continue
                if (firstShown == null) firstShown = day
                add(PageLine.Head(day))
                on.forEach { add(PageLine.Dated(day, it)) }
                written.forEach { add(PageLine.Written(it)) }
                add(PageLine.Blank(day))
            }
        }
        if (body.isNotEmpty() && (today == null || firstShown != today)) add(PageLine.Week(start))
        addAll(body)
    }
}

/**
 * Every line of Someday: what has no date yet, and one blank line.
 *
 * A task just written on a *day* is kept out. Between being created and being given its date it
 * has none — so the index, asked right then, files it here — and without this it would flash
 * through Someday on its way to Thursday.
 */
fun somedayLines(
    someday: List<RailTask>,
    pending: List<PendingLine> = emptyList(),
): List<PageLine> = buildList {
    add(PageLine.Head(null))
    val landingOnADay = pending.filter { it.section != null }.mapNotNullTo(HashSet()) { it.nodeId }
    val loose = someday.filterNot { it.nodeId in landingOnADay }
    loose.forEach { add(PageLine.Loose(it)) }
    val here = loose.mapTo(HashSet()) { it.nodeId }
    pending.filter { it.section == null && it.nodeId !in here }.forEach { add(PageLine.Written(it)) }
    add(PageLine.Blank(null))
}

/** Where a day's heading is in [lines], or -1 when the day is not on the page. */
fun headIndex(lines: List<PageLine>, day: LocalDate): Int =
    lines.indexOfFirst { it is PageLine.Head && it.section == day }

/**
 * Where a week begins in [lines]: its name, or — for the week that goes unnamed — its first day.
 *
 * -1 when the week is not on the page, which is every week with nothing in it. That is the answer
 * the strip turns on: a week that is on the page is scrolled to, and one that is not is shown on
 * the strip alone, for a date in it to be picked.
 */
fun weekIndex(lines: List<PageLine>, start: LocalDate): Int =
    lines.indexOfFirst { line ->
        when (line) {
            is PageLine.Week -> line.start == start
            else -> line.section?.let(::mondayOf) == start
        }
    }

/**
 * Where the page is: the [week] the strip should show, by its Monday, and the [day] in it that
 * has reached the top — or null when what is at the top is a week's name and its first day has
 * not yet arrived under it.
 */
data class Place(val week: LocalDate, val day: LocalDate?)

/**
 * Where the page is, from what is at the top of the screen.
 *
 * [nearTop] are the lines that have come within reach of the top edge, top to bottom;
 * [firstVisible] is the first line on screen. A heading that has reached the top wins — a day's or
 * a week's, whichever is lower: the place changes as a heading arrives, a beat before the last
 * line above it has gone — and otherwise it is wherever the top line belongs. Null on Someday, and
 * before there is anything on screen.
 */
fun placeInView(firstVisible: PageLine?, nearTop: List<PageLine>): Place? {
    val at = nearTop.lastOrNull { it is PageLine.Head || it is PageLine.Week } ?: firstVisible ?: return null
    return when (at) {
        is PageLine.Week -> Place(at.start, null)
        else -> at.section?.let { Place(mondayOf(it), it) }
    }
}


/**
 * A task and the time set aside for it, as one line.
 *
 * Planning a task onto the calendar makes a sitting — an event that says "this hour is for that
 * task". On a day where the task itself is also listed, the page used to show both: the sitting
 * as an appointment ("19:45 things don't stay in place") and the task under it, the same words
 * twice. They are one thing — the task, and when you mean to do it — so the sitting goes and its
 * time is written on the task's line. A task that already has a time of its own keeps it.
 *
 * A sitting whose task is not on this day stays: it is then the only sign of the task here.
 */
fun withSittingsFolded(on: List<DayItem>): List<DayItem> {
    val tasks = on.filterIsInstance<DayItem.Task>().mapTo(HashSet()) { it.nodeId }
    val earliest = on.filterIsInstance<DayItem.Event>()
        .filter { it.forTaskId != null && it.forTaskId in tasks && !it.allDay }
        .groupBy { it.forTaskId!! }
        .mapValues { (_, s) -> s.minOf { it.start } }
    return on.mapNotNull { item ->
        when {
            item is DayItem.Event && item.forTaskId != null && item.forTaskId in tasks -> null
            item is DayItem.Task && !item.hasTime ->
                earliest[item.nodeId]?.let { item.copy(at = it, hasTime = true) } ?: item
            else -> item
        }
    }
}


/**
 * The day's items without the tasks that have a sitting on the same day — for lists that show the
 * sitting itself, with its hours ("20:30, until 21:30"), and so would otherwise show the task again
 * under it as "due". See [withSittingsFolded] for the week page, which keeps the task instead.
 */
fun withoutSatTasks(on: List<DayItem>): List<DayItem> {
    val sat = on.mapNotNullTo(HashSet()) { (it as? DayItem.Event)?.takeIf { e -> !e.allDay }?.forTaskId }
    return if (sat.isEmpty()) on else on.filterNot { it is DayItem.Task && it.nodeId in sat }
}
