package ie.shoonya.yantra.data.search

import ie.shoonya.yantra.data.format.Links
import ie.shoonya.yantra.data.format.Markdown
import java.lang.Character.UnicodeScript
import java.text.Normalizer
import java.util.Locale

/**
 * One word of a string that can be searched, in the two forms search needs it in.
 *
 * [folded] is what a query is compared against: lower case, accents taken off. [start] and [end]
 * are where the word sits in the string that is *shown*, so a match can be drawn on the letters a
 * person is actually looking at. The two are not the same length in general — `é` is one character
 * on screen and `e` plus a stripped accent here, a ligature is one character that folds to two — so
 * the word keeps a table from one to the other rather than assuming they line up.
 */
class SearchWord internal constructor(
    val folded: String,
    /** First character of the word in the shown string. */
    val start: Int,
    /** One past its last character. */
    val end: Int,
    /**
     * For each character of [folded], the offset in the shown string just past the character it
     * came from. Null when the two line up one for one, which is nearly always, and is why this is
     * not simply allocated for every word.
     */
    private val ends: IntArray?,
) {
    /**
     * Where [term] matches this word, as an offset into [folded], or -1.
     *
     * The start of the word, unless the term is written in a script that does not put spaces
     * between words — see [SearchTerm.infix].
     */
    fun find(term: SearchTerm): Int = when {
        term.infix -> folded.indexOf(term.folded)
        folded.startsWith(term.folded) -> 0
        else -> -1
    }

    /** The shown characters that folded characters `[from, to)` came from. */
    fun shown(from: Int, to: Int): IntRange {
        val first = if (from == 0) start else ends?.get(from - 1) ?: (start + from)
        val last = ends?.get(to - 1) ?: (start + to)
        return first until last
    }
}

/**
 * One word of what was typed.
 *
 * [infix] is set for a term in a script written without spaces — Chinese, Japanese, Thai and their
 * neighbours. "The start of a word" means nothing there: a whole sentence is one unbroken run, and
 * holding it to a prefix would mean only the first word of every line could ever be found.
 */
class SearchTerm internal constructor(val folded: String, val infix: Boolean) {
    override fun equals(other: Any?): Boolean = other is SearchTerm && other.folded == folded
    override fun hashCode(): Int = folded.hashCode()
    override fun toString(): String = folded
}

/** A string as it is shown, and the words in it. */
class Searchable internal constructor(val text: String, val words: List<SearchWord>) {

    /** Which of [terms] are found here, as a bit per term. */
    fun mask(terms: List<SearchTerm>): Int {
        if (words.isEmpty()) return 0
        val all = (1 shl terms.size) - 1
        var found = 0
        for (word in words) {
            for (i in terms.indices) {
                val bit = 1 shl i
                if (found and bit == 0 && word.find(terms[i]) >= 0) found = found or bit
            }
            if (found == all) break
        }
        return found
    }

    /**
     * The parts of [text] that [terms] matched, in order and never overlapping.
     *
     * One range a word at most: when two terms both match a word — `me` and `meet` against
     * "meeting" — the longer one is the one drawn, since it says everything the shorter did.
     */
    fun marks(terms: List<SearchTerm>): List<IntRange> {
        val out = ArrayList<IntRange>()
        for (word in words) {
            var at = -1
            var length = 0
            for (term in terms) {
                val found = word.find(term)
                if (found >= 0 && term.folded.length > length) {
                    at = found
                    length = term.folded.length
                }
            }
            if (at >= 0) out += word.shown(at, at + length)
        }
        return out
    }

    companion object {
        val EMPTY = Searchable("", emptyList())
    }
}

/**
 * How a stored string becomes something a query can be compared with.
 *
 * Two steps, kept apart because they answer different questions. [shown] is what a person reads:
 * the app's inline syntax reduced the way every other surface that cannot style text reduces it.
 * [words] is what a query is tested against: that string cut into words and folded.
 *
 * ## Why words, and why their beginnings
 *
 * "mee" finding "meeting" is the behaviour asked for, and it is the one a person predicts: you
 * start typing a word and the thing appears. Matching anywhere inside a word looks more generous
 * and is mostly noise — "art" would find *start*, *party* and *department* before it found the
 * task about art. Cutting on anything that is not a letter or a digit is also what makes the
 * app's syntax harmless without knowing its grammar: `**urgent**`, `#home`, `@sai`, `~Work` and
 * `follow-up` all come apart into the words inside them, so a marker can never stand between a
 * query and the word it is looking for.
 *
 * The one piece of syntax that does have to be understood is a link. `[[Call Bob|^9f1e…]]` holds an
 * id, and an id cut into words is a dozen fragments of hex that match things nobody typed — so a
 * link is collapsed to what it says before anything is cut.
 */
object SearchText {

    /**
     * [raw] as the app shows it where it cannot style anything: links collapsed to what they say,
     * emphasis, highlight and underline markers gone.
     *
     * The same reduction `inlinePlain` performs for a widget or a notification, written here
     * against the format's own parsers because the data layer does not import the UI. [title]
     * answers "what is this id called now", so a link reads as its target's current name, the way
     * it does on the page, and can be found by it.
     */
    fun shown(raw: String, title: (String) -> String? = { null }): String {
        var text = raw
        if (text.contains(Links.OPEN)) text = Links.plain(text, title)
        // `=` and `<` for highlight and underline: `<u>` cut into words would index a stray "u".
        if (text.indexOf('*') >= 0 || text.indexOf('`') >= 0 || text.indexOf("==") >= 0 || text.indexOf("<u>") >= 0) {
            text = Markdown.plain(text)
        }
        return text
    }

    /** [raw] reduced by [shown] and cut into words: the form everything searchable is kept in. */
    fun of(raw: String?, title: (String) -> String? = { null }): Searchable {
        if (raw.isNullOrBlank()) return Searchable.EMPTY
        val text = shown(raw, title).trim()
        return Searchable(text, words(text))
    }

    /**
     * What was typed, as the distinct words in it.
     *
     * Cut and folded exactly as the text is, so the two cannot disagree about what a word is: a
     * `#` typed in front of a tag falls away here the same way it does there. Capped, because each
     * term is a bit in a mask and nobody types nine words to find a task.
     */
    fun terms(query: String): List<SearchTerm> {
        val seen = LinkedHashSet<SearchTerm>()
        for (word in words(query)) {
            seen += SearchTerm(word.folded, infix = word.folded.any(::unspaced))
            if (seen.size == MAX_TERMS) break
        }
        return seen.toList()
    }

    const val MAX_TERMS = 8

    /**
     * The words of [text], each a run of letters and digits.
     *
     * A combining mark continues the word it follows and never starts one. That is what keeps a
     * word whole in a script that writes its vowels as marks: `काम` is three code points and one
     * word, and treating the middle one as punctuation would cut it into two single letters that
     * match nearly everything.
     */
    fun words(text: String): List<SearchWord> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<SearchWord>()
        val folded = StringBuilder()
        var ends = IntArray(16)
        var start = -1

        fun flush(end: Int) {
            if (folded.isNotEmpty()) {
                val length = folded.length
                var aligned = length == end - start
                if (aligned) for (k in 0 until length) if (ends[k] != start + k + 1) { aligned = false; break }
                out += SearchWord(folded.toString(), start, end, if (aligned) null else ends.copyOf(length))
            }
            start = -1
            folded.setLength(0)
        }

        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val width = Character.charCount(cp)
            val inWord = start >= 0
            if (Character.isLetterOrDigit(cp) || (inWord && isMark(cp))) {
                if (!inWord) start = i
                val before = folded.length
                foldInto(cp, folded)
                if (folded.length > ends.size) ends = ends.copyOf(maxOf(folded.length, ends.size * 2))
                if (folded.length == before) {
                    // It folded to nothing — an accent that was taken off. It still belongs to the
                    // letter before it, so a match on that letter covers it; leaving it outside the
                    // range would split one character on screen across two styles.
                    if (before > 0) ends[before - 1] = i + width
                } else {
                    for (k in before until folded.length) ends[k] = i + width
                }
            } else if (inWord) {
                flush(i)
            }
            i += width
        }
        if (start >= 0) flush(text.length)
        return out
    }

    /**
     * One code point, folded onto the end of [out].
     *
     * Compatibility-decomposed first, then lower-cased, then stripped of the accents that
     * decomposition split off — so `É`, `é` and `e` are one letter, a full-width `Ａ` is an `a`,
     * and `ﬁ` is `fi`. Only the Latin, Greek and Cyrillic accents are removed (U+0300–U+036F). The
     * marks of other scripts are letters in all but name — a Devanagari vowel sign is the
     * difference between two words — and stay.
     *
     * Folding one code point at a time costs the context a whole-string lower-casing would have,
     * and the only place that shows is the Greek final sigma, mapped here by hand. It buys the
     * offset table in [SearchWord], which is what lets a match be drawn on the right letters.
     */
    private fun foldInto(cp: Int, out: StringBuilder) {
        if (cp < 0x80) {
            out.append(if (cp in 'A'.code..'Z'.code) (cp + 32).toChar() else cp.toChar())
            return
        }
        val decomposed = Normalizer.normalize(String(Character.toChars(cp)), Normalizer.Form.NFKD)
        for (c in decomposed.lowercase(Locale.ROOT)) {
            if (c in '\u0300'..'\u036F') continue
            out.append(if (c == 'ς') 'σ' else c)
        }
    }

    private fun isMark(cp: Int): Boolean = when (Character.getType(cp)) {
        Character.NON_SPACING_MARK.toInt(),
        Character.COMBINING_SPACING_MARK.toInt(),
        Character.ENCLOSING_MARK.toInt() -> true
        else -> false
    }

    /** Whether [c] belongs to a script that runs its words together. See [SearchTerm.infix]. */
    private fun unspaced(c: Char): Boolean {
        if (c.code < 0x0E00) return false   // everything Latin, Greek, Cyrillic, Arabic, Indic
        return when (UnicodeScript.of(c.code)) {
            UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA,
            UnicodeScript.THAI, UnicodeScript.LAO, UnicodeScript.KHMER, UnicodeScript.MYANMAR -> true
            else -> false
        }
    }
}
