package ie.shoonya.yantra.ui.node

import ie.shoonya.yantra.ui.format.Dates
import ie.shoonya.yantra.ui.format.Clock
import ie.shoonya.yantra.ui.format.Durations
import ie.shoonya.yantra.ui.theme.YantraTextStyles
import androidx.compose.foundation.layout.wrapContentHeight
import ie.shoonya.yantra.ui.theme.label
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.data.db.EventWithTitle
import ie.shoonya.yantra.data.device.DeviceCalendarSource
import ie.shoonya.yantra.data.device.DeviceEventDetails
import ie.shoonya.yantra.data.device.MeetingText
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraMono
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.theme.YantraRadius


/**
 * An event's own header — CALENDAR_PLAN.md §23.
 *
 * **Driven by the file, enriched by the calendar.** The when, the place and the colour come from the
 * event's own row, so this is never empty: an event you made yourself has a header, and so does one
 * about somebody else's meeting when the permission is off or the meeting has gone. The guests, the
 * organiser, the description and the way back to the owning app come from the provider when it can
 * be read, and are simply absent when it cannot.
 *
 * That ordering is the fix for a page that came up blank. It used to be the other way round — the
 * whole header was the provider's answer — so a single failed lookup left a title and nothing else,
 * with no way to tell an empty page from a broken one.
 *
 * Columnar, and deliberately: a label column and a value column read as a record of a thing, where
 * the same facts run together as sentences. It is the header of the page rather than content in it,
 * because none of it is yours to edit.
 */
@Composable
internal fun MeetingHeader(
    row: EventWithTitle,
    details: DeviceEventDetails?,
    /**
     * Opens this event for editing — CALENDAR_PLAN.md §28. Null where it is not yours to edit.
     *
     * The asymmetry is the point of the distinction. Somebody else's meeting is read-only and has
     * to look it: this app holds no permission to write their calendar, so a control offering to
     * change the time would be a promise it cannot keep. Your own event is a node like any other,
     * and until now had no way to be changed from the one screen you open it on.
     */
    onEdit: (() -> Unit)? = null,
) {
    val y = Yantra.colors
    val context = LocalContext.current
    val e = row.event
    val start = runCatching { LocalDateTime.parse(e.startLocal) }.getOrNull()
    val end = runCatching { LocalDateTime.parse(e.endLocal) }.getOrNull()
    // Compact by default, and bigger when you ask — CALENDAR_PLAN.md §27. The when, the place and
    // the way in are what a header is for; the guest list and the invitation's small print are what
    // you look up once. Folded, the page under it is still a page rather than a wall of somebody
    // else's text.
    var expanded by remember(e.nodeId) { mutableStateOf(false) }
    val tint = e.color
        ?.let { name -> LabelPalette.swatches.firstOrNull { it.name.equals(name, true) }?.light }
        ?.let { y.label(it) }
        ?: y.accent

    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .background(y.cardBg, RoundedCornerShape(YantraRadius.card))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(tint))
            Spacer(Modifier.width(8.dp))
            // Whose it is, said first. A header that looked like yours would invite an edit
            // that cannot happen — this app holds no permission to write their calendar.
            ie.shoonya.yantra.ui.components.SectionLabel(
                if (row.nodeExtUid != null) {
                    details?.calendarName?.let { "From $it" } ?: "From your calendar"
                } else {
                    "Event"
                },
            )
        }

        Spacer(Modifier.height(10.dp))
        // The when, given the room it deserves: it is the one fact an event has that a note has not.
        Text(
            start?.let { Dates.withWeekday(it.toLocalDate()) } ?: "Sometime",
            fontSize = YantraType.meta,
            fontWeight = FontWeight.W600,
            color = y.textSecondary,
        )
        Spacer(Modifier.height(1.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                when {
                    start == null -> "—"
                    e.allDay -> "All day"
                    end == null || end == start -> Clock.format(start.toLocalTime())
                    else -> Clock.range(start.toLocalTime(), end.toLocalTime())
                },
                style = YantraTextStyles.title,
                color = y.textPrimary,
            )
            if (start != null && end != null && !e.allDay && end != start) {
                Spacer(Modifier.width(10.dp))
                Text(
                    lengthWords(Duration.between(start, end)),
                    fontSize = YantraType.caption,
                    color = y.textDim,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
        }

        // The join link, first and biggest — CALENDAR_PLAN.md §24. On a meeting that has one it is
        // the thing you came for, and every calendar worth using puts it where your thumb already
        // is rather than three lines into a description.
        val conference = MeetingText.conferenceIn(details?.location ?: e.location, details?.description)
        conference?.let { call ->
            Spacer(Modifier.height(12.dp))
            // The one button: not the accent, which is the person's effort, and it leaves the app,
            // so it says so (design-system C7, C22).
            ie.shoonya.yantra.ui.components.YantraButton(
                "Join ${call.name}",
                onClick = { open(context, call.url) },
                tone = ie.shoonya.yantra.ui.components.ButtonTone.Quiet,
                mark = YantraMark.OpenOut,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        val where = (details?.location ?: e.location)
            // A location that is only the video link says nothing the button above has not.
            ?.takeIf { it.trim() != conference?.url }
        val guests = details?.guests.orEmpty()
        // Where it is stays folded-in: it is half of what a header is for.
        where?.let {
            Spacer(Modifier.height(12.dp))
            Field("Where", it)
        }
        // Unwrapped, because Google's web client writes HTML and a description drawn raw is a wall
        // of `<br>`s. See MeetingText.readable.
        val description = MeetingText.readable(details?.description)

        // The header's own controls: how much of itself to show, and — on your own event — the way
        // to change it. "More details" is hidden entirely when there is nothing more behind it, so
        // it is never a button that does nothing.
        //
        // **Above what it reveals, not below it.** These sat after the guests and the description,
        // which meant that once expanded the only way back was to scroll past the entire invitation
        // — a Teams blurb runs to forty lines of boilerplate — to reach a "Less" sitting at the
        // bottom of it. A control that collapses a block cannot live at the end of the block: you
        // have to travel through the thing you are trying to put away. Here it stays a thumb's
        // reach from the title whether the header is open or shut.
        val more = details != null &&
            (details.organiser != null || guests.isNotEmpty() || description.isNotBlank())
        if (more || onEdit != null) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Words you press, at a row's height, in the secondary ink (design-system C7, C15,
                // C22). They were accent links about 26dp tall with a typed chevron.
                if (more) {
                    ie.shoonya.yantra.ui.components.WordKey(
                        if (expanded) "Less" else "More details",
                        onClick = { expanded = !expanded },
                    )
                }
                onEdit?.let { edit -> ie.shoonya.yantra.ui.components.WordKey("Edit", onClick = edit) }
            }
        }

        // Opens under "More details" rather than appearing: the height springs open and the words
        // fade up into it; closing, they go first and the height follows.
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = ie.shoonya.yantra.ui.components.revealIn,
            exit = ie.shoonya.yantra.ui.components.revealOut,
        ) {
        Column(Modifier.fillMaxWidth()) {
            run {
                details?.organiser?.let { Field("Organiser", it) }
                if (guests.isNotEmpty()) {
                    // Capped even when expanded: a company-wide invite runs to three hundred, and the
                    // page is for writing.
                    Field(
                        "Guests",
                        guests.take(12).joinToString(", ") +
                            if (guests.size > 12) "  +${guests.size - 12} more" else "",
                    )
                }
            }

            if (description.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    description,
                    fontSize = YantraType.meta,
                    lineHeight = 18.sp,
                    color = y.textSecondary,
                )
                // Every other link in it, as things you can press. An invitation routinely carries the
                // agenda, the deck and a dial-in page, and a URL you have to select and copy is a URL
                // nobody follows from a phone.
                val others = MeetingText.linksIn(description).filter { it != conference?.url }
                if (others.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    others.take(4).forEach { url ->
                        Text(
                            shortUrl(url),
                            fontSize = YantraType.section,
                            fontWeight = FontWeight.W600,
                            color = y.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { open(context, url) }
                                .wrapContentHeight(Alignment.CenterVertically),
                        )
                    }
                }
            }

            details?.let { d ->
                Spacer(Modifier.height(8.dp))
                // One row on the page you were going to anyway, rather than a choice made instead of
                // opening it. A tap on a meeting should not be able to throw you into another app.
                ie.shoonya.yantra.ui.components.WordKey(
                    "Open in the calendar app",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                DeviceCalendarSource(context).viewIntent(d.eventId, d.beginUtc, d.endUtc),
                            )
                        }
                    },
                )
            }
        }
        }
    }
}

/**
 * The same event, reduced to what stays on screen once its header has scrolled away —
 * CALENDAR_PLAN.md §28.
 *
 * A task's header can scroll away to nothing. A meeting's cannot: the details are what you are
 * writing *against*, and losing them the moment you scroll down to write is the whole complaint
 * this answers. So under the bar, over the top of the page, the event keeps this — when it is, and
 * the way in. Both fit on one line, and neither is something you should have to scroll up to see.
 */
@Composable
internal fun MeetingStrip(row: EventWithTitle, details: DeviceEventDetails?) {
    val y = Yantra.colors
    val context = LocalContext.current
    val e = row.event
    val start = runCatching { LocalDateTime.parse(e.startLocal) }.getOrNull()
    val end = runCatching { LocalDateTime.parse(e.endLocal) }.getOrNull()
    val conference = MeetingText.conferenceIn(details?.location ?: e.location, details?.description)

    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            when {
                start == null -> "—"
                e.allDay -> "All day"
                end == null || end == start -> Clock.format(start.toLocalTime())
                else -> Clock.range(start.toLocalTime(), end.toLocalTime())
            },
            fontFamily = YantraMono,
            fontSize = YantraType.meta,
            fontWeight = FontWeight.W700,
            color = y.textSecondary,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            start?.let { Dates.withWeekday(it.toLocalDate()) } ?: "",
            fontSize = YantraType.caption,
            color = y.textDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        conference?.let { call ->
            Spacer(Modifier.width(8.dp))
            // A word on the raised surface, at a row's height (design-system C7, C15, C22).
            ie.shoonya.yantra.ui.components.WordKey("Join", onClick = { open(context, call.url) }, ground = y.tileWarm)
        }
    }
}

@Composable
private fun Field(label: String, value: String) {
    val y = Yantra.colors
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.Start,
    ) {
        // A field's name is a SectionLabel, as every other field name is (C7).
        ie.shoonya.yantra.ui.components.SectionLabel(
            label,
            modifier = Modifier.width(74.dp).padding(top = 2.dp),
        )
        Text(value, fontSize = YantraType.meta, lineHeight = 17.sp, color = y.textPrimary, modifier = Modifier.weight(1f))
    }
}

/** Hands a link to whatever opens it. A calendar page cannot assume a browser is there. */
private fun open(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(
            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** A link as something readable: the host, and enough of the path to tell two apart. */
private fun shortUrl(url: String): String {
    val host = url.substringAfter("://", url).substringBefore('/')
    val path = url.substringAfter("://", url).substringAfter('/', "")
    return if (path.isEmpty()) host else "$host/${path.take(24)}${if (path.length > 24) "…" else ""}"
}

/** How long: [Durations.of], the one spelling. */
private fun lengthWords(d: Duration): String = Durations.of(d)
