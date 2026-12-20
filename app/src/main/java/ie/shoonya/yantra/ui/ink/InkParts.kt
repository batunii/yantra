package ie.shoonya.yantra.ui.ink

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ie.shoonya.yantra.ui.components.ARRIVE_MS
import ie.shoonya.yantra.ui.components.Swatch
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraRadius
import ie.shoonya.yantra.ui.theme.YantraSpace

/*
 * The parts the ink editor's chrome is built from — the floating kit, the undo pair, the tablet
 * dock, the lasso bar and the zoom readout all use these, so they agree with each other and with
 * the rest of the app (DESIGN.md §2.4, "Ink editor").
 *
 * They live here rather than in ui/components because nothing outside the sketch needs them: a
 * key you hold a pen in and a surface that floats over paper are this screen's own problem.
 */

/** Every round key on the ink screen: the press target, never smaller than a thumb. */
internal val INK_KEY = 48.dp

/**
 * A surface that floats over the paper: the sheet's fill, a soft shadow, no outline.
 *
 * Every piece of chrome on this screen used to carry a 1dp tile border, which on a page of ink is
 * one more line among the strokes — the one thing a drawing surface cannot afford. The shadow is
 * what lifts it off the paper instead; on a dark page, where a shadow barely reads, the fill is a
 * step lighter than the paper, which is the same edge the rest of the app's surfaces rely on.
 */
internal fun Modifier.inkFloat(shape: Shape): Modifier =
    this.shadow(6.dp, shape, clip = false)
        .clip(shape)

/** [inkFloat] with its fill — split so a caller can read the colour from the theme. */
@Composable
internal fun Modifier.inkSurface(shape: Shape): Modifier =
    this.inkFloat(shape).background(Yantra.colors.cardBg, shape)

/**
 * A key on the kit or the dock: a mark in a circle (or a capsule, for a pen that shows its stroke),
 * told apart when it is *on* by the accent's wash and nothing else.
 *
 * The keys were rounded squares with a 1.5dp accent outline round the chosen one — a box in a box,
 * on the one screen where every extra line competes with the drawing. Now they are keys like every
 * other key in the app (the shape law: what you press is round), and the chosen one is lit the way
 * a chosen [ie.shoonya.yantra.ui.components.SelectChip] is. The wash fades rather than snapping, so
 * switching pens reads as one thing handing over to another.
 */
@Composable
internal fun inkKeyGround(on: Boolean): Color {
    val y = Yantra.colors
    val ground by animateColorAsState(
        if (on) y.accentFill else Color.Transparent,
        tween(ARRIVE_MS),
        label = "inkKey",
    )
    return ground
}

/**
 * A width, as a track you drag along.
 *
 * Material's slider was the last Material control on the screen, in Material's proportions — a
 * thick track, a halo on press. This is the app's own: the raised surface for the track, the
 * accent for the part that is set (it is *your* setting, the effort layer), and the same 20dp disc
 * a [ie.shoonya.yantra.ui.components.YantraSwitch] travels with. The whole 48dp height takes the
 * touch, so it is a thumb's target even though the line is thin. Tapping sets; dragging sets
 * continuously — the value is exactly what the Material slider gave, so no width changes.
 */
@Composable
internal fun InkWidthTrack(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Width",
) {
    val y = Yantra.colors
    val change by rememberUpdatedState(onChange)
    val span = range.endInclusive - range.start
    val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
    val disc = 20.dp
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(INK_KEY)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                setProgress { target ->
                    change(target.coerceIn(range.start, range.endInclusive)); true
                }
            }
            .pointerInput(range) {
                fun at(x: Float) = range.start + (x / size.width).coerceIn(0f, 1f) * span
                detectTapGestures { change(at(it.x)) }
            }
            .pointerInput(range) {
                fun at(x: Float) = range.start + (x / size.width).coerceIn(0f, 1f) * span
                detectHorizontalDragGestures { c, _ -> change(at(c.position.x)) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val travel = maxWidth - disc
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            val mid = size.height / 2f
            val inset = disc.toPx() / 2f
            val end = inset + (size.width - 2 * inset) * fraction
            drawLine(y.tileWarm, Offset(inset, mid), Offset(size.width - inset, mid), size.height, StrokeCap.Round)
            drawLine(y.accent, Offset(inset, mid), Offset(end, mid), size.height, StrokeCap.Round)
        }
        Box(
            Modifier
                .offset(x = travel * fraction)
                .size(disc)
                .background(y.accent, CircleShape),
        )
    }
}

/** A width, shown as the line it draws rather than as a number nobody can picture. */
@Composable
internal fun WidthSample(value: Float, modifier: Modifier = Modifier) {
    val y = Yantra.colors
    Canvas(modifier.fillMaxWidth().height(18.dp)) {
        drawLine(
            color = y.textSecondary,
            start = Offset(size.height / 2f, size.height / 2f),
            end = Offset(size.width - size.height / 2f, size.height / 2f),
            strokeWidth = value.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

/**
 * The inks, as the app's [Swatch]es, and a key for a colour of your own.
 *
 * They were 28dp discs with a 2dp ring round the chosen one — under a thumb's width, and the ring
 * was an outline in a design that has none. A swatch here is the same control the label and list
 * colours use: the chosen one grows to fill its target and carries a tick. The paper's own ink is
 * shown as it looks on *this* paper, and the two halves of it count as one ink ([sameInk]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InkSwatchGrid(
    current: Long,
    recents: List<Long>,
    onPick: (Long) -> Unit,
    onCustom: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = SWATCH,
    /** One column, for a rail; otherwise rows that wrap. */
    column: Boolean = false,
) {
    val y = Yantra.colors
    val options = (inkPresets(y.accent, y.isDark) + recents).distinct().take(9)
    val content: @Composable () -> Unit = {
        options.forEach { c ->
            Swatch(
                color = Color(InkTheme.displayColor(c.toInt(), y.isDark)),
                selected = sameInk(c, current),
                onClick = { onPick(c) },
                contentDescription = "Ink colour",
                size = size,
            )
        }
        CustomInkKey(onCustom, size)
    }
    if (column) {
        androidx.compose.foundation.layout.Column(
            modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(YantraSpace.xs),
        ) { content() }
    } else {
        FlowRow(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(YantraSpace.xs),
            verticalArrangement = Arrangement.spacedBy(YantraSpace.xs),
        ) { content() }
    }
}

/** The key for a colour that is not on the row: the raised surface with a plus, no ring. */
@Composable
private fun CustomInkKey(onClick: () -> Unit, size: Dp) {
    val y = Yantra.colors
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(size - 8.dp)
                .clip(CircleShape)
                .background(y.tileWarm)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            YantraIcon(YantraMark.Add, size = YantraIcons.Small, tint = y.textMuted, contentDescription = "Custom colour")
        }
    }
}

/** The swatch target in the kit's panel and the dock: the app's swatch size. */
internal val SWATCH = 40.dp

/** The key shape: round, whatever the key's proportions (DESIGN shape law). */
internal val KeyShape = RoundedCornerShape(YantraRadius.key)

/** A kit or dock: a capsule exactly one key thick, so its ends are the keys' own curve. */
internal val RailShape = RoundedCornerShape(YantraRadius.pill)

/** A panel that holds settings: the surface corner. */
internal val PanelShape = RoundedCornerShape(YantraRadius.surface)

/** Reads a [Dp] as pixels in a composable — a helper the bar placement needs once. */
@Composable
internal fun Dp.px(): Float = with(LocalDensity.current) { this@px.toPx() }

/**
 * A pen slot as a key: the stroke it makes over its name, in a capsule lit by the accent's wash
 * when it is the pen in hand. The one copy shared by the pen kit and the dock (R12); the host gives
 * the capsule's size (the dock follows its own axis) and the stroke's.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun SlotKey(
    slot: PenSlot,
    on: Boolean,
    width: Dp,
    height: Dp,
    strokeSize: androidx.compose.ui.unit.DpSize,
    labelGap: Dp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val y = Yantra.colors
    androidx.compose.foundation.layout.Column(
        Modifier
            .size(width = width, height = height)
            .clip(KeyShape)
            .background(inkKeyGround(on))
            .then(
                if (onLongClick != null) Modifier.combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = "Change what ${slot.label} holds",
                ) else Modifier.clickable(onClick = onClick)
            )
            .semantics { selected = on },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SlotStroke(slot, Modifier.size(strokeSize))
        androidx.compose.material3.Text(
            slot.label,
            style = ie.shoonya.yantra.ui.theme.YantraTextStyles.instrument,
            color = if (on) y.accentText else y.textMuted,
            modifier = Modifier.padding(top = labelGap),
        )
    }
}
