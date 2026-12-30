package ie.shoonya.yantra.ui.components

import ie.shoonya.yantra.ui.format.Clock
import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import ie.shoonya.yantra.ui.theme.YantraSpace
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.height
import androidx.lifecycle.compose.LifecycleResumeEffect
import ie.shoonya.yantra.data.format.DueSpec
import ie.shoonya.yantra.reminders.ReminderReach
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraDisplay
import androidx.compose.ui.text.font.FontWeight
import ie.shoonya.yantra.ui.theme.Yantra
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraMark

/**
 * What a whole set of reminders is called, on the row that opens the picker.
 *
 * Two are spelled out, because two is the case this exists for — half an hour before to get there,
 * a day before to have something ready — and reading them back is how you check you set the ones
 * you meant. Beyond that it is a count: three offsets do not fit on a row beside their own label,
 * and the menu below is one tap away and shows every one of them ticked.
 */
private fun remindersLabel(offsets: List<Int>, timed: Boolean): String = when {
    offsets.isEmpty() -> "None"
    offsets.size <= 2 -> offsets.joinToString(", ") { reminderLabel(it, timed) }
    else -> "${offsets.size} reminders"
}

/** Reminder offsets in minutes before the due instant (see BuiltIns docs). */
private const val REMIND_ON_TIME = 0
private const val REMIND_ON_THE_DAY = -540 // 09:00 on the day, for all-day tasks

private fun reminderLabel(min: Int?, timed: Boolean): String = when (min) {
    null -> "None"
    REMIND_ON_TIME -> if (timed) "On time" else "None"
    30 -> "30 min before"
    60 -> "1 hour before"
    1440 -> "1 day before"
    REMIND_ON_THE_DAY -> "On the day (9:00)"
    else -> "${min} min before"
}

/**
 * TickTick-style Due sheet: one surface for date, optional time, and the reminder that hangs
 * off them. Emits the exact instant (timed) or the local-midnight instant (all-day) plus the
 * reminder offset — the repo's setDue writes all three columns together.
 */
@Composable
fun DueSheet(
    initialDateMillis: Long?,
    initialHasTime: Boolean,
    initialReminders: List<Int>,
    onDismiss: () -> Unit,
    onSet: (dateMillis: Long, hasTime: Boolean, reminders: List<Int>) -> Unit,
    onClear: (() -> Unit)? = null,
) {
    val y = Yantra.colors
    val initialZoned = initialDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) }
    // A plain local date: the old M3 picker trafficked in UTC midnights and had to be converted
    // both ways; this one is a LocalDate end to end, turned into an instant only on Set.
    var date by remember { mutableStateOf(initialZoned?.toLocalDate() ?: LocalDate.now()) }
    var time by remember { mutableStateOf(if (initialHasTime) initialZoned?.toLocalTime() else null) }
    var reminders by remember { mutableStateOf(DueSpec.reminders(initialReminders)) }
    // The wheels open under the Time line rather than in a dialog over the sheet: a second window
    // for two numbers was the heaviest thing on the sheet.
    var timeOpen by remember { mutableStateOf(false) }
    var reminderMenu by remember { mutableStateOf(false) }
    val requestPermissions = rememberReminderPermissionRequest()
    // Re-asked every time this sheet comes forward, because all three answers change outside the
    // app — in the permission dialog, or in Settings — and a remembered one is wrong exactly when
    // somebody has just gone and fixed it.
    val context = LocalContext.current
    var reach by remember { mutableStateOf(ReminderReach.Fine) }
    LifecycleResumeEffect(Unit) {
        reach = ReminderReach.of(context)
        onPauseOrDispose { }
    }
    val is24 = android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)

    fun giveTime(t: LocalTime) {
        if (time == null) {
            // Fresh time defaults to "On time" unless something is already chosen. The all-day
            // offset goes with the all-day-ness it belonged to.
            val kept = reminders - REMIND_ON_THE_DAY
            reminders = if (kept.isEmpty()) listOf(REMIND_ON_TIME) else kept
        }
        time = t
    }

    // Scrollable: with the wheels open the sheet is taller than a small phone. The month grid is
    // not itself a vertical scroller (the M3 one was, which is what made a scrolling sheet stick),
    // so nesting it here is safe.
    YantraSheet(onDismiss = onDismiss, title = "Due", scrollable = true, spacing = YantraSpace.s) {
        Row(horizontalArrangement = Arrangement.spacedBy(YantraSpace.s)) {
            listOf(
                "Today" to LocalDate.now(),
                "Tomorrow" to LocalDate.now().plusDays(1),
                "Next week" to LocalDate.now().plusWeeks(1),
            ).forEach { (label, target) ->
                SelectChip(label = label, selected = date == target, onClick = { date = target })
            }
        }

        YantraDatePicker(selected = date, onSelect = { date = it }, modifier = Modifier.padding(top = YantraSpace.xs))

        // Time
        Line(
            title = "Time",
            meta = time?.let { Clock.format(it, is24) } ?: "None",
            onClick = {
                if (time == null) giveTime(LocalTime.of(9, 0))
                timeOpen = !timeOpen
            },
            inset = 0.dp,
            lead = { YantraIcon(YantraMark.Clock, tint = y.textSecondary, contentDescription = null) },
            trailing = if (time != null) ({
                IconKey(YantraMark.Close, "Clear time", onClick = {
                    time = null
                    timeOpen = false
                    // An offset measured from a time cannot survive the time being taken
                    // away; "on the day" is the only one that means anything without it.
                    reminders = reminders.filter { it == REMIND_ON_THE_DAY }
                })
            }) else null,
        )
        AnimatedVisibility(
            visible = timeOpen && time != null,
            enter = expandVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(ARRIVE_MS)),
            exit = shrinkVertically(tween(LEAVE_MS)) + fadeOut(tween(LEAVE_MS)),
        ) {
            YantraTimePicker(time = time ?: LocalTime.of(9, 0), onTime = { giveTime(it) })
        }

        // Reminder
        Box {
            Line(
                title = "Reminder",
                meta = remindersLabel(reminders, timed = time != null),
                onClick = { reminderMenu = true },
                inset = 0.dp,
                lead = { YantraIcon(YantraMark.Alarm, tint = y.textSecondary, contentDescription = null) },
            )
            YantraMenu(expanded = reminderMenu, onDismiss = { reminderMenu = false }) {
                // Each offset is a toggle and the menu stays open, because picking two is the
                // whole point: a menu that closed on the first tap would make the second
                // reminder cost another trip through the row to get back here, and nothing on
                // screen would have said that a second one was allowed.
                val options: List<Int> =
                    if (time != null) listOf(REMIND_ON_TIME, 30, 60, 1440)
                    else listOf(REMIND_ON_THE_DAY)
                options.forEach { option ->
                    val on = option in reminders
                    // Only the chosen ones carry a mark. An empty slot beside every other line is
                    // what says these are not one-of-five.
                    YantraMenuItem(
                        text = reminderLabel(option, timed = time != null),
                        selected = on,
                        onClick = {
                            reminders =
                                if (on) reminders - option
                                else DueSpec.reminders(reminders + option)
                        },
                    )
                }
                // Clearing is a different kind of act from unticking four things, and it is the
                // one that closes the menu: there is nothing left to look at.
                YantraMenuItem(text = "None", quiet = true, onClick = { reminders = emptyList(); reminderMenu = false })
            }
        }

        // Said here, where the reminder is being chosen, and not after it fails to arrive.
        //
        // Everything about a reminder worked except arriving: the alarm was armed, the phone
        // woke on time, the task was checked, and then nothing was shown because notifications
        // were off. The sheet went on offering "30 minutes before" as though it meant
        // something. A promise the app cannot keep is worth interrupting for, and this is the
        // only moment anybody is thinking about it.
        //
        // Only when a reminder is actually chosen. Nobody setting a plain due date needs to be
        // told about notifications they are not asking for.
        if (reminders.isNotEmpty() && !reach.willArrive) {
            // The whole thing is one tappable line; the remedy is in the sentence rather than
            // under it.
            Text(
                reach.message,
                // The secondary ink, not amber: amber is priority on a task row (design-system C3).
                color = y.textSecondary,
                fontSize = YantraType.caption,
                modifier = Modifier
                    .clickable {
                        if (reach == ReminderReach.NotPermitted) requestPermissions()
                        else context.startActivity(notificationSettings(context))
                    }
                    .padding(bottom = 6.dp),
            )
        }

        SheetActions(
            confirmLabel = "Set",
            onConfirm = {
                // All-day → local midnight; timed → exact instant. DST-gap times resolve to the
                // shifted valid instant (documented behavior).
                val instant = (time?.let { date.atTime(it) } ?: date.atStartOfDay())
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                onSet(instant, time != null, reminders)
                if (reminders.isNotEmpty()) requestPermissions()
                onDismiss()
            },
            onDismiss = onDismiss,
            extra = if (onClear != null) ({ WordKey("Clear", onClick = { onClear(); onDismiss() }) }) else null,
        )
    }
}

/**
 * Contextual permission nudges, invoked when a reminder is confirmed: the notification
 * permission on 33+, and, the first time only, the exact-alarm settings screen when exact alarms
 * are not allowed (from Android 14 they start off). Once, because that screen is a whole page in
 * Settings, and opening it on every reminder would be a nag; after that the ask lives in Settings ›
 * Notifications. Denial is non-fatal — the alarm is still set, within ten minutes.
 */
@Composable
fun rememberReminderPermissionRequest(): () -> Unit {
    val context = LocalContext.current
    // The notification half is shared now — a focus session needs exactly the same grant, and two
    // copies of the ask is two places for the SDK check to drift.
    val notifications = rememberNotificationPermissionRequest()
    return {
        notifications()
        val asked = context.getSharedPreferences(EXACT_ASK_PREFS, android.content.Context.MODE_PRIVATE)
        if (!asked.getBoolean(EXACT_ASKED, false) &&
            !context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        ) {
            asked.edit().putBoolean(EXACT_ASKED, true).apply()
            // Said before the page opens, so a Settings screen does not appear out of nowhere.
            android.widget.Toast.makeText(context, "Allow exact alarms so reminders ring on the minute", android.widget.Toast.LENGTH_LONG).show()
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                )
            }
        }
    }
}

/**
 * The system screen for this app's notifications, which is the only place the last two
 * [ReminderReach] answers can be undone.
 *
 * Not a permission dialog: once notifications are off for the app or for the channel, nothing the
 * app can ask will turn them back on, and offering a button that silently does nothing would be
 * the same failure one level up.
 */
private fun notificationSettings(context: android.content.Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

private const val EXACT_ASK_PREFS = "yantra_exact_alarm"
private const val EXACT_ASKED = "asked"
