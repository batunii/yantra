package oracle

import ie.shoonya.yantra.data.capture.CaptureParse
import ie.shoonya.yantra.data.db.FocusSessionEntity
import ie.shoonya.yantra.data.filter.*
import ie.shoonya.yantra.data.format.*
import ie.shoonya.yantra.data.label.LabelCanon
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.data.label.LabelRegistry
import ie.shoonya.yantra.data.workspace.LabelDef as RegistryDef
import ie.shoonya.yantra.data.rank.Rank
import ie.shoonya.yantra.data.sync.ConflictResolver
import ie.shoonya.yantra.domain.FocusLock
import ie.shoonya.yantra.ui.node.BlockMarkdown
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

// Verbatim copies of the metadata classes (WorkspaceStore.kt, Repos.kt), unchanged since 17d0beb.
@Serializable
data class Manifest(
    val formatVersion: Int = 2,
    val name: String,
    val createdAt: Long,
    val epoch: Int = 1,
    @SerialName("archive_after_days") val archiveAfterDays: Int = 0,
)
@Serializable data class LabelDef(val id: String, val name: String, val color: Long? = null)
@Serializable data class PropertyDef(val id: String, val name: String, val kind: String, val config: String? = null)
@Serializable
data class SmartListDef(
    val nodeId: String,
    val scopeRootId: String? = null,
    val filterJson: String,
    val sortJson: String? = null,
    val homeParentId: String? = null,
    val applyOnCreateJson: String? = null,
)
@Serializable data class SelectOption(val name: String, val color: Long? = null)
@Serializable data class SelectConfig(val options: List<SelectOption> = emptyList())

@Serializable data class LineCase(val source: String, val kind: String, val rendered: String, val passthrough: String)
@Serializable data class JsonCase(val name: String, val json: String)

fun stripRaw(b: Block): Block = when (b) {
    is Prose -> b.copy(raw = null)
    is Heading -> b.copy(raw = null)
    is Bullet -> b.copy(raw = null)
    is Numbered -> b.copy(raw = null)
    is TaskRef -> b.copy(raw = null)
    is InkRef -> b.copy(raw = null)
    is ImageRef -> b.copy(raw = null)
    is EventRef -> b.copy(raw = null)
}

fun builtInProperties(): List<PropertyDef> = listOf(
    PropertyDef("builtin-priority", "Priority", "select",
        config = FilterJson.encodeToString(SelectConfig.serializer(), SelectConfig(listOf(
            SelectOption("High", 0xFFFF4A1F), SelectOption("Medium", 0xFFFFB020), SelectOption("Low", 0xFF4A90D9))))),
    PropertyDef("builtin-due", "Due", "date"),
    PropertyDef("builtin-deadline", "Deadline", "date"),
    PropertyDef("builtin-assignee", "Assignee", "text"),
)

// ---- the newer rules: what each app has to do, asked of Android ----

@Serializable data class StatusCase(val source: String, val action: String, val me: String? = null, val line: String)
@Serializable data class EmbedCase(val text: String, val id: String? = null)
@Serializable data class MergeCase(
    val name: String, val path: String, val base: String, val local: String, val remote: String,
    val device: String, val otherDevice: String, val merged: String,
)
@Serializable data class FilterCase(val name: String, val input: String, val written: String, val applyOnCreate: String)
@Serializable data class SessionCase(
    val id: String, val nodeId: String, val startedAt: Long, val endedAt: Long? = null, val plannedSecs: Int,
    val actualSecs: Int? = null, val outcome: String, val by: String? = null, val device: String? = null, val line: String,
)
@Serializable data class WordCase(val typed: String, val word: String, val key: String)

/** [read] is what the reconciler makes of the two texts read as two log files, each session written back. */
@Serializable data class LogCase(val local: String, val remote: String, val merged: String, val read: List<String>)

/** The day a task is ticked in the status cases, fixed so the fixture does not change daily. */
val TODAY: java.time.LocalDate = java.time.LocalDate.parse("2026-12-24")

val pretty = kotlinx.serialization.json.Json { prettyPrint = true; encodeDefaults = false }

fun <T> write(path: String, serializer: kotlinx.serialization.KSerializer<T>, cases: List<T>) =
    File(path).writeText(pretty.encodeToString(ListSerializer(serializer), cases) + "\n")

fun status(source: String, action: String, me: String? = null): StatusCase {
    val task = PageCodec.decodeBlock(source) as TaskRef
    val next = when (action) {
        "start" -> oracle.cut.setInProgress(task, true, me)
        "stop" -> oracle.cut.setInProgress(task, false, me)
        "done" -> oracle.cut.setDone(task, true, TODAY)
        "reopen" -> oracle.cut.setDone(task, false, TODAY)
        else -> error(action)
    }
    return StatusCase(source, action, me, PageCodec.encodeBlock(next))
}

fun statusCases() = listOf(
    status("- [ ] Draft ^t1", "start"),
    status("- [ ] Draft ^t1", "start", "sai"),
    status("- [~] Draft ^t1 on:batunii", "start", "sai"),
    status("- [~] Draft ^t1 on:Sai", "start", "sai"),
    status("- [~] Draft ^t1", "start", "sai"),
    status("- [~] Draft ^t1 on:sai on:batunii", "stop", "sai"),
    status("- [~] Draft ^t1 on:sai", "stop", "SAI"),
    status("- [~] Draft ^t1 on:batunii", "stop", "sai"),
    status("- [~] Draft ^t1 on:sai on:batunii", "stop"),
    status("- [~] Draft ^t1", "stop", "sai"),
    status("- [x] Done ^t1 done:2026-09-11", "start", "sai"),
    status("- [ ] Draft on:batunii ^t1", "start", "sai"),
    status("- [~] Draft ^t1 due:2026-10-01 !High #a @sai on:sai by:sai", "done"),
    status("- [~] Draft on:sai by:sai ^t1", "done"),
    status("- [x] Draft ^t1 done:2026-09-11 by:sai", "reopen"),
    status("» - [~] Nested ^t2 on:a%20b on:c", "stop", "a b"),
)

fun embedCases() = listOf(
    "![[image:abc]]", "![[image:abc.jpg]]", "![[image:3f2a9c1e-0000-4000-8000-000000000001]]",
    "![[image:abc]] and words", "words ![[image:abc]]", "![[image:]]", "![[image:a]b]]", "![[ink:abc]]",
    " ![[image:abc]]", "![[image:abc]]\n",
).map { EmbedCase(it, ImageEmbed.idOf(it)) }

private fun page(stamp: String, device: String, vararg body: String) =
    "---\nid: p1\ntype: list\ntitle: L\nmodified_at: $stamp\ndevice: $device\n---\n" +
        body.joinToString("") { it + "\n" }

private fun merge(name: String, path: String, base: String, local: String, remote: String): MergeCase {
    fun go(l: String, r: String, d: String, o: String) = ConflictResolver.resolve(
        path, local = l.toByteArray(), remote = r.toByteArray(), device = d, otherDevice = o, base = base.toByteArray(),
    ).bytes!!.decodeToString()
    val merged = go(local, remote, "phone-a", "phone-b")
    // A page has to come out the same whichever device is asking; a log only has to hold the same lines.
    if (path.endsWith(".md")) check(merged == go(remote, local, "phone-b", "phone-a")) { "$name: the two sides disagree" }
    return MergeCase(name, path, base, local, remote, "phone-a", "phone-b", merged)
}

fun mergeCases(): List<MergeCase> {
    val t0 = "2026-12-01T09:00:00Z"
    val early = "2026-12-01T09:30:00Z"
    val late = "2026-12-01T09:31:00Z"
    val a = "- [ ] Alpha ^a1"; val b = "- [ ] Bravo ^b1"; val c = "- [ ] Charlie ^c1"; val d = "- [ ] Delta ^d1"
    val x = "@ 2026-12-11T10:00/PT1H Standup ^e1"; val y = "@ 2026-12-12T10:00/PT1H Review ^e2"
    val p = "pages/p1.md"
    fun m(name: String, base: List<String>, mine: List<String>, theirs: List<String>, mineAt: String = early, theirsAt: String = late) =
        merge(name, p, page(t0, "phone-a", *base.toTypedArray()), page(mineAt, "phone-a", *mine.toTypedArray()),
            page(theirsAt, "phone-b", *theirs.toTypedArray()))
    val log = "focus/2026-12.log"
    return listOf(
        m("a reorder survives a later tick", listOf(a, b, c), listOf(c, a, b), listOf(a, "- [x] Bravo ^b1", c)),
        m("a reorder made last is kept", listOf(a, b, c), listOf(c, a, b), listOf(a, "- [x] Bravo ^b1", c), late, early),
        m("a reorder survives a later addition", listOf(a, b, c), listOf(c, a, b), listOf(a, b, c, d)),
        m("two reorders go to the later page", listOf(a, b, c), listOf(c, a, b), listOf(b, a, c)),
        m("an event moved past a task leads", listOf(a, x), listOf(x, a), listOf("- [x] Alpha ^a1", x)),
        m("two events added at once are both kept", listOf(a), listOf(a, x), listOf(a, y)),
        m("two notes added at once are both kept", listOf(a), listOf(a, "Asked legal"), listOf(a, "Chased it")),
        m("a composed and a decomposed letter are two edits", listOf("Cafe"), listOf("Caf\u00e9"), listOf("Cafe\u0301")),
        merge("the earliest end of a session wins", log, "s1\tt1\t1000\t\t0\t\t0\t\n",
            "s1\tt1\t1000\t\t0\t\t0\t\ns1\tt1\t1000\t61000\t0\t60\t0\tstopped\tsai\n",
            "s1\tt1\t1000\t\t0\t\t0\t\ns1\tt1\t1000\t31000\t0\t30\t0\tstopped\tsai\tpixel\n"),
        merge("a start line never reopens a session", log, "",
            "s1\tt1\t1000\t61000\t0\t60\t0\tstopped\ns2\tt1\t2000\t\t0\t\t0\t\n",
            "s1\tt1\t1000\t\t0\t\t0\t\n"),
    )
}

private fun filterCase(name: String, input: String): FilterCase {
    val written = FilterJson.encodeToString(Filter.serializer(), parseFilter(input))
    val apply = FilterJson.encodeToString(ListSerializer(ApplyOnCreate.serializer()), applyOnCreateFor(input, null))
    return FilterCase(name, input, written, apply)
}

fun filterCases() = listOf(
    filterCase("in_list", """{"kind":"in_list","listId":"l1"}"""),
    filterCase("title wrapped", """{"kind":"all","filters":[],"newer":{"kind":"title","contains":"invoice"}}"""),
    filterCase("title bare", """{"kind":"title","contains":"invoice","not":true}"""),
    filterCase("has_subtasks", """{"kind":"all","filters":[],"newer":{"kind":"has_subtasks","value":true}}"""),
    filterCase("is_subtask", """{"kind":"all","filters":[],"newer":{"kind":"is_subtask","value":false}}"""),
    filterCase("time_spent", """{"kind":"all","filters":[],"newer":{"kind":"time_spent","op":"gt","minutes":30}}"""),
    filterCase("a moving day", """{"kind":"prop","defId":"builtin-due","op":"lt","date":1798070400000,"day":{"rel":"weekday","n":5}}"""),
    filterCase("a fixed day", """{"kind":"prop","defId":"builtin-due","op":"lte","date":1798070400000,"day":{"date":"2026-12-24"}}"""),
    filterCase("assigned to me", """{"kind":"prop","defId":"builtin-assignee","op":"eq","text":"sai","me":true}"""),
    filterCase("workspace by slug", """{"kind":"in_workspace","workspaceId":"w9","slug":"owner/name"}"""),
    filterCase("an unknown kind", """{"kind":"moon_phase","phase":"full","n":2}"""),
    filterCase("an unknown kind among known ones", """{"kind":"all","filters":[{"kind":"done","value":false},{"kind":"moon_phase","phase":"full"}]}"""),
    filterCase("an unknown newer kind stays wrapped", """{"kind":"all","filters":[],"newer":{"kind":"moon_phase"}}"""),
    filterCase("a known kind with a value nobody reads", """{"kind":"prop","defId":"d","op":"sounds_like","text":"x"}"""),
    filterCase("a label rule", """{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":false},{"kind":"has_label","labelId":"w:label:bug"}]}"""),
    filterCase("unreadable", """{"kind":"""),
)

private fun session(
    ended: Long? = null, actual: Int? = null, outcome: String = "stopped", by: String? = null, device: String? = null,
): SessionCase {
    val s = FocusSessionEntity(
        id = "s1", nodeId = "t1", startedAt = 1_000L, endedAt = ended, plannedSecs = 1500, actualSecs = actual,
        outcome = outcome, by = by, device = device, createdAt = 1_000L, updatedAt = ended ?: 1_000L,
    )
    return SessionCase(s.id, s.nodeId, s.startedAt, ended, s.plannedSecs, actual, outcome, by, device, oracle.cut.sessionLine(s))
}

fun sessionCases() = listOf(
    session(),
    session(61_000L, 60),
    session(61_000L, 60, by = "sai"),
    session(61_000L, 60, device = "Pixel 8"),
    session(61_000L, 60, by = "sai", device = " Pixel\t8\n"),
    session(1_501_000L, 1500, outcome = "ran_out", by = "sai", device = "sm-s921b"),
    session(by = "sai"),
    session(outcome = "", device = "  "),
)

fun wordCases() = listOf(
    "bug", "#Bug", "\u039f\u0394\u039f\u03a3 \u03a3\u0391\u03a3", "work trips", "  ##a  b ", "[[x]]", "#[", "#", "", "a\tb\nc", "Café au lait", "# lead", "a # b",
).map { WordCase(it, LabelCanon.wordFor(it), LabelCanon.key(it)) }

/** One `labels.json` of a workspace, and what Android makes of it on open. */
@Serializable data class RegistryCase(val workspace: String, val file: String, val merged: String, val unchanged: Boolean)
/** Typed names and registries, made at random: spaces of every kind, cases that fold oddly. */
@Serializable data class Labels(val words: List<WordCase>, val registries: List<RegistryCase>)

fun labels(count: Int): Labels {
    val random = java.util.Random(20261226)
    fun <T> pick(vararg of: T): T = of[random.nextInt(of.size)]
    val words = (0 until count).map {
        val typed = (0 until random.nextInt(10)).joinToString("") {
            pick("#", "[", "]", " ", " ", "\t", "\n", "\u00a0", "\u2003", "\u001c", "\u000b", "\u0085", "a", "B", "\u0130", "\u03a3", "\u00e9", "E\u0301", "\u00df", "-", "1")
        }
        WordCase(typed, LabelCanon.wordFor(typed), LabelCanon.key(typed))
    }
    val json = ListSerializer(RegistryDef.serializer())
    val registries = (0 until count).map {
        val workspace = pick("", "w1", "3f2a9c1e-0000-4000-8000-000000000001")
        val defs = (0 until random.nextInt(7)).map {
            val name = pick("bug", "bug", "Bug", "BUG", " bug ", "work-trips", "Work-Trips", "caf\u00e9", "CAF\u00c9", "cafe\u0301",
                "\u0130stanbul", "i\u0307stanbul", "\u039f\u0394\u039f\u03a3", "\u03bf\u03b4\u03bf\u03c2", "\u03bf\u03b4\u03bf\u03c3", "", "  ", "x")
            val color = pick<Long?>(null, LabelPalette.defaultFor(name), LabelPalette.defaultFor(name), 1L, 4294967295L)
            val id = pick("$workspace:label:${name.lowercase()}", ":label:$name", "other:label:bug", "nonsense")
            RegistryDef(id, name, color)
        }
        val merged = LabelRegistry.merged(workspace, defs)
        RegistryCase(workspace, FilterJson.encodeToString(json, defs), FilterJson.encodeToString(json, merged), merged === defs)
    }
    return Labels(words, registries)
}

/** Random focus logs: two sides of one file, hand-broken lines among them. */
fun logCases(count: Int): List<LogCase> {
    val random = java.util.Random(20261224)
    fun <T> pick(vararg of: T): T = of[random.nextInt(of.size)]
    fun line(): String {
        if (random.nextInt(12) == 0) return pick("", "  ", "<<<<<<< HEAD", "=======", ">>>>>>> theirs", "junk", "s1\tt1\t1000", "s2\tt1\t1000\t2000\t0\t5")
        val fields = mutableListOf(
            pick("s1", "s2", "s3", "s4", "s5"), pick("t1", "t1", "t1", "t2"), pick("1000", "1000", "2000", "x"),
            pick("", "", "31000", "61000", "61000", "91000", "+45000", "-5", "soon", "9223372036854775807", "9223372036854775808"),
            pick("0", "1500", "x", ""), pick("", "30", "60", "1500", "x"), pick("0", "1", "", "true"),
        )
        val more = listOf(
            pick("", "stopped", "ran_out", "discarded", "lost"), pick("", "sai", "batunii", " "),
            pick("", "  ", "Pixel 8", " iPhone ", "sm-s921b", "a\u00a0"),
        )
        fields += more.take(random.nextInt(4))
        var out = fields.joinToString("\t")
        if (random.nextInt(8) == 0) out += "\t".repeat(1 + random.nextInt(2)).take((10 - fields.size).coerceAtLeast(0))
        return out
    }
    fun side(): String {
        val end = pick("\n", "\n", "\n", "\r\n")
        return (0 until random.nextInt(9)).joinToString("") { line() + end }
    }
    return (0 until count).map {
        val local = side(); val remote = side()
        val merged = ConflictResolver.resolve("focus/2026-12.log", local = local.toByteArray(), remote = remote.toByteArray()).bytes!!.decodeToString()
        val lines = listOf(local, remote).flatMap { text -> text.reader().readLines().filter { it.isNotBlank() } }
        val read = oracle.cut.readSessions(oracle.cut.LogFiles(lines), setOf("t1", "t2"), "w", mutableListOf())
        LogCase(local, remote, merged, read.map { oracle.cut.sessionLine(it) })
    }
}

@Serializable data class PageCase(val base: String, val local: String, val remote: String, val merged: String)

/** Random three-way page merges: both sides move, edit, drop and add lines of one base. */
fun pageCases(count: Int): List<PageCase> {
    val random = java.util.Random(20261225)
    fun <T> pick(vararg of: T): T = of[random.nextInt(of.size)]
    fun id() = pick("a1", "b1", "c1", "d1", "e1", "f1", "g1")
    fun words() = pick("Alpha", "Bravo", "Charlie", "Caf\u00e9", "Cafe\u0301", "Delta #x", "Echo")
    fun line(): String = pick("", "  ", "    ") + when (random.nextInt(12)) {
        0, 1, 2 -> "- [${pick(" ", "x", "~")}] ${words()} ^${id()}"
        3 -> "- [ ] ${words()}"
        4, 5 -> "@ 2026-12-1${random.nextInt(3)}T10:00/PT1H ${words()}" + pick(" ^" + id(), " ^" + id(), "")
        6 -> "![[ink:${pick("k1", "k2")}]]"
        7 -> "![[image:${pick("p1", "p2")}]]"
        8 -> "## ${words()}"
        9 -> "- ${words()}"
        10 -> "${1 + random.nextInt(3)}. ${words()}"
        else -> words()
    }
    fun change(of: List<String>): List<String> {
        val out = of.toMutableList()
        repeat(random.nextInt(4)) {
            val at = if (out.isEmpty()) 0 else random.nextInt(out.size)
            when (if (out.isEmpty()) 3 else random.nextInt(5)) {
                0 -> out.add(random.nextInt(out.size), out.removeAt(at))
                1 -> out.removeAt(at)
                2 -> out[at] = out[at].replace("[ ]", "[x]").replace("Alpha", "Alpha now").replace("Caf\u00e9", "Cafe\u0301")
                3 -> out.add(at, line())
                else -> out[at] = line()
            }
        }
        return out
    }
    fun stamp() = "2026-12-01T09:3${random.nextInt(3)}:00Z"
    return (0 until count).map {
        val base = (0 until random.nextInt(8)).map { line() }
        val local = page(stamp(), pick("phone-a", "phone-b", "iphone16,2"), *change(base).toTypedArray())
        val remote = page(stamp(), pick("phone-a", "phone-b", "sm-s921b"), *change(base).toTypedArray())
        val old = page("2026-12-01T09:00:00Z", "phone-a", *base.toTypedArray())
        val merged = ConflictResolver.resolve("pages/p1.md", local = local.toByteArray(), remote = remote.toByteArray(),
            device = "phone-a", otherDevice = "phone-b", base = old.toByteArray()).bytes!!.decodeToString()
        PageCase(old, local, remote, merged)
    }
}

@Serializable data class Position(val index: Int, val rank: String)
@Serializable data class Between(val a: String?, val b: String?, val result: String)
/** [appended] holds the rank after 1, 100, 200 ... appends to an empty list, chained with `after`. */
@Serializable data class Ranks(val positions: List<Position>, val appended: List<Position>, val between: List<Between>)

fun ranks(pairs: Int): Ranks {
    val positions = (listOf(0, 1, 9, 10, 35, 36, 37, 699, 700, 1295, 1296, 1999, 46655, 46656, 1679615, 1679616, 60466175))
        .map { Position(it, Rank.at(it)) }
    var last: String? = null
    val appended = ArrayList<Position>()
    for (i in 1..2000) {
        last = Rank.after(last)
        if (i == 1 || i % 100 == 0) appended += Position(i, last!!)
    }
    // Long ranks with shared starts, which is where the old 128-character limit was.
    val digits = "0123456789abcdefghijklmnopqrstuvwxyz"
    val random = java.util.Random(20261224)
    fun tail(n: Int): String {
        val pool = if (random.nextBoolean()) digits else "01yz"
        return (0 until n).map { pool[random.nextInt(pool.length)] }.joinToString("").trimEnd('0') + "i"
    }
    val between = ArrayList<Between>()
    while (between.size < pairs) {
        val start = tail(random.nextInt(if (random.nextBoolean()) 6 else 200))
        var a: String? = if (random.nextBoolean()) start else start + tail(random.nextInt(40))
        var b: String? = if (random.nextBoolean()) start + tail(random.nextInt(40)) else tail(random.nextInt(200))
        when (random.nextInt(6)) {
            0 -> a = null
            1 -> b = null
        }
        if (a != null && b != null) {
            if (a == b) continue
            if (a > b) a = b.also { b = a }
        }
        // Nothing fits between some pairs ("x" and "x0i" do, "x" and "x0" never): Kotlin's own
        // answer is the only thing asked for, so a pair it refuses is left out.
        val result = runCatching { Rank.between(a, b) }.getOrNull() ?: continue
        between += Between(a, b, result)
    }
    return Ranks(positions, appended, between)
}

/**
 * One clock across devices: a shared log, a moment, and the session this device is timing. What
 * locks it, for how long it has run, and the line "Stop it here" appends.
 */
@Serializable data class LockCase(
    val log: String, val now: Long, val here: String?, val elsewhere: String?, val minutes: Int?, val stopped: String?,
)

fun lockCases(count: Int): List<LockCase> {
    val random = java.util.Random(20261227)
    fun <T> pick(vararg of: T): T = of[random.nextInt(of.size)]
    val base = 1_700_000_000_000L
    return (0 until count).map {
        // Around the two edges: a committed session's planned end, and ninety minutes of stopwatch.
        fun start() = base - pick(0L, 500L, 59_999L, 60_000L, 1_499_999L, 1_500_000L, 1_500_001L, 1_501_000L,
            5_399_999L, 5_400_000L, 5_400_001L, -30_000L, random.nextInt(8_000_000).toLong())
        val lines = (0 until random.nextInt(6)).map {
            val id = pick("s1", "s2", "s3", "s4")
            val started = start()
            val ended = if (random.nextInt(4) == 0) (started + random.nextInt(100_000)).toString() else ""
            listOf(id, "t1", started.toString(), ended, pick("0", "0", "60", "1500", "-1", "x"), if (ended.isEmpty()) "" else "60", "0",
                pick("", "stopped", "ran_out"), pick("", "sai", "SAI", "sai-work", "ann"), pick("", "Pixel 8", "iPhone")).joinToString("\t")
        }
        val now = base
        val here = pick(null, null, "s1", "s2")
        val read = oracle.cut.readSessions(oracle.cut.LogFiles(lines), setOf("t1"), "w", mutableListOf())
        val other = FocusLock.elsewhere(read.filter { it.endedAt == null }, here, { oracle.cut.isMine(it) }, now)
        val stopped = other?.let { s ->
            val actual = FocusLock.credit(s, now)
            oracle.cut.sessionLine(s.copy(endedAt = now, actualSecs = actual, outcome = oracle.cut.settled(actual, "stopped")))
        }
        LockCase(lines.joinToString("") { it + "\n" }, now, here, other?.let { oracle.cut.sessionLine(it) },
            other?.let { FocusLock.minutesIn(it, now) }, stopped)
    }
}

/**
 * A line typed into a view's capture bar, read as `captureIntoSmartList` reads it: no list names, so
 * a `~name` leaves the title and is spent on nothing.
 */
@Serializable data class TypedCase(
    val typed: String, val title: String, val date: String?, val time: String?, val priority: String?,
    val assignee: String?, val labels: List<String>,
)

fun typedCases(count: Int): List<TypedCase> {
    val random = java.util.Random(20261228)
    fun <T> pick(vararg of: T): T = of[random.nextInt(of.size)]
    val out = ArrayList<TypedCase>()
    while (out.size < count) {
        val typed = (0 until 1 + random.nextInt(7)).joinToString(pick(" ", " ", " ", "  ", "")) {
            pick("buy", "milk", "~", "~Work", "~ Work trips", "~5", "a~b", "~Errands~", "#bug", "#Bug", "#ui", "#", "#[", "!high", "!h", "!x",
                "@sai", "@SAI", "@batunii", "@nobody", "@", "friday", "tomorrow", "26/8", "2027-01-05", "aug 3", "next mon", "6pm",
                "18:30", "[[Call Bob]]", "[[nobody]]", "today", "may", "5")
        }
        val c = CaptureParse.parse(typed, today = TODAY, people = listOf("sai", "Batunii"), links = mapOf("call bob" to "9f1e"))
        // A time with no day is today or tomorrow by the wall clock, which a fixture cannot hold.
        if (c.time != null && c.spans.none { it.kind == ie.shoonya.yantra.data.capture.Captured.Kind.DATE }) continue
        out += TypedCase(
            typed, c.title, c.date?.toString(), c.time?.toString(), c.priority, c.assignee,
            c.labels.map(LabelCanon::wordFor).filter { it.isNotEmpty() }.distinctBy { LabelCanon.key(it) },
        )
    }
    return out
}

/**
 * A `#` being typed in a task's row: the draft under [caret], what the next keystroke makes of it
 * (`labelClosedBy`), what is left once the token is taken out, and the tags offered for the word.
 */
@Serializable data class DraftCase(
    val text: String, val caret: Int, val from: Int? = null, val typed: String? = null,
    val after: String, val afterCaret: Int, val closed: String? = null,
    val kept: String? = null, val keptCaret: Int? = null, val offered: List<String>? = null,
)

val DRAFT_LABELS = listOf("bug", "Bugfix", "home", "Home-office", "debug", "work", "Σας", "İpek", "ui_2", "x")

fun labelDraftCases(count: Int): List<DraftCase> {
    val random = java.util.Random(20261230)
    fun <T> pick(vararg of: T): T = of[random.nextInt(of.size)]
    return (0 until count).map {
        val text = (0 until random.nextInt(6)).joinToString("") {
            pick("buy", " ", " ", " ", "#", "#", "#bug", "#Bu", "#ho", "#ome", "#σ", "#İ", "a#b", "##", "#é", "#!", "#a.b", "#\uD800\uDC00",
                "\n", "\t", "\u00a0", "\u2028", "x".repeat(40), "#" + "y".repeat(41), "_", "-", "ui", "5", "work ")
        }
        val caret = if (random.nextBoolean()) text.length else random.nextInt(text.length + 3) - 1
        val at = caret.coerceIn(0, text.length)
        // Mostly the keystroke that closes a word; otherwise something that must not.
        val typedIn = pick(" ", " ", " ", "\n", "\t", "a", "#", "\u00a0", "  ")
        val after = if (random.nextInt(8) == 0) text + typedIn else text.substring(0, at) + typedIn + text.substring(at)
        val afterCaret = if (random.nextInt(8) == 0) at else at + 1
        val draft = CaptureParse.labelDraft(text, caret)
        val closed = if (caret == at) CaptureParse.labelClosedBy(text, caret, after, afterCaret) else null
        val kept = draft?.let { (span, _) -> CaptureParse.withoutToken(text, span) }
        DraftCase(
            text, caret, draft?.first?.first, draft?.second, after, afterCaret, closed?.second,
            kept?.first, kept?.second, draft?.let { (_, typed) -> CaptureParse.labelSuggestions(typed, DRAFT_LABELS) },
        )
    }
}

/** What a line becomes as its marker is typed; [type] is what it is already. */
@Serializable data class MarkerCase(val text: String, val type: String, val become: String? = null, val rest: String? = null)

fun markerCases(count: Int): List<MarkerCase> {
    val random = java.util.Random(20261229)
    fun <T> pick(vararg of: T): T = of[random.nextInt(of.size)]
    val types = arrayOf("paragraph", "bullet", "numbered", "heading", "task")
    fun case(text: String, type: String) = BlockMarkdown.match(text, type).let { MarkerCase(text, type, it?.type, it?.rest) }
    val fixed = listOf("# ", "## ", "### ", "#### ", "##### ", "- ", "* ", "+ ", "1. ", "12) ", "[] ", "[ ] ", "[x] ", "[X] ",
        "## Today", "- milk", "see item 1. here", "a - b", " - x", "\u0661. x", "- \u0301x", "#\n", "-\u00a0x", "1.x")
    return fixed.flatMap { text -> types.map { case(text, it) } } + (0 until count).map {
        val start = pick("", "", "#", "##", "###", "####", "-", "*", "+", "1", "42", "\u0661", "[", "[ ", "[x", "[]", "[y")
        val middle = pick("", "", ".", ")", "]", ".]", " ")
        val tail = (0 until random.nextInt(5)).joinToString("") { pick(" ", " ", "a", "#", "-", "]", "\n", "\u0301", "\uD83D\uDE00") }
        case(start + middle + tail, pick(*types))
    }
}

/**
 * A line dragged from [from] to [to]: where its run ends, the slot a drop means when only the lines a
 * list shows were counted, and the page after `moveBlock` and the normaliser.
 */
@Serializable data class RunCase(
    val page: String, val from: Int, val to: Int, val listPage: Boolean, val end: Int? = null, val slot: Int, val moved: String,
)

/** Lines of every kind at every depth, legal or not, for moving and selecting. */
fun randomLines(random: java.util.Random, count: Int): List<String> = (0 until count).map { n ->
    fun <T> pick(vararg of: T): T = of[random.nextInt(of.size)]
    val indent = pick("", "", "", "\u00bb ", "\u00bb \u00bb ", "\u00bb \u00bb \u00bb ")
    indent + pick("- [ ] task $n ^t$n", "- [x] done $n ^t$n done:2026-12-01 by:sai", "- [~] going $n ^t$n on:sai", "- [ ] no id $n",
        "- bullet $n", "1. number $n", "# head $n", "note $n", "", "![[ink:i$n]]", "![[image:p$n]]",
        "@ 2026-12-24 meeting $n ^e$n", "@ 2026-12-24 sitting $n ^s$n for:t1")
}

fun runCases(count: Int): List<RunCase> {
    val random = java.util.Random(20261230)
    return (0 until count).map {
        val doc = PageCodec.decode(page("2026-12-24T10:00:00Z", "d", *randomLines(random, random.nextInt(9)).toTypedArray()))
        val blocks = doc.blocks
        val from = random.nextInt(blocks.size + 2) - 1
        val to = random.nextInt(blocks.size + 4) - 2
        val listPage = random.nextBoolean()
        val slot = if (!listPage) to else BlockRuns.slotAmong(blocks, from, to) { b -> b is TaskRef || (b is EventRef && b.forTaskId == null) }
        val moved = oracle.cut.normalized(BlockRuns.move(blocks, from, slot))
        RunCase(
            PageCodec.encode(doc), from, to, listPage, if (from in blocks.indices) BlockRuns.end(blocks, from) else null, slot,
            PageCodec.encode(doc.copy(blocks = moved)),
        )
    }
}

/**
 * A selection on a page from (block, offset) to (block, offset), either way round: what Copy puts on
 * the clipboard, what Delete leaves and takes, and the page after each mark. [picked] is a set of
 * whole lines, for the clipboard of a multi-select. Pages are written as their bodies.
 */
@Serializable data class SelectionCase(
    val page: String, val fromBlock: Int, val fromOffset: Int, val toBlock: Int, val toOffset: Int,
    val copy: String, val deleted: String, val removed: String, val highlighted: String, val underlined: String,
    val picked: List<Int>, val pickedCopy: String,
)

fun selectionCases(count: Int): List<SelectionCase> {
    val random = java.util.Random(20270101)
    fun <T> pick(vararg of: T): T = of[random.nextInt(of.size)]
    fun words(): String = (0..random.nextInt(5)).joinToString("") {
        pick("alpha", "be ta", " ", "  ", "==", "<u>", "</u>", "*", "**", "`", "==hi==", "<u>un</u>", "**bo**", "== x", "é", "\uD83D\uDE00", "x.", "[[Mi|^t1]]")
    }
    fun line(n: Int): String {
        val indent = pick("", "", "", "\u00bb ", "\u00bb \u00bb ")
        return indent + when (random.nextInt(12)) {
            0 -> "- [ ] ${words()} ^t$n"
            1 -> "- [x] ${words()} ^t$n done:2026-12-01 by:sai"
            2 -> "- ${words()}"
            3 -> "1. ${words()}"
            4 -> "# ${words()}"
            5 -> pick("![[ink:i$n]]", "![[image:p$n]]")
            6 -> pick("@ 2026-12-24 ${words()} ^e$n", "@ 2026-12-24 sitting ^s$n for:t1")
            else -> words()
        }
    }
    return (0 until count).map {
        val doc = PageCodec.decode(page("2026-12-24T10:00:00Z", "d", *Array(1 + random.nextInt(6)) { line(it) }))
        val blocks = doc.blocks
        fun point(): PageText.Point {
            val k = random.nextInt(blocks.size)
            val text = PageText.textOf(blocks[k]).orEmpty()
            var at = pick(0, text.length, random.nextInt(text.length + 1), random.nextInt(text.length + 1), -1, text.length + 2)
            // A field never puts its caret inside a surrogate pair.
            if (at in 1 until text.length && text[at].isLowSurrogate() && text[at - 1].isHighSurrogate()) at--
            return PageText.Point(k, at)
        }
        val from = point()
        val to = if (random.nextInt(4) == 0) PageText.Point(from.block, point().offset.coerceIn(0, PageText.textOf(blocks[from.block]).orEmpty().length)).let { p ->
            val text = PageText.textOf(blocks[p.block]).orEmpty()
            if (p.offset in 1 until text.length && text[p.offset].isLowSurrogate()) PageText.Point(p.block, p.offset - 1) else p
        } else point()
        fun body(b: List<Block>) = PageCodec.encodeLines(b)
        val deleted = PageText.delete(blocks, from, to)
        val picked = blocks.indices.filter { random.nextBoolean() }
        SelectionCase(
            PageCodec.encode(doc), from.block, from.offset, to.block, to.offset,
            oracle.cut.forClipboard(PageText.copy(blocks, from, to)).trimEnd('\n'),
            body(oracle.cut.normalized(deleted.blocks)), body(deleted.removed),
            body(oracle.cut.normalized(PageText.mark(blocks, from, to, Markdown.Kind.HIGHLIGHT))),
            body(oracle.cut.normalized(PageText.mark(blocks, from, to, Markdown.Kind.UNDERLINE))),
            picked, oracle.cut.forClipboard(picked.map { blocks[it] }).trimEnd('\n'),
        )
    }
}

/** A selection after a mark was toggled: the text, and where the selection lands (end exclusive). */
@Serializable data class Toggled(val text: String, val from: Int, val to: Int)

/**
 * A string of inline markdown: every run (`KIND outer inner`, ends exclusive), what is left without
 * the markers, and what a selection from [start] to [end] does with each mark.
 */
@Serializable data class InlineCase(
    val text: String, val runs: List<String>, val plain: String, val withoutLinks: String, val start: Int, val end: Int,
    val highlight: Toggled? = null, val underline: Toggled? = null, val highlighted: Boolean, val underlined: Boolean,
    /** `Links.draft` with the caret at [start]: where the `[[` is and what was typed since. */
    val draftAt: Int? = null, val draft: String? = null,
)

fun inlineCases(count: Int): List<InlineCase> {
    val random = java.util.Random(20261231)
    fun <T> pick(vararg of: T): T = of[random.nextInt(of.size)]
    fun case(text: String, a: Int, b: Int): InlineCase {
        // A selection never splits a surrogate pair on a screen.
        fun whole(i: Int) = if (i in 1 until text.length && text[i].isLowSurrogate() && text[i - 1].isHighSurrogate()) i - 1 else i
        val start = whole(a)
        val end = whole(b)
        fun toggled(kind: Markdown.Kind) = Markdown.toggleMark(text, start, end, kind)?.let { (t, r) -> Toggled(t, r.first, r.last + 1) }
        return InlineCase(
            text,
            Markdown.runs(text).map { "${it.kind} ${it.outer.first} ${it.outer.last + 1} ${it.inner.first} ${it.inner.last + 1}" },
            Markdown.plain(text), Markdown.plain(Links.plain(text)), start, end,
            toggled(Markdown.Kind.HIGHLIGHT), toggled(Markdown.Kind.UNDERLINE),
            Markdown.isMarked(text, start, end, Markdown.Kind.HIGHLIGHT), Markdown.isMarked(text, start, end, Markdown.Kind.UNDERLINE),
            Links.draft(text, start)?.first?.first, Links.draft(text, start)?.second,
        )
    }
    val fixed = listOf("**ship it**", "*ship it*", "`ship it`", "***both***", "**a *b* c**", "`a *b* c`", "`**not bold**`", "2 * 3",
        "**bold", "***a* b**", "`2 * 3`", "50% * ", "now ==look here== please", "a == b", "x == y == z", "=====", "== x ==", "<u> x </u>",
        "`a ==b== <u>c</u>`", "`x ==` ==y==", "==**ship it**==", "**ship ==now==**", "==<u>both</u>==", "==a ==b== c==",
        "**a ==b** c==", "See [[Call Bob|^abc]] ==before **Friday**== and <u>then</u>")
    val selections = listOf("read the brief" to (5 to 8), "read the brief" to (4 to 9), "a   b" to (1 to 4),
        "read ==the brief== now" to (9 to 13), "a ==b== c d" to (4 to 11), "read the brief" to (8 to 5), "one **two** three" to (4 to 11),
        "one <u>**two**</u> three" to (7 to 14))
    val tokens = arrayOf("**", "**", "*", "*", "***", "`", "==", "==", "=", "<u>", "<u>", "</u>", "</u>", " ", " ", " ", "a", "b", "word",
        "\n", "\u00a0", "\u2028", "\u000b", "\u001c", "\u0085", "\u00e9", "\u0301", "\uD83D\uDE00", "[[x|^1]]", "[[", "]]", "|")
    return fixed.map { case(it, 0, it.length) } + selections.map { (t, r) -> case(t, r.first, r.second) } + (0 until count).map {
        val text = (0 until random.nextInt(14)).joinToString("") { pick(*tokens) }
        case(text, random.nextInt(text.length + 3) - 1, random.nextInt(text.length + 3) - 1)
    }
}

fun main(args: Array<String>) {
    when (args[0]) {
        // small <which> <out>: the fixtures of Small.kt.
        "small" -> small(args[1], args[2])
        // lines <in.json: array of strings> <out.json>
        "lines" -> {
            val sources = FilterJson.decodeFromString(ListSerializer(String.serializer()), File(args[1]).readText())
            val cases = sources.map { src ->
                val b = PageCodec.decodeBlock(src)
                LineCase(src, b::class.simpleName.orEmpty(), PageCodec.encodeBlock(stripRaw(b)), PageCodec.encodeBlock(b))
            }
            File(args[2]).writeText(kotlinx.serialization.json.Json { prettyPrint = true }.encodeToString(ListSerializer(LineCase.serializer()), cases))
        }
        // roundtrip <in dir of .md> <out dir>
        "roundtrip" -> {
            val out = File(args[2]); out.mkdirs()
            File(args[1]).listFiles { f -> f.name.endsWith(".md") }!!.sortedBy { it.name }.forEach { f ->
                File(out, f.name).writeText(PageCodec.encode(PageCodec.decode(f.readText())))
            }
        }
        // workspace <clone> <out>: what 17d0beb makes of every page and registry in a clone, each
        // written to <out> under its own path — the other half of RoundTripRunnerTests' output.
        "workspace" -> {
            val root = File(args[1]); val out = File(args[2])
            fun put(rel: String, text: String) { File(out, rel).also { it.parentFile.mkdirs() }.writeText(text) }
            listOf("pages", "archive/pages").forEach { dir ->
                File(root, dir).listFiles { f -> f.isFile && f.name.endsWith(".md") }.orEmpty().forEach {
                    put("$dir/${it.name}", PageCodec.encode(PageCodec.decode(it.readText())))
                }
            }
            File(root, ".yantra/manifest.json").takeIf { it.exists() }?.let {
                put(".yantra/manifest.json", FilterJson.encodeToString(Manifest.serializer(), FilterJson.decodeFromString(Manifest.serializer(), it.readText())))
            }
            File(root, ".yantra/meta/labels.json").takeIf { it.exists() }?.let {
                val l = ListSerializer(LabelDef.serializer())
                put(".yantra/meta/labels.json", FilterJson.encodeToString(l, FilterJson.decodeFromString(l, it.readText())))
            }
            File(root, ".yantra/meta/properties.json").takeIf { it.exists() }?.let {
                val l = ListSerializer(PropertyDef.serializer())
                put(".yantra/meta/properties.json", FilterJson.encodeToString(l, FilterJson.decodeFromString(l, it.readText())))
            }
            File(root, ".yantra/meta/smartlists").listFiles { f -> f.name.endsWith(".json") }.orEmpty().forEach {
                put(".yantra/meta/smartlists/${it.name}",
                    FilterJson.encodeToString(SmartListDef.serializer(), FilterJson.decodeFromString(SmartListDef.serializer(), it.readText())))
            }
        }
        // filterfile <in.json: array of strings> <out.json>: what parseFilter and applyOnCreateFor make of each.
        "filterfile" -> write(args[2], FilterCase.serializer(),
            FilterJson.decodeFromString(ListSerializer(String.serializer()), File(args[1]).readText())
                .mapIndexed { i, src -> filterCase("$i", src) })
        "status" -> write(args[1], StatusCase.serializer(), statusCases())
        "embeds" -> write(args[1], EmbedCase.serializer(), embedCases())
        "merge" -> write(args[1], MergeCase.serializer(), mergeCases())
        "filters" -> write(args[1], FilterCase.serializer(), filterCases())
        "log" -> write(args[1], SessionCase.serializer(), sessionCases())
        // logmerge <out.json> [cases]
        "lock" -> write(args[1], LockCase.serializer(), lockCases(args.getOrNull(2)?.toInt() ?: 300))
        "typed" -> write(args[1], TypedCase.serializer(), typedCases(args.getOrNull(2)?.toInt() ?: 500))
        "markers" -> write(args[1], MarkerCase.serializer(), markerCases(args.getOrNull(2)?.toInt() ?: 600))
        "runs" -> write(args[1], RunCase.serializer(), runCases(args.getOrNull(2)?.toInt() ?: 600))
        "inline" -> write(args[1], InlineCase.serializer(), inlineCases(args.getOrNull(2)?.toInt() ?: 1500))
        "labeldraft" -> write(args[1], DraftCase.serializer(), labelDraftCases(args.getOrNull(2)?.toInt() ?: 1500))
        "search" -> write(args[1], SearchWorld.serializer(), searchWorlds(args.getOrNull(2)?.toInt() ?: 150))
        "stats" -> write(args[1], StatsCase.serializer(), statsCases(args.getOrNull(2)?.toInt() ?: 100))
        "notify" -> write(args[1], NotifyCase.serializer(), notifyCases(args.getOrNull(2)?.toInt() ?: 200))
        "week" -> write(args[1], WeekCase.serializer(), weekCases(args.getOrNull(2)?.toInt() ?: 300))
        // timeline <out.json> [drags]
        "timeline" -> File(args[1]).writeText(kotlinx.serialization.json.Json.encodeToString(TimelineCases.serializer(), timelineCases(args.getOrNull(2)?.toInt() ?: 600)) + "\n")
        "rowmeta" -> write(args[1], RowCase.serializer(), rowCases(args.getOrNull(2)?.toInt() ?: 1500))
        "views" -> writeViews(args[1], args[2].toInt(), args[3].toInt())
        "selection" -> write(args[1], SelectionCase.serializer(), selectionCases(args.getOrNull(2)?.toInt() ?: 600))
        "logmerge" -> write(args[1], LogCase.serializer(), logCases(args.getOrNull(2)?.toInt() ?: 200))
        // pagemerge <out.json> [cases]
        "pagemerge" -> write(args[1], PageCase.serializer(), pageCases(args.getOrNull(2)?.toInt() ?: 200))
        // registry <out.json> [cases]
        "registry" -> File(args[1]).writeText(pretty.encodeToString(Labels.serializer(), labels(args.getOrNull(2)?.toInt() ?: 300)) + "\n")
        // rules <in.json: array of filters> <out.json> [typed rules]
        "rules" -> File(args[2]).writeText(pretty.encodeToString(RuleCases.serializer(), ruleCases(
            FilterJson.decodeFromString(ListSerializer(String.serializer()), File(args[1]).readText()), args.getOrNull(3)?.toInt() ?: 1200)) + "\n")
        "palette" -> File(args[1]).writeText(pretty.encodeToString(PaletteCases.serializer(), paletteCases()) + "\n")
        "words" -> write(args[1], WordCase.serializer(), wordCases())
        // ranks <out.json> [random pairs]
        "ranks" -> File(args[1]).writeText(kotlinx.serialization.json.Json { prettyPrint = true }.encodeToString(
            Ranks.serializer(), ranks(args.getOrNull(2)?.toInt() ?: 300)))
        // one page from a file, re-encoded, to stdout
        "page" -> print(PageCodec.encode(PageCodec.decode(File(args[1]).readText())))
        "json" -> {
            val todayFilter = Filter.All(listOf(Filter.Type("task"), Filter.Done(false), Filter.AnyOf(listOf(
                Filter.Prop(defId = "builtin-due", op = Op.LTE, dateRel = DateRel.TODAY_END),
                Filter.Prop(defId = "builtin-deadline", op = Op.LTE, dateRel = DateRel.TODAY_END)))))
            val cases = listOf(
                JsonCase("properties.json", FilterJson.encodeToString(ListSerializer(PropertyDef.serializer()), builtInProperties())),
                JsonCase("labels-empty.json", FilterJson.encodeToString(ListSerializer(LabelDef.serializer()), emptyList())),
                JsonCase("labels.json", FilterJson.encodeToString(ListSerializer(LabelDef.serializer()), listOf(
                    LabelDef(":label:sync", "sync", 0xFF5D8F52), LabelDef("ws:label:bare", "bare"),
                    LabelDef("w:label:e", "\u001b\u007f\t\n\r\b\u000c é /   😀 \\ \"", 0),
                    LabelDef("w:label:q", "quo\"te\\ \u0001 é /  ", 4294967295)))),
                JsonCase("manifest-new.json", FilterJson.encodeToString(Manifest.serializer(), Manifest(name = "v2-tasks", createdAt = 1788177735338))),
                JsonCase("manifest-upgraded.json", FilterJson.encodeToString(Manifest.serializer(),
                    FilterJson.decodeFromString(Manifest.serializer(), """{"formatVersion":1,"name":"old","createdAt":5}""").copy(formatVersion = 2))),
                JsonCase("manifest-full.json", FilterJson.encodeToString(Manifest.serializer(), Manifest(formatVersion = 3, name = "x", createdAt = 1, epoch = 4, archiveAfterDays = 30))),
                JsonCase("manifest-missing-version-reads-as", FilterJson.decodeFromString(Manifest.serializer(), """{"name":"a","createdAt":1}""").formatVersion.toString()),
                JsonCase("today.json", FilterJson.encodeToString(SmartListDef.serializer(), SmartListDef(
                    nodeId = "today-id",
                    filterJson = FilterJson.encodeToString(Filter.serializer(), todayFilter),
                    sortJson = FilterJson.encodeToString(ListSerializer(SortSpec.serializer()), listOf(SortSpec(by = SortBy.PROP_DATE, defId = "builtin-due"))),
                    homeParentId = "inbox-id",
                    applyOnCreateJson = deriveApplyOnCreate(todayFilter).takeIf { it.isNotEmpty() }
                        ?.let { FilterJson.encodeToString(ListSerializer(ApplyOnCreate.serializer()), it) }))),
                JsonCase("high.json", FilterJson.encodeToString(SmartListDef.serializer(), SmartListDef(
                    nodeId = "high-id",
                    filterJson = FilterJson.encodeToString(Filter.serializer(), Filter.All(listOf(Filter.Type("task"), Filter.Done(false),
                        Filter.Prop(defId = "builtin-priority", op = Op.EQ, text = "High")))),
                    sortJson = FilterJson.encodeToString(ListSerializer(SortSpec.serializer()), listOf(SortSpec(by = SortBy.CREATED, desc = true))),
                    homeParentId = "inbox-id",
                    applyOnCreateJson = FilterJson.encodeToString(ListSerializer(ApplyOnCreate.serializer()),
                        listOf(ApplyOnCreate(defId = "builtin-priority", text = "High")))))),
                JsonCase("filter-every-kind.json", FilterJson.encodeToString(Filter.serializer(), Filter.All(listOf(
                    Filter.AnyOf(listOf(Filter.Not(Filter.InProgress(true)), Filter.HasLabel(":label:x"), Filter.InWorkspace("w1"))),
                    Filter.Prop(defId = "d", op = Op.GTE, number = 5.0),
                    Filter.Prop(defId = "d", op = Op.LT, number = 0.5),
                    Filter.Prop(defId = "d", op = Op.LT, number = 1.0E7),
                    Filter.Prop(defId = "d", op = Op.LT, number = 1.25E-4),
                    Filter.Prop(defId = "d", op = Op.NEQ, number = -3.0),
                    Filter.Prop(defId = "d", op = Op.EQ, date = 1788177735338),
                    Filter.Prop(defId = "d", op = Op.EQ, bool = true),
                    Filter.Prop(defId = "d", op = Op.IS_SET),
                    Filter.Prop(defId = "d", op = Op.NOT_SET, text = "t"),
                )))),
                JsonCase("sort-every-kind.json", FilterJson.encodeToString(ListSerializer(SortSpec.serializer()), listOf(
                    SortSpec(SortBy.PROP_NUMBER, "n", desc = true, nullsLast = false), SortSpec(SortBy.PROP_TEXT, "t"), SortSpec(SortBy.TITLE)))),
                JsonCase("apply-every-kind.json", FilterJson.encodeToString(ListSerializer(ApplyOnCreate.serializer()), listOf(
                    ApplyOnCreate("a", number = 2.0), ApplyOnCreate("b", date = 7), ApplyOnCreate("c", bool = false, dateRel = DateRel.TODAY_START)))),
                JsonCase("select-empty.json", FilterJson.encodeToString(SelectConfig.serializer(), SelectConfig())),
                JsonCase("select-bare-option.json", FilterJson.encodeToString(SelectConfig.serializer(), SelectConfig(listOf(SelectOption("Just a word"))))),
                JsonCase("smartlist-scoped.json", FilterJson.encodeToString(SmartListDef.serializer(),
                    SmartListDef(nodeId = "n", scopeRootId = "r", filterJson = "{\"kind\":\"done\",\"value\":true}"))),
                JsonCase("numbers.json", FilterJson.encodeToString(ListSerializer(ApplyOnCreate.serializer()), listOf(
                    0.0, -0.0, 1.0, 0.1, 0.001, 0.0009999, 9999999.0, 10000000.0, 123456789.125, 1.0E21, 1.0E-7, 2.5E-10,
                    // Not Double.MIN_VALUE: for a subnormal whose shortest form is one digit, the JVM
                    // picks the closest *two*-digit decimal (4.9E-324, not 5.0E-324). No smart-list
                    // number is ever that small, and the Swift side does not reproduce it.
                    Double.MAX_VALUE, 1.0 / 3.0, 100.0, 12345.678,
                ).map { ApplyOnCreate("n", number = it) })),
            )
            File(args[1]).writeText(kotlinx.serialization.json.Json { prettyPrint = true }.encodeToString(ListSerializer(JsonCase.serializer()), cases))
        }
    }
}
