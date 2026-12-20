package ie.shoonya.yantra.ui.settings

import ie.shoonya.yantra.ui.format.Clock
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ie.shoonya.yantra.reminders.ReminderReach
import ie.shoonya.yantra.ui.appContainer
import ie.shoonya.yantra.ui.components.ButtonTone
import ie.shoonya.yantra.ui.components.Line
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.components.SheetActions
import ie.shoonya.yantra.ui.components.SwitchLine
import ie.shoonya.yantra.ui.components.WordKey
import ie.shoonya.yantra.ui.components.YantraButton
import ie.shoonya.yantra.ui.components.YantraSheet
import ie.shoonya.yantra.ui.components.YantraTimePicker
import ie.shoonya.yantra.ui.components.rememberNotificationPermissionRequest
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraType
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * What the app may tell you, and when — one switch per kind of notification, the same three names
 * the system's own notification settings show for each channel.
 *
 * Above the switches, only when it is true: notifications cannot reach you (with the one tap that
 * fixes it), or alarms are allowed to be late (with the one tap that fixes that). Both are asked of
 * the system on every return to this screen, because both are changed somewhere else.
 */
@Composable
fun NotificationSettings() {
    val y = Yantra.colors
    val context = LocalContext.current
    val container = appContainer()
    val store = container.notifySettings
    val s by store.state.collectAsStateWithLifecycle()
    val askNotifications = rememberNotificationPermissionRequest()

    var reach by remember { mutableStateOf(ReminderReach.Fine) }
    var exact by remember { mutableStateOf(true) }
    var exactNoteGone by remember { mutableStateOf(store.exactNoteDismissed) }
    var picking by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        reach = ReminderReach.of(context)
        exact = container.reminderScheduler.canExact()
        onPauseOrDispose { }
    }
    val is24 = DateFormat.is24HourFormat(context)
    val timeText = remember(s.summaryAt, is24) {
        Clock.format(s.summaryAt, is24)
    }

    SectionLabel("Notifications")
    Spacer(Modifier.height(2.dp))
    Text(
        "Each one can also be silenced on its own in Android's settings",
        color = y.textMuted,
        fontSize = YantraType.meta,
    )
    Spacer(Modifier.height(10.dp))

    if (!reach.willArrive) {
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Text(
                when (reach) {
                    ReminderReach.NotPermitted -> "YANTRA is not allowed to notify, so none of these will arrive."
                    ReminderReach.AppOff -> "Notifications are off for YANTRA, so none of these will arrive."
                    else -> "The Starting now notification is switched off in Android's settings."
                },
                color = y.textSecondary, fontSize = YantraType.caption, lineHeight = 16.sp,
            )
            Spacer(Modifier.height(8.dp))
            YantraButton(
                if (reach == ReminderReach.NotPermitted) "Allow notifications" else "Open notification settings",
                tone = ButtonTone.Soft,
                onClick = {
                    if (reach == ReminderReach.NotPermitted) askNotifications()
                    else runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
            )
        }
    }

    SwitchLine(
        title = "Planned for today",
        checked = s.summary,
        onCheckedChange = { on ->
            store.update { it.copy(summary = on) }
            if (on) askNotifications()
        },
        note = "A quiet note each morning: what is on today, and what is due",
        inset = 0.dp,
    )
    if (s.summary) {
        Line(
            title = "Morning note at",
            meta = timeText,
            onClick = { picking = true },
            inset = 0.dp,
        )
    }
    SwitchLine(
        title = "Starting now",
        checked = s.startingNow,
        onCheckedChange = { on ->
            store.update { it.copy(startingNow = on) }
            if (on) askNotifications()
        },
        note = "When a sitting, a timed task or an event begins — with Start focus and Snooze",
        inset = 0.dp,
    )
    SwitchLine(
        title = "Deadlines",
        checked = s.deadlines,
        onCheckedChange = { on ->
            store.update { it.copy(deadlines = on) }
            if (on) askNotifications()
        },
        note = "The day before, and the morning of, at the morning note's time",
        inset = 0.dp,
    )

    // One-time and quiet: said once, put away for good. Exact alarms are only ever missing on
    // Android 12, where they can be taken away; without them a notification can be up to ten
    // minutes late rather than absent, so this is a note, not a warning.
    if (!exact && !exactNoteGone) {
        Spacer(Modifier.height(8.dp))
        Text(
            "Notifications may arrive a few minutes late — Android has not allowed YANTRA to use exact alarms.",
            color = y.textMuted, fontSize = YantraType.caption, lineHeight = 16.sp,
        )
        Spacer(Modifier.height(6.dp))
        androidx.compose.foundation.layout.Row {
            WordKey("Allow exact alarms", onClick = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }, ink = y.accentText)
            WordKey("Not now", onClick = {
                store.exactNoteDismissed = true
                exactNoteGone = true
            })
        }
    }

    if (picking) {
        var t by remember { mutableStateOf(s.summaryAt) }
        YantraSheet(onDismiss = { picking = false }, title = "Morning note") {
            YantraTimePicker(time = t, onTime = { t = it })
            SheetActions(
                confirmLabel = "Set",
                onConfirm = {
                    val chosen: LocalTime = t
                    store.update { it.copy(summaryAt = chosen) }
                    picking = false
                },
                onDismiss = { picking = false },
            )
        }
    }
}
