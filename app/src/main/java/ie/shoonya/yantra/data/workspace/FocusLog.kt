package ie.shoonya.yantra.data.workspace

/**
 * Which line of the focus log is a session's current one — the one rule every reader and the
 * conflict merge share.
 *
 * A session is appended when it starts and again when it ends, so most ids have two lines and the
 * closing one wins. That used to be put as "the last line wins", which was the same thing while only
 * the device that started a session could end it. It is not any more: a session left running on a
 * phone can be stopped from the laptop ("Stop it here"), and the phone, offline at the time, may
 * stop it too before it hears. Two closing lines for one id, in whichever order a merge laid them.
 *
 * **The earliest end wins.** A session is over the first time anybody, anywhere, stops it; a later
 * stop is a device that had not heard yet, and its extra minutes were not given to anything the
 * other device did not already close. Order-free, so a merge that took the halves the other way
 * round lands on the same session — "last wins" could not promise that once there were two ends.
 *
 * An id with no closing line keeps its last opening line, as before. Every log written before this
 * rule has at most one closing line per id, so it reads exactly as it did.
 *
 * Ids keep the position of their first line, so the file a merge writes stays in the order it grew.
 */
object FocusLog {
    /** The end time on a raw line, or null for a start line (or one too short to say). */
    fun endedAt(line: String): Long? = line.split('\t').getOrNull(3)?.toLongOrNull()

    fun <T> collapse(items: Iterable<T>, id: (T) -> String, endedAt: (T) -> Long?): List<T> {
        val kept = LinkedHashMap<String, T>()
        for (item in items) {
            val key = id(item)
            val held = kept[key]
            if (held == null || wins(endedAt(item), endedAt(held))) kept[key] = item
        }
        return kept.values.toList()
    }

    /** Raw log lines, one per id. */
    fun collapseLines(lines: Iterable<String>): List<String> =
        collapse(lines, { it.substringBefore('\t') }, ::endedAt)

    /** Whether a line ending at [challenger] replaces one ending at [held]. */
    private fun wins(challenger: Long?, held: Long?): Boolean = when {
        held == null -> true // nothing closed yet: a later line, open or closed, is newer news
        challenger == null -> false // a start line never reopens a session that has ended
        else -> challenger < held // two ends: the first stop anywhere is when it stopped
    }
}
