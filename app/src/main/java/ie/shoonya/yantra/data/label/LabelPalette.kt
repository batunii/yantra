package ie.shoonya.yantra.data.label


/**
 * The nine colours a label may wear: five hues, and four more in a second tone.
 *
 * Labels are the app's one open-ended, user-extensible mechanism, and they are the only place a
 * user picks a colour — the accent is not a preference (see ThemeController) and never becomes
 * one. So this is a closed, curated set rather than a colour wheel: five hues that were chosen to
 * sit on warm paper, not every colour that exists.
 *
 * **Why these five.** The colour law gives three hues jobs already — crimson (H≈25), coral (H≈38)
 * and amber (H≈70) — so the whole 24°–71° arc is spoken for and a label may not enter it. The five
 * below are spread across the remaining arc at roughly 50° apart, which is the closest two labels
 * can sit and still be told apart on an 11sp chip.
 *
 * **Why they look like a set.** Every swatch is the same OKLCH lightness and chroma; only the hue
 * moves. That is the same discipline the grounds are built with, and it is why none of them
 * out-shouts another — in HSL a fixed lightness would make the green glare and the blue go muddy.
 * Chroma is capped at what teal can actually reach in sRGB (the binding constraint at this
 * lightness), so the set stays uniform rather than letting four hues be vivid and one be flat.
 * The result sits deliberately below coral's chroma: a label says *which* thing, not *how urgent*.
 *
 * **Stored vs shown.** A label stores its light-mode value; [display] swaps in the dark twin at
 * render time, exactly as [ie.shoonya.yantra.ui.ink.InkTheme.displayColor] does for ink. So a
 * label named in light mode still reads correctly at night, one stored Long covers both, and
 * anything not from this palette passes through untouched.
 *
 * Deliberately free of Compose types: the repository assigns a default colour on create, and
 * nothing under `data/` may reach up into `ui/`. The Color-shaped convenience lives at the call
 * site in the chip renderer instead.
 */
object LabelPalette {

    /** One colour, in its two theme dresses. [light] is the canonical stored value. */
    data class Swatch(val name: String, val light: Long, val dark: Long)

    // The first tone: OKLCH L=0.600 C=0.104 (light) and L=0.730 C=0.125 (dark), hues
    // 140 / 190 / 240 / 290 / 335 — every one of them clear of the 24°–71° reserved arc.
    //
    // The second tone (2026-12-23, "more distinct colours for labels"): five colours left a dozen
    // labels wearing two and three alike. More hues will not go: the reserved arc, the 40° a label
    // needs from its neighbour and the accents' own hues (Panna 164, Firozi 218, Neel 265, Rani 355)
    // leave room for these five and no more. So the next colours are the same idea in another tone —
    // deeper by day (L=0.48) and paler by night (L=0.84) — on the hues that are free and 40° apart
    // from each other: 115 / 197 / 245 / 310. A second-tone colour differs from its first-tone
    // neighbour in lightness, which is what tells Navy from Blue on a chip. Chroma as the first
    // tone's where sRGB allows, a little less where it does not (Lagoon, Navy at night).
    //
    // **Order is stored meaning.** [defaultFor] picks by index, and the laptop and iOS copy this
    // list in this order; new colours only ever go on the end. The picker shows them by hue
    // ([inHueOrder]).
    val swatches: List<Swatch> = listOf(
        Swatch("Moss",   0xFF5D8F52, 0xFF7CBB6E),
        Swatch("Teal",   0xFF00948E, 0xFF0AC0B9),
        Swatch("Blue",   0xFF3D88B8, 0xFF54B1EE),
        Swatch("Violet", 0xFF8075BA, 0xFFA799F1),
        Swatch("Plum",   0xFFA66799, 0xFFD889C7),
        Swatch("Olive",  0xFF5C640C, 0xFFC8D386),
        Swatch("Lagoon", 0xFF036B6D, 0xFF73DFE1),
        Swatch("Navy",   0xFF1E6294, 0xFF9CD1FF),
        Swatch("Orchid", 0xFF704B89, 0xFFDFB9FC),
    )

    /** The first five — what a list or a workspace is seeded from ([defaultNameFor]), unchanged. */
    private val firstFive: List<Swatch> = swatches.take(5)

    /** The two tones, each a uniform set of its own (see the comment on [swatches]). */
    val tones: List<List<Swatch>> = listOf(swatches.take(5), swatches.drop(5))

    /** The swatches as the picker lays them out: round the hue circle, each tone beside its kin. */
    val inHueOrder: List<Swatch> = listOf("Olive", "Moss", "Teal", "Lagoon", "Blue", "Navy", "Violet", "Orchid", "Plum")
        .map { n -> swatches.first { it.name == n } }

    private val darkOf: Map<Long, Long> = swatches.associate { it.light to it.dark }
    private val lightOf: Map<Long, Long> = swatches.associate { it.dark to it.light }

    /**
     * The value to actually paint. Palette colours swap to their twin for the current theme;
     * everything else — a legacy value, a select option's colour — is returned unchanged.
     */
    fun display(stored: Long, dark: Boolean): Long =
        if (dark) darkOf[stored] ?: stored else lightOf[stored] ?: stored

    /**
     * The same seed as [defaultFor], given as a palette **name**.
     *
     * For the things that store a colour rather than recompute it — a workspace, a list — so that
     * the seed and the stored value are the same kind of thing and a hand-edited file can hold
     * either. Seeding and storing is what makes a colour correctable; see [WorkspaceEntry.color].
     */
    fun defaultNameFor(name: String): String {
        val key = name.trim().lowercase()
        var h = 0
        for (ch in key) h = h * 31 + ch.code
        // Over the first five only: a list or workspace whose colour was never stored is coloured
        // from this seed, and widening it would have repainted those the day the palette grew.
        return firstFive[((h % firstFive.size) + firstFive.size) % firstFive.size].name
    }

    /**
     * The hues of the first five light swatches, in HSV degrees: Moss 109, Teal 178, Blue 203,
     * Violet 250, Plum 312. Measured from [swatches], not chosen — they are the same arc.
     */
    private val hues = intArrayOf(109, 178, 203, 250, 312)

    /**
     * Somebody else's colour, snapped into ours — the one way a third-party hue may reach a
     * surface of this app.
     *
     * A device calendar arrives with whatever colour a server assigned it, and drawing that raw is
     * the colour law switched off: it can land anywhere, including in the 24-71 arc the law
     * reserves for priority and effort, and at any chroma it likes. Snapping by hue keeps the one
     * thing that matters — the same calendar is always the same colour — while the ink it wears is
     * this app's.
     *
     * Null when the colour is not a hue at all. A grey or near-black calendar has nothing to snap
     * to, and the honest reading of "no colour" is frame ink rather than a hue picked by rounding.
     * Two of somebody's calendars within thirty degrees will collide on one swatch; that is the
     * accepted cost, and it is smaller than a second palette.
     */
    fun nearest(argb: Int, dark: Boolean): Long? {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(argb, hsv)
        if (hsv[1] < 0.12f || hsv[2] < 0.15f) return null
        var best = 0
        var bestDistance = 360f
        hues.forEachIndexed { i, hue ->
            val raw = kotlin.math.abs(hsv[0] - hue)
            val d = kotlin.math.min(raw, 360f - raw)
            if (d < bestDistance) { bestDistance = d; best = i }
        }
        return firstFive[best].let { if (dark) it.dark else it.light }
    }

    /** A palette name to its light value, or null if nothing is called that. */
    fun byName(name: String?): Swatch? =
        name?.let { n -> swatches.firstOrNull { it.name.equals(n.trim(), ignoreCase = true) } }

    /**
     * The colour a label gets when nobody picks one.
     *
     * Derived from the name rather than assigned in order, so the same tag is the same colour on
     * every device and across a reinstall — and so a handful of new labels come out different
     * colours instead of all landing on the first swatch. The user can always override it.
     */
    fun defaultFor(name: String): Long {
        // Over the first five only, as it always was. It is not just a seed: a colour equal to it
        // is read as "nobody picked this" when two workspaces' entries for one tag are reconciled
        // (LabelRegistry, LabelCanon), and the laptop paints a tag with no entry by it. Widening it
        // would have repainted those tags, and made seeded colours look chosen.
        val n = firstFive.size
        return firstFive[((hash(name) % n) + n) % n].light
    }

    /**
     * The colour a new label is given when nobody picks one: the palette colour fewest of
     * [inUse] already wear, so a workspace's labels spread over all nine before any repeats.
     *
     * Among the equally unused, the name's own [defaultFor] if it is one of them — so the first
     * labels come out as they always did — and otherwise the next one round the palette from the
     * name, which keeps the choice the same for the same name and the same labels.
     */
    fun freshFor(name: String, inUse: Collection<Long?>): Long {
        val count = swatches.associate { sw -> sw.light to inUse.count { it != null && display(it, false) == sw.light } }
        val least = count.values.min()
        val free = swatches.filter { count.getValue(it.light) == least }
        val seed = defaultFor(name)
        if (free.any { it.light == seed }) return seed
        val n = swatches.size
        val start = ((hash(name) % n) + n) % n
        return (0 until n).map { swatches[(start + it) % n] }.first { it in free }.light
    }

    private fun hash(name: String): Int {
        val key = name.trim().lowercase()
        var h = 0
        for (ch in key) h = h * 31 + ch.code
        return h
    }
}
