package ie.shoonya.yantra

import ie.shoonya.yantra.data.filter.Filter
import ie.shoonya.yantra.data.filter.FilterJson
import ie.shoonya.yantra.data.filter.Place
import ie.shoonya.yantra.data.filter.RuleForm
import ie.shoonya.yantra.data.filter.absenceNotes
import ie.shoonya.yantra.data.filter.inPlaces
import ie.shoonya.yantra.data.filter.parseFilter
import ie.shoonya.yantra.data.filter.summary
import ie.shoonya.yantra.data.filter.workspacesAbsent
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * A workspace's id is made up by each phone when the workspace is added. A rule that names a
 * workspace is a file that syncs to every phone.
 *
 * So a view scoped to "Napkin" on the phone that made it named an id no other phone — and not even
 * the same phone after a reinstall — had ever heard of: it matched nothing, and said "an unknown
 * workspace isn't on this device" about a workspace that was open on the screen behind it. A rule
 * now carries the repository's `owner/name` beside the id, and is read through it.
 */
class AViewFindsItsWorkspaceOnAnyPhoneTest {

    private fun encode(f: Filter) = FilterJson.encodeToString(Filter.serializer(), f)

    /** This phone: Personal, and two repositories under ids of its own. */
    private val here = listOf(Place("", null), Place("here-napkin", "Napkin-Studio/napkin"), Place("here-notes", "shrey/notes"))

    private fun scoped(vararg clauses: String) =
        """{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":false},{"kind":"any","filters":[${clauses.joinToString(",")}]}]}"""

    // ---- the file ----

    @Test
    fun `the slug is one more key, and a rule without it is unchanged`() {
        assertEquals(
            """{"kind":"in_workspace","workspaceId":"abc","slug":"owner/name"}""",
            encode(Filter.InWorkspace("abc", "owner/name")),
        )
        val old = """{"kind":"in_workspace","workspaceId":"abc"}"""
        assertEquals(Filter.InWorkspace("abc"), parseFilter(old))
        assertEquals("written back byte for byte", old, encode(parseFilter(old)))
        // Personal is "" everywhere and is never given one.
        val saved = RuleForm(workspaces = setOf("")).toFilter(RuleForm.Saving(slugs = mapOf("x" to "o/x")))
        assertEquals(Filter.InWorkspace(""), (saved as Filter.All).filters.last())
    }

    @Test
    fun `the builder writes both names`() {
        val saving = RuleForm.Saving(slugs = mapOf("here-napkin" to "Napkin-Studio/napkin", "here-notes" to "shrey/notes"))
        val one = RuleForm(workspaces = setOf("here-napkin")).toFilter(saving) as Filter.All
        assertEquals(Filter.InWorkspace("here-napkin", "Napkin-Studio/napkin"), one.filters.last())
        val two = RuleForm(workspaces = setOf("here-notes", "here-napkin")).toFilter(saving) as Filter.All
        assertEquals(
            Filter.AnyOf(listOf(Filter.InWorkspace("here-napkin", "Napkin-Studio/napkin"), Filter.InWorkspace("here-notes", "shrey/notes"))),
            two.filters.last(),
        )
    }

    /** Opening an old rule on the phone that wrote it and saving is what gives it its names. */
    @Test
    fun `saving an old rule where its ids are still good repairs it for everyone`() {
        val old = parseFilter(scoped("""{"kind":"in_workspace","workspaceId":"here-napkin"}""", """{"kind":"in_workspace","workspaceId":"here-notes"}"""))
        val saved = RuleForm.from(old).toFilter(RuleForm.Saving(slugs = here.mapNotNull { p -> p.slug?.let { p.id to it } }.toMap()))
        assertEquals(
            scoped(
                """{"kind":"in_workspace","workspaceId":"here-napkin","slug":"Napkin-Studio/napkin"}""",
                """{"kind":"in_workspace","workspaceId":"here-notes","slug":"shrey/notes"}""",
            ),
            encode(saved),
        )
    }

    @Test
    fun `a workspace this phone cannot place keeps its name through the builder`() {
        val f = parseFilter(scoped("""{"kind":"in_workspace","workspaceId":"far","slug":"someone/else"}""", """{"kind":"in_workspace","workspaceId":"here-notes"}"""))
        val form = RuleForm.from(f.inPlaces(here))
        assertEquals(setOf("far", "here-notes"), form.workspaces)
        val saved = encode(form.toFilter(RuleForm.Saving(slugs = mapOf("here-notes" to "shrey/notes"))))
        assertEquals(true, """{"kind":"in_workspace","workspaceId":"far","slug":"someone/else"}""" in saved)
        assertEquals(true, """{"kind":"in_workspace","workspaceId":"here-notes","slug":"shrey/notes"}""" in saved)
    }

    // ---- reading it somewhere else ----

    @Test
    fun `an id from another phone is found by its slug`() {
        val f = parseFilter(scoped("""{"kind":"in_workspace","workspaceId":"other-phone-1","slug":"napkin-studio/Napkin"}"""))
        val placed = f.inPlaces(here)
        val clause = ((placed as Filter.All).filters.last() as Filter.AnyOf).filters.single()
        assertEquals("whatever case the slug was typed in", Filter.InWorkspace("here-napkin", "napkin-studio/Napkin"), clause)
        assertEquals(emptyList<Filter.InWorkspace>(), f.workspacesAbsent(here))
    }

    @Test
    fun `an id that is open here is believed, slug or no slug`() {
        val f = Filter.Not(Filter.InWorkspace("here-notes", "renamed/since"))
        assertEquals(f, f.inPlaces(here))
        assertEquals(Filter.InWorkspace(""), Filter.InWorkspace("").inPlaces(here))
    }

    @Test
    fun `what cannot be placed is left as it is and reported once`() {
        val gone = Filter.InWorkspace("other-phone-2", "someone/else")
        val nameless = Filter.InWorkspace("other-phone-3")
        val f = Filter.All(listOf(Filter.AnyOf(listOf(gone, nameless, Filter.InWorkspace("here-notes"))), Filter.Not(gone)))
        assertEquals(f, f.inPlaces(here))
        assertEquals(listOf(gone, nameless), f.workspacesAbsent(here))
    }

    /** The whole way down: tasks in a repository are found by a rule written with another phone's id for it. */
    @Test
    fun `the tasks come back`() {
        IndexDb(ZoneId.of("Europe/Dublin")).use { db ->
            db.list("inbox")
            db.list("n", workspace = "here-napkin")
            db.task("mine")
            db.task("napkin", parent = "n", workspace = "here-napkin")
            val now = LocalDateTime.of(2026, 12, 16, 10, 0)
            val rule = parseFilter(scoped("""{"kind":"in_workspace","workspaceId":"other-phone-1","slug":"Napkin-Studio/napkin"}"""))
            assertEquals("as it was: nothing", emptyList<String>(), db.ask(rule, now))
            assertEquals(listOf("napkin"), db.ask(rule.inPlaces(here), now))
        }
    }

    // ---- saying so ----

    @Test
    fun `a workspace known by name is simply not here`() {
        assertEquals(emptyList<String>(), absenceNotes(emptyList()))
        assertEquals(
            listOf("someone/else isn't on this device — tasks from it aren't shown here."),
            absenceNotes(listOf(Filter.InWorkspace("x", "someone/else"))),
        )
        assertEquals(
            listOf("a/b, c/d aren't on this device — tasks from them aren't shown here."),
            absenceNotes(listOf(Filter.InWorkspace("x", "a/b"), Filter.InWorkspace("y", "c/d"))),
        )
    }

    /** The owner's "Napkin Prod": two ids from another install, no names. One sentence, not "an unknown workspace" twice. */
    @Test
    fun `a workspace known only by another phone's id is said plainly, once`() {
        val old = parseFilter(scoped("""{"kind":"in_workspace","workspaceId":"93c907a5"}""", """{"kind":"in_workspace","workspaceId":"0b1e44d2"}"""))
        assertEquals(
            listOf("This view was made on another device and names 2 workspaces by ids this phone doesn't use. Open the rules and pick the workspaces again."),
            absenceNotes(old.workspacesAbsent(here)),
        )
        assertEquals(
            listOf("This view was made on another device and names a workspace by an id this phone doesn't use. Open the rules and pick the workspace again."),
            absenceNotes(listOf(Filter.InWorkspace("93c907a5"))),
        )
    }

    @Test
    fun `an any-of on the pill says what it is, in the right number`() {
        val names = mapOf("here-napkin" to "Napkin", "here-notes" to "Notes")
        fun say(vararg f: Filter) = Filter.AnyOf(f.toList()).summary { names[it.workspaceId] ?: it.slug }
        assertEquals("one clause is described as itself", null, say(Filter.InWorkspace("here-napkin")))
        assertEquals("from Napkin or Notes", say(Filter.InWorkspace("here-napkin"), Filter.InWorkspace("here-notes")))
        assertEquals("from 2 workspaces", say(Filter.InWorkspace("here-napkin"), Filter.InWorkspace("nowhere")))
        assertEquals("from 3 workspaces", say(Filter.InWorkspace("here-napkin"), Filter.InWorkspace("here-notes"), Filter.InWorkspace("")))
        assertEquals("any of 2 labels", say(Filter.HasLabel("a"), Filter.HasLabel("b")))
        assertEquals("in 2 lists", say(Filter.InList("a"), Filter.InList("b")))
        assertEquals("any of 2 conditions", say(Filter.Done(true), Filter.InProgress(true)))
    }
}
