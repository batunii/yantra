package ie.shoonya.yantra.ui.node

import ie.shoonya.yantra.ui.format.Dates
import ie.shoonya.yantra.ui.format.Clock
import androidx.compose.foundation.background
import ie.shoonya.yantra.ui.theme.label
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.data.db.EventWithTitle
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraMono
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius
import ie.shoonya.yantra.ui.components.spine
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.SPINE_WIDTH


/**
 * An event, on the page it is written on — CALENDAR_PLAN.md §18.
 *
 * It used to render through the ordinary text row, which shows a line's *title* and nothing else. An
 * event's title is the least of it: the time is the thing, and a **sitting has no title at all** by
 * design, so it came out as a blank editable row. A list holding two events looked empty, and the
 * one row you could see was one you could accidentally type into.
 *
 * So it is read-only here and says what it is. The line remains the record — this draws it, and the
 * chevron opens what the chevron has always opened.
 */
@Composable
internal fun EventBlockRow(
    row: EventWithTitle,
    onOpen: () -> Unit,
) {
    val y = Yantra.colors
    val e = row.event
    val sitting = e.forNodeId != null
    val start = runCatching { LocalDateTime.parse(e.startLocal) }.getOrNull()
    val end = runCatching { LocalDateTime.parse(e.endLocal) }.getOrNull()
    // The same two colours a block on the day wears, and for the same reasons — the fill is what
    // this thing is, the spine is whose repository it is in. A line on a page and a block on a day
    // are one object seen from two sides; they had better not disagree about colour.
    val tint = LabelPalette.byName(e.color)
        ?.let { y.label(it.light) }
    val workspaceInk = LabelPalette.byName(ie.shoonya.yantra.ui.appContainer().workspaceColours()[e.workspaceId])
        ?.let { y.label(it.light) }
    // Compared against this device's *calendars*, not against the GitHub login it pushes with.
    // The line carries a calendar address, so measuring it against a login would make every event
    // on the device read as somebody else's.
    val mine = ie.shoonya.yantra.ui.appContainer().myCalendarAccounts()

    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(YantraRadius.control))
            .background(tint?.copy(alpha = 0.16f) ?: y.cardBg)
            .clickable(onClick = onOpen)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The same spine the calendar draws and the player draws — see Modifier.spine. On a page
        // every row is from one repository, so this is usually one colour down the whole document:
        // that is the point. It is the same mark meaning the same thing, and the day this page is
        // read beside a list from another repo it is already saying which.
        Box(Modifier.width(SPINE_WIDTH).height(30.dp).spine(workspaceInk ?: tint ?: y.accent))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            // **An event says three things: when, what day, and whose calendar.** One beside the
            // title, two under it — the same shape on every event, so a row is read the same way
            // wherever it appears rather than rearranging itself per surface.
            //
            // The clock goes beside the title because it is the shortest and the most glanced at,
            // and because a task row already puts its date there — an event sitting among tasks
            // should not invent a second shape. The day and the calendar go underneath, where
            // there is room for a name.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    // A sitting borrows its task's words, exactly as it does on the calendar.
                    // Failing that, it is still a piece of time and says so rather than nothing.
                    row.displayTitle?.takeIf { it.isNotBlank() }
                        ?: if (sitting) "Time set aside" else "Event",
                    fontSize = YantraType.body,
                    fontWeight = FontWeight.W600,
                    color = y.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    clockWords(start, end, e.allDay),
                    fontFamily = YantraMono,
                    fontSize = YantraType.caption,
                    color = y.textMuted,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(2.dp))
            // The day, and the calendar it is on. Two things, one line.
            //
            // The calendar is named as the account names it — `shrey@napkin.ie` — and not dressed
            // up as a sentence. "from saieeshward's calendar" was three words of grammar around one
            // word of information, and it pushed the row to three lines and still ellipsised on the
            // part that mattered. An address is shorter than a sentence about an address, and it is
            // also the thing you would recognise.
            //
            // Said for **every** calendar, including your own. There are three states, not two —
            // yours, somebody else's, and one nobody claimed, which is an event typed by hand or
            // written before events carried a calendar. Leaving yours silent made it identical to
            // the unclaimed one.
            //
            // The accent is on the calendar alone, not on the whole line. Colouring the Text
            // coloured the day with it, which made the row look like the *date* was the unusual
            // thing — and a date is the one part of an event nobody needs alerting to. One string
            // so it still ellipsises as one, two spans so only the part that distinguishes this
            // row from its neighbour is lit.
            val day = dayWords(start, sitting)
            Text(
                buildAnnotatedString {
                    day?.let { withStyle(SpanStyle(color = y.textMuted)) { append(it) } }
                    e.author?.let { who ->
                        if (day != null) withStyle(SpanStyle(color = y.textMuted)) { append("  ·  ") }
                        withStyle(
                            SpanStyle(color = if (who in mine) y.textMuted else y.accent),
                        ) { append(who) }
                    }
                },
                fontFamily = YantraMono,
                fontSize = YantraType.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        // The same mark a task row ends on, so one list carries one chevron.
        YantraIcon(YantraMark.Forward, tint = y.textDim, contentDescription = null)
    }
}

/** The clock alone — what sits beside a title. */
internal fun clockWords(start: LocalDateTime?, end: LocalDateTime?, allDay: Boolean): String {
    if (start == null) return "—"
    if (allDay) return "all day"
    val head = Clock.format(start.toLocalTime())
    return when {
        end == null || end == start -> head
        end.toLocalDate() == start.toLocalDate() -> "$head–${Clock.format(end.toLocalTime())}"
        // Across midnight the end clock alone would read as earlier than the start.
        else -> "$head →"
    }
}

/** The day alone — what sits under the title, beside whose calendar it is. */
internal fun dayWords(start: LocalDateTime?, sitting: Boolean): String? {
    if (start == null) return null
    return (if (sitting) "for " else "") + Dates.withWeekday(start.toLocalDate())
}

/**
 * An event whose times could not be read, said plainly.
 *
 * **What it replaces.** An event node with no `event` row fell through to the ordinary text block,
 * which draws an empty, editable line with `Write something…` in it. So a broken meeting looked
 * exactly like a blank note somebody had left on the page — and invited you to type into it, which
 * would write prose into a node the index still believes is an event.
 *
 * It happens when a line and its row disagree: an event whose row was dropped while the node
 * survived. It should be impossible, and the answer to something that should be impossible is to
 * say so rather than disguise it as an ordinary empty line.
 *
 * Kept on screen rather than hidden, because the node is somebody's and vanishing is worse than
 * wrong. Tapping still opens it.
 */
@Composable
internal fun BrokenEventRow(title: String?, onOpen: () -> Unit) {
    val y = Yantra.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(YantraRadius.control))
            .clickable(onClick = onOpen)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(SPINE_WIDTH).height(30.dp).spine(y.textDim))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title?.takeIf { it.isNotBlank() } ?: "Event",
                fontSize = YantraType.body,
                fontWeight = FontWeight.W600,
                color = y.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "times could not be read",
                fontSize = YantraType.meta,
                color = y.textDim,
                maxLines = 1,
            )
        }
    }
}

/** When it is, in as few words as say it. */
internal fun whenWords(
    start: LocalDateTime?,
    end: LocalDateTime?,
    allDay: Boolean,
    sitting: Boolean,
): String {
    if (start == null) return "Sometime"
    val prefix = if (sitting) "for " else ""
    if (allDay) return prefix + Dates.withWeekday(start.toLocalDate()) + " · all day"
    val head = "${Dates.withWeekday(start.toLocalDate())} · ${Clock.format(start.toLocalTime())}"
    // A moment has no tail, and an end on the same day needs only its clock.
    return prefix + when {
        end == null || end == start -> head
        end.toLocalDate() == start.toLocalDate() -> "$head–${Clock.format(end.toLocalTime())}"
        else -> "$head → ${Dates.withWeekday(end.toLocalDate())} ${Clock.format(end.toLocalTime())}"
    }
}


/**
 * When this page's event is, shown in the band — CALENDAR_PLAN.md §18.
 *
 * A document with a title and no date is a note that used to be a meeting. This sits where a task's
 * chips sit, and says the one thing about an event that its title cannot.
 */
@Composable
internal fun EventWhenChip(row: EventWithTitle) {
    val y = Yantra.colors
    val e = row.event
    val start = runCatching { LocalDateTime.parse(e.startLocal) }.getOrNull()
    val end = runCatching { LocalDateTime.parse(e.endLocal) }.getOrNull()
    Row(
        Modifier
            .padding(top = 6.dp)
            // A tag, not a key and not the accent: an appointment is the world's, and a fact you
            // read is the read-only tag shape (design-system C1, C21).
            .clip(RoundedCornerShape(YantraRadius.tiny))
            .background(y.neutralChipBg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            whenWords(start, end, e.allDay, e.forNodeId != null),
            fontFamily = YantraMono,
            fontSize = YantraType.caption,
            fontWeight = FontWeight.W700,
            color = y.textSecondary,
        )
    }
}
