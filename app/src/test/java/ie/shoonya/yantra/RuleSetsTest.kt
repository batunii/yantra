package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.filter.DateOp
import ie.shoonya.yantra.data.filter.DayRef
import ie.shoonya.yantra.data.filter.Filter
import ie.shoonya.yantra.data.filter.Line
import ie.shoonya.yantra.data.filter.Match
import ie.shoonya.yantra.data.filter.Pick
import ie.shoonya.yantra.data.filter.PriorityOp
import ie.shoonya.yantra.data.filter.RuleForm
import ie.shoonya.yantra.data.filter.RuleNames
import ie.shoonya.yantra.data.filter.Show
import ie.shoonya.yantra.data.filter.Span
import ie.shoonya.yantra.data.filter.WhenPreset
import ie.shoonya.yantra.data.filter.Who
import ie.shoonya.yantra.data.filter.chipWords
import ie.shoonya.yantra.data.filter.ruleWords
import ie.shoonya.yantra.data.filter.toSets
import ie.shoonya.yantra.data.filter.withSets
import ie.shoonya.yantra.data.filter.QueryContext
import ie.shoonya.yantra.data.filter.QueryResult
import ie.shoonya.yantra.data.filter.readRule
import ie.shoonya.yantra.data.filter.ruleBrief
import ie.shoonya.yantra.data.filter.ruleText
import ie.shoonya.yantra.data.filter.SubtaskOp
import ie.shoonya.yantra.data.filter.TimeOp
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

/**
 * The chip builder reads a rule as sets and writes sets back. That is the one place it could change
 * what a saved rule matches, so the property held here is RuleForm's own: read, then write straight
 * back, and the stored filter is the same.
 */
class RuleSetsTest {

    private val saving = RuleForm.Saving(now = 1_798_588_800_000, zone = ZoneId.of("Europe/Dublin"), me = "batunii")

    private val overdue = Line.Date(BuiltIns.DUE_DEF_ID, DateOp.OVERDUE)
    private val week = Line.Date(BuiltIns.DUE_DEF_ID, DateOp.IN, span = Span.THIS_WEEK)
    private val high = Line.Priority(PriorityOp.IS, listOf("High"))
    private val bug = Line.Labels(Pick.ANY, listOf("bug"))
    private val notSomeday = Line.Labels(Pick.NONE, listOf("someday"))
    private val mine = Line.Assignee(Who.ME)
    private val started = Line.Started(true)

    private fun roundTrip(form: RuleForm) =
        assertEquals(form.toFilter(saving), form.withSets(form.toSets()).toFilter(saving))

    @Test fun `a plain rule is one set and writes back unchanged`() {
        val form = RuleForm(lines = listOf(week, high, bug))
        assertEquals(listOf(listOf(week, high, bug)), form.toSets())
        roundTrip(form)
    }

    @Test fun `an any-of rule of groups is one set per group`() {
        val form = RuleForm(match = Match.ANY, lines = listOf(Line.Group(listOf(overdue, notSomeday)), Line.Group(listOf(high, week, mine))))
        assertEquals(listOf(listOf(overdue, notSomeday), listOf(high, week, mine)), form.toSets())
        roundTrip(form)
    }

    @Test fun `Today's shape, an any-of of single lines, is one set per line`() {
        val deadline = Line.Date(BuiltIns.DEADLINE_DEF_ID, DateOp.ON_OR_BEFORE, DayRef.TODAY)
        val due = Line.Date(BuiltIns.DUE_DEF_ID, DateOp.ON_OR_BEFORE, DayRef.TODAY)
        val form = RuleForm(match = Match.ANY, lines = listOf(due, deadline))
        assertEquals(listOf(listOf(due), listOf(deadline)), form.toSets())
        roundTrip(form)
    }

    @Test fun `a group inside a plain rule stays one chip`() {
        val form = RuleForm(lines = listOf(bug, Line.Group(listOf(overdue, started))))
        assertEquals(1, form.toSets().size)
        roundTrip(form)
    }

    @Test fun `two sets are written as an or of ands`() {
        val written = RuleForm(show = Show.OPEN).withSets(listOf(listOf(overdue, notSomeday), listOf(high, mine))).toFilter(saving)
        val parts = (written as Filter.All).filters
        val or = parts.single { it is Filter.AnyOf } as Filter.AnyOf
        assertEquals(2, or.filters.size)
        assert(or.filters.all { it is Filter.All })
    }

    @Test fun `a lone or-chip moved beside another set still means or`() {
        // One set holding the chip "overdue or started", then a second set added.
        val orChip = Line.Group(listOf(overdue, started))
        val before = RuleForm(lines = listOf(orChip)).toFilter(saving)
        val after = RuleForm().withSets(listOf(listOf(orChip), listOf(high))).toFilter(saving)
        val orArm = ((after as Filter.All).filters.single { it is Filter.AnyOf } as Filter.AnyOf).filters.first()
        // The first arm is the chip's own OR, not an AND of its two lines.
        assertEquals((before as Filter.All).filters.last(), orArm)
    }

    @Test fun `empty sets are dropped and one set left is plain again`() {
        val form = RuleForm().withSets(listOf(listOf(bug), emptyList()))
        assertEquals(Match.ALL, form.match)
        assertEquals(listOf(bug), form.lines)
    }

    @Test fun `chips say it shortly`() {
        val names = object : RuleNames {
            override fun label(id: String) = id
            override fun list(id: String) = if (id == "l1") "Inbox" else null
        }
        assertEquals("Due this week", week.chipWords(names))
        assertEquals("Overdue", overdue.chipWords(names))
        assertEquals("Not #someday", notSomeday.chipWords(names))
        assertEquals("#bug and #ui", Line.Labels(Pick.ALL, listOf("bug", "ui")).chipWords(names))
        assertEquals("Not Low", Line.Priority(PriorityOp.IS_NOT, listOf("Low")).chipWords(names))
        assertEquals("Not in Inbox", Line.Lists(Pick.NONE, listOf("l1")).chipWords(names))
        assertEquals("Assigned to me", mine.chipWords(names))
    }

    @Test fun `the rule in quick-add words`() {
        val names = object : RuleNames {
            override fun label(id: String) = id
            override fun list(id: String) = null
        }
        val one = ruleWords(Show.OPEN, listOf(listOf(week, Line.Priority(PriorityOp.IS, listOf("High", "Medium")), bug)), names)
        assertEquals("is:open due:week !high,medium #bug", one.joinToString(" ") { it.text })
        val two = ruleWords(Show.OPEN, listOf(listOf(overdue, notSomeday), listOf(high, week, mine)), names)
        assertEquals("is:open ( overdue -#someday ) OR ( !high due:week @me )", two.joinToString(" ") { it.text })
    }

    @Test fun `presets are recognised and custom dates are not`() {
        assertEquals(WhenPreset.THIS_WEEK, WhenPreset.of(week))
        assertEquals(WhenPreset.TODAY, WhenPreset.of(Line.Date(BuiltIns.DUE_DEF_ID, DateOp.ON, DayRef.TODAY)))
        assertEquals(null, WhenPreset.of(Line.Date(BuiltIns.DUE_DEF_ID, DateOp.BEFORE, DayRef.days(3))))
    }

    // ---- typing: what the readout writes reads back to the same chips ----

    private val tagNames = mapOf("bug" to "bug", "someday" to "someday", "l-ui" to "user interface")
    private val listNames = mapOf("l1" to "Inbox", "l2" to "Napkin OS")
    private val names = object : RuleNames {
        override fun label(id: String) = tagNames[id]
        override fun list(id: String) = listNames[id]
    }
    private val context = QueryContext(
        label = { tag -> tagNames.entries.firstOrNull { it.value.filterNot(Char::isWhitespace).equals(tag, true) }?.key },
        list = { n -> listNames.entries.firstOrNull { it.value.filterNot(Char::isWhitespace).equals(n, true) }?.key },
        priority = { p -> listOf("High", "Medium", "Low").firstOrNull { it.equals(p, true) } },
    )

    private fun typedBack(show: Show, sets: List<List<Line>>) {
        val text = ruleText(ruleWords(show, sets, names))
        assertEquals(text, QueryResult.Read(show, sets), readRule(text, context))
    }

    @Test fun `every kind of chip types back as itself`() {
        typedBack(Show.OPEN, listOf(listOf(week, Line.Priority(PriorityOp.IS, listOf("High", "Medium")), bug)))
        typedBack(Show.OPEN, listOf(listOf(overdue, notSomeday), listOf(high, week, mine)))
        typedBack(Show.DONE, listOf(listOf(Line.Labels(Pick.ALL, listOf("bug", "l-ui")), Line.Lists(Pick.NONE, listOf("l2")))))
        typedBack(Show.ALL, listOf(listOf(
            Line.Date(BuiltIns.DEADLINE_DEF_ID, DateOp.ON_OR_BEFORE, DayRef.days(3)),
            Line.Assignee(Who.PERSON, "saieeshward", not = true),
            Line.Title("photo"),
            Line.Subtasks(SubtaskOp.HAS_NONE),
            Line.Time(TimeOp.AT_LEAST, 90),
            Line.Priority(PriorityOp.IS_NOT, listOf("Low")),
        )))
        typedBack(Show.OPEN, listOf(listOf(Line.Date(BuiltIns.DUE_DEF_ID, DateOp.BETWEEN, DayRef.TODAY, DayRef.weekday(java.time.DayOfWeek.FRIDAY)))))
        typedBack(Show.OPEN, listOf(listOf(Line.Date(BuiltIns.DUE_DEF_ID, DateOp.ON, DayRef.on(java.time.LocalDate.of(2027, 1, 15))))))
        // An or-chip inside one set.
        typedBack(Show.OPEN, listOf(listOf(bug, Line.Group(listOf(overdue, started)))))
    }

    @Test fun `typing by hand is forgiving about case and brackets`() {
        val read = readRule("is:open overdue OR !HIGH due:week", context) as QueryResult.Read
        assertEquals(listOf(listOf(overdue), listOf(high, week)), read.sets)
        assertEquals(Show.OPEN, read.show)
        assertEquals(listOf(listOf(Line.Lists(Pick.ANY, listOf("l2")))), (readRule("~napkinos", context) as QueryResult.Read).sets)
    }

    @Test fun `wrong words say why and change nothing`() {
        fun why(text: String) = (readRule(text, context) as QueryResult.Wrong).why
        assertEquals("There is no label called #nope.", why("#nope"))
        assert(why("due:week OR").contains("OR needs"))
        assert(why("(overdue").contains("never closed"))
        assert(why("banana").contains("isn't a word"))
        assert(why("due:someday-maybe").contains("isn't a day"))
    }

    @Test fun `the line over a list's name uses the chips' words`() {
        assertEquals("Due this week · High · #bug", ruleBrief(Show.OPEN, listOf(listOf(week, high, bug)), names))
        assertEquals(
            "Either due today or earlier, or deadline today or earlier",
            ruleBrief(Show.OPEN, listOf(
                listOf(Line.Date(BuiltIns.DUE_DEF_ID, DateOp.ON_OR_BEFORE, DayRef.TODAY)),
                listOf(Line.Date(BuiltIns.DEADLINE_DEF_ID, DateOp.ON_OR_BEFORE, DayRef.TODAY)),
            ), names),
        )
        assertEquals("Started · Assigned to me", ruleBrief(Show.STARTED, listOf(listOf(mine)), names))
    }
}
