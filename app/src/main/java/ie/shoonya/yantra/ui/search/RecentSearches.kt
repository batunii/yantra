package ie.shoonya.yantra.ui.search

import android.content.Context

/**
 * The last few things searched for, kept on the device.
 *
 * On the device and not in a workspace, for the reason the pen's side button is: what you went
 * looking for is about you, not about the work, and has no business in a repository somebody else
 * might open.
 *
 * A search is remembered when it *found* something — when a result was opened — and not as it is
 * typed. Typing "mee", "meet", "meeti" on the way to a meeting is one search, and a list of its
 * every prefix would be a list of nothing.
 */
class RecentSearches(private val context: Context) {

    fun load(): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    fun save(queries: List<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, queries.joinToString("\n")).apply()
    }

    companion object {
        private const val PREFS = "yantra_settings"
        private const val KEY = "search_recent"

        /** As many as fit above the keyboard without scrolling. */
        const val KEPT = 6

        /**
         * [recent] with [query] at the front.
         *
         * One entry a search, whatever its capitals: searching "Budget" and then "budget" is the
         * same search, and the newer spelling is the one kept. A newline cannot be typed into a
         * one-line field, but it is what separates entries on disk, so it is flattened anyway.
         */
        fun remember(recent: List<String>, query: String): List<String> {
            val q = query.replace('\n', ' ').trim()
            if (q.isEmpty()) return recent
            return (listOf(q) + recent.filterNot { it.equals(q, ignoreCase = true) }).take(KEPT)
        }
    }
}
