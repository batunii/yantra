package ie.shoonya.yantra

import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.label.LabelCanon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A label typed into the label box with a space in it was registered, attached, written to the
 * file — and gone on the next read.
 *
 * A tag is `#word` on the end of a task line and the file is read back by splitting on spaces, so
 * the line a two-word name produced did not read back as a tag at all. [LabelCanon.wordFor] is the
 * one rule for what a typed name becomes, and `LabelRepository.getOrCreate` applies it at the only
 * door a tag is made through.
 */
class ALabelIsOneWordTest {

    private fun labelsAfterARoundTrip(name: String): List<String> {
        val line = PageCodec.encodeBlock(TaskRef(id = "a1", title = "Plan the trip", labels = listOf(name)))
        return (PageCodec.decodeBlock(line) as TaskRef).labels
    }

    /** The defect, stated at the file: nothing about this is the picker's. */
    @Test
    fun `a name with a space does not survive the file`() {
        val line = PageCodec.encodeBlock(TaskRef(id = "a1", title = "Plan the trip", labels = listOf("work trips")))
        val back = PageCodec.decodeBlock(line) as TaskRef
        assertTrue("it read back as a tag: ${back.labels}", back.labels.isEmpty())
        assertTrue("the words leaked into the title: ${back.title}", back.title.contains("#work trips"))
    }

    @Test
    fun `spaces become hyphens, and the result survives the file`() {
        val word = LabelCanon.wordFor("work trips")
        assertEquals("work-trips", word)
        assertEquals(listOf("work-trips"), labelsAfterARoundTrip(word))
    }

    @Test
    fun `runs of whitespace and the edges are one hyphen at most`() {
        assertEquals("a-b", LabelCanon.wordFor("  a \t  b  "))
    }

    @Test
    fun `a leading hash is dropped, because the box is already about tags`() {
        assertEquals("home", LabelCanon.wordFor("#home"))
        assertEquals("home", LabelCanon.wordFor("##home"))
    }

    @Test
    fun `brackets cannot be part of a tag, because a closing pair ends a link`() {
        assertEquals("ab", LabelCanon.wordFor("a]]b"))
        assertEquals(listOf("ab"), labelsAfterARoundTrip(LabelCanon.wordFor("a]]b")))
    }

    @Test
    fun `a name that is already a word is left alone, case and all`() {
        assertEquals("Home", LabelCanon.wordFor("Home"))
        assertEquals("v2-tasks", LabelCanon.wordFor("v2-tasks"))
    }

    @Test
    fun `nothing usable is empty, which callers read as no label`() {
        assertEquals("", LabelCanon.wordFor("   "))
        assertEquals("", LabelCanon.wordFor("#"))
        assertEquals("", LabelCanon.wordFor("[]"))
    }

    @Test
    fun `typing the same tag two ways is one tag`() {
        assertEquals(
            LabelCanon.key(LabelCanon.wordFor("Work Trips")),
            LabelCanon.key(LabelCanon.wordFor("work-trips")),
        )
    }
}
