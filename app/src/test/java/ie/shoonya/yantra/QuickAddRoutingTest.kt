package ie.shoonya.yantra

import ie.shoonya.yantra.widget.QuickAddCapture
import ie.shoonya.yantra.widget.QuickAddTarget
import ie.shoonya.yantra.widget.file
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Which capture path the widget's quick-add takes for each place it can be pointed at.
 *
 * "buy milk tomorrow #home" typed into the Inbox widget became a dated, tagged task; typed into the
 * widget of a list, or of a smart list like Today, it became a task whose title was that whole
 * sentence. Only the Inbox route read the line. The repositories are exercised in
 * RepositoryFlowTest; what went wrong was which door the activity used, so that is what is pinned
 * here — with a recording stand-in for the doors.
 */
class QuickAddRoutingTest {

    /** Records the door used. Every door "knows" which lists exist, as a real one does. */
    private class Doors(
        private val lists: Set<String> = setOf("work"),
        private val smartLists: Set<String> = setOf("today"),
    ) : QuickAddCapture {
        val calls = mutableListOf<String>()
        override suspend fun intoInbox(text: String): String? { calls += "inbox:$text"; return "id" }
        override suspend fun intoList(listId: String, text: String): String? {
            if (listId !in lists) return null
            calls += "list:$listId:$text"; return "id"
        }
        override suspend fun intoSmartList(smartListId: String, text: String): String? {
            if (smartListId !in smartLists) return null
            calls += "smart:$smartListId:$text"; return "id"
        }
    }

    private fun file(target: QuickAddTarget, text: String, doors: Doors = Doors()): Doors =
        doors.also { runBlocking { it.file(target, text) } }

    @Test
    fun `an intent names the place the widget was pointed at`() {
        assertEquals(QuickAddTarget.Inbox, QuickAddTarget.of(null, false))
        assertEquals(QuickAddTarget.Inbox, QuickAddTarget.of(null, true))
        assertEquals(QuickAddTarget.InList("work"), QuickAddTarget.of("work", false))
        assertEquals(QuickAddTarget.InSmartList("today"), QuickAddTarget.of("today", true))
    }

    @Test
    fun `a list's widget reads the line instead of using it as the title`() {
        val d = file(QuickAddTarget.InList("work"), "buy milk tomorrow #home")
        assertEquals(listOf("list:work:buy milk tomorrow #home"), d.calls)
    }

    @Test
    fun `a smart list's widget reads the line too`() {
        val d = file(QuickAddTarget.InSmartList("today"), "call Sai friday !high")
        assertEquals(listOf("smart:today:call Sai friday !high"), d.calls)
    }

    @Test
    fun `the inbox widget still reads it`() {
        assertEquals(listOf("inbox:buy milk"), file(QuickAddTarget.Inbox, "buy milk").calls)
    }

    @Test
    fun `a list that has been deleted files into the inbox rather than losing the line`() {
        assertEquals(listOf("inbox:buy milk"), file(QuickAddTarget.InList("gone"), "buy milk").calls)
        assertEquals(listOf("inbox:buy milk"), file(QuickAddTarget.InSmartList("gone"), "buy milk").calls)
    }

    @Test
    fun `the line is trimmed and an empty one files nothing`() {
        assertEquals(listOf("inbox:buy milk"), file(QuickAddTarget.Inbox, "  buy milk \n").calls)
        val d = Doors()
        assertNull(runBlocking { d.file(QuickAddTarget.Inbox, "   ") })
        assertEquals(emptyList<String>(), d.calls)
    }
}
