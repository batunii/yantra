package ie.shoonya.yantra.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import ie.shoonya.yantra.domain.FocusSessionService
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.format.Dates
import ie.shoonya.yantra.ui.theme.label
import ie.shoonya.yantra.ui.theme.labelText
import ie.shoonya.yantra.ui.theme.labelWash
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.ui.theme.YantraText
import androidx.compose.ui.geometry.Size
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

/**
 * What a chip *means*, over and above what it says. Kept out of [ChipData.color] because the
 * status voices are theme values ([YantraColors.overdue] etc.) and [chipFor] is non-composable —
 * so the meaning is decided at build time and the colour resolved at draw time.
 */
enum class ChipStatus { None, Overdue, Due, Warn, Done }

data class ChipData(
    val defId: String,
    val label: String,
    val color: Color?,
    /** The mark — ICONS.md §1. Positional, where the ImageVector used to be. */
    val mark: YantraMark? = null,
    val status: ChipStatus = ChipStatus.None,
    /** Set on the Priority chip so rows can carry priority on the checkbox too. */
    val isPriority: Boolean = false,
    /** Set on a label so a row can give it the `#name` form the design uses. */
    val isLabel: Boolean = false,
    /**
     * The stored value, undecorated — set on the assignee, null everywhere else.
     *
     * A row has to ask "is this me?", and [label] is not the place to ask it: it is already
     * `@login`, and `@login · no access` when the roster says so. Comparing by stripping a sigil
     * and an optional suffix is a comparison that drifts the first time either is reworded.
     */
    val raw: String? = null,
    /** The day a due or deadline chip is about — so a row's words can be built without its label. */
    val day: java.time.LocalDate? = null,
    /** The due time, when the due date has one. */
    val time: java.time.LocalTime? = null,
)

/** The packed-ARGB Long a label stores, opaque — the form [LabelPalette] speaks in. */
internal fun Color.toStoredValue(): Long = ie.shoonya.yantra.ui.theme.storedValueOf(this)

/** Resolved chip surface/dot/text for a (possibly null) identity color. */
data class ChipStyle(val bg: Color, val dot: Color, val text: Color)

/** Status wins over identity colour: urgency has to out-shout decoration. */
@Composable
fun chipStyleFor(chip: ChipData): ChipStyle {
    val y = Yantra.colors
    return when (chip.status) {
        ChipStatus.Overdue -> ChipStyle(y.overdueChipBg, y.overdue, y.overdue)
        ChipStatus.Due -> ChipStyle(y.dueChipBg, y.dueText, y.dueText)
        ChipStatus.Warn -> ChipStyle(y.warningChipBg, y.warning, y.warning)
        ChipStatus.Done -> ChipStyle(y.successChipBg, y.success, y.success)
        ChipStatus.None -> chipStyleFor(chip.color)
    }
}

@Composable
fun chipStyleFor(rawBase: Color?): ChipStyle {
    val y = Yantra.colors
    // The one label lookup and text recipe (theme/YantraColors.kt), shared with WhereMark.
    val base = y.label(rawBase)
    return if (base == null) {
        ChipStyle(bg = y.neutralChipBg, dot = y.textDim, text = y.textSecondary)
    } else {
        ChipStyle(bg = y.labelWash(base), dot = base, text = y.labelText(base))
    }
}

/**
 * The square chip: **this needs you**. Tiny radius (4), padding 8 / 2, a Small mark, caption 11
 * W600, colours from [chipStyleFor]. Only [MetaLine] draws it, and only for what
 * [ie.shoonya.yantra.ui.format.rowMetaParts] classes as a chip: an overdue date, a date that is
 * today, and "You" in a shared workspace. A round pill is the other shape, and it means "tap to
 * change"; a row never wears one.
 */
@Composable
fun PropertyChip(chip: ChipData, modifier: Modifier = Modifier) {
    val s = chipStyleFor(chip)
    Row(
        modifier = modifier
            .background(s.bg, RoundedCornerShape(YantraRadius.tiny))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (chip.mark != null) {
            YantraIcon(chip.mark, size = YantraIcons.Small, tint = s.dot)
        } else {
            Box(Modifier.size(6.dp).background(s.dot, androidx.compose.foundation.shape.CircleShape))
        }
        Text(chip.label, fontSize = YantraType.caption, fontWeight = FontWeight.W600, color = s.text, maxLines = 1)
    }
}

/**
 * A task row's one line under its title, from [ie.shoonya.yantra.ui.format.rowMetaParts]: the
 * square chips first, then the words — the list (its dot in the list's colour, the name in the
 * secondary ink), any other date and other people in the dim ink, tags in their label's soft tint —
 * with faint " · " between them, at 13.5 W500.
 *
 * One line, never two. When it does not fit, trailing tags give way and a dim "+N" says how many;
 * past that the words ellipsise. A plain [androidx.compose.ui.layout.Layout]: each candidate text
 * (0..all tags dropped) is composed up front — a row has a handful of tags — and only the one that
 * fits is placed, so nothing recomposes as a list scrolls.
 */
@Composable
fun MetaLine(parts: List<ie.shoonya.yantra.ui.format.MetaPart>, modifier: Modifier = Modifier) {
    if (parts.isEmpty()) return
    val y = Yantra.colors
    val chips = parts.filter { it.kind == ie.shoonya.yantra.ui.format.MetaKind.CHIP }
    val words = parts.filter { it.kind == ie.shoonya.yantra.ui.format.MetaKind.TEXT }
    val tagCount = words.count { it.role == ie.shoonya.yantra.ui.format.MetaRole.TAG }
    val dotInk = words.firstOrNull { it.role == ie.shoonya.yantra.ui.format.MetaRole.LIST }
        ?.let { y.label(it.colour) ?: y.textDim }
    val variants = androidx.compose.runtime.remember(words, y) {
        (0..tagCount).map { dropped -> metaWords(words.dropLast(dropped), dropped, y) }
    }
    val inline = androidx.compose.runtime.remember(dotInk) {
        if (dotInk == null) emptyMap() else mapOf(
            META_DOT to androidx.compose.foundation.text.InlineTextContent(
                androidx.compose.ui.text.Placeholder(
                    width = 11.sp, height = 7.sp,
                    placeholderVerticalAlign = androidx.compose.ui.text.PlaceholderVerticalAlign.TextCenter,
                ),
            ) {
                Box(Modifier.size(7.dp).background(dotInk, androidx.compose.foundation.shape.CircleShape))
            },
        )
    }
    androidx.compose.ui.layout.Layout(
        content = {
            chips.forEach { PropertyChip(chipOf(it)) }
            variants.forEach { text ->
                Text(
                    text,
                    inlineContent = inline,
                    fontSize = YantraType.label,
                    fontWeight = FontWeight.W500,
                    color = y.textDim,
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val gap = 8.dp.roundToPx()
        val room = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val loose = androidx.compose.ui.unit.Constraints()
        val placedChips = measurables.take(chips.size).map { it.measure(loose) }
        val chipsWidth = placedChips.sumOf { it.width + gap }
        val texts = measurables.drop(chips.size)
        // Fitted by intrinsic width (no measuring), then only the chosen words are measured — to
        // the room left, so a line too long even without its tags ellipsises.
        val dropped = if (words.isEmpty()) 0 else ie.shoonya.yantra.ui.format.tagsToDrop(tagCount, room) { d ->
            chipsWidth + texts[d].maxIntrinsicWidth(Int.MAX_VALUE)
        }
        val text = if (words.isEmpty()) null else texts[dropped].measure(
            androidx.compose.ui.unit.Constraints(maxWidth = (room - chipsWidth).coerceAtLeast(0))
        )
        val shown = placedChips + listOfNotNull(text)
        val height = shown.maxOfOrNull { it.height } ?: 0
        val width = (placedChips.sumOf { it.width + gap } + (text?.width ?: 0)).coerceAtMost(room)
        layout(width.coerceAtLeast(constraints.minWidth), height) {
            var x = 0
            placedChips.forEach { p -> p.place(x, (height - p.height) / 2); x += p.width + gap }
            text?.place(x, (height - text.height) / 2)
        }
    }
}

private const val META_DOT = "metaDot"

/** The square chip for a part [ie.shoonya.yantra.ui.format.rowMetaParts] classed as needing you. */
private fun chipOf(part: ie.shoonya.yantra.ui.format.MetaPart): ChipData = ChipData(
    defId = "meta:${part.role}",
    label = part.text,
    color = null,
    mark = if (part.role == ie.shoonya.yantra.ui.format.MetaRole.PERSON) YantraMark.Person else YantraMark.Calendar,
    status = when (part.tone) {
        ie.shoonya.yantra.ui.format.MetaTone.LATE -> ChipStatus.Overdue
        ie.shoonya.yantra.ui.format.MetaTone.TODAY -> ChipStatus.Due
        ie.shoonya.yantra.ui.format.MetaTone.PLAIN -> ChipStatus.None
    },
)

/** The words of a meta line, with a dim "+N" when [dropped] tags gave way. */
private fun metaWords(
    words: List<ie.shoonya.yantra.ui.format.MetaPart>,
    dropped: Int,
    y: ie.shoonya.yantra.ui.theme.YantraColors,
): androidx.compose.ui.text.AnnotatedString = androidx.compose.ui.text.buildAnnotatedString {
    val faint = androidx.compose.ui.text.SpanStyle(color = y.textDim.copy(alpha = 0.55f))
    words.forEachIndexed { i, part ->
        if (i > 0) withStyle(faint) { append(" · ") }
        val ink = when (part.role) {
            ie.shoonya.yantra.ui.format.MetaRole.LIST -> {
                // WhereMark, inside a line: the workspace's dot and the name in its tint, only when
                // more than one workspace is open (the colour is null otherwise) — with one, a mark
                // that always means the same thing means nothing, so the name stands alone.
                // Compose refuses an empty alternate text (it is what a screen reader and a copy
                // see), and refused by crashing the whole page. The dot stands for the list.
                if (part.colour != null) {
                    appendInlineContent(META_DOT, "•")
                    y.labelText(y.label(part.colour) ?: y.textSecondary)
                } else y.textSecondary
            }
            // The chip text's soft tint — the label's hue lerped toward the page ink — never the
            // saturated hue itself.
            ie.shoonya.yantra.ui.format.MetaRole.TAG ->
                part.colour?.let { y.labelText(y.label(it)) } ?: y.textDim
            else -> y.textDim
        }
        withStyle(androidx.compose.ui.text.SpanStyle(color = ink)) { append(part.text) }
    }
    if (dropped > 0) {
        if (words.isNotEmpty()) append(" ")
        withStyle(androidx.compose.ui.text.SpanStyle(color = y.textDim)) { append("+$dropped") }
    }
}

/** Timer glyph + count, shown on task rows that have logged focus sessions. */
@Composable
fun FocusCount(count: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        YantraIcon(YantraMark.Focus, size = YantraIcons.Small, tint = Yantra.colors.accent, contentDescription = null)
        Text(
            "$count",
            fontSize = YantraType.caption,
            fontWeight = FontWeight.W600,
            color = Yantra.colors.textSecondary,
        )
    }
}

/** Small uppercase section label with wide tracking — read like an instrument bearing. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color = Yantra.colors.textMuted) {
    Text(
        text.uppercase(),
        modifier = modifier,
        fontFamily = YantraText,
        fontSize = YantraType.section,
        fontWeight = FontWeight.W700,
        letterSpacing = 1.4.sp,
        color = color,
    )
}


/**
 * A name to type, as a [YantraDialog]: one [YantraField], the way out, and the act. The keyboard's
 * Done key is the act too.
 */
@Composable
fun TextFieldDialog(
    title: String,
    confirmLabel: String,
    initial: String = "",
    placeholder: String = "",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val confirm = { if (text.isNotBlank()) onConfirm(text.trim()) }
    YantraDialog(
        onDismiss = onDismiss,
        title = title,
        confirmLabel = confirmLabel,
        onConfirm = confirm,
        confirmEnabled = text.isNotBlank(),
    ) {
        YantraField(value = text, onValue = { text = it }, placeholder = placeholder, onDone = confirm)
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String = "Delete",
    /** What backing out is called. "Cancel" is wrong wherever the choice is not destroy-or-abort. */
    dismissLabel: String = "Cancel",
    /**
     * Whether confirming destroys something. Then the act is its word on the raised surface, with
     * no colour — crimson is the world asking and lives on task rows only (§2.1), and the accent is
     * the person's effort, which a delete is not. False is the ordinary filled key.
     */
    destructive: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    YantraDialog(
        onDismiss = onDismiss,
        title = title,
        confirmLabel = confirmLabel,
        onConfirm = onConfirm,
        dismissLabel = dismissLabel,
        destructive = destructive,
    ) {
        Text(body, fontSize = YantraType.body, lineHeight = 20.sp, color = Yantra.colors.textSecondary)
    }
}

// Thin delegates to ui/format, kept only for the widget (widget/ListWidget.kt), which is another
// agent's file. Delete them when the widget calls Dates and Durations directly.

/** @see Dates.label */
fun dateLabel(epochMillis: Long): String = Dates.label(epochMillis)

/** @see Dates.labelWithTime */
fun dateTimeLabel(epochMillis: Long): String = Dates.labelWithTime(epochMillis)

/** @see Dates.countdown */
fun deadlineLabel(epochMillis: Long): String = Dates.countdown(Dates.dayOf(epochMillis))

/**
 * Asks for the notification permission, at the moment the answer starts to matter.
 *
 * On 33+ a declared `POST_NOTIFICATIONS` is granted by nobody until it is asked for, and this app
 * only ever asked when a *reminder* was confirmed. Everything else that speaks from outside the app
 * inherited that: a focus session on a phone whose owner had never set a reminder posted its
 * notification into a void, checked the permission, found it missing and returned — silently, and
 * correctly, and to no visible effect. The running session is the one thing the app does while you
 * are not looking at it, so it is the last thing that should depend on an unrelated feature having
 * been used first.
 *
 * Contextual, and deliberately not at launch: a permission dialog on first run is a question about
 * nothing, asked before the person has any reason to say yes.
 *
 * Denial is non-fatal everywhere it is used. The session still runs, the ledger still records it,
 * and the widget — which needs no permission — still shows the clock.
 */
@Composable
fun rememberNotificationPermissionRequest(): () -> Unit {
    val context = LocalContext.current
    // The answer matters even when it is yes-after-the-fact: a session started alongside this
    // dialog has already posted its notification into a permission it did not yet have, and
    // nothing else will post it again. See FocusSessionService.refresh.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) FocusSessionService.refresh(context)
    }
    return {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
