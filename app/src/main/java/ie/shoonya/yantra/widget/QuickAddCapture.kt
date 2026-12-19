package ie.shoonya.yantra.widget

/**
 * Where a quick-add from a widget files its line.
 *
 * Which of the three is decided by what the widget was configured to show, and carried to
 * [QuickAddActivity] in the intent: nothing, a plain list, or a smart list.
 */
internal sealed interface QuickAddTarget {
    /** The widget names no list — the Inbox, which is also where a stale target ends up. */
    data object Inbox : QuickAddTarget
    data class InList(val id: String) : QuickAddTarget
    data class InSmartList(val id: String) : QuickAddTarget

    companion object {
        fun of(nodeId: String?, isSmart: Boolean): QuickAddTarget = when {
            nodeId == null -> Inbox
            isSmart -> InSmartList(nodeId)
            else -> InList(nodeId)
        }
    }
}

/**
 * The three ways a line can be captured. Each is a path that reads the line with the capture
 * grammar; there is deliberately no fourth that takes the text as it is.
 *
 * An interface rather than the repositories themselves so the routing below, which is the part that
 * went wrong, can be tested without a database. A path answers null when it cannot take the line —
 * a list that has since been deleted, a smart list with nowhere to put a task — and the caller falls
 * back to the Inbox, because a capture surface that silently drops what you typed is worse than one
 * that files it somewhere you can find it.
 */
internal interface QuickAddCapture {
    suspend fun intoInbox(text: String): String?
    suspend fun intoList(listId: String, text: String): String?
    suspend fun intoSmartList(smartListId: String, text: String): String?
}

/**
 * Files [text] where [target] says, reading it as typing.
 *
 * **Every route reads the line.** Only the Inbox route did: `buy milk tomorrow #home` typed into
 * the widget on a list's own home-screen widget came out as a task with that whole sentence for a
 * title, no date and no tag, while the same line in the app's capture bar did all three. The
 * widget is the capture surface people use *because* it is quick, which is the case the grammar
 * exists for.
 *
 * Returns the new task's id, or null when the line was nothing but tokens ("today" is a task called
 * Today, so that is not this case — see [ie.shoonya.yantra.data.capture.CaptureParse]) or empty.
 */
internal suspend fun QuickAddCapture.file(target: QuickAddTarget, text: String): String? {
    val line = text.trim()
    if (line.isEmpty()) return null
    return when (target) {
        QuickAddTarget.Inbox -> intoInbox(line)
        is QuickAddTarget.InList -> intoList(target.id, line) ?: intoInbox(line)
        is QuickAddTarget.InSmartList -> intoSmartList(target.id, line) ?: intoInbox(line)
    }
}
