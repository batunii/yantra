package ie.shoonya.yantra.data.search

import ie.shoonya.yantra.data.format.Block
import ie.shoonya.yantra.data.format.Bullet
import ie.shoonya.yantra.data.format.EventRef
import ie.shoonya.yantra.data.format.Heading
import ie.shoonya.yantra.data.format.Numbered
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.Prose
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.workspace.WorkspaceStore

/**
 * What a workspace has archived, read for search.
 *
 * `ARCHITECTURE.md` promises that archived work is "still in git, still findable, out of the
 * index". Out of the index means search cannot find it there, so it comes from the files — the
 * same ones the Archive screen reads, plus each task's own page, because a note is as much a way
 * to remember a finished task as its name is.
 *
 * File reads, so the caller runs this off the main thread. It is asked for when the search screen
 * opens, not on every keystroke.
 */
object SearchArchive {

    fun read(store: WorkspaceStore): List<ArchivedEntry> =
        store.archivedPageIds().flatMap { pageId ->
            store.readArchivedLines(pageId).mapNotNull { line ->
                val task = runCatching { PageCodec.decodeBlock(line) }.getOrNull() as? TaskRef
                    ?: return@mapNotNull null
                ArchivedEntry(
                    workspaceId = store.id,
                    fromPageId = pageId,
                    id = task.id,
                    title = task.title,
                    doneAt = task.doneAt,
                    labels = task.labels,
                    lines = if (task.id.isEmpty()) emptyList() else pageLines(store, task.id),
                )
            }
        }

    /**
     * The words on an archived task's own page.
     *
     * A subtask's line counts here, unlike in the index: its parent has left the working set, so
     * there is no page of its own to return it as, and its name is simply part of what the
     * archived task held. A page that cannot be read costs that task its notes and nothing else.
     */
    private fun pageLines(store: WorkspaceStore, taskId: String): List<String> {
        val file = store.archivedPageFile(taskId)
        if (!file.exists()) return emptyList()
        return runCatching { PageCodec.decode(file.readText()).blocks.mapNotNull(::words) }
            .getOrDefault(emptyList())
    }

    private fun words(block: Block): String? = when (block) {
        is Prose -> block.text
        is Heading -> block.text
        is Bullet -> block.text
        is Numbered -> block.text
        is TaskRef -> block.title
        is EventRef -> block.title
        else -> null
    }
}
