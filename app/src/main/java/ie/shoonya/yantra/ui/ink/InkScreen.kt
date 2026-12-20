package ie.shoonya.yantra.ui.ink

import ie.shoonya.yantra.ui.theme.YantraTextStyles
import ie.shoonya.yantra.ui.components.YantraSheet
import android.app.Activity
import android.content.ContextWrapper
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.Dp
import ie.shoonya.yantra.ui.components.SheetActions
import ie.shoonya.yantra.ui.components.WordKey
import ie.shoonya.yantra.ui.components.appearIn
import ie.shoonya.yantra.ui.components.appearOut
import ie.shoonya.yantra.ui.components.swapThrough
import ie.shoonya.yantra.ui.theme.YantraSpace
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.ink.strokes.Stroke
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import ie.shoonya.yantra.AppContainer
import ie.shoonya.yantra.data.db.NodeEntity
import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.ink.ShapeKind
import ie.shoonya.yantra.data.format.Links
import ie.shoonya.yantra.domain.FocusTimer
import ie.shoonya.yantra.domain.sessionClock
import ie.shoonya.yantra.data.ink.StrokeCodec
import ie.shoonya.yantra.ui.container
import ie.shoonya.yantra.ui.Routes
import ie.shoonya.yantra.ui.components.NavCircle
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.components.SelectChip
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.text.TextStyle
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.theme.YantraDisplay
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

/**
 * A drawing session.
 *
 * **The screen owns the strokes while you are drawing, not the database.** It used to be the other
 * way round: each finished stroke was written to its sidecar, the whole workspace index was rebuilt,
 * and the canvas re-rendered from whatever Room emitted afterwards. Drawing quickly meant a stroke
 * leaving the live canvas and not coming back until a full rebuild had run — so it blinked out and
 * returned, several times over, in the order they were drawn.
 *
 * Now a stroke lands in [held] the instant it is finished and is drawn from there. The file is
 * written after a short pause, once, with the whole list. That removes the flicker, removes the
 * read-modify-write that was losing strokes outright, and turns eight index rebuilds into one.
 *
 * The file is still the truth — it is just not asked a question mid-sentence. What is deliberately
 * *not* done is waiting for the session to end: a screen that only saves when you leave loses
 * everything if Android kills the app while you are drawing, and ink is the one thing here that
 * cannot be retyped.
 */
class InkViewModel(
    container: AppContainer,
    val nodeId: String,
) : ViewModel() {
    private val ink = container.ink
    private val nodes = container.nodes
    private val timer = container.timer

    /** Outlives this view model, so the last stroke survives leaving the screen. */
    private val appScope = container.appScope

    /** What to draw, and the bytes that would be written for it. */
    private data class Held(val item: StrokeItem, val data: ByteArray)

    private val held = MutableStateFlow<List<Held>>(emptyList())

    /**
     * Bumped on every edit and captured across a write.
     *
     * Without it a stroke drawn *during* a save would be marked saved by that save finishing, and
     * the next thing the file said would quietly undraw it.
     */
    private var edits = 0
    private var savedAt = 0
    private var flush: Job? = null
    private var live = 0

    /**
     * Whether anything has been drawn on this screen, ever — and therefore whether the file still
     * has anything to tell it.
     *
     * This used to be [unsaved], which is a different question and the wrong one. `unsaved` goes
     * false again after every write, so the door it guards reopened between strokes: draw once, let
     * it save, draw again, and the *first* write's index rebuild could still be in flight. When that
     * older emission arrived it found a clean flag, was adopted, and quietly undrew the second
     * stroke. Whether it landed before or after the second save was a matter of milliseconds, which
     * is why the stroke came back sometimes and not others, and why a cold launch — where the first
     * rebuild is the slow one — made it far likelier.
     *
     * Sticky is also what the rule always said out loud: follow the file only while the screen has
     * nothing of its own. Once something is drawn here, this screen is the author, and no arrival
     * from disk can be newer than what is on it.
     */
    private var drawnHere = false

    private val unsaved: Boolean get() = edits != savedAt

    val node: StateFlow<NodeEntity?> =
        nodes.observe(nodeId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val strokes: StateFlow<List<StrokeItem>> =
        held.map { list -> list.map { it.item } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        // Follow the file, but only until something is drawn here — see [drawnHere]. After that the
        // screen is the author and every arrival from disk is older than what is on it, including
        // the ones this screen caused itself.
        viewModelScope.launch {
            ink.strokes(nodeId).collect { rows ->
                if (drawnHere) return@collect
                held.value = withContext(Dispatchers.Default) {
                    rows.mapNotNull { row ->
                        StrokeCodec.decodeOrNull(row.data)?.let { stroke ->
                            // Measured here, off the main thread, while it is being decoded anyway:
                            // the canvas needs every stroke's box and path the moment it is handed
                            // the page, and on a full page that is a fifth of a second of points.
                            StrokeCodec.bbox(stroke)
                            // And recoloured for the paper here too, after the box so the copy
                            // shares it — see InkTheme.warm.
                            InkTheme.warm(stroke)
                            Held(StrokeItem(row.id, stroke), row.data)
                        }
                    }
                }
            }
        }
    }

    /**
     * What to call this sketch before anyone names it.
     *
     * "Untitled sketch" told you the one thing you already knew — that you had not named it — on
     * every sketch, so the header said the same nothing on all of them. A sketch is always on some
     * page, and being *this page's second drawing* is a real answer: `get milk · ink 2`.
     *
     * A placeholder, not a title. Nothing is written to the file, so a sketch that has never been
     * named still has no name in the format, and renaming the task it sits under renames what its
     * sketches are called without touching them.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val placeholder: StateFlow<String> =
        node.flatMapLatest { self ->
            val parent = self?.parentId
            if (parent == null) flowOf("Sketch")
            else combine(nodes.observe(parent), nodes.children(parent)) { owner, kids ->
                val inks = kids.filter { it.type == NodeType.INK }
                val at = inks.indexOfFirst { it.id == nodeId }
                val ordinal = (if (at < 0) inks.size else at) + 1
                val name = Links.plain(owner?.title.orEmpty()).trim()
                if (name.isBlank()) "Ink $ordinal" else "$name · ink $ordinal"
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Sketch")

    /**
     * The running session, when it belongs to the task this sketch sits under.
     *
     * A sketch is not a thing you can time — the ledger records sessions against tasks — so the
     * question this answers is "is the task I am drawing *for* on the clock", and the answer is
     * read-only here. Stopping stays on the focus screen: one place to stop means stopping is
     * always deliberate, which is what makes the ledger worth reading.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val liveOnOwner: StateFlow<FocusTimer.State?> =
        node.flatMapLatest { self ->
            val owner = self?.parentId
            if (owner == null) flowOf(null)
            else timer.state.map { live -> live?.takeIf { it.nodeId == owner } }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun save(stroke: Stroke, family: String) {
        val data = StrokeCodec.encode(stroke, family)
        // A local id, because this stroke has no place in the file yet. The eraser works off the
        // list the screen is holding, so it never needs the positional id the index would give it.
        held.update { it + Held(StrokeItem("live-${live++}", stroke), data) }
        redoable.value = emptyList()
        touch()
    }

    fun erase(id: String) {
        held.update { list -> list.filterNot { it.item.id == id } }
        redoable.value = emptyList()
        touch()
    }

    /**
     * What undo took off, waiting to be put back.
     *
     * Cleared by anything that draws or erases, because a redo stack that survives a new stroke is
     * offering to reinstate something into a page that has moved on since — you would press it
     * expecting the last thing back and get a stroke from two minutes ago landing on top.
     */
    private val redoable = MutableStateFlow<List<Held>>(emptyList())

    val canUndo: StateFlow<Boolean> =
        held.map { it.isNotEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val canRedo: StateFlow<Boolean> =
        redoable.map { it.isNotEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun undo() {
        val list = held.value
        if (list.isEmpty()) return
        redoable.value = redoable.value + list.last()
        held.value = list.dropLast(1)
        touch()
    }

    /**
     * Puts the last undone stroke back.
     *
     * It goes on the end, which is where it came from: strokes are drawn in list order, so
     * reinstating one anywhere else would change what covers what.
     */
    fun redo() {
        val stack = redoable.value
        if (stack.isEmpty()) return
        held.value = held.value + stack.last()
        redoable.value = stack.dropLast(1)
        touch()
    }

    fun eraseAll(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val gone = ids.toSet()
        held.update { list -> list.filterNot { it.item.id in gone } }
        redoable.value = emptyList()
        touch()
    }

    /**
     * Shifts a lasso'd group by [dx], [dy].
     *
     * Rewrites the strokes rather than remembering an offset beside them: a stroke's position is
     * its points, and anything else would be a second place a stroke can be, which the file format
     * has no room for and the eraser would not know about.
     */
    fun moveStrokes(ids: Collection<String>, dx: Float, dy: Float) {
        if (ids.isEmpty() || (dx == 0f && dy == 0f)) return
        rewrite(ids) { StrokeCodec.translate(it, dx, dy) }
    }

    /**
     * Resizes a lasso'd group by [k] about ([ax], [ay]), in document units, brush widths included.
     * Rewritten like a move — the points are the stroke — and off the main thread for the same reason.
     */
    fun scaleStrokes(ids: Collection<String>, k: Float, ax: Float, ay: Float) {
        if (ids.isEmpty() || k == 1f) return
        rewrite(ids) { StrokeCodec.transform(it, k, ax, ay) }
    }

    private fun rewrite(ids: Collection<String>, change: (ByteArray) -> ByteArray) {
        val moving = ids.toSet()
        val snapshot = held.value.filter { it.item.id in moving }
        // Re-encoding and decoding a big catch is real work — seventy strokes of handwriting is a
        // visible hitch on the frame the finger lifts — so it happens off the main thread and lands
        // by id, onto whatever the page holds by then.
        viewModelScope.launch {
            val moved = withContext(Dispatchers.Default) {
                snapshot.associate { h ->
                    val data = change(h.data)
                    h.item.id to Held(StrokeItem(h.item.id, StrokeCodec.decode(data)), data)
                }
            }
            held.update { list -> list.map { moved[it.item.id] ?: it } }
            redoable.value = emptyList()
            touch()
        }
    }

    fun clear() {
        held.value = emptyList()
        redoable.value = emptyList()
        touch()
    }

    fun rename(title: String) { viewModelScope.launch { nodes.rename(nodeId, title) } }

    /** Writes now rather than waiting out the pause — the app going to the background. */
    fun flushNow() {
        flush?.cancel()
        if (unsaved) write(appScope)
    }

    private fun touch() {
        drawnHere = true
        edits++
        flush?.cancel()
        flush = viewModelScope.launch {
            delay(QUIET_MS)
            write(viewModelScope)
        }
    }

    private fun write(scope: CoroutineScope) {
        val at = edits
        val snapshot = held.value.map { it.data }
        scope.launch {
            ink.replace(nodeId, snapshot)
            // Only clean if nothing was drawn while that was in flight.
            if (at == edits) savedAt = at
        }
    }

    override fun onCleared() {
        // The view model's scope dies with it, so the last stroke has to leave on a scope that does
        // not. Backing out of the screen is exactly when an unsaved stroke would be lost.
        flushNow()
    }

    private companion object {
        /**
         * Long enough to sit inside a burst of strokes, short enough that any real pause persists.
         * This is not the git commit cadence — that is [ie.shoonya.yantra.data.sync.CommitPolicy],
         * and it is measured in seconds because a commit is a much bigger thing than a file write.
         */
        const val QUIET_MS = 900L
    }
}

/**
 * The five drawing colours, which are colours and mean nothing else.
 *
 * Coral used to sit at the front of this list. That was a copy of the accent made before the accent
 * could be changed, and it stayed a copy afterwards: pick Jade and the first swatch went on offering
 * coral — a hue with no remaining part in the app, presented as though it were the house colour. See
 * [inkPresets], which puts the live accent there instead.
 */
private val DrawingColors = listOf(
    0xFF6FA8E4L, // blue
    0xFF4E9478L, // green
    0xFFE0A83EL, // amber
    0xFFC56A94L, // pink
    0xFF8B6BA8L, // purple
)

/**
 * The swatch row: whatever the app currently calls its own ink, then five colours that are only
 * colours.
 *
 * The accent leads because a drawing inside a task belongs to the same document as the task, and
 * the first thing offered should be the hue the rest of the app is already drawn in.
 *
 * It is resolved per theme, so the swatch is the accent as it looks on *this* paper — the light and
 * dark inks of an accent are not the same value, and offering the other one would hand you a colour
 * that does not appear anywhere on screen.
 *
 * Only the swatch follows the accent. A stroke stores the colour it was drawn with, so changing
 * accent afterwards repaints nothing: a drawing is a drawing, not a themed surface.
 *
 * Nothing is dropped for being close to the accent. A first attempt filtered near-duplicates, and
 * the arithmetic said coral and amber were the same colour — they are the two warm swatches the
 * original palette deliberately carried side by side. A wrong heuristic that silently removes a
 * colour someone wanted is worse than two swatches that happen to be neighbours.
 */
internal fun inkPresets(accent: Color, dark: Boolean): List<Long> =
    // The paper's own ink first — white on dark paper, graphite on light, and swapping with the
    // theme because it is stored as that pair. It is what every pen starts with, and it was not on
    // offer: pick any other colour and there was no way back to it.
    listOf(InkTheme.defaultPen(dark), accent.toArgb().toLong() and 0xFFFFFFFFL) + DrawingColors

/** The same ink as far as a swatch is concerned: equal, or the two halves of the paper's own ink. */
internal fun sameInk(a: Long, b: Long): Boolean =
    a == b || (isPaperInk(a) && isPaperInk(b))

private fun isPaperInk(c: Long) = c == InkTheme.BLACK_INK || c == InkTheme.WHITE_INK

// There was a `ringFor` here, picking the colour of the ring round the chosen swatch so it did not
// vanish on the accent's own disc. The swatches are the app's `Swatch` now, which marks the chosen
// one by growing it and putting a tick on it — readable on any colour, so nothing to pick.

@Composable
fun InkScreen(nav: NavHostController, nodeId: String) {
    val vm: InkViewModel = viewModel(key = "ink-$nodeId") { InkViewModel(container(), nodeId) }
    val strokes by vm.strokes.collectAsStateWithLifecycle()
    val canUndo by vm.canUndo.collectAsStateWithLifecycle()
    val placeholder by vm.placeholder.collectAsStateWithLifecycle()
    // Held as a State and read only by the clock in the header (see InkHeaderCorner): the session
    // ticks every second, and read here it recomposed the whole editor once a second while you drew.
    val liveOwner = vm.liveOnOwner.collectAsStateWithLifecycle()
    val canRedo by vm.canRedo.collectAsStateWithLifecycle()
    val node by vm.node.collectAsStateWithLifecycle()

    // The pause before writing is short, but "the app went away" should not have to wait it out —
    // that window is exactly when Android is most likely to kill the process.
    LifecycleResumeEffect(Unit) {
        onPauseOrDispose { vm.flushNow() }
    }
    val y = Yantra.colors
    // See InkPreview: the ink layer follows the app's theme, not the phone's.
    val dark = y.isDark
    val density = LocalDensity.current

    val defaultInk = InkTheme.defaultPen(dark)
    // The kit, and the one slot it is currently holding. Keyed on the paper so the two plain pens
    // open in an ink that is legible on it — a graphite default on a near-black page is a pen that
    // draws nothing.
    var slots by remember(dark) { mutableStateOf(defaultSlots(defaultInk)) }
    var active by remember { mutableIntStateOf(0) }
    var mode by remember { mutableStateOf(InkMode.DRAW) }
    var panel by remember { mutableStateOf<KitPanel?>(null) }
    // Back closes an open panel first, as it closes a sheet anywhere else; only then the sketch.
    androidx.activity.compose.BackHandler(enabled = panel != null) { panel = null }
    var eraserSize by remember { mutableFloatStateOf(22f) }
    var snap by remember { mutableStateOf(false) }
    var shapeKind by remember { mutableStateOf(ShapeKind.LINE) }
    var recents by remember { mutableStateOf(listOf<Long>()) }
    var colorSheet by remember { mutableStateOf(false) }
    /**
     * Which edge the kit sits on.
     *
     * The kit belongs under the writing hand and the undo pair opposite it, so a left-hander needs
     * them the other way round or the kit is exactly where the wrist is. One switch, on the screen
     * it affects, rather than a preference buried a settings page away from the only place it can
     * be judged.
     */
    var leftHanded by rememberSaveable { mutableStateOf(false) }
    var kitFolded by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    var penButton by remember { mutableStateOf(InkPrefs.penButton(context)) }
    // A tablet gets a dock along an edge; a phone keeps the floating kit, which is all it has room for.
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    var dock by remember { mutableStateOf(InkPrefs.dock(context, tablet)) }
    val docked = dock != KitDock.FLOAT
    fun placeKit(next: KitDock) {
        dock = next
        panel = null
        InkPrefs.setDock(context, next)
    }
    // Which pen a custom colour is for. The floating kit opens it from a pen's panel; the dock from
    // whichever pen is in hand, which has no panel to ask.
    var colorTarget by remember { mutableIntStateOf(0) }
    // The tool the pen is being held as — side button down, or eraser end — while it is.
    var heldTool by remember { mutableStateOf<EditorTool?>(null) }
    var selection by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectionAt by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    var page by remember { mutableStateOf(1) }
    var pageCount by remember { mutableStateOf(1) }
    var stylusMode by remember { mutableStateOf(false) }
    /**
     * The zoom, as a percentage, and the only way back from one.
     *
     * A pinch is easy to do by accident and there is no gesture that undoes it — a double-tap would
     * have to fight the pen for the same two events. So the zoom says what it is and offers to
     * undo itself, and says nothing at all while it is 100%.
     */
    var zoomPercent by remember { mutableIntStateOf(100) }
    var drawing by remember { mutableStateOf(false) }
    var canvasRef by remember { mutableStateOf<InkCanvas?>(null) }

    /**
     * The themed stroke list, built once per actual change rather than once per recomposition.
     *
     * `AndroidView`'s update block runs on every recomposition, and this used to build a fresh list
     * with a fresh `Stroke` per item inside it. The canvas caches a bounding box and a path per
     * stroke keyed on that list's identity, so a new list every time meant re-walking every input
     * point on the page — twice — for every frame of a pinch. Remembering it makes the canvas's
     * identity check work, and the whole chain collapses to nothing when nothing has changed.
     */
    val display = remember(strokes, dark) { InkTheme.displayItems(strokes, dark) }

    val slot = slots[active]
    fun setSlot(i: Int, change: (PenSlot) -> PenSlot) {
        slots = slots.mapIndexed { at, s -> if (at == i) change(s) else s }
    }

    var title by remember(node?.id) { mutableStateOf(node?.title.orEmpty()) }

    FullBleedWhileDrawing()

    Column(
        Modifier
            .fillMaxSize()
            .background(y.page)
            .statusBarsPadding()
            // The bottom inset, which this screen drew without.
            //
            // The app is edge-to-edge, so without it the page ran under the system's gesture bar —
            // and so did everything standing on the page. The kit, the undo pair and the selection
            // bar all sit against the bottom edge, which put them in the strip the system claims:
            // pressed low enough they were a swipe home rather than a button, and the controls
            // looked shoved into the very bottom of the screen because they were.
            //
            // The whole column is inset rather than each control, so the paper itself also stops
            // above the bar. Paper you cannot draw on because the system takes the touch first is
            // not paper, and a page that ends where the drawing area ends is the honest shape.
            .navigationBarsPadding(),
    ) {
        // header: back · editable name · the clock or the input hint.
        //
        // One fixed height, as every bar in the app is (TopBar, the task page's PageBar): the corner
        // swaps between a clock and a word, and a bar that took the height of whichever it held
        // nudged the whole page by a few dp when a session started.
        Row(
            Modifier
                .fillMaxWidth()
                .height(INK_BAR)
                // TopBar's inset, so the back key is where it is on every other screen.
                .padding(horizontal = ie.shoonya.yantra.ui.components.BAR_INSET),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavCircle(
                mark = YantraMark.Back,
                contentDescription = "Back",
                onClick = { nav.popBackStack() },
                iconSize = 20.dp,
            )
            Spacer(Modifier.width(YantraSpace.m))
            BasicTextField(
                value = title,
                onValueChange = { title = it; vm.rename(it) },
                singleLine = true,
                textStyle = YantraTextStyles.sheetTitle.copy(color = y.textPrimary),
                cursorBrush = SolidColor(y.accent),
                modifier = Modifier.weight(1f).padding(end = YantraSpace.m),
                decorationBox = { inner ->
                    Box {
                        if (title.isEmpty()) Text(
                            placeholder,
                            style = YantraTextStyles.sheetTitle,
                            color = y.textDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        inner()
                    }
                },
            )
            // The clock takes the corner while a session runs. The input hint is a standing
            // nicety and the elapsed time is the news, and there is room for exactly one of them.
            InkHeaderCorner(liveOwner, stylusMode, onOpen = { nav.navigate(Routes.FOCUS_CURRENT) })
        }

        // The page and everything that floats over it. The kit and the undo pair are *on* the
        // canvas rather than in a tray beneath it, because a tray takes a strip of paper away for
        // as long as the screen is open and the page is the reason you are here.
        val pageArea: @Composable (Modifier) -> Unit = { area -> BoxWithConstraints(
            area.onSizeChanged { canvasSize = it },
        ) {
            // A page too short for the kit to stand up the side of it — a phone on its side. Read
            // from the constraints, not from a measured size, so the first frame is already right
            // and the kit never flips from a column to a row in front of you.
            val shortPage = maxHeight < SHORT_PAGE
            // Room the kit's panel has above the bottom margin and the undo pair it must clear.
            val panelRoom = (maxHeight - PAGE_MARGIN * 2 - PANEL_LIFT).coerceAtLeast(120.dp)
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    InkCanvas(ctx).apply {
                        onViewportChanged = { p, c -> page = p; pageCount = c }
                        onStylusModeChanged = { stylusMode = it }
                        onDrawingChanged = { down ->
                            drawing = down
                            // Touching the page puts the kit away. A width slider is a thing you
                            // set and then stop thinking about, and a column of tools standing on
                            // the drawing is the drawing you cannot see. Both go on the first
                            // stroke; the kit stays folded until it is asked for, rather than
                            // springing back on every lift and moving under the hand.
                            if (down) {
                                panel = null
                                kitFolded = true
                            }
                        }
                        onZoomChanged = { zoomPercent = it }
                        onHeldToolChanged = { heldTool = it }
                        onLassoSelection = { ids, cx, bottom ->
                            selection = ids
                            selectionAt = Offset(cx, bottom)
                        }
                        onMoveSelection = { ids, dx, dy -> vm.moveStrokes(ids, dx, dy) }
                        onScaleSelection = { ids, k, ax, ay -> vm.scaleStrokes(ids, k, ax, ay) }
                        canvasRef = this
                    }
                },
                update = { canvas ->
                    canvas.darkTheme = dark
                    canvas.surface(
                        paper = y.inkPaper.toArgb(),
                        separator = y.inkPageSep.toArgb(),
                        pageLabel = y.textDim.toArgb(),
                    )
                    canvas.lasso(y.accent.toArgb())
                    canvas.shapeKind = shapeKind
                    canvas.tool = when (mode) {
                        InkMode.LASSO -> EditorTool.LASSO
                        InkMode.ERASE -> EditorTool.ERASE
                        // Dragging a shape out directly, as the old Shapes tool did.
                        InkMode.SHAPE -> EditorTool.SHAPE
                        // Always DRAW. Snapping is not a tool — it is something that happens to a
                        // stroke you drew with the pen, and the recogniser only ever sees strokes
                        // that came down this path. Sending the canvas to EditorTool.SHAPE when
                        // snapping was on took every stroke somewhere the recogniser never runs,
                        // so the feature was on and did nothing.
                        InkMode.DRAW -> EditorTool.DRAW
                    }
                    // Recognition belongs to the freehand pen. While you are dragging a shape out
                    // on purpose there is nothing to recognise.
                    canvas.recognizeShapes = snap && mode == InkMode.DRAW
                    canvas.buttonTool = penButton.tool
                    // Pixels, not document units: the eraser is the size of the thing in your hand,
                    // so it stays that size on screen while the page zooms beneath it. In du it
                    // would swallow half a page once you zoomed out.
                    canvas.eraserRadiusPx = with(density) { eraserSize.dp.toPx() }
                    val f = slot.family
                    val w = if (f == StrokeCodec.FAMILY_HIGHLIGHTER) slot.width * 3f else slot.width
                    canvas.brushProvider = { StrokeCodec.brush(f, slot.color, w) }
                    canvas.onStrokeFinished = { stroke -> vm.save(stroke, f) }
                    canvas.onErase = { id -> vm.erase(id) }
                    canvas.setStrokeItems(display)
                },
            )

            if (!docked) {
            // Strokes fade out under the controls; the controls do not. Above the ink and below
            // the kit, so writing that runs to the bottom of the screen stops competing with the
            // things sitting on top of it without either of them moving.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(
                        // Into the paper the strokes are on, not the app's page (design-system C28).
                        Brush.verticalGradient(listOf(Color.Transparent, y.inkPaper)),
                    ),
            )

            PenKit(
                slots = slots,
                active = active,
                // While the button is held the key that is really working lights, so the page never
                // looks like it is drawing with a pen that is erasing.
                mode = heldTool?.asMode() ?: mode,
                snap = snap,
                // Everything except undo dims while the pen is down.
                dimmed = drawing,
                folded = kitFolded,
                onFold = { kitFolded = !kitFolded; if (kitFolded) panel = null },
                onSlot = { active = it; mode = InkMode.DRAW },
                onMode = { mode = it },
                onSnap = { snap = !snap },
                panel = panel,
                onPanel = { panel = it },
                leftHanded = leftHanded,
                controls = { open ->
                    KitControls(
                        panel = open,
                        slot = (open as? KitPanel.Slot)?.let { slots[it.index] },
                        recents = recents,
                        eraserSize = eraserSize,
                        snap = snap,
                        drawingShapes = mode == InkMode.SHAPE,
                        shapeKind = shapeKind,
                        leftHanded = leftHanded,
                        penButton = penButton.takeIf { stylusMode },
                        onPenButton = {
                            penButton = it
                            InkPrefs.setPenButton(context, it)
                        },
                        onSlotChange = { next -> (open as? KitPanel.Slot)?.let { setSlot(it.index) { next } } },
                        onEraserSize = { eraserSize = it },
                        onShapeMode = { picked ->
                            when (picked) {
                                ShapeMode.OFF -> { snap = false; if (mode == InkMode.SHAPE) mode = InkMode.DRAW; panel = null }
                                ShapeMode.RECOGNISE -> { snap = true; if (mode == InkMode.SHAPE) mode = InkMode.DRAW }
                                ShapeMode.DRAW -> { snap = false; mode = InkMode.SHAPE }
                            }
                        },
                        onShapeKind = { shapeKind = it },
                        onCustomColor = {
                            colorTarget = (open as? KitPanel.Slot)?.index ?: active
                            colorSheet = true
                        },
                        onHanded = { leftHanded = it },
                        onDock = if (tablet) ({ placeKit(KitDock.BOTTOM) }) else null,
                        maxHeight = panelRoom,
                    )
                },
                horizontal = shortPage,
                modifier = Modifier
                    .align(if (leftHanded) Alignment.BottomStart else Alignment.BottomEnd)
                    .padding(PAGE_MARGIN),
            )
            }

            // The bar that acts on a catch, placed under it rather than in a corner: it is about
            // *those* strokes, and a menu that appears somewhere fixed reads as a menu about the
            // screen. Clamped so a selection near an edge still gets a reachable bar.
            //
            // It fades in and out rather than blinking, and keeps the last catch's count and place
            // while it fades, so the bar never says "0" or jumps to the corner on its way out.
            val lastCount = remember { intArrayOf(0) }
            val lastAt = remember { arrayOf(Offset.Zero) }
            if (selection.isNotEmpty()) { lastCount[0] = selection.size; lastAt[0] = selectionAt }
            androidx.compose.animation.AnimatedVisibility(
                visible = selection.isNotEmpty(),
                enter = appearIn,
                exit = appearOut,
                modifier = Modifier.matchParentSize(),
            ) {
                Box(Modifier.fillMaxSize()) {
                    SelectionBar(
                        count = lastCount[0],
                        at = lastAt[0],
                        bounds = canvasSize,
                        onDelete = {
                            vm.eraseAll(selection)
                            selection = emptyList()
                            canvasRef?.clearSelection()
                        },
                        onDismiss = {
                            selection = emptyList()
                            canvasRef?.clearSelection()
                        },
                    )
                }
            }

            // Bottom-centre, the one stretch of the bottom edge the kit and the undo pair leave free:
            // this is the way back from a pinch you did not mean, so it goes where the thumb is,
            // not in the corner at the top that the hand has to leave the page to reach.
            //
            // A capsule floating like the kit, with the number in the instrument voice — it is a
            // reading — and the word that undoes it beside it. It fades rather than blinking in on the
            // first frame of a pinch, and keeps its last reading while it goes so it never says 100%.
            val lastZoom = remember { intArrayOf(100) }
            if (zoomPercent != 100) lastZoom[0] = zoomPercent
            androidx.compose.animation.AnimatedVisibility(
                visible = zoomPercent != 100,
                enter = appearIn,
                exit = appearOut,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = PAGE_MARGIN + YantraSpace.xs),
            ) {
                Row(
                    Modifier
                        .height(INK_KEY)
                        .inkSurface(RailShape)
                        .clickable(onClickLabel = "Fit the page to the width") { canvasRef?.fitWidth() }
                        .padding(horizontal = YantraSpace.l),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(YantraSpace.s),
                ) {
                    Text(
                        "${lastZoom[0]}%",
                        fontFamily = YantraMono,
                        fontSize = YantraType.label,
                        fontWeight = FontWeight.W700,
                        color = y.textPrimary,
                    )
                    Text(
                        "Fit",
                        fontSize = YantraType.label,
                        fontWeight = FontWeight.W600,
                        color = y.textMuted,
                    )
                }
            }

            if (!docked) UndoPair(
                canUndo = canUndo,
                canRedo = canRedo,
                onUndo = vm::undo,
                onRedo = vm::redo,
                modifier = Modifier
                    .align(if (leftHanded) Alignment.BottomEnd else Alignment.BottomStart)
                    .padding(PAGE_MARGIN),
            )
        } }

        val dockBar: @Composable (Modifier) -> Unit = { bar ->
            // The settings on show are the ones of the tool in hand; the shape key's panel only when
            // it was asked for, since recognising shapes is something a pen does, not a pen.
            val shown: KitPanel? = panel ?: when (mode) {
                InkMode.DRAW -> KitPanel.Slot(active)
                InkMode.ERASE -> KitPanel.Eraser
                InkMode.SHAPE -> KitPanel.Shape
                InkMode.LASSO -> null
            }
            InkDock(
                edge = dock,
                slots = slots,
                active = active,
                shownMode = heldTool?.asMode() ?: mode,
                snap = snap,
                canUndo = canUndo,
                canRedo = canRedo,
                onUndo = vm::undo,
                onRedo = vm::redo,
                onSlot = { active = it; mode = InkMode.DRAW; panel = null },
                onLasso = { mode = if (mode == InkMode.LASSO) InkMode.DRAW else InkMode.LASSO; panel = null },
                onShapes = {
                    if (!snap && mode != InkMode.SHAPE) snap = true
                    panel = KitPanel.Shape
                },
                onEraser = { mode = InkMode.ERASE; panel = null },
                controls = { vertical ->
                    DockControls(
                        panel = shown,
                        slot = (shown as? KitPanel.Slot)?.let { slots[it.index] },
                        recents = recents,
                        eraserSize = eraserSize,
                        snap = snap,
                        drawingShapes = mode == InkMode.SHAPE,
                        shapeKind = shapeKind,
                        vertical = vertical,
                        onSlotChange = { next -> (shown as? KitPanel.Slot)?.let { setSlot(it.index) { next } } },
                        onEraserSize = { eraserSize = it },
                        onShapeMode = { picked ->
                            when (picked) {
                                ShapeMode.OFF -> { snap = false; if (mode == InkMode.SHAPE) mode = InkMode.DRAW; panel = null }
                                ShapeMode.RECOGNISE -> { snap = true; if (mode == InkMode.SHAPE) mode = InkMode.DRAW }
                                ShapeMode.DRAW -> { snap = false; mode = InkMode.SHAPE }
                            }
                        },
                        onShapeKind = { shapeKind = it },
                        onCustomColor = { colorTarget = active; colorSheet = true },
                    )
                },
                penButton = penButton.takeIf { stylusMode },
                onPenButton = { penButton = it; InkPrefs.setPenButton(context, it) },
                onEdge = { placeKit(it) },
                modifier = bar,
            )
        }

        // The dock takes its own strip beside the page rather than standing on it, so the paper ends
        // where the dock begins and nothing under it is ever hidden.
        when (dock) {
            KitDock.FLOAT -> pageArea(Modifier.weight(1f).fillMaxWidth())
            KitDock.BOTTOM -> {
                pageArea(Modifier.weight(1f).fillMaxWidth())
                dockBar(Modifier)
            }
            KitDock.TOP -> {
                dockBar(Modifier)
                pageArea(Modifier.weight(1f).fillMaxWidth())
            }
            KitDock.LEFT -> Row(Modifier.weight(1f).fillMaxWidth()) {
                dockBar(Modifier)
                pageArea(Modifier.weight(1f).fillMaxHeight())
            }
            KitDock.RIGHT -> Row(Modifier.weight(1f).fillMaxWidth()) {
                pageArea(Modifier.weight(1f).fillMaxHeight())
                dockBar(Modifier)
            }
        }
    }

    if (colorSheet) {
        ColorPickerSheet(
            initial = slots[colorTarget].color,
            onDismiss = { colorSheet = false },
            onPick = { picked ->
                setSlot(colorTarget) { it.copy(color = picked) }
                recents = (listOf(picked) + recents).distinct().take(6)
                colorSheet = false
            },
        )
    }
}

/**
 * The controls behind whatever was tapped twice.
 *
 * The kit opens sideways rather than into a sheet. A sheet covers the drawing, has to be dismissed,
 * and puts the thing you are adjusting behind the thing adjusting it — which is the wrong way round
 * when the only way to judge a pen width is to look at the stroke next to it. This sits beside the
 * kit, on the hand-free side, and closes on the same tap that opened it.
 *
 * A panel, so the surface corner and a fill that floats — no outline. It scrolls inside [maxHeight]
 * rather than running off the top of a short page; on a phone held sideways it otherwise lost its
 * top half, which was the half with the pen's name and width in it.
 */
@Composable
private fun KitControls(
    panel: KitPanel,
    slot: PenSlot?,
    recents: List<Long>,
    eraserSize: Float,
    snap: Boolean,
    drawingShapes: Boolean,
    shapeKind: ShapeKind,
    leftHanded: Boolean,
    /** Null until a pen has touched the page — a phone with no pen has no button to configure. */
    penButton: PenButton?,
    onPenButton: (PenButton) -> Unit,
    onSlotChange: (PenSlot) -> Unit,
    onEraserSize: (Float) -> Unit,
    onShapeMode: (ShapeMode) -> Unit,
    onShapeKind: (ShapeKind) -> Unit,
    onCustomColor: () -> Unit,
    onHanded: (Boolean) -> Unit,
    /** Offered on a tablet only: puts the kit back in a dock along an edge. */
    onDock: (() -> Unit)? = null,
    maxHeight: Dp,
) {
    Column(
        Modifier
            // Clear of the undo pair, which shares this edge and must never be covered — those are
            // the two keys reached for mid-stroke, and a panel sitting on them is a panel that
            // costs you the thing you opened it to fix.
            .padding(bottom = PANEL_LIFT)
            .width(PANEL_WIDTH)
            .heightIn(max = maxHeight)
            .inkSurface(PanelShape)
            .verticalScroll(rememberScrollState())
            .padding(YantraSpace.m),
        verticalArrangement = Arrangement.spacedBy(YantraSpace.xs),
    ) {
        KitControlsBody(
            panel = panel, slot = slot, recents = recents, eraserSize = eraserSize, snap = snap,
            drawingShapes = drawingShapes, shapeKind = shapeKind,
            onSlotChange = onSlotChange, onEraserSize = onEraserSize, onShapeMode = onShapeMode,
            onShapeKind = onShapeKind, onCustomColor = onCustomColor,
        )
        // The kit's own settings, after the tool's. Each is a choice between named things, so each
        // is a row of chips with the one in force lit (DESIGN §2.4: on/off is a switch; a choice,
        // even of two, is chips). They were a label and an accent word — "Swap", "Eraser" — that
        // stepped through the options in place, which showed one answer and hid the others.
        KitGroup("Kit sits") {
            SelectChip("On the left", selected = leftHanded) { onHanded(true) }
            SelectChip("On the right", selected = !leftHanded) { onHanded(false) }
        }
        if (penButton != null) {
            KitGroup("Pen button, held") {
                PenButton.entries.forEach { option ->
                    SelectChip(option.label, selected = option == penButton) { onPenButton(option) }
                }
            }
        }
        if (onDock != null) {
            WordKey(
                "Dock the kit",
                onClick = onDock,
                ground = Yantra.colors.tileWarm,
                modifier = Modifier.padding(top = YantraSpace.s),
            )
        }
    }
}

/** A group in the kit's panel: its label, then its chips, with a group's worth of space above. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KitGroup(label: String, content: @Composable () -> Unit) {
    SectionLabel(label, Modifier.padding(top = YantraSpace.m, bottom = YantraSpace.xs))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(YantraSpace.s),
        verticalArrangement = Arrangement.spacedBy(YantraSpace.s),
    ) { content() }
}

/**
 * What a tool lets you set — a pen's width and ink, the eraser's width, the shape key's two jobs —
 * without the panel around it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KitControlsBody(
    panel: KitPanel,
    slot: PenSlot?,
    recents: List<Long>,
    eraserSize: Float,
    snap: Boolean,
    drawingShapes: Boolean,
    shapeKind: ShapeKind,
    onSlotChange: (PenSlot) -> Unit,
    onEraserSize: (Float) -> Unit,
    onShapeMode: (ShapeMode) -> Unit,
    onShapeKind: (ShapeKind) -> Unit,
    onCustomColor: () -> Unit,
) {
    val y = Yantra.colors
    when (panel) {
        is KitPanel.Slot -> {
            if (slot == null) return
            SectionLabel(slot.label)
            WidthSample(slot.width, Modifier.padding(top = YantraSpace.s))
            InkWidthTrack(slot.width, 1f..24f, onChange = { onSlotChange(slot.copy(width = it)) }, label = "${slot.label} width")
            SectionLabel("Ink", Modifier.padding(top = YantraSpace.xs, bottom = YantraSpace.xs))
            InkSwatchGrid(
                current = slot.color,
                recents = recents,
                onPick = { onSlotChange(slot.copy(color = it)) },
                onCustom = onCustomColor,
            )
        }
        KitPanel.Eraser -> {
            SectionLabel("Eraser")
            WidthSample(eraserSize, Modifier.padding(top = YantraSpace.s))
            InkWidthTrack(eraserSize, 12f..64f, onChange = onEraserSize, label = "Eraser width")
        }
        KitPanel.Shape -> {
            SectionLabel("Shapes", Modifier.padding(bottom = YantraSpace.xs))
            // Two jobs, said plainly, with off in the same row so it is never missing.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(YantraSpace.s),
                verticalArrangement = Arrangement.spacedBy(YantraSpace.s),
            ) {
                SelectChip("Off", selected = !snap && !drawingShapes) { onShapeMode(ShapeMode.OFF) }
                SelectChip("Recognise", selected = snap) { onShapeMode(ShapeMode.RECOGNISE) }
                SelectChip("Draw", selected = drawingShapes) { onShapeMode(ShapeMode.DRAW) }
            }
            Text(
                if (drawingShapes) "Drag to place the shape."
                else "Draw freehand; it settles into a shape when you lift.",
                fontSize = YantraType.meta,
                color = y.textMuted,
                modifier = Modifier.padding(top = YantraSpace.s),
            )
            if (drawingShapes) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(YantraSpace.s),
                    verticalArrangement = Arrangement.spacedBy(YantraSpace.s),
                    modifier = Modifier.padding(top = YantraSpace.s),
                ) {
                    SHAPE_NAMES.forEach { (kind, label) ->
                        SelectChip(label, selected = shapeKind == kind) { onShapeKind(kind) }
                    }
                }
            }
        }
    }
}

/**
 * A colour of your own, on the sheet kit: a field of saturation and brightness, a hue track, and
 * the sheet's foot — the way out as a word, the act as the one solid key.
 */
@Composable
private fun ColorPickerSheet(initial: Long, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val hsv = remember {
        val out = FloatArray(3)
        android.graphics.Color.colorToHSV(initial.toInt(), out)
        out
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    val current = Color.hsv(hue, sat, value)

    YantraSheet(
        onDismiss = onDismiss,
        title = "Custom colour",
        spacing = YantraSpace.l,
        // What you are making, at the end of the title's line, where the eye already is.
        action = { Box(Modifier.size(32.dp).background(current, CircleShape)) },
    ) {
        // saturation / value field
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1.6f)
                .clip(RoundedCornerShape(YantraRadius.surface))
                .background(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                .pointerInput(Unit) {
                    fun set(o: Offset) {
                        sat = (o.x / size.width).coerceIn(0f, 1f)
                        value = (1f - o.y / size.height).coerceIn(0f, 1f)
                    }
                    detectTapGestures { set(it) }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        sat = (change.position.x / size.width).coerceIn(0f, 1f)
                        value = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                    }
                },
        )

        // hue track: a key, so a capsule, and a thumb's height
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(RoundedCornerShape(YantraRadius.key))
                .background(
                    Brush.horizontalGradient(
                        (0..6).map { Color.hsv(it * 60f, 1f, 1f) }
                    )
                )
                .pointerInput(Unit) {
                    detectTapGestures { hue = (it.x / size.width).coerceIn(0f, 1f) * 360f }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ -> hue = (change.position.x / size.width).coerceIn(0f, 1f) * 360f }
                },
        )

        SheetActions(
            confirmLabel = "Use colour",
            onConfirm = { onPick(current.toArgb().toLong() and 0xFFFFFFFFL) },
            onDismiss = onDismiss,
        )
    }
}

/**
 * What a lasso'd group can do.
 *
 * Short on purpose. Moving is the thing you actually want from a selection and it is not a button —
 * you drag the strokes, which is why the bar says so rather than offering a control for it. Delete
 * is the one action that needs a target to press.
 *
 * There was a "To task" here, from the handoff, where it sat beside a "To text" that recognised the
 * writing and named the task. Without recognition it could only mint an untitled task and hide the
 * strokes a page below it, so pressing it looked like nothing had happened — it had simply happened
 * somewhere you were not.
 *
 * Delete was crimson. It is the sheet kit's destructive act now — its word on the raised surface,
 * no colour (DESIGN §2.4, SheetActions): crimson is the world asking, on a task row, and erasing your
 * own strokes is neither.
 */
@Composable
private fun BoxScope.SelectionBar(
    count: Int,
    at: Offset,
    bounds: IntSize,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val y = Yantra.colors
    val gap = YantraSpace.l.px()
    // Its own measured size, not a guess: it used to clamp as if it were 320dp wide whatever it
    // held, so near the right edge it stopped short and near the left it hung over.
    var size by remember { mutableStateOf(IntSize.Zero) }
    Row(
        Modifier
            .align(Alignment.TopStart)
            .offset {
                // Under the catch, then pulled back inside the screen. A bar half off the edge is
                // a bar you cannot press, and the selection it belongs to is often near one.
                IntOffset(
                    (at.x - size.width / 2f).coerceIn(0f, (bounds.width - size.width).coerceAtLeast(0).toFloat()).toInt(),
                    (at.y + gap).coerceIn(0f, (bounds.height - size.height).coerceAtLeast(0).toFloat()).toInt(),
                )
            }
            .onSizeChanged { size = it }
            .inkSurface(RailShape)
            .padding(horizontal = YantraSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The count large and the instruction quiet beside it — one figure to see, a few words to
        // read once.
        Text(
            "$count",
            fontFamily = YantraMono,
            fontSize = YantraType.card,
            fontWeight = FontWeight.W700,
            color = y.textPrimary,
            modifier = Modifier.padding(start = YantraSpace.m),
        )
        Text(
            "drag to move",
            fontSize = YantraType.meta,
            color = y.textMuted,
            maxLines = 1,
            modifier = Modifier.padding(start = YantraSpace.s, end = YantraSpace.xs),
        )
        WordKey("Delete", onClick = onDelete, ground = y.tileWarm)
        WordKey("Cancel", onClick = onDismiss, ink = y.textMuted)
    }
}

internal val SHAPE_NAMES = listOf(
    ShapeKind.LINE to "Line", ShapeKind.RECTANGLE to "Box",
    ShapeKind.ELLIPSE to "Oval", ShapeKind.ARROW to "Arrow",
)

/**
 * Takes the system's navigation bar off the screen for as long as the sketch is open.
 *
 * A page is the one screen where the bottom of the display is worth more to the app than to the
 * system: the drawing runs to the edge, and the strip along the bottom was both stealing the touches
 * that landed in it and pushing the kit up out of the corner it belongs in.
 *
 * Transient rather than sticky — a swipe from the bottom brings the bar back for a moment without
 * leaving the sketch or resizing anything. That matters because there is no other way out of a
 * screen whose own Back button is at the top: hiding the bar permanently would strand anyone
 * navigating by gesture.
 *
 * Put back on the way out, in [DisposableEffect]'s dispose rather than on the Back press, so it is
 * restored however the screen is left — the header's arrow, the system gesture, or the process
 * being sent to the background mid-sketch.
 *
 * The bar being hidden reports a zero inset, so the `navigationBarsPadding` on the page's column
 * simply goes to nothing. The two are not alternatives: the padding is what keeps the controls
 * clear on the devices and settings where the bar cannot be hidden, and during the transient
 * reveal.
 */
@Composable
private fun FullBleedWhileDrawing() {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(view) {
        val window = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>()
            .firstOrNull()
            ?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.navigationBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.navigationBars()) }
    }
}

/**
 * The header's corner: the owner's running clock, or the input hint. Its own composable so that the
 * once-a-second tick recomposes this and nothing else of the editor.
 */
@Composable
private fun InkHeaderCorner(
    liveState: androidx.compose.runtime.State<FocusTimer.State?>,
    stylusMode: Boolean,
    onOpen: () -> Unit,
) {
    val y = Yantra.colors
    // Keyed on whether a session is running, not on the reading, so the tick itself never animates —
    // only a session starting or ending swaps the corner, and the old word is gone before the new
    // one arrives.
    AnimatedContent(
        targetState = liveState.value != null,
        transitionSpec = { swapThrough() },
        contentAlignment = Alignment.CenterEnd,
        label = "inkCorner",
    ) { running ->
        val live = liveState.value
        if (running && live != null) {
            // The same pill as the task page's band, and it goes to the same place. A clock on
            // screen that cannot be tapped is a clock you have to navigate back out of the
            // sketch to reach, which is the one thing you were avoiding by drawing here.
            //
            // A key, so a capsule, lit by the accent's wash with no outline round it — a running
            // clock is one of the things the accent is spent on.
            Box(Modifier.heightIn(min = INK_KEY), contentAlignment = Alignment.Center) {
                Row(
                    Modifier
                        .clip(KeyShape)
                        .background(y.accentFill)
                        .clickable(onClickLabel = "Open the running session", onClick = onOpen)
                        .padding(horizontal = YantraSpace.m, vertical = YantraSpace.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    YantraIcon(YantraMark.Focus, size = YantraIcons.Small, tint = y.accent, contentDescription = null)
                    Text(
                        sessionClock(live.readingSecs),
                        fontFamily = YantraMono,
                        fontSize = YantraType.section,
                        fontWeight = FontWeight.W700,
                        letterSpacing = 0.5.sp,
                        color = y.accentText,
                        modifier = Modifier.padding(start = YantraSpace.xs + 2.dp),
                    )
                }
            }
        } else {
            // What a touch does on this page, said once and quietly: a fact about the input, not a
            // control, so it is the dim meta voice and nothing to press.
            Text(
                if (stylusMode) "Pen draws" else "1 finger draws",
                fontSize = YantraType.meta,
                color = y.textDim,
            )
        }
    }
}

/** The header's one height, whatever its corner holds: a back circle's 38dp plus its air. */
private val INK_BAR = 52.dp

/** Under this the kit lies along the bottom instead of standing up the side (see [PenKit]). */
private val SHORT_PAGE = 480.dp

/** The panel beside the kit: five swatches across at the app's swatch size, inside its padding. */
private val PANEL_WIDTH = 240.dp

/** How far the panel stands off the bottom: over the undo pair (a key plus its rim) and a gap. */
private val PANEL_LIFT = INK_KEY + YantraSpace.s + YantraSpace.m
