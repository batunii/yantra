package ie.shoonya.yantra.ui.format

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * The one way the app says a date. Every screen, row and widget turns a date into words here, so
 * the same day reads the same one tap apart.
 *
 * **Day first, always**: "21 Dec", "Mon 21 Dec", "Monday 21 December" — the Week's and the
 * calendar's order. The year is added only when it is not this one ("21 Dec 2027").
 *
 * Pure Kotlin, no Compose and no Context, so the widget and the data layer can call it too. Every
 * function takes `today` and a `locale` with defaults, so it is testable on the JVM.
 */
object Dates {

    /** "Today", "Tomorrow", "Yesterday" — or null for any other day. The one copy of these words. */
    fun relativeDay(day: LocalDate, today: LocalDate = LocalDate.now()): String? = when (day) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> null
    }

    /** "21 Dec", or "21 Dec 2027" when the year is not [today]'s. */
    fun short(day: LocalDate, today: LocalDate = LocalDate.now(), locale: Locale = Locale.getDefault()): String {
        val base = "${day.dayOfMonth} ${month(day, locale)}"
        return if (day.year == today.year) base else "$base ${day.year}"
    }

    /** A row's date: "Today" / "Tomorrow" / "Yesterday", or [short]. */
    fun label(day: LocalDate, today: LocalDate = LocalDate.now(), locale: Locale = Locale.getDefault()): String =
        relativeDay(day, today) ?: short(day, today, locale)

    /** [label] of an epoch instant, in the phone's zone. */
    fun label(epochMillis: Long, today: LocalDate = LocalDate.now(), locale: Locale = Locale.getDefault()): String =
        label(dayOf(epochMillis), today, locale)

    /** "Today 09:00" / "21 Dec 2:00 PM" — [label] plus [Clock.format] of the same instant. */
    fun labelWithTime(
        epochMillis: Long,
        today: LocalDate = LocalDate.now(),
        is24: Boolean = Clock.phone24,
        locale: Locale = Locale.getDefault(),
    ): String {
        val time = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalTime()
        return "${label(epochMillis, today, locale)} ${Clock.format(time, is24, locale)}"
    }

    /** "Mon 21 Dec". */
    fun withWeekday(day: LocalDate, locale: Locale = Locale.getDefault()): String =
        "${day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)} ${day.dayOfMonth} ${month(day, locale)}"

    /** "Mon 21 Dec 2026" — a date that has to stand alone (the event sheet). */
    fun withWeekdayAndYear(day: LocalDate, locale: Locale = Locale.getDefault()): String =
        "${withWeekday(day, locale)} ${day.year}"

    /** "Monday 21 Dec" — Home's date line. */
    fun weekdayLong(day: LocalDate, locale: Locale = Locale.getDefault()): String =
        "${day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)} ${day.dayOfMonth} ${month(day, locale)}"

    /** "Monday 21 December" — a heading, and what TalkBack says for a day. */
    fun long(day: LocalDate, locale: Locale = Locale.getDefault()): String =
        "${day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)} ${day.dayOfMonth} " +
            day.month.getDisplayName(TextStyle.FULL, locale)

    /** "Dec 2026". */
    fun monthYear(day: LocalDate, locale: Locale = Locale.getDefault()): String = "${month(day, locale)} ${day.year}"

    /** "20 Dec 2026" — always with the year (a rule's fixed date). */
    fun absolute(day: LocalDate, locale: Locale = Locale.getDefault()): String =
        "${day.dayOfMonth} ${month(day, locale)} ${day.year}"

    /**
     * The date beside a day's name. A day called Today / Tomorrow / Yesterday has given up its
     * weekday to be called that, so its date gives it back: "Sun 20 Dec". A day already called by
     * its weekday needs only "21 Dec".
     */
    fun besideName(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String {
        val date = "${day.dayOfMonth} ${month(day, locale)}"
        val namedForToday = kotlin.math.abs(ChronoUnit.DAYS.between(today, day)) <= 1
        return if (namedForToday) "${day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)} $date" else date
    }

    /** What a day is called on the page: [relativeDay], or its weekday ("Friday"). */
    fun dayName(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String =
        relativeDay(day, today) ?: day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)

    /** A week's dates, as short as they can be said: "21 – 27 Dec", or "28 Dec – 3 Jan" across a month's end. */
    fun weekSpan(week: List<LocalDate>, locale: Locale = Locale.getDefault()): String {
        val from = week.first()
        val to = week.last()
        return if (from.month == to.month) "${from.dayOfMonth} – ${to.dayOfMonth} ${month(to, locale)}"
        else "${from.dayOfMonth} ${month(from, locale)} – ${to.dayOfMonth} ${month(to, locale)}"
    }

    /** How long ago something was finished: "today", "yesterday", "5 days ago", "2 months ago", "Dec 2025". */
    fun ago(day: LocalDate, today: LocalDate = LocalDate.now(), locale: Locale = Locale.getDefault()): String {
        val days = ChronoUnit.DAYS.between(day, today)
        return when {
            days < 1 -> "today"
            days == 1L -> "yesterday"
            days < 30 -> "$days days ago"
            days < 365 -> "${days / 30} months ago"
            else -> monthYear(day, locale)
        }
    }

    /** "3d left" / "Due today" / "2d over" — countdown to a local-midnight deadline. */
    fun countdown(day: LocalDate, today: LocalDate = LocalDate.now()): String {
        val days = ChronoUnit.DAYS.between(today, day)
        return when {
            days > 0L -> "${days}d left"
            days == 0L -> "Due today"
            else -> "${-days}d over"
        }
    }

    fun dayOf(epochMillis: Long): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate()

    private fun month(day: LocalDate, locale: Locale): String = day.month.getDisplayName(TextStyle.SHORT, locale)
}

/**
 * The one way the app says a time of day. It follows the phone's 12/24-hour setting everywhere:
 * "14:00" on a 24-hour phone, "2:00 PM" on a 12-hour one.
 *
 * [phone24] is the phone's setting, refreshed by the app when it starts and resumes
 * (`App.onCreate`, `MainActivity.onResume`) so code with no Context — a row's chips, a view model —
 * still follows it. Code that has a Context may pass `DateFormat.is24HourFormat(context)` instead.
 */
object Clock {
    @Volatile
    var phone24: Boolean = true

    private val H24: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun format(time: LocalTime, is24: Boolean = phone24, locale: Locale = Locale.getDefault()): String =
        if (is24) time.format(H24) else time.format(DateTimeFormatter.ofPattern("h:mm a", locale))

    /** "09:00 – 10:30", or "9:00 AM – 10:30 AM". */
    fun range(from: LocalTime, to: LocalTime, is24: Boolean = phone24, locale: Locale = Locale.getDefault()): String =
        "${format(from, is24, locale)} – ${format(to, is24, locale)}"
}
