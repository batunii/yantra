package ie.shoonya.yantra.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import ie.shoonya.yantra.ui.components.YantraInk

/**
 * Yantra's palette, governed by the colour law of the design language (see YantraGlyph.kt):
 *
 *     neutral         = structure   (frames, tracks, grounds, text)
 *     the accent      = the user's own effort  (engagement, sessions, bindu, ink strike, done)
 *     crimson / amber = the world   (priority — task-list frames only)
 *     gray            = rest        (break arc)
 *
 * Each hue lives on exactly one layer, and that is why this file contains no hue engine. The
 * palette used to be derived from one hue the user picked, every role rotating together. Under the
 * law that cannot hold: the accent does not mean "decoration", it means *your effort* — rotating
 * everything would let effort be rendered in the priority hue and the layers would stop being
 * readable.
 *
 * What the user may choose is which colour owns the effort layer, from the closed set in
 * [AccentColor] — none of which can enter the priority band. Crimson and amber never move, the
 * grounds never move, and only lightness follows the mode.
 *
 * **The ground is neutral now, and that is a decision rather than a default.** It was a warm cream
 * with a coral ink on it, and both were retired together: the pair read as a house style borrowed
 * from somewhere else, and a tinted page argues with whichever of three colours the user picked.
 * White and a blue-black hold any of them. The greys are fixed values rather than OKLCH steps of
 * one hue because each was chosen against a contrast floor — every text grey here is at least
 * 4.5:1 on its page — and a formula would have had to be checked against that floor anyway.
 */
@Immutable
data class YantraColors(
    val isDark: Boolean,
    val page: Color,
    val band: Color,
    val bandTimer: Color,      // active-timer banner surface
    val tileWarm: Color,
    val tileWarm2: Color,       // secondary add-bar chip bg
    val cardBg: Color,
    val railBg: Color,
    val hairline: Color,
    val tileBorder: Color,
    val accent: Color,          // the user's own effort, in the chosen colour
    val accentText: Color,
    val accentGlow: Color,
    val accentEyebrow: Color,
    val accentFill: Color,
    val accentBorder: Color,
    val accentChipBg: Color,
    val onAccent: Color,        // ink on a solid accent
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val textDim: Color,
    val checkOutline: Color,    // neutral: the bhupura frame's ink
    val due: Color,
    val dueText: Color,
    val dueChipBg: Color,
    val neutralChipBg: Color,
    // The world: pinned crimson/amber. Priority only, and only on a task list.
    val overdue: Color,
    val overdueChipBg: Color,
    val warning: Color,
    val warningChipBg: Color,
    // Completion is the user's own effort, so it is the accent — never a separate "success" green.
    // That would open a fifth hue layer the law has no room for, and would disagree with the bindu
    // the glyph draws. (Emerald, when it is the accent, is green because it is the accent.)
    val success: Color,
    val successChipBg: Color,
    /**
     * The wash behind a task you have said you are on.
     *
     * Accent, because being on something is your own effort — the same reason the glyph's middle
     * state is drawn in it. Stronger than the touch wash on an active block (5%), because that one
     * is transient and this one is a claim you made and can leave standing for days.
     */
    val startedWash: Color,
    val secondaryButton: Color,
    val inkPaper: Color,
    val inkPageSep: Color,
    /**
     * The add key, which is the app icon's own tile — see [IconStyle].
     *
     * Day: the colour tile with a white plus. Night: the black tile with the plus in the icon's
     * bright circle colour. [keyEdge] is a hairline that only exists where a black key would
     * otherwise vanish into a dark page.
     */
    val keyTile: Color,
    val keyPlus: Color,
    val keyEdge: Color,
)

enum class ThemeMode { SYSTEM, DARK, OLED, LIGHT }

/** Collapse SYSTEM to a concrete mode; screens/theme call this before [yantraColors]. */
fun ThemeMode.resolve(systemDark: Boolean): ThemeMode =
    if (this == ThemeMode.SYSTEM) (if (systemDark) ThemeMode.DARK else ThemeMode.LIGHT) else this

/**
 * Build the palette for a [mode], an [accent] and an [iconStyle].
 *
 * [accent] moves only the effort layer — crimson and amber stay pinned, and the grounds stay
 * neutral. This is not the old hue engine coming back: that rotated every role together, which is
 * what let effort be painted in the priority hue. See [AccentColor].
 *
 * [iconStyle] reaches exactly three values, the add key's, and nothing else: the icon is not a
 * theme.
 */
fun yantraColors(
    mode: ThemeMode,
    accent: AccentColor = AccentColor.DEFAULT,
    iconStyle: IconStyle = IconStyle.DEFAULT,
): YantraColors {
    @Suppress("NAME_SHADOWING") val mode = if (mode == ThemeMode.SYSTEM) ThemeMode.DARK else mode
    val light = mode == ThemeMode.LIGHT
    val oled = mode == ThemeMode.OLED

    // Grounds. White, and a blue-black that is dark without being a hole in the screen. OLED keeps
    // its true black for anyone already on it, with the surfaces stepped down to match.
    val page = when (mode) {
        ThemeMode.OLED -> Color.Black
        ThemeMode.LIGHT -> Color.White
        else -> Color(0xFF101216)
    }
    // A card on a white page has to be the darker of the two, or it has no edge at all; on a dark
    // page it is the lighter. Same role, opposite direction.
    val surface = when (mode) {
        ThemeMode.OLED -> Color(0xFF14161A)
        ThemeMode.LIGHT -> Color(0xFFF5F6F8)
        else -> Color(0xFF181B20)
    }
    val surfaceHigh = when (mode) {
        ThemeMode.OLED -> Color(0xFF1C1F24)
        ThemeMode.LIGHT -> Color(0xFFECEEF2)
        else -> Color(0xFF20242A)
    }
    val rail = when (mode) {
        ThemeMode.OLED -> Color(0xFF08090B)
        ThemeMode.LIGHT -> Color(0xFFF3F4F6)
        else -> Color(0xFF0C0E11)
    }

    // Inks — the structure layer. Four steps, and the bottom two are the ones with a floor under
    // them: muted and dim are both at least 4.5:1 on the page in each theme, so nothing set in
    // either is below what small text needs.
    val ink = if (light) Color(0xFF15171C) else Color(0xFFF2F3F6)
    val secondary = if (light) Color(0xFF3D424B) else Color(0xFFCDD1D8)
    val muted = if (light) Color(0xFF5B616C) else Color(0xFFA6ACB7)
    val dim = if (light) Color(0xFF6E7480) else Color(0xFF8A909B)

    // The effort ink is whichever accent is chosen; crimson and amber come from the glyph's own
    // inks and are never chosen, because the world does not take requests. One definition each, so
    // a drawn glyph and a themed surface can never disagree.
    val effort = accent.ink(!light)
    val crimson = YantraInk.crimson(!light)
    val amber = YantraInk.amber(!light)
    // The frame's neutral, straight from the design language.
    val frame = YantraInk.neutral(!light)

    val night = iconStyle == IconStyle.NIGHT

    return YantraColors(
        isDark = !light,
        page = page,
        band = surface,
        bandTimer = surface,
        tileWarm = surfaceHigh,
        tileWarm2 = surface,
        cardBg = surface,
        railBg = rail,
        hairline = ink.copy(alpha = 0.10f),
        tileBorder = ink.copy(alpha = 0.12f),
        accent = effort,
        accentText = effort,
        // No glow: a lit accent is texture, and the motion law's sibling is that nothing radiates
        // at rest either. This stays the plain accent so old call sites read as the accent.
        accentGlow = effort,
        accentEyebrow = effort,
        accentFill = effort.copy(alpha = if (light) 0.11f else 0.18f),
        accentBorder = effort.copy(alpha = 0.45f),
        accentChipBg = effort.copy(alpha = if (light) 0.15f else 0.20f),
        // What sits on a solid accent: white on the light theme's deeper inks, the page itself on
        // the dark theme's brighter ones.
        onAccent = if (light) Color.White else Color(0xFF101216),
        textPrimary = ink,
        textSecondary = secondary,
        textMuted = muted,
        textDim = dim,
        checkOutline = frame,
        due = effort,
        dueText = effort,
        dueChipBg = effort.copy(alpha = 0.14f),
        neutralChipBg = ink.copy(alpha = if (light) 0.06f else 0.09f),
        overdue = crimson,
        overdueChipBg = crimson.copy(alpha = if (light) 0.13f else 0.16f),
        warning = amber,
        warningChipBg = amber.copy(alpha = if (light) 0.13f else 0.16f),
        success = effort,
        successChipBg = effort.copy(alpha = if (light) 0.13f else 0.16f),
        startedWash = effort.copy(alpha = if (light) 0.11f else 0.16f),
        secondaryButton = surfaceHigh,
        inkPaper = if (light) Color.White else if (oled) Color.Black else Color(0xFF0C0E11),
        inkPageSep = ink.copy(alpha = 0.095f),
        keyTile = if (night) NightTile else accent.tile,
        keyPlus = if (night) accent.glow else Color.White,
        keyEdge = if (night && !light) ink.copy(alpha = 0.16f) else Color.Transparent,
    )
}

/** Defaults for previews and off-composition use. */
val YantraDark = yantraColors(ThemeMode.DARK)
val YantraOled = yantraColors(ThemeMode.OLED)
val YantraLight = yantraColors(ThemeMode.LIGHT)

val LocalYantra = staticCompositionLocalOf { YantraDark }

/*
 * Labels, lists and workspaces: the one lookup from a stored colour to what is drawn (R10).
 *
 * A label stores one colour (the light value) and wears two: [LabelPalette.display] swaps in the
 * twin for this theme, so a tag named on light paper still reads at night. Anything not from the
 * palette — a select option's colour, something from an older build — comes back untouched. Every
 * screen resolves a label, list or workspace colour through these, and the chip ([chipStyleFor])
 * and the list name beside a dot ([WhereMark]) share [labelText], so one colour wears one text tint.
 */

/** The on-screen colour of a stored label / list / workspace colour, or null for none. */
fun YantraColors.label(stored: Long?): Color? = stored?.let { label(it) }

/** [label] of a colour that is there. */
fun YantraColors.label(stored: Long): Color = Color(ie.shoonya.yantra.data.label.LabelPalette.display(stored, isDark))

/** [label] of a colour already held as a [Color] (a chip's colour). */
fun YantraColors.label(stored: Color?): Color? = stored?.let { label(storedValueOf(it)) }

/** The words written in a label's colour: lightened toward paper on dark, darkened on light. */
fun YantraColors.labelText(shown: Color): Color =
    if (isDark) androidx.compose.ui.graphics.lerp(shown, Color.White, 0.45f)
    else androidx.compose.ui.graphics.lerp(shown, Color.Black, 0.35f)

/** A chip's ground in a label's colour: 14% on light, 20% on dark. */
fun YantraColors.labelWash(shown: Color): Color = shown.copy(alpha = if (isDark) 0.20f else 0.14f)

/** The packed-ARGB Long a label stores, opaque. */
fun storedValueOf(c: Color): Long =
    c.copy(alpha = 1f).toArgb().toLong() and 0xFFFFFFFFL

/** Anything drawn but not available right now: a disabled key, a day you can't pick (R21). */
const val DISABLED_ALPHA = 0.4f
