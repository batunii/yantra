package ie.shoonya.yantra

import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.format.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/** A line an older build saved with `on:`/`by:` folded into its title reads, and saves, properly. */
class OwnershipStrandedInTitleTest {

    private fun task(line: String): TaskRef = PageCodec.decodeBlock(line) as TaskRef

    @Test
    fun `tokens stranded before the id come out of the title`() {
        val t = task("- [~] look into e-tenders on:batunii by:batunii ^abc !Low #napkin-os")
        assertEquals("look into e-tenders", t.title)
        assertEquals("batunii", t.author)
        assertEquals(listOf("batunii"), t.startedBy)
        assertEquals(TaskStatus.IN_PROGRESS, t.status)
        assertEquals("Low", t.priority)
    }

    @Test
    fun `once edited it is written with them after the id`() {
        // An untouched line keeps its bytes (so a sync is not a rewrite); any edit re-renders it.
        val out = PageCodec.encodeBlock(task("- [~] look into e-tenders on:batunii by:batunii ^abc !Low").copy(raw = null))
        assertEquals("- [~] look into e-tenders ^abc !Low on:batunii by:batunii", out)
    }

    @Test
    fun `a title that is only such a word keeps it`() {
        assertEquals("by:sam", task("- [ ] by:sam ^abc").title)
    }
}
