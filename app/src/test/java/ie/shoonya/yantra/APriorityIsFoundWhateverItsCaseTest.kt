package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.db.PropertyDefEntity
import ie.shoonya.yantra.data.db.PropertyKind
import ie.shoonya.yantra.data.db.PropertyValueEntity
import ie.shoonya.yantra.data.filter.Filter
import ie.shoonya.yantra.data.filter.FilterCompiler
import ie.shoonya.yantra.data.filter.FilterJson
import ie.shoonya.yantra.data.filter.Op
import ie.shoonya.yantra.data.repo.SelectConfig
import ie.shoonya.yantra.data.repo.SelectOption
import ie.shoonya.yantra.ui.components.chipFor
import ie.shoonya.yantra.ui.components.toStoredValue
import ie.shoonya.yantra.ui.components.selectOptionColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `!high` and `!High` are one priority, and `@Sai` and `@sai` are one person.
 *
 * The files are plain Markdown meant to be edited by hand and by other clients, and the format's
 * own examples write `!high`. The index keeps the text as written, and the readers compared it
 * exactly: a smart list's `Priority = High` was a SQL `=`, the row looked its colour up by option
 * name, the widget by a map key. So a task tagged in lower case sat in its file looking
 * prioritised and was invisible to every one of them — a filter that matched less than it said,
 * and a row with no crimson enclosure around it. The index is left lossless (a page still survives
 * the trip through it unchanged); the readers stopped caring about case.
 */
class APriorityIsFoundWhateverItsCaseTest {

    private val high = 0xFFFF4A1FL

    private val priorityDef = PropertyDefEntity(
        id = BuiltIns.PRIORITY_DEF_ID, name = BuiltIns.PRIORITY_NAME, kind = PropertyKind.SELECT,
        config = FilterJson.encodeToString(
            SelectConfig.serializer(),
            SelectConfig(listOf(SelectOption("High", high), SelectOption("Medium", 0xFFE0A83EL), SelectOption("Low", null))),
        ),
        isBuiltIn = true, createdAt = 0, updatedAt = 0,
    )

    private fun value(text: String) = PropertyValueEntity(
        nodeId = "t1", defId = BuiltIns.PRIORITY_DEF_ID, vText = text, updatedAt = 0,
    )

    // ---- the filter ----

    @Test
    fun `text equality compiles to a comparison that ignores case`() {
        val q = FilterCompiler.compile(
            null, Filter.Prop(defId = BuiltIns.PRIORITY_DEF_ID, op = Op.EQ, text = "High"),
        )
        assertTrue(q.sql, q.sql.contains("pv.v_text = ? COLLATE NOCASE"))
        assertEquals(q.sql.count { it == '?' }, q.args.size)
    }

    @Test
    fun `so does is-not`() {
        val q = FilterCompiler.compile(
            null, Filter.Prop(defId = BuiltIns.PRIORITY_DEF_ID, op = Op.NEQ, text = "High"),
        )
        assertTrue(q.sql, q.sql.contains("pv.v_text <> ? COLLATE NOCASE"))
    }

    @Test
    fun `numbers and dates are not given a collation`() {
        val n = FilterCompiler.compile(null, Filter.Prop(defId = "n", op = Op.EQ, number = 3.0))
        val d = FilterCompiler.compile(null, Filter.Prop(defId = "d", op = Op.LTE, date = 5L))
        assertFalse(n.sql.contains("NOCASE"))
        assertFalse(d.sql.contains("NOCASE"))
    }

    // ---- the row ----

    @Test
    fun `a lower-case priority draws as the option it names`() {
        val chip = chipFor(priorityDef, value("high"))!!
        assertEquals("High", chip.label)
        assertNotNull("no colour: the row would have no priority enclosure", chip.color)
        assertEquals(high, chip.color!!.toStoredValue())
        assertTrue(chip.isPriority)
    }

    @Test
    fun `a canonical one is unchanged`() {
        assertEquals("High", chipFor(priorityDef, value("High"))!!.label)
    }

    @Test
    fun `a word that is none of the options is shown as written, with no colour`() {
        val chip = chipFor(priorityDef, value("urgent"))!!
        assertEquals("urgent", chip.label)
        assertNull(chip.color)
    }

    @Test
    fun `an option's colour is found whatever case it is asked for in`() {
        assertNotNull(selectOptionColor(priorityDef, "high"))
        assertNotNull(selectOptionColor(priorityDef, "High"))
    }
}
