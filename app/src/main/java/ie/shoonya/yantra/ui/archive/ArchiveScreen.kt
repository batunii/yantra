package ie.shoonya.yantra.ui.archive

import ie.shoonya.yantra.ui.format.Dates
import androidx.compose.animation.AnimatedContent
import ie.shoonya.yantra.ui.components.arrives
import ie.shoonya.yantra.ui.components.rememberSettled
import ie.shoonya.yantra.ui.components.swapThrough

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavHostController
import ie.shoonya.yantra.ArchivedGroup
import ie.shoonya.yantra.ArchivedTask
import ie.shoonya.yantra.ui.appContainer
import ie.shoonya.yantra.ui.components.ComposedEmpty
import ie.shoonya.yantra.ui.components.Line
import ie.shoonya.yantra.ui.components.NavCircle
import ie.shoonya.yantra.ui.components.rememberTitleScroll
import ie.shoonya.yantra.ui.components.LargeTitle
import androidx.compose.foundation.lazy.rememberLazyListState
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.PageHeader
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraText
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import ie.shoonya.yantra.data.format.Links
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

/**
 * What has left the working set.
 *
 * Archived tasks are deliberately absent from the index — that is the entire point of moving them —
 * so this screen is the one place that reads the archive files directly. It is also the reason the
 * automatic sweep can exist at all: a feature that moves your finished work without anywhere to go
 * and look at it is indistinguishable from one that quietly deletes it.
 *
 * Grouped by the list each task came from, because "where did this go" is answered by "back to where
 * it was" and the grouping is that answer stated in advance.
 */
@Composable
fun ArchiveScreen(nav: NavHostController) {
    val container = appContainer()
    val scope = rememberCoroutineScope()
    val y = Yantra.colors

    var groups by remember { mutableStateOf<List<ArchivedGroup>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }

    // Re-read on every return: the sweep can run while this screen is in the back stack, and a list
    // that still showed the old contents would be the one thing this screen must never do.
    LifecycleResumeEffect(Unit) {
        val job = scope.launch {
            groups = container.archivedItems()
            loaded = true
        }
        onPauseOrDispose { job.cancel() }
    }

    fun restore(group: ArchivedGroup, task: ArchivedTask) {
        scope.launch {
            container.restoreArchived(group.workspaceId, group.pageId, task.line)
            groups = container.archivedItems()
        }
    }

    Column(Modifier.fillMaxSize().background(y.page).statusBarsPadding()) {
        val list = rememberLazyListState()
        val titleScroll = rememberTitleScroll(list)
        PageHeader("Archive", onBack = { nav.popBackStack() }, collapsed = titleScroll.past, largeTitle = false)

        // Rows that were there when the screen opened are simply there; one put back leaves.
        val settled = rememberSettled(loaded)
        // The last one put back takes the list with it: the list goes, then the empty page comes.
        AnimatedContent(
            targetState = loaded && groups.isEmpty(),
            transitionSpec = { swapThrough(rise = 16, sizeAnimated = false) },
            modifier = Modifier.weight(1f),
            label = "archiveEmpty",
        ) { empty ->
        if (empty) {
            Column(Modifier.fillMaxSize().padding(horizontal = PAGE_MARGIN)) {
                LargeTitle("Archive", titleScroll)
                ComposedEmpty("Nothing archived yet")
            }
            return@AnimatedContent
        }

        LazyColumn(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = PAGE_MARGIN),
            state = list,
        ) {
            item(key = "title") { LargeTitle("Archive", titleScroll) }
            item(key = "why") {
                Text(
                    "Finished tasks that left your lists. They are still in the repository — putting " +
                        "one back returns it exactly where it was.",
                    color = y.textMuted,
                    fontSize = YantraType.meta,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            }
            groups.forEach { group ->
                item(key = "h-${group.pageId}") {
                    Column(arrives(fadeIn = settled)) {
                        SectionLabel(group.listTitle)
                        Spacer(Modifier.height(8.dp))
                    }
                }
                // The list throws on two rows with one key, and two lines may say the same.
                itemsIndexed(group.tasks, key = { i, it ->
                    "${group.pageId}-${it.line}" + if (group.tasks.indexOfFirst { t -> t.line == it.line } == i) "" else "-$i"
                }) { _, task ->
                    // Put back, the row fades and the ones under it close the gap.
                    ArchivedRow(task, group.listTitle, arrives(fadeIn = settled)) { restore(group, task) }
                }
                item(key = "s-${group.pageId}") { Spacer(arrives(fadeIn = settled).height(20.dp)) }
            }
            item(key = "bottom") { Spacer(Modifier.navigationBarsPadding().height(32.dp)) }
        }
        }
    }
}

@Composable
private fun ArchivedRow(task: ArchivedTask, list: String, modifier: Modifier = Modifier, onRestore: () -> Unit) {
    val y = Yantra.colors
    // The task row every screen draws, finished: struck, dim, and a record — where it lived and
    // the day it was done, as words (RowMetaContext.history), nothing that asks.
    val meta = remember(task.doneAt, list) {
        ie.shoonya.yantra.ui.format.rowMetaParts(
            ie.shoonya.yantra.ui.format.RowMetaTask(list = list, done = true, doneOn = task.doneAt),
            ie.shoonya.yantra.ui.format.RowMetaContext(today = java.time.LocalDate.now(), history = true),
        )
    }
    ie.shoonya.yantra.ui.components.TaskRowBody(
        taskId = task.line,
        title = androidx.compose.ui.text.AnnotatedString(Links.plain(task.title).ifBlank { "Untitled task" }),
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = ie.shoonya.yantra.ui.theme.YantraType.row,
            fontWeight = FontWeight.W500,
            color = y.textDim,
        ),
        done = true,
        meta = meta,
        // Archived tasks have no page to travel to until they are put back.
        travels = false,
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        trailing = {
            // The way back, on the row itself. Restoring one thing should not require
            // understanding the archive as a whole, which a single "restore everything" demanded.
            // Not the accent: putting a thing back is housekeeping (design-system C22).
            NavCircle(mark = YantraMark.Undo, contentDescription = "Put back", onClick = onRestore)
        },
    )
}

