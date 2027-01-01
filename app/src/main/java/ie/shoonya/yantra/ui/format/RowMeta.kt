package ie.shoonya.yantra.ui.format

import java.time.LocalDate
import java.time.LocalTime

/**
 * What a task's row says under its title — one line, everywhere a task is listed: list pages, smart
 * lists and Today, the Week, the rail, widgets, and any notification that describes a task.
 *
 * **The rule** (docs/design-system.md, "Shape means"):
 *
 * - a **round pill** means *tap to change* — never on a row;
 * - a **square chip** means *this needs you* — exactly three things: an overdue date (crimson), a
 *   date that is today (accent), and "You" on a task assigned to you in a **shared** workspace;
 * - **coloured text** is information — the list (its dot in the list's colour, the name in the
 *   secondary ink), any other date, somebody else ("@login"), and tags as words in their label's
 *   soft tint.
 *
 * Pure Kotlin with plain data in, so a widget or a notification calls exactly this and cannot drift.
 */

/** Personal: the workspace that is yours alone, the one id that is never a shared repository. */
const val PERSONAL_WORKSPACE = ""

/** What a part is drawn as. [CHIP] is the square "needs you" chip; everything else is text. */
enum class MetaKind { CHIP, TEXT }

enum class MetaRole { DATE, PERSON, LIST, TAG }

enum class MetaTone {
    /** Ordinary text, or the neutral "You" chip. */
    PLAIN,
    /** Overdue: crimson. */
    LATE,
    /** Today: the accent. */
    TODAY,
}

/**
 * One fact on the line. [colour] is a stored ARGB value: the list's dot for [MetaRole.LIST], the
 * label's hue for a [MetaRole.TAG]; null otherwise.
 */
data class MetaPart(
    val text: String,
    val role: MetaRole,
    val kind: MetaKind = MetaKind.TEXT,
    val tone: MetaTone = MetaTone.PLAIN,
    val colour: Long? = null,
    /**
     * [MetaRole.LIST] only: the workspace's colour, for the dot before the name (WhereMark). Null
     * while one workspace is open — then there is no dot. The name itself wears [colour], the
     * list's own: the dot says which workspace, the word which list.
     */
    val dot: Long? = null,
)

/** A task's facts, as plain values. Anything unknown is left null. */
data class RowMetaTask(
    val list: String? = null,
    /** The list's colour, a stored ARGB value. */
    val listColour: Long? = null,
    /** The workspace's colour for the dot, or null when only one workspace is open. */
    val workspaceColour: Long? = null,
    val workspaceId: String = PERSONAL_WORKSPACE,
    val due: LocalDate? = null,
    val dueTime: LocalTime? = null,
    val deadline: LocalDate? = null,
    /** The assignee's login, undecorated. */
    val assignee: String? = null,
    val tags: List<MetaTag> = emptyList(),
    val done: Boolean = false,
    /** The day it was finished, when known. Said only in history ("Done 21 Dec"), never live. */
    val doneOn: LocalDate? = null,
)

data class MetaTag(val id: String, val name: String, val colour: Long? = null)

/** Where the row is being read. */
data class RowMetaContext(
    val today: LocalDate,
    val now: LocalTime = LocalTime.MAX,
    /**
     * The day heading the row sits under (the Week), or the day a view is about (Today). A date-only
     * due on that day is the heading's to say; one with a time still says its time.
     */
    val listedUnder: LocalDate? = null,
    /** False on the list's own page: the page is the list. */
    val showList: Boolean = true,
    /** False while a clock runs on the task: its elapsed count is the time that matters. */
    val showDate: Boolean = true,
    /**
     * The hour of a task timed on [listedUnder]'s day leads this line rather than the title's (the
     * Week). In front of the title it pushed timed titles in from untimed ones, and a title that
     * wrapped hung under itself: three left edges on one row.
     */
    val timeOnLine: Boolean = false,
    /** False where the view is already about one person. */
    val showPerson: Boolean = true,
    /** The reader's login in this task's workspace, for "You". */
    val me: String? = null,
    /** Tags the view already names (every row here has them), by id. */
    val hiddenTagIds: Set<String> = emptySet(),
    /**
     * A record, not a to-do list (Stats): only where the task lives and what it is about — the list
     * and the tags. No dates, no people, and so never a chip: nothing in a record is asking.
     */
    val history: Boolean = false,
)

/**
 * The line's parts, already in drawing order: **chips first** (what needs you), then the list, then
 * the remaining text (another date, somebody else), then tags — so when the line runs out of room,
 * tags are what give way. Nothing else: priority is on the glyph's frame, who added a task is on its
 * page. A finished task never raises a chip; nothing is being asked of it.
 */
fun rowMetaParts(task: RowMetaTask, context: RowMetaContext): List<MetaPart> {
    val today = context.today
    val chips = ArrayList<MetaPart>(3)
    val words = ArrayList<MetaPart>(4)
    // When it is: first on the line, as a word — the heading above already says which day.
    var hour: MetaPart? = null

    if (context.showDate && !context.history) {
        task.due?.let { day ->
            val timed = task.dueTime != null
            val late = day < today || (day == today && timed && task.dueTime!! < context.now)
            val text = when {
                timed && day == today -> Clock.format(task.dueTime!!)
                timed -> "${Dates.label(day, today)} ${Clock.format(task.dueTime!!)}"
                else -> Dates.label(day, today)
            }
            val hourHere = timed && context.timeOnLine && day == context.listedUnder
            when {
                task.done -> if (day != context.listedUnder) words += MetaPart(text, MetaRole.DATE)
                    else if (hourHere) hour = MetaPart(Clock.format(task.dueTime!!), MetaRole.DATE)
                late -> chips += MetaPart(text, MetaRole.DATE, MetaKind.CHIP, MetaTone.LATE)
                day == today -> if (timed || day != context.listedUnder) {
                    chips += MetaPart(text, MetaRole.DATE, MetaKind.CHIP, MetaTone.TODAY)
                }
                day != context.listedUnder -> words += MetaPart(text, MetaRole.DATE)
                hourHere -> hour = MetaPart(Clock.format(task.dueTime!!), MetaRole.DATE)
            }
        }
        task.deadline?.takeIf { task.due == null || it != task.due }?.let { day ->
            val text = "by ${Dates.label(day, today)}"
            when {
                task.done -> if (day != context.listedUnder) words += MetaPart(text, MetaRole.DATE)
                day < today -> chips += MetaPart(text, MetaRole.DATE, MetaKind.CHIP, MetaTone.LATE)
                day == today -> if (day != context.listedUnder) {
                    chips += MetaPart(text, MetaRole.DATE, MetaKind.CHIP, MetaTone.TODAY)
                }
                day != context.listedUnder -> words += MetaPart(text, MetaRole.DATE)
            }
        }
    }

    // History has one date worth saying, the day it was finished, and as plain words.
    if (context.history) task.doneOn?.let { words += MetaPart("Done ${Dates.short(it, today)}", MetaRole.DATE) }

    if (context.showPerson && !context.history) {
        task.assignee?.takeIf { it.isNotBlank() }?.let { login ->
            val mine = context.me?.equals(login, ignoreCase = true) == true
            val shared = task.workspaceId != PERSONAL_WORKSPACE
            when {
                // Yours, where others could have had it: that needs you. In Personal it is always
                // you, so it says nothing.
                mine && shared && !task.done -> chips += MetaPart("You", MetaRole.PERSON, MetaKind.CHIP)
                mine -> Unit
                else -> words += MetaPart("@$login", MetaRole.PERSON)
            }
        }
    }

    val list = if (context.showList) {
        task.list?.takeIf { it.isNotBlank() }?.let { MetaPart(it, MetaRole.LIST, colour = task.listColour, dot = task.workspaceColour) }
    } else null

    val tags = task.tags
        .filterNot { tag -> context.hiddenTagIds.any { it.equals(tag.id, ignoreCase = true) } }
        // Written as it is typed and stored, `#bug` — a tag reads as a tag in plain words and does
        // not lean on its colour alone, which ten colours across a workspace's labels cannot carry.
        .map { MetaPart("#" + it.name.removePrefix("#"), MetaRole.TAG, colour = it.colour) }

    return listOfNotNull(hour) + chips + listOfNotNull(list) + words + tags
}

/**
 * How many trailing tags to drop so the line fits [available]: 0 when it all fits, else the fewest
 * that make it fit with a "+N" at the end ([lineWidth] is the width with that many dropped, its
 * "+N" included). When even dropping every tag is too wide, every tag goes and the text ellipsises.
 */
fun tagsToDrop(tagCount: Int, available: Int, lineWidth: (dropped: Int) -> Int): Int {
    for (dropped in 0..tagCount) if (lineWidth(dropped) <= available) return dropped
    return tagCount
}

/** The line as plain text, for a notification or anything that cannot draw: "Today · Errands · home". */
fun rowMetaText(parts: List<MetaPart>): String = parts.joinToString(" · ") { it.text }
