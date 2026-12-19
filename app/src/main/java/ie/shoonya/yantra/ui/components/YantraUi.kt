package ie.shoonya.yantra.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraMotion
import androidx.compose.ui.text.font.FontWeight
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius

/**
 * Yantra's signature action affordance: a translucent accent fill + 1px accent border + accent
 * label/glyph. No shadow, no solid fill — used for FAB, add-bar "+ Task", focus controls,
 * "New list", quick-add send.
 */
@Composable
fun AccentPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** The mark — ICONS.md §1. See the note on YantraButton. */
    mark: YantraMark? = null,
    shape: RoundedCornerShape = RoundedCornerShape(YantraRadius.key),
    horizontalPadding: Dp = 16.dp,
    verticalPadding: Dp = 9.dp,
) {
    val y = Yantra.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = YantraMotion.fastSpatial(),
        label = "pillPress",
    )
    Row(
        modifier = modifier
            .scale(pressScale)
            .background(y.accentFill, shape)
            .border(1.dp, y.accentBorder, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (mark != null) {
            YantraIcon(mark, size = YantraIcons.Small, tint = y.accent)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = y.accentText, fontSize = YantraType.label, fontWeight = FontWeight.W700)
    }
}

/** Secondary, quiet chip — the raised surface, no outline. Add-bar Text/Heading/Ink/Image. */
@Composable
fun NeutralChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** The mark — ICONS.md §1. See the note on YantraButton. */
    mark: YantraMark? = null,
) {
    val y = Yantra.colors
    val shape = RoundedCornerShape(YantraRadius.key)
    Row(
        modifier = modifier
            .background(y.tileWarm, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mark != null) {
            YantraIcon(mark, size = YantraIcons.Small, tint = y.textSecondary)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = y.textSecondary, fontSize = YantraType.label, fontWeight = FontWeight.W600)
    }
}

/**
 * The spine — a rule down a surface's leading edge.
 *
 * **The app's way of saying "this one".** It began as three separate hand-rolled Boxes that had all
 * independently arrived at 3dp and all called themselves a spine in their own comments: the block
 * on the timeline, the event line on a page, and then the now player. Three of the same idea is a
 * design element; it just had no name and so could not be kept consistent.
 *
 * It is what the app uses instead of filling a surface with colour. CALENDAR_PLAN.md §16 made that
 * call for a coloured block — *replace the spine, tint the wash, do not flood the fill* — because a
 * flooded surface forces every word on it to a reversed colour and becomes louder than the thing it
 * is reporting. The now player used to flood, and proved the rule by being the loudest object on
 * Home.
 *
 * **It means the workspace.** One mark, one meaning, on every surface that draws one: the player,
 * a widget row, a block on the day, an event line on a page. It is the only fact in the app with
 * nowhere else to go — a widget row is two lines of text with no room for a word, and a block on an
 * hour has less — while a list has a word on every surface it appears on and can wear its colour
 * there instead.
 *
 * It used to carry whichever colour the surface had nearest to hand: the list here, the block's own
 * colour there. That is what made it unreadable rather than quiet — the same green meant "the work
 * repo" on the widget and "the Groceries list" on the player, and with five swatches seeding both
 * there was no way to tell which question a stripe was answering. Two questions cannot share one
 * 3dp rule. The other one got the fill, or a word.
 *
 * **With only one workspace open it is not drawn at all**, on any surface that has nothing else to
 * say with it — the rule the app applies to every hue it derives, followed one step further. Frame
 * ink was the first answer and the wrong one: neutral is #B4B2A9 on a dark ground, so a rule with
 * nothing to say came out as the brightest thing on the player. Neutral is not quiet; it is a
 * different loud. The exceptions are the surfaces where the edge has a second job, and the two
 * things that are not in a repository of yours:
 *
 *  - **the accent** — this is live: a session running, a block you are on, with no repo to name
 *  - **somebody else's calendar's colour** — on a device event, which is that calendar's identity
 *
 * And the law the whole scheme rests on: **a colour is never more than a glance from its name.**
 * Home prints the workspace's name in its colour under every list, so the stripe is learned once
 * and read everywhere after.
 *
 * It never means structure. A surface that is merely selected, or merely focused, gets a wash or a
 * border; the spine is reserved for a thing having a state or an identity.
 */
fun Modifier.spine(
    colour: Color,
    /** How far in from the top and bottom, for a spine on a row rather than on a block. */
    inset: Dp = 0.dp,
): Modifier = drawBehind {
    val top = inset.toPx()
    val height = (size.height - top * 2).coerceAtLeast(0f)
    val width = SPINE_WIDTH.toPx()
    drawRoundRect(
        color = colour,
        topLeft = Offset(0f, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(width / 2f),
    )
}

/** Three points. Wide enough to read as a rule, narrow enough not to read as a panel. */
val SPINE_WIDTH = 3.dp

/**
 * The Yantra app mark: the bhupura with the bindu at its centre — the same path the launcher icon,
 * the task glyph and the focus glyph draw, so the identity is one shape everywhere it appears
 * rather than four drawings of an idea.
 *
 * The frame takes [tint] (structure) and the bindu takes [checkTint] (coral, the user's own effort).
 * It replaces a compass-rose with a tick at its centre: that mark belonged to the palette this app
 * no longer has, and the tick is precisely the gesture the bindu was introduced to retire.
 */
@Composable
fun AppMark(
    modifier: Modifier = Modifier,
    tint: Color = Yantra.colors.checkOutline,
    checkTint: Color = Yantra.colors.accent,
) {
    Canvas(modifier) {
        val s = size.minDimension
        drawPartialPath(bhupuraPath(s), 1f, tint, s * 1.6f / 28f)
        drawCircle(color = checkTint, radius = s * 3.6f / 28f, center = center)
    }
}

/**
 * The app icon, drawn: the tile, the soft gate, the circle and the bindu.
 *
 * This is the launcher icon's own geometry — `design_handoff_app_icon/icons`, a 72-unit tile — and
 * not the task glyph's. The two are deliberately different drawings of one idea: the glyph is a
 * hairline you tick, with the bhupura's squared gates; the icon is a mark you find on a home
 * screen, with soft walls and a filled centre. Settings draws this so that choosing an icon shows
 * the icon, rather than a description of it.
 *
 * Day is a colour tile with a white circle; Night is the black tile with the circle in the colour's
 * bright form. The bindu is always the tile showing through.
 */
@Composable
fun AppIconMark(
    accent: ie.shoonya.yantra.ui.theme.AccentColor,
    style: ie.shoonya.yantra.ui.theme.IconStyle,
    modifier: Modifier = Modifier,
) {
    val day = style == ie.shoonya.yantra.ui.theme.IconStyle.DAY
    val tile = if (day) accent.tile else ie.shoonya.yantra.ui.theme.NightTile
    val circle = if (day) Color.White else accent.glow
    val gate = remember { androidx.compose.ui.graphics.vector.PathParser().parsePathString(APP_ICON_GATE).toPath() }
    Canvas(modifier.clip(RoundedCornerShape(percent = APP_ICON_CORNER))) {
        val u = size.minDimension / 72f
        drawRect(tile)
        scale(u, u, pivot = Offset.Zero) {
            drawPath(gate, Color.White, style = Stroke(width = 5.2f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            drawCircle(circle, radius = 13.5f, center = Offset(36f, 36f))
            drawCircle(tile, radius = 4.2f, center = Offset(36f, 36f))
        }
    }
}

/**
 * How round the icon's tile is, as a share of its side — and the add key's, which is the same tile.
 *
 * A launcher masks the real icon to its own shape, so this only governs the places the app draws
 * the tile itself. 34% is the squircle most launchers settle near.
 */
const val APP_ICON_CORNER = 34

/** The gate, in the icon's 72-unit space. The same path the six launcher drawables carry. */
private const val APP_ICON_GATE =
    "M16.5 22.74Q16.5 16.5 22.74 16.5L27.27 16.5Q28.98 16.5 28.98 14.79Q28.98 13.09 30.69 13.09" +
        "L41.31 13.09Q43.02 13.09 43.02 14.79Q43.02 16.5 44.73 16.5L49.26 16.5Q55.5 16.5 55.5 22.74" +
        "L55.5 27.27Q55.5 28.98 57.21 28.98Q58.91 28.98 58.91 30.69L58.91 41.31Q58.91 43.02 57.21 43.02" +
        "Q55.5 43.02 55.5 44.73L55.5 49.26Q55.5 55.5 49.26 55.5L44.73 55.5Q43.02 55.5 43.02 57.21" +
        "Q43.02 58.91 41.31 58.91L30.69 58.91Q28.98 58.91 28.98 57.21Q28.98 55.5 27.27 55.5L22.74 55.5" +
        "Q16.5 55.5 16.5 49.26L16.5 44.73Q16.5 43.02 14.79 43.02Q13.09 43.02 13.09 41.31L13.09 30.69" +
        "Q13.09 28.98 14.79 28.98Q16.5 28.98 16.5 27.27Z"


/**
 * The add key: the app icon's own tile, with a plus on it.
 *
 * It is the one place inside the app that wears the icon. Day is the colour tile with a white
 * plus; Night is the black tile with the plus in the icon's bright colour — so the choice made for
 * the home screen is visible where the work is done, and the key reads as *the app's*, not as one
 * more outlined button.
 *
 * One object on both board screens, Home and the calendar: 56dp, in the same corner, the same
 * shape. Flat, like everything else here: no shadow. A solid tile of colour on a neutral page does
 * not need one to be found, and a lit key would be the only thing in the app that glows. The
 * hairline edge exists for one case — the black Night key on a dark page, which would otherwise
 * have no outline at all.
 */
@Composable
fun AddKey(onClick: () -> Unit, contentDescription: String, modifier: Modifier = Modifier) {
    val y = Yantra.colors
    // A circle, like every other key beside it — back, the rail, settings. The app icon's rounded
    // square made it the one odd shape in a row of round things, and the biggest.
    val shape = androidx.compose.foundation.shape.CircleShape
    // It gives a little under the thumb and springs back: the one key that makes things answers
    // being pressed.
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val down by press.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (down) 0.9f else 1f,
        androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = androidx.compose.animation.core.Spring.StiffnessMedium),
        label = "addPress",
    )
    androidx.compose.foundation.layout.Box(
        modifier
            .size(52.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(y.keyTile)
            .border(1.dp, y.keyEdge, shape)
            .clickable(interactionSource = press, indication = androidx.compose.material3.ripple(), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        YantraIcon(YantraMark.Add, size = YantraIcons.Large, tint = y.keyPlus, contentDescription = contentDescription)
    }
}
