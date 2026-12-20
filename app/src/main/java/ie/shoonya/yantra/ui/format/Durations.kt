package ie.shoonya.yantra.ui.format

/**
 * The one way the app says a length of time. The compact spelling everywhere: "45m", "1h 30m",
 * "2h" — never "2h 0m", "2 hours" or "1 h 30 min". A ticking session clock is not a length and
 * stays `sessionClock`.
 *
 * Pure Kotlin, so rule sentences (`data/filter/RuleForm`) and widgets use it too.
 */
object Durations {

    /** 90 → "1h 30m", 120 → "2h", 45 → "45m", 0 → "0m". */
    fun short(minutes: Long): String {
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0L -> "${m}m"
            m == 0L -> "${h}h"
            else -> "${h}h ${m}m"
        }
    }

    fun short(minutes: Int): String = short(minutes.toLong())

    /** [short] of a length in seconds; under a minute it says the seconds ("42s"). */
    fun ofSeconds(secs: Int): String = if (secs < 60) "${secs.coerceAtLeast(0)}s" else short(secs / 60L)

    fun of(d: java.time.Duration): String = short(d.toMinutes())

    /** For TalkBack: 90 → "1 hour 30 minutes", 120 → "2 hours", 1 → "1 minute". */
    fun spoken(minutes: Long): String {
        val h = minutes / 60
        val m = minutes % 60
        fun unit(n: Long, one: String) = if (n == 1L) "1 $one" else "$n ${one}s"
        return when {
            h == 0L -> unit(m, "minute")
            m == 0L -> unit(h, "hour")
            else -> "${unit(h, "hour")} ${unit(m, "minute")}"
        }
    }
}

/**
 * The one sentence that counts what is left of a list or a day. One verb, "to go":
 * "3 to go · 2 done", "3 to go", "All done".
 */
object Progress {
    /** "3 to go · 2 done", or "All done". */
    fun words(open: Int, done: Int): String = if (open == 0) "All done" else "$open to go · $done done"

    /** "3 to go", or "All done". */
    fun short(open: Int): String = if (open == 0) "All done" else "$open to go"
}
