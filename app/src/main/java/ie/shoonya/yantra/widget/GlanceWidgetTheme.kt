package ie.shoonya.yantra.widget

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNight
import androidx.glance.color.ColorProviders
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.material3.ColorProviders as glanceColorProviders
import androidx.glance.unit.ColorProvider
import ie.shoonya.yantra.ui.theme.ThemeMode
import ie.shoonya.yantra.ui.theme.YantraColors
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.loadThemeController
import ie.shoonya.yantra.ui.theme.materialScheme
import ie.shoonya.yantra.ui.theme.resolve
import ie.shoonya.yantra.ui.theme.yantraColors

/**
 * The two palettes a widget can be seen in.
 *
 * The app's theme setting decides: Light, Dark or OLED pin both halves to the same palette, so a
 * widget never disagrees with the app. **System** is the one case where the launcher decides, and
 * the launcher decides *after* the widget was rendered — the phone goes dark at sunset with the app
 * process long dead. So every colour a widget draws is a day/night pair, and RemoteViews picks the
 * half at display time. Resolving once with `getColor(context)` (what the widgets did before) froze
 * whichever half the process happened to see, which is how a widget stayed white all night.
 */
class WidgetPalette(val day: YantraColors, val night: YantraColors) {

    /** One role, as a pair the launcher resolves. */
    fun ink(pick: (YantraColors) -> Color): ColorProvider = DayNight(day = pick(day), night = pick(night))

    /** For RemoteViews setters that take a day and a night int (`setColorInt`, API 31+). */
    fun argb(pick: (YantraColors) -> Color): Pair<Int, Int> = pick(day).toArgb() to pick(night).toArgb()

    /**
     * The panel's ground, at the widget's chosen opacity. `cardBg`, the app's floating surface —
     * never `page`: on dark and OLED the page is the launcher's own black, and a pane painted in it
     * is no pane at all on a dark wallpaper.
     */
    fun ground(opacity: Int = 100): ColorProvider {
        val a = opacity.coerceIn(MIN_OPACITY, 100) / 100f
        return ink { it.cardBg.copy(alpha = a) }
    }

    /** A key's resting fill: the accent's own wash, as `accentFill` is in the app. */
    val keyFill: ColorProvider get() = ink { it.accentFill }

    val accent: ColorProvider get() = ink { it.accent }
    val onAccent: ColorProvider get() = ink { it.onAccent }
    val text: ColorProvider get() = ink { it.textPrimary }
    val muted: ColorProvider get() = ink { it.textMuted }
    val dim: ColorProvider get() = ink { it.textDim }
    val frame: ColorProvider get() = ink { it.checkOutline }
    val overdue: ColorProvider get() = ink { it.overdue }
    val track: ColorProvider get() = ink { it.textPrimary.copy(alpha = 0.12f) }

    companion object {
        const val MIN_OPACITY = 50

        fun load(context: Context): WidgetPalette {
            val theme = loadThemeController(context)
            return if (theme.mode == ThemeMode.SYSTEM) WidgetPalette(
                day = yantraColors(ThemeMode.LIGHT, theme.accent),
                night = yantraColors(ThemeMode.DARK, theme.accent),
            ) else yantraColors(theme.mode, theme.accent).let { WidgetPalette(it, it) }
        }
    }
}

val LocalWidgetPalette = staticCompositionLocalOf<WidgetPalette> { error("No widget palette") }

/**
 * Every widget's root. Material's roles (GlanceTheme) for anything left at its defaults, and the
 * Yantra roles (LocalWidgetPalette) for everything the widgets draw themselves — both from the same
 * pair of palettes, so the two cannot drift.
 */
@Composable
fun YantraWidgetTheme(context: Context, content: @Composable () -> Unit) {
    val palette = WidgetPalette.load(context)
    GlanceTheme(colors = yantraGlanceColors(palette)) {
        CompositionLocalProvider(LocalWidgetPalette provides palette) { content() }
    }
}

private fun yantraGlanceColors(p: WidgetPalette): ColorProviders =
    glanceColorProviders(light = materialScheme(p.day), dark = materialScheme(p.night))

/**
 * The palette the process sees right now — for the few places that need a concrete value rather
 * than a pair (a label hue resolved against light or dark). Prefer [WidgetPalette.ink].
 */
fun yantraStatusColors(context: Context): YantraColors {
    val theme = loadThemeController(context)
    val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    return yantraColors(theme.mode.resolve(systemDark), theme.accent)
}

/** Anything pressed on a widget is a capsule, as in the app (design-system C26). Large enough to round any key fully. */
internal val KEY_RADIUS = 100.dp

/**
 * The widget sub-ramp (design-system C18): the app's tokens, one step up where a home screen is read
 * at arm's length. Glance's TextStyle carries no font family, so the face is the system sans at the
 * app's weights; the sizes and the weight rule (one large thing, the rest small) are the app's.
 */
object WidgetType {
    /** The one large word: a day's date, a running clock's title, a list's name at full size. */
    val hero = YantraType.screen          // 24
    val title = YantraType.sheetTitle     // 19
    val titleCompact = YantraType.card    // 15.5
    val row = YantraType.row              // 15
    val rowCompact = YantraType.label     // 13.5
    val meta = YantraType.meta            // 12.5
    /** The floor: nothing on a widget prints below the caption. */
    val caption = YantraType.caption      // 11
    val section = 11.sp
}

/** The widget rhythm: the app's spacing tokens, with the page margin scaled to a widget's edge. */
object WidgetSpace {
    /** Edge to content. The app's 22dp page margin is for a phone's edge; a widget's is its own corner. */
    val edge: Dp = 16.dp
    val edgeCompact: Dp = 12.dp
    val s: Dp = 8.dp
    val m: Dp = 12.dp
    /** A round key: 40dp reads as a control at arm's length and fits a 1-row header. */
    val key: Dp = 36.dp
    val keyCompact: Dp = 30.dp
}

/**
 * The surface every framed widget sits on: the floating-surface ground at the chosen opacity, the launcher's own
 * corner (`system_app_widget_background_radius`, so the widget is the shape its neighbours are), and
 * no ring and no rules — the page law (design-system C26). The ground is the frame.
 */
@Composable
fun WidgetPanel(
    opacity: Int = 100,
    pad: Dp = WidgetSpace.edge,
    padV: Dp = pad,
    onClick: Action? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalWidgetPalette.current
    val base = GlanceModifier
        .fillMaxSize()
        .appWidgetBackground()
        .background(palette.ground(opacity))
        .cornerRadius(android.R.dimen.system_app_widget_background_radius)
    Column(
        modifier = (if (onClick != null) base.clickable(onClick) else base)
            .padding(horizontal = pad, vertical = padV),
        content = content,
    )
}

/** A round key on the accent's wash (or solid, for the one obvious next action). */
@Composable
fun KeyBox(
    size: Dp,
    onClick: Action,
    solid: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = LocalWidgetPalette.current
    Box(
        modifier = GlanceModifier
            .size(size)
            .background(if (solid) palette.accent else palette.keyFill)
            .cornerRadius(KEY_RADIUS)
            .clickable(onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The weights the app's face is bundled at (res/font/jakarta_*.xml). */
enum class WWeight(val font: Int) {
    Medium(ie.shoonya.yantra.R.font.jakarta_medium),
    SemiBold(ie.shoonya.yantra.R.font.jakarta_semibold),
    Bold(ie.shoonya.yantra.R.font.jakarta_bold),
    ExtraBold(ie.shoonya.yantra.R.font.jakarta_extrabold),
}

/**
 * Text in the app's face.
 *
 * **Drawn, not typeset by the launcher.** A Glance Text cannot name a font, and a RemoteViews
 * TextView's `android:fontFamily="@font/…"` is ignored on a home screen: the launcher inflates
 * widget layouts in a *restricted* context, and TextView skips resource fonts there (checked on
 * the phone — the layout-backed text came out in the system sans). So the words are drawn here, in
 * the app's process, with the real Plus Jakarta Sans, and the widget shows the picture with the
 * words as its content description.
 *
 * The cost: a picture cannot switch with the launcher's night mode, so on the System theme a word
 * is right as of the last refresh (widgets refresh on every write, at midnight, and on leaving the
 * app).
 */
@Composable
fun WText(
    text: String,
    size: androidx.compose.ui.unit.TextUnit,
    weight: WWeight = WWeight.Medium,
    maxLines: Int = 1,
    end: Boolean = false,
    modifier: GlanceModifier = GlanceModifier.fillMaxWidth(),
    center: Boolean = false,
    /** The room the words may take before they wrap or end in an ellipsis. Defaults to the widget's. */
    maxWidth: Dp? = null,
    pick: (YantraColors) -> Color = { it.textPrimary },
) {
    val context = androidx.glance.LocalContext.current
    val room = maxWidth ?: (androidx.glance.LocalSize.current.width - WidgetSpace.edge * 2)
    val y = yantraStatusColors(context)
    val bmp = TextPainter.text(context, text, size.value, weight, pick(y), room.value, maxLines)
    Box(
        modifier = modifier,
        contentAlignment = when {
            end -> Alignment.CenterEnd
            center -> Alignment.Center
            else -> Alignment.CenterStart
        },
    ) {
        if (bmp != null) {
            val d = context.resources.displayMetrics.density
            androidx.glance.Image(
                provider = androidx.glance.ImageProvider(bmp),
                contentDescription = text,
                modifier = GlanceModifier.width((bmp.width / d).dp).height((bmp.height / d).dp),
            )
        }
    }
}

/**
 * The large word with the highlighter wash, as the Week page heads its Today: W800, tight, the
 * accent wash over its lower part (`highlighterInk`: 30% on light, 55% on dark).
 */
@Composable
fun WashHeading(text: String, size: androidx.compose.ui.unit.TextUnit, wash: Boolean = true) {
    val context = androidx.glance.LocalContext.current
    val y = yantraStatusColors(context)
    val bmp = TextPainter.heading(
        context, text, size.value, y.textPrimary,
        if (wash) y.accent.copy(alpha = if (y.isDark) 0.55f else 0.30f) else null,
    )
    val d = context.resources.displayMetrics.density
    androidx.glance.Image(
        provider = androidx.glance.ImageProvider(bmp),
        contentDescription = text,
        modifier = GlanceModifier.width((bmp.width / d).dp).height((bmp.height / d).dp),
    )
}
