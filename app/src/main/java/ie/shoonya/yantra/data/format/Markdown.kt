package ie.shoonya.yantra.data.format

/**
 * Where the app agrees with itself about what `**bold**` means.
 *
 * Emphasis lives in the stored text — a block is an arbitrary string, so the markers simply sit in
 * it, stay greppable, survive export and sync, and are what you typed. That makes *reading* them a
 * property of the format rather than of any one screen, which is why the rules are here and not
 * beside a `SpanStyle`.
 *
 * **Prose only.** A note, a heading, a bullet — things written to be read. A task title is not prose
 * but a name, and it is deliberately literal: it appears on surfaces that cannot style anything at
 * all (a widget, a notification, the archive, the focus screen), where emphasis could only be
 * dropped or shown raw. Rather than have a title mean one thing on a page and another in a widget,
 * it means exactly the characters it contains, everywhere.
 *
 * Rendering hides the markers except on the run under the caret, where they show dimmed — see
 * `InlineText` for the offset table that keeps the caret honest. The stored text never changes.
 *
 * ## Highlight and underline
 *
 * `==words==` is a highlight and `<u>words</u>` an underline. Two *marks*, as opposed to the four
 * kinds of emphasis, and they differ in one way that matters: they do not change the letters, they
 * draw something beside them (a highlighter band behind, a pen line under — see `InlineMarks`).
 *
 * The syntax is the one other markdown tools already read — `==` is the common highlight extension
 * and `<u>` is the only underline plain markdown has — so a page opened in any other editor shows
 * either the mark or, at worst, the characters somebody could have typed. Neither needs escaping
 * in the line format: a prose line is stored verbatim, so the markers round-trip byte for byte.
 *
 * Marks are parsed **independently of emphasis** rather than in the same claiming pass. A mark
 * wraps emphasis as often as emphasis wraps a mark — `==**ship it**==`, `**ship ==now==**` — and
 * one claiming pass can only ever let the family it scans first contain the other. Two passes let
 * both nest either way. The one thing both respect is code: inside backticks `==` is content.
 *
 * Unwrapping follows from that. Every mark unwraps; emphasis keeps its outermost-only rule (see
 * [plain]). Same-kind marks do not nest — `==a ==b== c==` is not a thing anybody means.
 */
object Markdown {

    enum class Kind {
        CODE, BOLD, ITALIC, BOLD_ITALIC,
        /** `==words==`: a highlighter band behind the words. */
        HIGHLIGHT,
        /** `<u>words</u>`: a pen line under the words. */
        UNDERLINE;

        /** True for the two marks, which are drawn beside the text rather than styling it. */
        val isMark: Boolean get() = this == HIGHLIGHT || this == UNDERLINE
    }

    /** One run of emphasis: [outer] includes the markers, [inner] is the text between them. */
    data class Run(val kind: Kind, val outer: IntRange, val inner: IntRange)

    /**
     * `***both***` needs its own pattern and has to be tried first.
     *
     * The bold pattern would otherwise match `***both**` — two markers at the front, two at the back
     * — leaving a stray asterisk undimmed and the closing pair unmatched.
     */
    private val BOLD_ITALIC = Regex("""\*\*\*(?=\S)(.+?)(?<=\S)\*\*\*""")
    private val BOLD = Regex("""\*\*(?=\S)(.+?)(?<=\S)\*\*""")
    private val ITALIC = Regex("""(?<!\*)\*(?=\S)([^*]+?)(?<=\S)\*(?!\*)""")
    private val CODE = Regex("""`(?=\S)([^`]+?)(?<=\S)`""")

    /**
     * The marks. Like emphasis, the words must not start or end on a space, so `x == y == z` is a
     * comparison and not a highlight. `=` is excluded from the edges as well, or `=====` would be a
     * highlighted equals sign.
     */
    private val HIGHLIGHT = Regex("""==(?=[^\s=])(.+?)(?<=[^\s=])==""")
    private val UNDERLINE = Regex("""<u>(?=\S)(.+?)(?<=\S)</u>""")

    /** The literal markers each mark is written with, open and close. */
    fun markers(kind: Kind): Pair<String, String> = when (kind) {
        Kind.HIGHLIGHT -> "==" to "=="
        Kind.UNDERLINE -> "<u>" to "</u>"
        else -> error("$kind is not a mark")
    }

    /**
     * Every emphasis run in [text], nested ones included, in the order they start.
     *
     * Nesting is why this recurses: `**a *b* c**` has an italic run inside a bold one, and seeing
     * only the outer run would leave the inner markers undimmed and the inner words unitalicised.
     *
     * Code is the one thing not recursed into: inside backticks an asterisk is content, and
     * `` `2 * 3` `` must survive intact.
     */
    fun runs(text: String): List<Run> {
        val emphasis = runsIn(text, 0, text.length)
        return (emphasis + marksIn(text, emphasis)).sortedBy { it.outer.first }
    }

    /**
     * Highlights and underlines, found after emphasis and without its claims — see the note at the
     * top. Code spans are masked first so a marker inside backticks cannot open or close a mark;
     * the mask keeps the length, so every offset found is an offset in [text].
     */
    private fun marksIn(text: String, emphasis: List<Run>): List<Run> {
        if (text.indexOf("==") < 0 && text.indexOf("<u>") < 0) return emptyList()
        val masked = StringBuilder(text)
        emphasis.filter { it.kind == Kind.CODE }.forEach { run -> run.outer.forEach { masked.setCharAt(it, '\u0001') } }
        val found = mutableListOf<Run>()
        for ((pattern, kind) in listOf(HIGHLIGHT to Kind.HIGHLIGHT, UNDERLINE to Kind.UNDERLINE)) {
            val (open, close) = markers(kind)
            for (match in pattern.findAll(masked)) {
                val outer = match.range
                found += Run(kind, outer, (outer.first + open.length) until (outer.last + 1 - close.length))
            }
        }
        return found
    }

    /**
     * The runs a reader sees with their markers taken out: every mark, and the outermost run of
     * each emphasis nesting. One answer, used by [plain] and by the renderer, so the two cannot
     * disagree about what a line says.
     */
    fun unwrapped(runs: List<Run>): List<Run> {
        val emphasis = runs.filter { !it.kind.isMark }
        return runs.filter { run ->
            run.kind.isMark || emphasis.none { other ->
                other !== run && other.outer.first <= run.outer.first && run.outer.last <= other.outer.last
            }
        }
    }

    /**
     * Which characters of [text] are markers that [unwrapped] takes out. Indexed by offset.
     */
    fun removedMarkers(text: String, runs: List<Run>): BooleanArray = markerChars(text, unwrapped(runs))

    /** Which characters of [text] are the markers of exactly [runs]. Indexed by offset. */
    fun markerChars(text: String, runs: List<Run>): BooleanArray {
        val gone = BooleanArray(text.length)
        runs.forEach { run ->
            for (i in run.outer.first until run.inner.first) gone[i] = true
            for (i in run.inner.last + 1..run.outer.last) gone[i] = true
        }
        return gone
    }

    /**
     * Toggles a mark over the selection [start]..[end] of [text], and says where the selection
     * should land afterwards (over the same words).
     *
     * - If the selection sits inside one mark of that kind, the **whole** mark is taken off. Not
     *   split around the selection: half-unhighlighting a phrase leaves `==a==b==c==`, which is
     *   three things to look at for one tap, and a second tap on what remains is cheap.
     * - Otherwise the selection is marked. Marks of the same kind it overlaps are absorbed into it,
     *   so marking across the end of an existing highlight extends it rather than interleaving two.
     *
     * Whitespace at the selection's edges is left outside the markers — a double-tap selects a word
     * and often its trailing space, and `==word ==` is not a mark at all (see [HIGHLIGHT]).
     * Returns null when there is nothing to mark.
     */
    fun toggleMark(text: String, start: Int, end: Int, kind: Kind): Pair<String, IntRange>? {
        require(kind.isMark)
        var s = minOf(start, end).coerceIn(0, text.length)
        var e = maxOf(start, end).coerceIn(0, text.length)
        while (s < e && text[s].isWhitespace()) s++
        while (e > s && text[e - 1].isWhitespace()) e--
        if (s >= e) return null
        val (open, close) = markers(kind)
        val same = runs(text).filter { it.kind == kind }

        same.firstOrNull { it.outer.first <= s && e <= it.outer.last + 1 }?.let { run ->
            val out = text.substring(0, run.outer.first) +
                text.substring(run.inner.first, run.inner.last + 1) +
                text.substring(run.outer.last + 1)
            val from = run.outer.first
            return out to (from until from + (run.inner.last + 1 - run.inner.first))
        }

        val absorbed = same.filter { it.outer.first < e && s <= it.outer.last }
        absorbed.forEach { s = minOf(s, it.outer.first); e = maxOf(e, it.outer.last + 1) }
        val inner = StringBuilder()
        var at = s
        absorbed.sortedBy { it.outer.first }.forEach { run ->
            inner.append(text, at, run.outer.first)
            inner.append(text, run.inner.first, run.inner.last + 1)
            at = run.outer.last + 1
        }
        inner.append(text, at, e)
        val out = text.substring(0, s) + open + inner + close + text.substring(e)
        return out to ((s + open.length) until (s + open.length + inner.length))
    }

    /** Whether the selection [start]..[end] sits inside a mark of [kind] — the chip's "on" state. */
    fun isMarked(text: String, start: Int, end: Int, kind: Kind): Boolean {
        var s = minOf(start, end)
        var e = maxOf(start, end)
        while (s < e && text.getOrNull(s)?.isWhitespace() == true) s++
        while (e > s && text.getOrNull(e - 1)?.isWhitespace() == true) e--
        return runs(text).any { it.kind == kind && it.outer.first <= s && e <= it.outer.last + 1 }
    }

    /**
     * [text] with its emphasis markers taken out and nothing put in their place.
     *
     * For the surfaces that cannot draw emphasis at all — a notification, a widget, the running
     * player — where the alternative is showing the reader the asterisks. The rendering half of
     * this lives in `InlineText.stripEmphasis`, which does the same walk and keeps an offset table
     * because it has link spans to move; here there is nothing to re-anchor, so this is the walk
     * without the books.
     *
     * Only the outermost run of an emphasis nesting is unwrapped, matching the renderer exactly: a
     * surface that strips more than the renderer would is showing a different title from the one
     * the app shows, which is the failure this is meant to prevent. Marks always unwrap — see
     * [unwrapped].
     */
    fun plain(text: String): String {
        val runs = runs(text)
        if (runs.isEmpty()) return text
        val gone = removedMarkers(text, runs)
        val out = StringBuilder(text.length)
        text.forEachIndexed { i, c -> if (!gone[i]) out.append(c) }
        return out.toString()
    }

    private fun runsIn(text: String, from: Int, to: Int): List<Run> {
        if (to - from < 3) return emptyList()
        val slice = text.substring(from, to)
        val found = mutableListOf<Run>()
        // Claimed characters, so `*italic*` cannot match the inner asterisks of `**bold**`, and code
        // spans win over anything that looks like emphasis inside them.
        val claimed = BooleanArray(slice.length)

        fun scan(pattern: Regex, markerLength: Int, kind: Kind) {
            for (match in pattern.findAll(slice)) {
                val outer = match.range
                if (outer.any { claimed[it] }) continue
                val innerStart = outer.first + markerLength
                val innerEnd = outer.last + 1 - markerLength
                if (innerEnd <= innerStart) continue
                outer.forEach { claimed[it] = true }
                found += Run(
                    kind,
                    (from + outer.first)..(from + outer.last),
                    (from + innerStart) until (from + innerEnd),
                )
                // Inside a code span the markers are content; anywhere else they are markers.
                if (kind != Kind.CODE) {
                    found += runsIn(text, from + innerStart, from + innerEnd)
                }
            }
        }

        // Longest marker first: *** before **, ** before *, or each pattern eats part of a longer
        // pair and leaves the remainder stranded.
        scan(CODE, 1, Kind.CODE)
        scan(BOLD_ITALIC, 3, Kind.BOLD_ITALIC)
        scan(BOLD, 2, Kind.BOLD)
        scan(ITALIC, 1, Kind.ITALIC)
        return found
    }
}
