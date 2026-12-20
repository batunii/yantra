package ie.shoonya.yantra

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import ie.shoonya.yantra.data.format.Markdown
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.search.SearchText
import ie.shoonya.yantra.ui.components.InlineStyle
import ie.shoonya.yantra.ui.components.InlineTransformation
import ie.shoonya.yantra.ui.components.LineSlice
import ie.shoonya.yantra.ui.components.MARK_TAG
import ie.shoonya.yantra.ui.components.inlineAnnotated
import ie.shoonya.yantra.ui.components.inlinePlain
import ie.shoonya.yantra.ui.components.lineSlices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `==highlight==` and `<u>underline</u>`: the two marks a note can carry.
 *
 * What matters is that they are in the file exactly as typed (the format is the contract), that
 * they nest with emphasis either way round, that every surface that cannot draw them takes their
 * markers out, and that the marks land on the right words after links and emphasis have moved them.
 */
class HighlightAndUnderlineTest {

    private val style = InlineStyle(
        marker = Color(0xFF888888),
        link = Color(0xFF7A5AF8),
        brokenLink = Color(0xFF999999),
    )

    private fun kinds(text: String) =
        Markdown.runs(text).map { "${it.kind}:${text.substring(it.inner.first, it.inner.last + 1)}" }

    /** What each mark annotation covers, as "name:words". */
    private fun marks(out: AnnotatedString) =
        out.getStringAnnotations(MARK_TAG, 0, out.length).map { "${it.item}:${out.text.substring(it.start, it.end)}" }

    // ---- parsing ----

    @Test fun `both marks are found with their words`() {
        assertEquals(listOf("HIGHLIGHT:look here"), kinds("now ==look here== please"))
        assertEquals(listOf("UNDERLINE:this one"), kinds("not that, <u>this one</u>"))
    }

    @Test fun `unmatched or spaced markers are content`() {
        listOf("a == b", "x == y == z", "==open", "<u>open", "close</u>", "=====", "== x ==", "<u> x </u>", "a=b").forEach {
            assertTrue("claimed something in: $it", Markdown.runs(it).none { r -> r.kind.isMark })
        }
    }

    @Test fun `inside code a marker is content`() {
        assertEquals(listOf("CODE:a ==b== <u>c</u>"), kinds("`a ==b== <u>c</u>`"))
        // And a code span cannot hand a mark one of its characters to close on.
        assertEquals(listOf("CODE:x ==", "HIGHLIGHT:y"), kinds("`x ==` ==y=="))
    }

    @Test fun `marks and emphasis nest either way round`() {
        assertEquals(listOf("HIGHLIGHT:**ship it**", "BOLD:ship it"), kinds("==**ship it**=="))
        assertEquals(listOf("BOLD:ship ==now==", "HIGHLIGHT:now"), kinds("**ship ==now==**"))
        assertEquals(listOf("HIGHLIGHT:<u>both</u>", "UNDERLINE:both"), kinds("==<u>both</u>=="))
    }

    // ---- stripping, where nothing can be drawn ----

    @Test fun `plain takes every mark out and keeps the emphasis rule`() {
        assertEquals("look here", Markdown.plain("==look here=="))
        assertEquals("this one", Markdown.plain("<u>this one</u>"))
        assertEquals("ship it", Markdown.plain("==**ship it**=="))
        assertEquals("ship now", Markdown.plain("**ship ==now==**"))
        assertEquals("both", Markdown.plain("==<u>both</u>=="))
        // Emphasis inside emphasis is unchanged: only the outer pair goes.
        assertEquals("a *b* c", Markdown.plain("==**a *b* c**=="))
        assertEquals("a == b", Markdown.plain("a == b"))
    }

    @Test fun `search and plain surfaces never show the markers`() {
        assertEquals("Read the brief today", SearchText.shown("Read ==the brief== <u>today</u>"))
        assertEquals(listOf("read", "today"), SearchText.of("Read <u>today</u>").words.map { it.folded })
        assertEquals("Ask Bob now", inlinePlain("Ask [[Bob|^x]] ==now=="))
    }

    // ---- the file ----

    @Test fun `marked prose round-trips byte for byte`() {
        val page = """
            ---
            id: 7c3f
            type: task
            title: Marks
            modified_at: 2026-08-25T14:22:31.402Z
            device: sm-s921b
            ---
            # A ==highlighted== heading

            A note with ==a highlight==, <u>an underline</u> and ==**both** <u>kinds</u>==.

            - a <u>bullet</u>
            1. a ==numbered== line
            - [ ] a task with ==literal== marks ^9f1e
        """.trimIndent() + "\n"
        assertEquals(page, PageCodec.encode(PageCodec.decode(page)))
    }

    // ---- read-only rendering ----

    @Test fun `a read-only row loses the markers and keeps the marks on the words`() {
        val out = inlineAnnotated("See [[Call Bob|^abc]] ==before **Friday**== and <u>then</u>", style)
        assertEquals("See Call Bob before Friday and then", out.text)
        assertEquals(listOf("highlight:before Friday", "underline:then"), marks(out))
        val bold = out.spanStyles.single { it.item.fontWeight == FontWeight.Bold }
        assertEquals("Friday", out.text.substring(bold.start, bold.end))
    }

    @Test fun `a task title carries no marks`() {
        val out = inlineAnnotated("Call ==Bob==", style, emphasis = false)
        assertEquals("Call ==Bob==", out.text)
        assertTrue(marks(out).isEmpty())
    }

    // ---- the editing field ----

    @Test fun `a field off the caret hides the markers and marks the words`() {
        val out = InlineTransformation(style, emphasis = true, resolve = { null })
            .filter(AnnotatedString("a ==b== <u>c</u>")).text
        assertEquals("a b c", out.text)
        assertEquals(listOf("highlight:b", "underline:c"), marks(out))
    }

    @Test fun `the run under the caret shows its markers, dimmed`() {
        val text = "a ==b== <u>c</u>"
        val out = InlineTransformation(style, emphasis = true, resolve = { null }, caret = TextRange(5))
            .filter(AnnotatedString(text)).text
        assertEquals("a ==b== c", out.text)
        assertEquals(listOf("highlight:b", "underline:c"), marks(out))
        val dimmed = out.spanStyles.filter { it.item.color == style.marker }.map { out.text.substring(it.start, it.end) }
        assertEquals(listOf("==", "=="), dimmed)
    }

    @Test fun `a field with a link marks the words where the link left them`() {
        val out = InlineTransformation(style, emphasis = true, resolve = { "Bob" })
            .filter(AnnotatedString("[[Robert|^abc]] ==now==")).text
        assertEquals("Bob now", out.text)
        assertEquals(listOf("highlight:now"), marks(out))
    }

    @Test fun `a task field draws no marks`() {
        val out = InlineTransformation(style, emphasis = false, resolve = { null }, taskTokens = true)
            .filter(AnnotatedString("a ==b==")).text
        assertTrue(marks(out).isEmpty())
    }

    // ---- applying from a selection ----

    @Test fun `marking a selection wraps it and keeps the words selected`() {
        val (out, sel) = Markdown.toggleMark("read the brief", 5, 8, Markdown.Kind.HIGHLIGHT)!!
        assertEquals("read ==the== brief", out)
        assertEquals("the", out.substring(sel.first, sel.last + 1))
        assertEquals("read <u>the</u> brief", Markdown.toggleMark("read the brief", 5, 8, Markdown.Kind.UNDERLINE)!!.first)
    }

    @Test fun `spaces at the edges of a selection stay outside the mark`() {
        assertEquals("read ==the== brief", Markdown.toggleMark("read the brief", 4, 9, Markdown.Kind.HIGHLIGHT)!!.first)
        assertNull(Markdown.toggleMark("a   b", 1, 4, Markdown.Kind.HIGHLIGHT))
    }

    @Test fun `marking inside a mark takes the whole mark off`() {
        val text = "read ==the brief== now"
        assertTrue(Markdown.isMarked(text, 9, 13, Markdown.Kind.HIGHLIGHT))
        val (out, sel) = Markdown.toggleMark(text, 9, 13, Markdown.Kind.HIGHLIGHT)!!
        assertEquals("read the brief now", out)
        assertEquals("the brief", out.substring(sel.first, sel.last + 1))
        assertFalse(Markdown.isMarked(out, sel.first, sel.last + 1, Markdown.Kind.HIGHLIGHT))
    }

    @Test fun `marking across an existing mark absorbs it`() {
        val (out, _) = Markdown.toggleMark("a ==b== c d", 4, 11, Markdown.Kind.HIGHLIGHT)!!
        assertEquals("a ==b c d==", out)
    }

    @Test fun `a selection backwards is the same selection`() {
        assertEquals(
            Markdown.toggleMark("read the brief", 5, 8, Markdown.Kind.UNDERLINE),
            Markdown.toggleMark("read the brief", 8, 5, Markdown.Kind.UNDERLINE),
        )
    }

    @Test fun `toggling twice gives back the text`() {
        val start = "one **two** three"
        val (on, sel) = Markdown.toggleMark(start, 4, 11, Markdown.Kind.UNDERLINE)!!
        assertEquals("one <u>**two**</u> three", on)
        assertEquals(start, Markdown.toggleMark(on, sel.first, sel.last + 1, Markdown.Kind.UNDERLINE)!!.first)
    }

    // ---- drawing across a wrap ----

    @Test fun `a mark that wraps gets one slice per line`() {
        // "aaaa bbbb cccc" laid out as three lines, trailing spaces outside each visible end.
        val lines = listOf(0 until 4, 5 until 9, 10 until 14)
        assertEquals(
            listOf(LineSlice(0, 2, 4), LineSlice(1, 5, 9), LineSlice(2, 10, 12)),
            lineSlices(2, 12, lines),
        )
        assertEquals(listOf(LineSlice(1, 6, 8)), lineSlices(6, 8, lines))
        // A mark ending on the space at a wrap draws nothing over that space.
        assertEquals(listOf(LineSlice(0, 3, 4)), lineSlices(3, 5, lines))
    }
}
