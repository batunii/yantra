package ie.shoonya.yantra.ui.ink

import androidx.compose.foundation.Canvas
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.selected
import ie.shoonya.yantra.ui.components.ARRIVE_MS
import ie.shoonya.yantra.ui.components.LEAVE_MS
import ie.shoonya.yantra.ui.components.SizeSpring
import ie.shoonya.yantra.ui.components.appearIn
import ie.shoonya.yantra.ui.components.appearOut
import ie.shoonya.yantra.ui.theme.YantraSpace
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.data.ink.StrokeCodec
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraMono
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

/**
 * The three pens the kit holds.
 *
 * Nobody browses a tool library mid-sentence. People keep two or three pens they trust and switch
 * between them without looking, which is what a physical kit is — so this is a kit and not a
 * palette: three slots, always in the same place, each drawn as the mark it makes.
 *
 * **A slot is the only place a width and a colour live.** There is no separate size control and no
 * separate swatch row, because every one of those is a decision taken away from the page and made
 * in a panel instead. Change what a slot holds by holding it.
 */
data class PenSlot(
    val label: String,
    val family: String,
    val color: Long,
    val width: Float,
)

/** What a touch on the canvas currently does. */
enum class InkMode {
    /** The pen in hand. Freehand, and snapped to a shape on lift if recognition is on. */
    DRAW,
    ERASE,
    LASSO,

    /** Dragging out a shape directly — a line, a box, an oval, an arrow. */
    SHAPE,
}

/**
 * Which set of controls the kit has opened, if any.
 *
 * One panel at a time, and it belongs to the thing you tapped. Every tool that has a setting keeps
 * it here rather than in a tray of its own: the eraser's width sits behind the eraser, the shape
 * kinds behind the shape key, and nothing has to be found somewhere it is not.
 */
sealed interface KitPanel {
    /** A pen's own width and ink. */
    data class Slot(val index: Int) : KitPanel
    data object Eraser : KitPanel

    /** The two things the shape key can be doing, and which shape when it is drawing them. */
    data object Shape : KitPanel
}

/**
 * The kit's defaults: a pen and a translucent marker.
 *
 * Two, not three. The handoff's kit held FINE and BOLD as separate slots, which is right for a kit
 * whose slots have fixed widths — but a slot here owns its width and you can change it in two taps,
 * so a second pen that differs only by being thicker is a slot spent on a setting. What the marker
 * offers that a wide pen does not is translucent ink that layers, and that is worth a slot.
 */
/**
 * The starting kit. Widths are in **document units** — about 0.21mm each on an A4-proportioned page.
 *
 * They used to be raw pixels handed straight to `Brush.size`, which made the pen a different
 * physical thickness on every screen: 2.6px is 0.87dp at 3x density and 1.3dp at 2x. The numbers
 * barely changed in becoming du — a 1080px phone was already close to 1000 du wide — but they now
 * mean a thickness rather than a count of somebody's pixels. 2.6 du is roughly a 0.55mm nib.
 */
fun defaultSlots(inkColor: Long): List<PenSlot> = listOf(
    PenSlot("PEN", StrokeCodec.FAMILY_PRESSURE_PEN, inkColor, 2.6f),
    // The handoff draws this one in teal. Teal is not one of the app's five drawing colours, and
    // adding a sixth to match a swatch would contradict the rule that the ink palette is closed —
    // so it opens on the amber that was already the highlighter's default, and the slot can be held
    // and changed to anything the palette offers.
    PenSlot("MARK", StrokeCodec.FAMILY_HIGHLIGHTER, 0xFFE0A83EL, 9f),
)

/**
 * The kit itself: the pens, then the tools that are not pens.
 *
 * Fixed to one corner and never moved. [dimmed] fades it while the pen is down so the page can be
 * seen through it, but it stays exactly where it was — the whole point of a kit is that your hand
 * knows where it is without looking, and a control that moves out of the way has to be found again
 * on the way back.
 *
 * [horizontal] lays the kit along the bottom edge instead of up the side. That is for a short page —
 * a phone on its side, where the column (about 370dp unfolded) is taller than the paper it stands on
 * and its top keys were simply cut off. The keys, their order and what they do are the same either
 * way; only the axis changes, and it changes with the page's height, not with a setting.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PenKit(
    slots: List<PenSlot>,
    active: Int,
    mode: InkMode,
    snap: Boolean,
    dimmed: Boolean,
    folded: Boolean,
    onFold: () -> Unit,
    onSlot: (Int) -> Unit,
    onMode: (InkMode) -> Unit,
    onSnap: () -> Unit,
    panel: KitPanel?,
    onPanel: (KitPanel?) -> Unit,
    leftHanded: Boolean,
    controls: @Composable (KitPanel) -> Unit,
    modifier: Modifier = Modifier,
    horizontal: Boolean = false,
) {
    // The panel opens *beside* the kit, on the side away from the hand, so it never covers the
    // slots you are switching between while it is open. It comes and goes as an overlay: a fade,
    // with nothing else on the screen moving to make room for it.
    // The last panel opened, kept while it fades out. A plain holder, not state: it is written here
    // in composition, and a state written where it is read would ask for a second pass.
    val shownPanel = remember { arrayOfNulls<KitPanel>(1) }
    if (panel != null) shownPanel[0] = panel
    val side: @Composable () -> Unit = {
        AnimatedVisibility(visible = panel != null, enter = appearIn, exit = appearOut) {
            shownPanel[0]?.let { controls(it) }
        }
    }
    Row(
        modifier,
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(YantraSpace.m),
    ) {
        if (!leftHanded) side()
        KitRail(
            slots = slots, active = active, mode = mode, snap = snap, dimmed = dimmed,
            folded = folded, onFold = onFold, onSlot = onSlot, onMode = onMode, onSnap = onSnap,
            panel = panel, onPanel = onPanel, horizontal = horizontal, leftHanded = leftHanded,
        )
        if (leftHanded) side()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KitRail(
    slots: List<PenSlot>,
    active: Int,
    mode: InkMode,
    snap: Boolean,
    dimmed: Boolean,
    folded: Boolean,
    onFold: () -> Unit,
    onSlot: (Int) -> Unit,
    onMode: (InkMode) -> Unit,
    onSnap: () -> Unit,
    panel: KitPanel?,
    onPanel: (KitPanel?) -> Unit,
    horizontal: Boolean,
    leftHanded: Boolean,
) {
    // Faded, not snapped: the kit dimming the instant the pen touches was a flash at the corner of
    // the eye on every stroke.
    val fade by animateFloatAsState(if (dimmed) 0.55f else 1f, tween(ARRIVE_MS), label = "kitDim")
    // What folding takes away travels on the same spring a section opening does, so the kit
    // shortens towards its corner rather than jumping to a new size.
    val grow = if (horizontal) expandHorizontally(SizeSpring) + fadeIn(tween(ARRIVE_MS))
        else expandVertically(SizeSpring) + fadeIn(tween(ARRIVE_MS))
    val shrink = if (horizontal) fadeOut(tween(LEAVE_MS)) + shrinkHorizontally(SizeSpring)
        else fadeOut(tween(LEAVE_MS)) + shrinkVertically(SizeSpring)

    val keys: @Composable () -> Unit = {
        // Folds the kit down to the pen it is holding.
        //
        // Three slots and three tools is a tall column, and on a phone it runs a third of the way
        // up the right edge of the page you are drawing on. Folded, the kit is the one slot that
        // is currently in your hand — still in the same corner, still one tap from everything, and
        // no longer standing on the drawing.
        //
        // A full key now, not a 26dp sliver above the slots: it is pressed as often as anything
        // else on the kit, and was the one target on the screen under a thumb's width.
        Box(
            Modifier
                .size(INK_KEY)
                .clip(KeyShape)
                .clickable(onClick = onFold),
            contentAlignment = Alignment.Center,
        ) {
            val y = Yantra.colors
            YantraIcon(
                // The chevron points the way the kit will go: up the side, or — lying along the
                // bottom — towards the middle of the screen, which is the start edge for a kit in the
                // right-hand corner and the end edge for one in the left.
                when {
                    horizontal && (folded != leftHanded) -> YantraMark.Back
                    horizontal -> YantraMark.Forward
                    folded -> YantraMark.Up
                    else -> YantraMark.Down
                },
                contentDescription = if (folded) "Show the whole kit" else "Fold the kit",
                tint = y.textDim,
                size = YantraIcons.Medium,
            )
        }

        // Folded, only the pen in hand is drawn. It is still a slot and still switches on a tap —
        // the kit has not become a different control, it has become a shorter one.
        slots.forEachIndexed { i, slot ->
            AnimatedVisibility(visible = !folded || i == active, enter = grow, exit = shrink) {
                val on = mode == InkMode.DRAW && i == active
                KitSlot(
                    slot = slot,
                    on = on,
                    onClick = {
                        // First tap picks the pen up. Tapping the one already in your hand opens
                        // what it holds — which is where anyone reaches for it, and is what every
                        // drawing app with a kit does. Holding still works for people who learned
                        // it that way.
                        if (on) onPanel(if (panel == KitPanel.Slot(i)) null else KitPanel.Slot(i))
                        else { onSlot(i); onPanel(null) }
                    },
                    onLongClick = { onPanel(KitPanel.Slot(i)) },
                )
            }
        }

        AnimatedVisibility(visible = !folded, enter = grow, exit = shrink) {
            // Pens and tools are two groups, said by the space between them. There was a hairline
            // here; a rule inside a rail is a line on the page the rail stands on.
            val tools: @Composable () -> Unit = {
                KitTool(
                    mark = YantraMark.Lasso,
                    label = "Lasso",
                    on = mode == InkMode.LASSO,
                    // The lasso has nothing to set: it is a gesture, and what it catches is the setting.
                    onClick = {
                        onPanel(null)
                        onMode(if (mode == InkMode.LASSO) InkMode.DRAW else InkMode.LASSO)
                    },
                )
                KitTool(
                    mark = YantraMark.Shapes,
                    label = when {
                        mode == InkMode.SHAPE -> "Drawing shapes"
                        snap -> "Shape snapping on"
                        else -> "Shapes"
                    },
                    on = snap || mode == InkMode.SHAPE,
                    // The key has two jobs and the panel is where you say which: recognise what you
                    // drew, or draw the shape directly. Same two taps as a pen — the first turns it
                    // on, the second opens what it is doing — and the panel carries the off switch,
                    // which is the thing a bare toggle lost when it briefly grew a panel with no way
                    // back.
                    onClick = {
                        if (snap || mode == InkMode.SHAPE) {
                            onPanel(if (panel == KitPanel.Shape) null else KitPanel.Shape)
                        } else {
                            onSnap()
                            onPanel(null)
                        }
                    },
                )
                // Not in the handoff's kit, which makes erasing a pen-barrel gesture. Kept because
                // that gesture needs a stylus with a button, and this app runs on phones held in one
                // hand with no pen anywhere near them — removing it would take erasing away from
                // most of the people who have it now.
                KitTool(
                    mark = YantraMark.Eraser,
                    label = "Eraser",
                    on = mode == InkMode.ERASE,
                    onClick = {
                        if (mode == InkMode.ERASE) onPanel(if (panel == KitPanel.Eraser) null else KitPanel.Eraser)
                        else { onMode(InkMode.ERASE); onPanel(null) }
                    },
                )
            }
            if (horizontal) Row(
                Modifier.padding(start = YantraSpace.s),
                horizontalArrangement = Arrangement.spacedBy(YantraSpace.xs),
            ) { tools() }
            else Column(
                Modifier.padding(top = YantraSpace.s),
                verticalArrangement = Arrangement.spacedBy(YantraSpace.xs),
            ) { tools() }
        }
    }

    val rail = Modifier
        .graphicsLayer { alpha = fade }
        .inkSurface(RailShape)
        .padding(YantraSpace.xs)
    if (horizontal) Row(
        rail,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(YantraSpace.xs),
    ) { keys() }
    else Column(
        rail,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(YantraSpace.xs),
    ) { keys() }
}

/** A pen in the kit: [SlotKey] in a 48×60 capsule. */
@Composable
private fun KitSlot(slot: PenSlot, on: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) =
    SlotKey(
        slot, on, width = INK_KEY, height = 60.dp,
        strokeSize = androidx.compose.ui.unit.DpSize(30.dp, 16.dp), labelGap = YantraSpace.xs,
        onClick = onClick, onLongClick = onLongClick,
    )

/** A slot drawn as the stroke it makes — the label is a name, the drawing is the answer. */
@Composable
internal fun SlotStroke(slot: PenSlot, modifier: Modifier) {
    val color = Color(slot.color.toInt())
    val translucent = slot.family == StrokeCodec.FAMILY_HIGHLIGHTER
    Canvas(modifier) {
        val path = Path().apply {
            moveTo(0f, size.height * 0.72f)
            cubicTo(
                size.width * 0.30f, size.height * 0.05f,
                size.width * 0.62f, size.height * 0.98f,
                size.width, size.height * 0.24f,
            )
        }
        drawPath(
            path,
            color = color,
            alpha = if (translucent) 0.4f else 1f,
            // The width is the slot's own, in the same units the brush uses, so the swatch is a
            // sample of the stroke rather than a picture of one.
            style = Stroke(width = slot.width.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

/** A tool on the kit or the dock: its mark in a round key, lit by the accent's wash when on. */
@Composable
internal fun KitTool(
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    mark: YantraMark? = null,
    glyph: (@Composable (Color) -> Unit)? = null,
) {
    val y = Yantra.colors
    Box(
        Modifier
            .size(INK_KEY)
            .clip(KeyShape)
            .background(inkKeyGround(on))
            .clickable(onClick = onClick)
            // A drawn glyph carries no description of its own, unlike an Icon — so the key says
            // what it is here, once, however it happens to be painted. Without this the two tools
            // the app draws itself were unreachable by anything that reads the screen.
            .semantics { contentDescription = label; selected = on },
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (on) y.accent else y.textMuted
        if (glyph != null) glyph(tint)
        else YantraIcon(mark!!, size = YantraIcons.Large, tint = tint)
    }
}

/**
 * Undo and redo, and the one rule about them: **they never fade.**
 *
 * Everything else on this screen dims while the pen is down so the page shows through. These two do
 * not, because they are the controls reached for *mid-stroke* — the moment you want undo is the
 * moment you have just drawn something wrong, which is exactly when the rest of the chrome is at
 * its faintest. They also sit on the opposite edge from the kit, out from under the writing hand.
 *
 * One capsule holding two round keys, like the kit, rather than two separate rounded squares with
 * outlines: they are a pair, and one surface says so.
 */
@Composable
fun UndoPair(
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .inkSurface(RailShape)
            .padding(YantraSpace.xs),
        horizontalArrangement = Arrangement.spacedBy(YantraSpace.xs),
    ) {
        UndoKey(YantraMark.Undo, "Undo", canUndo, onUndo)
        UndoKey(YantraMark.Redo, "Redo", canRedo, onRedo)
    }
}

/** Undo or redo: a round key whose mark goes faint, never away, when there is nothing to do. */
@Composable
internal fun UndoKey(mark: YantraMark, label: String, enabled: Boolean, onClick: () -> Unit) {
    val y = Yantra.colors
    val tint by animateColorAsState(
        if (enabled) y.textSecondary else y.textDim.copy(alpha = ie.shoonya.yantra.ui.theme.DISABLED_ALPHA),
        tween(ARRIVE_MS),
        label = "undoInk",
    )
    Box(
        Modifier
            .size(INK_KEY)
            .clip(KeyShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        YantraIcon(mark, contentDescription = label, tint = tint, size = YantraIcons.Large)
    }
}

/** The three states the shape key can be in. */
enum class ShapeMode { OFF, RECOGNISE, DRAW }
