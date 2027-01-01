package ie.shoonya.yantra.ui.node

import ie.shoonya.yantra.data.db.NodeType

/**
 * Block-level markdown: the marker you type at the start of a line, and what the line becomes.
 *
 * Only the *block* shapes are here. Inline emphasis (`**bold**`) is deliberately absent — it is
 * rendered from the markers stored in the text itself and never changes what kind of block this is
 * (see `InlineText`), as are links.
 *
 * Lives in its own file, away from the screen, because it is the half of the feature that can be
 * tested: whether "## " means a heading is a question with an answer, and it should not need an
 * emulator and a keyboard to ask it.
 */
internal object BlockMarkdown {

    /**
     * Longest marker first.
     *
     * `## ` has to be tried before `# `, or a level-two heading is matched by the level-one rule
     * and the second hash is left in the text. They both land on the same block type here, so
     * nothing observable turned on it yet — but the ordering is the kind of thing that is true
     * until someone adds `#> ` and then silently is not.
     */
    private val MARKERS: List<Pair<Regex, String>> = listOf(
        Regex("^#### ") to NodeType.HEADING,
        Regex("^### ") to NodeType.HEADING,
        Regex("^## ") to NodeType.HEADING,
        Regex("^# ") to NodeType.HEADING,
        Regex("^[-*+] ") to NodeType.BULLET,
        Regex("""^\d+[.)] """) to NodeType.NUMBERED,
        Regex("""^\[[ xX]?] """) to NodeType.TASK,
    )

    /** What a line has just become, and what is left of its text once the marker is eaten. */
    data class Become(val type: String, val rest: String)

    /**
     * The marker [text] starts with, if it names a kind this block is not already.
     *
     * Null for everything else, including a marker that names the kind the block already has —
     * typing `- ` in a bullet is someone writing a dash, not asking for a bullet again.
     */
    fun match(text: String, currentType: String): Become? {
        for ((marker, becomes) in MARKERS) {
            val hit = marker.find(text) ?: continue
            // The first marker that matches decides, whether or not it is a useful answer. Carrying
            // on down the list after a match would let "- " fall through to some later rule the
            // moment it was already a bullet, which is not what the line says.
            if (becomes == currentType) return null
            return Become(becomes, text.removeRange(hit.range))
        }
        return null
    }

    /**
     * The text left once the marker is eaten, when [new] starts with the marker of the kind an
     * *empty* block already is — or null.
     *
     * On an empty "1." line, typing "1. " is starting the list, not writing a number into it: it
     * stayed as text and the line read "1. 1. gh" (seen on the phone, 2026-12-22). With words
     * already on the line the marker is still just typing — see [match].
     */
    fun startsEmptyAgain(old: String, new: String, currentType: String): String? {
        for ((marker, becomes) in MARKERS) {
            val hit = marker.find(new) ?: continue
            if (becomes != currentType) return null
            // Empty apart from the marker being typed: "1" then "." then the space arrives one key
            // at a time, so by the space the line already holds "1.".
            return if (hit.value.startsWith(old)) new.removeRange(hit.range) else null
        }
        return null
    }

    /**
     * Where Enter landed: the index in [new] of a line break the keyboard just added, or null.
     *
     * Looked for in the span that actually changed — the text between what the two values share at
     * the start and at the end — not only at the first changed character. A keyboard often makes
     * Enter one edit with a correction to the word before it (an automatic space, an autocorrect),
     * so the first change was that and not the break; the break was then kept *inside* the block,
     * and a list item read "1." over a second line of its own words (seen on the phone, 2026-12-22).
     */
    fun enterAt(old: String, new: String): Int? {
        if (new.count { it == '\n' } <= old.count { it == '\n' }) return null
        var start = 0
        val shortest = minOf(old.length, new.length)
        while (start < shortest && old[start] == new[start]) start++
        var end = 0
        while (end < shortest - start && old[old.length - 1 - end] == new[new.length - 1 - end]) end++
        val changed = start until new.length - end
        return changed.firstOrNull { new[it] == '\n' }
    }
}
