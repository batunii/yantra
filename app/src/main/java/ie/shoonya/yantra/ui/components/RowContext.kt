package ie.shoonya.yantra.ui.components

import ie.shoonya.yantra.data.label.LabelCanon
import androidx.compose.runtime.staticCompositionLocalOf
import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.filter.Field
import ie.shoonya.yantra.data.filter.RowGrammar
import ie.shoonya.yantra.data.filter.Salience
import ie.shoonya.yantra.data.filter.ViewContext
import ie.shoonya.yantra.data.sync.Credentials
import ie.shoonya.yantra.ui.format.MetaTag
import ie.shoonya.yantra.ui.format.RowMetaContext
import ie.shoonya.yantra.ui.format.RowMetaTask
import ie.shoonya.yantra.ui.smart.Origin

/**
 * What the reader already knows, so a row can stop saying it.
 *
 * Deliberately two fields. Three more were specified and each turned out to be a signal something
 * cheaper already carries:
 *
 *  - **no `today`.** The chip builder has already decided that — [ChipStatus.Due] *is* due-today
 *    and [ChipStatus.Warn] is a deadline landing today — so a second clock here would be a second
 *    thing to go stale over midnight.
 *  - **no `hereWorkspace`.** Whether a spine can be painted at all is `origin.workspaceHue`, which
 *    the data already carries and which is absent below two open repositories.
 *  - **no `sharedWorkspace`.** an absence is drawn where the *view's question* is
 *    the absence, never because a repository happens to have collaborators. The specified signal
 *    was "more than one distinct assignee across the visible set", which makes one row's content
 *    depend on the other rows — a ragged pile moved from height into text.
 *  - **no `hereList`.** Two things already guarantee it and this would have been a third that
 *    disagreed with both: a list page has no rule, so [Field.OriginList] is Pinned by
 *    construction; and a node page passes no `origin` at all, so there is no name to print. The
 *    specified version compared a node **id** against a list **name** and could never have
 *    matched. If a scoped smart list ever needs this, model the scope in `ViewContext` instead.
 */
data class Expected(
    /** The viewer's login per workspace id, plus [Credentials.ACCOUNT] as the fallback. */
    val logins: Map<String, String?>,
) {
    /**
     * Who the reader is, in the repository this row came from.
     *
     * Asked per row rather than per view, because a smart list draws from every open repository at
     * once and a person may be a different login in each.
     */
    fun me(workspaceId: String): String? =
        logins[workspaceId]?.takeIf { it.isNotBlank() }
            ?: logins[Credentials.ACCOUNT]?.takeIf { it.isNotBlank() }

    companion object {
        val NONE = Expected(emptyMap())
    }
}

/** The grammar of the view a row is being read in, and what its reader already knows. */
data class RowContext(val grammar: RowGrammar, val expected: Expected)

/**
 * Static, because the grammar changes per *view* and never per row.
 *
 * The default is the grammar of a plain single-repository page — so a row composed somewhere
 * nobody thought about says exactly what it has always said, rather than nothing.
 */
val LocalRowContext = staticCompositionLocalOf {
    RowContext(Salience.grammar(ViewContext(null, singleWorkspace = true)), Expected.NONE)
}

/**
 * A task's facts for [ie.shoonya.yantra.ui.format.rowMetaParts], read off the chips the app has
 * already built for it — so a row costs no lookup of its own. The list and its colour come from
 * where the screen got them (a smart list's origin, the Week's origin rows).
 */
fun metaTaskOf(
    chips: List<ChipData>,
    workspaceId: String,
    done: Boolean,
    list: String? = null,
    listColour: Long? = null,
    workspaceColour: Long? = null,
): RowMetaTask {
    val due = chips.firstOrNull { !it.isLabel && it.defId == BuiltIns.DUE_DEF_ID }
    val deadline = chips.firstOrNull { !it.isLabel && it.defId == BuiltIns.DEADLINE_DEF_ID }
    return RowMetaTask(
        list = list,
        listColour = listColour,
        workspaceColour = workspaceColour,
        workspaceId = workspaceId,
        due = due?.day,
        dueTime = due?.time,
        deadline = deadline?.day,
        assignee = chips.firstOrNull { !it.isLabel && it.defId == BuiltIns.ASSIGNEE_DEF_ID }?.raw,
        tags = chips.filter { it.isLabel }.map { MetaTag(it.defId, it.label, it.color?.toStoredValue()) },
        done = done,
    )
}

/**
 * What a view already says, as the row line's context. The view is a `Filter`, so this asks its
 * grammar: the list is said only where the rule leaves it free (never on the list's own page); a
 * person the rule pins is not repeated; a tag the rule pins is not repeated; and a view whose rule
 * speaks to the due date at all (Today) is "listed under" today, so a task due today does not say
 * "Today" inside it.
 */
fun RowContext.metaContext(
    chips: List<ChipData>,
    workspaceId: String,
    timing: Boolean,
    today: java.time.LocalDate = java.time.LocalDate.now(),
    now: java.time.LocalTime = java.time.LocalTime.now(),
): RowMetaContext = RowMetaContext(
    today = today,
    now = now,
    listedUnder = today.takeIf { Field.Prop(BuiltIns.DUE_DEF_ID) in grammar.named },
    showList = Field.OriginList in grammar.subLine,
    showDate = !timing,
    showPerson = Field.Prop(BuiltIns.ASSIGNEE_DEF_ID) !in grammar.pinned,
    me = expected.me(workspaceId),
    hiddenTagIds = chips.filter { it.isLabel && LabelCanon.namesTag(grammar.pinned, it.defId) }
        .map { it.defId }.toSet(),
)

/**
 * The only place a spine's hue is decided.
 *
 * Both gates, or a third surface will draw a stripe off a workspace hue alone — which is how the
 * smart list and the list widget each grew their own answer to the same question. `grammar.spine`
 * is the engine's opinion; `origin.workspaceHue` is whether it can be painted at all, and it is
 * absent below two open repositories and on every node page, which is why a plain list page has no
 * spine without anything having to say so.
 */
fun spineHue(grammar: RowGrammar, origin: Origin?): Long? =
    origin?.workspaceHue?.takeIf { grammar.spine != null }
