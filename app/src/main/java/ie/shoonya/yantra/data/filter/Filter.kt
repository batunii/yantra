package ie.shoonya.yantra.data.filter

import ie.shoonya.yantra.data.time.endOfDay
import ie.shoonya.yantra.data.time.startOfDay
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * Serializable filter tree stored in smart_list_def.filter_json.
 * A small query-compiler ([FilterCompiler]) turns this into SQL, so the UI only edits JSON.
 *
 * Read and written through [FilterSerializer] rather than the generated polymorphic one, for the
 * two reasons given there: a clause this build does not know must not take the whole rule down,
 * and a clause an *older* build does not know must reach it in a shape it can still read.
 */
@Serializable(with = FilterSerializer::class)
sealed interface Filter {

    @Serializable
    @SerialName("all")
    data class All(val filters: List<Filter>) : Filter

    @Serializable
    @SerialName("any")
    data class AnyOf(val filters: List<Filter>) : Filter

    @Serializable
    @SerialName("not")
    data class Not(val filter: Filter) : Filter

    /** Matches node.done. */
    @Serializable
    @SerialName("done")
    data class Done(val value: Boolean) : Filter

    /**
     * Matches node.in_progress — the task glyph's middle state, the one you swipe to set.
     *
     * It was storable and drawable but not askable: nothing in the query layer knew it existed, so
     * "what am I in the middle of" could be seen and never gathered. A state the app renders but
     * cannot reason about is decoration.
     */
    @Serializable
    @SerialName("in_progress")
    data class InProgress(val value: Boolean) : Filter

    /** Matches node.type; smart lists normally filter for tasks. */
    @Serializable
    @SerialName("type")
    data class Type(val value: String) : Filter

    /**
     * Matches a typed property value. Exactly one of [text]/[number]/[date]/[bool]/[dateRel]
     * should be set (none for IS_SET / NOT_SET). [dateRel] is resolved to epoch millis when
     * the query is compiled, so "due today" style lists stay correct across days.
     *
     * [day] and [me] are the two values that are worked out when the rule is *asked* rather than
     * when it was written — "the coming Friday", "whoever is holding this phone". Both ride beside
     * an ordinary value instead of replacing it, and that is deliberate: an older build ignores a
     * key it has never heard of, reads [date] or [text], and shows the list as it stood on the day
     * it was saved. Without the ordinary value that same build has a comparison with nothing to
     * compare against, which it treats as a programming error, on Home. So anything that writes
     * one of these writes its fallback too — see [onDay] and [assignedToMe].
     *
     * A [day] is a whole day, so which end of it is meant follows from [op]: "before Friday" stops
     * at the first instant of Friday and "on or before Friday" at the last.
     */
    @Serializable
    @SerialName("prop")
    data class Prop(
        val defId: String,
        val op: Op,
        val text: String? = null,
        val number: Double? = null,
        val date: Long? = null,
        val bool: Boolean? = null,
        val dateRel: DateRel? = null,
        val day: DayRef? = null,
        val me: Boolean = false,
    ) : Filter {
        companion object {
            /**
             * A date compared against a day that moves, with the fallback an older build needs.
             *
             * Today is written in the vocabulary older builds already have ([DateRel]), so for them
             * it stays exactly right and keeps moving. Any other day has no older word, and is
             * written as the instant it comes to at [now] — right when saved, stale afterwards,
             * and never a crash.
             */
            fun onDay(
                defId: String,
                op: Op,
                day: DayRef,
                now: Long = System.currentTimeMillis(),
                zone: ZoneId = ZoneId.systemDefault(),
            ): Prop {
                if (day == DayRef.TODAY) {
                    return Prop(defId, op, dateRel = if (startsDay(op)) DateRel.TODAY_START else DateRel.TODAY_END)
                }
                val today = ie.shoonya.yantra.data.time.localDateOf(now, zone)
                val resolved = day.resolve(today) ?: today
                return Prop(defId, op, date = boundOf(op, resolved, zone), day = day)
            }

            /**
             * "Assigned to me" — or, with [Op.NEQ], to somebody who is not me.
             *
             * [login] is who that was when the rule was saved, kept for builds that cannot ask. An
             * empty string when nobody is signed in, never null: null is the comparison-with-nothing
             * an older build falls over on, and an empty login simply matches no one.
             */
            fun assignedToMe(defId: String, login: String?, op: Op = Op.EQ): Prop =
                Prop(defId, op, text = login.orEmpty(), me = true)

            /** Whether [op] measures from the first instant of a day (the other two, from its last). */
            fun startsDay(op: Op): Boolean = op == Op.LT || op == Op.GTE || op == Op.EQ || op == Op.NEQ

            /** The instant [op] compares against for [day]: its first for `<` and `>=`, its last for `<=` and `>`. */
            fun boundOf(op: Op, day: LocalDate, zone: ZoneId): Long =
                if (startsDay(op)) startOfDay(day, zone) else endOfDay(day, zone)
        }
    }

    /** Matches nodes tagged with the given label. "Doesn't have" is `Not(HasLabel(id))`. */
    @Serializable
    @SerialName("has_label")
    data class HasLabel(val labelId: String) : Filter

    /**
     * Matches everything that came from one repo — `node.workspace_id`, asked directly.
     *
     * Provenance was filterable before this existed, but only by borrowing [HasLabel]: the reader
     * derived a label per workspace and attached it to every task, so "everything from Work" could
     * be said in the vocabulary that already had a query behind it. That worked and cost more than
     * it looked. The label was a second copy of a column every one of those rows already carried,
     * it shared a namespace with the tags people type — a workspace called `v2-tasks` and a
     * `#v2-tasks` tag are one row, which is unique on (workspace_id, name) — and being a label made
     * it look detachable, so tapping the chip it drew rewrote the file to remove a tag that was
     * never in it. It was also attached to tasks only, while the column is on lists and blocks too.
     *
     * Asking the column is the whole feature with none of that. Note this is a *filter*, distinct
     * from [FilterCompiler.compile]'s `workspaceId`, which fences a rule into the repo that wrote
     * it. This one is a clause a rule may state about itself, and composes: an unscoped Today can
     * say `Any(InWorkspace(a), InWorkspace(b))`, which a fence cannot express.
     *
     * **[workspaceId] is this device's name for the repo and nobody else's.** It is a random id
     * made when the workspace was added, so the same repository has a different one on every
     * phone and after every reinstall — and the rule is a file that syncs. Alone, it made a scoped
     * view match nothing anywhere but where it was written. [slug] is the name that is the same
     * everywhere, GitHub's `owner/name`; a reader that does not have [workspaceId] open looks the
     * workspace up by it ([inPlaces]). Optional and additive: a build that has never heard of it
     * ignores the key and behaves exactly as it did. Personal is `""` on every device and needs none.
     */
    @Serializable
    @SerialName("in_workspace")
    data class InWorkspace(val workspaceId: String, val slug: String? = null) : Filter

    /**
     * Matches everything inside one list, at any depth — a task on its page, and a subtask of that
     * task, and so on down.
     *
     * A rule could already be fenced to a list, but only as the definition's own `scopeRootId`,
     * which is a single list, cannot be combined with anything and has no control in the builder. A
     * clause may be one arm of an `AnyOf` ("this list or that one, and due this week"), negated, or
     * sit beside a label, which a fence cannot say.
     *
     * Depth is deliberate and matches the fence: a subtask belongs to the list its parent is on, so
     * a rule about "the Work list" that missed every subtask would be a rule about the top line of
     * each task. Containment is `parent_id` all the way down, so this follows it the same way
     * [FilterCompiler.compile] does for `scopeRootId`.
     *
     * Names a list by id, never by title: a title is a thing somebody renames, and a rule that
     * stopped matching when its list was called something else would be a bug nobody could see.
     */
    @Serializable
    @SerialName("in_list")
    data class InList(val listId: String) : Filter

    /**
     * Matches a task by the words in its title, without regard to case.
     *
     * The title only. A task's notes are other rows, hanging off it, and a rule that read them
     * would match a task for a word nobody can see on the row it put in front of you.
     *
     * [not] is here rather than left to [Not], and that is for older builds' sake: this kind
     * reaches them as a clause that is always true (see [FilterSerializer]), and a `not` wrapped
     * round always-true is a list with nothing in it. Kept inside, an older build ignores the
     * clause whichever way round it was meant.
     */
    @Serializable
    @SerialName("title")
    data class Title(val contains: String, val not: Boolean = false) : Filter

    /** Matches a task that has at least one subtask ([value]) or none. */
    @Serializable
    @SerialName("has_subtasks")
    data class HasSubtasks(val value: Boolean) : Filter

    /**
     * Matches a task that sits under another task ([value]), or one that sits straight on a list.
     *
     * A smart list gathers tasks at every depth, so a view of "what is due this week" also holds
     * every dated step of every one of those tasks. This is how a view says it wants the top line
     * of each and not the steps.
     */
    @Serializable
    @SerialName("is_subtask")
    data class IsSubtask(val value: Boolean) : Filter

    /**
     * Matches on the time given to a task — the sum of its own focus sessions, in minutes.
     *
     * Its own, not its subtree's: the same number the row shows beside the task. A parent whose
     * steps took four hours and which was never itself timed reads as zero here, as it does there.
     * Only the ordering [op]s mean anything; "none" is `eq 0` and "some" is `gt 0`.
     */
    @Serializable
    @SerialName("time_spent")
    data class TimeSpent(val op: Op, val minutes: Int) : Filter

    /**
     * A clause this build cannot read, kept exactly as it was found.
     *
     * A rule is a file that syncs, so sooner or later one arrives that a newer build wrote. Refusing
     * the whole rule is what used to happen, and the refusal was an exception thrown where Home
     * counts its lists — one unfamiliar word in one view, and the app would not open. So the part
     * that is not understood is carried, **matches everything** (the same "no condition" an older
     * build gives the kinds above), and is written back byte for byte when the rule is saved, so
     * looking at a view on an old tablet does not quietly delete half of it.
     *
     * Matching everything rather than nothing, because of the two ways to be wrong, a view showing
     * too much is one you can see is wrong; a view missing tasks looks complete.
     */
    data class Unknown(val raw: JsonElement) : Filter
}

/**
 * A day, said absolutely or by where it stands from today.
 *
 * Exactly one of [date] and [rel] is set. [date] is an ISO local date and not an instant, because
 * "20 December" has to go on meaning that day when the phone lands in another zone — it is turned
 * into an instant only when the rule is asked, in the zone it is asked in, which is how an all-day
 * due date is indexed too.
 *
 * [n] means what [rel] says it means: days from today, the ISO number of a weekday (1 is Monday),
 * or how many weeks or months along.
 */
@Serializable
data class DayRef(
    val rel: DayRel? = null,
    val n: Int = 0,
    val date: String? = null,
) {
    /** The calendar day this is on [today], or null when it names no day (a date nobody can read). */
    fun resolve(today: LocalDate): LocalDate? = when {
        date != null -> runCatching { LocalDate.parse(date) }.getOrNull()
        rel == null -> null
        else -> when (rel) {
            DayRel.DAY -> today.plusDays(n.toLong())
            // Today counts. "Due on Friday" has to still mean today when today is Friday — the
            // alternative, the Friday after, takes a task off the list on the day it is due.
            // Capture reads a typed "friday" the other way ("never today"), and is right to: that
            // is choosing a day for something new, where today is called today.
            DayRel.WEEKDAY -> if (n in 1..7) today.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(n))) else null
            // Monday first, as every calendar in the app draws a week.
            DayRel.WEEK_START -> mondayOf(today).plusWeeks(n.toLong())
            DayRel.WEEK_END -> mondayOf(today).plusWeeks(n.toLong()).plusDays(6)
            DayRel.MONTH_START -> today.withDayOfMonth(1).plusMonths(n.toLong())
            DayRel.MONTH_END -> today.withDayOfMonth(1).plusMonths(n.toLong() + 1).minusDays(1)
        }
    }

    companion object {
        val TODAY = DayRef(DayRel.DAY, 0)
        fun days(n: Int) = DayRef(DayRel.DAY, n)
        fun weekday(day: DayOfWeek) = DayRef(DayRel.WEEKDAY, day.value)
        fun on(date: LocalDate) = DayRef(date = date.toString())

        private fun mondayOf(day: LocalDate): LocalDate = day.minusDays((day.dayOfWeek.value - 1).toLong())
    }
}

@Serializable
enum class DayRel {
    @SerialName("day") DAY,
    @SerialName("weekday") WEEKDAY,
    @SerialName("week_start") WEEK_START,
    @SerialName("week_end") WEEK_END,
    @SerialName("month_start") MONTH_START,
    @SerialName("month_end") MONTH_END,
}

/**
 * Who is asking, so "assigned to me" can be answered per repository.
 *
 * A person may be a different login in each workspace, and a smart list reads from all of them at
 * once — the same reason a row asks `Expected.me(workspaceId)` rather than holding one name.
 * [fallback] is the account's own login, for a workspace with none of its own.
 */
data class Viewer(val logins: Map<String, String> = emptyMap(), val fallback: String? = null) {
    val known: Boolean get() = logins.isNotEmpty() || !fallback.isNullOrBlank()

    companion object {
        val NONE = Viewer()
    }
}

/**
 * How a [Filter] is read from and written to a rule file.
 *
 * Hand-written for two things the generated serializer could not do.
 *
 * **Reading what a newer build wrote.** An unfamiliar `kind`, or a familiar one with a value this
 * build cannot parse, becomes [Filter.Unknown] for that clause alone. The generated serializer
 * threw for the whole tree, and the throw surfaced on Home.
 *
 * **Writing what an older build can read.** Those builds are already installed and will throw at
 * a `kind` they do not know, so the kinds added after them are not written bare. Each goes out
 * inside the one clause every build reads as "no condition" — an all-of with nothing in it — with
 * the real clause under a key older builds skip:
 *
 *     {"kind":"all","filters":[],"newer":{"kind":"title","contains":"invoice"}}
 *
 * There the view shows more than it should; here it is read back as the clause it is. Everything
 * that existed before is written exactly as it always was, key for key.
 */
object FilterSerializer : KSerializer<Filter> {
    override val descriptor: SerialDescriptor = JsonElement.serializer().descriptor

    private class Kind<T : Filter>(
        val name: String,
        val type: Class<T>,
        val serializer: KSerializer<T>,
        /** True for a kind builds before this one have never seen, which is therefore wrapped. */
        val wrapped: Boolean = false,
    ) {
        @Suppress("UNCHECKED_CAST")
        fun encode(json: Json, value: Filter): JsonObject =
            json.encodeToJsonElement(serializer, value as T) as JsonObject
    }

    private val kinds: List<Kind<out Filter>> = listOf(
        Kind("all", Filter.All::class.java, Filter.All.serializer()),
        Kind("any", Filter.AnyOf::class.java, Filter.AnyOf.serializer()),
        Kind("not", Filter.Not::class.java, Filter.Not.serializer()),
        Kind("done", Filter.Done::class.java, Filter.Done.serializer()),
        Kind("in_progress", Filter.InProgress::class.java, Filter.InProgress.serializer()),
        Kind("type", Filter.Type::class.java, Filter.Type.serializer()),
        Kind("prop", Filter.Prop::class.java, Filter.Prop.serializer()),
        Kind("has_label", Filter.HasLabel::class.java, Filter.HasLabel.serializer()),
        Kind("in_workspace", Filter.InWorkspace::class.java, Filter.InWorkspace.serializer()),
        Kind("in_list", Filter.InList::class.java, Filter.InList.serializer()),
        Kind("title", Filter.Title::class.java, Filter.Title.serializer(), wrapped = true),
        Kind("has_subtasks", Filter.HasSubtasks::class.java, Filter.HasSubtasks.serializer(), wrapped = true),
        Kind("is_subtask", Filter.IsSubtask::class.java, Filter.IsSubtask.serializer(), wrapped = true),
        Kind("time_spent", Filter.TimeSpent::class.java, Filter.TimeSpent.serializer(), wrapped = true),
    )

    private const val KIND = "kind"

    /** The key the real clause sits under, inside the empty all-of older builds read instead. */
    const val NEWER = "newer"

    override fun serialize(encoder: Encoder, value: Filter) {
        val out = encoder as? JsonEncoder ?: error("a Filter is only ever stored as JSON")
        out.encodeJsonElement(toJson(out.json, value))
    }

    override fun deserialize(decoder: Decoder): Filter {
        val input = decoder as? JsonDecoder ?: error("a Filter is only ever stored as JSON")
        return fromJson(input.json, input.decodeJsonElement())
    }

    private fun toJson(json: Json, value: Filter): JsonElement {
        if (value is Filter.Unknown) return value.raw
        val kind = kinds.first { it.type.isInstance(value) }
        // The kind first, as the generated serializer wrote it, so a rule saved by this build and
        // one saved by the last are the same bytes and a sync is not a diff about key order.
        val clause = JsonObject(buildMap {
            put(KIND, JsonPrimitive(kind.name))
            putAll(kind.encode(json, value))
        })
        if (!kind.wrapped) return clause
        return JsonObject(
            mapOf(KIND to JsonPrimitive("all"), "filters" to JsonArray(emptyList()), NEWER to clause)
        )
    }

    private fun fromJson(json: Json, element: JsonElement): Filter {
        val obj = element as? JsonObject ?: return Filter.Unknown(element)
        val name = (obj[KIND] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val newer = obj[NEWER]
        if (name == "all" && newer != null) {
            val inner = fromJson(json, newer)
            val beside = (obj["filters"] as? JsonArray).orEmpty()
            return when {
                // Not understood here either: keep the wrapping too, so it goes back out as it came.
                inner is Filter.Unknown -> Filter.Unknown(obj)
                beside.isEmpty() -> inner
                // Nothing writes this, but a hand-edited file might, and it has one honest reading.
                else -> Filter.All(beside.map { fromJson(json, it) } + inner)
            }
        }
        val kind = kinds.firstOrNull { it.name == name } ?: return Filter.Unknown(obj)
        return runCatching { json.decodeFromJsonElement(kind.serializer, JsonObject(obj - KIND)) }
            .getOrElse { Filter.Unknown(obj) }
    }
}

/** Whether any part of this rule is something this build could not read — see [Filter.Unknown]. */
fun Filter.hasUnknown(): Boolean = when (this) {
    is Filter.Unknown -> true
    is Filter.All -> filters.any { it.hasUnknown() }
    is Filter.AnyOf -> filters.any { it.hasUnknown() }
    is Filter.Not -> filter.hasUnknown()
    else -> false
}

/**
 * A stored rule, read without ever throwing.
 *
 * The file is somebody's, it syncs, and it can be edited by hand; what comes back from a bad one is
 * a rule that matches everything and says it could not be read, not an exception on the screen
 * that happened to ask.
 */
fun parseFilter(json: String): Filter =
    runCatching { FilterJson.decodeFromString(Filter.serializer(), json) }
        .getOrElse { Filter.Unknown(JsonPrimitive(json)) }
        // A rule that is unreadable from the top is still a rule about tasks: every smart list is.
        // Without this it would be "no condition" over every row there is, lists and notes included.
        .let { if (it is Filter.Unknown) Filter.All(listOf(Filter.Type(ie.shoonya.yantra.data.db.NodeType.TASK), it)) else it }

/**
 * Every workspace this rule names, so a view can tell whether it can actually answer itself.
 *
 * A smart list lives in Personal and its clauses may name any repo, which means a device that has
 * not added one of them will match nothing for it — and a Today quietly missing half your tasks is
 * worse than no Today. Nothing here can fix that; the point is to make it sayable.
 *
 * An empty result means the rule names no workspace at all, which is not a rule that spans none —
 * it is a rule that spans every repo this device has, and always answers fully.
 */
fun Filter.workspacesNamed(): Set<String> = buildSet { collectWorkspaces(this) }

/** A workspace as this device has it: its id here, and the name it has everywhere. */
data class Place(val id: String, val slug: String?)

/**
 * This rule with every workspace it names turned into this device's id for it.
 *
 * A clause whose id is open here is left alone. One whose id is not is looked up by its slug, and
 * if that repository is open under another id, the clause is rewritten to that id. One with no
 * slug, or a slug nothing here answers to, is left exactly as it is — it will match nothing, and
 * [workspacesAbsent] is how that gets said.
 *
 * Done on the way in to every reader (the query, the absence check, the builder), never to the
 * file: what is on disk stays what somebody wrote until somebody saves.
 */
fun Filter.inPlaces(open: List<Place>): Filter {
    val ids = open.mapTo(HashSet()) { it.id }
    // Lowercased: GitHub does not tell `Owner/Repo` from `owner/repo`, and neither should this.
    val bySlug = open.mapNotNull { p -> p.slug?.takeIf { it.isNotBlank() }?.let { it.lowercase() to p.id } }.toMap()
    fun go(f: Filter): Filter = when (f) {
        is Filter.InWorkspace ->
            if (f.workspaceId in ids) f
            else f.slug?.lowercase()?.let(bySlug::get)?.let { f.copy(workspaceId = it) } ?: f
        is Filter.All -> Filter.All(f.filters.map(::go))
        is Filter.AnyOf -> Filter.AnyOf(f.filters.map(::go))
        is Filter.Not -> Filter.Not(go(f.filter))
        else -> f
    }
    return go(this)
}

/** The workspace clauses of this rule that no workspace open here answers to, each once. */
fun Filter.workspacesAbsent(open: List<Place>): List<Filter.InWorkspace> {
    val ids = open.mapTo(HashSet()) { it.id }
    val out = LinkedHashMap<String, Filter.InWorkspace>()
    fun go(f: Filter) {
        when (f) {
            is Filter.InWorkspace -> if (f.workspaceId !in ids) out.putIfAbsent(f.slug?.lowercase() ?: f.workspaceId, f)
            is Filter.All -> f.filters.forEach(::go)
            is Filter.AnyOf -> f.filters.forEach(::go)
            is Filter.Not -> go(f.filter)
            else -> Unit
        }
    }
    go(inPlaces(open))
    return out.values.toList()
}

/**
 * What to tell somebody whose view cannot see everything its rule names. Empty when it can.
 *
 * Two different facts, so two different sentences. A workspace known by name is simply not on this
 * phone, and adding it is the fix. One known only by an id is a rule saved before rules carried
 * names: no phone but the one that wrote it can tell which repository was meant, so the fix is to
 * choose it again — and saying "an unknown workspace isn't on this device" sent people looking for
 * a workspace that was open in front of them.
 *
 * Not guessed at. A view kept in a shared repository that names one unknown id is *probably*
 * naming that repository, but a view is allowed to name any, and a wrong guess is a list that
 * confidently shows the wrong tasks; the sentence costs one visit to the rules.
 */
fun absenceNotes(absent: List<Filter.InWorkspace>): List<String> = buildList {
    val named = absent.mapNotNull { it.slug?.takeIf(String::isNotBlank) }
    val unnamed = absent.size - named.size
    when (named.size) {
        0 -> Unit
        1 -> add("${named.single()} isn't on this device — tasks from it aren't shown here.")
        else -> add("${named.joinToString(", ")} aren't on this device — tasks from them aren't shown here.")
    }
    when {
        unnamed == 1 -> add(
            "This view was made on another device and names a workspace by an id this phone doesn't use. " +
                "Open the rules and pick the workspace again."
        )
        unnamed > 1 -> add(
            "This view was made on another device and names $unnamed workspaces by ids this phone doesn't use. " +
                "Open the rules and pick the workspaces again."
        )
    }
}

/**
 * An any-of, in the few words a pill has room for — or null when it is one clause wearing brackets,
 * which is described as that clause.
 *
 * It used to be "N rules" whatever was inside, which read "1 rules" for one and said the same
 * nothing twice when a rule had two of them.
 */
fun Filter.AnyOf.summary(workspaceName: (Filter.InWorkspace) -> String?): String? {
    val n = filters.size
    return when {
        n <= 1 -> null
        filters.all { it is Filter.InWorkspace } -> {
            val names = filters.map { workspaceName(it as Filter.InWorkspace) }
            if (n == 2 && names.all { it != null }) "from ${names[0]} or ${names[1]}" else "from $n workspaces"
        }
        filters.all { it is Filter.HasLabel } -> "any of $n labels"
        filters.all { it is Filter.InList } -> "in $n lists"
        else -> "any of $n conditions"
    }
}

private fun Filter.collectWorkspaces(into: MutableSet<String>) {
    when (this) {
        is Filter.InWorkspace -> into += workspaceId
        is Filter.All -> filters.forEach { it.collectWorkspaces(into) }
        is Filter.AnyOf -> filters.forEach { it.collectWorkspaces(into) }
        is Filter.Not -> filter.collectWorkspaces(into)
        // Deliberately exhaustive rather than an else: a new clause that can carry a workspace has
        // to come here too, and the compiler is the only thing that will remember to say so.
        is Filter.Done, is Filter.InProgress, is Filter.Type, is Filter.Prop, is Filter.HasLabel,
        is Filter.InList, is Filter.Title, is Filter.HasSubtasks, is Filter.IsSubtask,
        is Filter.TimeSpent, is Filter.Unknown -> Unit
    }
}

@Serializable
enum class Op {
    @SerialName("eq") EQ,
    @SerialName("neq") NEQ,
    @SerialName("lt") LT,
    @SerialName("lte") LTE,
    @SerialName("gt") GT,
    @SerialName("gte") GTE,
    @SerialName("is_set") IS_SET,
    @SerialName("not_set") NOT_SET,
}

@Serializable
enum class DateRel {
    @SerialName("today_start") TODAY_START,
    @SerialName("today_end") TODAY_END,
}

@Serializable
data class SortSpec(
    val by: SortBy,
    val defId: String? = null,   // required for the PROP_* kinds
    val desc: Boolean = false,
    val nullsLast: Boolean = true,
)

@Serializable
enum class SortBy {
    @SerialName("prop_date") PROP_DATE,
    @SerialName("prop_number") PROP_NUMBER,
    @SerialName("prop_text") PROP_TEXT,
    @SerialName("title") TITLE,
    @SerialName("created") CREATED,
}

/**
 * One property value to auto-set on tasks created inside a smart list (write side).
 * [dateRel] defers date resolution to insert time ("due today" lists stamp the actual
 * today) — see SmartListRepository.addTask.
 */
@Serializable
data class ApplyOnCreate(
    val defId: String,
    val text: String? = null,
    val number: Double? = null,
    val date: Long? = null,
    val bool: Boolean? = null,
    val dateRel: DateRel? = null,
)

val FilterJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
    classDiscriminator = "kind"
}

/**
 * Per the spec: equality clauses are writable and self-satisfying, so the write-side
 * apply_on_create values are derived straight from the filter's EQ clauses. Two extensions:
 *  - today-relative comparisons ("due today or earlier/later") are satisfied by Due = today,
 *    emitted as a deferred [ApplyOnCreate.dateRel] resolved at insert time;
 *  - an AnyOf is satisfied by satisfying one branch — the first derivable branch wins.
 */
fun deriveApplyOnCreate(filter: Filter): List<ApplyOnCreate> = when (filter) {
    is Filter.All -> filter.filters.flatMap { deriveApplyOnCreate(it) }
    is Filter.AnyOf -> filter.filters.firstNotNullOfOrNull { branch ->
        deriveApplyOnCreate(branch).takeIf { it.isNotEmpty() }
    } ?: emptyList()
    is Filter.Prop -> when {
        filter.op == Op.EQ && filter.dateRel == null -> listOf(
            ApplyOnCreate(
                defId = filter.defId,
                text = filter.text,
                number = filter.number,
                date = filter.date,
                bool = filter.bool,
            )
        )
        (filter.op == Op.LTE && filter.dateRel == DateRel.TODAY_END) ||
            (filter.op == Op.GTE && filter.dateRel == DateRel.TODAY_START) -> listOf(
            ApplyOnCreate(defId = filter.defId, bool = false, dateRel = DateRel.TODAY_START)
        )
        else -> emptyList()
    }
    // A label is not a property, but "has #bug" is as writable as "priority is High": a task added
    // to a list of #bug tasks must carry #bug, or it vanishes from the list it was just added to.
    is Filter.HasLabel -> listOf(ApplyOnCreate(defId = APPLY_LABEL, text = filter.labelId))
    else -> emptyList() // not/other comparisons can't be auto-matched -> read-mostly
}

/** [ApplyOnCreate.defId] of an entry that attaches the label whose id is its [ApplyOnCreate.text]. */
const val APPLY_LABEL = "label"

/**
 * What a task created through [def] must carry, read from the rule as it stands rather than from
 * the copy stored beside it — that copy was written when the rule was saved, so a list saved before
 * a kind of clause became writable would go on dropping it.
 */
fun applyOnCreateFor(filterJson: String?, stored: String?): List<ApplyOnCreate> {
    val fromRule = filterJson?.let {
        runCatching { deriveApplyOnCreate(FilterJson.decodeFromString(Filter.serializer(), it)) }.getOrNull()
    }
    return fromRule ?: stored?.let {
        runCatching { FilterJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(ApplyOnCreate.serializer()), it) }.getOrNull()
    }.orEmpty()
}

/**
 * Rewrites an "open tasks" filter into its completed counterpart by flipping every
 * [Filter.Done] clause, so the same rules can be asked the opposite question: not "what is
 * still due today" but "what due today did I finish". Returns null when the tree has no Done
 * clause to flip — such a list already admits completed tasks, so there is no separate
 * completed set to fetch.
 */
fun completedVariant(filter: Filter): Filter? =
    // A list of started tasks has no completed half: finishing a task clears in_progress in the
    // same UPDATE, so flipping the done clause would ask for a set that cannot exist and render an
    // empty "DONE" heading under every such view.
    if (!hasDoneClause(filter) || asksForStarted(filter)) null else flipDone(filter)

private fun asksForStarted(f: Filter): Boolean = when (f) {
    is Filter.InProgress -> f.value
    is Filter.All -> f.filters.any { asksForStarted(it) }
    is Filter.AnyOf -> f.filters.any { asksForStarted(it) }
    is Filter.Not -> false
    else -> false
}

private fun hasDoneClause(f: Filter): Boolean = when (f) {
    is Filter.Done -> !f.value
    is Filter.All -> f.filters.any { hasDoneClause(it) }
    is Filter.AnyOf -> f.filters.any { hasDoneClause(it) }
    is Filter.Not -> hasDoneClause(f.filter)
    else -> false
}

private fun flipDone(f: Filter): Filter = when (f) {
    is Filter.Done -> Filter.Done(!f.value)
    is Filter.All -> Filter.All(f.filters.map { flipDone(it) })
    is Filter.AnyOf -> Filter.AnyOf(f.filters.map { flipDone(it) })
    is Filter.Not -> Filter.Not(flipDone(f.filter))
    else -> f
}
