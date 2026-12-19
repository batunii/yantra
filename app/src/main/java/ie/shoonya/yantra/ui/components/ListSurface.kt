package ie.shoonya.yantra.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraColors
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.theme.YantraRadius

/**
 * One task, one line on the page.
 *
 * It has been a slab of rows divided by hairlines, and then a card per row with a few dp between
 * them. Both drew something around every task, and on a list of twenty that is twenty boxes: the
 * page read as furniture with words in it. The week Home showed what a list is without any of it —
 * a line is its glyph and its words, and the space between two lines is what separates them — and
 * a list reads the same way now. Nothing is drawn round a row.
 *
 * The one thing a row can still wear is [started]: the wash that says you are on this task. That
 * is state, not structure, and it is the only fill on the list.
 */
@Composable
fun ListGroupRow(
    modifier: Modifier = Modifier,
    /** Lit in the accent while you are on this task — see [YantraColors.startedWash]. */
    started: Boolean = false,
    content: @Composable () -> Unit,
) {
    val y = Yantra.colors
    val shape = RoundedCornerShape(YantraRadius.card)
    Column(
        modifier
            .fillMaxWidth()
            .then(if (started) Modifier.background(y.startedWash, shape) else Modifier),
    ) {
        content()
    }
}

/**
 * Capture for a list: type and send. Shared by lists and smart lists so adding a task is the same
 * gesture in both — a smart list stamps its own rules onto whatever you add, which is the only
 * difference and it is invisible from here.
 */
@Composable
fun QuickAddBar(
    modifier: Modifier = Modifier,
    placeholder: String = "Add a task…",
    /** The workspace's labels, so a typed `#tag` is tinted the colour it is about to become. */
    labels: List<ie.shoonya.yantra.data.db.LabelEntity> = emptyList(),
    /** The workspace's lists, so `~` can name one — and offer the ones that match while you type. */
    lists: List<String> = emptyList(),
    /** Who `@` may name here. A closed list — see [ie.shoonya.yantra.data.capture.Captured]. */
    people: List<String> = emptyList(),
    /** Tasks a half-typed `[[` could mean. Empty leaves the field with no link completion. */
    findTasks: suspend (String) -> List<ie.shoonya.yantra.data.db.NodeEntity> = { emptyList() },
    /** Typed link name to node id, so the tint agrees with what committing will actually write. */
    resolveLinks: suspend (String) -> Map<String, String> = { emptyMap() },
    onAdd: (String) -> Unit,
    /**
     * Room under the field.
     *
     * The screen edge's worth by default, and much less when the player is sitting underneath to
     * catch it — see [BottomBar].
     */
    bottomPadding: Dp = 22.dp,
) {
    val y = Yantra.colors
    // TextFieldValue rather than String, because tapping a suggestion has to place the caret as
    // well as the text. With a plain String the field keeps the old offset, so completing a name
    // left the caret in the middle of what it had just written and the next keystroke landed inside
    // the list's name.
    var text by remember { mutableStateOf(TextFieldValue()) }

    // Both of these are questions only the database can answer, so they are resolved beside the
    // field rather than inside the transformation that paints it — a VisualTransformation runs on
    // every keystroke and cannot suspend.
    val linkDraft = ie.shoonya.yantra.data.format.Links.draft(text.text, text.selection.start)?.second
    var taskMatches by remember { mutableStateOf<List<ie.shoonya.yantra.data.db.NodeEntity>>(emptyList()) }
    LaunchedEffect(linkDraft) {
        taskMatches = linkDraft?.let { findTasks(it) }.orEmpty()
    }
    var linkIds by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(text.text) { linkIds = resolveLinks(text.text) }

    val send = {
        if (text.text.isNotBlank()) {
            onAdd(text.text.trim())
            text = TextFieldValue()
        }
    }
    // The strip belongs above the bar: growing the bar itself would move the send button
    // under the thumb that was reaching for it.
    Column(modifier.fillMaxWidth().background(y.page)) {
        CaptureSuggestions(
            text = text.text,
            caret = text.selection.start,
            lists = lists,
            people = people,
            tasks = taskMatches,
            onPick = { text = it },
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = bottomPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    // A fill one step above the page and no outline: a field is found by its
                    // ground, the way every control here is.
                    .background(y.tileWarm, RoundedCornerShape(YantraRadius.key))
                    .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = y.textPrimary),
                    cursorBrush = SolidColor(y.accent),
                    // Typing "buy milk tomorrow #home" tints what it understood as you write it, so a
                    // word that is about to leave the title says so first.
                    visualTransformation = rememberCaptureHighlight(labels, lists, people, linkIds),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (text.text.isEmpty()) {
                                // The typed text's own style, so the line does not change size on the first keystroke.
                                Text(placeholder, color = y.textDim, style = MaterialTheme.typography.bodyLarge)
                            }
                            inner()
                        }
                    },
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(40.dp)
                        .background(y.accentFill, RoundedCornerShape(YantraRadius.panel))
                        .border(1.dp, y.accentBorder, RoundedCornerShape(YantraRadius.panel))
                        .clickable(onClick = send),
                    contentAlignment = Alignment.Center,
                ) {
                    YantraIcon(YantraMark.Send, tint = y.accent, contentDescription = "Add task")
                }
            }
        }
    }
}
