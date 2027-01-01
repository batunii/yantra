package oracle

// The smart-list builder, asked of Android's RuleForm, RuleSets and RuleQuery: what opening a rule and
// saving it writes, what its chips and words say, and what typed words make. And the label palette.

import ie.shoonya.yantra.data.filter.*
import ie.shoonya.yantra.data.label.LabelCanon
import ie.shoonya.yantra.data.label.LabelPalette
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@Serializable data class RuleCase(
    val input: String,
    val saved: String,
    val sort: String,
    val chips: List<String>,
    val words: List<String>,
    val typed: String,
    val brief: String,
    /** The typed words read back and saved, or why they could not be. */
    val reread: String,
)
@Serializable data class QueryCase(val typed: String, val saved: String? = null, val wrong: String? = null, val back: String? = null)
@Serializable data class RuleCases(
    val now: Long, val zone: String, val me: String, val slugs: Map<String, String>,
    val labels: List<List<String>>, val lists: List<List<String>>, val priorities: List<String>,
    val rules: List<RuleCase>, val queries: List<QueryCase>,
)

private val LABEL_NAMES = listOf(
    "w:label:work-trips" to "work trips", "l1" to "Bug", "l2" to "someday", "l3" to "Café\u2003noir", "l4" to "İş",
)
private val LIST_NAMES = listOf("l1" to "Inbox", "l2" to "Napkin OS", "a" to "bug list", "b" to "Ελλάς")
private val LEVELS = listOf("High", "Medium", "Low", "Ünï")
private val NAMES = object : RuleNames {
    override fun label(id: String) = LABEL_NAMES.firstOrNull { it.first == id }?.second
    override fun list(id: String) = LIST_NAMES.firstOrNull { it.first == id }?.second
}

/** A bare instant is said as a day in the phone's own zone; noon keeps that day the same everywhere. */
private fun atNoon(f: Filter): Filter = when (f) {
    is Filter.All -> f.copy(filters = f.filters.map(::atNoon))
    is Filter.AnyOf -> f.copy(filters = f.filters.map(::atNoon))
    is Filter.Not -> f.copy(filter = atNoon(f.filter))
    is Filter.Prop -> f.copy(date = f.date?.let { Math.floorDiv(it, 86_400_000L) * 86_400_000L + 43_200_000L })
    else -> f
}

// As SmartListBuilder.kt makes it: a name typed with its spaces left out, in any case.
private fun context(sets: List<List<Line>>) = QueryContext(
    label = { t -> LABEL_NAMES.firstOrNull { LabelCanon.key(it.second.filterNot(Char::isWhitespace)) == LabelCanon.key(t) }?.first },
    list = { t -> LIST_NAMES.firstOrNull { it.second.filterNot(Char::isWhitespace).equals(t, ignoreCase = true) }?.first },
    priority = { t -> LEVELS.firstOrNull { LabelCanon.key(it) == LabelCanon.key(t) } },
    raws = sets.flatten().filterIsInstance<Line.Raw>().associateBy { "{" + it.words(NAMES).joinToString(" ") + "}" },
)

fun ruleCases(sources: List<String>, queries: Int): RuleCases {
    Locale.setDefault(Locale.US)
    val zone = ZoneId.of("Europe/Dublin")
    val now = Instant.parse("2026-12-30T10:00:00Z")
    val slugs = mapOf("w1" to "owner/one", "w2" to " ")
    val saving = RuleForm.Saving(now = now.toEpochMilli(), zone = zone, me = "sai", slugs = slugs)
    fun bytes(f: Filter) = FilterJson.encodeToString(Filter.serializer(), f)
    fun form(f: Filter) = RuleForm.from(f, LEVELS)
    val rules = sources.map { src ->
        val read = parseFilter(src)
        val f = atNoon(read)
        val form = form(f)
        val sets = form.toSets()
        val typed = ruleText(ruleWords(form.show, sets, NAMES))
        RuleCase(
            // As it was on disk, spelled however it was, unless a date in it was moved to noon.
            if (f == read) src else bytes(f), bytes(form.withSets(sets).toFilter(saving)),
            FilterJson.encodeToString(ListSerializer(SortSpec.serializer()), form.withSets(sets).defaultSort()),
            sets.flatten().map { it.chipWords(NAMES) }, sets.flatten().map { it.words(NAMES).joinToString(" · ") },
            typed, ruleBrief(form.show, sets, NAMES),
            when (val r = readRule(typed, context(sets))) {
                is QueryResult.Read -> bytes(RuleForm(show = r.show).withSets(r.sets).toFilter(saving))
                is QueryResult.Wrong -> r.why
            },
        )
    }

    val d = Dice(20270101)
    val days = arrayOf("today", "tomorrow", "yesterday", "friday", "Mon", "sunday", "in-3-days", "in-1-day", "3-days-ago", "1-day-ago",
        "2027-01-15", "2027-02-30", "20-dec-2026", "31-feb-2027", "5-jan-2027", "0-jan-2027", "start-of-this-week", "end-of-next-week",
        "start-of-last-week", "end-of-last-week", "start-of-next-month", "end-of-this-month", "start-of-last-month", "soon", "", "in-x-days", "FRI")
    fun day() = d.pick(*days)
    fun word(): String {
        val w = when (d.int(16)) {
            0, 1 -> "#" + d.pick("bug", "BUG", "worktrips", "someday", "Cafénoir", "nope", "", "bug,someday", "bug,#worktrips", "bug,,someday", ",")
            2 -> "~" + d.pick("inbox", "NapkinOS", "buglist", "nope", "", "inbox,~napkinos", "ελλάς")
            3, 4 -> "!" + d.pick("high", "HIGH,low", "medium", "none", "any", "nope", "", "ünï", "high,!low")
            5 -> "@" + d.pick("me", "none", "nobody", "any", "anybody", "others", "", "octocat", "ME", "@x")
            6, 7, 8 -> d.pick("due:", "DUE:", "deadline:") + d.pick("", "", "", "<", "<=", ">", ">=") + day()
            9 -> d.pick("due:", "deadline:") + d.pick("week", "next-week", "last-week", "month", "next-month", "next7", "next30", "last7",
                "last30", "this-week", "this-month", "any", "none", "overdue", "today..friday", "friday..", "..", "mon..in-3-days", "a..b..c")
            10 -> "overdue"
            11 -> "focus:" + d.pick(">0", "0", ">=30m", "<1h", ">=1h30m", "<", ">=", "30m", ">=x", ">=30m1h", "<0m", ">=99999999999m")
            12 -> d.pick("is:started", "has:subtasks", "is:subtask", "IS:STARTED")
            13 -> d.pick("\"photo\"", "\"two words\"", "\"\"", "\" a \"", "\"(x) OR\"", "x\"y z\"")
            14 -> d.pick("is:open", "is:done", "is:all", "is:any")
            else -> d.pick("banana", "-", "--", "{A condition written elsewhere}", "é", "due", "#", "bug", "\"open", "{open", "--#bug")
        }
        return if (d.chance(15)) "-$w" else w
    }
    val asked = List(queries) {
        val parts = mutableListOf<String>()
        if (d.chance(40)) parts += d.pick("is:open", "is:started", "is:done", "is:all", "Is:Any")
        repeat(d.int(6)) { at ->
            if (at > 0 && d.chance(25)) parts += d.pick("OR", "or", "Or")
            when {
                d.chance(20) -> parts += "(" + List(1 + d.int(3)) { word() }.joinToString(d.pick(" ", " OR ")) + ")"
                d.chance(3) -> parts += d.pick("(", ")", "()", "((#bug))")
                else -> parts += word()
            }
        }
        val typed = parts.joinToString(d.pick(" ", " ", "  ", "\u00a0", "\t"))
        when (val r = readRule(typed, context(emptyList()))) {
            is QueryResult.Read -> QueryCase(typed, bytes(RuleForm(show = r.show).withSets(r.sets).toFilter(saving)),
                back = ruleText(ruleWords(r.show, r.sets, NAMES)))
            is QueryResult.Wrong -> QueryCase(typed, wrong = r.why)
        }
    }
    return RuleCases(now.toEpochMilli(), zone.id, "sai", slugs, LABEL_NAMES.map { listOf(it.first, it.second) },
        LIST_NAMES.map { listOf(it.first, it.second) }, LEVELS, rules, asked)
}

@Serializable data class SwatchCase(val name: String, val light: String, val dark: String)
@Serializable data class SeedCase(val name: String, val swatch: String, val light: String)
/** What a new label called [name] is given, beside labels already wearing [inUse]. */
@Serializable data class FreshCase(val name: String, val inUse: List<Long?>, val light: String)
@Serializable data class PaletteCases(val swatches: List<SwatchCase>, val inHueOrder: List<String>, val seeds: List<SeedCase>, val fresh: List<FreshCase>)

fun paletteCases(): PaletteCases {
    fun hex(v: Long) = "%08X".format(v)
    val names = listOf("", "a", "work", "Work", "  work  ", "travel", "bug", "someday", "project/napkin", "Ménage", "日本語", "😀", "Inbox",
        "urgent", "home", "ideas", "İstanbul", "Straße", "\u2003work\u2003")
    val d = Dice(20270102)
    return PaletteCases(
        LabelPalette.swatches.map { SwatchCase(it.name, hex(it.light), hex(it.dark)) },
        LabelPalette.inHueOrder.map { it.name },
        names.map { SeedCase(it, LabelPalette.defaultNameFor(it), hex(LabelPalette.defaultFor(it))) },
        List(150) {
            val used = List(d.int(22)) {
                val s = d.of(LabelPalette.swatches)
                when { d.chance(8) -> null; d.chance(8) -> 0xFF123456; d.chance(20) -> s.dark; else -> s.light }
            }
            val name = d.of(names)
            FreshCase(name, used, hex(LabelPalette.freshFor(name, used)))
        },
    )
}
