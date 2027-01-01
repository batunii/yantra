package ie.shoonya.yantra.data.filter

import android.content.Context
import ie.shoonya.yantra.data.db.BuiltIns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * How tasks are ordered — one answer, asked by every view that lists tasks.
 *
 * Asked for on the phone (2026-12-30): "the task ordering should definitely be by priority, then by
 * date, and you can choose what the ordering is, and that should be followed across all the
 * things" — a list page, a smart list, Today, the week, the calendar's day, the widgets. Before
 * this a list page kept file order, a smart list kept its own rule's sort, and the calendar kept
 * whatever its query returned, so one task sat in a different place on every screen.
 *
 * Whatever the choice, two things hold:
 *  - **Started first.** A task you have said you are on outranks one you have not opened (the
 *    rule [FilterCompiler] already followed), except in [AS_WRITTEN], which is the page exactly as
 *    you wrote it.
 *  - **Ties keep the order they came in.** Every sort here is stable, so equal tasks stay in file
 *    order — what the person wrote — and never shuffle against each other.
 */
enum class TaskOrder(val label: String, val detail: String) {
    PRIORITY_THEN_DATE("Priority, then date", "High first; among equals, the soonest due"),
    DATE_THEN_PRIORITY("Date, then priority", "The soonest due first; among equals, High first"),
    AS_WRITTEN("As written", "The order on the page; a smart list keeps its own sort"),
    ;

    companion object {
        val DEFAULT = PRIORITY_THEN_DATE

        fun from(name: String?): TaskOrder = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** What a task is ordered by. [due] is the due instant in epoch millis, or null for none. */
data class OrderKey(val started: Boolean, val priority: String?, val due: Long?)

object TaskOrdering {

    /**
     * High, Medium, Low, then nothing. By the option's name, trimmed and without regard to case —
     * the same reading as the glyph's frame (`priorityLevel`) — so a workspace whose options were
     * written "high" sorts the same as one with "High". A name that is none of the three is treated
     * as no priority rather than guessed at.
     */
    fun priorityRank(name: String?): Int = when (name?.trim()?.lowercase()) {
        "high" -> 0
        "medium" -> 1
        "low" -> 2
        else -> 3
    }

    private val byPriority: Comparator<OrderKey> = compareBy { priorityRank(it.priority) }

    // A task with no due date goes after every task that has one, in either direction of reading.
    private val byDue: Comparator<OrderKey> = compareBy<OrderKey> { it.due == null }.thenBy { it.due ?: 0L }

    private val startedFirst: Comparator<OrderKey> = compareBy { !it.started }

    /** The comparison for [order], or null for [TaskOrder.AS_WRITTEN], which does not reorder. */
    fun comparator(order: TaskOrder): Comparator<OrderKey>? = when (order) {
        TaskOrder.PRIORITY_THEN_DATE -> startedFirst.then(byPriority).then(byDue)
        TaskOrder.DATE_THEN_PRIORITY -> startedFirst.then(byDue).then(byPriority)
        TaskOrder.AS_WRITTEN -> null
    }

    /**
     * [rows] in [order]. Stable: equal rows keep the order they arrived in. A row [keyOf] has no key
     * for (an event on a list page, say) keeps its place relative to its neighbours by sorting as a
     * task with nothing set — after the tasks that have something to say.
     */
    fun <T> sort(rows: List<T>, order: TaskOrder, keyOf: (T) -> OrderKey?): List<T> {
        val c = comparator(order) ?: return rows
        val blank = OrderKey(started = false, priority = null, due = null)
        return rows.sortedWith { a, b -> c.compare(keyOf(a) ?: blank, keyOf(b) ?: blank) }
    }

    /**
     * The same order as SQL, for a query over `node n` — or null for [TaskOrder.AS_WRITTEN].
     *
     * The def ids are compile-time constants of this app, not input, so they are written inline.
     */
    fun sql(order: TaskOrder): String? {
        val priority = "(SELECT CASE lower(trim(pv.v_text)) WHEN 'high' THEN 0 WHEN 'medium' THEN 1 WHEN 'low' THEN 2 ELSE 3 END " +
            "FROM property_value pv WHERE pv.node_id = n.id AND pv.def_id = '${BuiltIns.PRIORITY_DEF_ID}')"
        val dueSub = "(SELECT pv.v_date FROM property_value pv WHERE pv.node_id = n.id AND pv.def_id = '${BuiltIns.DUE_DEF_ID}')"
        val p = "COALESCE($priority, 3) ASC"
        val d = "$dueSub IS NULL, $dueSub ASC"
        return when (order) {
            TaskOrder.PRIORITY_THEN_DATE -> "$p, $d"
            TaskOrder.DATE_THEN_PRIORITY -> "$d, $p"
            TaskOrder.AS_WRITTEN -> null
        }
    }
}

/**
 * The chosen [TaskOrder], kept on this device.
 *
 * Device-local, like the notification settings: how a person likes to read a list is a fact about
 * them on this phone, and the files stay exactly as written whatever is chosen — ordering is a way
 * of reading, never a rewrite. A [StateFlow] so every open view re-sorts the next time it is built.
 */
class TaskOrderStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(TaskOrder.from(prefs.getString(KEY, null)))
    val state: StateFlow<TaskOrder> = _state

    val current: TaskOrder get() = _state.value

    fun set(order: TaskOrder) {
        prefs.edit().putString(KEY, order.name).apply()
        _state.value = order
    }

    private companion object {
        const val PREFS = "yantra_order"
        const val KEY = "task_order"
    }
}
