package ie.shoonya.yantra.ui.components

import ie.shoonya.yantra.AppContainer
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.data.sync.Credentials
import ie.shoonya.yantra.ui.format.RowMetaTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

/** A task's row facts and who is reading them — what a row needs for its line, and nothing else. */
data class RowMetaEntry(
    val task: RowMetaTask,
    /** The reader's login in the task's workspace, for "You". */
    val me: String?,
)

/**
 * Every task's row facts, by id: the one feed the screens that do not build their own chips read
 * (the Week, the calendar rail, Search, Stats). Built from whole-table flows once per change, off
 * the main thread, so a row looks its facts up in a map and never queries anything.
 */
fun rowMetaFeed(container: AppContainer): Flow<Map<String, RowMetaEntry>> = combine(
    combine(
        container.properties.defs(),
        container.db.propertyDao().allValues(),
        container.labels.byAnyId(),
        container.labels.allNodeLabels(),
        container.people.rosters(),
    ) { d, v, labels, nodeLabels, rosters ->
        val merged = buildChips(d, v, strangerAgainst(rosters)).toMutableMap()
        buildLabelChips(labels, nodeLabels).forEach { (id, c) -> merged[id] = merged[id].orEmpty() + c }
        merged as Map<String, List<ChipData>>
    },
    container.taskOriginRows,
) { chips, origins ->
    val logins = container.openWorkspaces().associate { it.id to container.credentials.login(it.id) }
    // Where a row lives is said in its workspace's colour (WhereMark) — absent while only one is
    // open. Not the list's own colour: a dot shaped like the workspace's and tinted like the list
    // made one mark mean two things, and the Week's dots disagreed with the Lists side's.
    val hues = container.workspaceColours()
    val account = container.credentials.login(Credentials.ACCOUNT)
    origins.associate { o ->
        o.id to RowMetaEntry(
            task = metaTaskOf(
                chips[o.id].orEmpty(), o.workspaceId, done = false,
                list = o.listName,
                listColour = LabelPalette.byName(hues[o.workspaceId])?.light,
            ),
            me = logins[o.workspaceId]?.takeIf { it.isNotBlank() } ?: account?.takeIf { it.isNotBlank() },
        )
    }
}
    .flowOn(Dispatchers.Default)
    .distinctUntilChanged()

/**
 * The feed, for a screen whose task rows sit several composables down (the calendar's rail). Not
 * static: when the map changes, only the rows that read it recompose.
 */
val LocalRowMeta = androidx.compose.runtime.compositionLocalOf<Map<String, RowMetaEntry>> { emptyMap() }

/** A row's line from its feed entry, read like the Week: [day] is the day being looked at. */
fun RowMetaEntry.partsUnder(
    day: java.time.LocalDate?,
    done: Boolean = task.done,
    timing: Boolean = false,
): List<ie.shoonya.yantra.ui.format.MetaPart> = ie.shoonya.yantra.ui.format.rowMetaParts(
    task.copy(done = done),
    ie.shoonya.yantra.ui.format.RowMetaContext(
        today = java.time.LocalDate.now(),
        now = java.time.LocalTime.now(),
        listedUnder = day,
        showDate = !timing,
        me = me,
    ),
)
