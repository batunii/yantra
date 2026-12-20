package ie.shoonya.yantra

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TransformedText
import ie.shoonya.yantra.data.format.Markdown
import ie.shoonya.yantra.ui.components.InlineStyle
import ie.shoonya.yantra.ui.components.InlineTransformation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Markers show only at the caret, and the offset table that makes that safe.
 *
 * The property everything rests on: **wherever a tap or an arrow key lands, the run it lands
 * beside is one the caret then touches** — so the next frame shows its markers and the caret is
 * never next to something invisible. Checked exhaustively over every offset of a few lines.
 */
class MarkersOnlyAtTheCaretTest {

    private val style = InlineStyle(
        marker = Color(0xFF888888),
        link = Color(0xFF7A5AF8),
        brokenLink = Color(0xFF999999),
    )

    private fun shown(text: String, caret: TextRange? = null, resolve: (String) -> String? = { null }): TransformedText =
        InlineTransformation(style, emphasis = true, resolve = resolve, caret = caret).filter(AnnotatedString(text))

    @Test fun `off focus every marker is hidden and the formatting stays`() {
        val out = shown("make **this** *plain* `x` ==now== <u>here</u>")
        assertEquals("make this plain x now here", out.text.text)
        val bold = out.text.spanStyles.single { it.item.fontWeight == FontWeight.Bold }
        assertEquals("this", out.text.text.substring(bold.start, bold.end))
    }

    @Test fun `only the run the caret touches shows its markers`() {
        val text = "a **b** c *d*"
        // Inside, and at either outer edge: shown.
        listOf(2, 4, 5, 7).forEach { at ->
            assertEquals("caret $at", "a **b** c d", shown(text, TextRange(at)).text.text)
        }
        // Clear of both runs: both hidden.
        assertEquals("a b c d", shown(text, TextRange(8)).text.text)
        // At the italic: only the italic shows.
        assertEquals("a b c *d*", shown(text, TextRange(13)).text.text)
    }

    @Test fun `a selection shows every run it overlaps`() {
        assertEquals("**a** **b** c", shown("**a** **b** c", TextRange(3, 8)).text.text)
    }

    @Test fun `nested emphasis keeps the read-only rule`() {
        // As in a read-only row: only the outer pair of an emphasis nesting goes.
        assertEquals("a *b* c", shown("**a *b* c**").text.text)
    }

    @Test fun `with nothing to hide the mapping is the identity`() {
        val out = shown("plain words")
        assertEquals("plain words", out.text.text)
        (0..11).forEach { assertEquals(it, out.offsetMapping.originalToTransformed(it)) }
    }

    @Test fun `a tap lands just after the character before it`() {
        val text = "a **b** c"
        val map = shown(text).offsetMapping                // shown: "a b c"
        assertEquals(0, map.transformedToOriginal(0))
        assertEquals(2, map.transformedToOriginal(2))      // before the bold: outside it
        assertEquals(5, map.transformedToOriginal(3))      // after the b: inside, typing stays bold
        assertEquals(8, map.transformedToOriginal(4))
        assertEquals(9, map.transformedToOriginal(5))
    }

    @Test fun `every offset maps in bounds and round-trips`() {
        val lines = listOf(
            "a **b** c", "**lead** and `tail`", "==x== <u>y</u> **==z==**",
            "see [[Call Bob|^9f1e]] **now**", "**a *b* c** d", "nothing", "",
        )
        lines.forEach { text ->
            listOf<TextRange?>(null, TextRange(0), TextRange(text.length), TextRange(text.length / 2)).forEach { caret ->
                val out = shown(text, caret) { "Call Bob" }
                val n = out.text.length
                val map = out.offsetMapping
                (0..text.length).forEach { i ->
                    val t = map.originalToTransformed(i)
                    assertTrue("$text @$i -> $t", t in 0..n)
                }
                (0..n).forEach { t ->
                    val o = map.transformedToOriginal(t)
                    assertTrue("$text @$t <- $o", o in 0..text.length)
                    assertEquals("$text: shown $t round-trips", t, map.originalToTransformed(o))
                }
            }
        }
    }

    @Test fun `a caret never lands beside a hidden marker`() {
        listOf("a **b** c", "x ==y== <u>z</u> w", "`code` and *it*", "**a *b* c** d").forEach { text ->
            val off = shown(text)
            (0..off.text.length).forEach { t ->
                val caret = off.offsetMapping.transformedToOriginal(t)
                // The frame after the tap: is the caret next to a marker that is still hidden?
                val next = shown(text, TextRange(caret))
                val hidden = hiddenMarkers(text, caret)
                assertTrue(
                    "$text: caret $caret sits by a hidden marker",
                    (caret - 1) !in hidden && caret !in hidden,
                )
                // And the caret's own position is one the field can draw.
                assertTrue(next.offsetMapping.originalToTransformed(caret) in 0..next.text.length)
            }
        }
    }

    /** The marker characters the field still hides with the caret at [caret]. */
    private fun hiddenMarkers(text: String, caret: Int): Set<Int> {
        val runs = Markdown.unwrapped(Markdown.runs(text)).filterNot {
            it.outer.first <= caret && caret <= it.outer.last + 1
        }
        val gone = Markdown.markerChars(text, runs)
        return text.indices.filter { gone[it] }.toSet()
    }

    @Test fun `a link and a hidden marker compose`() {
        val text = "see [[Robert|^9f1e]] **now**"
        val out = shown(text) { "Bob" }
        assertEquals("see Bob now", out.text.text)
        // Past the link and the hidden opener: the caret is after the whole link, before the bold.
        assertEquals(text.indexOf(" **"), out.offsetMapping.transformedToOriginal(7))
        assertEquals(8, out.offsetMapping.originalToTransformed(text.indexOf("now")))
    }

    @Test fun `the link the field draws is where a tap finds it`() {
        val text = "**hi** [[Robert|^9f1e]]"
        val t = InlineTransformation(style, emphasis = true, resolve = { "Bob" })
        val link = t.shownLinks(text).single()
        val drawn = t.filter(AnnotatedString(text)).text.text
        assertEquals("Bob", drawn.substring(link.range.first, link.range.last + 1))
    }
}
