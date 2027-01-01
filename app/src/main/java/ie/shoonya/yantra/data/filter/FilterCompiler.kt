package ie.shoonya.yantra.data.filter

import ie.shoonya.yantra.data.time.localDateOf
import ie.shoonya.yantra.data.time.endOfDay
import ie.shoonya.yantra.data.time.startOfDay
import java.time.LocalDate
import java.time.ZoneId

/** A compiled SELECT over node + property_value, ready for a Room @RawQuery. */
data class CompiledQuery(val sql: String, val args: List<Any>)

/**
 * Compiles a [Filter] tree + [SortSpec]s into the recursive-CTE query from the schema doc.
 * Property clauses become EXISTS subqueries on property_value, so any number of them
 * compose with AND / OR / NOT without join explosion.
 */
object FilterCompiler {

    fun compile(
        scopeRootId: String?,
        filter: Filter?,
        sort: List<SortSpec> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
        /**
         * Which workspace this rule may see. Null spans all of them, which is what a unified Today
         * wants and what nothing else should ask for — one database holds every repo, so an
         * unscoped rule written in a work workspace quietly matches personal tasks too.
         */
        workspaceId: String? = null,
        /** Who "me" is, for an assignee clause that asks. Nobody, unless the caller knows. */
        viewer: Viewer = Viewer.NONE,
        /** Where a day starts and ends. The device's zone, which is the one due dates are indexed in. */
        zone: ZoneId = ZoneId.systemDefault(),
        /**
         * The device's [TaskOrder], which goes before the rule's own [sort]: one order across every
         * view was asked for, so a rule's sort only settles what the chosen order leaves equal.
         * [TaskOrder.AS_WRITTEN] leaves the rule's sort in charge, as it always was.
         */
        order: TaskOrder = TaskOrder.AS_WRITTEN,
    ): CompiledQuery {
        val args = mutableListOf<Any>()
        val now = Asked(nowMillis, zone, viewer)
        val sb = StringBuilder()

        if (scopeRootId != null) {
            sb.append(
                """
                WITH RECURSIVE subtree(id) AS (
                    SELECT id FROM node WHERE deleted_at IS NULL AND parent_id = ?
                  UNION ALL
                    SELECT n.id FROM node n JOIN subtree s ON n.parent_id = s.id
                     WHERE n.deleted_at IS NULL
                )
                SELECT n.* FROM node n JOIN subtree st ON st.id = n.id
                """.trimIndent()
            )
            args += scopeRootId
        } else {
            // whole workspace: drop the subtree join entirely
            sb.append("SELECT n.* FROM node n")
        }

        sb.append("\nWHERE n.deleted_at IS NULL")
        if (workspaceId != null) {
            sb.append(" AND n.workspace_id = ?")
            args += workspaceId
        }
        if (filter != null) {
            sb.append(" AND ")
            appendClause(sb, args, filter, now)
        }

        // Started first, always, before whatever the list sorts by. A task you are in the middle of
        // outranks one you have not opened — that is what saying "I am on this" was for, and a
        // marker that does not move the task up the page is only a decoration. It costs nothing on
        // lists where nothing is started, and a completed-tasks list can never have one.
        sb.append("\nORDER BY n.in_progress DESC, ")
        TaskOrdering.sql(order)?.let { sb.append(it).append(", ") }
        if (sort.isEmpty()) {
            sb.append("n.created_at DESC")
        } else {
            sort.forEachIndexed { i, s ->
                if (i > 0) sb.append(", ")
                appendSort(sb, args, s)
            }
        }

        // **A total order, so a row stays where it was.** Everything above can tie, and ties are
        // common rather than rare: `node.created_at` is the modified time of the *page* a task sits
        // on (nothing records when a line was written), so every task on a page shares it, and every
        // task due today shares a due date. SQLite breaks a tie by whatever order it happened to read
        // the rows in, which is storage order — and an edit rewrites the rows it changed, which puts
        // them after the rows it did not. So editing one task reshuffled it against its siblings in
        // any view that sorted by date or by "newest", and a list you were reading rearranged under
        // you. File order (parent, then rank) says what the person wrote; the id settles the rest.
        sb.append(", n.parent_id, n.rank, n.id")

        return CompiledQuery(sb.toString(), args)
    }

    /** The three things a rule's answer depends on besides the rule: when, where, and who is asking. */
    private class Asked(val millis: Long, val zone: ZoneId, val viewer: Viewer) {
        val today: LocalDate get() = localDateOf(millis, zone)
    }

    private fun appendClause(sb: StringBuilder, args: MutableList<Any>, f: Filter, now: Asked) {
        when (f) {
            is Filter.All -> appendGroup(sb, args, f.filters, " AND ", now)
            is Filter.AnyOf -> appendGroup(sb, args, f.filters, " OR ", now)
            is Filter.Not -> {
                sb.append("NOT (")
                appendClause(sb, args, f.filter, now)
                sb.append(")")
            }
            is Filter.Done -> {
                sb.append("n.done = ?")
                args += if (f.value) 1L else 0L
            }
            is Filter.InProgress -> {
                sb.append("n.in_progress = ?")
                args += if (f.value) 1L else 0L
            }
            is Filter.Type -> {
                sb.append("n.type = ?")
                args += f.value
            }
            is Filter.Prop -> appendProp(sb, args, f, now)
            is Filter.HasLabel -> {
                // A tag is its name, not one repository's row for it.
                //
                // Label ids carry the workspace that minted them — `<ws>:label:<name>`, so that the
                // uniqueness constraint on (workspace_id, name) can hold — which means `#extra` in
                // Personal and `#extra` in another repo are two ids for one tag. Matching the id
                // alone made a smart list that gathers across repositories able to find the tag in
                // exactly one of them: the rule was right, the task was tagged, and the view came
                // back empty.
                //
                // The id is still matched first, for any label whose id predates the scheme or does
                // not follow it. The name is compared lowercased because the id lowercases and the
                // stored name keeps the spelling it was first written with.
                sb.append(
                    "EXISTS (SELECT 1 FROM node_label nl JOIN label l ON l.id = nl.label_id " +
                        "WHERE nl.node_id = n.id AND (nl.label_id = ? OR lower(l.name) = ?))"
                )
                args += f.labelId
                args += f.labelId.substringAfterLast(":label:").lowercase()
            }
            // Containment, asked the way `scopeRootId` asks it: every row under the list by
            // `parent_id`, however deep. An uncorrelated subquery, so SQLite builds the subtree once
            // for the whole statement rather than once per candidate row. Its CTE is named apart from
            // the outer `subtree` so a scoped rule can carry one of these too.
            is Filter.InList -> {
                sb.append(
                    "n.id IN (WITH RECURSIVE in_list(id) AS (" +
                        "SELECT id FROM node WHERE deleted_at IS NULL AND parent_id = ? " +
                        "UNION ALL " +
                        "SELECT c.id FROM node c JOIN in_list l ON c.parent_id = l.id " +
                        "WHERE c.deleted_at IS NULL) SELECT id FROM in_list)"
                )
                args += f.listId
            }
            // The column, not a join: `idx_node_workspace` already covers it, where the label this
            // replaces cost a row per task and an EXISTS over node_label to read back.
            is Filter.InWorkspace -> {
                sb.append("n.workspace_id = ?")
                args += f.workspaceId
            }
            is Filter.Title -> {
                val words = f.contains.trim()
                if (words.isEmpty()) {
                    // Nothing typed yet is no condition, not "a title containing nothing".
                    sb.append("1=1")
                } else {
                    // LIKE, with its two wildcards escaped: somebody searching for "50%" means the
                    // character. SQLite folds ASCII case here and no other, which is what the label
                    // and priority comparisons do too.
                    sb.append(
                        if (f.not) "(n.title IS NULL OR n.title NOT LIKE ? ESCAPE '\\')"
                        else "n.title LIKE ? ESCAPE '\\'"
                    )
                    args += "%" + words.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
                }
            }
            is Filter.HasSubtasks -> {
                if (!f.value) sb.append("NOT ")
                sb.append(
                    "EXISTS (SELECT 1 FROM node c WHERE c.parent_id = n.id AND c.type = 'task' " +
                        "AND c.deleted_at IS NULL)"
                )
            }
            is Filter.IsSubtask -> {
                if (!f.value) sb.append("NOT ")
                sb.append("EXISTS (SELECT 1 FROM node p WHERE p.id = n.parent_id AND p.type = 'task')")
            }
            // The same sum the row draws: every session that counted, in-flight ones adding nothing
            // yet because they have no `actual_secs`.
            is Filter.TimeSpent -> {
                val cmp = when (f.op) {
                    Op.EQ -> "="
                    Op.NEQ -> "<>"
                    Op.LT -> "<"
                    Op.LTE -> "<="
                    Op.GT -> ">"
                    Op.GTE -> ">="
                    // "Is set" on a duration is "some", and "not set" is "none".
                    Op.IS_SET -> ">"
                    Op.NOT_SET -> "<="
                }
                sb.append(
                    "(SELECT COALESCE(SUM(fs.actual_secs), 0) FROM focus_session fs " +
                        "WHERE fs.node_id = n.id AND fs.outcome <> 'discarded') $cmp ?"
                )
                args += if (f.op == Op.IS_SET || f.op == Op.NOT_SET) 0L else f.minutes.toLong() * 60
            }
            // No condition — see Filter.Unknown for why that and not "nothing".
            is Filter.Unknown -> sb.append("1=1")
        }
    }

    private fun appendGroup(
        sb: StringBuilder, args: MutableList<Any>, filters: List<Filter>, sep: String, now: Asked,
    ) {
        if (filters.isEmpty()) {
            sb.append("1=1")
            return
        }
        sb.append("(")
        filters.forEachIndexed { i, f ->
            if (i > 0) sb.append(sep)
            appendClause(sb, args, f, now)
        }
        sb.append(")")
    }

    private fun appendProp(sb: StringBuilder, args: MutableList<Any>, f: Filter.Prop, now: Asked) {
        when (f.op) {
            Op.IS_SET -> {
                sb.append("EXISTS (SELECT 1 FROM property_value pv WHERE pv.node_id = n.id AND pv.def_id = ?)")
                args += f.defId
                return
            }
            Op.NOT_SET -> {
                sb.append("NOT EXISTS (SELECT 1 FROM property_value pv WHERE pv.node_id = n.id AND pv.def_id = ?)")
                args += f.defId
                return
            }
            else -> Unit
        }

        if (f.me && now.viewer.known) {
            appendMe(sb, args, f, now.viewer)
            return
        }
        // A day is a span, so "is that day" is being inside it, not being its first instant —
        // which only an all-day date ever is.
        val day = f.day?.resolve(now.today)
        if (day != null && (f.op == Op.EQ || f.op == Op.NEQ)) {
            if (f.op == Op.NEQ) sb.append("NOT ")
            sb.append("EXISTS (SELECT 1 FROM property_value pv WHERE pv.node_id = n.id AND pv.def_id = ? AND pv.v_date >= ? AND pv.v_date <= ?)")
            args += f.defId
            args += startOfDay(day, now.zone)
            args += endOfDay(day, now.zone)
            return
        }

        val (column, value) = valueColumn(f, now) ?: run {
            // A comparison with nothing to compare against. It used to be an `error()`, which is
            // an exception on Home for a file somebody edited by hand; it is no condition instead.
            sb.append("1=1")
            return
        }
        // Text is compared without regard to case. The files are Markdown that people and other
        // clients write — `!high`, `@Sai` — and a SQL `=` is exact, so a rule asking for `High`
        // or for tasks assigned to `sai` quietly left out the same priority or the same person
        // spelled another way. A filter that matches less than it says is the worst kind: the list
        // looks complete. Only equality, and only text: ordering a number or a date is not a
        // spelling question, and nothing here orders text.
        val nocase = if (column == "v_text" && (f.op == Op.EQ || f.op == Op.NEQ)) " COLLATE NOCASE" else ""
        val cmp = when (f.op) {
            Op.EQ -> "="
            Op.NEQ -> "<>"
            Op.LT -> "<"
            Op.LTE -> "<="
            Op.GT -> ">"
            Op.GTE -> ">="
            else -> error("unreachable")
        }
        sb.append("EXISTS (SELECT 1 FROM property_value pv WHERE pv.node_id = n.id AND pv.def_id = ? AND pv.$column $cmp ?$nocase)")
        args += f.defId
        args += value
    }

    /**
     * "Assigned to me", where me depends on which repository the row came from.
     *
     * A CASE on the row's workspace rather than one login, because a person can be two logins in
     * two repositories and a smart list reads both at once. Lowercased on both sides: a login is
     * not case-sensitive and the file keeps whatever case it was typed in.
     */
    private fun appendMe(sb: StringBuilder, args: MutableList<Any>, f: Filter.Prop, viewer: Viewer) {
        val cmp = if (f.op == Op.NEQ) "<>" else "="
        sb.append("EXISTS (SELECT 1 FROM property_value pv WHERE pv.node_id = n.id AND pv.def_id = ? AND lower(pv.v_text) $cmp ")
        args += f.defId
        val perWorkspace = viewer.logins.filterValues { it.isNotBlank() }
        if (perWorkspace.isEmpty()) {
            sb.append("?")
            args += viewer.fallback.orEmpty().lowercase()
        } else {
            sb.append("CASE n.workspace_id")
            perWorkspace.forEach { (workspace, login) ->
                sb.append(" WHEN ? THEN ?")
                args += workspace
                args += login.lowercase()
            }
            // No ELSE when there is no account login: the CASE is then NULL for any other
            // repository, a comparison with NULL is not true, and nobody there is "me".
            if (!viewer.fallback.isNullOrBlank()) {
                sb.append(" ELSE ?")
                args += viewer.fallback.lowercase()
            }
            sb.append(" END")
        }
        sb.append(")")
    }

    private fun valueColumn(f: Filter.Prop, now: Asked): Pair<String, Any>? = when {
        // The day that moves wins over the instant saved beside it for older builds.
        f.day?.resolve(now.today) != null ->
            "v_date" to Filter.Prop.boundOf(f.op, f.day.resolve(now.today)!!, now.zone)
        f.dateRel != null -> "v_date" to resolveDateRel(f.dateRel, now)
        f.text != null -> "v_text" to f.text
        f.number != null -> "v_number" to f.number
        f.date != null -> "v_date" to f.date
        f.bool != null -> "v_bool" to if (f.bool) 1L else 0L
        else -> null
    }

    private fun resolveDateRel(rel: DateRel, now: Asked): Long = when (rel) {
        DateRel.TODAY_START -> startOfDay(now.today, now.zone)
        DateRel.TODAY_END -> endOfDay(now.today, now.zone)
    }

    private fun appendSort(sb: StringBuilder, args: MutableList<Any>, s: SortSpec) {
        val dir = if (s.desc) "DESC" else "ASC"
        when (s.by) {
            SortBy.TITLE -> sb.append("n.title COLLATE NOCASE $dir")
            SortBy.CREATED -> sb.append("n.created_at $dir")
            SortBy.PROP_DATE, SortBy.PROP_NUMBER, SortBy.PROP_TEXT -> {
                val column = when (s.by) {
                    SortBy.PROP_DATE -> "v_date"
                    SortBy.PROP_NUMBER -> "v_number"
                    else -> "v_text"
                }
                val defId = requireNotNull(s.defId) { "prop sort needs defId" }
                val sub = "(SELECT pv.$column FROM property_value pv WHERE pv.node_id = n.id AND pv.def_id = ?)"
                if (s.nullsLast) {
                    sb.append("$sub IS NULL, ")
                    args += defId
                }
                sb.append("$sub $dir")
                args += defId
            }
        }
    }
}
