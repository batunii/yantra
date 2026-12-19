package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.filter.DateOp
import ie.shoonya.yantra.data.filter.DayRef
import ie.shoonya.yantra.data.filter.DayRel
import ie.shoonya.yantra.data.filter.Filter
import ie.shoonya.yantra.data.filter.Line
import ie.shoonya.yantra.data.filter.Match
import ie.shoonya.yantra.data.filter.Op
import ie.shoonya.yantra.data.filter.Pick
import ie.shoonya.yantra.data.filter.PriorityOp
import ie.shoonya.yantra.data.filter.RuleForm
import ie.shoonya.yantra.data.filter.Show
import ie.shoonya.yantra.data.filter.Span
import ie.shoonya.yantra.data.filter.SubtaskOp
import ie.shoonya.yantra.data.filter.TimeOp
import ie.shoonya.yantra.data.filter.Viewer
import ie.shoonya.yantra.data.filter.Who
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/**
 * What a rule returns, asked of a real SQLite holding the real tables.
 *
 * Every other test of the compiler reads the SQL it wrote. That says what the query looks like and
 * nothing about which tasks come back, and the ways a date filter goes wrong are all of the second
 * kind: a task due at 23:30 that "before tomorrow" leaves out, an all-day date that falls on the
 * wrong side of midnight in another zone, a week that starts on Sunday. So these put tasks in and
 * count what comes out.
 *
 * "Now" is Wednesday 16 December 2026, 10:00, in Dublin unless a test says otherwise.
 */
class ARuleAnswersWhatItSaysTest {

    private val dublin = ZoneId.of("Europe/Dublin")
    private val wed = LocalDate.of(2026, 12, 16)
    private val now = wed.atTime(10, 0)
    private var db = IndexDb(dublin)

    @After fun close() = db.close()

    private val due = BuiltIns.DUE_DEF_ID
    private fun day(n: Int) = wed.plusDays(n.toLong())
    private fun on(op: Op, ref: DayRef) =
        Filter.Prop.onDay(due, op, ref, now.atZone(db.zone).toInstant().toEpochMilli(), db.zone)

    /** One task per day from last Friday to next Tuesday, all-day, named for its offset from today. */
    private fun aFortnight() {
        db.list("inbox")
        (-5..6).forEach { n -> db.task("d$n"); db.dueOn("d$n", day(n)) }
        db.task("undated")
    }

    private fun days(range: IntRange) = range.map { "d$it" }.sorted()

    // ---- the six comparisons, on a relative day ----

    @Test
    fun `before a day stops at the day before it`() {
        aFortnight()
        assertEquals(days(-5..1), db.ask(on(Op.LT, DayRef.weekday(DayOfWeek.FRIDAY)), now))
    }

    @Test
    fun `on or before a day includes it`() {
        aFortnight()
        assertEquals(days(-5..2), db.ask(on(Op.LTE, DayRef.weekday(DayOfWeek.FRIDAY)), now))
    }

    @Test
    fun `after a day starts the day after it`() {
        aFortnight()
        assertEquals(days(2..6), db.ask(on(Op.GT, DayRef.weekday(DayOfWeek.THURSDAY)), now))
    }

    @Test
    fun `on or after a day includes it`() {
        aFortnight()
        assertEquals(days(1..6), db.ask(on(Op.GTE, DayRef.weekday(DayOfWeek.THURSDAY)), now))
    }

    @Test
    fun `on a day is that day alone, and between is both ends`() {
        aFortnight()
        val form = { line: Line -> RuleForm(Show.ALL, lines = listOf(line)).toFilter(saving()) }
        assertEquals(listOf("d1"), db.ask(form(Line.Date(due, DateOp.ON, DayRef.days(1))), now))
        assertEquals(
            days(1..2),
            db.ask(form(Line.Date(due, DateOp.BETWEEN, DayRef.weekday(DayOfWeek.THURSDAY), DayRef.weekday(DayOfWeek.FRIDAY))), now),
        )
    }

    @Test
    fun `a date has to be there to be compared, and has-none finds the rest`() {
        aFortnight()
        // Asked of tasks, as every smart list is: the list they sit in has no date either.
        assertEquals(listOf("undated"), db.ask(Filter.All(listOf(Filter.Type("task"), Filter.Prop(due, Op.NOT_SET))), now))
        assertEquals(12, db.ask(Filter.Prop(due, Op.IS_SET), now).size)
        // No comparison is true of a task with no date, in either direction.
        assertEquals(false, "undated" in db.ask(on(Op.LT, DayRef.days(100)), now))
        assertEquals(false, "undated" in db.ask(on(Op.GT, DayRef.days(-100)), now))
    }

    /**
     * The owner's own example. At the grain of a day there is nothing after Thursday and also
     * before Friday, and the rule says so by matching nothing rather than by guessing — the range
     * that was probably meant is "between", above.
     */
    @Test
    fun `after Thursday and before Friday can be said, and is empty`() {
        aFortnight()
        val rule = Filter.All(
            listOf(on(Op.GT, DayRef.weekday(DayOfWeek.THURSDAY)), on(Op.LT, DayRef.weekday(DayOfWeek.FRIDAY)))
        )
        assertEquals(emptyList<String>(), db.ask(rule, now))
        // The same pair a day wider each way is a real window: after Wednesday, before Saturday.
        val window = Filter.All(listOf(on(Op.GT, DayRef.TODAY), on(Op.LT, DayRef.weekday(DayOfWeek.SATURDAY))))
        assertEquals(days(1..2), db.ask(window, now))
    }

    // ---- the edges of a day ----

    @Test
    fun `a task due at half eleven tonight is today's, to the last minute`() {
        db.list("inbox")
        db.task("late"); db.dueAt("late", wed.atTime(23, 30))
        db.task("midnight"); db.dueAt("midnight", wed.plusDays(1).atStartOfDay())
        db.task("allday"); db.dueOn("allday", wed)

        assertEquals(listOf("allday", "late"), db.ask(on(Op.LTE, DayRef.TODAY), now))
        assertEquals(listOf("allday", "late"), db.ask(on(Op.LT, DayRef.days(1)), now))
        assertEquals(listOf("midnight"), db.ask(on(Op.GT, DayRef.TODAY), now))
        assertEquals(listOf("allday", "late", "midnight"), db.ask(on(Op.GTE, DayRef.TODAY), now))
        // Not overdue while it is still today — at 23:45 as much as at 10:00.
        val overdue = RuleForm(lines = listOf(Line.Date(due, DateOp.OVERDUE))).toFilter(saving())
        assertEquals(emptyList<String>(), db.ask(overdue, wed.atTime(23, 45)))
        assertEquals(listOf("allday", "late"), db.ask(overdue, wed.plusDays(1).atTime(0, 5)))
    }

    @Test
    fun `an all-day date is on its own day and not the one before`() {
        db.list("inbox")
        db.task("thu"); db.dueOn("thu", day(1))
        // Stored as Thursday's first instant: one millisecond past "on or before Wednesday".
        assertEquals(emptyList<String>(), db.ask(on(Op.LTE, DayRef.TODAY), now))
        assertEquals(listOf("thu"), db.ask(on(Op.GT, DayRef.TODAY), now))
        assertEquals(listOf("thu"), db.ask(on(Op.GTE, DayRef.days(1)), now))
        assertEquals(emptyList<String>(), db.ask(on(Op.LT, DayRef.days(1)), now))
    }

    @Test
    fun `a day is the day it is where the phone is`() {
        db.close()
        db = IndexDb(ZoneId.of("Pacific/Auckland"))
        db.list("inbox")
        db.task("t"); db.dueOn("t", wed)
        // 10:00 on the 16th in Auckland is still the 15th in Dublin. Today is the 16th here.
        assertEquals(listOf("t"), db.ask(RuleForm(lines = listOf(Line.Date(due, DateOp.ON, DayRef.TODAY))).toFilter(saving()), now))
        assertEquals(emptyList<String>(), db.ask(on(Op.LT, DayRef.TODAY), now))
    }

    @Test
    fun `a day that is 23 hours long still ends when it ends`() {
        // Clocks go forward in Dublin on 28 March 2027; the day has no 01:30.
        val sunday = LocalDate.of(2027, 3, 28)
        db.list("inbox")
        db.task("last"); db.dueAt("last", sunday.atTime(23, 59))
        db.task("next"); db.dueOn("next", sunday.plusDays(1))
        val at = sunday.atTime(12, 0)
        val today = Filter.Prop.onDay(due, Op.LTE, DayRef.TODAY, at.atZone(dublin).toInstant().toEpochMilli(), dublin)
        assertEquals(listOf("last"), db.ask(today, at))
    }

    // ---- weeks, months and counted days ----

    @Test
    fun `this week is Monday to Sunday`() {
        aFortnight()
        val line = { span: Span -> RuleForm(Show.ALL, lines = listOf(Line.Date(due, DateOp.IN, span = span))).toFilter(saving()) }
        // Wednesday the 16th: the week is the 14th to the 20th.
        assertEquals(days(-2..4), db.ask(line(Span.THIS_WEEK), now))
        assertEquals(days(5..6), db.ask(line(Span.NEXT_WEEK), now))
        assertEquals(days(-5..-3), db.ask(line(Span.LAST_WEEK), now))
        assertEquals(days(0..6), db.ask(line(Span.NEXT_7), now))
        assertEquals(days(-5..0), db.ask(line(Span.LAST_7), now))
    }

    @Test
    fun `a relative day is worked out when the rule is asked, not when it was written`() {
        aFortnight()
        val rule = on(Op.LT, DayRef.weekday(DayOfWeek.FRIDAY))
        assertEquals(days(-5..1), db.ask(rule, now))
        // On Friday itself, Friday is today: only what is already behind.
        assertEquals(days(-5..1), db.ask(rule, day(2).atTime(9, 0)))
        // The day after, it is next week's Friday.
        assertEquals(days(-5..6), db.ask(rule, day(3).atTime(9, 0)))
        // In three days, asked on two different days.
        val soon = on(Op.GTE, DayRef.days(3))
        assertEquals(days(3..6), db.ask(soon, now))
        assertEquals(days(5..6), db.ask(soon, day(2).atTime(9, 0)))
    }

    @Test
    fun `an absolute date stays where it was put`() {
        aFortnight()
        val rule = on(Op.LTE, DayRef.on(day(1)))
        assertEquals(days(-5..1), db.ask(rule, now))
        assertEquals(days(-5..1), db.ask(rule, day(30).atTime(9, 0)))
    }

    @Test
    fun `the days a reference names`() {
        assertEquals(wed, DayRef.TODAY.resolve(wed))
        assertEquals(day(-1), DayRef.days(-1).resolve(wed))
        assertEquals("today counts as the coming Wednesday", wed, DayRef.weekday(DayOfWeek.WEDNESDAY).resolve(wed))
        assertEquals(day(6), DayRef.weekday(DayOfWeek.TUESDAY).resolve(wed))
        assertEquals(LocalDate.of(2026, 12, 14), DayRef(DayRel.WEEK_START).resolve(wed))
        assertEquals(LocalDate.of(2026, 12, 20), DayRef(DayRel.WEEK_END).resolve(wed))
        assertEquals(LocalDate.of(2026, 12, 21), DayRef(DayRel.WEEK_START, 1).resolve(wed))
        // A week that starts on a Monday starts on itself, and a Sunday belongs to the week before it ends.
        assertEquals(LocalDate.of(2026, 12, 14), DayRef(DayRel.WEEK_START).resolve(LocalDate.of(2026, 12, 14)))
        assertEquals(LocalDate.of(2026, 12, 14), DayRef(DayRel.WEEK_START).resolve(LocalDate.of(2026, 12, 20)))
        assertEquals(LocalDate.of(2026, 12, 1), DayRef(DayRel.MONTH_START).resolve(wed))
        assertEquals(LocalDate.of(2026, 12, 31), DayRef(DayRel.MONTH_END).resolve(wed))
        assertEquals("a leap February", LocalDate.of(2028, 2, 29), DayRef(DayRel.MONTH_END, 14).resolve(wed))
        assertEquals(null, DayRef(DayRel.WEEKDAY, 9).resolve(wed))
        assertEquals(null, DayRef(date = "the 12th of never").resolve(wed))
    }

    @Test
    fun `a deadline is asked the same way as a due date`() {
        db.list("inbox")
        db.task("a"); db.deadline("a", day(1))
        db.task("b"); db.dueOn("b", day(1))
        val rule = RuleForm(Show.ALL, lines = listOf(Line.Date(BuiltIns.DEADLINE_DEF_ID, DateOp.ON, DayRef.days(1))))
        assertEquals(listOf("a"), db.ask(rule.toFilter(saving()), now))
    }

    // ---- combining ----

    private fun people() {
        db.list("inbox"); db.list("work")
        db.task("a", parent = "work"); db.priority("a", "High"); db.label("a", "home"); db.dueOn("a", wed)
        db.task("b", parent = "work"); db.priority("b", "medium"); db.label("b", "work"); db.assignee("b", "Sai")
        db.task("c"); db.priority("c", "Low"); db.label("c", "work"); db.label("c", "home"); db.assignee("c", "shrey")
        db.task("d"); db.dueOn("d", day(3))
        db.task("e", done = true); db.priority("e", "High")
        db.task("f", started = true, title = "Pay the 50% deposit")
    }

    private fun ask(form: RuleForm, viewer: Viewer = Viewer.NONE) = db.ask(form.toFilter(saving()), now, viewer)

    @Test
    fun `all of narrows and any of widens`() {
        people()
        val lines = listOf(Line.Priority(PriorityOp.IS, listOf("High")), Line.Labels(Pick.ANY, listOf(":label:home")))
        assertEquals(listOf("a"), ask(RuleForm(lines = lines)))
        assertEquals(listOf("a", "c"), ask(RuleForm(match = Match.ANY, lines = lines)))
        // Show still applies to an any-of: e is High and finished, and Open leaves it out.
        assertEquals(listOf("a", "c", "e"), ask(RuleForm(Show.ALL, match = Match.ANY, lines = lines)))
    }

    @Test
    fun `a group inside all-of is an or, and inside any-of an and`() {
        people()
        val group = Line.Group(listOf(Line.Labels(Pick.ANY, listOf(":label:home")), Line.Assignee(Who.PERSON, "sai")))
        // In the work list AND (tagged home OR Sai's).
        assertEquals(listOf("a", "b"), ask(RuleForm(lines = listOf(Line.Lists(Pick.ANY, listOf("work")), group))))
        // Due in three days OR (tagged home AND Sai's) — nobody is both, so only the dated one.
        assertEquals(
            listOf("d"),
            ask(RuleForm(match = Match.ANY, lines = listOf(Line.Date(due, DateOp.ON, DayRef.days(3)), group))),
        )
    }

    @Test
    fun `nesting three deep means what it reads as`() {
        people()
        // NOT (work-list AND (High OR Sai's)) — leaves everything open that is not a or b.
        val rule = Filter.All(
            listOf(
                Filter.Type("task"), Filter.Done(false),
                Filter.Not(
                    Filter.All(
                        listOf(
                            Filter.InList("work"),
                            Filter.AnyOf(
                                listOf(
                                    Filter.Prop(BuiltIns.PRIORITY_DEF_ID, Op.EQ, text = "High"),
                                    Filter.Prop(BuiltIns.ASSIGNEE_DEF_ID, Op.EQ, text = "sai"),
                                )
                            ),
                        )
                    )
                ),
            )
        )
        assertEquals(listOf("c", "d", "f"), db.ask(rule, now))
        // An empty all-of is no condition and an empty any-of likewise, wherever they sit.
        val empties = Filter.All(listOf(Filter.Type("task"), Filter.All(emptyList()), Filter.AnyOf(emptyList())))
        assertEquals(6, db.ask(empties, now).size)
    }

    // ---- the other conditions ----

    @Test
    fun `priority, by level`() {
        people()
        fun pri(op: PriorityOp, vararg levels: String) = ask(RuleForm(lines = listOf(Line.Priority(op, levels.toList()))))
        assertEquals(listOf("a"), pri(PriorityOp.IS, "High"))
        assertEquals("whatever case the file wrote it in", listOf("a", "b"), pri(PriorityOp.AT_LEAST, "High", "Medium"))
        assertEquals("not High includes having none", listOf("b", "c", "d", "f"), pri(PriorityOp.IS_NOT, "High"))
        assertEquals(listOf("d", "f"), pri(PriorityOp.NONE))
        assertEquals(listOf("a", "b", "c"), pri(PriorityOp.ANY))
    }

    @Test
    fun `assignee, and who me is`() {
        people()
        val me = Viewer(fallback = "Shrey")
        fun who(line: Line.Assignee, v: Viewer = me) = ask(RuleForm(lines = listOf(line)), v)
        assertEquals(listOf("c"), who(Line.Assignee(Who.ME)))
        assertEquals(listOf("b"), who(Line.Assignee(Who.SOMEONE_ELSE)))
        assertEquals(listOf("a", "d", "f"), who(Line.Assignee(Who.NOBODY)))
        assertEquals(listOf("b", "c"), who(Line.Assignee(Who.ANYBODY)))
        assertEquals(listOf("b"), who(Line.Assignee(Who.PERSON, "@sai")))
        assertEquals("not me includes nobody's", listOf("a", "b", "d", "f"), who(Line.Assignee(Who.ME, not = true)))
        // The same rule on Sai's phone is Sai's.
        assertEquals(listOf("b"), who(Line.Assignee(Who.ME), Viewer(fallback = "sai")))
    }

    @Test
    fun `me is a different login in a different repository`() {
        db.list("inbox")
        db.task("home", workspace = ""); db.assignee("home", "shrey")
        db.task("office", workspace = "w1"); db.assignee("office", "s-patel")
        db.task("theirs", workspace = "w1"); db.assignee("theirs", "shrey")
        val rule = Filter.Prop.assignedToMe(BuiltIns.ASSIGNEE_DEF_ID, "shrey")
        assertEquals(
            listOf("home", "office"),
            db.ask(rule, now, Viewer(logins = mapOf("w1" to "S-Patel"), fallback = "shrey")),
        )
        // Nobody signed in: the login saved with the rule is the best there is.
        assertEquals(listOf("home", "theirs"), db.ask(rule, now, Viewer.NONE))
        // A repository with its own login and no account one: nobody is me anywhere else.
        assertEquals(listOf("office"), db.ask(rule, now, Viewer(logins = mapOf("w1" to "s-patel"))))
    }

    @Test
    fun `labels, any all and none`() {
        people()
        fun tag(pick: Pick, vararg names: String) =
            ask(RuleForm(lines = listOf(Line.Labels(pick, names.map { ":label:$it" }))))
        assertEquals(listOf("a", "b", "c"), tag(Pick.ANY, "work", "home"))
        assertEquals(listOf("c"), tag(Pick.ALL, "work", "home"))
        assertEquals(listOf("d", "f"), tag(Pick.NONE, "work", "home"))
        assertEquals(listOf("a", "d", "f"), tag(Pick.NONE, "work"))
    }

    @Test
    fun `lists, in and out`() {
        people()
        assertEquals(listOf("a", "b"), ask(RuleForm(lines = listOf(Line.Lists(Pick.ANY, listOf("work"))))))
        assertEquals(listOf("c", "d", "f"), ask(RuleForm(lines = listOf(Line.Lists(Pick.NONE, listOf("work"))))))
        assertEquals(5, ask(RuleForm(lines = listOf(Line.Lists(Pick.ANY, listOf("work", "inbox"))))).size)
    }

    @Test
    fun `title contains, whatever the case, and a percent sign is a percent sign`() {
        people()
        fun title(text: String, not: Boolean = false) = ask(RuleForm(lines = listOf(Line.Title(text, not))))
        assertEquals(listOf("f"), title("DEPOSIT"))
        assertEquals(listOf("f"), title("50%"))
        assertEquals("a wildcard typed is a character looked for", emptyList<String>(), title("5_%"))
        assertEquals(listOf("a", "b", "c", "d"), title("deposit", not = true))
        assertEquals("nothing typed is no condition", 5, title("  ").size)
    }

    @Test
    fun `started, as a line`() {
        people()
        assertEquals(listOf("f"), ask(RuleForm(lines = listOf(Line.Started(true)))))
        assertEquals(listOf("f"), ask(RuleForm(Show.STARTED)))
        // Started OR due today, which Show alone cannot say.
        assertEquals(
            listOf("a", "f"),
            ask(RuleForm(match = Match.ANY, lines = listOf(Line.Started(true), Line.Date(due, DateOp.ON, DayRef.TODAY)))),
        )
    }

    @Test
    fun `subtasks, having them and being one`() {
        db.list("inbox")
        db.task("parent"); db.task("step", parent = "parent"); db.task("lone")
        fun sub(op: SubtaskOp) = ask(RuleForm(lines = listOf(Line.Subtasks(op))))
        assertEquals(listOf("parent"), sub(SubtaskOp.HAS))
        assertEquals(listOf("lone", "step"), sub(SubtaskOp.HAS_NONE))
        assertEquals(listOf("step"), sub(SubtaskOp.IS_ONE))
        assertEquals(listOf("lone", "parent"), sub(SubtaskOp.IS_NOT_ONE))
    }

    @Test
    fun `time spent is the task's own sessions, and a mis-tap is not time`() {
        db.list("inbox")
        db.task("long"); db.session("long", 50 * 60); db.session("long", 40 * 60, outcome = "interrupted")
        db.task("short"); db.session("short", 10 * 60)
        db.task("mistap"); db.session("mistap", 20, outcome = "discarded")
        db.task("running"); db.session("running", null)
        db.task("none")
        fun time(op: TimeOp, minutes: Int = 0) = ask(RuleForm(lines = listOf(Line.Time(op, minutes))))
        assertEquals(listOf("long", "short"), time(TimeOp.SOME))
        assertEquals(listOf("mistap", "none", "running"), time(TimeOp.NONE))
        assertEquals("exactly ninety minutes is at least ninety", listOf("long"), time(TimeOp.AT_LEAST, 90))
        assertEquals(emptyList<String>(), time(TimeOp.AT_LEAST, 91))
        assertEquals(listOf("mistap", "none", "running", "short"), time(TimeOp.LESS_THAN, 30))
    }

    @Test
    fun `a clause nobody could read is no condition, and one with nothing to compare is not a crash`() {
        people()
        val unknown = ie.shoonya.yantra.data.filter.parseFilter(
            """{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":false},{"kind":"from_the_future","x":1}]}"""
        )
        assertEquals(5, db.ask(unknown, now).size)
        assertEquals(6, db.ask(Filter.All(listOf(Filter.Type("task"), Filter.Prop(due, Op.LT))), now).size)
    }

    private fun saving() = RuleForm.Saving(
        now = now.atZone(db.zone).toInstant().toEpochMilli(), zone = db.zone, me = "shrey",
    )
}
