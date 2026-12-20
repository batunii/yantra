package ie.shoonya.yantra.ui.calendar

import ie.shoonya.yantra.ui.format.Dates
import ie.shoonya.yantra.ui.format.Clock
import ie.shoonya.yantra.ui.format.Durations
import ie.shoonya.yantra.ui.theme.YantraTextStyles
import androidx.compose.foundation.background
import ie.shoonya.yantra.ui.theme.label
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.data.format.EventRef
import ie.shoonya.yantra.data.format.EventTime
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.ARRIVE_MS
import ie.shoonya.yantra.ui.components.ButtonTone
import ie.shoonya.yantra.ui.components.LEAVE_MS
import ie.shoonya.yantra.ui.components.Line
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.components.SheetActions
import ie.shoonya.yantra.ui.components.SheetTitle
import ie.shoonya.yantra.ui.components.SwatchRow
import ie.shoonya.yantra.ui.components.SwitchLine
import ie.shoonya.yantra.ui.components.YantraButton
import ie.shoonya.yantra.ui.components.WordKey
import ie.shoonya.yantra.ui.components.YantraDatePicker
import ie.shoonya.yantra.ui.components.YantraMenu
import ie.shoonya.yantra.ui.components.YantraMenuItem
import ie.shoonya.yantra.ui.components.YantraSheet
import ie.shoonya.yantra.ui.components.YantraTimePicker
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.ui.theme.YantraDisplay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraMono
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

/** Durations offered by name, because "an hour" is what people mean rather than 60. */
private val LENGTHS = listOf(15L, 30L, 60L, 120L, 240L)
    .map { Duration.ofMinutes(it) }
    .map { Durations.of(it) to it }

/** Minutes before the start. Null is none. */
private val REMINDERS: List<Pair<String, Int?>> = listOf(
    "None" to null,
    "At the time" to 0,
    "5 min before" to 5,
    "15 min before" to 15,
    "30 min before" to 30,
    "1 hour before" to 60,
    "1 day before" to 1440,
)

/**
 * Making or changing one event.
 *
 * Deliberately not a page: an event is four or five fields and a page of them would be a form. The
 * sheet writes an [EventRef] and hands it back — it knows nothing about where the event lives, which
 * is the caller's problem and differs between a calendar (the inbox) and a page (that page).
 *
 * Repeat is **not** offered here yet. A rule you can set but that only ever draws its first
 * occurrence would be a control that lies; it arrives with expansion — CALENDAR_PLAN.md §4 — and an
 * event that already carries an `rrule:` from a hand-edited file keeps it untouched through a save,
 * because the sheet copies the original rather than rebuilding it.
 */
@Composable
fun EventSheet(
    initial: EventRef?,
    day: LocalDate,
    /** Where the tap landed on a timeline, if that is how this was opened. */
    atTime: LocalTime? = null,
    /** How long a drag on the ruler asked for. */
    length: Duration? = null,
    /** The title of the task a sitting is time for — CALENDAR_PLAN.md §11. Null for an appointment. */
    forTitle: String? = null,
    /** Opens that task. Offered only when there is one. */
    onOpenTask: (() -> Unit)? = null,
    /**
     * Turns this event into a task — CALENDAR_PLAN.md §21.
     *
     * The one way to write about a thing on your calendar: a task is the app's only noun that
     * carries a document, and it brings the checkbox, the list and the focus timer with it. Offered
     * on an event and not on a sitting, which is already a task's time, and not on a new one, which
     * has no line yet to convert.
     */
    onTurnIntoTask: (() -> Unit)? = null,
    onSave: (EventRef) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val y = Yantra.colors
    // A sitting has no title of its own by design — it borrows the task's — so the sheet must not
    // offer a field for one. A blank box above somebody's task would look like a name waiting to be
    // typed, and typing in it would put a second title on a thing that already has one.
    val sitting = initial?.forTaskId != null
    val start0 = initial?.time?.start ?: day.atTime(atTime ?: LocalTime.of(defaultHour(), 0))

    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var allDay by remember { mutableStateOf(initial?.time?.allDay ?: false) }
    var date by remember { mutableStateOf(start0.toLocalDate()) }
    var time by remember { mutableStateOf(start0.toLocalTime()) }
    var length by remember {
        mutableStateOf(
            initial?.time?.takeIf { !it.allDay }?.duration?.takeIf { !it.isZero }
                ?: length ?: Duration.ofHours(1)
        )
    }
    var location by remember { mutableStateOf(initial?.location.orEmpty()) }
    var color by remember { mutableStateOf(initial?.color) }
    // A new event starts with "At the time": an appointment you put in the app is one you want
    // to hear about when it starts. An existing one keeps exactly what it was saved with, None
    // included. All-day is the exception — its "time" is midnight — see the save below.
    var reminder by remember { mutableStateOf(if (initial == null) 0 else initial.reminderMin) }
    val askReminderPermission = ie.shoonya.yantra.ui.components.rememberReminderPermissionRequest()

    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var lengthMenu by remember { mutableStateOf(false) }
    var reminderMenu by remember { mutableStateOf(false) }

    // **Save is pinned; the fields scroll.**
    //
    // The sheet grew a row at a time — a length, a reminder, a colour — and each one pushed the
    // buttons further down until they were off the bottom of the screen. There is no error in
    // that state and nothing looks broken: you pick a colour, you cannot find Save, you tap
    // outside, and the sheet closes having done nothing. So the row that ends the job is the
    // sheet's footer, and the list above it gives instead. Opened all the way, never half — a
    // half-open sheet lays its lower fields outside the window, where no scrolling reaches them.
    YantraSheet(
        onDismiss = onDismiss,
        scrollable = true,
        spacing = 0.dp,
        footer = {
            SheetActions(
                confirmLabel = "Save",
                onConfirm = {
                    onSave(
                        build(
                            initial = initial,
                            title = title.trim(),
                            allDay = allDay,
                            date = date,
                            time = time,
                            length = length,
                            location = location.trim(),
                            color = color,
                            reminder = if (initial == null && allDay && reminder == 0) null else reminder,
                        )
                    )
                    if (reminder != null) askReminderPermission()
                    onDismiss()
                },
                onDismiss = onDismiss,
                extra = if (onDelete != null) ({
                    // Removing a sitting gives the time back; it does not touch the task. A bare
                    // "Delete" over somebody's work is a sentence they would read the wrong way,
                    // and only once. The word is the warning: no crimson, which belongs to task rows.
                    // A word, not a button: Save is the one filled thing in the row, and a long
                    // quiet pill here once squeezed it to an empty blob.
                    WordKey(
                        if (sitting) "Remove time" else "Delete",
                        onClick = { onDelete(); onDismiss() },
                    )
                }) else null,
            )
        },
    ) {
        if (sitting) {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)) {
                SectionLabel("Time for")
                Spacer(Modifier.height(3.dp))
                SheetTitle(forTitle?.ifBlank { null } ?: title.ifBlank { "a task" })
            }
            if (onOpenTask != null) {
                Line(
                    title = "Open the task",
                    onClick = { onOpenTask(); onDismiss() },
                    inset = 0.dp,
                    trailing = { YantraIcon(YantraMark.Forward, tint = y.textMuted, contentDescription = null) },
                )
            }
        } else {
            BasicTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                textStyle = YantraTextStyles.sheetTitle.copy(color = y.textPrimary),
                cursorBrush = SolidColor(y.accent),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                decorationBox = { inner ->
                    Box {
                        if (title.isEmpty()) {
                            Text(
                                "New event",
                                style = YantraTextStyles.sheetTitle,
                                color = y.textDim,
                            )
                        }
                        inner()
                    }
                },
            )
        }

        // The one way to write about it — CALENDAR_PLAN.md §21. Its hours come along as the
        // task's own, because a due date carries a duration.
        if (!sitting && onTurnIntoTask != null) {
            Line(
                title = "Turn into a task",
                onClick = { onTurnIntoTask(); onDismiss() },
                inset = 0.dp,
                trailing = { YantraIcon(YantraMark.Forward, tint = y.textMuted, contentDescription = null) },
            )
        }
        // An all-day sitting is a claim to the whole day rather than time set aside in it, and
        // a place is a property of an appointment. Neither is what a sitting is for.
        if (!sitting) SwitchLine(title = "All day", checked = allDay, onCheckedChange = { allDay = it }, inset = 0.dp)
        Line(
            title = "Date",
            meta = Dates.withWeekdayAndYear(date),
            onClick = { showDate = !showDate; if (showDate) showTime = false },
            inset = 0.dp,
        )
        AnimatedVisibility(visible = showDate, enter = OPEN, exit = CLOSE) {
            YantraDatePicker(selected = date, onSelect = { date = it }, modifier = Modifier.padding(bottom = 8.dp))
        }
        // The hours fold away with All day rather than vanishing, so the rows under them slide
        // up instead of jumping.
        AnimatedVisibility(visible = !allDay, enter = OPEN, exit = CLOSE) {
            Column {
                Line(
                    title = "Starts",
                    meta = Clock.format(time),
                    onClick = { showTime = !showTime; if (showTime) showDate = false },
                    inset = 0.dp,
                )
                AnimatedVisibility(visible = showTime, enter = OPEN, exit = CLOSE) {
                    YantraTimePicker(time = time, onTime = { time = it }, modifier = Modifier.padding(bottom = 8.dp))
                }
                Box {
                    Line(title = "Length", meta = lengthLabel(length), onClick = { lengthMenu = true }, inset = 0.dp)
                    YantraMenu(expanded = lengthMenu, onDismiss = { lengthMenu = false }) {
                        LENGTHS.forEach { (label, d) ->
                            YantraMenuItem(text = label, selected = d == length, onClick = { length = d; lengthMenu = false })
                        }
                    }
                }
            }
        }
        Box {
            Line(
                title = "Reminder",
                meta = REMINDERS.firstOrNull { it.second == reminder }?.first ?: "None",
                onClick = { reminderMenu = true },
                inset = 0.dp,
            )
            YantraMenu(expanded = reminderMenu, onDismiss = { reminderMenu = false }) {
                REMINDERS.forEach { (label, mins) ->
                    YantraMenuItem(
                        text = label,
                        selected = mins == reminder,
                        quiet = mins == null,
                        onClick = { reminder = mins; reminderMenu = false },
                    )
                }
            }
        }
        // Offered on a sitting as much as on an appointment: a block of your own time is
        // exactly the kind of thing somebody wants to find at a glance in a full day.
        Line(title = "Colour", inset = 0.dp)
        // Inherit first, and it is a swatch like the rest rather than a word, because "what this
        // looks like when I do not choose" is a colour you should be able to see beside the ones
        // you could choose instead.
        SwatchRow(
            options = listOf<String?>(null) + EventTint.names,
            // A stored name this build does not know matches nothing, rather than reading as
            // "inherit".
            selected = color?.let { c -> EventTint.names.firstOrNull { it.equals(c, ignoreCase = true) } ?: "\u0000" },
            colorOf = { name ->
                name?.let { EventTint.storedOf(it) }?.let { y.label(it) } ?: y.textDim
            },
            nameOf = { it ?: "Its workspace's colour" },
            onPick = { color = it },
            modifier = Modifier.padding(bottom = 4.dp),
        )
        if (!sitting) Line(
            title = "Where",
            inset = 0.dp,
            trailing = {
                BasicTextField(
                    value = location,
                    onValueChange = { location = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = YantraType.meta, color = y.textPrimary, textAlign = TextAlign.End),
                    cursorBrush = SolidColor(y.accent),
                    modifier = Modifier.widthIn(min = 64.dp, max = 220.dp),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterEnd) {
                            if (location.isEmpty()) Text("None", fontSize = YantraType.meta, color = y.textDim)
                            inner()
                        }
                    },
                )
            },
        )
    }
}

private val OPEN = expandVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(ARRIVE_MS))
private val CLOSE = shrinkVertically(tween(LEAVE_MS)) + fadeOut(tween(LEAVE_MS))

/**
 * The event the sheet's fields describe, keeping everything the sheet does not show.
 *
 * Built from [initial] by copy rather than from scratch, so a rule, a series reference, labels and
 * attendees written by hand or by a newer build survive an edit made here. A sheet that rebuilt the
 * event would silently drop every field it does not have a control for.
 */
private fun build(
    initial: EventRef?,
    title: String,
    allDay: Boolean,
    date: LocalDate,
    time: LocalTime,
    length: Duration,
    location: String,
    color: String?,
    reminder: Int?,
): EventRef {
    val start = if (allDay) date.atStartOfDay() else date.atTime(time)
    val end = if (allDay) date.plusDays(1).atStartOfDay() else start.plus(length)
    val when0 = EventTime(start = start, end = end, zone = initial?.time?.zone, allDay = allDay)
    val base = initial ?: EventRef(id = "", title = "", time = when0)
    return base.copy(
        title = title,
        time = when0,
        location = location.ifEmpty { null },
        color = color,
        reminderMin = reminder,
        raw = null,          // the line has to be re-rendered; it no longer says what it said
    )
}

private fun lengthLabel(d: Duration): String = Durations.of(d)

/** The next whole hour, which is when a thing made now is most often for. */
private fun defaultHour(): Int = (LocalTime.now().hour + 1).coerceAtMost(23)
