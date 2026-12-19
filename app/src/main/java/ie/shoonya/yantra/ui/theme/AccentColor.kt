package ie.shoonya.yantra.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Which ink means "the user's own effort" — and which colour the app icon wears.
 *
 * The colour law's argument was never that one hue is special. It is that *one* hue has to own the
 * effort layer, and that a free hue wheel would eventually paint effort in the priority hue and
 * make the glyphs unreadable. A closed set satisfies that as well as a single value does, so this
 * is a closed set, and every member keeps the two rules that cannot bend:
 *
 *  - **Nothing enters the priority band.** Crimson (H≈25) and amber (H≈67) are the world asking,
 *    and they sit on the same task row as the accent. Every option here is far outside 20°–75°.
 *  - **Nothing lands on a label hue.** [ie.shoonya.yantra.data.label.LabelPalette] occupies
 *    140/190/240/290/335, so these sit in the gaps between them: rani at 356°, cobalt at 265°,
 *    emerald at 162°, ocean at 218° — each at least 21° clear. A teal tag and a teal progress arc
 *    would have said two different things in one colour.
 *
 * Ocean was added in a gap clear of the labels and 40° from every other accent. Jamun (314°) was
 * added beside it and taken out again by choice. The one hole left, 75°–120°, is yellow-green: tried as "mehendi", it came out olive
 * on an icon tile, and a deeper cobalt ("midnight") was the same hue as cobalt and read as it at
 * night. Both were left out.
 *
 * What changed from the first set is what the options are *for*. Coral, and the four tuned to its
 * weight, were chosen as inks on warm paper. These three were chosen as the app's icon — a colour
 * you can find on a home screen — and each then carries four values, because one colour cannot be
 * a tile, a glow and readable text at once:
 *
 *  - [tile] is the Day icon's ground, and the add key's when Day is the icon;
 *  - [glow] is the Night icon's circle, the bright one on black;
 *  - [ink] is the text-safe version for each theme, at least 4.5:1 on that theme's page.
 *
 * Turmeric, violet and sky were tried and left out by the same two rules: turmeric sits beside
 * amber priority, violet on label 290 and sky on label 240. They work as icons and not as accents,
 * and the icon and the accent are one choice here.
 */
/*
 * Shown by their Hindi names — Neel, Rani, Panna, Firozi — while the constants keep the
 * English ones. The constant is what is stored in preferences and what names each launcher alias
 * (LaunchCobaltDay…), so renaming it would reset people's colour and icon; the label is only words.
 */
enum class AccentColor(
    val label: String,
    private val lightArgb: Long,
    private val darkArgb: Long,
    private val tileArgb: Long,
    private val glowArgb: Long,
) {
    RANI("Rani", 0xFFC4166F, 0xFFFF70B4, tileArgb = 0xFFDE1F84, glowArgb = 0xFFFF5CA8),
    COBALT("Neel", 0xFF2456E6, 0xFF86A8FF, tileArgb = 0xFF2456E6, glowArgb = 0xFF5B8CFF),
    EMERALD("Panna", 0xFF067A55, 0xFF3ED6A0, tileArgb = 0xFF0E9F6E, glowArgb = 0xFF3EDDA6),
    OCEAN("Firozi", 0xFF007A92, 0xFF00C5EA, tileArgb = 0xFF00829C, glowArgb = 0xFF00B7DA);

    /** The ink for this accent in the given theme: what text, strokes and the bindu are drawn in. */
    fun ink(dark: Boolean): Color = Color(if (dark) darkArgb else lightArgb)

    /** The Day icon's full-bleed ground. Too light for text in emerald's case; fine for a mark. */
    val tile: Color get() = Color(tileArgb)

    /** The Night icon's circle. */
    val glow: Color get() = Color(glowArgb)

    companion object {
        /** The accent a fresh install opens in, and the one the manifest's enabled alias wears. */
        val DEFAULT = COBALT

        /**
         * What each retired accent becomes, by nearest hue.
         *
         * The stored name outlives the option it named, and a reader that falls through to the
         * default would repaint a jade app cobalt on upgrade for no reason the user could see.
         * Coral has no neighbour in the new set — which is the point of the new set — so it, alone,
         * goes to the default.
         */
        private val RETIRED = mapOf(
            "CORAL" to DEFAULT,
            "JADE" to EMERALD,
            "AZURE" to COBALT,
            "INDIGO" to COBALT,
            "ORCHID" to RANI,
            // Briefly offered in a debug build, then withdrawn.
            "JAMUN" to DEFAULT,
        )

        /** Tolerant lookup for the persisted name — an unknown value falls back to the default. */
        fun from(name: String?): AccentColor =
            entries.firstOrNull { it.name == name } ?: RETIRED[name] ?: DEFAULT
    }
}

/**
 * Which of the two icons the app wears: a colour tile, or a black one.
 *
 * **Not the theme, and not derived from it.** A person who reads on a white page may still want
 * the black icon on their home screen, and the reverse; the icon is chosen against a wallpaper and
 * the theme against a room. So this is its own preference, stored beside the other two and
 * independent of both.
 *
 * It does reach one place inside the app: the add key is drawn as the icon's own tile, so the
 * choice is visible where you work as well as where you launch.
 */
enum class IconStyle(val label: String) {
    DAY("Day"),
    NIGHT("Night");

    companion object {
        val DEFAULT = DAY

        fun from(name: String?): IconStyle = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** The Night icon's ground. One value for every colour: at night the colour is the circle. */
val NightTile = Color(0xFF15171C)

/**
 * Stand-ins for a home screen, for showing the icon where it will actually live.
 *
 * The icon is chosen against a wallpaper and not against the app's page, so Settings previews it on
 * one light ground and one dark, whatever the theme is. These are those two grounds and the blank
 * tiles beside the icon — fixed values on purpose: they depict somebody's launcher, which does not
 * follow this app's theme.
 */
object HomeScreenPreview {
    val lightWall = listOf(Color(0xFFEEF1F6), Color(0xFFD6DCE6))
    val darkWall = listOf(Color(0xFF262A31), Color(0xFF0D0F12))
    val lightTile = Color(0xFFFFFFFF)
    val darkTile = Color(0xFF3A3F47)
    val lightLabel = Color(0xFF20242B)
    val darkLabel = Color(0xFFE8EBF0)
}

