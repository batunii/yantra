package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.ui.node.BlockMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What a marker typed at the start of a line means.
 *
 * Reported as: inline emphasis converted but `## `, `* ` and `1. ` did not — the characters simply
 * stayed in the text. Emphasis is a visual transformation and changes no data, so the two failing
 * halves of the feature share nothing; this pins the half that is decidable without a keyboard.
 */
class BlockMarkdownTest {

    private fun become(text: String, from: String = NodeType.PARAGRAPH) =
        BlockMarkdown.match(text, from)?.let { "${it.type}:${it.rest}" }

    @Test
    fun `every block marker names its kind and is eaten`() {
        assertEquals("${NodeType.HEADING}:", become("# "))
        assertEquals("${NodeType.HEADING}:", become("## "))
        assertEquals("${NodeType.HEADING}:", become("### "))
        assertEquals("${NodeType.BULLET}:", become("- "))
        assertEquals("${NodeType.BULLET}:", become("* "))
        assertEquals("${NodeType.BULLET}:", become("+ "))
        assertEquals("${NodeType.NUMBERED}:", become("1. "))
        assertEquals("${NodeType.NUMBERED}:", become("12) "))
        assertEquals("${NodeType.TASK}:", become("[] "))
        assertEquals("${NodeType.TASK}:", become("[x] "))
    }

    @Test
    fun `a deeper heading is not read as a shallower one plus a hash`() {
        // "## " matched by the "# " rule would leave the second hash sitting in the text.
        assertEquals("${NodeType.HEADING}:", become("## "))
        assertEquals("${NodeType.HEADING}:", become("#### "))
    }

    @Test
    fun `whatever follows the marker survives it`() {
        assertEquals("${NodeType.HEADING}:Today", become("## Today"))
        assertEquals("${NodeType.BULLET}:milk", become("- milk"))
    }

    @Test
    fun `a marker only counts at the start of the line`() {
        assertNull(become("see item 1. here"))
        assertNull(become("a - b"))
        assertNull(become("nothing here"))
    }

    @Test
    fun `typing the marker a block already wears is just typing`() {
        assertNull(become("- ", from = NodeType.BULLET))
        assertNull(become("# ", from = NodeType.HEADING))
        assertNull(become("## ", from = NodeType.HEADING))
        assertNull(become("1. ", from = NodeType.NUMBERED))
    }

    @Test
    fun `a bullet can still become something else`() {
        assertEquals("${NodeType.NUMBERED}:", become("1. ", from = NodeType.BULLET))
        assertEquals("${NodeType.HEADING}:", become("# ", from = NodeType.BULLET))
    }

    @Test
    fun `the marker typed on an empty line of its own kind starts the list`() {
        assertEquals("", BlockMarkdown.startsEmptyAgain("", "1. ", NodeType.NUMBERED))
        assertEquals("gh", BlockMarkdown.startsEmptyAgain("", "1. gh", NodeType.NUMBERED))
        assertEquals("", BlockMarkdown.startsEmptyAgain("", "- ", NodeType.BULLET))
        // With words on the line it is still writing: "1. " after text is not at the start anyway,
        // and a marker typed into a line that had words before stays.
        assertNull(BlockMarkdown.startsEmptyAgain("x", "1. x", NodeType.NUMBERED))
        // Another kind's marker is match()'s business, not this.
        assertNull(BlockMarkdown.startsEmptyAgain("", "- ", NodeType.NUMBERED))
        assertNull(BlockMarkdown.startsEmptyAgain("", "1.", NodeType.NUMBERED))
        // Typed a key at a time: the space arrives on a line already holding "1.".
        assertEquals("", BlockMarkdown.startsEmptyAgain("1.", "1. ", NodeType.NUMBERED))
        assertEquals("", BlockMarkdown.startsEmptyAgain("-", "- ", NodeType.BULLET))
    }

    @Test
    fun `Enter is found where the keyboard put it`() {
        // A plain Enter at the end, and in the middle.
        assertEquals(2, BlockMarkdown.enterAt("gh", "gh\n"))
        assertEquals(1, BlockMarkdown.enterAt("gh", "g\nh"))
        // Enter in one edit with a correction to the word before it: the first change is the
        // corrected letter, the break comes after it.
        assertEquals(5, BlockMarkdown.enterAt("1. gg", "1. Gg\n"))
        assertEquals(3, BlockMarkdown.enterAt("1.", "1. \n"))
        // No new break: not Enter, even if the text already holds one.
        assertNull(BlockMarkdown.enterAt("a\nb", "a\nbc"))
        assertNull(BlockMarkdown.enterAt("gh", "ghi"))
        // A break added to text that already had one is still found.
        assertEquals(3, BlockMarkdown.enterAt("a\nb", "a\nb\n"))
    }
}
