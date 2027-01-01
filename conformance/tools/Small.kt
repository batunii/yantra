package oracle

import ie.shoonya.yantra.data.filter.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import kotlin.random.Random

// The smaller rules the iPhone app took on together: each asked of Android's own source.

@Serializable data class PlaceCase(val id: String, val slug: String? = null)
@Serializable data class AbsentCase(val rule: String, val open: List<PlaceCase>, val absent: List<PlaceCase>, val notes: List<String>)

/** Rules that name workspaces by this device's ids, by another's, with and without a slug, nested. */
fun absentCases(n: Int): List<AbsentCase> {
    val r = Random(20270101)
    val slugs = listOf(null, null, "sai/notes", "Sai/Notes", "napkin-studio/Napkin", "someone/else", "caf\u00e9/\u0130x", "", "  ")
    val ids = listOf("", "here-1", "here-2", "other-1", "other-2", "other-3")
    fun clause(): Filter = Filter.InWorkspace(ids.random(r), slugs.random(r))
    fun rule(depth: Int): Filter = when (if (depth == 0) 0 else r.nextInt(5)) {
        1 -> Filter.All(List(r.nextInt(4)) { rule(depth - 1) })
        2 -> Filter.AnyOf(List(r.nextInt(4)) { rule(depth - 1) })
        3 -> Filter.Not(rule(depth - 1))
        4 -> Filter.Done(r.nextBoolean())
        else -> clause()
    }
    return List(n) {
        val open = ids.take(3).filter { r.nextInt(4) > 0 }.map { Place(it, slugs.random(r)) }
        val f = rule(3)
        val absent = f.workspacesAbsent(open)
        AbsentCase(
            FilterJson.encodeToString(Filter.serializer(), f), open.map { PlaceCase(it.id, it.slug) },
            absent.map { PlaceCase(it.workspaceId, it.slug) }, absenceNotes(absent),
        )
    }
}

fun small(what: String, out: String) {
    val json = when (what) {
        "absent" -> pretty.encodeToString(ListSerializer(AbsentCase.serializer()), absentCases(300))
        else -> error("no such fixture: $what")
    }
    File(out).writeText(json + "\n")
}
