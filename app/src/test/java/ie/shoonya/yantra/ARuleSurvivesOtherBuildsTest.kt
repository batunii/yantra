package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.filter.DateOp
import ie.shoonya.yantra.data.filter.DateRel
import ie.shoonya.yantra.data.filter.DayRef
import ie.shoonya.yantra.data.filter.DayRel
import ie.shoonya.yantra.data.filter.Filter
import ie.shoonya.yantra.data.filter.FilterJson
import ie.shoonya.yantra.data.filter.Line
import ie.shoonya.yantra.data.filter.Match
import ie.shoonya.yantra.data.filter.Op
import ie.shoonya.yantra.data.filter.Pick
import ie.shoonya.yantra.data.filter.PriorityOp
import ie.shoonya.yantra.data.filter.RuleForm
import ie.shoonya.yantra.data.filter.RuleNames
import ie.shoonya.yantra.data.filter.Show
import ie.shoonya.yantra.data.filter.Span
import ie.shoonya.yantra.data.filter.SubtaskOp
import ie.shoonya.yantra.data.filter.TimeOp
import ie.shoonya.yantra.data.filter.Who
import ie.shoonya.yantra.data.filter.dayWords
import ie.shoonya.yantra.data.filter.hasUnknown
import ie.shoonya.yantra.data.filter.parseFilter
import ie.shoonya.yantra.data.filter.words
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/**
 * A rule is a file, the file syncs, and the phone at the other end may be running last month's
 * build or next month's.
 *
 * Three promises, each with its tests below. A rule written before this build reads as it always
 * did and is written back byte for byte. A rule written by this build contains nothing an older
 * build falls over on — no kind it has never heard of, no comparison with nothing to compare. And
 * a rule from a build newer than this one is shown, kept whole, and never an exception.
 */
class ARuleSurvivesOtherBuildsTest {

    private fun encode(f: Filter) = FilterJson.encodeToString(Filter.serializer(), f)
    private fun decode(s: String) = FilterJson.decodeFromString(Filter.serializer(), s)

    private val dublin = ZoneId.of("Europe/Dublin")
    private val wed = LocalDate.of(2026, 12, 16)
    private val saving = RuleForm.Saving(
        now = wed.atTime(10, 0).atZone(dublin).toInstant().toEpochMilli(), zone = dublin, me = "shrey",
    )

    // ---- 1. what was already on disk ----

    /** Rules exactly as earlier builds wrote them: the seeded Today, and one of each thing the old builder made. */
    private val old = listOf(
        """{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":false},{"kind":"any","filters":[{"kind":"prop","defId":"builtin-due","op":"lte","dateRel":"today_end"},{"kind":"prop","defId":"builtin-deadline","op":"lte","dateRel":"today_end"}]}]}""",
        """{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":false},{"kind":"prop","defId":"builtin-priority","op":"eq","text":"High"}]}""",
        """{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"in_progress","value":true},{"kind":"prop","defId":"builtin-due","op":"lt","dateRel":"today_start"}]}""",
        """{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":true},{"kind":"any","filters":[{"kind":"has_label","labelId":"w:label:work"},{"kind":"has_label","labelId":"w:label:home"}]},{"kind":"not","filter":{"kind":"has_label","labelId":"w:label:someday"}}]}""",
        """{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"any","filters":[{"kind":"in_list","listId":"a"},{"kind":"in_list","listId":"b"}]},{"kind":"in_workspace","workspaceId":"w1"}]}""",
        """{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":false},{"kind":"prop","defId":"builtin-assignee","op":"eq","text":"sai"},{"kind":"prop","defId":"builtin-deadline","op":"is_set"},{"kind":"prop","defId":"builtin-due","op":"not_set"}]}""",
        """{"kind":"all","filters":[{"kind":"prop","defId":"x","op":"gte","number":3.0},{"kind":"prop","defId":"y","op":"eq","bool":true},{"kind":"prop","defId":"builtin-due","op":"gt","date":1700000000000},{"kind":"prop","defId":"builtin-priority","op":"neq","text":"Low"}]}""",
        """{"kind":"done","value":false}""",
    )

    @Test
    fun `an old rule is written back exactly as it was read`() {
        old.forEach { json -> assertEquals(json, encode(decode(json))) }
    }

    @Test
    fun `an old rule reads as the same tree it always did`() {
        assertEquals(
            Filter.All(
                listOf(
                    Filter.Type("task"), Filter.Done(false),
                    Filter.AnyOf(
                        listOf(
                            Filter.Prop(BuiltIns.DUE_DEF_ID, Op.LTE, dateRel = DateRel.TODAY_END),
                            Filter.Prop(BuiltIns.DEADLINE_DEF_ID, Op.LTE, dateRel = DateRel.TODAY_END),
                        )
                    ),
                )
            ),
            decode(old[0]),
        )
        assertEquals(Filter.Done(false), decode(old.last()))
        old.forEach { assertFalse(decode(it).hasUnknown()) }
    }

    /** The builder must not change a rule merely by opening and saving it — the commonest way to damage one. */
    @Test
    fun `opening an old rule in the builder and saving it changes nothing`() {
        // The last two are not builder-shaped (no type clause to begin with); the rest are.
        old.take(6).forEach { json ->
            val form = RuleForm.from(decode(json))
            assertEquals(json, encode(form.toFilter(saving)))
        }
    }

    @Test
    fun `the shipped Today reads as two lines, either of which is enough`() {
        val form = RuleForm.from(decode(old[0]))
        assertEquals(Show.OPEN, form.show)
        assertEquals(Match.ANY, form.match)
        assertEquals(
            listOf(
                Line.Date(BuiltIns.DUE_DEF_ID, DateOp.ON_OR_BEFORE, DayRef.TODAY),
                Line.Date(BuiltIns.DEADLINE_DEF_ID, DateOp.ON_OR_BEFORE, DayRef.TODAY),
            ),
            form.lines,
        )
        assertEquals(listOf("Due", "on or before", "today"), form.lines[0].words())
    }

    @Test
    fun `what the builder cannot draw it keeps, and writes back untouched`() {
        val form = RuleForm.from(decode(old[6]))
        assertTrue(form.lines.all { it is Line.Raw })
        assertEquals(4, form.lines.size)
        // Each still says something a person can read.
        assertEquals(listOf("Priority", "is set, and not", "Low"), form.lines[3].words())
        val back = form.toFilter(saving) as Filter.All
        assertEquals((decode(old[6]) as Filter.All).filters, back.filters.drop(1))
    }

    // ---- 2. what this build writes, as an older build sees it ----

    /** Every kind and every enum value an older build's decoder knows. Anything else threw, on Home. */
    private val oldKinds = setOf("all", "any", "not", "done", "in_progress", "type", "prop", "has_label", "in_workspace", "in_list")
    private val oldOps = setOf("eq", "neq", "lt", "lte", "gt", "gte", "is_set", "not_set")
    private val oldValues = setOf("text", "number", "date", "bool", "dateRel")

    private fun checkOldBuildCanRead(e: kotlinx.serialization.json.JsonElement) {
        val o = e.jsonObject
        val kind = o["kind"]!!.jsonPrimitive.content
        assertTrue("a kind an older build has never seen: $kind", kind in oldKinds)
        when (kind) {
            "all", "any" -> o["filters"]!!.jsonArray.forEach(::checkOldBuildCanRead)
            "not" -> checkOldBuildCanRead(o["filter"]!!)
            "prop" -> {
                val op = o["op"]!!.jsonPrimitive.content
                assertTrue(op in oldOps)
                o["dateRel"]?.let { assertTrue(it.jsonPrimitive.content in setOf("today_start", "today_end")) }
                // The old compiler's `error("… has no value")`.
                if (op != "is_set" && op != "not_set") {
                    assertTrue("a comparison an older build has nothing to compare with: $o", oldValues.any { it in o })
                }
            }
        }
        // `newer` is deliberately not walked: an older build ignores a key it does not know.
    }

    private val everyLine: List<Line> = buildList {
        val due = BuiltIns.DUE_DEF_ID
        DateOp.entries.forEach { op ->
            add(Line.Date(due, op, DayRef.weekday(DayOfWeek.THURSDAY), DayRef.weekday(DayOfWeek.FRIDAY), Span.NEXT_WEEK))
            add(Line.Date(BuiltIns.DEADLINE_DEF_ID, op, DayRef.TODAY, DayRef.days(3), Span.LAST_30))
        }
        listOf(
            DayRef.days(1), DayRef.days(-1), DayRef.days(14), DayRef(DayRel.WEEK_START), DayRef(DayRel.WEEK_END, 1),
            DayRef(DayRel.MONTH_START, 1), DayRef(DayRel.MONTH_END), DayRef.on(LocalDate.of(2027, 1, 9)),
        ).forEach { add(Line.Date(due, DateOp.BEFORE, it)) }
        Span.entries.forEach { add(Line.Date(due, DateOp.IN, span = it)) }
        add(Line.Priority(PriorityOp.IS, listOf("High")))
        add(Line.Priority(PriorityOp.IS, listOf("High", "Low")))
        add(Line.Priority(PriorityOp.AT_LEAST, listOf("High", "Medium")))
        add(Line.Priority(PriorityOp.IS_NOT, listOf("Low")))
        add(Line.Priority(PriorityOp.NONE))
        add(Line.Priority(PriorityOp.ANY))
        Who.entries.forEach { add(Line.Assignee(it, if (it == Who.PERSON) "sai" else "")) }
        add(Line.Assignee(Who.ME, not = true))
        add(Line.Assignee(Who.PERSON, "sai", not = true))
        Pick.entries.forEach { add(Line.Labels(it, listOf("w:label:a", "w:label:b"))) }
        add(Line.Labels(Pick.ANY, listOf("w:label:a")))
        add(Line.Lists(Pick.ANY, listOf("l1")))
        add(Line.Lists(Pick.ANY, listOf("l1", "l2")))
        add(Line.Lists(Pick.NONE, listOf("l1")))
        add(Line.Lists(Pick.NONE, listOf("l1", "l2")))
        add(Line.Title("invoice"))
        add(Line.Title("invoice", not = true))
        SubtaskOp.entries.forEach { add(Line.Subtasks(it)) }
        add(Line.Time(TimeOp.SOME)); add(Line.Time(TimeOp.NONE))
        add(Line.Time(TimeOp.AT_LEAST, 90)); add(Line.Time(TimeOp.LESS_THAN, 15))
        add(Line.Started(true)); add(Line.Started(false))
        add(Line.Group(listOf(Line.Priority(PriorityOp.IS, listOf("High")), Line.Date(due, DateOp.OVERDUE))))
        add(Line.Group(listOf(Line.Title("x"), Line.Labels(Pick.NONE, listOf("w:label:a")))))
    }

    @Test
    fun `nothing the builder can write is something an older build falls over on`() {
        everyLine.forEach { line ->
            Match.entries.forEach { match ->
                val json = encode(RuleForm(Show.OPEN, setOf("w1", "w2"), match, listOf(line, Line.Started(true))).toFilter(saving))
                checkOldBuildCanRead(Json.parseToJsonElement(json))
            }
        }
        // Nobody signed in is the case that used to leave a comparison with no value.
        val nobody = encode(RuleForm(lines = listOf(Line.Assignee(Who.ME))).toFilter(saving.copy(me = null)))
        checkOldBuildCanRead(Json.parseToJsonElement(nobody))
    }

    /** Every line, through the tree, through JSON, back through the tree, and back to the same line. */
    @Test
    fun `every line the builder can make comes back as itself`() {
        everyLine.forEach { line ->
            Match.entries.forEach { match ->
                val form = RuleForm(Show.OPEN, setOf("w1"), match, listOf(line, Line.Subtasks(SubtaskOp.IS_NOT_ONE)))
                val json = encode(form.toFilter(saving))
                val back = RuleForm.from(decode(json))
                assertEquals("$match · $line\n$json", normal(form), back)
                assertEquals("written twice is written the same", json, encode(back.toFilter(saving)))
            }
        }
    }

    /** What a line is allowed to turn into: the fields its operator does not use are not stored. */
    private fun normal(form: RuleForm) = form.copy(lines = form.lines.map(::normal))
    private fun normal(line: Line): Line = when (line) {
        is Line.Date -> when (line.op) {
            DateOp.BETWEEN -> line.copy(span = Span.THIS_WEEK)
            DateOp.IN -> Line.Date(line.defId, DateOp.IN, span = line.span)
            // "Before today" and "overdue" are one clause; it reads back under the plainer name.
            DateOp.BEFORE -> if (line.day == DayRef.TODAY) Line.Date(line.defId, DateOp.OVERDUE) else Line.Date(line.defId, line.op, line.day)
            else -> if (line.op.days == 1) Line.Date(line.defId, line.op, line.day) else Line.Date(line.defId, line.op)
        }
        is Line.Assignee -> if (line.who == Who.ME || line.who == Who.PERSON) line else line.copy(not = false)
        is Line.Time -> if (line.op == TimeOp.SOME || line.op == TimeOp.NONE) Line.Time(line.op) else line
        is Line.Group -> Line.Group(line.lines.map(::normal))
        else -> line
    }

    @Test
    fun `a day that moves is saved beside the instant an older build will use`() {
        val f = Filter.Prop.onDay(BuiltIns.DUE_DEF_ID, Op.LT, DayRef.weekday(DayOfWeek.FRIDAY), saving.now, dublin)
        val friday = LocalDate.of(2026, 12, 18).atStartOfDay(dublin).toInstant().toEpochMilli()
        assertEquals(
            """{"kind":"prop","defId":"builtin-due","op":"lt","date":$friday,"day":{"rel":"weekday","n":5}}""",
            encode(f),
        )
        // On or before: the day's last instant, so an older build includes Friday at 23:30 too.
        val lte = Filter.Prop.onDay(BuiltIns.DUE_DEF_ID, Op.LTE, DayRef.weekday(DayOfWeek.FRIDAY), saving.now, dublin)
        assertEquals(LocalDate.of(2026, 12, 19).atStartOfDay(dublin).toInstant().toEpochMilli() - 1, lte.date)
        // Today needs no new word at all: older builds have always had one, and theirs moves.
        assertEquals(
            """{"kind":"prop","defId":"builtin-due","op":"lte","dateRel":"today_end"}""",
            encode(Filter.Prop.onDay(BuiltIns.DUE_DEF_ID, Op.LTE, DayRef.TODAY, saving.now, dublin)),
        )
        assertEquals(
            """{"kind":"prop","defId":"builtin-due","op":"gte","date":${LocalDate.of(2027, 1, 9).atStartOfDay(dublin).toInstant().toEpochMilli()},"day":{"date":"2027-01-09"}}""",
            encode(Filter.Prop.onDay(BuiltIns.DUE_DEF_ID, Op.GTE, DayRef.on(LocalDate.of(2027, 1, 9)), saving.now, dublin)),
        )
    }

    @Test
    fun `me is saved beside the login it was`() {
        assertEquals(
            """{"kind":"prop","defId":"builtin-assignee","op":"eq","text":"shrey","me":true}""",
            encode(Filter.Prop.assignedToMe(BuiltIns.ASSIGNEE_DEF_ID, "shrey")),
        )
    }

    /**
     * A kind older builds have never heard of travels inside one they have: an empty all-of, which
     * to them is no condition. They show more than the rule asks for; they do not crash.
     */
    @Test
    fun `a new kind is carried inside an old one`() {
        val wrapped = mapOf(
            Filter.Title("invoice") to """{"kind":"all","filters":[],"newer":{"kind":"title","contains":"invoice"}}""",
            Filter.Title("invoice", not = true) to """{"kind":"all","filters":[],"newer":{"kind":"title","contains":"invoice","not":true}}""",
            Filter.HasSubtasks(true) to """{"kind":"all","filters":[],"newer":{"kind":"has_subtasks","value":true}}""",
            Filter.IsSubtask(false) to """{"kind":"all","filters":[],"newer":{"kind":"is_subtask","value":false}}""",
            Filter.TimeSpent(Op.GTE, 90) to """{"kind":"all","filters":[],"newer":{"kind":"time_spent","op":"gte","minutes":90}}""",
        )
        wrapped.forEach { (filter, json) ->
            assertEquals(json, encode(filter))
            assertEquals(filter, decode(json))
            // Written bare — by hand, or by some later build that has stopped wrapping — it still reads.
            val bare = Json.parseToJsonElement(json).jsonObject["newer"].toString()
            assertEquals(filter, decode(bare))
        }
        // A real empty all-of is still an empty all-of.
        assertEquals(Filter.All(emptyList()), decode("""{"kind":"all","filters":[]}"""))
    }

    // ---- 3. what a newer build writes, as this one sees it ----

    @Test
    fun `a clause from a newer build is kept whole and matched as no condition`() {
        val json = """{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"estimate","op":"gte","minutes":30,"deep":{"a":[1,2]}},{"kind":"all","filters":[],"newer":{"kind":"mood","is":"grim"}},{"kind":"prop","defId":"builtin-due","op":"sometime_soon"},{"kind":"done","value":false}]}"""
        val f = decode(json)
        assertTrue(f.hasUnknown())
        assertEquals("not one byte of it lost", json, encode(f))
        val form = RuleForm.from(f)
        assertEquals(Show.OPEN, form.show)
        assertEquals(3, form.lines.size)
        assertEquals(listOf("A condition", "from a newer Yantra"), form.lines[0].words())
        // Saved from the builder, the clauses it could not read are still there.
        val saved = encode(form.toFilter(saving))
        assertTrue(""""kind":"estimate","op":"gte","minutes":30,"deep":{"a":[1,2]}""" in saved)
        assertTrue(""""newer":{"kind":"mood","is":"grim"}""" in saved)
        assertTrue(""""op":"sometime_soon"""" in saved)
    }

    @Test
    fun `a file that is not a rule at all is not an exception`() {
        listOf("", "{", "[]", "null", "42", """{"filters":[]}""", """{"kind":"all"}""", """{"kind":7}""").forEach { junk ->
            val f = parseFilter(junk)
            assertTrue(junk, f.hasUnknown())
            // Still only tasks: an unreadable rule must not become "every row there is".
            assertEquals(Filter.Type("task"), (f as Filter.All).filters.first())
        }
        assertEquals(Filter.Done(true), parseFilter("""{"kind":"done","value":true}"""))
    }

    // ---- the words ----

    @Test
    fun `a line reads as a sentence`() {
        val names = object : RuleNames {
            override fun label(id: String) = mapOf("a" to "work", "b" to "home")[id]
            override fun list(id: String) = mapOf("l" to "Errands")[id]
        }
        fun say(line: Line) = line.words(names).joinToString(" · ")
        val due = BuiltIns.DUE_DEF_ID
        assertEquals("Due · before · Friday", say(Line.Date(due, DateOp.BEFORE, DayRef.weekday(DayOfWeek.FRIDAY))))
        assertEquals("Due · between · Thursday and Friday", say(Line.Date(due, DateOp.BETWEEN, DayRef.weekday(DayOfWeek.THURSDAY), DayRef.weekday(DayOfWeek.FRIDAY))))
        assertEquals("Deadline · in · next week", say(Line.Date(BuiltIns.DEADLINE_DEF_ID, DateOp.IN, span = Span.NEXT_WEEK)))
        assertEquals("Due · overdue", say(Line.Date(due, DateOp.OVERDUE)))
        assertEquals("Due · has no date", say(Line.Date(due, DateOp.NO_DATE)))
        assertEquals("Label · any of · work, home", say(Line.Labels(Pick.ANY, listOf("a", "b"))))
        assertEquals("Label · none of · work, a deleted label", say(Line.Labels(Pick.NONE, listOf("a", "gone"))))
        assertEquals("Label · any of · …", say(Line.Labels(Pick.ANY)))
        assertEquals("List · is · Errands", say(Line.Lists(Pick.ANY, listOf("l"))))
        assertEquals("Priority · at least · Medium", say(Line.Priority(PriorityOp.AT_LEAST, listOf("High", "Medium"))))
        assertEquals("Priority · none", say(Line.Priority(PriorityOp.NONE)))
        assertEquals("Assignee · is · me", say(Line.Assignee(Who.ME)))
        assertEquals("Assignee · is not · sai", say(Line.Assignee(Who.PERSON, "sai", not = true)))
        assertEquals("Title · contains · invoice", say(Line.Title("invoice")))
        assertEquals("Subtasks · has no", say(Line.Subtasks(SubtaskOp.HAS_NONE)))
        assertEquals("Time spent · at least · 1 h 30 min", say(Line.Time(TimeOp.AT_LEAST, 90)))
        assertEquals("Status · is · started", say(Line.Started()))

        assertEquals("tomorrow", dayWords(DayRef.days(1)))
        assertEquals("3 days ago", dayWords(DayRef.days(-3)))
        assertEquals("in 10 days", dayWords(DayRef.days(10)))
        assertEquals("the end of next week", dayWords(DayRef(DayRel.WEEK_END, 1)))
        assertEquals("the start of this month", dayWords(DayRef(DayRel.MONTH_START)))
        assertEquals("9 Jan 2027", dayWords(DayRef.on(LocalDate.of(2027, 1, 9))))
    }

    // ---- editing ----

    @Test
    fun `lines are added, changed and removed where they are`() {
        var form = RuleForm()
        val (a, at) = form.add(Line.Title("x"))
        assertEquals(listOf(0), at)
        val (b, groupAt) = a.add(Line.Group(listOf(Line.Started())))
        val (c, inside) = b.add(Line.Priority(PriorityOp.NONE), group = groupAt.single())
        assertEquals(listOf(1, 1), inside)
        assertEquals(Line.Priority(PriorityOp.NONE), c.lineAt(inside))
        form = c.replace(inside, Line.Priority(PriorityOp.ANY))
        assertEquals(Line.Priority(PriorityOp.ANY), form.lineAt(listOf(1, 1)))
        form = form.remove(listOf(1, 0)).remove(listOf(1, 0))
        assertEquals("a group emptied goes with its last line", listOf<Line>(Line.Title("x")), form.lines)
        assertEquals(form, form.remove(listOf(7)))
    }

    @Test
    fun `at least reads back by the workspace's own order of priorities`() {
        val f = RuleForm(lines = listOf(Line.Priority(PriorityOp.AT_LEAST, listOf("Urgent", "High")))).toFilter(saving)
        assertEquals(PriorityOp.AT_LEAST, (RuleForm.from(f, listOf("Urgent", "High", "Low")).lines.single() as Line.Priority).op)
        // By the default order those two are not the top of anything; it is still the same rule, said as a plain "is".
        assertEquals(PriorityOp.IS, (RuleForm.from(f).lines.single() as Line.Priority).op)
    }
}
