package ie.shoonya.yantra.data.rank

/**
 * Fractional (LexoRank-style) sibling ordering. Ranks are base-36 strings compared
 * lexicographically; [between] returns a rank strictly between its two bounds without
 * renumbering neighbors, which keeps concurrent reorders conflict-free under sync.
 *
 * Invariant: generated ranks never end in '0', so a valid midpoint always exists.
 */
object Rank {
    private const val ALPHABET = "0123456789abcdefghijklmnopqrstuvwxyz"
    private val BASE = ALPHABET.length

    /** Rank for the first item in an empty sibling set. */
    val FIRST: String = between(null, null)

    /**
     * A rank r with a < r < b (lexicographically). null bounds mean -inf / +inf.
     */
    fun between(a: String?, b: String?): String {
        require(a == null || b == null || a < b) { "invalid rank bounds: '$a' !< '$b'" }
        var hi: String? = b
        val sb = StringBuilder()
        var i = 0
        // How far the walk can need to go: to the end of the longer bound, and one digit past it
        // to place the midpoint. The limit used to be a flat 128 characters, which read as "this
        // never ends" for a rank that was merely long — and ranks do get long, because [after]
        // adds a character every five or six appends, so the 770th thing appended to anything
        // (a stroke on a drawing, a line on a page) had a 128-character neighbour and threw. That
        // exception surfaced as "Not synced", on every sync, for the whole workspace. What the
        // limit is really for is a bound ending in '0', which has nothing below it; that still
        // stops, at the length of the bounds rather than at a number.
        val limit = maxOf(a?.length ?: 0, b?.length ?: 0) + 1
        while (i <= limit) {
            val dLo = if (a != null && i < a.length) digitOf(a[i]) else 0
            val dHi = when {
                hi == null -> BASE
                i < hi.length -> digitOf(hi[i])
                else -> 0 // hi exhausted: cannot go below; only reachable if hi ends in '0'
            }
            when {
                dHi - dLo > 1 -> {
                    sb.append(ALPHABET[(dLo + dHi) / 2])
                    return sb.toString()
                }
                dHi == dLo -> {
                    sb.append(ALPHABET[dLo])
                    i++
                }
                else -> {
                    // gap of exactly 1: take the low digit; the upper bound is then
                    // satisfied by this position alone, so it becomes +inf below here
                    sb.append(ALPHABET[dLo])
                    hi = null
                    i++
                }
            }
        }
        throw IllegalStateException("rank generation did not converge between '$a' and '$b'")
    }

    /** Rank after all existing siblings ([last] = current max rank, or null if none). */
    fun after(last: String?): String = between(last, null)

    /** Rank before all existing siblings ([first] = current min rank, or null if none). */
    fun before(first: String?): String = between(null, first)

    /**
     * The rank of the [index]th of a run of siblings that is being numbered from the top in one go.
     *
     * For the importers, which never insert between two ranks: they read a file and number what is
     * in it, first to last, every time. They used to do that by asking for a rank [after] the one
     * before, and a chain of those gains a character about every six items — the 700th block of a
     * page, or stroke of a drawing, carried a rank over a hundred characters long, and a stroke's
     * rank is in its id as well. The total grew with the square of the count, and at 128
     * characters [between] used to give up, which took the whole workspace's index down with it.
     *
     * So: the position itself, in five base-36 digits, which is room for sixty million. The same
     * width whatever the count, so an item keeps its rank when more are added after it. The
     * trailing `i` keeps the invariant that no rank ends in `0`, so [between] can still be asked
     * for a place between two of these.
     */
    fun at(index: Int): String {
        require(index in 0 until MAX_RUN) { "no rank for position $index" }
        val sb = StringBuilder(RUN_DIGITS + 1)
        var n = index
        repeat(RUN_DIGITS) {
            sb.append(ALPHABET[n % BASE])
            n /= BASE
        }
        return sb.reverse().append('i').toString()
    }

    private const val RUN_DIGITS = 5
    private const val MAX_RUN = 36 * 36 * 36 * 36 * 36

    private fun digitOf(c: Char): Int {
        val d = ALPHABET.indexOf(c)
        require(d >= 0) { "invalid rank char: $c" }
        return d
    }
}
