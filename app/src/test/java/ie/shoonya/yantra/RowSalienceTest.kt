package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.filter.Field
import ie.shoonya.yantra.data.filter.Filter
import ie.shoonya.yantra.data.filter.Op
import ie.shoonya.yantra.data.filter.DateRel
import ie.shoonya.yantra.data.filter.Salience
import ie.shoonya.yantra.data.filter.ViewContext
import ie.shoonya.yantra.data.sync.Credentials
import ie.shoonya.yantra.ui.components.ChipData
import ie.shoonya.yantra.ui.components.ChipStatus
import ie.shoonya.yantra.ui.components.spineHue
import ie.shoonya.yantra.ui.smart.Origin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a row's edge says once the grammar has spoken. What its line says is [RowMetaTest]'s.
 */
class RowSalienceTest {

    private val WS = "ws-a"

    private fun grammarFor(filter: Filter?, single: Boolean = false) =
        Salience.grammar(ViewContext(filter, single))

    /** A plain list page: no rule at all, so every field is Free. */
    private val listPage = grammarFor(null)

    /** Today, as the app seeds it. */
    private val today = grammarFor(
        Filter.All(
            listOf(
                Filter.AnyOf(
                    listOf(
                        Filter.Prop(BuiltIns.DUE_DEF_ID, Op.LTE, dateRel = DateRel.TODAY_END),
                        Filter.Prop(BuiltIns.DEADLINE_DEF_ID, Op.LTE, dateRel = DateRel.TODAY_END),
                    )
                ),
            )
        )
    )

    /**
     * Today as this device actually seeds it: one `due ≤ today`, not an OR of two dates.
     *
     * It matters because it ranks the **deadline** into the title slot — the deadline is Free and
     * the due date is only Bounded — which is the case that lost a row its deadline.
     */
    private val dueOnOrBeforeToday = grammarFor(
        Filter.All(
            listOf(Filter.Prop(BuiltIns.DUE_DEF_ID, Op.LTE, dateRel = DateRel.TODAY_END))
        )
    )

    private fun assignee(login: String, status: ChipStatus = ChipStatus.None) = ChipData(
        defId = BuiltIns.ASSIGNEE_DEF_ID,
        label = if (status == ChipStatus.Warn) "@$login · no access" else "@$login",
        color = null,
        status = status,
        raw = login,
    )

    private fun date(defId: String, label: String, status: ChipStatus = ChipStatus.None) =
        ChipData(defId = defId, label = label, color = null, status = status)

    private fun tag(id: String) =
        ChipData(defId = id, label = id, color = null, isLabel = true)

    @Test
    fun `a page never draws a stripe`() {
        val withSpine = grammarFor(Filter.AnyOf(listOf(Filter.InWorkspace("a"), Filter.InWorkspace("b"))))
        assertEquals(Field.Workspace, withSpine.spine)
        // `origin` is null on every node page, so the second gate closes on its own.
        assertNull(spineHue(withSpine, origin = null))

        val origin = Origin(list = "L", listHue = null, workspace = null, workspaceHue = 7L)
        assertEquals(7L, spineHue(withSpine, origin))
        // One repository open: the engine pins the workspace and the stripe goes, hue or no hue.
        assertNull(spineHue(grammarFor(null, single = true), origin))
    }
}
