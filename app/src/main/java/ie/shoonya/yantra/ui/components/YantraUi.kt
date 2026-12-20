package ie.shoonya.yantra.ui.components

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import ie.shoonya.yantra.domain.MarkGate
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
import androidx.compose.ui.text.font.FontWeight
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius

/** Secondary, quiet chip — the raised surface, no outline. Add-bar Text/Heading/Ink/Image. */
@Composable
fun NeutralChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** The mark — ICONS.md §1. See the note on YantraButton. */
    mark: YantraMark? = null,
    /** At the size of a property pill, for an offer that sits in a row of them. */
    compact: Boolean = false,
    /** An offer rather than an act: the quieter ink. */
    quiet: Boolean = false,
    /** Off: dimmed to [ie.shoonya.yantra.ui.theme.DISABLED_ALPHA] (eased), unpressable, said to be unavailable. */
    enabled: Boolean = true,
) {
    val y = Yantra.colors
    val shape = RoundedCornerShape(YantraRadius.key)
    val ink = if (quiet) y.textMuted else y.textSecondary
    val alpha by androidx.compose.animation.core.animateFloatAsState(
        if (enabled) 1f else ie.shoonya.yantra.ui.theme.DISABLED_ALPHA,
        ie.shoonya.yantra.ui.theme.YantraMotion.effects(),
        label = "chipOn",
    )
    Row(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha }
            .clip(shape)
            .background(y.tileWarm, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (compact) 10.dp else 15.dp, vertical = if (compact) 5.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mark != null) {
            YantraIcon(mark, size = YantraIcons.Small, tint = ink)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            color = ink,
            fontSize = if (compact) YantraType.caption else YantraType.label,
            fontWeight = FontWeight.W600,
        )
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
 * The Yantra app mark: the bhupura with the bindu at its centre — the launcher icon's own gate
 * (square-cornered, drawn light; [MarkGate]) at the icon's stroke ratio, so the identity is one
 * shape everywhere it appears rather than four drawings of an idea. The task tick draws the same
 * gate ([markGatePath]) with states of its own.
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
        drawPartialPath(markGatePath(s), 1f, tint, s * MarkGate.STROKE_PAGE / MarkGate.UNITS)
        drawCircle(color = checkTint, radius = s * 3.6f / 28f, center = center)
    }
}

/**
 * The app icon, drawn: the tile, the light gate, the circle and the bindu.
 *
 * This is the launcher icon's own geometry — `ic_launcher_fg_*`, a 72-unit tile — and not the task
 * glyph's. The two are deliberately different drawings of one idea: the glyph is a hairline you
 * tick, with rounded walls and squared gates; the icon is a mark you find on a home screen, with
 * square walls, softly bent gates and a filled centre. Settings draws this so that choosing an icon shows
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
            drawPath(gate, Color.White, style = Stroke(width = 2.8f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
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

/** The gate, in the icon's 72-unit space. The same path the launcher drawables carry, stroked 2.8. */
private const val APP_ICON_GATE =
    "M16.50 16.50L28.60 16.50Q30.15 16.50 30.15 14.95Q30.15 13.40 31.70 13.40L40.30 13.40Q41.85 13.40 41.85 14.95Q41.85 16.50 43.40 16.50L55.50 16.50" +
        "L55.50 16.50L55.50 28.60Q55.50 30.15 57.05 30.15Q58.60 30.15 58.60 31.70L58.60 40.30Q58.60 41.85 57.05 41.85Q55.50 41.85 55.50 43.40L55.50 55.50" +
        "L55.50 55.50L43.40 55.50Q41.85 55.50 41.85 57.05Q41.85 58.60 40.30 58.60L31.70 58.60Q30.15 58.60 30.15 57.05Q30.15 55.50 28.60 55.50L16.50 55.50" +
        "L16.50 55.50L16.50 43.40Q16.50 41.85 14.95 41.85Q13.40 41.85 13.40 40.30L13.40 31.70Q13.40 30.15 14.95 30.15Q16.50 30.15 16.50 28.60L16.50 16.50Z"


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
