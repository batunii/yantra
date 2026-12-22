package ie.shoonya.yantra.widget

import ie.shoonya.yantra.ui.format.MetaPart
import ie.shoonya.yantra.ui.format.MetaTag
import ie.shoonya.yantra.ui.format.RowMetaContext
import ie.shoonya.yantra.ui.format.RowMetaTask
import ie.shoonya.yantra.ui.format.rowMetaParts
import java.time.LocalDate
import java.time.LocalTime

/**
 * The line under a widget row's title, from the app's one rule ([rowMetaParts], RowMeta.kt) — the
 * widget only adapts its row to the rule's input; the rule decides which parts are chips.
 *
 * A square chip is for what needs the reader (a late date, a date today, "You" on a shared task);
 * everything else is coloured text on the same line, chips first.
 */
internal fun widgetMetaParts(
    row: WidgetRow,
    me: String?,
    /** The day the widget is about (Today), so its own date is not repeated on every row. */
    listedUnder: LocalDate?,
    /** False on a single list's widget: the widget is the list. */
    showList: Boolean,
    today: LocalDate = LocalDate.now(),
    now: LocalTime = LocalTime.now(),
): List<MetaPart> = rowMetaParts(
    RowMetaTask(
        list = row.listName,
        listColour = row.listColor,
        workspaceColour = row.workspaceHue,
        workspaceId = row.workspaceId,
        due = row.dueDate,
        dueTime = row.dueTime,
        deadline = row.deadlineDate,
        assignee = row.assignee,
        tags = row.labels.map { MetaTag(it.id, it.name, it.color) },
        done = row.done,
    ),
    RowMetaContext(today = today, now = now, listedUnder = listedUnder, showList = showList, me = me),
)

