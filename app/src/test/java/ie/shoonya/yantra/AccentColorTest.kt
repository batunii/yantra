package ie.shoonya.yantra

import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.ui.theme.AccentColor
import ie.shoonya.yantra.ui.theme.IconStyle
import ie.shoonya.yantra.ui.theme.NightTile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.pow

/**
 * Letting the accent move is the one thing the colour law was written to prevent, so the rules
 * that make it safe are asserted rather than trusted: no option may enter the priority band, and
 * none may land on a label hue.
 *
 * Each accent is four colours now — an ink for each theme, the Day icon's tile and the Night
 * icon's circle — and the rules are asked of all four. An icon that sat on a label hue while its
 * ink did not would be the same confusion, one tap further away.
 */
class AccentColorTest {

    private fun srgbToLinear(c: Float): Float =
        if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

    private data class Lch(val l: Float, val c: Float, val h: Float)

    private fun lch(argb: Long): Lch {
        val r = srgbToLinear(((argb shr 16) and 0xFF).toFloat() / 255f)
        val g = srgbToLinear(((argb shr 8) and 0xFF).toFloat() / 255f)
        val b = srgbToLinear((argb and 0xFF).toFloat() / 255f)
        val lp = cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b)
        val mp = cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b)
        val sp = cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b)
        val ll = 0.2104542553f * lp + 0.7936177850f * mp - 0.0040720468f * sp
        val a = 1.9779984951f * lp - 2.4285922050f * mp + 0.4505937099f * sp
        val bb = 0.0259040371f * lp + 0.7827717662f * mp - 0.8086757660f * sp
        return Lch(ll, hypot(a, bb), (Math.toDegrees(atan2(bb, a).toDouble()).toFloat() + 360f) % 360f)
    }

    private fun argb(c: androidx.compose.ui.graphics.Color): Long =
        (((c.alpha * 255f).toInt().toLong() shl 24) or
            ((c.red * 255f).toInt().toLong() shl 16) or
            ((c.green * 255f).toInt().toLong() shl 8) or
            (c.blue * 255f).toInt().toLong())

    private fun hueGap(a: Float, b: Float): Float {
        val d = abs(a - b) % 360f
        return if (d > 180f) 360f - d else d
    }

    /** Every colour an accent wears, named for the failure message. */
    private fun AccentColor.all(): List<Pair<String, Long>> = listOf(
        "light ink" to argb(ink(dark = false)),
        "dark ink" to argb(ink(dark = true)),
        "tile" to argb(tile),
        "glow" to argb(glow),
    )

    private fun luminance(argb: Long): Float {
        val r = srgbToLinear(((argb shr 16) and 0xFF).toFloat() / 255f)
        val g = srgbToLinear(((argb shr 8) and 0xFF).toFloat() / 255f)
        val b = srgbToLinear((argb and 0xFF).toFloat() / 255f)
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    private fun contrast(a: Long, b: Long): Float {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test
    fun `no accent enters the priority band`() {
        // crimson H~25 and amber H~67 are the world asking, and they share a task row with the
        // accent. This is the rule that cannot bend.
        AccentColor.entries.forEach { a ->
            a.all().forEach { (what, colour) ->
                val h = lch(colour).h
                assertTrue("${a.label}'s $what sits inside the priority band at hue $h", h < 20f || h > 75f)
            }
        }
    }

    @Test
    fun `no accent lands on a label hue`() {
        // A teal tag and a teal progress arc would say two different things in one colour.
        val labelHues = LabelPalette.swatches.flatMap { listOf(lch(it.light).h, lch(it.dark).h) }
        AccentColor.entries.forEach { a ->
            a.all().forEach { (what, colour) ->
                val nearest = labelHues.minOf { hueGap(lch(colour).h, it) }
                // Rani's dark ink is the closest any of them comes: 18° from plum.
                assertTrue("${a.label}'s $what is only ${nearest}° from a label hue", nearest > 17f)
            }
        }
    }

    @Test
    fun `every ink is readable as text on its own page`() {
        // 4.5:1 is the floor for small text, and the accent is used for small text: today's
        // heading, a running clock, the word on a key.
        val lightPage = 0xFFFFFFFFL
        val darkPage = 0xFF101216L
        AccentColor.entries.forEach { a ->
            val onLight = contrast(argb(a.ink(dark = false)), lightPage)
            val onDark = contrast(argb(a.ink(dark = true)), darkPage)
            assertTrue("${a.label} is $onLight:1 on the light page", onLight >= 4.5f)
            assertTrue("${a.label} is $onDark:1 on the dark page", onDark >= 4.5f)
        }
    }

    @Test
    fun `the icon's marks stand out from their tiles`() {
        // 3:1 is the floor for a large mark, which is what a plus on the add key and a circle on
        // an icon are. Emerald's tile is the tight one, at about 3.4:1 under white.
        val white = 0xFFFFFFFFL
        AccentColor.entries.forEach { a ->
            val day = contrast(white, argb(a.tile))
            val night = contrast(argb(a.glow), argb(NightTile))
            assertTrue("white on ${a.label}'s Day tile is $day:1", day >= 3f)
            assertTrue("${a.label}'s circle on the Night tile is $night:1", night >= 3f)
        }
    }

    @Test
    fun `accents keep their hue across themes`() {
        AccentColor.entries.forEach { a ->
            val gap = hueGap(lch(argb(a.ink(false))).h, lch(argb(a.ink(true))).h)
            assertTrue("${a.label} shifts hue between themes by $gap°", gap < 6f)
        }
    }

    @Test
    fun `an accent's icon is the same colour as its ink`() {
        // The icon and the app's ink are one choice. If the tile drifted from the ink, picking
        // "Rani" would give an icon and an app that are two different pinks.
        AccentColor.entries.forEach { a ->
            val ink = lch(argb(a.ink(false))).h
            a.all().forEach { (what, colour) ->
                val gap = hueGap(ink, lch(colour).h)
                assertTrue("${a.label}'s $what is $gap° off its ink", gap < 6f)
            }
        }
    }

    @Test
    fun `accents are distinguishable from each other`() {
        val hues = AccentColor.entries.map { lch(argb(it.ink(false))).h }
        for (i in hues.indices) for (j in i + 1 until hues.size) {
            assertTrue(
                "${AccentColor.entries[i].label} and ${AccentColor.entries[j].label} are too close",
                hueGap(hues[i], hues[j]) > 40f,
            )
        }
    }

    @Test
    fun `an unknown or missing stored value falls back to the default`() {
        // A downgrade, a corrupted pref, or a removed option must not crash or blank the accent.
        assertEquals(AccentColor.DEFAULT, AccentColor.from(null))
        assertEquals(AccentColor.DEFAULT, AccentColor.from("MAGENTA"))
        assertEquals(AccentColor.DEFAULT, AccentColor.from(""))
        assertEquals(AccentColor.RANI, AccentColor.from("RANI"))
    }

    /**
     * The five accents this set replaced are still written in people's preferences. Each goes to
     * its nearest neighbour rather than to the default, so an app that was green stays green.
     */
    @Test
    fun `a retired accent becomes its nearest neighbour`() {
        assertEquals(AccentColor.EMERALD, AccentColor.from("JADE"))
        assertEquals(AccentColor.COBALT, AccentColor.from("AZURE"))
        assertEquals(AccentColor.COBALT, AccentColor.from("INDIGO"))
        assertEquals(AccentColor.RANI, AccentColor.from("ORCHID"))
        // Coral has no neighbour in a set chosen to have none, so it alone goes to the default.
        assertEquals(AccentColor.DEFAULT, AccentColor.from("CORAL"))
    }

    @Test
    fun `an unknown icon style falls back to Day`() {
        assertEquals(IconStyle.DAY, IconStyle.from(null))
        assertEquals(IconStyle.DAY, IconStyle.from("DUSK"))
        assertEquals(IconStyle.NIGHT, IconStyle.from("NIGHT"))
    }
}
