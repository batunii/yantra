package ie.shoonya.yantra.ui.node

import ie.shoonya.yantra.ui.components.TopBar
import ie.shoonya.yantra.ui.components.WashJoin
import ie.shoonya.yantra.ui.components.startedWash
import ie.shoonya.yantra.ui.components.swipeToStart
import ie.shoonya.yantra.ui.theme.YantraTextStyles
import ie.shoonya.yantra.ui.theme.YantraSpace
import ie.shoonya.yantra.ui.components.carried
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import ie.shoonya.yantra.ui.components.sharedTitle
import ie.shoonya.yantra.ui.components.TitleHints
import ie.shoonya.yantra.ui.components.titleKey
import ie.shoonya.yantra.data.db.startedByList

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.animation.AnimatedVisibility
import ie.shoonya.yantra.ui.components.rememberTitleScroll
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import ie.shoonya.yantra.ui.calendar.EventSheet
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.saveable.rememberSaveable
import ie.shoonya.yantra.ui.components.DoneSectionHeader
import ie.shoonya.yantra.ui.components.appendWhere
import ie.shoonya.yantra.ui.components.rememberSettledSections
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import ie.shoonya.yantra.data.db.LabelEntity
import ie.shoonya.yantra.data.db.NodeEntity
import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.db.SystemKey
import ie.shoonya.yantra.ui.Routes
import ie.shoonya.yantra.ui.smart.Origin
import ie.shoonya.yantra.domain.FocusTimer
import ie.shoonya.yantra.domain.sessionClock
import ie.shoonya.yantra.ui.components.ChipData
import ie.shoonya.yantra.ui.components.ChipStatus
import ie.shoonya.yantra.ui.components.chipStyleFor
import ie.shoonya.yantra.ui.components.ConfirmDialog
import ie.shoonya.yantra.ui.components.YantraMenu
import ie.shoonya.yantra.ui.components.Line
import ie.shoonya.yantra.ui.components.Note
import ie.shoonya.yantra.ui.components.YantraMenuItem
import ie.shoonya.yantra.ui.components.YantraSheet
import ie.shoonya.yantra.ui.components.InlineStyle
import ie.shoonya.yantra.ui.components.inlinePlain
import ie.shoonya.yantra.ui.components.InlineTransformation
import ie.shoonya.yantra.data.capture.CaptureParse
import ie.shoonya.yantra.data.format.Links
import ie.shoonya.yantra.data.format.Markdown
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.ui.components.LabelSuggestions
import ie.shoonya.yantra.ui.components.LinkSuggestions
import ie.shoonya.yantra.ui.components.followLinks
import ie.shoonya.yantra.ui.components.LocalLinkOpener
import ie.shoonya.yantra.ui.components.LocalLinkResolver
import ie.shoonya.yantra.ui.components.inlineAnnotated
import ie.shoonya.yantra.ui.components.inlineMarks
import ie.shoonya.yantra.ui.components.highlighterInk
import ie.shoonya.yantra.ui.components.ListGroupRow
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.appendWhere
import ie.shoonya.yantra.ui.components.NavCircle
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.components.RAIL_WIDTH
import ie.shoonya.yantra.ui.components.PAGE_MEASURE
import ie.shoonya.yantra.ui.components.paneWidth
import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.ui.components.QuickAddBar
import ie.shoonya.yantra.ui.components.ElapsedSlot
import ie.shoonya.yantra.ui.components.timingTaskId
import ie.shoonya.yantra.ui.components.BottomBar
import ie.shoonya.yantra.ui.components.SwitchHereDialog
import ie.shoonya.yantra.ui.components.horizontalFadingEdge
import ie.shoonya.yantra.ui.components.NeutralChip
import ie.shoonya.yantra.ui.components.ChipSize
import ie.shoonya.yantra.ui.components.SelectChip
import ie.shoonya.yantra.ui.components.FocusCount
import ie.shoonya.yantra.ui.components.metaContext
import ie.shoonya.yantra.ui.components.INK_STRIKE_MS
import ie.shoonya.yantra.ui.components.InkStrike
import ie.shoonya.yantra.ui.components.LocalCompletionTempo
import ie.shoonya.yantra.ui.components.LocalYantraHaptics
import ie.shoonya.yantra.ui.components.TaskState
import ie.shoonya.yantra.ui.components.YantraCheckbox
import ie.shoonya.yantra.ui.container
import ie.shoonya.yantra.ui.ink.InkPreview
import ie.shoonya.yantra.data.ink.PAGE_WIDTH_DU
import ie.shoonya.yantra.ui.ink.inkContentHeight
import ie.shoonya.yantra.ui.theme.MonoBreadcrumb
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraMotion
import ie.shoonya.yantra.ui.theme.YantraDisplay
import ie.shoonya.yantra.ui.theme.YantraMono
import ie.shoonya.yantra.ui.theme.YantraText
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.Stable
import androidx.compose.runtime.Immutable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextAlign
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NodePageScreen(nav: NavHostController, nodeId: String) {
    val vm: NodePageViewModel = viewModel(key = "node-$nodeId") { NodePageViewModel(container(), nodeId) }
    val node by vm.node.collectAsStateWithLifecycle()
    val crumbs by vm.breadcrumb.collectAsStateWithLifecycle()
    // The page's own blocks — one flat list. Everything on this screen reasons about it: the tally,
    // the ordinals, the drag geometry, the write line. A block's indentation is its own property,
    // so laying the page out never means walking a tree.
    val allBlocks by vm.blocks.collectAsStateWithLifecycle()
    val taskOrder by vm.taskOrder.collectAsStateWithLifecycle()
    val orderKeys by vm.orderKeys.collectAsStateWithLifecycle()
    val chips by vm.chips.collectAsStateWithLifecycle()
    val pageEvents by vm.events.collectAsStateWithLifecycle()
    val author by vm.author.collectAsStateWithLifecycle()
    val ownEvent by vm.ownEvent.collectAsStateWithLifecycle()
    val meeting by vm.meeting.collectAsStateWithLifecycle()
    // The sheet this page's own event opens in — CALENDAR_PLAN.md §28. Null while closed; holds the
    // line as it currently reads while open, because the sheet edits a block and not a row.
    var editingEvent by remember(nodeId) {
        mutableStateOf<ie.shoonya.yantra.data.format.EventRef?>(null)
    }
    val defs by vm.defs.collectAsStateWithLifecycle()
    val ownValues by vm.ownValues.collectAsStateWithLifecycle()
    val allLabels by vm.allLabels.collectAsStateWithLifecycle()
    val listNames by vm.listNames.collectAsStateWithLifecycle()
    val ownLabels by vm.ownLabels.collectAsStateWithLifecycle()
    val childCounts by vm.childCounts.collectAsStateWithLifecycle()
    val pomoCounts by vm.pomoCounts.collectAsStateWithLifecycle()
    val inkPreviews by vm.inkPreviews.collectAsStateWithLifecycle()
    val linkedNodes by vm.linkedNodes.collectAsStateWithLifecycle()
    val linkTitles by vm.linkTitles.collectAsStateWithLifecycle()
    val people by vm.people.collectAsStateWithLifecycle()
    val peopleState by vm.peopleState.collectAsStateWithLifecycle()
    val canRefreshPeople by vm.canRefreshPeople.collectAsStateWithLifecycle()
    val assignable by vm.assignable.collectAsStateWithLifecycle()

    // The block being typed in and what its field currently holds, so the `[[` strip can ask
    // whether a link is half-written and where. Only ever written by the focused row.
    var linkDraft by remember { mutableStateOf<Pair<String, TextFieldValue>?>(null) }
    // The block whose field holds focus right now, or null. The draft above deliberately outlives
    // a blur, which is right for a completion strip and wrong for Highlight/Underline: a selection
    // left behind in a field you have walked away from is not something to act on.
    var focusedBlockId by remember { mutableStateOf<String?>(null) }
    // The other direction: a link picked from the strip, on its way back into that field.
    var linkInsert by remember { mutableStateOf<Pair<String, TextFieldValue>?>(null) }
    var linkResults by remember { mutableStateOf<List<NodeEntity>>(emptyList()) }
    // The draft before this one, so the `#` strip can tell a space that *finished* a label from a
    // caret that merely arrived next to an old one. See CaptureParse.labelClosedBy.
    var lastDraft by remember { mutableStateOf<Pair<String, TextFieldValue>?>(null) }

    var propertySheetFor by remember { mutableStateOf<String?>(null) }
    var deletingPage by remember { mutableStateOf(false) }
    // Screen level, not inside the property row — see the note on PropertyRow.onRequest. The row is
    // in the band, the band folds when the keyboard comes up, and an editor you have to type into
    // cannot live somewhere that disappears the moment you type.
    var pillRequest by remember { mutableStateOf<PillRequest?>(null) }
    // The label a delete is being confirmed for, with the number of tasks that carry it. Held as a
    // pair because the count is read once, when the cross is pressed — asking "this is on 7 tasks"
    // is a question somebody can answer, where "that was on 7 tasks" is not.
    var deletingLabel by remember { mutableStateOf<Pair<LabelEntity, Int>?>(null) }
    val scope = rememberCoroutineScope()
    // The lists this page could be filed onto — CALENDAR_PLAN.md §28. Null while the picker is shut;
    // read when it opens rather than watched, because it is a one-shot choice and a list appearing
    // underneath a finger mid-tap is worse than a list that is a second out of date.
    var movePicker by remember(nodeId) { mutableStateOf<List<NodeEntity>?>(null) }
    // Which block owns the handles. A column of ⋮ down the right edge is noise on every row to
    // serve the one row you actually want to act on, so a block earns its handle by being
    // touched: focused (text blocks) or long-pressed (anything).
    var activeBlockId by remember { mutableStateOf<String?>(null) }
    // Selection — several blocks at once, for Move to…, Copy, Done and Delete. See DESIGN.md
    // "Selection". A mode rather than a set that happens to be non-empty: emptying it by unticking
    // the last row leaves you selecting, so "N selected" can say 0 instead of the bars vanishing
    // under the finger that is about to tick the next one. Ids in page order are worked out when an
    // action runs (see `selectedInOrder`), so the order things were ticked in never leaks into the
    // file.
    var selecting by remember(nodeId) { mutableStateOf(false) }
    var selected by remember(nodeId) { mutableStateOf<Set<String>>(emptySet()) }
    var confirmingDeleteSelection by remember { mutableStateOf(false) }
    // The move picker, opened for the selection rather than for the page.
    var selectionMovePicker by remember(nodeId) { mutableStateOf<List<NodeEntity>?>(null) }
    // The rows a selection can reach, in page order — what is drawn, so not a folded DONE half.
    // Written after the rows are worked out, further down, and read by the bar above them.
    val selectableRows = remember(nodeId) { mutableStateOf<List<String>>(emptyList()) }
    // The block the caret was last in, which is not the same as the active block: long-pressing a
    // row makes it active without putting a caret in it. Only a caret means "insert around here".
    //
    // Deliberately sticky — set on focus, never cleared on blur. Tapping a button in the add bar
    // takes focus away from the text field, so a value cleared on blur would already be null by
    // the time the button's handler asks where the caret was, and every insert would fall back to
    // the end of the page: exactly the bug this is meant to fix.
    var lastCaretBlockId by remember { mutableStateOf<String?>(null) }
    // Set when an edit moves the caret to another block (Enter split, Backspace merge, tapping
    // the write line). The row whose id matches claims focus once and clears it.
    var caretTarget by remember { mutableStateOf<String?>(null) }
    val drag = remember { BlockDrag() }
    /**
     * The page as it reads under a finger that is carrying a block — null when nothing is being
     * carried. A drag reorders this, not the workspace; the file is written once, on the drop.
     */
    var dragOrder by remember { mutableStateOf<List<NodeEntity>?>(null) }
    /** A drop whose write is still on its way to the index. See commitDrag. */
    var settlingDrag by remember { mutableStateOf(false) }
    val haptics = LocalYantraHaptics.current
    // A freshly-added task auto-focuses for typing (since tapping a row now opens it).
    var justCreatedId by remember { mutableStateOf<String?>(null) }

    val panes = paneWidth()
    val siblings by vm.siblings.collectAsStateWithLifecycle()
    // Held as a State and read only inside the header: the session ticks every second, and reading
    // it here recomposed the whole page with it.
    val liveHere = vm.liveHere.collectAsStateWithLifecycle()
    val workspaceName by vm.workspaceName.collectAsStateWithLifecycle()
    /**
     * Whether the rail has been put away to give the page the whole window.
     *
     * Not remembered across pages on purpose: it is a thing you do to *this* task while you are
     * working on it, and coming back to a list later expecting the rail and not finding it would
     * be a setting you never knowingly changed.
     */
    var soloed by remember { mutableStateOf(false) }
    val railShown = panes.isWide && siblings.size > 1 && !soloed
    val context = LocalContext.current
    // Whether the clipboard holds an image, read from its description alone — reading the clip
    // itself is what makes the system announce a paste, and nothing has been pasted yet.
    val clipboard = remember(context) {
        context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    }
    // When the picture on the clipboard was copied, or null for none. Only a *fresh* one is offered:
    // the clipboard keeps the last picture copied for as long as nothing replaces it, so "a picture
    // is on the clipboard" was true for hours after anyone meant to paste it, and the bar offered
    // Paste image on every page (seen on the phone, 2026-12-22). The keyboard's own clipboard still
    // pastes an older one.
    var clipboardImageAt by remember { mutableStateOf<Long?>(null) }
    var clipboardImage by remember { mutableStateOf(false) }
    val readClipboard = remember(clipboard) {
        {
            val d = runCatching { clipboard.primaryClipDescription }.getOrNull()
            val image = d != null && (0 until d.mimeTypeCount).any { d.getMimeType(it).startsWith("image/") }
            clipboardImageAt = if (image) d!!.timestamp.takeIf { it > 0 } ?: System.currentTimeMillis() else null
        }
    }
    // Fresh for two minutes after the copy, then the key goes away by itself.
    LaunchedEffect(clipboardImageAt) {
        val at = clipboardImageAt
        if (at == null) { clipboardImage = false; return@LaunchedEffect }
        // Which clock the description's stamp is on is told from the value: a wall-clock time is in
        // the trillions of milliseconds, time since boot nowhere near. Either way, the age is right.
        val now = if (at > 1_000_000_000_000L) System.currentTimeMillis() else android.os.SystemClock.elapsedRealtime()
        val age = now - at
        val left = CLIPBOARD_IMAGE_FRESH_MS - age
        clipboardImage = left > 0
        if (left > 0) {
            kotlinx.coroutines.delay(left)
            clipboardImage = false
        }
    }
    // The image is usually copied in another app, while this one could not be told; and the system
    // answers only a focused window. So: asked again each time the page has the window back.
    val windowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) { if (windowFocused) readClipboard() }
    androidx.compose.runtime.DisposableEffect(clipboard) {
        val listener = android.content.ClipboardManager.OnPrimaryClipChangedListener { readClipboard() }
        clipboard.addPrimaryClipChangedListener(listener)
        onDispose { clipboard.removePrimaryClipChangedListener(listener) }
    }
    // A picture added with no line being written (picked from the gallery, or pasted with no caret
    // on the page): the page scrolls to it. A paste made while writing puts the caret on a fresh
    // line after the picture instead, and the page follows the caret (pasteImage).
    var arrivedImage by remember { mutableStateOf<String?>(null) }
    // The fresh line the caret went to after a paste. The page is put so that this line sits at the
    // bottom of what can be seen and the picture just above it — scrolled *down* to what was added.
    // Left to itself the page jumped up as the old line went and the new one took the caret.
    var pastedLine by remember { mutableStateOf<String?>(null) }
    // Paste an image: the bar's key and the text menu's item both come here. Reading the clip
    // itself is what grants this app the copying app's picture; a clip that will not open says so
    // rather than doing nothing.
    val pasteImage: () -> Unit = {
        val uri = runCatching { clipboard.primaryClip }.getOrNull()
            ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        val failed = {
            android.widget.Toast.makeText(context, "Couldn't paste that image", android.widget.Toast.LENGTH_SHORT).show()
        }
        if (uri == null) failed()
        else vm.pasteImage(uri, lastCaretBlockId, onFailed = failed, onCaret = { caretTarget = it; pastedLine = it }, onAdded = { arrivedImage = it })
    }
    val pasteFailed = {
        android.widget.Toast.makeText(context, "Couldn't paste that image", android.widget.Toast.LENGTH_SHORT).show()
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            // Held so this device can keep drawing the full-size original. Not required: the copy
            // that goes into the workspace is what everything falls back to, including this device
            // if the grant is ever revoked.
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            vm.addImage(uri, afterId = lastCaretBlockId, onAdded = { arrivedImage = it })
        }
    }

    val current = node
    val isTask = current?.type == NodeType.TASK
    // The page says what it is once it has settled. A node that never arrives is the difference
    // between "this page is empty" and "this page is not there", which look identical on a screen.
    val nodeLoaded by vm.nodeLoaded.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(nodeId, nodeLoaded, current?.id, current?.type, ownEvent != null) {
        val node = current
        if (node == null) {
            if (nodeLoaded) {
                ie.shoonya.yantra.Trace.warn("page", "opened ${ie.shoonya.yantra.Trace.id(nodeId)} — no such node")
            }
        } else {
            ie.shoonya.yantra.Trace.log(
                "page",
                "opened ${ie.shoonya.yantra.Trace.id(nodeId)} type=${node.type} " +
                    "ext=${ie.shoonya.yantra.Trace.uid(node.extUid)} " +
                    // Whether the header has anything to draw. An event node with no row in the
                    // `event` table is a page that looks blank for a reason nothing else reports.
                    "header=${if (ownEvent != null) "yes" else "no"}",
            )
        }
    }

    /**
     * Whether this page is a **document** — something you type into — rather than a list of rows
     * you open.
     *
     * `isTask` was standing in for this, and the comments through this file say so out loud: "a
     * task's page is a document". That was true while a task was the only thing with a page. An
     * event has one now (CALENDAR_PLAN.md §18) and it is a document in exactly the same sense —
     * notes about a meeting, on the meeting — so the distinction has to be named rather than
     * implied, or an event's page comes up in list mode: prose filtered out, a bar that captures
     * tasks, and no way to write the thing you opened it to write.
     *
     * The places that genuinely mean *a task* — a focus timer, a done state — keep asking `isTask`.
     */
    val isDocument = isTask || current?.type == NodeType.EVENT
    val y = Yantra.colors

    // A list is a list of tasks **and events**. Prose, headings, sketches and images are how you
    // describe a task, so they live on the task's own page — a list page neither shows them nor
    // offers to make one. (The comment here used to point at a `tidyListsToTasksOnly` that would
    // rescue anything predating the rule; there is no such function in the tree, so the claim has
    // been removed rather than repeated.)
    //
    // An event is the exception, and it has to be: one is written here deliberately — by the
    // calendar, which puts a new event on the Inbox and a sitting on its task's list — and filtering
    // it out made the page *lie*. An Inbox holding two events read "Empty", and the only way to
    // reach them was the day they happened to fall on. A thing you put on a page has to be on the
    // page. CALENDAR_PLAN.md §18.
    //
    // **A sitting is the exception to that exception.** It is written here too, right under its
    // task, but it is not a second thing on the list — it is that task, seen as an hour, and the
    // task's own row is already on the page saying so. Drawn, it read as the same item twice. So a
    // list shows appointments and leaves sittings to the calendar; the file still holds them, which
    // is what the calendar and a second device read.
    val blocks = remember(allBlocks, isDocument, pageEvents) {
        if (isDocument) allBlocks
        else allBlocks.filter {
            it.type == NodeType.TASK ||
                (it.type == NodeType.EVENT && pageEvents[it.id]?.event?.forNodeId == null)
        }
    }

    // **A list reads in the device's task order** — priority, then date, unless the person chose
    // otherwise (TaskOrder). A document never: its blocks are prose in the order they were written.
    // `blocks` stays in file order, because everything that writes — a drag, a split, a merge —
    // works out neighbours from the file; this is only how the rows are laid out.
    //
    // Nothing is drawn until the order can be known. Sorting before the priorities had arrived and
    // again once they had is a list rearranging itself as it opens, which is the bug the order was
    // asked for alongside (yantra-tasks, "reordering everytime").
    val sortsRows = !isDocument && taskOrder != ie.shoonya.yantra.data.filter.TaskOrder.AS_WRITTEN
    val displayBlocks = remember(blocks, orderKeys, taskOrder, isDocument) {
        val keys = orderKeys
        when {
            !sortsRows -> blocks
            keys == null -> emptyList()
            else -> ie.shoonya.yantra.data.filter.TaskOrdering.sort(blocks, taskOrder) { n ->
                if (n.type != NodeType.TASK) null
                else (keys[n.id] ?: ie.shoonya.yantra.data.filter.OrderKey(false, null, null)).copy(started = n.inProgress)
            }
        }
    }

    // The list's key for a block: its id, or — straight after a drag has landed — the key its row
    // had before the drop (see below). Held only for exactly the page it was made for: the next
    // change of ids drops it, so two rows can never share a key.
    var keyAlias by remember { mutableStateOf<Pair<List<String>, Map<String, String>>?>(null) }
    val rowKey: (String) -> String = remember(blocks, keyAlias) {
        val alias = keyAlias?.takeIf { it.first == blocks.map { b -> b.id } }?.second
        val f: (String) -> String = { id -> alias?.get(id) ?: id }
        f
    }

    // The moment the reordered page arrives, the preview has nothing left to say and gets out of
    // the way. Keyed on `blocks`, so it runs when — and only when — the page actually changes.
    LaunchedEffect(blocks) {
        if (settlingDrag) {
            // The moved page comes back with new ids for every line the format does not name — they
            // are line numbers, and the lines moved. Carry each row's key over by position, so the
            // list sees the same rows in a new order rather than a page of strangers: no fading in
            // again, no lost scroll, and no row inheriting the text box of whichever block used to
            // have its line number (a heading drew the paragraph's words — seen on the phone,
            // 2026-12-22). Only when the page is the one the drag left, line for line.
            val before = dragOrder
            if (before != null && before.size == blocks.size &&
                before.indices.all { before[it].type == blocks[it].type && before[it].title == blocks[it].title }
            ) {
                val keys = before.map { rowKey(it.id) }
                if (keys.toSet().size == keys.size) keyAlias = blocks.map { it.id } to blocks.map { it.id }.zip(keys).toMap()
            }
            settlingDrag = false
            dragOrder = null
        }
    }
    // ...and a backstop, so a write that never lands cannot leave the page frozen in a preview of
    // an order it does not have.
    LaunchedEffect(settlingDrag) {
        if (!settlingDrag) return@LaunchedEffect
        kotlinx.coroutines.delay(1_500)
        settlingDrag = false
        dragOrder = null
    }

    // A block the format does not name is identified by its line number, so its id stops meaning
    // the same line the moment anything above it is added or removed. A caret remembered across
    // that has to be forgotten rather than trusted: left alone, a stale `<page>~0` still matched
    // *something* — whatever now sat at the top — and the next insert landed there instead of
    // where you were typing.
    LaunchedEffect(blocks) {
        val caret = lastCaretBlockId
        if (caret != null && blocks.none { it.id == caret }) lastCaretBlockId = null
        // The same for a selection: a ticked row that has left the page (deleted elsewhere, moved
        // by a sync) is not something an action should go looking for.
        if (selected.isNotEmpty()) {
            val here = blocks.mapTo(HashSet()) { it.id }
            if (!here.containsAll(selected)) selected = selected.filterTo(LinkedHashSet()) { it in here }
        }
    }

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    /** Into selection, with [first] ticked if given. The caret and the keyboard go: nothing is typed here now. */
    fun startSelecting(first: String? = null) {
        focusManager.clearFocus()
        activeBlockId = null
        selecting = true
        selected = listOfNotNull(first).toSet()
    }
    fun stopSelecting() {
        selecting = false
        selected = emptySet()
    }
    fun flipSelected(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }
    // Back leaves selection before it leaves the page.
    androidx.activity.compose.BackHandler(enabled = selecting) { stopSelecting() }

    // The page's name, glyph, meta and properties are the first item *of the list*, not a band
    // above it. They scroll 1:1 with the finger and go under the bar like any other line; the bar
    // (back · trail or name · actions) is one fixed height and never changes size.
    //
    // This used to be a band that sat above the list and folded with an animated height change.
    // Folding resized the list's viewport in the middle of a gesture, so the content jumped under
    // the finger and the page felt like it was scrolling itself. It also could not read where the
    // list was without oscillating: folding handed ~150dp back to the list, the list clamped to the
    // top, the band reopened, the next scroll folded it — several times a second. Every attempt to
    // fix that fought the symptom (drag-delta accumulators, hysteresis); the cause was the resize.
    //
    // With nothing above the list changing height, the bar's name can be read straight off the
    // list's position: fading a label in a fixed-height bar moves nothing that scrolls, so there is
    // no loop to start.
    //
    // The keyboard no longer folds anything either. It folded the band so a document was not
    // squeezed under it; with the header in the list, the keyboard and bring-into-view simply
    // scroll the page.
    val listState = rememberLazyListState()
    // Text selected across blocks — a document page only. See PageTextSelection.
    val blockGeometry = remember { BlockGeometry() }
    val pageText = remember(listState) { PageTextSelection(blockGeometry, listState) }
    pageText.order = if (isDocument) blocks.map { it.id } else emptyList()
    var rewriteEpoch by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    // A block it reaches having gone (a sync, a delete elsewhere) ends it rather than leaving it
    // pointing at whatever now holds that line number.
    LaunchedEffect(blocks) {
        val ids = blocks.mapTo(HashSet()) { it.id }
        if (pageText.live && (pageText.anchor?.id !in ids || pageText.focus?.id !in ids)) pageText.clear()
    }
    // Item 0 is the header; what it measures is the glyph-and-name row, so the bar takes the name
    // as soon as the name itself has gone under it, not once every pill below it has.
    val titleScroll = rememberTitleScroll(listState, titleIndex = 0, slack = 6.dp)
    val collapsed = titleScroll.past
    // The name, hoisted: the field in the list edits it and the bar shows it. Until the page's own
    // node has been read, the words of the row that opened it — so the name that travelled here has
    // somewhere to land on the first frame. See TitleHints.
    var pageTitle by remember(current?.id) {
        mutableStateOf(current?.title ?: TitleHints.of(titleKey(nodeId)).orEmpty())
    }

    // Direct-child task tallies for the list meta line.
    val taskChildren = blocks.count { it.type == NodeType.TASK }
    val doneChildren = blocks.count { it.type == NodeType.TASK && it.done }

    // What a `[[…|^id]]` on this page is called *now*, so a rename shows through everywhere it is
    // mentioned without anything having gone and rewritten another file.
    val resolveLink: (String) -> String? = remember(linkTitles) { { id -> linkTitles[id] } }

    // Hoisted, because **two** subtrees need it and only one of them is inside the provider below.
    // The assignee sheet lives in PillDialogHost, which was moved out to screen level so the page
    // band could not fold it away mid-keystroke — and out there it was reading the *default*
    // PeopleSource: no roster, and no Collaborators button, on a repository that had both. The
    // sheet then told you to press a control it was not drawing.
    val peopleSource = PeopleSource(
        people = people,
        refreshing = peopleState.first,
        note = peopleState.second,
        onRefresh = if (canRefreshPeople) vm::refreshPeople else null,
    )

    CompositionLocalProvider(
        LocalPeople provides peopleSource,
        LocalLinkResolver provides resolveLink,
        LocalLinkOpener provides { id: String -> nav.navigate(Routes.node(id)) },
        // What a row here may say. A page has no rule, so this never changes under it.
        ie.shoonya.yantra.ui.components.LocalRowContext provides vm.rowContext,
    ) {
    Row(Modifier.fillMaxSize().background(y.page)) {
    // Two panes only where two panes fit. The rail keeps the list you came from beside the page,
    // so stepping to the next task is a tap rather than a trip back through the header — which is
    // the only thing the extra glass is actually good for.
    if (railShown) {
        TaskRail(
            tasks = siblings,
            currentId = nodeId,
            onOpen = { id -> if (id != nodeId) nav.navigate(Routes.node(id)) },
        )
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(y.page),
    ) {
        // Set below, once the page knows which rows it is drawing.
        val selectableIds = selectableRows.value
        // The bar becomes the selection's while selecting: the count, a way out, and Select all.
        // Cross-faded in the same slot, at the same height, so the page under it does not move.
        androidx.compose.animation.Crossfade(
            targetState = selecting,
            animationSpec = tween(ie.shoonya.yantra.ui.components.BAR_TITLE_FADE_MS),
            label = "pageBar",
        ) { selectingNow ->
        if (selectingNow) {
            // What can be seen, not what the file holds: a finished half that is folded away is
            // not ticked by Select all, because nobody would know they had just deleted it.
            val visibleIds = selectableIds
            SelectionBar(
                count = selected.size,
                allSelected = visibleIds.isNotEmpty() && selected.containsAll(visibleIds),
                onClose = { stopSelecting() },
                onSelectAll = {
                    selected = if (selected.containsAll(visibleIds)) emptySet() else visibleIds.toSet()
                },
            )
        } else PageBar(
            title = pageTitle,
            isTask = isTask,
            // The name has scrolled away under the bar. Read off the list; see the note above
            // `titleScroll` for why that is safe now.
            collapsed = collapsed,
            crumbs = crumbs,
            workspace = workspaceName,
            // Each step of the trail is a way up: the parent task, its list. Back, when that is
            // where you came from, so going up does not stack a second copy of the same page.
            onCrumb = { id ->
                if (nav.previousBackStackEntry?.arguments?.getString("nodeId") == id) nav.popBackStack()
                else nav.navigate(Routes.node(id))
            },
            onBack = { nav.popBackStack() },
            // Only where there is a rail to put away. On a phone the page already has the window.
            onSolo = if (panes.isWide && siblings.size > 1) ({ soloed = !soloed }) else null,
            soloed = soloed,
            liveState = liveHere,
            onFocus = {
                // Running already: go to the session rather than to a setup screen offering to
                // start one that is already going.
                nav.navigate(if (liveHere.value != null) Routes.FOCUS_CURRENT else Routes.focus(nodeId))
            },
            // Inbox is where capture lands and cannot be deleted — see SystemKey.isProtected.
            onDelete = if (SystemKey.isProtected(current?.systemKey)) null else ({ deletingPage = true }),
            // A top-level list has no line on any page, so there is nothing to pick up and move.
            onMove = if (current?.parentId == null) null else ({
                scope.launch { movePicker = vm.listsToMoveInto() }
            }),
            // Only where there is something to pick.
            onSelect = if (blocks.isEmpty()) null else ({ startSelecting() }),
        )
        }

        // The header as a composable, drawn as the list's first item below. Declared here so the
        // call reads as it did when it was a band.
        val pageHeader: @Composable () -> Unit = { PageHeaderBlock(
            node = current,
            pageId = nodeId,
            loaded = nodeLoaded,
            isTask = isTask,
            title = pageTitle,
            measure = titleScroll.measure,
            metaTotal = taskChildren,
            metaDone = doneChildren,
            onTitleChange = { pageTitle = it; vm.renamePage(it) },
            onToggleDone = { done -> vm.setDone(nodeId, done) },
            onToggleInProgress = { on -> vm.setInProgress(nodeId, on) },
            properties = {
                ownEvent?.let { event ->
                    MeetingHeader(
                        event,
                        meeting,
                        // Yours to change, or somebody else's to read. `nodeExtUid` is the whole
                        // test: a line carrying one is about a meeting in a calendar this app can
                        // only read.
                        onEdit = if (event.nodeExtUid != null) null else ({
                            scope.launch { editingEvent = vm.eventRef() }
                        }),
                    )
                }
                if (isTask) {
                    PropertyRow(
                        defs = defs,
                        values = ownValues,
                        allLabels = allLabels,
                        attachedLabels = ownLabels,
                        onSet = { def, t, n, d, b -> vm.setProperty(nodeId, def, t, n, d, b) },
                        onClear = { defId -> vm.clearProperty(nodeId, defId) },
                        onDetachLabel = { label -> vm.detachLabel(nodeId, label.id) },
                        onRequest = { pillRequest = it },
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    LinkedRow(
                        targets = linkedNodes,
                        onOpen = { id -> nav.navigate(Routes.node(id)) },
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    // Who added it. Not in Personal, where it could only ever say you — and here
                    // "you" as readily as a name, because on the task's own page the question is
                    // being asked directly. Read, not tapped: it is a fact about the line.
                    val by = author
                    if (by != null && node?.workspaceId?.isNotEmpty() == true) {
                        Text(
                            if (by.second) "Added by you" else "Added by @${by.first}",
                            fontFamily = YantraMono,
                            fontSize = YantraType.caption,
                            color = y.textMuted,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                    // Who is on it, when that is somebody besides you. Your own is already said by
                    // the glyph above and the player below.
                    val n = node
                    if (n != null && n.inProgress) {
                        val me = vm.rowContext.expected.me(n.workspaceId)
                        val others = n.startedByList.filterNot { me != null && it.equals(me, ignoreCase = true) }
                        if (others.isNotEmpty()) Text(
                            "On it: " + others.joinToString(", ") { "@$it" },
                            fontFamily = YantraMono,
                            fontSize = YantraType.caption,
                            color = y.textMuted,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            },
        ) }

        // The page reorders as you drag, rather than showing you a guess about where a drop would
        // land. `dragOrder` is the page as it currently reads under your finger; nothing is written
        // until you let go.
        //
        // This replaces a preview that computed a target index and animated the rows between origin
        // and target aside by the lifted block's own height. Three things were wrong with it. The
        // gap it opened was clamped to a third of the screen, so a sketch or a picture never landed
        // where the space said it would. Nothing scrolled, so a block could only be moved as far as
        // you could already see — on a page of any length, the answer to "move this to the top" was
        // that you could not. And the item being carried was a row of the list like any other, so
        // scrolling its slot off screen disposed it mid-gesture and the drag simply died.
        //
        // Reordering for real fixes all three at once: the gap is the block's own space because it
        // *is* the block's space, the carried row keeps a slot near the finger and so is never
        // recycled, and the drop is "stop here" rather than a second calculation that has to agree
        // with the first.
        val shown = dragOrder ?: displayBlocks
        val liveDisplay by rememberUpdatedState(displayBlocks)
        val liveSorts by rememberUpdatedState(sortsRows)
        // A page opening on its blocks is not every block arriving: until the first real contents
        // have been drawn, rows take their place without a fade, so they do not dissolve in one by
        // one while the screen itself is still coming in. Added afterwards, a row fades in as ever.
        val rowsSettled = ie.shoonya.yantra.ui.components.rememberSettled(shown.isNotEmpty())

        /**
         * The page as it stands right now, for the gesture to read.
         *
         * A `pointerInput` block is keyed on the block's id, so its lambda is built once and then
         * outlives every recomposition around it — it holds whatever the page looked like when the
         * row first appeared. That is fatal here specifically because a block the format does not
         * name is identified by its line number: one re-index and every captured id names a
         * different line, the drop target resolves to nothing, and the drag ends by quietly doing
         * nothing at all. Read through a state that is kept current instead.
         *
         * Tracks the *committed* page rather than [shown]. The preview is what the drag is
         * proposing; asking whether the block ended up somewhere new means asking the page it
         * started on, and pointing this at the preview made the question compare the proposal with
         * itself — always equal, so a drag that plainly moved something wrote nothing.
         */
        val liveBlocks by rememberUpdatedState(blocks)

        /** Puts the carried block where the finger now is, if that is somewhere new. */
        fun settleTarget() {
            val id = drag.id ?: return
            val order = dragOrder ?: return
            val rows = listState.layoutInfo.visibleItemsInfo
            val carried = rows.firstOrNull { it.key == rowKey(id) } ?: return
            val from = order.indexOfFirst { it.id == id }
            if (from < 0) return
            // Where the carried block is drawn: under the finger, held where it was grabbed.
            val top = drag.pointerY - drag.grabOffset
            val bottom = top + carried.size
            // A block changes places with a neighbour once its leading edge passes the middle of
            // that neighbour — the edge going in the direction of travel, so what you see decides.
            //
            // It used to be the row under the *finger*. For a tall block grabbed near its foot that
            // meant dragging a picture wholly above a paragraph moved nothing, and letting go sent it
            // back down; and between rows of different heights the finger was still inside the other
            // row after a swap, so they swapped straight back (both seen on the phone, 2026-12-22).
            // Edges settle: after a swap the neighbour's middle is on the far side of the block.
            fun rowOf(i: Int) = order.getOrNull(i)?.let { b -> rows.firstOrNull { it.key == rowKey(b.id) } }
            val above = rowOf(from - 1)
            val below = rowOf(from + 1)
            val to = when {
                above != null && top < above.offset + above.size / 2f -> from - 1
                below != null && bottom > below.offset + below.size / 2f -> from + 1
                else -> return
            }
            val overId = order[to].id
            // The list holds its top row still, so when that row is one of the two changing places
            // the whole page used to scroll after it. Pin the scroll to the position instead.
            val first = rows.firstOrNull()
            if (first != null && (first.key == rowKey(id) || first.key == rowKey(overId))) {
                listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            }
            dragOrder = order.toMutableList().apply { add(to, removeAt(from)) }
            drag.markMoved()
            haptics?.tick()
        }

        // Vertical only: a block moves up and down among its siblings and never changes level.
        fun commitDrag() {
            val id = drag.id
            val order = dragOrder
            val page = liveBlocks
            val node = page.firstOrNull { it.id == id }
            val to = order?.indexOfFirst { it.id == id } ?: -1
            if (drag.moved && node != null && to >= 0 && page.indexOfFirst { it.id == id } != to) {
                haptics?.thud()
                vm.moveToIndex(node, to)
                // The preview stays up until the page comes back reordered. Dropping it here would
                // snap the block home for as long as the write takes to reach the index and then
                // jump it back — the block arriving twice, in two places, for one move.
                settlingDrag = true
            } else {
                dragOrder = null
            }
            drag.stop()
        }

        // Auto-scroll. Without it a drag can only reach what is already on screen, which on a page
        // of any length is the difference between reordering a document and reordering a screenful.
        //
        // Speed ramps with how far into the band the finger is, so easing towards the edge creeps
        // and holding at the very edge travels — the finger asks for a speed rather than tripping a
        // switch. The target is re-settled after every scrolled frame, because the rows have moved
        // under a finger that has not.
        val autoScrollBand = with(LocalDensity.current) { 72.dp.toPx() }
        val autoScrollStep = with(LocalDensity.current) { 14.dp.toPx() }
        val autoScrollArms = with(LocalDensity.current) { 20.dp.toPx() }
        LaunchedEffect(drag.id) {
            if (drag.id == null) return@LaunchedEffect
            while (true) {
                withFrameNanos { }
                val viewport = listState.layoutInfo.viewportSize.height.toFloat()
                // Picking a block up inside the band is not a request to scroll. Without this, a
                // block lifted near the top or the bottom of the screen started creeping the page
                // the instant it left the ground, before the finger had asked for anything.
                if (viewport <= 0f || drag.travel < autoScrollArms) continue
                val y = drag.pointerY
                val push = when {
                    y < autoScrollBand -> -(1f - y / autoScrollBand)
                    y > viewport - autoScrollBand -> (y - (viewport - autoScrollBand)) / autoScrollBand
                    else -> 0f
                }.coerceIn(-1f, 1f)
                // At either end there is nothing to travel towards, and a band that keeps pushing
                // into a wall feels stuck rather than finished.
                val canGo =
                    (push < 0f && listState.canScrollBackward) || (push > 0f && listState.canScrollForward)
                if (push != 0f && canGo) {
                    listState.scrollBy(push * autoScrollStep)
                    settleTarget()
                }
            }
        }

        // A numbered item's number is its position in the *run* of numbered items it belongs to, so
        // a list that is interrupted by a paragraph starts counting again after it — which is what
        // you see in any editor, and it means nothing has to be stored.
        val ordinals = remember(shown) {
            buildMap {
                // A run is consecutive numbered lines at the same indentation, so an indented list
                // is its own list and starts again at 1.
                var n = 0
                var atIndent = -1
                shown.forEach { c ->
                    if (c.type == NodeType.NUMBERED) {
                        n = if (c.indent == atIndent) n + 1 else 1
                        atIndent = c.indent
                        put(c.id, n)
                    } else {
                        n = 0
                        atIndent = -1
                    }
                }
            }
        }


        // What a row asks of the page, built fresh each composition so it always sees the page as it
        // is now, and handed to rows through one holder that never changes — so a row can skip
        // without holding a stale copy of the page. See [rememberRowActions].
        val rowActions = rememberRowActions(object : PageRowActions {
            override fun activate(child: NodeEntity) { activeBlockId = child.id }
            override fun focusChanged(child: NodeEntity, focused: Boolean) {
                if (focused) lastCaretBlockId = child.id
                if (focused) focusedBlockId = child.id
                else if (focusedBlockId == child.id) focusedBlockId = null
            }
            override fun caretClaimed(child: NodeEntity) {
                if (caretTarget == child.id) caretTarget = null
            }
            override fun split(child: NodeEntity, before: String, after: String) {
                vm.splitBlock(child, before, after) { id -> caretTarget = id }
            }
            override fun mergeBack(child: NodeEntity) {
                val i = blocks.indexOfFirst { it.id == child.id }
                val prev = blocks.getOrNull(i - 1)?.takeIf { it.type in NodeType.TEXTUAL }
                // Only if nothing is nested under it. delete() removes the whole subtree,
                // so backspacing a blank block that still had children would have taken
                // them with it — content you cannot even see from the empty line you are
                // deleting. Backspace must never be able to do that.
                val childless = (childCounts[child.id]?.total ?: 0) == 0
                if (prev != null && childless) {
                    caretTarget = prev.id
                    vm.delete(child.id)
                }
            }
            override fun become(child: NodeEntity, type: String, text: String) {
                vm.becomeBlock(child, type, text) { id -> caretTarget = id }
            }
            override fun draft(child: NodeEntity, value: TextFieldValue) { linkDraft = child.id to value }
            override fun replaced() { linkInsert = null }
            override fun autoFocusConsumed(child: NodeEntity) {
                if (justCreatedId == child.id) justCreatedId = null
            }
            override fun open(child: NodeEntity) {
                // A destination that is this page is not a destination. Belt and braces
                // over the id fix: if a block ever resolves to its own page again, the tap
                // does nothing visible instead of playing a transition onto an identical
                // screen and stacking a second copy on the back stack.
                //
                // Deliberately NOT launchSingleTop. Every task page is the same *destination*
                // — one `node/{nodeId}` in the graph — and singleTop matches on the
                // destination, not on the argument. So it read "you are already on a task
                // page" as "you are already here", popped back to the existing entry and
                // replaced it: the whole chain of pages you had walked down collapsed into
                // one, and Back from a subtask went to the list instead of to its parent.
                // Nesting and singleTop cannot both be true of this route.
                // A sitting has no subject of its own — it is two hours on Thursday, and
                // there is nothing to write about that. Its notes are the task's, so the
                // chevron goes there. CALENDAR_PLAN.md §18.
                val target = pageEvents[child.id]?.event?.forNodeId ?: child.id
                if (target != nodeId) when (child.type) {
                    NodeType.INK -> nav.navigate(Routes.ink(child.id))
                    else -> nav.navigate(Routes.node(target))
                }
            }
            override fun dragStart(child: NodeEntity, pointerY: Float, grabOffset: Float) {
                // Picking a block up no longer makes it active. It used to, for ink and an image
                // only, so a long-press could reach the Delete chip they had no caret to reach it
                // by; a long-press that lets go without moving is now selection (heldInPlace),
                // which carries Delete for any block, and the half-measure went with it.
                dragOrder = if (liveSorts) liveDisplay else liveBlocks
                drag.start(child.id, pointerY, grabOffset)
                haptics?.tick()
            }
            // The finger's own position, accumulated in viewport coordinates. Not compensated for
            // scrolling, deliberately: a scroll moves the page under the finger, not the finger.
            override fun dragMove(dy: Float) {
                // A sorted list is arranged by its order, not by hand: the row lifts (so a hold
                // still selects) but does not travel. "As written" is where arranging lives.
                if (liveSorts) return
                drag.moveTo(drag.pointerY + dy)
                settleTarget()
            }
            override fun dragEnd() {
                if (!liveSorts) { commitDrag(); return }
                drag.stop()
                dragOrder = null
                android.widget.Toast.makeText(
                    context,
                    "Sorted by ${taskOrder.label.lowercase()} — choose “As written” in Settings to arrange by hand",
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }
            override fun dragCancel() {
                drag.stop()
                dragOrder = null
            }
            // Picked up and let go without going anywhere. That was a drag that did nothing; it is
            // the way into selection now, with this block ticked — or, already selecting, a tick.
            override fun heldInPlace(child: NodeEntity) {
                drag.stop()
                dragOrder = null
                haptics?.tick()
                if (selecting) flipSelected(child.id) else startSelecting(child.id)
            }
            override fun toggleSelected(child: NodeEntity) = flipSelected(child.id)
        })

        // One row of the page. Lifted out of the item lambda because a list now draws rows from
        // two places — what is left to do, and the finished half under DONE — and the second
        // copy has to be the same row, not a simplified one. A `LazyItemScope` extension because
        // the body animates its own placement.
        //
        // **Only the row's own values reach it.** The body lives in [PageRow], a composable of its
        // own, and this looks up what belongs to this one row and hands it over. Reading the
        // page-wide maps — chips, counts, previews, which block is active — inside the row itself
        // subscribed every row to all of them, so any edit anywhere on the page, the moment the
        // index came back, recomposed every visible row down to its text field. Now a row whose
        // values are unchanged skips.
        @Composable
        fun LazyItemScope.PageBlock(child: NodeEntity, join: WashJoin = WashJoin.NONE) {
            PageRow(
                child = child,
                washJoin = join,
                appear = rowsSettled,
                lifted = drag.id == child.id,
                anyDrag = drag.id != null,
                active = child.id == activeBlockId,
                claimCaret = child.id == caretTarget,
                autoFocus = child.type == NodeType.TASK && child.id == justCreatedId,
                replaceWith = linkInsert?.takeIf { it.first == child.id }?.second,
                chips = RowChips(chips[child.id].orEmpty()),
                // Open subtasks, not blocks. "hel · 20 ›" was counting the lines of a note — an
                // implementation detail of how a page is stored, printed on the row as though it
                // were something about the task.
                childCount = childCounts[child.id]
                    ?.let { (it.taskCount - it.doneCount).coerceAtLeast(0) } ?: 0,
                ordinal = ordinals[child.id] ?: 0,
                pomoCount = pomoCounts[child.id] ?: 0,
                inkStrokes = inkPreviews[child.id].orEmpty(),
                event = pageEvents[child.id],
                isDocument = isDocument,
                listState = listState,
                drag = drag,
                vm = vm,
                actions = rowActions,
                hasInside = (childCounts[child.id]?.total ?: 0) > 0,
                selecting = selecting,
                picked = child.id in selected,
            )
        }

        // A list settles into two halves; a document keeps its own order and is never split —
        // prose and sketches are not "to do", and a task's page is a document.
        // A meeting that has finished is finished. It is not a task and nobody ticks it, but it is
        // just as done as one, and leaving yesterday's standup at the top of a list among things
        // still to do makes the list wrong in the way a list is not allowed to be wrong.
        //
        // Read once per row, when that row first appears, like everything else here — so a meeting
        // that ends while you are looking at the list stays where it is and joins DONE the next
        // time you open it. That is the same promise ticking a task makes, and it would be strange
        // for the clock to be allowed to move a row out from under you when your own finger is not.
        val endedBy = System.currentTimeMillis()
        val sections = rememberSettledSections(
            key = nodeId,
            live = shown,
            idOf = { it.id },
            isDone = { node ->
                when (node.type) {
                    NodeType.TASK -> node.done
                    NodeType.EVENT -> pageEvents[node.id]?.event?.let { it.endUtc <= endedBy } == true
                    else -> false
                }
            },
            // An event's times arrive from a different query than its row, so for a frame a
            // finished meeting is indistinguishable from an unfinished one. Wait rather than guess.
            canJudge = { node -> node.type != NodeType.EVENT || pageEvents.containsKey(node.id) },
        )
        val todoRows = if (isDocument) shown else sections.todo
        val doneRows = if (isDocument) emptyList() else sections.done
        var doneExpanded by rememberSaveable(nodeId) { mutableStateOf(false) }
        // Started rows that sit next to each other share one wash, so two in a row read as one
        // group rather than two pills pinched together at the seam. Worked out once per change of
        // the rows, out here — inside the lazy content it was redone on every pass of it.
        val joins = remember(todoRows) { washJoins(todoRows) }
        val reachable = remember(todoRows, doneRows, doneExpanded) {
            todoRows.map { it.id } + if (doneExpanded) doneRows.map { it.id } else emptyList()
        }
        androidx.compose.runtime.SideEffect { selectableRows.value = reachable }
        // Whether a block is being carried, for every field on the page — see LocalBlockCarried.
        val carrying = drag.id != null
        val textToolbar = androidx.compose.ui.platform.LocalTextToolbar.current
        LaunchedEffect(carrying, selecting) { if (carrying || selecting) textToolbar.hide() }

        // ---- the page's text selection: what it does ----
        fun pageTextGone() {
            pageText.clear()
            textToolbar.hide()
        }
        /** Copies the selection as markdown, and lets it go. Then [after], if given. */
        fun copyPageText(after: (suspend () -> Unit)? = null) {
            val (s, e) = pageText.ordered() ?: return
            scope.launch {
                val text = vm.copyTextRange(s.id, s.offset, e.id, e.offset)
                if (text.isNotEmpty()) {
                    context.getSystemService(android.content.ClipboardManager::class.java)
                        ?.setPrimaryClip(android.content.ClipData.newPlainText("Yantra", text))
                }
                if (after != null) after() else pageTextGone()
            }
        }
        fun editPageText(edit: ie.shoonya.yantra.data.workspace.WorkspaceWriter.RangeEdit) {
            val (s, e) = pageText.ordered() ?: return
            pageTextGone()
            scope.launch {
                if (vm.editTextRange(s.id, s.offset, e.id, e.offset, edit)) rewriteEpoch++
            }
        }
        fun cutPageText() = copyPageText {
            editPageText(ie.shoonya.yantra.data.workspace.WorkspaceWriter.RangeEdit.DELETE)
        }
        fun selectAllPageText() {
            // Live, not `blocks`: this is called from a gesture built once, which would otherwise
            // be holding the page as it was when the gesture began.
            val page = liveBlocks
            val first = page.firstOrNull() ?: return
            val last = page.last()
            val end = if (last.type in NodeType.TEXTUAL) last.title.orEmpty().length else 1
            pageText.start(TextPoint(first.id, 0), TextPoint(last.id, end))
        }
        /** The floating Copy · Cut · Select all, over the selection. Delete is in the bar below. */
        fun showPageTextMenu() {
            val box = pageText.bounds() ?: return
            val root = pageText.container?.takeIf { it.isAttached }?.localToRoot(Offset.Zero) ?: return
            textToolbar.showMenu(
                rect = box.translate(root),
                onCopyRequested = { copyPageText() },
                onPasteRequested = null,
                onCutRequested = { cutPageText() },
                onSelectAllRequested = { selectAllPageText(); showPageTextMenu() },
            )
        }
        androidx.activity.compose.BackHandler(enabled = pageText.live) { pageTextGone() }
        val textHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
        androidx.compose.runtime.CompositionLocalProvider(
            LocalBlockCarried provides carrying,
            LocalPageSelecting provides selecting,
            LocalBlockGeometry provides blockGeometry.takeIf { isDocument },
            LocalPageRewrite provides rewriteEpoch,
        ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { pageText.container = it }
                .then(
                    if (!isDocument || selecting) Modifier else Modifier.pageTextGestures(
                        sel = pageText,
                        nativeSelection = {
                            val id = focusedBlockId
                            linkDraft?.takeIf { it.first == id }?.let { (bid, v) -> bid to v.selection }
                        },
                        // The field's own selection, caret and keyboard go: the page's is drawn now,
                        // and nothing is typed while it is up.
                        onTakeover = {
                            textToolbar.hide()
                            focusManager.clearFocus()
                        },
                        onSettled = { showPageTextMenu() },
                        onCleared = { textToolbar.hide() },
                        onStep = {
                            textHaptics.performHapticFeedback(
                                androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove
                            )
                        },
                    )
                ),
        ) {
        // The keyboard's own clipboard (and its GIFs and stickers) hands pictures over through the
        // input connection, and asks each field first what it takes. The page's fields are text
        // fields, so they said text, and Samsung's keyboard answered "does not support image
        // pasting here". Every field on the page now also says image/*, and what arrives becomes
        // an image block under the line being written.
        // Bring a just-added picture into sight, with a little of what is above it.
        val nudge = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.roundToPx() }
        LaunchedEffect(pastedLine, todoRows) {
            val id = pastedLine ?: return@LaunchedEffect
            val at = todoRows.indexOfFirst { it.id == id }
            if (at < 0) return@LaunchedEffect          // not in the rows yet; runs again when it is
            // Twice: once laid out, and again once the keyboard has settled from the focus moving.
            repeat(2) { pass ->
                if (pass == 1) kotlinx.coroutines.delay(250) else withFrameNanos { }
                listState.scrollToItem(at + 1)        // + 1: the page header
                val info = listState.layoutInfo
                val line = info.visibleItemsInfo.firstOrNull { it.index == at + 1 }?.size ?: 0
                val room = info.viewportEndOffset - info.viewportStartOffset - info.afterContentPadding
                // Pull the page back so the line sits at the bottom, with a breath under it.
                listState.scrollBy(-(room - line - nudge / 2).coerceAtLeast(0).toFloat())
            }
            pastedLine = null
        }
        LaunchedEffect(arrivedImage, todoRows) {
            val id = arrivedImage ?: return@LaunchedEffect
            val at = todoRows.indexOfFirst { it.id == id }
            if (at < 0) return@LaunchedEffect          // not in the rows yet; runs again when it is
            listState.animateScrollToItem(at + 1, scrollOffset = -nudge)   // + 1: the page header
            arrivedImage = null       // after: clearing the key first would cancel this very scroll
        }
        @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
        InterceptPlatformTextInput(remember(vm) { ImageAcceptingInput { uri, done -> vm.pasteImage(uri, lastCaretBlockId, onFailed = pasteFailed, onDone = done, onCaret = { caretTarget = it; pastedLine = it }, onAdded = { arrivedImage = it }) } }) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxHeight()
                // Holding a line offers "Paste image" beside Paste while the clipboard holds one.
                // The page's fields take text only, so the system's own Paste cannot carry it.
                .appendTextContextMenuComponents {
                    if (clipboardImage) {
                        item(key = PasteImageKey, label = "Paste image") {
                            pasteImage()
                            close()
                        }
                    }
                }
                // The column stays a column. Given a tablet's width the page does not take it —
                // prose set across 1300dp is prose nobody finishes a paragraph of, because the eye
                // loses the line on the way back. See PAGE_MEASURE.
                .then(
                    if (panes.isWide) Modifier.width(PAGE_MEASURE).align(Alignment.TopCenter)
                    else Modifier.fillMaxWidth()
                ),
            // A list and a document are laid out alike now that a list's rows are lines and not
            // cards: both run to the page edge, with the start inset living inside each block's
            // drag gutter so nothing shifts sideways and a task sits at the same place on either.
            contentPadding = PaddingValues(start = 2.dp, end = PAGE_MARGIN, top = 8.dp, bottom = 8.dp),
        ) {
            // Index 0, always — `titleScroll` reads it by position. Every other computation on
            // this list goes by key (the drag's `settleTarget`, a lifted row's slot), and this key
            // is in no block order, so a drag passing over the header resolves to nothing.
            // The list's own 2dp start padding plus this is the page margin; the end is the list's.
            item(key = PAGE_HEADER_KEY, contentType = PAGE_HEADER_KEY) {
                Box(Modifier.padding(start = PAGE_MARGIN - 2.dp)) { pageHeader() }
            }
            items(todoRows, key = { rowKey(it.id) }) { child ->
                CompositionLocalProvider(LocalRowKey provides rowKey(child.id)) {
                    PageBlock(child, joins[child.id] ?: WashJoin.NONE)
                }
            }

            // Collapsed until asked for: what is left is the list, what is finished is the
            // receipt, and the count on the header is usually the whole of what you wanted.
            if (doneRows.isNotEmpty()) {
                item(key = "done-header") {
                    DoneSectionHeader(
                        count = doneRows.size,
                        expanded = doneExpanded,
                        onToggle = { doneExpanded = !doneExpanded },
                        // The list's own 2dp of padding plus this is the page margin — where Today
                        // puts it too.
                        modifier = Modifier.padding(start = PAGE_MARGIN - 2.dp),
                    )
                }
                if (doneExpanded) {
                    items(doneRows, key = { rowKey(it.id) }) { child ->
                        CompositionLocalProvider(LocalRowKey provides rowKey(child.id)) { PageBlock(child) }
                    }
                }
            }
            // The write line is an invitation to a blank page, and nothing else. It shows only when
            // a task's page is genuinely empty; the moment there is anything on the page it goes
            // away, because from then on the page itself tells you where to type — put the caret at
            // the end of the last block and press Enter. A permanent "Write something…" under the
            // last line was a prompt for something you had already started doing.
            //
            // A list never gets one at all: a list captures through the bar at the bottom, the same
            // way a smart list does.
            if (isDocument && blocks.isEmpty()) {
                item(key = "write-line") {
                    // A task's page is where you write *about* the task, so the blank it offers is a
                    // note. Notes are never withheld anywhere — the Note chip, "- " markdown, or one
                    // tap on the type bar all still get you one.
                    WriteLine(
                        label = "Write something…",
                        onClick = { vm.addBlock(NodeType.PARAGRAPH, "") { id -> caretTarget = id } },
                    )
                }
            }
            // The rest of the page is writable. Removing the permanent ghost line was right — it
            // was a prompt for something you had already started — but it left the page below the
            // last block inert, and a document where the empty part cannot be typed into is a
            // document that only accepts text through a toolbar. Tapping here does what tapping
            // under the last line does in any editor: puts the caret on a new line. If the page
            // already ends in a blank block, that blank IS the new line, so it is focused instead
            // of another one being made.
            if (isDocument) {
                item(key = "page-tail") {
                    val tail = blocks.lastOrNull()
                    val endsBlank = tail != null &&
                        tail.title.isNullOrBlank() &&
                        tail.type in NodeType.TEXTUAL
                    Spacer(
                        Modifier
                            .fillMaxWidth()
                            .height(if (blocks.isEmpty()) 120.dp else 220.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                // Nothing is written while selecting; a tap below the last row
                                // must not quietly start a new one.
                                if (selecting) return@clickable
                                if (endsBlank) caretTarget = tail.id
                                else vm.addBlock(NodeType.PARAGRAPH, "") { id -> caretTarget = id }
                            },
                    )
                }
            }
            item(key = "bottom-spacer") { Spacer(Modifier.height(12.dp)) }
        }
        }
        // What an event keeps once its header has scrolled away — CALENDAR_PLAN.md §28. Laid
        // *over* the top of the list rather than added to the bar, so its arriving changes the
        // height of nothing the list is measured against.
        if (isDocument && pageText.live) {
            PageTextSelectionLayer(pageText, Modifier.matchParentSize())
            PageTextAutoScroll(pageText) {
                textHaptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
            }
        }
        val extraEvent = ownEvent
        androidx.compose.animation.AnimatedVisibility(
            visible = collapsed && extraEvent != null,
            enter = fadeIn(tween(ie.shoonya.yantra.ui.components.BAR_TITLE_FADE_MS)),
            exit = fadeOut(tween(ie.shoonya.yantra.ui.components.BAR_TITLE_FADE_MS)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            if (extraEvent != null) Box(
                Modifier
                    .fillMaxWidth()
                    .background(y.page)
                    .padding(start = PAGE_MARGIN, end = PAGE_MARGIN, bottom = 10.dp),
            ) { MeetingStrip(extraEvent, meeting) }
        }
        }
        }

        // The toolbar is a *type selector* for the block you are in, not an add button. Tapping
        // Task / Note / Heading turns the current block into that type; it never appends. Adding
        // is Enter (split) and the write line at the end of the page, which is how a block editor
        // is meant to work — an "add" bar that appends to the page end while you are typing
        // halfway up it just produces blocks you never see.
        //
        // Ink and Image are the exception: they carry content a text block has no way to hold, so
        // they insert below the caret rather than converting.
        val textTypes = NodeType.TEXTUAL
        val caretBlock = blocks.firstOrNull { it.id == lastCaretBlockId }
        fun setType(type: String) {
            val caret = caretBlock
            when {
                caret == null -> vm.addBlock(type, "") { id -> caretTarget = id }
                caret.type == type -> caretTarget = caret.id
                // An event carries a time a text block has no way to hold, which is the same
                // reason ink and image insert rather than convert. Those two never reach this
                // branch because they are not text fields and cannot hold the caret; an event
                // renders as an ordinary line and can, so it has to say so here. Converting would
                // drop the time with no error anywhere, and the line would come back as a note
                // that used to be a meeting.
                caret.type == NodeType.EVENT ->
                    vm.addBlock(type, "", afterId = caret.id) { id -> caretTarget = id }
                // Becoming a task mints the line a real id, so the row the caret was in is about
                // to be a different row. Follow the id the conversion reports rather than the one
                // it started with, or the keyboard drops on every Task tap.
                else -> vm.convert(caret, type) { id -> caretTarget = id }
            }
        }
        fun insertBelow(type: String, payload: String? = null, onCreated: (String) -> Unit = {}) {
            vm.addBlock(type, payload, afterId = lastCaretBlockId, onCreated = onCreated)
        }

        // Actions act on the block you last touched — the caret, or a long-pressed ink/image.
        val actOn = blocks.firstOrNull { it.id == activeBlockId }
        // One inset claim for the whole bottom cluster.
        //
        // Both bars used to take `.navigationBarsPadding().imePadding()` for themselves, as
        // siblings of the page in this same column — which is exactly what the note on
        // LinkSuggestions warns against, and it reserved the keyboard's height twice. On a task's
        // page both of them render (the type bar always, the capture bar as an empty shell, since
        // a document has no quick-add), so raising the keyboard subtracted two keyboards' worth of
        // space from a column that only has one: the page — `weight(1f)` — was squeezed to nothing
        // and the type bar was pushed off the bottom edge. Typing anywhere on a task page made the
        // whole document and the toolbar disappear, and it came back only by leaving and
        // returning, because nothing was wrong with the page except its height.
        //
        // The inset belongs to the cluster, not to whichever bar happens to be bottom-most in a
        // given state — which is the thing that could not be answered locally, since either bar
        // may be the only one showing.
        Column(
            Modifier
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // Lists capture with the same bar as a smart list. A task's page has no such bar: you
            // type into it directly, which is what a document is.
            BottomBar(
                onOpenNow = { n ->
                    nav.navigate(if (n.hasSession) Routes.FOCUS_CURRENT else Routes.focus(n.nodeId))
                },
                onToggleClock = { n -> vm.toggleClock(n.nodeId, n.title) },
                // Lists and workspaces show what is on the go; a task's own page does not. You are
                // already inside one task — a deck of the others is a list of places you are not, and
                // it would sit exactly where the words go on the one screen that is written into.
                showNow = !isDocument,
            ) { bottomPadding ->
                // Not while selecting: the selection's own bar is the bottom of the page then, and
                // a field to type a new task into beside "Delete 4" is two minds at once.
                if (!isDocument && !selecting) {
                    QuickAddBar(
                        labels = allLabels,
                        lists = listNames,
                        people = assignable,
                        findTasks = { q -> vm.linkTargets(q) },
                        resolveLinks = { t -> vm.linkIdsFor(t) },
                        onAdd = { title -> vm.captureTask(title) },
                        bottomPadding = bottomPadding,
                    )
                }
            }
            val timingOccupied by vm.timing.occupied.collectAsStateWithLifecycle()
            timingOccupied?.let {
                SwitchHereDialog(
                    runningTitle = it.byTitle,
                    onConfirm = { vm.timing.confirm() },
                    onDismiss = { vm.timing.dismiss() },
                )
            }
            // Only a task's page is typed into, so only it can be mid-link.
            val typing = linkDraft?.takeIf { isDocument }
            val linkQuery = typing?.let { (_, v) -> Links.draft(v.text, v.selection.end)?.second }
            LaunchedEffect(linkQuery, typing?.first) {
                // Never the block being typed in. A line that links to itself is a line that says
                // nothing, and it is the one candidate guaranteed to match whatever was just typed.
                linkResults = linkQuery
                    ?.let { q -> vm.linkTargets(q).filterNot { it.id == typing?.first } }
                    .orEmpty()
            }
            LinkSuggestions(
                draft = linkQuery,
                results = linkResults,
                onPick = { target ->
                    val (blockId, value) = typing ?: return@LinkSuggestions
                    val span = Links.draft(value.text, value.selection.end)?.first ?: return@LinkSuggestions
                    val written = Links.encode(target.title.orEmpty(), target.id)
                    val next = value.text.replaceRange(span, written)
                    // The caret lands after the closing brackets, not inside them: the link is
                    // finished, and leaving the caret in the middle of it would reopen the strip on
                    // the name that was just chosen.
                    linkInsert = blockId to TextFieldValue(next, TextRange(span.first + written.length))
                },
                // No ime padding of its own, and neither bar has any either: the column around
                // all three holds the keyboard inset once. Two siblings claiming it reserve the
                // keyboard's height twice, which squeezes the page itself to nothing and pushes
                // the bottom bar off the screen — see the note on that column.
            )

            // `#label` in a task row. A task's title carries labels the way the capture bar's line
            // does, but a row has no submit to parse on, so the label is made at the moment the
            // word is finished — a chip tapped here, or the space typed after it — and the word
            // leaves the title as the label lands on the task. Tasks only: a heading or a bullet
            // has nowhere to put a label, so `#` in one is just a hash.
            val labelTyping = typing?.takeIf { (id, _) ->
                blocks.firstOrNull { it.id == id }?.type == NodeType.TASK
            }
            val labelQuery = labelTyping
                ?.takeIf { linkQuery == null }
                ?.let { (_, v) -> CaptureParse.labelDraft(v.text, v.selection.end)?.second }
            val labelNames = remember(allLabels) { allLabels.map { it.name } }
            /** Takes the token at [span] out of [value], attaches [name], and writes the row back. */
            fun settleLabel(blockId: String, value: TextFieldValue, span: IntRange, name: String) {
                val (next, caret) = CaptureParse.withoutToken(value.text, span)
                linkInsert = blockId to TextFieldValue(next, TextRange(caret))
                vm.createAndAttachLabel(blockId, name)
            }
            LaunchedEffect(linkDraft) {
                val now = linkDraft
                val was = lastDraft
                lastDraft = now
                if (now == null || was == null || now.first != was.first) return@LaunchedEffect
                if (labelTyping == null) return@LaunchedEffect
                val (blockId, value) = now
                val closed = CaptureParse.labelClosedBy(
                    was.second.text, was.second.selection.end,
                    value.text, value.selection.end,
                ) ?: return@LaunchedEffect
                // On Enter the row has already been split at the newline and this field truncated
                // to what came before it, so the rewrite is of that half only; the token sits
                // inside it by construction, since the newline was typed right after the word.
                val text = value.text
                val newline = text.indexOf('\n')
                val kept = if (newline >= 0) text.substring(0, newline) else text
                settleLabel(blockId, TextFieldValue(kept, TextRange(kept.length)), closed.first, closed.second)
            }
            LabelSuggestions(
                draft = labelQuery,
                labels = labelNames,
                onPick = { name ->
                    val (blockId, value) = labelTyping ?: return@LabelSuggestions
                    val span = CaptureParse.labelDraft(value.text, value.selection.end)?.first
                        ?: return@LabelSuggestions
                    settleLabel(blockId, value, span, name)
                },
            )
            // Words selected in a prose block: the bar offers to highlight or underline them.
            // Prose only — a task title is a name, and names carry no marks (see Markdown).
            val marking = linkDraft?.takeIf { (id, v) ->
                isDocument && id == focusedBlockId && !v.selection.collapsed &&
                    blocks.firstOrNull { it.id == id }?.type
                        ?.let { it in NodeType.TEXTUAL && it != NodeType.TASK } == true
            }
            fun markable(kind: Markdown.Kind): (() -> Unit)? = marking?.let { (id, v) ->
                {
                    Markdown.toggleMark(v.text, v.selection.start, v.selection.end, kind)?.let { (next, words) ->
                        // Through the same door a picked link takes, so the field, the file and
                        // the draft all hear it — and the words stay selected for a second mark.
                        linkInsert = id to TextFieldValue(next, TextRange(words.first, words.last + 1))
                    }
                }
            }
            if (selecting) {
                // The selection, in page order — the order the file will be written in, whatever
                // order the rows were ticked in.
                val picked = blocks.filter { it.id in selected }
                val ids = picked.map { it.id }
                val canMove = picked.isNotEmpty() &&
                    picked.all { it.type == NodeType.TASK || it.type == NodeType.EVENT }
                fun isPicture(b: NodeEntity) =
                    b.type == NodeType.IMAGE || ie.shoonya.yantra.data.format.ImageEmbed.idOf(b.title) != null
                val hasText = picked.any { it.type != NodeType.INK && !isPicture(it) }
                // Words copy as words. A selection of pictures alone copies the pictures themselves,
                // so they paste into another page (or another app) as pictures.
                val picturesOnly = !hasText && picked.any { isPicture(it) }
                val canCopy = hasText || picturesOnly
                val canFinish = picked.any { it.type == NodeType.TASK && !it.done }
                SelectionActionBar(
                    // A list shows tasks and events and nothing else, so prose filed onto one
                    // would vanish from sight the moment it arrived. Move is offered only for
                    // what the list it lands on would draw.
                    onMove = if (!canMove) null else ({
                        scope.launch { selectionMovePicker = vm.listsToMoveInto() }
                    }),
                    // Sketches are not copied (see WorkspaceWriter.copyLines); pictures are, as
                    // pictures, when nothing but pictures is selected.
                    onCopy = if (!canCopy) null else ({
                        scope.launch {
                            if (picturesOnly) {
                                val files = vm.pictureCopies(ids)
                                val uris = files.map {
                                    androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.clips", it)
                                }
                                if (uris.isNotEmpty()) {
                                    val clip = android.content.ClipData.newUri(context.contentResolver, "Picture", uris.first())
                                    uris.drop(1).forEach { clip.addItem(android.content.ClipData.Item(it)) }
                                    context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(clip)
                                }
                                stopSelecting()
                                return@launch
                            }
                            val text = vm.copyBlocks(ids)
                            if (text.isNotEmpty()) {
                                context.getSystemService(android.content.ClipboardManager::class.java)
                                    ?.setPrimaryClip(android.content.ClipData.newPlainText("Yantra", text))
                            }
                            stopSelecting()
                        }
                    }),
                    // Shown wherever tasks can be: on a list always, on a document once one is
                    // ticked. Offered only while there is an open one to finish.
                    showDone = !isDocument || picked.any { it.type == NodeType.TASK },
                    onDone = if (!canFinish) null else ({ vm.completeBlocks(ids); stopSelecting() }),
                    onDelete = if (picked.isEmpty()) null else ({ confirmingDeleteSelection = true }),
                )
            } else if (isDocument && pageText.live) {
                // The page's text selection, where the type bar was — the same five things the
                // field's own selection would offer, across blocks.
                PageTextBar(
                    onCopy = { copyPageText() },
                    onCut = { cutPageText() },
                    onDelete = { editPageText(ie.shoonya.yantra.data.workspace.WorkspaceWriter.RangeEdit.DELETE) },
                    onHighlight = { editPageText(ie.shoonya.yantra.data.workspace.WorkspaceWriter.RangeEdit.HIGHLIGHT) },
                    onUnderline = { editPageText(ie.shoonya.yantra.data.workspace.WorkspaceWriter.RangeEdit.UNDERLINE) },
                )
            } else BlockTypeBar(
                // Each block is its own field, so the phone's Select all stops at the one the caret
                // is in. With words selected, this takes the whole page into block selection, where
                // Copy, Delete and Move to… reach all of it.
                onSelectPage = linkDraft?.takeIf { (id, v) -> id == focusedBlockId && !v.selection.collapsed }?.let {
                    {
                        startSelecting()
                        selected = selectableRows.value.toSet()
                    }
                },
                onHighlight = markable(Markdown.Kind.HIGHLIGHT),
                highlighted = marking?.let { (_, v) ->
                    Markdown.isMarked(v.text, v.selection.start, v.selection.end, Markdown.Kind.HIGHLIGHT)
                } == true,
                onUnderline = markable(Markdown.Kind.UNDERLINE),
                underlined = marking?.let { (_, v) ->
                    Markdown.isMarked(v.text, v.selection.start, v.selection.end, Markdown.Kind.UNDERLINE)
                } == true,
                // Nothing to pick between on a list: every block on it is a task.
                showTypes = isDocument,
                currentType = caretBlock?.type?.takeIf { it in textTypes },
                onTask = { setType(NodeType.TASK) },
                onText = { setType(NodeType.PARAGRAPH) },
                onHeading = { setType(NodeType.HEADING) },
                onBullet = { setType(NodeType.BULLET) },
                onNumbered = { setType(NodeType.NUMBERED) },
                onInk = { insertBelow(NodeType.INK) { id -> nav.navigate(Routes.ink(id)) } },
                onImage = { imagePicker.launch(arrayOf("image/*")) },
                // A page's text fields take text only, so the keyboard's paste cannot carry an
                // image into them. When the clipboard holds one, the bar offers it instead.
                onPasteImage = if (clipboardImage) pasteImage else null,
                actOnTask = actOn?.type == NodeType.TASK,
                // Tab and shift-tab. A line can only go one step deeper than the line above it, so
                // Indent is offered only while there is room, and never on the first block.
                onIndent = actOn?.takeIf { block ->
                    val i = blocks.indexOfFirst { it.id == block.id }
                    i > 0 && block.indent <= blocks[i - 1].indent
                }?.let { block -> { vm.indent(block) } },
                onOutdent = actOn?.takeIf { it.indent > 0 }?.let { block -> { vm.outdent(block) } },
                onProperties = actOn?.let { block -> { propertySheetFor = block.id } },
                onFocusTask = actOn?.takeIf { it.type == NodeType.TASK }
                    ?.let { block -> { nav.navigate(Routes.focus(block.id)) } },
                onDelete = actOn?.let { block ->
                    {
                        if (activeBlockId == block.id) activeBlockId = null
                        if (lastCaretBlockId == block.id) lastCaretBlockId = null
                        vm.delete(block.id)
                    }
                },
            )
        }
    }
    }

    }

    // Leaving the page is the moment trailing blanks become litter rather than workspace.
    DisposableEffect(Unit) {
        onDispose { vm.pruneTrailingBlanks(childCounts.mapValues { it.value.total }) }
    }

    propertySheetFor?.let { targetId ->
        PropertySheet(
            vm = vm,
            targetId = targetId,
            onDismiss = { propertySheetFor = null },
        )
    }

    // Changing your own event, from its own page — CALENDAR_PLAN.md §28.
    //
    // The same sheet the calendar opens, deliberately: an event has four or five fields whether you
    // reached it by tapping a block or by opening its page, and two editors for one thing is how
    // they come to disagree about what a save means.
    editingEvent?.let { ref ->
        EventSheet(
            initial = ref,
            day = ref.time.start.toLocalDate(),
            onSave = { vm.saveEvent(it); editingEvent = null },
            // Deleting belongs to the page's own menu, which already has it and already asks first.
            // A second way to delete, on a sheet reached from inside the thing being deleted, is a
            // way to be left looking at a page that is no longer there.
            onDelete = null,
            onDismiss = { editingEvent = null },
        )
    }

    // Every editor the property row offers, drawn out here where the band cannot fold it away —
    // and given the page's own people, because out here it is outside the provider that supplies
    // them.
    CompositionLocalProvider(LocalPeople provides peopleSource) {
    PillDialogHost(
        request = pillRequest,
        allLabels = allLabels,
        attachedLabels = ownLabels,
        onSet = { def, t, n, d, b -> vm.setProperty(nodeId, def, t, n, d, b) },
        onSetDue = { d, hasTime, rem -> vm.setDue(nodeId, d, hasTime, rem) },
        onSetDeadline = { d -> vm.setDeadline(nodeId, d) },
        onClear = { defId -> vm.clearProperty(nodeId, defId) },
        onAttachLabel = { label -> vm.attachLabel(nodeId, label.id) },
        onCreateAndAttachLabel = { name, colour -> vm.createAndAttachLabel(nodeId, name, colour) },
        onRecolourLabel = { label, colour -> vm.setLabelColor(label.id, colour) },
        // Counted before it is offered, so the question names a number you can weigh.
        onDeleteLabel = { label -> scope.launch { deletingLabel = label to vm.labelUsage(label.id) } },
        onDismiss = { pillRequest = null },
    )
    }

    deletingLabel?.let { (label, uses) ->
        ConfirmDialog(
            title = "Delete \"${label.name}\"?",
            body = when (uses) {
                0 -> "Nothing is using it, so nothing else changes."
                1 -> "It will be taken off 1 task. The task itself is not deleted."
                else -> "It will be taken off $uses tasks. The tasks themselves are not deleted."
            },
            onDismiss = { deletingLabel = null },
            onConfirm = {
                vm.deleteLabel(label.id)
                deletingLabel = null
            },
        )
    }

    movePicker?.let { lists ->
        MoveToListDialog(
            lists = lists,
            currentParent = current?.parentId,
            onDismiss = { movePicker = null },
            onPick = { id -> movePicker = null; vm.moveToList(id) },
        )
    }

    // The selection's two questions. Both read the selection in page order at the moment of the
    // answer, so a row unticked while the sheet was up is not carried along.
    selectionMovePicker?.let { lists ->
        MoveToListDialog(
            lists = lists,
            currentParent = nodeId,
            onDismiss = { selectionMovePicker = null },
            onPick = { id ->
                selectionMovePicker = null
                vm.moveBlocks(blocks.filter { it.id in selected }.map { it.id }, id)
                stopSelecting()
            },
        )
    }

    if (confirmingDeleteSelection) {
        val doomed = blocks.filter { it.id in selected }
        val n = doomed.size
        // Named for what they are when they are all one thing, so the question reads as a sentence
        // about this page rather than about "blocks".
        val noun = when {
            doomed.all { it.type == NodeType.TASK } -> if (n == 1) "task" else "tasks"
            else -> if (n == 1) "block" else "blocks"
        }
        ConfirmDialog(
            title = "Delete $n $noun?",
            body = if (doomed.any { it.type == NodeType.TASK })
                "Anything written inside a task goes with it. Lines indented under one stay."
            else "Lines indented under these stay.",
            onDismiss = { confirmingDeleteSelection = false },
            onConfirm = {
                confirmingDeleteSelection = false
                if (activeBlockId in selected) activeBlockId = null
                if (lastCaretBlockId in selected) lastCaretBlockId = null
                vm.deleteBlocks(doomed.map { it.id })
                stopSelecting()
            },
        )
    }

    if (deletingPage && current != null) {
        ConfirmDialog(
            title = "Delete \"${current.title.orEmpty()}\"?",
            body = "This page and everything inside it will be deleted.",
            onDismiss = { deletingPage = false },
            onConfirm = {
                deletingPage = false
                vm.delete(nodeId)
                nav.popBackStack()
            },
        )
    }
}

/**
 * Where to file this page — CALENDAR_PLAN.md §28.
 *
 * Every list the app has, not only this workspace's: a node made by tapping somebody's meeting
 * lands in Inbox because something has to catch it, and where it belongs is a separate question
 * answered later. Which repository a list lives in is not what somebody is thinking about while
 * filing, so the picker does not ask — [ie.shoonya.yantra.data.workspace.Workspaces.moveAcross]
 * sorts out which kind of move it turned out to be.
 */
@Composable
private fun MoveToListDialog(
    lists: List<NodeEntity>,
    currentParent: String?,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    // A sheet of rows rather than a dialog of them: a workspace can have dozens of lists, and a
    // sheet is the surface that can hold a long list and still be dismissed by a thumb.
    YantraSheet(onDismiss = onDismiss, title = "Move to list", inset = 0.dp, spacing = 0.dp, scrollable = true) {
        if (lists.isEmpty()) {
            Note("There are no other lists to move this to.", Modifier.padding(horizontal = PAGE_MARGIN, vertical = 12.dp))
        } else {
            lists.forEach { list ->
                val here = list.id == currentParent
                // The list it is already on is shown and not offered: taking it out of the picker
                // would read as the list having been deleted.
                Line(
                    title = list.title.orEmpty().ifBlank { "Untitled list" },
                    quiet = here,
                    meta = if (here) "here" else null,
                    onClick = if (here) null else ({ onPick(list.id) }),
                )
            }
        }
    }
}

/**
 * The node page's bar: back · trail (or, once the name has scrolled under it, the name) · actions.
 *
 * One fixed height, always — the row is as tall as its circles whichever label it shows, and the
 * two labels only cross-fade. The page's name and everything under it are [PageHeaderBlock], the
 * list's first item; see the note above `titleScroll` for why the header is not a band any more.
 */
@Composable
private fun PageBar(
    /** The page's name as it stands, for the bar to show once the field has gone under it. */
    title: String,
    isTask: Boolean,
    /** The name has scrolled away: show it here instead of the trail. */
    collapsed: Boolean,
    /** Ancestors, root → parent, as id and title. */
    crumbs: List<Pair<String, String>>,
    /** The repository this page is in, named. First step of the trail. */
    workspace: String,
    /** Opens an ancestor from the trail. */
    onCrumb: (String) -> Unit = {},
    onBack: () -> Unit,
    /** Puts the rail away so the page has the whole window. Null where there is no rail. */
    onSolo: (() -> Unit)?,
    soloed: Boolean,
    /** The session running on this page's own task, if there is one. */
    liveState: androidx.compose.runtime.State<FocusTimer.State?>,
    onFocus: () -> Unit,
    onDelete: (() -> Unit)?,
    /** Opens the list picker. Null on a page that has no line to move — a top-level list. */
    onMove: (() -> Unit)?,
    /** Into selection. Null on a page with nothing on it to select. */
    onSelect: (() -> Unit)? = null,
) {
    val live = liveState.value
    val y = Yantra.colors
    val crumbCurrent = y.textSecondary
    var menu by remember { mutableStateOf(false) }
    // What a link in this title is called, for the bar, which shows the name without a field.
    val bandResolve = LocalLinkResolver.current
    // The one top bar (TopBar): the back key at the same inset as every other screen's, the
    // network pulse, and the page's own keys. The trail and the folded name share the title slot.
    TopBar(
        onBack = onBack,
        showTitle = true,
        modifier = Modifier.background(y.page).statusBarsPadding(),
        actions = {
            if (onSolo != null) {
                NavCircle(
                    mark = if (soloed) YantraMark.Collapse else YantraMark.Expand,
                    contentDescription = if (soloed) "Show the list beside this page" else "Just this page",
                    onClick = onSolo,
                )
                Spacer(Modifier.width(8.dp))
            }
            if (isTask) {
                if (live != null) {
                    // The clock, where the work is. A circle cannot hold four digits, so while a
                    // session is running the control becomes a readout — and stays the same target,
                    // in the same place, opening the same screen.
                    //
                    // It shows what the focus screen shows: a countdown reports what is left, a
                    // stopwatch what has been given. Two surfaces reading the same session must not
                    // disagree about the number on it.
                    val shown = live.readingSecs
                    Row(
                        Modifier
                            // A key, so round; told by its fill, with nothing drawn round it.
                            .clip(RoundedCornerShape(YantraRadius.key))
                            .background(y.accentFill)
                            .clickable(onClick = onFocus)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        YantraIcon(YantraMark.Focus, tint = y.accent, contentDescription = "Open the running session")
                        Text(
                            sessionClock(shown),
                            fontFamily = YantraMono,
                            fontSize = YantraType.section,
                            fontWeight = FontWeight.W700,
                            letterSpacing = 0.5.sp,
                            color = y.accentText,
                            modifier = Modifier.padding(start = 5.dp),
                        )
                    }
                } else {
                    NavCircle(
                        mark = YantraMark.Focus,
                        contentDescription = "Focus on this task",
                        onClick = onFocus,
                        // Not the accent while idle: nothing is running yet. The readout above is
                        // the accent, once it is (design-system C22).
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
            Box {
                NavCircle(
                    mark = YantraMark.More,
                    contentDescription = "Page options",
                    onClick = { menu = true },
                )
                YantraMenu(expanded = menu, onDismiss = { menu = false }) {
                    // First: it is about what is on the page, and the two below are about the page.
                    onSelect?.let { select ->
                        YantraMenuItem(text = "Select", onClick = { menu = false; select() })
                    }
                    onMove?.let { move ->
                        YantraMenuItem(text = "Move to list\u2026", onClick = { menu = false; move() })
                    }
                    if (onDelete != null) {
                        YantraMenuItem(text = "Delete", onClick = { menu = false; onDelete() })
                    }
                }
            }
        },
    ) {
        // Both labels share one slot and only fade, so nothing beside them moves and the bar
        // does not change height when one gives way to the other.
        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(
                visible = !collapsed,
                enter = fadeIn(tween(ie.shoonya.yantra.ui.components.BAR_TITLE_FADE_MS)),
                exit = fadeOut(tween(ie.shoonya.yantra.ui.components.BAR_TITLE_FADE_MS)),
            ) {
                val parent = crumbs.lastOrNull()
                if (parent != null) {
                    // The way up, as a key: the same warm fill as the round keys either side of it,
                    // stretched to hold a name, with the Up wedge saying where it goes. A link-blue
                    // word in the bar read as a stray hyperlink; this reads as part of the bar.
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Row(
                            Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(YantraRadius.key))
                                .background(y.tileWarm)
                                .clickable(role = androidx.compose.ui.semantics.Role.Button) { onCrumb(parent.first) }
                                .semantics { contentDescription = "Up to ${parent.second}" }
                                .padding(start = 10.dp, end = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            YantraIcon(YantraMark.Up, size = 16.dp, tint = y.textMuted)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                parent.second,
                                fontFamily = YantraText,
                                fontSize = YantraType.section,
                                fontWeight = FontWeight.W600,
                                color = crumbCurrent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    // A page with no parent: its workspace, named, and nothing to tap.
                    Text(
                        workspace,
                        fontFamily = YantraText,
                        fontSize = YantraType.section,
                        fontWeight = FontWeight.W500,
                        color = y.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = collapsed,
                enter = fadeIn(tween(ie.shoonya.yantra.ui.components.BAR_TITLE_FADE_MS)),
                exit = fadeOut(tween(ie.shoonya.yantra.ui.components.BAR_TITLE_FADE_MS)),
            ) {
                Text(
                    // Reduced to its words. This is a plain Text with no transformation on it, so
                    // a title holding a link would otherwise show the brackets and the whole UUID —
                    // the one thing the link design promises is never seen.
                    inlinePlain(title, bandResolve).ifBlank { "Untitled" },
                    fontFamily = YantraDisplay,
                    fontSize = YantraType.card, fontWeight = FontWeight.W700, letterSpacing = (-0.2).sp,
                    color = y.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The key of the node page's header item — the list's first. */
private const val PAGE_HEADER_KEY = "page-header"

/**
 * The page's glyph, name, meta line and properties: the first item of the page's list, so it
 * scrolls with the page rather than folding above it. [measure] goes on the glyph-and-name row
 * alone, so the bar takes the name when the name itself has gone, not once every pill has.
 */
@Composable
private fun PageHeaderBlock(
    /** This page's id, known before its node has been read — see [TitleHints]. */
    pageId: String,
    node: NodeEntity?,
    /** Whether the node's row has arrived. Before it has, the page says nothing about itself. */
    loaded: Boolean,
    isTask: Boolean,
    title: String,
    measure: Modifier,
    metaTotal: Int,
    metaDone: Int,
    onTitleChange: (String) -> Unit,
    onToggleDone: (Boolean) -> Unit,
    onToggleInProgress: (Boolean) -> Unit,
    properties: @Composable () -> Unit,
) {
    val y = Yantra.colors
    // The band's 22dp under its last line, plus the 8dp the list opens with.
    Column(Modifier.fillMaxWidth().padding(bottom = 30.dp)) {
    Column(measure) {
        Row(
            // The bar's 6dp under it and the list's 8dp over this make the 22dp the band
            // had between its top row and the name.
            Modifier.padding(top = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (isTask && node != null) {
                // The same glyph as the row that led here, so the task looks like itself on
                // its own page. Frame stays neutral: this is the task's page, not a list, and
                // priority is reported by its pill below.
                //
                // This page has no row to swipe, so the swipe lives on the glyph itself
                // here. Without it, removing the long-press would have left a task with no
                // way to be marked in progress from its own page — the one screen where you
                // are most likely to be deciding to start it.
                // The one swipe-to-start, on the glyph itself, with a shorter 56dp throw: the
                // glyph is the only thing on this band to swipe.
                val bandSwipe = ie.shoonya.yantra.ui.components.rememberSwipeToStart(
                    node.id, node.inProgress, onToggleInProgress, commitAt = 56.dp,
                )
                Box(Modifier.swipeToStart(bandSwipe)) {
                // The one task glyph at a row's 26dp (C24 has two sizes, 26 and 20; this was 30).
                // Priority stays off: it is reported by the page's pill below.
                ie.shoonya.yantra.ui.components.TaskGlyph(
                    taskId = node.id,
                    done = node.done,
                    inProgress = node.inProgress,
                    onDone = onToggleDone,
                    swipeProgress = bandSwipe.progress,
                    priority = null,
                    modifier = Modifier.padding(top = 6.dp),
                )
                }
                Spacer(Modifier.width(12.dp))
            }
            // The page's own name is a task line too — it can hold a link, and it has to
            // read the same way that line does everywhere else. Without this the one place
            // that names the task most loudly was also the only place still shouting a UUID.
            val titleStyle = remember(y.textDim, y.accent, y.textMuted) {
                InlineStyle(marker = y.textDim, link = y.accent, brokenLink = y.textMuted, token = y.textMuted)
            }
            val titleResolve = LocalLinkResolver.current
            val titleOpen = LocalLinkOpener.current
            var titleLayout by remember(node?.id) { mutableStateOf<TextLayoutResult?>(null) }
            val titleLinks = remember(title, titleResolve) {
                Links.collapse(title, titleResolve).shown
            }
            BasicTextField(
                value = title,
                onValueChange = onTitleChange,
                // Inbox's name is fixed — see SystemKey.isProtected.
                readOnly = SystemKey.isProtected(node?.systemKey),
                textStyle = MaterialTheme.typography.headlineMedium.copy(color = y.textPrimary),
                cursorBrush = SolidColor(y.accent),
                // A page title is a name, so no emphasis — the same rule task rows follow.
                visualTransformation = remember(titleStyle, titleResolve) {
                    InlineTransformation(
                        style = titleStyle,
                        emphasis = false,
                        resolve = titleResolve,
                    )
                },
                onTextLayout = { titleLayout = it },
                /**
                 * A name is allowed three lines, and no more.
                 *
                 * It was a band above the page, and every line the title grew was a line the
                 * document lost: at four lines of 32sp with the keyboard up the document was
                 * about one line tall. It scrolls with the page now, so that is no longer a
                 * trap, but a name of more than three lines is a paragraph, not a name.
                 *
                 * The clamp is on the *field*, not on a Text, so nothing is lost: a longer
                 * name still scrolls inside the three lines while it is being edited, and
                 * the bar carries it whole once it has scrolled away. Three rather than two because two is
                 * a tight allowance for something that is genuinely called this.
                 */
                maxLines = 3,
                modifier = Modifier
                    // Where the row that opened this page lands: its name travels here
                    // and grows into this one — see sharedTitle.
                    .sharedTitle(titleKey(pageId))
                    .fillMaxWidth()
                    .followLinks(node?.id, { titleLayout }, { titleLinks }, titleOpen),
                decorationBox = { inner ->
                    Box {
                        // "Untitled" is an answer, so it waits until there is one. Before
                        // the row arrives this said the page had no name, which is how a
                        // page that was sixty milliseconds behind came to look exactly like
                        // a page that was not there — see NodePageViewModel.nodeLoaded.
                        if (title.isEmpty() && loaded) {
                            Text("Untitled", style = MaterialTheme.typography.headlineMedium, color = y.textDim)
                        }
                        inner()
                    }
                },
            )
        }

    }

        if (!isTask && metaTotal > 0) {
            // How far along, as a thing you can see at a glance and a few words for the
            // rest. The bar fills on a soft spring when you finish something, so ticking
            // a task off visibly moves the list forward — a small reward, said once.
            ListProgress(done = metaDone, total = metaTotal, modifier = Modifier.padding(top = 14.dp))
        }

        properties()
    }
}

/**
 * A row's chips, compared by what they say.
 *
 * The chip lists are rebuilt whenever the index comes back, so a new list with the same chips is
 * the ordinary case — and a bare `List` is compared by identity when Compose decides whether a
 * row can skip. Wrapping it lets an unchanged row be recognised as unchanged.
 */
@Immutable
private data class RowChips(val list: List<ChipData>)

/** What a row of the page asks of the page. See [rememberRowActions]. */
private interface PageRowActions {
    fun activate(child: NodeEntity)
    fun focusChanged(child: NodeEntity, focused: Boolean)
    fun caretClaimed(child: NodeEntity)
    fun split(child: NodeEntity, before: String, after: String)
    fun mergeBack(child: NodeEntity)
    fun become(child: NodeEntity, type: String, text: String)
    fun draft(child: NodeEntity, value: TextFieldValue)
    fun replaced()
    fun autoFocusConsumed(child: NodeEntity)
    fun open(child: NodeEntity)
    fun dragStart(child: NodeEntity, pointerY: Float, grabOffset: Float)
    fun dragMove(dy: Float)
    fun dragEnd()
    fun dragCancel()
    /** Picked up and let go without moving: into selection with this row, or a tick if already in it. */
    fun heldInPlace(child: NodeEntity)
    /** A tap on a row while selecting. */
    fun toggleSelected(child: NodeEntity)
}

/**
 * One holder for the page's row actions, the same object for the life of the page, that forwards
 * each call to the most recent [latest].
 *
 * A row can only skip if what it is handed is equal to last time. Handlers written inline close
 * over the page's state as it was that composition, so they are new every time and no row ever
 * skips; remembering them once would skip, and then act on a page that has since moved on — the
 * trap the drag's own `liveBlocks` exists to avoid. Forwarding through an updated state is both:
 * one identity, current behaviour.
 */
@Composable
private fun rememberRowActions(latest: PageRowActions): PageRowActions {
    val current = rememberUpdatedState(latest)
    return remember {
        object : PageRowActions {
            override fun activate(child: NodeEntity) = current.value.activate(child)
            override fun focusChanged(child: NodeEntity, focused: Boolean) =
                current.value.focusChanged(child, focused)
            override fun caretClaimed(child: NodeEntity) = current.value.caretClaimed(child)
            override fun split(child: NodeEntity, before: String, after: String) =
                current.value.split(child, before, after)
            override fun mergeBack(child: NodeEntity) = current.value.mergeBack(child)
            override fun become(child: NodeEntity, type: String, text: String) =
                current.value.become(child, type, text)
            override fun draft(child: NodeEntity, value: TextFieldValue) = current.value.draft(child, value)
            override fun replaced() = current.value.replaced()
            override fun autoFocusConsumed(child: NodeEntity) = current.value.autoFocusConsumed(child)
            override fun open(child: NodeEntity) = current.value.open(child)
            override fun dragStart(child: NodeEntity, pointerY: Float, grabOffset: Float) =
                current.value.dragStart(child, pointerY, grabOffset)
            override fun dragMove(dy: Float) = current.value.dragMove(dy)
            override fun dragEnd() = current.value.dragEnd()
            override fun dragCancel() = current.value.dragCancel()
            override fun heldInPlace(child: NodeEntity) = current.value.heldInPlace(child)
            override fun toggleSelected(child: NodeEntity) = current.value.toggleSelected(child)
        }
    }
}

/**
 * One row of a page: the block, its drag gutter, its grip, and its placement. Everything it shows
 * arrives as a parameter, so when none of them changed it skips — see `PageBlock`.
 */
@Composable
private fun LazyItemScope.PageRow(
    child: NodeEntity,
    lifted: Boolean,
    anyDrag: Boolean,
    active: Boolean,
    claimCaret: Boolean,
    autoFocus: Boolean,
    replaceWith: TextFieldValue?,
    chips: RowChips,
    childCount: Int,
    ordinal: Int,
    pomoCount: Int,
    inkStrokes: List<androidx.ink.strokes.Stroke>,
    event: ie.shoonya.yantra.data.db.EventWithTitle?,
    isDocument: Boolean,
    listState: LazyListState,
    drag: BlockDrag,
    vm: NodePageViewModel,
    actions: PageRowActions,
    hasInside: Boolean = true,
    washJoin: WashJoin = WashJoin.NONE,
    /** Whether a row that appears now fades in — false while the page is first filling. */
    appear: Boolean = true,
    /** The page is selecting: a tap ticks this row rather than reaching anything inside it. */
    selecting: Boolean = false,
    /** Ticked, while [selecting]. */
    picked: Boolean = false,
) {
    val y = Yantra.colors
    // Tasks, sketches and images are carried; prose is not. A handle on every paragraph
    // was mostly noise, but a sketch or a picture is a distinct object you place, and
    // it is the block you are most likely to want somewhere else. The gutter stays on
    // every block regardless, so text still lines up down the page — it just has no
    // grip in it.
    //
    // This was briefly opened up to prose as well, on the reasoning that long-press
    // sorts itself out (a text field claims it for selection, so a paragraph could only
    // be lifted by its margin). The gesture worked; the cost was the grip, which then
    // had to appear on every paragraph — and a column of handles down a document is
    // exactly the noise the rule exists to prevent. The rule was right.
    //
    // Ink and image keep their own long-press for selecting (that is how the Delete
    // chip finds them), so for those two the gutter is specifically the drag handle
    // rather than "anywhere that isn't text".
    // A picture standing as a list item (ImageEmbed) is a picture to the hand, not a line of text:
    // it has no words to select, so a long-press is selection here exactly as on an image block.
    // This row's key in the list, for finding its own slot (see `rowKey`).
    val myKey = LocalRowKey.current ?: child.id
    val draggable = child.type == NodeType.TASK ||
        child.type == NodeType.INK ||
        child.type == NodeType.IMAGE ||
        ie.shoonya.yantra.data.format.ImageEmbed.idOf(child.title) != null
    val liftScale by animateFloatAsState(
        targetValue = if (lifted) 1.02f else 1f,
        animationSpec = YantraMotion.fastSpatial(),
        label = "blockLift",
    )
    Box(
        Modifier
            .zIndex(if (lifted) 1f else 0f)
            // The rows that step aside do so because the block genuinely left, and the
            // list animates its own placement. The carried row is exempt: its slot has
            // to snap so that the finger, which is not animated, stays on it.
            .then(
                if (lifted) Modifier
                else Modifier.animateItem(
                    fadeInSpec = if (appear) spring(stiffness = Spring.StiffnessMediumLow) else null,
                )
            )
            .graphicsLayer {
                if (lifted) {
                    // Where this row currently sits, so the carried block can be held
                    // under the finger rather than under wherever its slot has got to.
                    // Between two crossings the slot is still and the finger is not;
                    // the difference is exactly this.
                    //
                    // Read here, in the layer, and never while composing. The list's
                    // layout changes on every scrolled frame, and reading it in the
                    // row's body subscribed every visible row to it.
                    val slotTop = listState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.key == myKey }?.offset?.toFloat()
                    translationY =
                        if (slotTop == null) 0f
                        else drag.pointerY - drag.grabOffset - slotTop
                    scaleX = liftScale
                    scaleY = liftScale
                }
            }
            .then(
                if (lifted) {
                    // Lifted by its shadow, not outlined: the same carried look as the week
                    // (design-system C11).
                    Modifier.carried()
                } else Modifier
            )
            // Long-press anywhere in the block's own space to pick it up. It cannot
            // be the words: a text field claims long-press for its own selection, and
            // taking that away would cost you Cut/Copy/Select-all. So every block gets
            // a gutter down its left instead — empty space belonging to this box, wide
            // enough to hit, with a grip drawn in it once the block is selected.
            .then(
                if (!draggable) Modifier else Modifier.pointerInput(child.id) {
                    // Watched on the Initial pass — before the text field inside the row sees the
                    // touch — and decided a little sooner than the system's long press. The field
                    // claims a long press too, for selection, and children hear a touch first: it
                    // used to win the race, put up Select all / Auto-fill, and cancel the carry
                    // halfway (the row snapped home), or, with the caret already in it, keep the
                    // row from moving at all. Once the block is picked up every event is consumed
                    // here, so the field's own long press sees a consumed touch and stands down.
                    // A picture waits for the full long press: it is the block a finger most often
                    // rests on before scrolling, and picking it up then is the page lurching away.
                    val picture = child.type == NodeType.IMAGE ||
                        ie.shoonya.yantra.data.format.ImageEmbed.idOf(child.title) != null
                    val pickUpAfter = if (picture) viewConfiguration.longPressTimeoutMillis
                    else (viewConfiguration.longPressTimeoutMillis * 3 / 4).coerceAtLeast(250L)
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val held = withTimeoutOrNull(pickUpAfter) {
                            while (true) {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                val c = e.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                                if (!c.pressed) return@withTimeoutOrNull false
                                if ((c.position - down.position).getDistance() > slop) return@withTimeoutOrNull false
                                if (c.isConsumed) return@withTimeoutOrNull false
                            }
                            @Suppress("UNREACHABLE_CODE") false
                        } == null
                        if (!held) return@awaitEachGesture
                        val top = listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.key == myKey }?.offset ?: 0
                        actions.dragStart(child, top + down.position.y, down.position.y)
                        var ended = false
                        // Whether the finger has gone anywhere since the pick-up. Read from the
                        // drag's own travel rather than from this row's coordinates, which ride
                        // along with the lifted row and so barely change; sideways is the one axis
                        // the lift does not move, so that one is read straight.
                        var travelled = false
                        while (!ended) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            val c = e.changes.firstOrNull { it.id == down.id }
                            if (c == null) { actions.dragCancel(); return@awaitEachGesture }
                            e.changes.forEach { it.consume() }
                            if (!travelled) {
                                travelled = drag.moved || drag.travel > slop ||
                                    kotlin.math.abs(c.position.x - down.position.x) > slop
                            }
                            if (!c.pressed) {
                                ended = true
                                // Held and let go where it was picked up: that is a request to
                                // select, not a drag that went nowhere. Anything that moved past
                                // the slop is still a drag, exactly as before.
                                if (travelled) actions.dragEnd() else actions.heldInPlace(child)
                            }
                            else {
                                // The finger's own step, accumulated in viewport coordinates.
                                // Not compensated for scrolling, deliberately: a scroll moves the
                                // page under the finger, not the finger. The step and never the
                                // difference of positions: positions are in this row's coordinates
                                // and the row moves with the finger, so position minus last
                                // position measured only part of each step and the row crawled.
                                val dy = c.position.y - c.previousPosition.y
                                if (dy != 0f) actions.dragMove(dy)
                            }
                        }
                    }
                }
            ),
    ) {
    // The row's own box, for a selection across blocks to find this one under a finger (and to tint
    // the whole of it when it is a sketch or a picture). See PageTextSelection.
    val geometry = LocalBlockGeometry.current
    val rowCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    if (geometry != null) {
        DisposableEffect(child.id, geometry) {
            val get: () -> androidx.compose.ui.layout.LayoutCoordinates? = { rowCoords[0] }
            geometry.rows[child.id] = get
            onDispose { if (geometry.rows[child.id] === get) geometry.rows.remove(child.id) }
        }
        Spacer(Modifier.matchParentSize().onGloballyPositioned { rowCoords[0] = it })
    }
    // Visible on the block you are working on, and on every block once a drag starts —
    // mid-drag you want to see where the other handles are. Faded rather than
    // switched, so it never pops.
    val gripAlpha by animateFloatAsState(
        targetValue = when {
            !draggable -> 0f
            lifted -> 1f
            // The gutter holds the check while selecting; a grip beside it would be two marks.
            selecting -> 0f
            active -> 0.75f
            anyDrag -> 0.35f
            else -> 0f
        },
        animationSpec = YantraMotion.effects(),
        label = "gripAlpha",
    )
    if (gripAlpha > 0.01f) {
        YantraIcon(YantraMark.Drag,
            contentDescription = "Drag to move",
            tint = if (lifted) y.accent else y.textDim,
            size = YantraIcons.Medium,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 4.dp)
                .alpha(gripAlpha),
        )
    }
    // A list is a card of rows; a task's page is a document, so its blocks sit bare.
    // Prose is not a block you handle, so it is not laid out like one. The gutter
    // exists to hold a drag grip; text and headings have none — only tasks, ink and
    // images can be picked up — so reserving the strip for them just pushed every
    // paragraph a thumb's width off the margin and made a document look like a stack of
    // widgets. They keep the indent, which is theirs.
    // While selecting every block takes the full gutter, prose included, so the checks stand in one
    // column down the page. Prose steps right by the difference and back when selection ends,
    // animated so the page does not jump.
    val lead by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (draggable || selecting) BLOCK_GUTTER else PROSE_MARGIN,
        animationSpec = YantraMotion.spatial(),
        label = "blockLead",
    )
    Wrapper(
        grouped = !isDocument,
        inset = lead + NEST_STEP * child.indent,
        // Completion supersedes it and the repository clears the flag, so a finished
        // task never arrives here still lit.
        started = child.inProgress,
        join = washJoin,
    ) {
    BlockRow(
        child = child,
        active = active,
        onActivate = { actions.activate(child) },
        onFocusChange = { focused -> actions.focusChanged(child, focused) },
        claimCaret = claimCaret,
        onCaretClaimed = { actions.caretClaimed(child) },
        onSplit = { before, after -> actions.split(child, before, after) },
        onMergeBack = { actions.mergeBack(child) },
        chips = chips.list,
        childCount = childCount,
        ordinal = ordinal,
        pomoCount = pomoCount,
        // Absent on a page: every row here is already somewhere you can see.
        origin = null,
        inkStrokes = inkStrokes,
        event = event,
        autoFocus = autoFocus,
        onAutoFocusConsumed = { actions.autoFocusConsumed(child) },
        vm = vm,
        onBecome = { type, text -> actions.become(child, type, text) },
        // Complement of `grouped` above: a task's page is a document you type in, a
        // list is a set of rows you open.
        editable = isDocument,
        onDraft = { v -> actions.draft(child, v) },
        replaceWith = replaceWith,
        onReplaced = { actions.replaced() },
        onOpen = { actions.open(child) },
        hasInside = hasInside,
    )
    }
    // Selecting: the whole row is one target that ticks it, laid over everything inside — the
    // words, the glyph, the chevron — so a tap cannot open the task, tick it done or put a caret in
    // it. The long-press above is on the Initial pass and still sees the finger first, so a block
    // can still be carried mid-selection. A toggle with the checkbox role, so it is read out as
    // ticked or not.
    androidx.compose.animation.AnimatedVisibility(
        visible = selecting,
        enter = fadeIn(YantraMotion.effects()),
        exit = fadeOut(YantraMotion.effects()),
        modifier = Modifier.matchParentSize(),
    ) {
        val wash by androidx.compose.animation.animateColorAsState(
            // The chosen wash every chosen thing wears (design-system C23); 6% was barely visible.
            if (picked) y.accentFill else Color.Transparent,
            animationSpec = YantraMotion.effects(),
            label = "pickedWash",
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(wash, RoundedCornerShape(YantraRadius.control))
                .toggleable(
                    value = picked,
                    role = Role.Checkbox,
                    onValueChange = { actions.toggleSelected(child) },
                )
                .semantics { contentDescription = selectionLabel(child) },
        ) {
            SelectionCheck(
                picked = picked,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 5.dp),
            )
        }
    }
    }
}

/** What a row is called when read out while selecting. */
private fun selectionLabel(child: NodeEntity): String = when (child.type) {
    NodeType.INK -> "Sketch"
    NodeType.IMAGE -> "Picture"
    else -> if (ie.shoonya.yantra.data.format.ImageEmbed.idOf(child.title) != null) "Picture" else child.title?.takeIf { it.isNotBlank() }?.let { inlinePlain(it) { null } } ?: "Empty line"
}

/**
 * The round tick a row wears while selecting. Ticked, the accent's solid disc with the check in
 * it — selecting is something you are doing, so it is your colour; unticked, a quiet ring in the
 * frame's ink, the same weight as an open task's frame so it reads as "not yet" and not as absent.
 */
@Composable
private fun SelectionCheck(picked: Boolean, modifier: Modifier = Modifier) {
    val y = Yantra.colors
    val fill by androidx.compose.animation.animateColorAsState(
        if (picked) y.accent else Color.Transparent,
        animationSpec = YantraMotion.effects(),
        label = "checkFill",
    )
    // Unticked is the raised surface's disc rather than a drawn ring: the system has no rings
    // except the chosen one (design-system C23).
    val ground = if (picked) fill else y.tileWarm
    Box(
        modifier
            .size(20.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(ground),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visible = picked,
            enter = fadeIn(YantraMotion.effects()) + androidx.compose.animation.scaleIn(
                YantraMotion.fastSpatial(), initialScale = 0.6f,
            ),
            exit = fadeOut(YantraMotion.effects()),
        ) {
            YantraIcon(YantraMark.Check, size = YantraIcons.Small, tint = y.onAccent)
        }
    }
}

@Composable
private fun BlockRow(
    child: NodeEntity,
    active: Boolean,
    onActivate: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    claimCaret: Boolean,
    onCaretClaimed: () -> Unit,
    onSplit: (before: String, after: String) -> Unit,
    onMergeBack: () -> Unit,
    chips: List<ChipData>,
    childCount: Int,
    ordinal: Int,
    pomoCount: Int,
    origin: Origin?,
    inkStrokes: List<androidx.ink.strokes.Stroke>,
    /** The times behind this line, when it is an event. Null for everything else. */
    event: ie.shoonya.yantra.data.db.EventWithTitle?,
    autoFocus: Boolean,
    onAutoFocusConsumed: () -> Unit,
    vm: NodePageViewModel,
    onBecome: (type: String, text: String) -> Unit,
    onOpen: () -> Unit,
    editable: Boolean = true,
    onDraft: (TextFieldValue) -> Unit = {},
    replaceWith: TextFieldValue? = null,
    onReplaced: () -> Unit = {},
    hasInside: Boolean = true,
) {
    when (child.type) {
        // Task, note and heading all go through the SAME composable so that converting between
        // them cannot dispose the text field the caret is sitting in.
        NodeType.INK -> InkBlockRow(child, active, onActivate, inkStrokes, vm, onOpen)
        // An event is not a line of text with a marker in front of it — it is a span, and the span
        // is the part worth reading. See CALENDAR_PLAN.md §18.
        // An event with no row of its own says so, rather than falling through to an editable
        // blank line. See [BrokenEventRow].
        NodeType.EVENT -> event?.let { EventBlockRow(it, onOpen) }
            ?: BrokenEventRow(child.title, onOpen)
        NodeType.IMAGE -> ImageBlockRow(child, active, onActivate, vm)
        // A picture standing as a list item: the marker, then the picture where the words would be.
        else -> if ((child.type == NodeType.BULLET || child.type == NodeType.NUMBERED) &&
            ie.shoonya.yantra.data.format.ImageEmbed.idOf(child.title) != null
        ) ListImageRow(child, ordinal, onActivate, vm) else TextualBlockRow(
            child, active, onActivate, onFocusChange, claimCaret, onCaretClaimed, onSplit,
            onMergeBack, chips, childCount, ordinal, pomoCount, origin, autoFocus, onAutoFocusConsumed,
            onRename = { vm.rename(child.id, it) },
            onToggleDone = { vm.setDone(child.id, it) },
            onToggleInProgress = { vm.setInProgress(child.id, it) },
            onBecome = onBecome,
            onOpen = onOpen,
            editable = editable,
            onDraft = onDraft,
            replaceWith = replaceWith,
            onReplaced = onReplaced,
            hasInside = hasInside,
            written = child.id in vm.written.collectAsStateWithLifecycle().value,
            onLeave = { vm.leaveLine(child.id, it) },
        )
    }
}

/**
 * A block being carried. Only one at a time, so the screen holds one of these and every row asks
 * whether it is the one that is lifted.
 */
/**
 * Width of the grab strip on the left of every block. Sized for a thumb rather than for the glyph
 * inside it — the icon is only the label; the whole strip, full row height, is the target.
 */
private val BLOCK_GUTTER = 30.dp

/** How far before a row's glyph its wash begins — enough that the glyph is not against its edge. */
private val WASH_LEAD = 10.dp

/**
 * Where prose starts.
 *
 * Counted so that a paragraph's own left edge lands on the page title's: the list contributes 2dp
 * of content padding and the block another 2dp of its own, and the header band is inset
 * PAGE_MARGIN (22dp), so 2 + 18 + 2 lands on it. Anything short of that is what made the first
 * line of a paragraph look indented against the title above it — a margin nobody chose, arrived at
 * by adding three paddings that were each decided separately.
 *
 * Not zero: the drag gutter was doubling as the page margin (the list's own start padding is 2.dp
 * precisely because the gutter supplied the rest), so taking it away put paragraphs flush against
 * the screen edge. This is a margin in its own right, and it sits a little inside the gutter so a
 * task's glyph hangs into it — the way a checklist sits in a document, one left edge for the
 * writing with the marks in the margin beside it.
 */
private val PROSE_MARGIN = 18.dp

/**
 * Puts a block either into the shared list card or bare on the page, without either branch having
 * to know how the other is laid out.
 */
@Composable
private fun Wrapper(
    grouped: Boolean,
    inset: Dp,
    /**
     * Whether this is a task you have said you are on. The card carries the wash on a list, the
     * bare block carries it on a task's page — the same claim, drawn on whatever surface the row
     * happens to have.
     */
    started: Boolean,
    join: WashJoin = WashJoin.NONE,
    content: @Composable () -> Unit,
) {
    val y = Yantra.colors
    if (grouped) {
        // The wash starts WASH_LEAD before the glyph rather than at the row's own edge. The row
        // reaches almost to the screen's edge on the left (the drag gutter lives there) and stops at
        // the page margin on the right, so a wash on the whole row sat lopsided: flush left, inset
        // right. Starting it inside the gutter puts the same margin on both sides; the gutter is
        // still the whole strip, for the thumb.
        Box(
            Modifier
                .padding(start = (inset - WASH_LEAD).coerceAtLeast(0.dp))
                .startedWash(started, join)
                .padding(start = WASH_LEAD.coerceAtMost(inset), end = 4.dp)
        ) { content() }
    } else {
        Box(
            Modifier
                .padding(start = inset)
                // After the inset, so the wash lines up with the block and not with the gutter.
                .startedWash(started)
        ) { content() }
    }
}

/** How far each level of nesting steps in. */
private val NEST_STEP = 20.dp


/**
 * A block being carried.
 *
 * Everything here is in **viewport** coordinates — where the finger is on the screen — which is the
 * one frame that does not move. Item-local coordinates shift under a reorder and content
 * coordinates shift under a scroll; a drag that auto-scrolls does both at once, and a position
 * expressed in either drifts away from the finger the moment it does.
 */
@Stable
private class BlockDrag {
    var id by mutableStateOf<String?>(null)
        private set

    /** Where the finger is on screen. */
    var pointerY by mutableFloatStateOf(0f)
        private set

    /**
     * How far down the block the finger landed, so the block does not jump under it on pick-up and
     * stays gripped at the same point for the whole drag.
     */
    var grabOffset by mutableFloatStateOf(0f)
        private set

    /** Whether the block actually changed place. A lift and a put-back-down is not a reorder. */
    var moved by mutableStateOf(false)
        private set

    /** Where the finger went down, so "has this drag started travelling yet" has an answer. */
    var originY by mutableFloatStateOf(0f)
        private set

    val travel: Float get() = kotlin.math.abs(pointerY - originY)

    fun start(blockId: String, fingerY: Float, within: Float) {
        id = blockId
        pointerY = fingerY
        originY = fingerY
        grabOffset = within
        moved = false
    }

    fun moveTo(fingerY: Float) { pointerY = fingerY }
    fun markMoved() { moved = true }
    fun stop() { id = null; pointerY = 0f; grabOffset = 0f; moved = false }
}

/**
 * Enter and Backspace, the two keys a block editor is actually built on.
 *
 * A soft keyboard does not deliver Enter as a key event to a multi-line field — it inserts a
 * newline into the text — so Enter is detected by watching the value for one and splitting there.
 * Backspace is a key event, but has to be caught in the *preview* pass: the text field consumes
 * DEL itself, so a plain onKeyEvent downstream of it never runs at all. It is claimed only when
 * the block is already empty — at any other caret position it must keep meaning "delete a
 * character", which is what returning false preserves.
 */
private class BlockEditing(
    val text: String,
    val type: String,
    val onTextChange: (String) -> Unit,
    val onSplit: (before: String, after: String) -> Unit,
    val onMergeBack: () -> Unit,
    val onBecome: (type: String, rest: String) -> Unit,
) {
    fun onValueChange(new: String) {
        // Markdown first: "- " at the start of a line means the line *is* a bullet, so swallow the
        // marker and change the block rather than leaving the characters in the text. Only fires
        // when text was added, so deleting back through a marker cannot re-trigger it.
        if (new.length > text.length) {
            BlockMarkdown.match(new, type)?.let { (become, rest) ->
                onBecome(become, rest)
                return
            }
            BlockMarkdown.startsEmptyAgain(text, new, type)?.let { rest ->
                onTextChange(rest)
                return
            }
        }
        // Only a newline the user just *added* is an Enter. Blocks written before Enter meant
        // anything can already hold newlines, and splitting on "contains a newline" would tear
        // one of those in half the moment you typed a single character into it.
        val at = BlockMarkdown.enterAt(text, new)
        if (at == null) {
            onTextChange(new)
            return
        }
        val before = new.substring(0, at)
        val after = new.substring(at + 1)
        if (before.isBlank() && after.isBlank()) {
            // Enter on an empty list item leaves the list — the standard way out, and the reason
            // you never have to reach for the toolbar to stop making bullets. On anything else it
            // does nothing, since it would only produce a second empty block.
            if (type == NodeType.BULLET || type == NodeType.NUMBERED) onBecome(NodeType.PARAGRAPH, "")
            return
        }
        // Truncate *this* field too, not just the stored row. The row's text state is keyed on the
        // block id, so it never re-reads from the database — leaving it alone meant the field went
        // on showing the whole string while the new block also held the tail, so pressing Enter at
        // the start of a block appeared to duplicate its text into both.
        onTextChange(before)
        onSplit(before, after)
    }


    fun onKey(event: KeyEvent): Boolean {
        val isBackspace = event.type == KeyEventType.KeyDown && event.key == Key.Backspace
        if (isBackspace && text.isEmpty()) {
            onMergeBack()
            return true
        }
        return false
    }
}

/**
 * The wash that marks the active block. Faint on purpose — it only has to say "this is the one
 * the handle belongs to", and a block is content, not a selected list item.
 */
@Composable
private fun Modifier.activeBlock(active: Boolean): Modifier {
    val y = Yantra.colors
    return if (active) {
        this.background(y.accent.copy(alpha = 0.05f), RoundedCornerShape(YantraRadius.control))
    } else this
}

/**
 * The one task/note/heading/list row in the app. A list, a smart list and a task's own page all
 * draw their rows through here, so a task looks and behaves the same wherever it is shown — the
 * only thing that varies is which tasks a screen puts in front of it.
 *
 * Takes actions rather than a ViewModel for exactly that reason: it was welded to
 * NodePageViewModel, which is why the smart list had to grow a second, read-only copy of this row
 * that then drifted (tap-to-edit on one screen, tap-to-open on the other).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TextualBlockRow(
    child: NodeEntity,
    active: Boolean,
    onActivate: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    claimCaret: Boolean,
    onCaretClaimed: () -> Unit,
    onSplit: (before: String, after: String) -> Unit,
    onMergeBack: () -> Unit,
    chips: List<ChipData>,
    childCount: Int,
    ordinal: Int,
    pomoCount: Int,
    /** Where this task lives — shown only where the screen does not already say. */
    origin: Origin? = null,
    autoFocus: Boolean,
    onAutoFocusConsumed: () -> Unit,
    onRename: (String) -> Unit,
    onToggleDone: (Boolean) -> Unit,
    onToggleInProgress: (Boolean) -> Unit,
    onBecome: (type: String, text: String) -> Unit,
    onOpen: () -> Unit,
    /**
     * Whether the words themselves are editable. On a task's own page they are: the page IS the
     * text, so tapping a line puts the caret in it. On a list they are not — a list is a set of
     * destinations, so the whole row is one target and tapping it opens the task, which is where
     * its text lives. Same row either way; only what a tap means changes.
     */
    editable: Boolean = true,
    /**
     * The field's text and caret, reported upward so the screen can offer link completions.
     *
     * The caret is the part the screen cannot get any other way — `onRename` carries the text and
     * nothing else — and a `[[` completion is meaningless without knowing whether you are still
     * inside the brackets. Deliberately not called on blur: tapping a completion chip takes focus,
     * and a row that reported "no draft" on the way out would close the strip under the finger
     * that was reaching for it.
     */
    onDraft: (TextFieldValue) -> Unit = {},
    /** A value the screen wants this field to take — the link just picked from that strip. */
    replaceWith: TextFieldValue? = null,
    onReplaced: () -> Unit = {},
    /**
     * Whether the task has anything inside it — subtasks, notes, any block. On a list the chevron
     * is drawn only then: the whole row already opens the task, so an arrow on an empty one is a
     * second way to the same blank page. Who added a task is not a row's business any more; the
     * task's own page says it.
     */
    hasInside: Boolean = true,
    /** A task line written in this sitting, read like capture when the caret leaves it. */
    written: Boolean = false,
    onLeave: (String) -> Unit = {},
) {
    val y = Yantra.colors
    val isTask = child.type == NodeType.TASK
    val isHeading = child.type == NodeType.HEADING
    val isBullet = child.type == NodeType.BULLET
    val isNumbered = child.type == NodeType.NUMBERED

    // TextFieldValue, not String: a String-backed field gives no way to say where the caret should
    // land, and merging back into the previous block dropped it at position 0 — you pressed
    // Backspace to join two lines and ended up typing in front of the line you had joined.
    var field by remember(child.id) { mutableStateOf(TextFieldValue(child.title.orEmpty())) }
    val text = field.text
    var hasFocus by remember(child.id) { mutableStateOf(false) }
    // A field nobody is typing in shows what is stored. An unnamed line's id is its line number,
    // so after lines move this row can be handed a different block under the same id, and the
    // field — keyed on the id — went on showing the old block's words in the new block's style.
    // Corrected after a beat rather than at once: a write still on its way from the last keystroke
    // lands within it, and the effect restarts when it does.
    LaunchedEffect(child.title, hasFocus) {
        val stored = child.title.orEmpty()
        if (hasFocus || stored == field.text) return@LaunchedEffect
        kotlinx.coroutines.delay(700)
        if (!hasFocus && stored != field.text) field = TextFieldValue(stored, TextRange(stored.length))
    }
    // Where the title's glyphs actually landed, so the ink strike can be drawn across the words.
    var titleLayout by remember(child.id) { mutableStateOf<TextLayoutResult?>(null) }
    val focusRequester = remember { FocusRequester() }
    // Pressing Enter at the bottom of the page put the new line underneath the keyboard and left it
    // there: the field brings *itself* into view when it takes focus, which says nothing about
    // where the caret went afterwards. So the caret's own rectangle is asked for, on every change
    // of selection or text, with a line of air under it so it never sits flush against the IME.
    val caretView = remember { BringIntoViewRequester() }

    // How this row reads emphasis and links. `brokenLink` is muted rather than red on purpose: a
    // link whose target is in a repository this device has not added is a normal state, not a
    // mistake, and colouring it as an error would make half a shared workspace look broken.
    val inlineStyle = remember(y.textDim, y.accent, y.textMuted) {
        InlineStyle(marker = y.textDim, link = y.accent, brokenLink = y.textMuted, token = y.textMuted)
    }
    val resolveLink = LocalLinkResolver.current
    val onOpenLink = LocalLinkOpener.current
    // Where the caret is, for the field's transformation: the markers of the run it touches show,
    // every other marker is hidden (see InlineText). Null off focus, so a row you are not in reads
    // like the finished page. Prose only — a task title renders no markdown, so its caret is moot.
    val caretShown = if (hasFocus && !isTask) field.selection else null
    // The same transformation the field draws with, so taps and the caret rect are measured in the
    // string actually laid out — markers hidden and links collapsed — not the stored one.
    val shownAs = remember(inlineStyle, isTask, resolveLink, caretShown) {
        InlineTransformation(style = inlineStyle, emphasis = !isTask, resolve = resolveLink, caret = caretShown)
    }
    // Where the links ended up in the text as drawn, for the tap that follows one.
    val linkSpans = remember(text, shownAs) { shownAs.shownLinks(text) }

    // Every task is reachable, whether or not anything is under it yet — the chevron is always
    // there. And the text is always editable in place. Those are two different targets on one row
    // rather than one target with two meanings, which is what makes both feel direct: the words
    // are the words, the arrow is the way in.

    LaunchedEffect(autoFocus, editable) {
        if (autoFocus && editable) {
            runCatching { focusRequester.requestFocus() }
            onAutoFocusConsumed()
        }
    }
    LaunchedEffect(claimCaret, editable) {
        if (!claimCaret || !editable) return@LaunchedEffect
        // Before focusing, put the caret where the writing stopped. A block claims the caret when
        // the block after it was merged into it, so the end of this text is exactly where the
        // deleted line used to begin — carrying on typing should carry on from there.
        field = field.copy(selection = TextRange(field.text.length))
        withFrameNanos { }
        // Always ask at least once: if a blur has not propagated yet then hasFocus is still true,
        // a guarded loop exits immediately, and focus never gets requested at all.
        runCatching { focusRequester.requestFocus() }
        var tries = 0
        while (!hasFocus && tries < 4) {
            kotlinx.coroutines.delay(40)
            runCatching { focusRequester.requestFocus() }
            tries++
        }
        onCaretClaimed()
    }

    // Where this field is and how its text is laid out, for a selection that runs across blocks
    // (see PageTextSelection). Only on a page, and only while the words are editable — the one
    // place such a selection exists.
    val geometry = LocalBlockGeometry.current
    val fieldCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val latestShownAs by rememberUpdatedState(shownAs)
    val latestText by rememberUpdatedState(text)
    if (geometry != null && editable) {
        DisposableEffect(child.id, geometry) {
            val geo = BlockGeometry.TextGeo(
                coords = { fieldCoords[0] },
                layout = { titleLayout },
                mapping = { latestShownAs.filter(AnnotatedString(latestText)).offsetMapping },
                length = { latestText.length },
            )
            geometry.text[child.id] = geo
            onDispose { if (geometry.text[child.id] === geo) geometry.text.remove(child.id) }
        }
    }
    // After a selection's Delete or mark has rewritten this block from outside, read the stored
    // text again — see LocalPageRewrite. For a few seconds, because the write reaches the row a
    // moment after it is made, and never while the caret is here: a field being typed in is the
    // newest copy of its own text.
    val rewrite = LocalPageRewrite.current
    val storedTitle by rememberUpdatedState(child.title.orEmpty())
    LaunchedEffect(rewrite) {
        if (rewrite == 0) return@LaunchedEffect
        kotlinx.coroutines.withTimeoutOrNull(3_000) {
            snapshotFlow { storedTitle }.collect { t ->
                if (!hasFocus && t != field.text) field = TextFieldValue(t, TextRange(t.length))
            }
        }
    }

    val caretDensity = LocalDensity.current
    LaunchedEffect(field.selection, field.text, hasFocus) {
        if (!hasFocus) return@LaunchedEffect
        // After layout, or the rect belongs to the text as it was before this keystroke.
        withFrameNanos { }
        val layout = titleLayout ?: return@LaunchedEffect
        val at = shownAs.filter(AnnotatedString(field.text)).offsetMapping
            .originalToTransformed(field.selection.end)
            .coerceIn(0, layout.layoutInput.text.length)
        val cursor = runCatching { layout.getCursorRect(at) }.getOrNull() ?: return@LaunchedEffect
        val air = with(caretDensity) { 28.dp.toPx() }
        runCatching {
            caretView.bringIntoView(
                Rect(cursor.left, cursor.top - air, cursor.right, cursor.bottom + air)
            )
        }
    }

    // The screen rewriting this field, which is the one direction the row cannot manage itself:
    // `field` is keyed on the block id and never re-reads the row, so a link written into the text
    // through `rename` alone would be invisible until the page was left and come back to.
    LaunchedEffect(replaceWith) {
        val next = replaceWith ?: return@LaunchedEffect
        field = next
        onRename(next.text)
        // The screen's idea of what is being typed is now a link that has been finished, and it
        // has to hear that from the field or the completion strip goes on offering names for a
        // token nobody is writing any more.
        onDraft(next)
        onReplaced()
    }

    /**
     * Backspace immediately after a link takes the whole link.
     *
     * A collapsed link is one thing on screen and sixty characters in the file, so the default
     * behaviour is five or six presses that visibly change nothing followed by a half-eaten
     * `[[Call Bob|^9f1e` left in the text. Deleting it whole is both what it looks like should
     * happen and the only way to remove one at all.
     *
     * Only when the caret sits exactly at the closing brackets, and only when nothing is selected —
     * anywhere else Backspace still means what it always meant.
     */
    fun eatLink(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown || event.key != Key.Backspace) return false
        val caret = field.selection
        if (!caret.collapsed) return false
        val link = Links.links(field.text).firstOrNull { caret.start == it.range.last + 1 }
            ?: return false
        val next = field.text.removeRange(link.range.first, link.range.last + 1)
        field = TextFieldValue(next, TextRange(link.range.first))
        onRename(next)
        return true
    }

    val editing = BlockEditing(
        text = text,
        type = child.type,
        // Ordinary typing has already updated `field` with Compose's own caret, so leave it be.
        // Only when the editor rewrote the text itself — a split truncating this block, a markdown
        // marker being swallowed — is the field replaced, and then the caret goes to the end.
        onTextChange = { new ->
            if (new != field.text) field = TextFieldValue(new, TextRange(new.length))
            onRename(new)
        },
        onSplit = onSplit,
        onMergeBack = onMergeBack,
        onBecome = { become, rest ->
            field = TextFieldValue(rest, TextRange(rest.length))
            // Text and type together, in that order, as one write. Sending them separately meant
            // the conversion read the line's text back off the page and could see the marker still
            // on it — so whether "## " became a heading or stayed as two hashes depended on which
            // write happened to land first.
            onBecome(become, rest)
        },
    )

    /**
     * Whether a clock is actually running on this task, on this device.
     *
     * Not `child.inProgress`, and not merely "the task you are on". Being on something is a claim
     * that syncs; a session is a live stopwatch that does not. A task marked on the laptop arrives
     * here wearing the ring with no elapsed time to show, and a task you swiped a moment ago has not
     * been given any time yet — in both cases the trailing slot has nothing to put in place of the
     * schedule chip, so the chip stays.
     */
    val timing = isTask && child.id == timingTaskId()
    // What this row says under its title: one quiet line of words (`rowMetaParts`), asked of the
    // view it is read in — the list is said only where the rule leaves it free, a date the view
    // already implies is not repeated, and while a clock runs on the task the date steps aside.
    val rowContext = ie.shoonya.yantra.ui.components.LocalRowContext.current
    val meta = remember(rowContext, chips, origin, child.workspaceId, child.done, timing) {
        ie.shoonya.yantra.ui.format.rowMetaParts(
            ie.shoonya.yantra.ui.components.metaTaskOf(
                chips, child.workspaceId, child.done,
                // The workspace's dot (WhereMark: null with one workspace open), the list's colour.
                list = origin?.list, listColour = origin?.listHue, workspaceColour = origin?.workspaceHue,
            ),
            rowContext.metaContext(chips, child.workspaceId, timing),
        )
    }

    val titleColor = if (isTask && child.done) y.textDim else y.textPrimary
    // No strikethrough. A finished task is struck through with the ink strike below — a pen mark in
    // coral, seeded by the task id so a given task's strike is always the same wobble. The font's
    // ruler-straight line said "field disabled"; the strike says someone crossed it off.
    val style: TextStyle = when {
        // A heading, not bold body text. It was 15.5 sp against a 14.5 sp paragraph — one point and
        // a weight apart, which reads as emphasis, not as a heading. The page title's face, at the
        // size the app uses for screen titles, so it heads the text under it.
        isHeading -> YantraTextStyles.title.copy(color = y.textPrimary)
        isTask -> MaterialTheme.typography.bodyLarge.copy(color = titleColor)
        // Primary, not secondary. Prose on a task's page IS the page — it is the thing you came
        // here to read — and it was being drawn in the colour reserved for supporting text, thin
        // grey on a near-black surface. A note is not a caption.
        else -> MaterialTheme.typography.bodyMedium.copy(color = y.textPrimary)
    }
    // Drawn over the title, driven by done-ness. The full choreography's strike timing lives in the
    // glyph; here it is the same one-shot, so a row struck by a tap and a row that arrives already
    // done agree on the mark.
    val strike by animateFloatAsState(
        targetValue = if (isTask && child.done) 1f else 0f,
        animationSpec = tween(if (child.done) INK_STRIKE_MS else 160),
        label = "inkStrike",
    )
    val placeholder = when {
        isTask -> "New task"
        isHeading -> "Heading"
        isBullet || isNumbered -> "List item"
        else -> "Write something…"
    }
    // Roomier than it was: a row you have to press-and-hold needs to be comfortably bigger than
    // a fingertip, and the extra air also makes the gap that opens during a drag legible.
    val vPad = when {
        isTask -> 10.dp
        isHeading -> 14.dp
        isBullet || isNumbered -> 6.dp
        else -> 9.dp
    }

    // Swipe right on a task to say "I am on this". This replaced a long-press on the glyph: the
    // glyph is a small target and press-and-hold is a gesture you have to be told about, whereas a
    // row that follows your finger and shows the mark it is about to leave explains itself.
    //
    // It toggles: swipe to start a task, swipe again to put it back down. Set-only was tried and
    // is worse — a task marked by accident could then only be cleared by completing it and
    // un-completing it, which is two taps that both write the wrong thing on the way past.
    // Finishing the task also clears the flag, in the same UPDATE (see NodeDao.setDone).
    //
    // The row stays where it is. What moves is the engagement circle inside the glyph, traced by
    // your finger (swipeProgress below) — the gesture is filling in the mark, not shoving the row
    // aside, and the feedback belongs where the meaning is.
    //
    // detectHorizontalDragGestures only claims the pointer after horizontal slop, so vertical
    // scrolling and the row's own tap both still work.
    val swipe = ie.shoonya.yantra.ui.components.rememberSwipeToStart(child.id, child.inProgress, onToggleInProgress)

    Column(
        Modifier
            .then(
                // The one swipe-to-start (components/SwipeToStart.kt): rightward, 72dp, the ring
                // traced in the glyph and handed over on commit.
                Modifier.swipeToStart(swipe, enabled = isTask)
            )
            // Only on a task. The wash says "this is the block the handle belongs to", and prose
            // has no handle — on a paragraph it just made the line you were writing look selected.
            .activeBlock(active && isTask)
            .then(if (editable) Modifier else Modifier.clickable(onClick = onOpen))
            .padding(vertical = vPad, horizontal = 2.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (isTask) {
                // Priority draws the enclosure and nothing else; a done task loses it.
                ie.shoonya.yantra.ui.components.TaskGlyph(
                    taskId = child.id,
                    done = child.done,
                    inProgress = child.inProgress,
                    onDone = onToggleDone,
                    swipeProgress = swipe.progress,
                    priority = chips.firstOrNull { it.isPriority }?.label,
                    modifier = Modifier.padding(top = 1.dp),
                )
                Spacer(Modifier.width(11.dp))
            } else if (isBullet || isNumbered) {
                // Right-aligned in a fixed column so "9." and "10." keep their text on the same
                // left edge instead of the list stepping sideways as it grows.
                Text(
                    if (isBullet) "•" else "$ordinal.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = y.textMuted),
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(22.dp).padding(top = 1.dp),
                )
                Spacer(Modifier.width(10.dp))
            }
            // ONE text field for task, note and heading alike, at one call site. Task and text
            // used to be separate composables, so changing a block's type disposed the field
            // the caret was in — the keyboard dropped every single time and had to be won back
            // by a retry loop. Sharing the call site means the field survives the change
            // outright: only its style and placeholder differ.
            // The title, with the ink strike over it. Boxed together so the strike can be measured
            // against the words rather than the row: a mark that ran the full width would float off
            // the end of every short title.
            // Opening the row's tail — a running clock, then the way in — as one slot, so a read-only
            // task row (TaskRowBody) and an editable line put it in the same place.
            val tail: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                // While a clock runs on this task its elapsed count rides the title line; the date it
                // displaced is consumed by the plan, so it does not reappear in the chips below.
                if (isTask && timing) {
                    Spacer(Modifier.width(6.dp))
                    ElapsedSlot(child.id, Modifier.padding(top = 2.dp))
                }
                // The way in. On a page you type into, always — tapping the words there puts a caret in
                // them, so the arrow is the only way into the task. On a list, only when there is
                // something inside: the whole row opens the task already. It carries the open-subtask
                // count when there is one.
                if (isTask && (editable || hasInside)) {
                    // Centred on the title's first line as the text actually laid it out — the middle of
                    // that line, plus the 1dp the title sits down by. The row lays its parts out from the
                    // top, and an estimate from the style's line height put the arrow above the words.
                    val oneDp = with(LocalDensity.current) { 1.dp.toPx() }
                    val lineCentre = titleLayout?.takeIf { it.lineCount > 0 }?.let {
                        (it.getLineTop(0) + it.getLineBottom(0)) / 2f + oneDp
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .layout { measurable, constraints ->
                                val p = measurable.measure(constraints)
                                val y = lineCentre?.let { (it - p.height / 2f).roundToInt().coerceAtLeast(0) } ?: 0
                                layout(p.width, p.height + y) { p.place(0, y) }
                            }
                            .focusProperties { canFocus = false }
                            .clickable(onClick = onOpen),
                    ) {
                        if (childCount > 0) {
                            Text("$childCount", fontSize = YantraType.section, fontWeight = FontWeight.W600, color = y.textMuted)
                        }
                        // Quiet unless there is something inside: a column of full-size arrows down the
                        // right edge of every list was the loudest thing on the page.
                        YantraIcon(
                            YantraMark.Forward,
                            size = 16.dp,
                            tint = if (childCount > 0) y.textMuted else y.textDim.copy(alpha = 0.55f),
                            contentDescription = "Open as page",
                        )
                    }
                }
            }
            if (isTask && !editable) {
                // A read-only task: the shared task row body — title of up to two lines, its strike,
                // the tail on the title line, and one line of chips (ui/components/TaskRow.kt).
                // Read straight from the entity, not from the field's cached text: that cache is
                // keyed on the block id alone, so a title renamed on its own page would come back
                // here stale. Markers go and links collapse — nothing types here.
                val shown = child.title.orEmpty()
                ie.shoonya.yantra.ui.components.TaskRowBody(
                    taskId = child.id,
                    title = if (shown.isBlank()) AnnotatedString(placeholder) else inlineAnnotated(
                        text = shown,
                        style = inlineStyle,
                        resolve = resolveLink,
                        emphasis = false,
                        onOpen = onOpenLink,
                    ),
                    style = if (shown.isBlank()) style.copy(color = y.textDim) else style,
                    done = child.done,
                    meta = meta,
                    placeholder = shown.isBlank(),
                    titleModifier = Modifier.padding(top = 1.dp),
                    onTitleLayout = { titleLayout = it },
                    trailing = tail,
                    modifier = Modifier.weight(1f),
                )
            } else {
            Box(Modifier.weight(1f)) {
            // Highlight and underline, drawn from the laid-out text in both branches below. Prose
            // only, like emphasis: a task title is a name (see InlineText), so it never carries
            // the annotations this reads, and is spared the work of looking.
            val marks = if (isTask) Modifier else Modifier.inlineMarks(
                layout = { titleLayout },
                highlight = highlighterInk(y),
                underline = y.accent,
            )
            if (!editable) {
                // Read-only prose or a heading on a list: markers hidden, links collapsed.
                val shown = child.title.orEmpty()
                val textMod = Modifier.fillMaxWidth().padding(top = 1.dp).then(marks)
                if (shown.isBlank()) {
                    Text(placeholder, style = style, color = y.textDim, modifier = textMod)
                } else {
                    Text(
                        inlineAnnotated(
                            text = shown,
                            style = inlineStyle,
                            resolve = resolveLink,
                            emphasis = !isTask,
                            onOpen = onOpenLink,
                        ),
                        style = style,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { titleLayout = it },
                        modifier = textMod,
                    )
                }
            } else BasicTextField(
                value = field,
                onValueChange = { v ->
                    field = v
                    editing.onValueChange(v.text)
                    onDraft(v)
                },
                // Out of the way while a block is being carried: a text field keeps its own
                // long-press timer running from the moment the finger lands, and if it fires
                // under a held finger it puts up Select all / Auto-fill, takes focus and raises
                // the keyboard in the middle of the move. Disabled, its gestures are gone and the
                // pending press with them. See LocalBlockCarried.
                // Selecting too: a tap there ticks the row, and nothing on the page is typed into.
                // See LocalPageSelecting.
                enabled = !LocalBlockCarried.current && !LocalPageSelecting.current,
                textStyle = style,
                cursorBrush = SolidColor(y.accent),
                // Prose only. **bold**, *italic*, `code`, ==highlight== and <u>underline</u> render
                // as you type, their markers hidden except on the run the caret touches, where
                // they show dimmed — see InlineText for why the caret can stay honest.
                //
                // A task title is deliberately not prose. It is a name, and it is shown in places
                // that cannot style anything at all: a widget, a notification, the archive, the
                // focus screen. Emphasis there could only ever be dropped or shown raw, so the
                // honest answer is that a title means exactly the characters it contains. That
                // also leaves the punctuation free for capture to spend — `~` names a list.
                //
                // Links are the exception a title does make, because a link has a defined
                // plain-text reading and emphasis does not: a widget can show "Call Bob", it
                // cannot show bold. They collapse to that reading the moment the caret leaves,
                // and show their real characters while it is here — see InlineText.
                visualTransformation = remember(inlineStyle, isTask, resolveLink, written, caretShown) {
                    InlineTransformation(
                        style = inlineStyle,
                        emphasis = !isTask,
                        resolve = resolveLink,
                        // A task line's trailing words are read as fields — `@sai` assigns, `#bug`
                        // tags, `!high` prioritises — and then they are gone from the title. Typing
                        // one here did all of that silently, in the same white as the title, so the
                        // only way to learn that `@saieeshward` had left the name was to commit the
                        // line and look. The quick-add bar has said so for months; the page, where
                        // subtasks are actually written, did not.
                        taskTokens = isTask,
                        spoken = isTask && written,
                        caret = caretShown,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 1.dp)
                    // A subtask is a way into its own page like a row on a list is, so its name
                    // travels too. Every place a task's name is shown and opens it does this; one
                    // that didn't made the motion look like a glitch rather than a rule.
                    .sharedTitle(titleKey(child.id), enabled = isTask, text = field.text.takeIf { isTask })
                    // Before the field's own gestures, so a tap on a link opens it instead of
                    // dropping a caret into the middle of a name.
                    .followLinks(child.id, { titleLayout }, { linkSpans }, onOpenLink)
                    .then(marks)
                    .bringIntoViewRequester(caretView)
                    .onGloballyPositioned { fieldCoords[0] = it }
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { ev -> eatLink(ev) || editing.onKey(ev) }
                    .onFocusChanged {
                        if (hasFocus && !it.isFocused) onLeave(field.text)
                        hasFocus = it.isFocused
                        onFocusChange(it.isFocused)
                        if (it.isFocused) {
                            onActivate()
                            onDraft(field)
                        }
                    },
                onTextLayout = { titleLayout = it },
                decorationBox = { inner ->
                    Box {
                        if (text.isEmpty()) {
                            Text(placeholder, style = style, color = y.textDim)
                        }
                        inner()
                    }
                },
            )
            // The same per-line pen mark a read-only row draws (TitleStrike).
            if (isTask) ie.shoonya.yantra.ui.components.TitleStrike(child.id, titleLayout, strike)
            }
            tail()
            }
        }
    }
}

@Composable
private fun InkBlockRow(
    child: NodeEntity,
    active: Boolean,
    onActivate: () -> Unit,
    strokes: List<androidx.ink.strokes.Stroke>,
    vm: NodePageViewModel,
    onOpen: () -> Unit,
) {
    val y = Yantra.colors
    // Page-native: the sketch renders straight onto the page background at (near-)true scale.
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 4.dp)) {
        Box(
            Modifier
                .weight(1f)
                .clickable(onClick = onOpen),
        ) {
            if (strokes.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 10.dp),
                ) {
                    YantraIcon(YantraMark.Ink, tint = y.textDim, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Tap to sketch", color = y.textDim, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                // In full, as page-slices that each draw only their own strokes — see InkBands. The
                // 2400 dp cap that used to cut long sketches off (silently) is gone with the single
                // tall view that needed it.
                val context = LocalContext.current
                var collapsed by remember(child.id) {
                    mutableStateOf(ie.shoonya.yantra.ui.ink.InkPrefs.isInkCollapsed(context, child.id))
                }
                ie.shoonya.yantra.ui.ink.InkBands(
                    strokes = strokes,
                    collapsed = collapsed,
                    modifier = Modifier.fillMaxWidth(),
                ) { foldable ->
                    Text(
                        (child.title?.takeIf { it.isNotBlank() } ?: "Ink").uppercase(),
                        style = MonoBreadcrumb,
                        color = y.textDim,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp),
                    )
                    // Fold or unfold, in the corner of the sketch itself. Offered only when there is
                    // something to fold: a sketch shorter than its folded height has nothing to hide.
                    if (foldable) {
                        // A 48dp press round the same 32dp key (design-system C15).
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(48.dp)
                                .clip(RoundedCornerShape(YantraRadius.key))
                                .clickable {
                                    collapsed = !collapsed
                                    ie.shoonya.yantra.ui.ink.InkPrefs.setInkCollapsed(context, child.id, collapsed)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                          Box(
                            Modifier
                                .clip(RoundedCornerShape(YantraRadius.key))
                                .background(y.cardBg.copy(alpha = 0.85f))
                                .padding(6.dp),
                          ) {
                            YantraIcon(
                                if (collapsed) YantraMark.Expand else YantraMark.Collapse,
                                contentDescription = if (collapsed) "Show the whole sketch" else "Fold the sketch",
                                tint = y.textMuted,
                            )
                          }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The tallest a picture is drawn on a page. A phone screenshot at full width is a screen tall, and
 * a page of them was all picture: every touch landed on one, a swipe to scroll became a carry, and
 * a carried block a screen tall set the page auto-scrolling under it (seen on the phone, 2026-12-22).
 * Capped, the whole picture still shows — scaled to fit, never cropped — and the page stays a page.
 */
private val PICTURE_MAX_HEIGHT = 320.dp

/**
 * A picture.
 *
 * Drawn from the best copy this device has. The workspace holds a downscaled one that reached here
 * through git and is always correct; the device that picked the image also kept the original and
 * prefers it. Falling back costs sharpness and nothing else — never a missing picture, which is what
 * happened before the workspace carried its own copy.
 */
@Composable
private fun ImageBlockRow(
    child: NodeEntity,
    active: Boolean,
    onActivate: () -> Unit,
    vm: NodePageViewModel,
) {
    // The block id is the file name; a value left over from before the copy existed is a
    // `content://` URI, and is still worth drawing on the device that owns it.
    val imageId = child.title.orEmpty()
    var inRepo by remember(imageId) { mutableStateOf<java.io.File?>(null) }
    LaunchedEffect(imageId) { inRepo = vm.imageFile(child.id) }

    // The original only while it can still be read: a grant can be revoked, a file deleted, and a
    // picture that cannot be opened must fall back to the copy rather than draw nothing at all.
    var originalUnreadable by remember(imageId) { mutableStateOf(false) }
    val original = remember(imageId) { vm.originalFor(imageId) }
    val model: Any? = remember(imageId, inRepo, originalUnreadable) {
        original?.takeIf { !originalUnreadable } ?: inRepo ?: imageId.takeIf { it.startsWith("content://") }
    }

    // A tap opens it to be looked at (the Yantra list: "tapping on a picture should open it"); a
    // long-press still selects it, which is where Delete lives.
    var viewing by remember(imageId) { mutableStateOf(false) }
    if (viewing) ie.shoonya.yantra.ui.components.PictureViewer(model, onDismiss = { viewing = false })
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 6.dp)) {
        // The raised surface at the surface corner, not Material's Surface (design-system C30).
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(YantraRadius.surface))
                .background(Yantra.colors.tileWarm)
                .clickable(onClickLabel = "Open picture", onClick = { onActivate(); viewing = true }),
        ) {
            AsyncImage(
                model = model,
                contentDescription = "Image block",
                onError = { if (model == original) originalUnreadable = true },
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                modifier = Modifier.heightIn(max = PICTURE_MAX_HEIGHT),
            )
        }
    }
}

/**
 * A bullet or numbered item that is a picture (`- ![[image:<id>]]`, see ImageEmbed): the list's own
 * marker in its own column, then the picture where the item's words would start — so "1." and its
 * picture read as one item, and the numbering counts it like any other.
 */
@Composable
private fun ListImageRow(
    child: NodeEntity,
    ordinal: Int,
    onActivate: () -> Unit,
    vm: NodePageViewModel,
) {
    val y = Yantra.colors
    val name = ie.shoonya.yantra.data.format.ImageEmbed.idOf(child.title).orEmpty()
    var file by remember(name) { mutableStateOf<java.io.File?>(null) }
    LaunchedEffect(name) { file = vm.imageFileNamed(child.id, name) }
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp)) {
        // The marker column of TextualBlockRow, to the dp, so a picture item lines up with its words.
        Text(
            if (child.type == NodeType.BULLET) "•" else "$ordinal.",
            style = MaterialTheme.typography.bodyMedium.copy(color = y.textMuted),
            textAlign = TextAlign.End,
            modifier = Modifier.width(22.dp).padding(top = 1.dp),
        )
        Spacer(Modifier.width(10.dp))
        var viewing by remember(name) { mutableStateOf(false) }
        if (viewing) ie.shoonya.yantra.ui.components.PictureViewer(file, onDismiss = { viewing = false })
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(YantraRadius.surface))
                .background(y.tileWarm)
                .clickable(onClickLabel = "Open picture", onClick = { onActivate(); viewing = true }),
        ) {
            AsyncImage(
                model = file,
                contentDescription = "Picture",
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                modifier = Modifier.heightIn(max = PICTURE_MAX_HEIGHT),
            )
        }
    }
}

/**
 * The block-type bar. Task / Note / Heading are a segmented selector over the block the caret is
 * in — the current one reads as chosen — so the bar answers "what is this block" rather than
 * pretending to be five different add buttons. Ink and Image sit past a divider because they
 * insert rather than convert.
 */
@Composable
private fun BlockTypeBar(
    modifier: Modifier = Modifier,
    showTypes: Boolean,
    currentType: String?,
    onTask: () -> Unit,
    onText: () -> Unit,
    onHeading: () -> Unit,
    onBullet: () -> Unit,
    onNumbered: () -> Unit,
    onInk: () -> Unit,
    onImage: () -> Unit,
    /** Puts the image on the clipboard on the page. Null while the clipboard holds no image. */
    onPasteImage: (() -> Unit)? = null,
    actOnTask: Boolean = false,
    onIndent: (() -> Unit)? = null,
    onOutdent: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
    onFocusTask: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    /** Non-null while words are selected in a prose block: toggles a highlight over them. */
    onHighlight: (() -> Unit)? = null,
    highlighted: Boolean = false,
    /** The same, for an underline. */
    onUnderline: (() -> Unit)? = null,
    underlined: Boolean = false,
    /** Non-null while words are selected: selects every block on the page. */
    onSelectPage: (() -> Unit)? = null,
) {
    val y = Yantra.colors
    // On a list with nothing selected the bar has nothing to offer, so it does not sit there as a
    // strip of empty chrome.
    if (!showTypes && onDelete == null) return
    val scroll = rememberScrollState()
    Row(
        modifier
            .fillMaxWidth()
            .background(y.page)
            .let { if (scroll.maxValue > 0) it.horizontalFadingEdge(36.dp) else it }
            .horizontalScroll(scroll)
            .padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 10.dp, bottom = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val noFocus = Modifier.focusProperties { canFocus = false }
        // First of all while it is offered: it exists only because something was just copied, and
        // at the far end of a bar that scrolls it was off the screen — offered and never seen.
        onPasteImage?.let { paste ->
            NeutralChip("Paste image", paste, mark = YantraMark.Image, modifier = noFocus)
        }
        // First, while there is a selection: it is what the hand that just selected the words is
        // reaching for. Toggles, so "chosen" reads as "these words already wear it" and a tap
        // takes it off. Gone again the moment the selection collapses.
        if (onSelectPage != null) SelectChip("Whole page", selected = false, onClick = onSelectPage)
        if (onHighlight != null && onUnderline != null) {
            SelectChip("Highlight", selected = highlighted, onClick = onHighlight)
            SelectChip("Underline", selected = underlined, onClick = onUnderline)
            // Space between the groups, not a rule (design-system C14).
            Spacer(Modifier.width(YantraSpace.s))
        }
        if (showTypes) {
            SelectChip("Task", selected = currentType == NodeType.TASK, onClick = onTask)
            SelectChip("Note", selected = currentType == NodeType.PARAGRAPH, onClick = onText)
            SelectChip("Heading", selected = currentType == NodeType.HEADING, onClick = onHeading, mark = YantraMark.Heading)
            SelectChip(
                "Bullet",
                selected = currentType == NodeType.BULLET,
                onClick = onBullet,
                mark = YantraMark.List,
            )
            SelectChip(
                "Numbered",
                selected = currentType == NodeType.NUMBERED,
                onClick = onNumbered,
                mark = YantraMark.Numbered,
            )
            // Space between the groups, not a rule (design-system C14).
            Spacer(Modifier.width(YantraSpace.s))
            NeutralChip("Ink", onInk, mark = YantraMark.Ink, modifier = noFocus)
            NeutralChip("Image", onImage, mark = YantraMark.Image, modifier = noFocus)
        }
        // What the ⋮ used to hide. Out here they are simply visible, and they only appear once a
        // block is actually selected, so the bar is never showing an action with no subject.
        // Moving a block is the drag; indenting is a button, because it changes how a line reads
        // rather than where it is.
        if (onDelete != null) {
            // Space between the groups, not a rule (design-system C14).
            Spacer(Modifier.width(YantraSpace.s))
            if (onOutdent != null) {
                NeutralChip("Outdent", onOutdent, mark = YantraMark.IndentOut, modifier = noFocus)
            }
            if (onIndent != null) {
                NeutralChip("Indent", onIndent, mark = YantraMark.IndentIn, modifier = noFocus)
            }
            if (actOnTask && onProperties != null) {
                NeutralChip("Props", onProperties, mark = YantraMark.Properties, modifier = noFocus)
            }
            if (onFocusTask != null) {
                NeutralChip("Focus", onFocusTask, mark = YantraMark.Focus, modifier = noFocus)
            }
            // The quiet chip, as Delete is in the selection bar: a destructive act is never coloured;
            // the confirmation carries the weight (design-system C2).
            NeutralChip("Delete", onDelete, mark = YantraMark.Delete, quiet = true, modifier = noFocus)
        }
    }
}

/**
 * The page bar while selecting: close · "N selected" · Select all.
 *
 * Laid out as [PageBar] is — same insets, same 38dp circle — so swapping one for the other moves
 * nothing on the page. The close is the bar's leading circle, where Back was: it is the way back.
 */
@Composable
private fun SelectionBar(
    count: Int,
    allSelected: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
) {
    val y = Yantra.colors
    Row(
        Modifier
            .fillMaxWidth()
            .background(y.page)
            .statusBarsPadding()
            .padding(horizontal = PAGE_MARGIN)
            .padding(top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavCircle(
            mark = YantraMark.Close,
            contentDescription = "Stop selecting",
            onClick = onClose,
        )
        Text(
            "$count selected",
            fontFamily = YantraDisplay,
            fontSize = YantraType.card,
            fontWeight = FontWeight.W700,
            letterSpacing = (-0.2).sp,
            color = if (count == 0) y.textMuted else y.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                // Said again whenever it changes, so ticking a row by ear is confirmed by ear.
                .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        )
        // The bar's own height and no more: a word key's 48dp press would make this bar taller
        // than the one it replaces, and the page would jump on the way in.
        ie.shoonya.yantra.ui.components.WordKey(
            label = if (allSelected) "Select none" else "Select all",
            onClick = onSelectAll,
            modifier = Modifier.height(38.dp),
        )
    }
}

/**
 * What a selection can have done to it, where the block-type bar sits — same ground, same insets,
 * same chips, so the bottom of the page changes what it offers and not what it looks like.
 *
 * An action that does not apply to what is ticked is shown dimmed rather than removed: the bar
 * keeps its shape as rows are ticked, and "why can't I move this" has an answer on screen. Delete
 * is the ordinary chip in the quiet ink — crimson is the world asking (DESIGN.md §2.1), and the
 * confirmation that follows is where the weight of it belongs.
 */
@Composable
private fun SelectionActionBar(
    onMove: (() -> Unit)?,
    onCopy: (() -> Unit)?,
    showDone: Boolean,
    onDone: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val y = Yantra.colors
    val scroll = rememberScrollState()
    Row(
        Modifier
            .fillMaxWidth()
            .background(y.page)
            .let { if (scroll.maxValue > 0) it.horizontalFadingEdge(36.dp) else it }
            .horizontalScroll(scroll)
            .padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 10.dp, bottom = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectionChip("Move to\u2026", YantraMark.Forward, onMove)
        SelectionChip("Copy", YantraMark.Copy, onCopy)
        if (showDone) SelectionChip("Done", YantraMark.Check, onDone)
        SelectionChip("Delete", YantraMark.Delete, onDelete, quiet = true)
    }
}

/**
 * What text selected across blocks can have done to it: Copy · Cut · Delete · Highlight · Underline,
 * on the type bar's ground. Delete is the quiet chip, as it is for a block selection.
 */
@Composable
private fun PageTextBar(
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onDelete: () -> Unit,
    onHighlight: () -> Unit,
    onUnderline: () -> Unit,
) {
    val y = Yantra.colors
    val scroll = rememberScrollState()
    Row(
        Modifier
            .fillMaxWidth()
            .background(y.page)
            .let { if (scroll.maxValue > 0) it.horizontalFadingEdge(36.dp) else it }
            .horizontalScroll(scroll)
            .padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 10.dp, bottom = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectionChip("Copy", YantraMark.Copy, onCopy)
        SelectionChip("Cut", null, onCut)
        SelectionChip("Highlight", null, onHighlight)
        SelectionChip("Underline", null, onUnderline)
        SelectionChip("Delete", YantraMark.Delete, onDelete, quiet = true)
    }
}

/** A [NeutralChip] that can be off (its `enabled`), and never takes focus from the block being edited. */
@Composable
private fun SelectionChip(text: String, mark: YantraMark?, onClick: (() -> Unit)?, quiet: Boolean = false) =
    NeutralChip(
        text,
        onClick = { onClick?.invoke() },
        mark = mark,
        quiet = quiet,
        enabled = onClick != null,
        modifier = Modifier.focusProperties { canFocus = false },
    )

/**
 * A chip in the type bar. Explicitly not focusable: `clickable` makes a node focusable, so tapping
 * one pulled focus out of the block being edited, which closed the keyboard. Converting then had to
 * win it back, and even when it did the drop-and-return read as "the keyboard shut on me". Refusing
 * focus here means the caret never leaves the text in the first place.
 */

/**
 * The one blank slot on the page, held open by the UI rather than by a stored empty block. Tapping
 * it creates whatever the page is for — a task on a list, a note on a task's own page. This is
 * what replaces the column of blank rows: there is always exactly one place to start, and it costs
 * no data until you type in it.
 */
@Composable
private fun WriteLine(label: String, onClick: () -> Unit) {
    val y = Yantra.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            // The same left edge a paragraph gets: PROSE_MARGIN from the Wrapper it would sit in,
            // plus the 2dp a block pads itself by. Without it the invitation sat flush against the
            // screen while the line it invites you to write starts a thumb's width in — the one
            // piece of text on an empty page, and the only one not lined up with anything.
            .padding(start = PROSE_MARGIN + 2.dp, end = 2.dp)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = y.textDim,
        )
    }
}

/**
 * Everywhere this page's text points, as chips under the header.
 *
 * This is how a link is *followed* from a page you are writing on. Inline, a link on a task page
 * lives inside a live text field, and a tap there has to mean "put the caret here" — the whole
 * editor is built around one field per block surviving every change so the keyboard never drops,
 * and adding a second meaning to a tap inside it would be re-litigating that. Read-only rows have
 * no such conflict and their links are tappable in place.
 *
 * So the destinations are lifted out to where a tap is unambiguous. It reads as a summary as much
 * as a control — "this page is about those three things" — which is most of what a link is for.
 * Nothing is drawn when the page points nowhere.
 */
@Composable
private fun LinkedRow(
    targets: List<NodeEntity>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (targets.isEmpty()) return
    val y = Yantra.colors
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionLabel("Links to")
        targets.forEach { target ->
            SelectChip(
                label = target.title?.takeIf { it.isNotBlank() } ?: "Untitled",
                selected = false,
                size = ChipSize.Small,
                mark = if (target.type == NodeType.TASK) YantraMark.Task
                else YantraMark.List,
                onClick = { onOpen(target.id) },
            )
        }
        Spacer(Modifier.width(12.dp))
    }
}

/**
 * The rail: the tasks either side of this one, on a window wide enough to hold them.
 *
 * A list of names and nothing else. It is not a second copy of the day list — no chips, no due
 * dates, no drag ladder — because everything it could show is already on the page beside it, and a
 * rail that competes with the page for attention is a rail you end up hiding. Its one job is to
 * make the next task one tap away.
 */
@Composable
private fun TaskRail(
    tasks: List<NodeEntity>,
    currentId: String,
    onOpen: (String) -> Unit,
) {
    val y = Yantra.colors
    val resolve = LocalLinkResolver.current
    Column(
        Modifier
            .width(RAIL_WIDTH)
            .fillMaxHeight()
            .background(y.railBg)
            .statusBarsPadding(),
    ) {
        SectionLabel(
            "In this list",
            modifier = Modifier.padding(start = 22.dp, top = 18.dp, bottom = 8.dp),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(tasks, key = { it.id }) { task ->
                val here = task.id == currentId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(YantraRadius.panel))
                        // The page you are on is marked, not selected: it is where you are, and a
                        // selection would imply it could be deselected.
                        // Neutral: startedWash means "in progress", and this means "here" (design-system C23).
                        .background(if (here) y.neutralChipBg else Color.Transparent)
                        .clickable { onOpen(task.id) }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    YantraCheckbox(
                        state = when {
                            task.done -> TaskState.DONE
                            task.inProgress -> TaskState.IN_PROGRESS
                            else -> TaskState.OPEN
                        },
                        taskId = task.id,
                        onComplete = {},
                        onUndo = {},
                        tempo = LocalCompletionTempo.current,
                        // The row size (design-system C24).
                        size = 26.dp,
                    )
                    Text(
                        inlinePlain(task.title.orEmpty(), resolve).ifBlank { "Untitled" },
                        fontSize = YantraType.body,
                        fontWeight = if (here) FontWeight.W700 else FontWeight.W500,
                        color = if (task.done) y.textDim else y.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 12.dp),
                    )
                }
            }
        }
    }
}


/**
 * How much of a list is done, as one line: "5 to go · 3 done", or "All done".
 *
 * Words only. A thin accent bar used to sit under the same sentence and say it a second time; the
 * page law draws a thing once, and the sentence is the half that carries both numbers.
 */
@Composable
private fun ListProgress(done: Int, total: Int, modifier: Modifier = Modifier) {
    val y = Yantra.colors
    val left = (total - done).coerceAtLeast(0)
    // The words cross-fade rather than swap, so "1 to go" becoming "All done" is a change you see
    // happen.
    androidx.compose.animation.Crossfade(
        targetState = ie.shoonya.yantra.ui.format.Progress.words(left, done),
        animationSpec = androidx.compose.animation.core.tween(ie.shoonya.yantra.ui.components.ARRIVE_MS),
        label = "listProgressWords",
        modifier = modifier.fillMaxWidth(),
    ) { words ->
        Text(
            words,
            fontSize = YantraType.meta,
            fontWeight = FontWeight.W500,
            color = if (words == "All done") y.accentText else y.textMuted,
        )
    }
}


/** Whether a started row's wash runs on into the row above and the row below — see [washJoins]. */

/**
 * For each started row, whether its neighbours are started too. A run of them is drawn as one wash,
 * square where they meet and round only at the run's two ends.
 */
fun washJoins(rows: List<NodeEntity>): Map<String, WashJoin> = buildMap {
    rows.forEachIndexed { i, n ->
        if (!n.inProgress) return@forEachIndexed
        val above = rows.getOrNull(i - 1)?.let { it.inProgress && it.indent == n.indent } == true
        val below = rows.getOrNull(i + 1)?.let { it.inProgress && it.indent == n.indent } == true
        if (above || below) put(n.id, WashJoin(above, below))
    }
}

/**
 * True while a block on the page is being carried. Fields read it to stand down — no selection, no
 * caret, no keyboard — for the length of the move.
 */
/** How long after a picture is copied the page offers to paste it (see `clipboardImageAt`). */
private const val CLIPBOARD_IMAGE_FRESH_MS = 2 * 60_000L

private val LocalBlockCarried = androidx.compose.runtime.compositionLocalOf { false }
/** This row's key in the page's list, which is not always its block's id (see `rowKey`). */
private val LocalRowKey = androidx.compose.runtime.compositionLocalOf<String?> { null }

/**
 * Whether the page is selecting, for every field on it — [LocalBlockCarried]'s sibling, for the
 * same reason: a field is many layers inside the row, and the row's own overlay stops taps reaching
 * it but not the field's long-press timer or a caret already there. Internal because a smart list
 * draws [TextualBlockRow] too, and there it is never set.
 */
internal val LocalPageSelecting = androidx.compose.runtime.compositionLocalOf { false }

/** The text menu's "Paste image" item. */
private object PasteImageKey

/**
 * Text input that also takes pictures from the keyboard: the connection says it takes any image,
 * on top of whatever the field said, and a picture committed through it goes to [onImage] with the read grant
 * held until [onImage]'s `done` is called. Everything else the field does is untouched.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private class ImageAcceptingInput(
    private val onImage: (android.net.Uri, done: () -> Unit) -> Unit,
) : androidx.compose.ui.platform.PlatformTextInputInterceptor {
    override suspend fun interceptStartInputMethod(
        request: androidx.compose.ui.platform.PlatformTextInputMethodRequest,
        nextHandler: androidx.compose.ui.platform.PlatformTextInputSession,
    ): Nothing {
        val wrapped = androidx.compose.ui.platform.PlatformTextInputMethodRequest { info ->
            val inner = request.createInputConnection(info)
            val mimes = (androidx.core.view.inputmethod.EditorInfoCompat.getContentMimeTypes(info).toList() + "image/*").distinct()
            androidx.core.view.inputmethod.EditorInfoCompat.setContentMimeTypes(info, mimes.toTypedArray())
            androidx.core.view.inputmethod.InputConnectionCompat.createWrapper(inner, info) { content, flags, _ ->
                if (!content.description.hasMimeType("image/*")) return@createWrapper false
                val grant = flags and androidx.core.view.inputmethod.InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION != 0
                if (grant && runCatching { content.requestPermission() }.isFailure) return@createWrapper false
                onImage(content.contentUri) { if (grant) runCatching { content.releasePermission() } }
                true
            }
        }
        nextHandler.startInputMethod(wrapped)
    }
}
