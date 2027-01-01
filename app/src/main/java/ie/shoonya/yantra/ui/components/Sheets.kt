package ie.shoonya.yantra.ui.components

import ie.shoonya.yantra.ui.format.Dates
import ie.shoonya.yantra.ui.theme.YantraTextStyles
import android.text.format.DateFormat
import ie.shoonya.yantra.ui.theme.label
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.ui.theme.TABULAR
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraDisplay
import ie.shoonya.yantra.ui.theme.YantraRadius
import ie.shoonya.yantra.ui.theme.YantraSpace
import ie.shoonya.yantra.ui.theme.YantraType
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.abs

/*
 * The floating kit: everything that comes up over the page to take a decision.
 *
 *   YantraSheet      (Page.kt) the sheet itself
 *   SheetTitle       a sheet's or a dialog's name, in one size at one place
 *   SheetActions     the foot of a sheet or a dialog: a quiet way out, then the act
 *   YantraDialog     a question small enough not to need a sheet
 *   YantraDatePicker a month of DayCells, paged
 *   YantraTimePicker two wheels and, on a 12-hour phone, AM/PM
 *   YantraMenu       a short list of words that drops from the thing pressed
 *   YantraSwitch     on or off — and SwitchLine, a row that is one
 *   Swatch           a colour you can pick — and SwatchRow / LabelSwatchRow
 *
 * Every sheet and dialog in the app used to be Material's — an outlined field, a TextButton pair, a
 * crimson "Delete", a date picker in another app's type — each one a small screen from somewhere
 * else. These are those, in this app's parts: one fill, no outlines, keys round, containers at the
 * surface corner, colour only where the law spends it.
 *
 * **The rule for a destructive act**, here because these are where it is asked. Crimson is the world
 * asking, and only on a task row (DESIGN §2.1); a delete is the person's own decision and borrows
 * neither crimson nor the accent. It is said by its word — "Delete", "Forget", "Clear" — on the
 * raised surface, with no colour at all: the word is the warning. Taking a value away without
 * destroying anything ("Clear") is quieter still: a word, with no fill.
 */

/** A sheet's or a dialog's name: 19sp, 700, the display face. One place, one size. */
@Composable
fun SheetTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = YantraTextStyles.sheetTitle,
        color = Yantra.colors.textPrimary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.semantics { heading() },
    )
}

/**
 * The foot of a sheet or a dialog.
 *
 * [extra] sits at the start, apart from the pair — a "Clear" that is neither the way out nor the
 * act. Then the way out, as a word with nothing behind it, and the act, as the one filled key. When
 * the act destroys something it is [destructive]: the same key on the raised surface with no colour
 * (see the rule at the top of this file).
 */
@Composable
fun SheetActions(
    confirmLabel: String?,
    onConfirm: (() -> Unit)?,
    modifier: Modifier = Modifier,
    confirmEnabled: Boolean = true,
    dismissLabel: String? = "Cancel",
    onDismiss: (() -> Unit)? = null,
    destructive: Boolean = false,
    extra: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(top = YantraSpace.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Keep the extra a short word: it is measured first, and a long one once squeezed the
        // confirm out of its own label.
        if (extra != null) extra()
        Spacer(Modifier.weight(1f))
        if (dismissLabel != null && onDismiss != null) {
            WordKey(dismissLabel, onClick = onDismiss)
        }
        if (confirmLabel != null && onConfirm != null) {
            Spacer(Modifier.width(YantraSpace.s))
            YantraButton(
                label = confirmLabel,
                onClick = onConfirm,
                enabled = confirmEnabled,
                tone = if (destructive) ButtonTone.Quiet else ButtonTone.Solid,
            )
        }
    }
}

/**
 * A question small enough not to need a sheet: a name to type, a yes or no.
 *
 * The sheet's surface ([Yantra.colors.cardBg]) at the surface corner, floating in the middle, with
 * its name in the sheet's size and [SheetActions] at its foot. It rises into place rather than
 * appearing. [onConfirm] null leaves only the way out — a dialog whose content is the choice (a row
 * of colours) has nothing to confirm.
 */
@Composable
fun YantraDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    confirmLabel: String? = null,
    onConfirm: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    dismissLabel: String? = "Cancel",
    destructive: Boolean = false,
    extra: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val y = Yantra.colors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier
                .padding(horizontal = YantraSpace.page)
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .imePadding()
                .risesIn()
                .background(y.cardBg, RoundedCornerShape(YantraRadius.surface))
                .padding(horizontal = YantraSpace.page, vertical = YantraSpace.l + YantraSpace.xs),
            verticalArrangement = Arrangement.spacedBy(YantraSpace.m),
        ) {
            if (title != null) SheetTitle(title)
            content()
            SheetActions(
                confirmLabel = confirmLabel,
                onConfirm = onConfirm,
                confirmEnabled = confirmEnabled,
                dismissLabel = dismissLabel,
                onDismiss = onDismiss,
                destructive = destructive,
                extra = extra,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Dates and times
// ---------------------------------------------------------------------------------------------

private val MONTH_NAME = DateTimeFormatter.ofPattern("MMMM")

/** The six weeks a month is drawn on: the Monday on or before the 1st, then 42 days. */
private fun sixWeeks(month: YearMonth): List<LocalDate> {
    val first = month.atDay(1)
    val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
    return (0 until 42).map { start.plusDays(it.toLong()) }
}

/**
 * A date, chosen on a month of [DayCell]s — the calendar's month, at a sheet's size.
 *
 * The arrows turn the page, and so does a swipe across the grid; the month slides the way it went.
 * Six weeks always, so the sheet never changes height under the thumb between a four-row February
 * and a six-row August. A day from the month either side is drawn faded and is still a day you can
 * press — pressing it turns the page there.
 *
 * When [selected] moves to another month from outside (a "Next week" chip), the page follows it.
 */
@Composable
fun YantraDatePicker(
    selected: LocalDate?,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    marked: (LocalDate) -> Boolean = { false },
) {
    val y = Yantra.colors
    val today = remember { LocalDate.now() }
    var month by remember { mutableStateOf(YearMonth.from(selected ?: today)) }
    LaunchedEffect(selected) {
        val m = selected?.let { YearMonth.from(it) }
        if (m != null && m != month) month = m
    }
    val locale = LocalConfiguration.current.locales[0]
    val swipe = with(LocalDensity.current) { 56.dp.toPx() }
    val current by rememberUpdatedState(month)

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = YantraSpace.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(
                buildString {
                    append(month.atDay(1).format(MONTH_NAME.withLocale(locale)))
                    if (month.year != today.year) append(" ${month.year}")
                },
                fontFamily = YantraDisplay,
                fontSize = YantraType.card,
                fontWeight = FontWeight.W700,
                color = y.textPrimary,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            MonthKey(YantraMark.Back, "Previous month") { month = month.minusMonths(1) }
            MonthKey(YantraMark.Forward, "Next month") { month = month.plusMonths(1) }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
            sixWeeks(month).take(7).forEach { d ->
                Text(
                    d.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
                    fontSize = YantraType.caption,
                    fontWeight = FontWeight.W600,
                    color = y.textDim,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        AnimatedContent(
            targetState = month,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { dir * it / 4 } +
                    fadeIn(tween(ARRIVE_MS, delayMillis = LEAVE_MS / 2))) togetherWith
                    (slideOutHorizontally(tween(LEAVE_MS)) { -dir * it / 4 } + fadeOut(tween(LEAVE_MS))) using
                    SizeTransform(clip = false)
            },
            label = "datePickerMonth",
            modifier = Modifier.pointerInput(Unit) {
                var travel = 0f
                detectHorizontalDragGestures(
                    onDragStart = { travel = 0f },
                    onDragEnd = {
                        if (travel <= -swipe) month = current.plusMonths(1)
                        else if (travel >= swipe) month = current.minusMonths(1)
                    },
                    onHorizontalDrag = { change, amount -> travel += amount; change.consume() },
                )
            },
        ) { shown ->
            Column(Modifier.fillMaxWidth()) {
                sixWeeks(shown).chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { day ->
                            val outside = YearMonth.from(day) != shown
                            DayCell(
                                number = day.dayOfMonth,
                                spoken = Dates.long(day, locale),
                                isToday = day == today,
                                faded = outside,
                                chosen = day == selected,
                                marked = marked(day),
                                onClick = {
                                    onSelect(day)
                                    if (outside) month = YearMonth.from(day)
                                },
                                minHeight = 44.dp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthKey(mark: YantraMark, spoken: String, onClick: () -> Unit) =
    IconKey(mark, contentDescription = spoken, onClick = onClick, markSize = YantraIcons.Small)

/**
 * A time, on two wheels.
 *
 * Hours and minutes roll under the thumb and settle on the band across the middle — the raised
 * surface, the one fill, which is how this app says "this one". Tapping a number above or below the
 * band rolls it in. On a phone set to 12-hour time the hours run 12, 1 … 11 and AM/PM is a pair of
 * [SelectChip]s beside them. Every change is reported as it settles; there is no OK inside the
 * picker, because the sheet holding it already has one.
 *
 * TalkBack gets each wheel as one control with its value and an Increase/Decrease action, because a
 * list that scrolls forever is not something a screen reader can usefully walk.
 */
@Composable
fun YantraTimePicker(
    time: LocalTime,
    onTime: (LocalTime) -> Unit,
    modifier: Modifier = Modifier,
) {
    val y = Yantra.colors
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val now by rememberUpdatedState(time)
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(WHEEL_ROW)
                .background(y.tileWarm, RoundedCornerShape(YantraRadius.key)),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (is24) {
                Wheel(24, time.hour, "Hour", { "%02d".format(it) }) { onTime(now.withHour(it)) }
            } else {
                val pm = time.hour >= 12
                Wheel(12, time.hour % 12, "Hour", { if (it == 0) "12" else it.toString() }) {
                    onTime(now.withHour(it + if (now.hour >= 12) 12 else 0))
                }
                Text(":", fontSize = 22.sp, fontWeight = FontWeight.W700, color = y.textPrimary)
                Wheel(60, time.minute, "Minute", { "%02d".format(it) }) { onTime(now.withMinute(it)) }
                Spacer(Modifier.width(YantraSpace.m))
                Column(verticalArrangement = Arrangement.spacedBy(YantraSpace.xs)) {
                    SelectChip("AM", selected = !pm, size = ChipSize.Small) {
                        if (now.hour >= 12) onTime(now.withHour(now.hour - 12))
                    }
                    SelectChip("PM", selected = pm, size = ChipSize.Small) {
                        if (now.hour < 12) onTime(now.withHour(now.hour + 12))
                    }
                }
                return@Row
            }
            Text(":", fontSize = 22.sp, fontWeight = FontWeight.W700, color = y.textPrimary)
            Wheel(60, time.minute, "Minute", { "%02d".format(it) }) { onTime(now.withMinute(it)) }
        }
    }
}

private val WHEEL_ROW = 44.dp
private const val WHEEL_LOOPS = 400

@Composable
private fun Wheel(
    count: Int,
    value: Int,
    spoken: String,
    label: (Int) -> String,
    onValue: (Int) -> Unit,
) {
    val y = Yantra.colors
    val base = (WHEEL_LOOPS / 2) * count
    // Three rows show; the middle one is the value, so the first visible row is one before it.
    val state = rememberLazyListState(initialFirstVisibleItemIndex = base + value - 1)
    val scope = rememberCoroutineScope()
    val centred by remember {
        derivedStateOf {
            val info = state.layoutInfo
            val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - mid) }?.index
                ?: (state.firstVisibleItemIndex + 1)
        }
    }
    val latestValue by rememberUpdatedState(value)
    val report by rememberUpdatedState(onValue)
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.filter { !it }.collect {
            val v = Math.floorMod(centred, count)
            if (v != latestValue) report(v)
        }
    }
    // A value changed from outside (AM/PM, a cleared time) rolls the wheel to it, the short way.
    LaunchedEffect(value) {
        if (state.isScrollInProgress) return@LaunchedEffect
        val at = Math.floorMod(centred, count)
        if (at == value) return@LaunchedEffect
        var step = value - at
        if (step > count / 2) step -= count
        if (step < -count / 2) step += count
        state.animateScrollToItem(centred + step - 1)
    }
    LazyColumn(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(64.dp)
            .height(WHEEL_ROW * 3)
            .clearAndSetSemantics {
                contentDescription = spoken
                stateDescription = label(value)
                customActions = listOf(
                    CustomAccessibilityAction("Increase") { report(Math.floorMod(value + 1, count)); true },
                    CustomAccessibilityAction("Decrease") { report(Math.floorMod(value - 1, count)); true },
                )
            },
    ) {
        items(count * WHEEL_LOOPS) { i ->
            val on = i == centred
            val ink by animateColorAsState(if (on) y.textPrimary else y.textDim, tween(ARRIVE_MS), label = "wheelInk")
            Box(
                Modifier
                    .height(WHEEL_ROW)
                    .fillMaxWidth()
                    .clickable(indication = null, interactionSource = null) {
                        scope.launch { state.animateScrollToItem(i - 1) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(i % count),
                    fontSize = if (on) 22.sp else 17.sp,
                    fontWeight = if (on) FontWeight.W700 else FontWeight.W500,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = TABULAR),
                    color = ink,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Menus
// ---------------------------------------------------------------------------------------------

/**
 * A short list of words that drops from the thing pressed.
 *
 * The sheet's surface at the surface corner, with a soft shadow because it floats and no outline
 * because nothing has one. Its rows are [YantraMenuItem]s: words at a row's size, a chosen one marked
 * with the accent's tick at the far edge.
 */
@Composable
fun YantraMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = modifier.widthIn(min = 184.dp),
        offset = offset,
        shape = RoundedCornerShape(YantraRadius.surface),
        containerColor = Yantra.colors.cardBg,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        border = null,
        content = content,
    )
}

/**
 * One row of a [YantraMenu]. [lead] is a mark or a dot before the words; [selected] puts the tick
 * at the far edge and says so to TalkBack; [quiet] is for a row that is not a choice (None, Clear).
 */
@Composable
fun YantraMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    quiet: Boolean = false,
    enabled: Boolean = true,
    lead: (@Composable () -> Unit)? = null,
) {
    val y = Yantra.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = LINE_HEIGHT)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { if (selected) this.selected = true }
            .padding(horizontal = YantraSpace.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (lead != null) {
            Box(Modifier.width(28.dp), contentAlignment = Alignment.CenterStart) { lead() }
        }
        Text(
            text,
            fontSize = YantraType.row,
            fontWeight = FontWeight.W500,
            color = when {
                !enabled -> y.textDim
                quiet -> y.textMuted
                else -> y.textPrimary
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.weight(1f).widthIn(min = YantraSpace.m))
        if (selected) YantraIcon(YantraMark.Check, size = YantraIcons.Small, tint = y.accent, contentDescription = null)
    }
}

// ---------------------------------------------------------------------------------------------
// On/off
// ---------------------------------------------------------------------------------------------

/**
 * On or off.
 *
 * A key — a capsule — with a disc in it: off is the raised surface with the disc in the dim ink, on
 * is the accent's wash with the disc in the accent, which is what a [SelectChip] that is on looks
 * like. The disc travels on a spring. No outline in either state.
 *
 * The rule: a property that is simply on or off is this switch, at the end of a [SwitchLine]; a
 * choice between named things, even two of them, is [SelectChip]s.
 *
 * [onCheckedChange] null makes it a picture of the state for a row that owns the press.
 */
@Composable
fun YantraSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val y = Yantra.colors
    val track by animateColorAsState(if (checked) y.accentFill else y.tileWarm, tween(ARRIVE_MS), label = "switchTrack")
    val disc by animateColorAsState(if (checked) y.accent else y.textDim, tween(ARRIVE_MS), label = "switchDisc")
    val travel by animateDpAsState(
        if (checked) SWITCH_W - SWITCH_DISC - 8.dp else 0.dp,
        spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "switchTravel",
    )
    Box(
        modifier
            .then(
                if (onCheckedChange != null) Modifier
                    .clip(RoundedCornerShape(YantraRadius.key))
                    .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                else Modifier
            )
            .size(SWITCH_W, 28.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .background(track, RoundedCornerShape(YantraRadius.key))
            .padding(4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = travel).size(SWITCH_DISC).background(disc, CircleShape))
    }
}

private val SWITCH_W = 46.dp
private val SWITCH_DISC = 20.dp

/** A [Line] that is a switch: the whole row toggles, and TalkBack hears one switch with its name. */
@Composable
fun SwitchLine(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    inset: Dp = PAGE_MARGIN,
    enabled: Boolean = true,
    lead: (@Composable () -> Unit)? = null,
) {
    Line(
        title = title,
        note = note,
        inset = inset,
        lead = lead,
        modifier = modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        trailing = { YantraSwitch(checked, onCheckedChange = null, enabled = enabled) },
    )
}

// ---------------------------------------------------------------------------------------------
// Colour
// ---------------------------------------------------------------------------------------------

/**
 * A colour you can pick.
 *
 * Unchosen, the dot sits small in its target; chosen, it grows to fill it and carries a tick in
 * whichever of black or white reads on it. Nothing is drawn round it — a ring was an outline, and
 * the colour itself is never covered by more than the tick. One implementation for labels, lists,
 * workspaces and anything else that wears one of the palette's five.
 */
@Composable
fun Swatch(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val grow by animateFloatAsState(
        if (selected) 1f else 0.7f,
        spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "swatch",
    )
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size - 8.dp)
                .graphicsLayer { scaleX = grow; scaleY = grow }
                .background(color, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                YantraIcon(
                    YantraMark.Check,
                    size = YantraIcons.Small,
                    tint = if (color.luminance() > 0.45f) Color.Black.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.94f),
                    contentDescription = null,
                )
            }
        }
    }
}

/** A row of [Swatch]es, one of [options] chosen. */
@Composable
fun <T> SwatchRow(
    options: List<T>,
    selected: T?,
    colorOf: (T) -> Color,
    nameOf: (T) -> String,
    onPick: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Wraps: the label palette is nine colours and "no colour", more than a phone's width holds in a line.
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    androidx.compose.foundation.layout.FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(YantraSpace.xs),
        verticalArrangement = Arrangement.spacedBy(YantraSpace.xs),
    ) {
        options.forEach { option ->
            Swatch(
                color = colorOf(option),
                selected = option == selected,
                onClick = { onPick(option) },
                contentDescription = nameOf(option),
            )
        }
    }
}

/**
 * The label palette, as stored values in hue order, plus — with [allowNone] — the neutral that means "no
 * colour", which picks null.
 */
@Composable
fun LabelSwatchRow(
    selected: Long?,
    onPick: (Long?) -> Unit,
    modifier: Modifier = Modifier,
    allowNone: Boolean = true,
) {
    val y = Yantra.colors
    val options: List<Long?> = LabelPalette.inHueOrder.map { it.light } + if (allowNone) listOf(null) else emptyList()
    SwatchRow(
        options = options,
        selected = selected,
        colorOf = { v -> if (v == null) y.textDim else y.label(v) },
        nameOf = { v -> LabelPalette.swatches.firstOrNull { it.light == v }?.name ?: "No colour" },
        onPick = onPick,
        modifier = modifier,
    )
}

/**
 * A plain date, on a [YantraSheet]: the month, then Set. For a property that is only a day — a
 * deadline, a date field. Due, which is a day and a time and reminders, has [DueSheet].
 *
 * [onClear] adds a "Clear" word at the foot, for a value that is already set.
 */
@Composable
fun DateSheet(
    title: String,
    initial: LocalDate?,
    onDismiss: () -> Unit,
    onSet: (LocalDate) -> Unit,
    onClear: (() -> Unit)? = null,
) {
    var date by remember { mutableStateOf(initial) }
    YantraSheet(onDismiss = onDismiss, title = title, scrollable = true) {
        YantraDatePicker(selected = date, onSelect = { date = it })
        SheetActions(
            confirmLabel = "Set",
            onConfirm = { date?.let(onSet); onDismiss() },
            confirmEnabled = date != null,
            onDismiss = onDismiss,
            extra = if (onClear != null) ({ WordKey("Clear", onClick = { onClear(); onDismiss() }) }) else null,
        )
    }
}

/**
 * **The one long-press menu on a list, view or group** (R18): what you can do to a node from where
 * it is listed. Items appear only when their action is given, always in one order — Pin, Rename,
 * Icon and colour, Move, Delete — so the same act sits in the same place on every row. [leading]
 * holds a host's own first items (a smart list's "Edit rules"). Each item closes the menu, then
 * acts.
 */
@Composable
fun NodeActionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onPin: (() -> Unit)? = null,
    pinned: Boolean = false,
    onColour: (() -> Unit)? = null,
    colourLabel: String = "Icon and colour…",
    onMove: (() -> Unit)? = null,
    moveLabel: String = "Move to group…",
    deleteLabel: String = "Delete",
    leading: (@Composable ColumnScope.() -> Unit)? = null,
) {
    fun act(a: () -> Unit): () -> Unit = { onDismiss(); a() }
    YantraMenu(expanded = expanded, onDismiss = onDismiss) {
        leading?.invoke(this)
        onPin?.let { YantraMenuItem(text = if (pinned) "Unpin from top" else "Pin to top", onClick = act(it)) }
        onRename?.let { YantraMenuItem(text = "Rename", onClick = act(it)) }
        onColour?.let { YantraMenuItem(text = colourLabel, onClick = act(it)) }
        onMove?.let { YantraMenuItem(text = moveLabel, onClick = act(it)) }
        onDelete?.let { YantraMenuItem(text = deleteLabel, onClick = act(it)) }
    }
}

/** **The one rename dialog** (R18): "Rename", the current name, Save. */
@Composable
fun RenameDialog(initial: String, onDismiss: () -> Unit, onRename: (String) -> Unit) =
    TextFieldDialog(
        title = "Rename",
        confirmLabel = "Save",
        placeholder = "Name",
        initial = initial,
        onDismiss = onDismiss,
        onConfirm = onRename,
    )
