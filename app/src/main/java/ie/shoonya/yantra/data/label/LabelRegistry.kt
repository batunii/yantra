package ie.shoonya.yantra.data.label

import ie.shoonya.yantra.data.workspace.LabelDef
import ie.shoonya.yantra.data.workspace.WorkspaceReconciler

/**
 * One workspace's `labels.json`, held to the rule that a name is one label.
 *
 * The file is a list, and nothing about a list stops it saying the same name twice. It has: a
 * recolour used to be written into whichever workspace happened to be first, under the id the
 * label had in the workspace it came from, so a registry can hold `:label:questions` and
 * `<workspace>:label:questions` side by side — two entries, two colours, one tag. The index keyed
 * them by name and kept whichever it read last, so the colour on screen was decided by the order
 * of a file nobody looks at, and a recolour of the "other" one appeared not to take.
 *
 * What makes two names the same is [LabelCanon.key]: case and surrounding whitespace are ignored,
 * nothing else is. An id is not consulted at all — within a workspace it is a function of the name
 * ([WorkspaceReconciler.idFor]), and an entry that says otherwise is simply wrong about itself.
 *
 * Tasks are not touched by any of this and do not need to be. A task names its tags by *word* on
 * its own line, never by id, so there is nothing pointing at the entry that goes; and a saved
 * filter that remembered an id is matched by the name in it ([LabelCanon.sameTag]), whichever
 * prefix the id carries.
 */
object LabelRegistry {

    /**
     * [defs] with every name said once, each under the id this workspace gives it.
     *
     * Of several entries for one name:
     *  - the **place** and the **spelling** are the first one's — a tag is spelled the way it was
     *    first written, and the file keeps its order;
     *  - the **colour** is one somebody chose, if any entry has one, over a colour that is only the
     *    palette's default for the name or no colour at all; and between two chosen colours the
     *    later entry's, because entries are appended as they are written and the later one is the
     *    more recent decision.
     *
     * Returns [defs] itself when there is nothing to change, so a caller can tell without comparing.
     */
    fun merged(workspaceId: String, defs: List<LabelDef>): List<LabelDef> {
        val byKey = LinkedHashMap<String, LabelDef>()
        for (def in defs) {
            val key = LabelCanon.key(def.name)
            if (key.isEmpty()) continue   // not a tag anything could carry
            val id = WorkspaceReconciler.idFor(workspaceId, key)
            val first = byKey[key]
            byKey[key] =
                if (first == null) def.copy(id = id)
                else first.copy(color = if (chosen(def) || !chosen(first)) def.color ?: first.color else first.color)
        }
        val out = byKey.values.toList()
        return if (out == defs) defs else out
    }

    /** The entry for [name] in [defs], by the same rule that makes two entries one. */
    fun find(defs: List<LabelDef>, name: String): LabelDef? {
        val key = LabelCanon.key(name)
        return defs.firstOrNull { LabelCanon.key(it.name) == key }
    }

    /** A colour that was picked, as against one the palette seeded from the name or none. */
    private fun chosen(def: LabelDef): Boolean =
        def.color != null && def.color != LabelPalette.defaultFor(def.name)
}
