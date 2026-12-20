package ie.shoonya.yantra.ui.ink

import ie.shoonya.yantra.ui.components.YantraMenu
import ie.shoonya.yantra.ui.components.YantraMenuItem
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.swapThrough
import ie.shoonya.yantra.ui.theme.YantraSpace
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.data.ink.ShapeKind
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraMono
import ie.shoonya.yantra.ui.theme.YantraRadius
import ie.shoonya.yantra.ui.theme.YantraType

/**
 * The kit, docked along an edge of a tablet's screen.
 *
 * The floating kit was designed for a phone: one column in a corner, folded out of the way, with a
 * pen's width and ink behind a second tap because there is no room to show them. A tablet has the
 * room, so the dock shows everything at once — undo, the pens, the tools, and the settings of
 * whichever one is in hand. Picking a pen *is* opening it; changing a width is one tap, not two;
 * and nothing opens over the page, because the dock takes its own strip beside it instead.
 *
 * Horizontal along the top or bottom, vertical down either side — a capsule sized to its keys and
 * centred on that edge, never a band stretched across it. Where it sits, and whether it docks
 * at all, is in the menu at its end.
 */
@Composable
fun InkDock(
    edge: KitDock,
    slots: List<PenSlot>,
    active: Int,
    /** What the tool keys show as on — the held tool while the pen's button is down. */
    shownMode: InkMode,
    snap: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSlot: (Int) -> Unit,
    onLasso: () -> Unit,
    onShapes: () -> Unit,
    onEraser: () -> Unit,
    /** The settings of the tool in hand, laid out along the dock: a row, or a column for a rail. */
    controls: @Composable (vertical: Boolean) -> Unit,
    penButton: PenButton?,
    onPenButton: (PenButton) -> Unit,
    onEdge: (KitDock) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vertical = !edge.horizontal
    val menu: @Composable () -> Unit = {
        DockMenu(edge = edge, penButton = penButton, onEdge = onEdge, onPenButton = onPenButton)
    }
    val keys: @Composable () -> Unit = {
        UndoKey(YantraMark.Undo, "Undo", enabled = canUndo, onClick = onUndo)
        UndoKey(YantraMark.Redo, "Redo", enabled = canRedo, onClick = onRedo)
        DockGap(vertical)
        slots.forEachIndexed { i, slot ->
            DockSlot(slot, on = shownMode == InkMode.DRAW && i == active, vertical = vertical, onClick = { onSlot(i) })
        }
        DockGap(vertical)
        KitTool(mark = YantraMark.Lasso, label = "Lasso", on = shownMode == InkMode.LASSO, onClick = onLasso)
        KitTool(
            mark = YantraMark.Shapes,
            label = if (shownMode == InkMode.SHAPE) "Drawing shapes" else if (snap) "Shape snapping on" else "Shapes",
            on = snap || shownMode == InkMode.SHAPE,
            onClick = onShapes,
        )
        KitTool(mark = YantraMark.Eraser, label = "Eraser", on = shownMode == InkMode.ERASE, onClick = onEraser)
        DockGap(vertical)
    }

    // The strip is still the dock's own — the paper ends where it begins, so nothing under the
    // dock is ever hidden — but what stands in it is a capsule sized to what it holds, not a bar
    // ruled edge to edge. A 1dp-bordered band across a 1200dp screen was the heaviest line in the
    // app, and most of its length held nothing. Centred on its edge, because a dock that is a
    // single object reads as one; scrolling only when the window is too small to show it whole.
    if (!vertical) {
        Box(
            modifier
                .fillMaxWidth()
                .padding(horizontal = PAGE_MARGIN, vertical = YantraSpace.s),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier
                    .inkSurface(RailShape)
                    .padding(YantraSpace.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(YantraSpace.xs),
            ) {
                keys()
                // The settings of the one in hand, scrolling sideways only if a narrow window runs
                // out — the keys themselves never scroll away.
                Row(
                    Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) { controls(false) }
                menu()
            }
        }
    } else {
        // A rail, not a sidebar: one capsule no wider than its keys, centred down the edge, so the
        // page keeps nearly all of the width it had and the keys sit where the hand rests rather
        // than starting in the unreachable top corner.
        Box(
            modifier
                .fillMaxHeight()
                .padding(horizontal = YantraSpace.s, vertical = YantraSpace.l),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .inkSurface(RailShape)
                    .verticalScroll(rememberScrollState())
                    .padding(YantraSpace.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(YantraSpace.xs),
            ) {
                menu()
                keys()
                controls(true)
            }
        }
    }
}

/**
 * The settings of the tool in hand, as the dock shows them: a few widths to tap and the inks, in a
 * line along the dock. A slider needs length the dock does not have without growing a second row
 * or a sidebar, and a width is picked, not dialled — nobody draws at 7.3.
 */
@Composable
fun DockControls(
    panel: KitPanel?,
    slot: PenSlot?,
    recents: List<Long>,
    eraserSize: Float,
    snap: Boolean,
    drawingShapes: Boolean,
    shapeKind: ShapeKind,
    vertical: Boolean,
    onSlotChange: (PenSlot) -> Unit,
    onEraserSize: (Float) -> Unit,
    onShapeMode: (ShapeMode) -> Unit,
    onShapeKind: (ShapeKind) -> Unit,
    onCustomColor: () -> Unit,
) {
    val line: @Composable (@Composable () -> Unit) -> Unit = { content ->
        if (vertical) Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(YantraSpace.xs),
        ) { content() }
        else Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YantraSpace.xs),
        ) { content() }
    }
    // A change of tool swaps the dock's tail in place: the old settings fade before the new ones
    // arrive, so two tools' settings are never legible on top of each other.
    AnimatedContent(
        targetState = panel,
        transitionSpec = { swapThrough() },
        contentKey = { it?.let { p -> p::class } },
        label = "dockControls",
    ) { shown ->
        when (shown) {
            null -> Box(Modifier)
            is KitPanel.Slot -> if (slot != null) line {
                val widths = if (slot.family == ie.shoonya.yantra.data.ink.StrokeCodec.FAMILY_HIGHLIGHTER) HIGHLIGHT_WIDTHS else PEN_WIDTHS
                widths.forEach { w ->
                    WidthDot(w, dotSize = (4f + w * 0.8f).coerceAtMost(18f), on = nearest(widths, slot.width) == w) {
                        onSlotChange(slot.copy(width = w))
                    }
                }
                DockGap(vertical)
                InkSwatchGrid(
                    current = slot.color,
                    recents = recents,
                    onPick = { onSlotChange(slot.copy(color = it)) },
                    onCustom = onCustomColor,
                    column = vertical,
                )
            }
            KitPanel.Eraser -> line {
                ERASER_WIDTHS.forEach { w ->
                    WidthDot(w, dotSize = w * 0.4f, on = nearest(ERASER_WIDTHS, eraserSize) == w) { onEraserSize(w) }
                }
            }
            KitPanel.Shape -> line {
                DockWord("Off", on = !snap && !drawingShapes) { onShapeMode(ShapeMode.OFF) }
                DockWord("Auto", on = snap) { onShapeMode(ShapeMode.RECOGNISE) }
                DockWord("Draw", on = drawingShapes) { onShapeMode(ShapeMode.DRAW) }
                if (drawingShapes) {
                    DockGap(vertical)
                    SHAPE_NAMES.forEach { (kind, label) -> DockWord(label, on = shapeKind == kind) { onShapeKind(kind) } }
                }
            }
        }
    }
}

private val PEN_WIDTHS = listOf(1.5f, 2.6f, 5f, 9f)
private val HIGHLIGHT_WIDTHS = listOf(5f, 9f, 14f, 20f)
private val ERASER_WIDTHS = listOf(14f, 22f, 36f, 56f)

private fun nearest(options: List<Float>, value: Float): Float = options.minBy { kotlin.math.abs(it - value) }

/** A width as the dot it makes, in a round key lit by the accent's wash when it is the one in use. */
@Composable
private fun WidthDot(width: Float, dotSize: Float, on: Boolean, onClick: () -> Unit) {
    val y = Yantra.colors
    Box(
        Modifier
            .size(INK_KEY)
            .clip(KeyShape)
            .background(inkKeyGround(on))
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = "Width ${"%.1f".format(width)}"
                selected = on
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(dotSize.coerceIn(3f, 22f).dp).clip(CircleShape).background(if (on) y.accent else y.textSecondary))
    }
}

/**
 * A short word to tap — Off, Auto, Draw, Line — for the settings that are choices, not sizes.
 * The press is a full key's height; the word and its wash are smaller, as [ie.shoonya.yantra.ui.components.WordKey]
 * does it, so a column of them on the rail does not read as a stack of buttons.
 */
@Composable
private fun DockWord(label: String, on: Boolean, onClick: () -> Unit) {
    val y = Yantra.colors
    Box(
        Modifier
            .heightIn(min = INK_KEY)
            .widthIn(min = INK_KEY)
            .clip(KeyShape)
            .clickable(onClick = onClick)
            .semantics { selected = on },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = YantraType.section,
            fontWeight = if (on) FontWeight.W700 else FontWeight.W600,
            color = if (on) y.accentText else y.textMuted,
            maxLines = 1,
            modifier = Modifier
                .background(inkKeyGround(on), KeyShape)
                .padding(horizontal = YantraSpace.s, vertical = 7.dp),
        )
    }
}

/**
 * A pen in the dock: [SlotKey], a capsule along the dock's own axis — taller on a rail, wider on a
 * bar, so the dock keeps one thickness whichever edge it is on.
 */
@Composable
private fun DockSlot(slot: PenSlot, on: Boolean, vertical: Boolean, onClick: () -> Unit) =
    SlotKey(
        slot, on,
        width = if (vertical) INK_KEY else 60.dp, height = if (vertical) 60.dp else INK_KEY,
        strokeSize = androidx.compose.ui.unit.DpSize(28.dp, 12.dp), labelGap = 3.dp,
        onClick = onClick,
    )

/** Between two groups on the dock: space, where a hairline used to be. */
@Composable
private fun DockGap(vertical: Boolean) {
    Spacer(if (vertical) Modifier.height(YantraSpace.s) else Modifier.width(YantraSpace.s))
}

/** Where the kit sits, and what the pen's button holds — the dock's own settings, at its end. */
@Composable
private fun DockMenu(
    edge: KitDock,
    penButton: PenButton?,
    onEdge: (KitDock) -> Unit,
    onPenButton: (PenButton) -> Unit,
) {
    val y = Yantra.colors
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .size(INK_KEY)
                .clip(KeyShape)
                .clickable { open = true },
            contentAlignment = Alignment.Center,
        ) {
            YantraIcon(YantraMark.More, contentDescription = "Where the kit sits", tint = y.textMuted)
        }
        YantraMenu(expanded = open, onDismiss = { open = false }) {
            KitDock.entries.forEach { option ->
                YantraMenuItem(
                    text = option.label,
                    selected = option == edge,
                    onClick = { open = false; onEdge(option) },
                )
            }
            if (penButton != null) {
                PenButton.entries.forEach { option ->
                    YantraMenuItem(
                        text = "Pen button, held: ${option.label}",
                        selected = option == penButton,
                        onClick = { open = false; onPenButton(option) },
                    )
                }
            }
        }
    }
}
