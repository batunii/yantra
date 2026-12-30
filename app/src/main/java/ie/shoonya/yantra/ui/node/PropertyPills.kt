package ie.shoonya.yantra.ui.node

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.db.LabelEntity
import ie.shoonya.yantra.data.db.PropertyDefEntity
import ie.shoonya.yantra.data.db.PropertyKind
import ie.shoonya.yantra.data.db.PropertyValueEntity
import ie.shoonya.yantra.ui.components.DueSheet
import ie.shoonya.yantra.ui.components.DateSheet
import ie.shoonya.yantra.ui.components.LabelSwatchRow
import ie.shoonya.yantra.ui.components.Line
import ie.shoonya.yantra.ui.components.NeutralChip
import ie.shoonya.yantra.ui.components.Note
import ie.shoonya.yantra.ui.components.WordKey
import ie.shoonya.yantra.ui.components.YantraDialog
import ie.shoonya.yantra.ui.components.YantraField
import ie.shoonya.yantra.ui.components.YantraMenu
import ie.shoonya.yantra.ui.components.YantraMenuItem
import androidx.compose.ui.text.input.KeyboardType
import ie.shoonya.yantra.ui.components.chipFor
import ie.shoonya.yantra.data.label.LabelCanon
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.ui.components.chipStyleFor
import ie.shoonya.yantra.ui.components.horizontalFadingEdge
import ie.shoonya.yantra.ui.components.selectConfig
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import ie.shoonya.yantra.ui.components.selectOptionColor
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

/**
 * Something a pill needs the **page** to open on its behalf.
 *
 * Every editor behind a property pill is a dialog or a sheet, and the row those pills live in is in
 * the page's header band — which folds the moment the keyboard comes up. A dialog whose open/closed
 * flag is remembered inside that row dies with the row, mid-keystroke, and the app looks like it
 * crashed. It did exactly that with the label picker, and five more were one keystroke behind it.
 *
 * So a pill does not open anything. It *asks*, the page holds the request, and [PillDialogHost]
 * draws it somewhere the band cannot reach — see the note on [PropertyRow.onRequest].
 *
 * `FoldableDialogOwnershipTest` fails the build if a component in the band starts owning one again.
 */
internal sealed interface PillRequest {
    /** A plain date — the picker. */
    data class Date(val def: PropertyDefEntity, val value: PropertyValueEntity?) : PillRequest
    /** Due, which is a date plus a time plus a reminder, and has its own sheet. */
    data class Due(val def: PropertyDefEntity, val value: PropertyValueEntity?) : PillRequest
    /** Text or a number — the one you type into, and so the one that folds the band. */
    data class Text(val def: PropertyDefEntity, val value: PropertyValueEntity?) : PillRequest
    /** The roster. */
    data class Assignee(val def: PropertyDefEntity, val value: PropertyValueEntity?) : PillRequest
    /** Recolouring a label already attached, from its chip. */
    data class Recolour(val label: LabelEntity) : PillRequest
    /** The label picker: search the ones that exist, or type a new name. */
    data object Label : PillRequest
}

/**
 * Draws whatever the property row asked for — **call this from the screen, never from the row**.
 *
 * It is one composable rather than six call sites so the page adds a single line and cannot wire
 * four of the five by accident.
 */
@Composable
internal fun PillDialogHost(
    request: PillRequest?,
    allLabels: List<LabelEntity>,
    attachedLabels: List<LabelEntity>,
    onSet: (def: PropertyDefEntity, text: String?, number: Double?, date: Long?, bool: Boolean?) -> Unit,
    onSetDue: (dateMillis: Long, hasTime: Boolean, reminders: List<Int>) -> Unit,
    onSetDeadline: (dateMillis: Long) -> Unit,
    onClear: (defId: String) -> Unit,
    onAttachLabel: (LabelEntity) -> Unit,
    onCreateAndAttachLabel: (String, Long?) -> Unit,
    onRecolourLabel: (LabelEntity, Long?) -> Unit,
    /**
     * Take a label out of the workspace, not off this task.
     *
     * Asked for rather than done: the screen counts what carries it first, because "this is on 7
     * tasks" is a question somebody can answer and "that was on 7 tasks" is not.
     */
    onDeleteLabel: (LabelEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    when (request) {
        null -> Unit
        is PillRequest.Label -> LabelPickerDialog(
            allLabels = allLabels,
            attachedIds = attachedLabels.map { it.id }.toSet(),
            onDismiss = onDismiss,
            onPick = { label -> onAttachLabel(label); onDismiss() },
            onCreate = { name, colour -> onCreateAndAttachLabel(name, colour); onDismiss() },
            // The picker stays open behind the confirmation: deleting a label is tidying up, and
            // tidying up is something you do to several at once.
            onDelete = onDeleteLabel,
        )
        is PillRequest.Recolour -> YantraDialog(
            onDismiss = onDismiss,
            title = request.label.name,
            // On the chip's own dialog as well as in the picker, because the picker lists only
            // labels that are *not* on this task — so a label you can see is precisely the one it
            // will not show you, and the one you are most likely to have decided against.
            confirmLabel = "Delete label",
            onConfirm = { onDismiss(); onDeleteLabel(request.label) },
            destructive = true,
        ) {
            LabelSwatchRow(
                selected = request.label.color,
                onPick = { onRecolourLabel(request.label, it); onDismiss() },
            )
        }
        is PillRequest.Assignee -> {
            val source = LocalPeople.current
            AssigneeSheet(
                current = request.value?.vText,
                people = source.people,
                onRefresh = source.onRefresh,
                refreshing = source.refreshing,
                refreshNote = source.note,
                onPick = { login -> onSet(request.def, login, null, null, null); onDismiss() },
                onClear = { onClear(request.def.id); onDismiss() },
                onDismiss = onDismiss,
            )
        }
        is PillRequest.Due -> DueSheet(
            initialDateMillis = request.value?.vDate,
            initialHasTime = request.value?.vBool == true,
            initialReminders = ie.shoonya.yantra.data.format.Reminders.parse(request.value?.vReminders),
            onDismiss = onDismiss,
            onSet = { d, hasTime, rem -> onSetDue(d, hasTime, rem); onDismiss() },
            onClear = request.value?.let { { onClear(request.def.id); onDismiss() } },
        )
        is PillRequest.Date -> {
            val isDeadline = request.def.kind == PropertyKind.DATE &&
                request.def.name == BuiltIns.DEADLINE_NAME
            DateSheet(
                title = request.def.name,
                initial = request.value?.vDate?.let {
                    Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
                },
                onDismiss = onDismiss,
                onSet = { picked ->
                    // The local day's midnight, as an instant.
                    val local = picked.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    if (isDeadline) onSetDeadline(local)
                    else onSet(request.def, null, null, local, null)
                },
            )
        }
        is PillRequest.Text -> {
            val isNumber = request.def.kind == PropertyKind.NUMBER
            var text by remember(request) {
                mutableStateOf(
                    if (isNumber) request.value?.vNumber?.let {
                        if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
                    }.orEmpty()
                    else request.value?.vText.orEmpty()
                )
            }
            val save = {
                if (isNumber) text.toDoubleOrNull()
                    ?.let { onSet(request.def, null, it, null, null) }
                else if (text.isNotBlank()) onSet(request.def, text.trim(), null, null, null)
                onDismiss()
            }
            YantraDialog(
                onDismiss = onDismiss,
                title = request.def.name,
                confirmLabel = "Save",
                onConfirm = save,
                extra = if (request.value != null) ({
                    WordKey("Clear", onClick = { onClear(request.def.id); onDismiss() })
                }) else null,
            ) {
                YantraField(
                    value = text,
                    onValue = { text = it },
                    placeholder = if (isNumber) "0" else "Value",
                    keyboard = if (isNumber) KeyboardType.Decimal else KeyboardType.Text,
                    onDone = save,
                )
            }
        }
    }
}

/**
 * Superlist-style always-visible properties: one pill per built-in property definition
 * (Priority, Due — the fixed set) plus the task's labels, directly on the task page. Set values
 * render filled with the value; unset render as dimmed ghost "+ Name" pills. Tapping edits in
 * place. There is no "+ Property" affordance here anymore — arbitrary custom fields are what
 * [LabelChipsRow] replaces, since a schema-creation dialog behind a lightweight-looking ghost
 * pill was the source of the old add/remove asymmetry.
 *
 * One scrolling line, not a wrapping grid, and set values come first: what the task *has* is
 * information and reads at full strength; what it *could* have is an offer and sits at
 * [GHOST_ALPHA], scrolling off under a fade. Two rows of equally-loud "+ Something" pills
 * turned the top of every task page into a form.
 */
@Composable
internal fun PropertyRow(
    defs: List<PropertyDefEntity>,
    values: Map<String, PropertyValueEntity>,
    allLabels: List<LabelEntity>,
    attachedLabels: List<LabelEntity>,
    onSet: (def: PropertyDefEntity, text: String?, number: Double?, date: Long?, bool: Boolean?) -> Unit,
    onClear: (defId: String) -> Unit,
    onDetachLabel: (LabelEntity) -> Unit,
    /**
     * Ask the page to open an editor — **this row must never open one itself**.
     *
     * The row lives in the page's header band, and the band folds the moment the keyboard comes up
     * (`collapsed || (imeVisible && !titleFocused)`). Anything remembered in here goes with it:
     * tapping into "Search or create…" raised the keyboard, the band folded, this composable left
     * composition, and the picker vanished mid-keystroke. It reads as a crash and was reported as
     * one — and the label picker was only the first of six.
     *
     * The meeting header learned this first; see the note on `collapsedExtra` in NodePageScreen.
     * **A dialog does not belong to the thing that opened it.** The page holds the request and
     * [PillDialogHost] draws it. `FoldableDialogOwnershipTest` keeps it that way.
     */
    onRequest: (PillRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    // Only dissolve the edge when there is genuinely something past it, or the last pill of a
    // row that fits would fade for no reason.
    //
    // `canScrollForward`, not `maxValue`: the latter is the row's total overflow and says nothing
    // about where you currently are in it, so the edge went on dissolving after you had scrolled
    // to the end — and, read before the row had been measured, could be wrong in both directions.
    // A cut-off chip with no fade behind it is just a chip that looks broken.
    val overflows = scroll.canScrollForward
    val (set, unset) = defs.partition { values[it.id] != null }
    Row(
        modifier = modifier
            .let { if (overflows) it.horizontalFadingEdge() else it }
            .horizontalScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Everything the task *has*, then everything it could. A label is a fact about the task
        // exactly as a due date is, and it used to be drawn after every "+ Something" offer — so a
        // task whose one property was a tag showed a row of empty offers and hid the tag past the
        // fade, the one thing on the row worth reading.
        val pill: @Composable (PropertyDefEntity) -> Unit = { def ->
            PropertyPill(
                def = def,
                value = values[def.id],
                onSet = { t, n, d, b -> onSet(def, t, n, d, b) },
                onClear = { onClear(def.id) },
                onRequest = onRequest,
            )
        }
        set.forEach { pill(it) }
        attachedLabels.forEach { label ->
            LabelChip(
                label = label,
                onClick = { onDetachLabel(label) },
                onRecolour = { onRequest(PillRequest.Recolour(label)) },
            )
        }
        unset.forEach { pill(it) }
        GhostPill(label = "+ Label", onClick = { onRequest(PillRequest.Label) })
        Spacer(Modifier.width(12.dp))
    }
}

/**
 * The one open-ended, user-extensible mechanism: freely create, attach and detach labels
 * per task, with a real delete for the label itself — no schema ceremony either way.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LabelChipsRow(
    allLabels: List<LabelEntity>,
    attached: List<LabelEntity>,
    onDetach: (LabelEntity) -> Unit,
    onAttach: (LabelEntity) -> Unit,
    onCreateAndAttach: (String, Long?) -> Unit,
    onRecolour: (LabelEntity, Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    // This row is on the property sheet, not in the page's folding band, so it may own its own
    // dialogs — nothing here leaves composition when the keyboard arrives. The band's copy of the
    // same controls (PropertyRow) may not; see PillRequest.
    var picking by remember { mutableStateOf(false) }
    var recolouring by remember { mutableStateOf<LabelEntity?>(null) }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        attached.forEach { label ->
            LabelChip(
                label = label,
                onClick = { onDetach(label) },
                onRecolour = { recolouring = label },
            )
        }
        GhostPill(label = "+ Label", onClick = { picking = true })
    }

    if (picking) {
        LabelPickerDialog(
            allLabels = allLabels,
            attachedIds = attached.map { it.id }.toSet(),
            onDismiss = { picking = false },
            onPick = { label -> onAttach(label); picking = false },
            onCreate = { name, colour -> onCreateAndAttach(name, colour); picking = false },
        )
    }

    recolouring?.let { label ->
        YantraDialog(onDismiss = { recolouring = null }, title = label.name) {
            LabelSwatchRow(
                selected = label.color,
                onPick = { onRecolour(label, it); recolouring = null },
            )
        }
    }
}

/**
 * An attached label. Tap detaches it; long-press recolours it.
 *
 * Long-press is what this app already means by "act on the thing you are touching" — it is how a
 * task is marked in progress and how a block earns its handles — so recolouring lives there rather
 * than behind a settings screen the app does not have.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LabelChip(label: LabelEntity, onClick: () -> Unit, onRecolour: (() -> Unit)? = null) {
    val s = chipStyleFor(label.color?.let { Color(it) })

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(s.bg, RoundedCornerShape(YantraRadius.key))
            .combinedClickable(onClick = onClick, onLongClick = onRecolour)
            .semantics { contentDescription = label.name }
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        // `#bug`, as the rows and the capture box write it — the hash in the label's own colour where
        // the label mark used to be, so a label looks like one thing wherever it appears.
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                withStyle(androidx.compose.ui.text.SpanStyle(color = s.dot)) { append("#") }
                append(label.name.removePrefix("#"))
            },
            fontSize = YantraType.caption, fontWeight = FontWeight.W600, color = s.text,
        )
    }

}

/** Tap an existing label to attach it, or type a new name and create it — attach/detach and
 * delete are both plain, symmetric operations, unlike the old global-property-def flow. */
/**
 * Picking or naming a label.
 *
 * **Shown by the screen, not by the row that opens it** — CALENDAR_PLAN.md §29. This row lives in
 * the page band, and the band folds itself away when the keyboard appears. A dialog composed inside
 * it therefore destroyed itself the instant you touched its own text field: the tap raised the IME,
 * the IME collapsed the band, the collapse took this row out of the composition, and the remembered
 * "a picker is open" went with it. Attaching an existing label worked, because that needs no
 * keyboard; creating a new one was impossible, because it needs nothing else.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LabelPickerDialog(
    allLabels: List<LabelEntity>,
    attachedIds: Set<String>,
    onDismiss: () -> Unit,
    onPick: (LabelEntity) -> Unit,
    onCreate: (String, Long?) -> Unit,
    /**
     * Removes a label from the workspace entirely, rather than from this one task.
     *
     * Offered here because this list is the only place every label is visible at once, and a
     * registry you can only add to is one that fills up with typos and one-offs. Null where the
     * caller has no way to do it, in which case no delete is drawn at all.
     */
    onDelete: ((LabelEntity) -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    // Seeded from the name so a new tag is never colourless and two new tags rarely collide;
    // touching a swatch pins it, after which typing on does not move it back.
    var picked by remember { mutableStateOf<Long?>(null) }
    var pinned by remember { mutableStateOf(false) }
    val matches = remember(query, allLabels, attachedIds) {
        allLabels.filter { it.id !in attachedIds && it.name.contains(LabelCanon.wordFor(query), ignoreCase = true) }
    }
    // What typing would make, which is a single word — see LabelCanon.wordFor. Everything below
    // that decides whether a tag already exists or what to offer asks about this, not the raw text:
    // "work trips" is the tag `work-trips`, and comparing the raw text would offer to create a tag
    // that is already there.
    val word = remember(query) { LabelCanon.wordFor(query) }
    val exactMatch = remember(word, allLabels) {
        word.isNotEmpty() && allLabels.any { LabelCanon.key(it.name) == LabelCanon.key(word) }
    }
    // A tag already on this task is filtered out of the list, so typing its exact name used to leave
    // the box with no matches and no way to create one — an empty dialog with no explanation.
    val alreadyOn = remember(word, allLabels, attachedIds) {
        exactMatch && allLabels.any { it.id in attachedIds && LabelCanon.key(it.name) == LabelCanon.key(word) }
    }
    YantraDialog(onDismiss = onDismiss, title = "Add label") {
        YantraField(value = query, onValue = { query = it }, placeholder = "Search or create…")
        Column {
            // The labels as the chips they become on the task — one look for a label everywhere —
            // wrapping, and scrolling inside a bounded height. They were a column of plain lines,
            // a dot and a bare name, and a workspace's dozen labels ran the list off the bottom of
            // the dialog, taking Cancel and the delete hint with them (yantra-tasks, 2026-12-22).
            if (matches.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    matches.forEach { label ->
                        // Hold to delete, not a cross on every chip. A row of crosses read as the
                        // labels already on the task, waiting to be taken off — and made "delete
                        // this label everywhere" a near-miss of "use it". The delete still asks.
                        LabelChip(
                            label = label,
                            onClick = { onPick(label) },
                            onRecolour = onDelete?.let { delete -> { delete(label) } },
                        )
                    }
                }
            }
            if (onDelete != null && matches.isNotEmpty() && query.isEmpty()) {
                Note(
                    "Hold a label to delete it",
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
            if (alreadyOn) {
                Note(
                    "\"$word\" is already on this task",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                )
            }
            if (word.isNotEmpty() && !exactMatch) {
                // What creating would give it unasked (Repos.getOrCreate): the colour fewest labels wear.
                val colour = if (pinned) picked else remember(word, allLabels) {
                    LabelPalette.freshFor(word, LabelCanon.distinct(allLabels).map { it.color })
                }
                LabelSwatchRow(
                    selected = colour,
                    onPick = { picked = it; pinned = true },
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                )
                Line(
                    title = "Create \"$word\"",
                    strong = true,
                    onClick = { onCreate(word, colour) },
                    inset = 0.dp,
                    leadWidth = 22.dp,
                    lead = { YantraIcon(YantraMark.Add, size = YantraIcons.Small, tint = Yantra.colors.textSecondary) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PropertyPill(
    def: PropertyDefEntity,
    value: PropertyValueEntity?,
    onSet: (text: String?, number: Double?, date: Long?, bool: Boolean?) -> Unit,
    onClear: () -> Unit,
    /** Every editor this pill offers is drawn by the page — see [PillRequest]. */
    onRequest: (PillRequest) -> Unit,
) {
    // The menu may stay. It is a dropdown anchored to this pill, it raises no keyboard, and a menu
    // that closes when its anchor folds away is a menu behaving correctly — unlike a dialog, which
    // is a window of its own and has no business tracking the life of the chip that opened it.
    var menu by remember { mutableStateOf(false) }
    val isDue = def.kind == PropertyKind.DATE && def.name == BuiltIns.DUE_NAME
    val isDeadline = def.kind == PropertyKind.DATE && def.name == BuiltIns.DEADLINE_NAME
    // By id, not by name. A workspace scaffolded by an older build could carry a def called
    // "Assignee" that is not this one, and the id is the thing that travels between devices.
    val isAssignee = def.id == BuiltIns.ASSIGNEE_DEF_ID

    // The page's own chip, and the only one that needs the roster passed in by hand — the row
    // chips get it from the view model. Same predicate either way, so a task cannot read as
    // assignable on its own page and unreachable one screen up.
    val people = LocalPeople.current.people
    val chip = value?.let { v ->
        chipFor(def, v) { _, login ->
            people.any { it.login.equals(login, ignoreCase = true) && it.onRepo == false }
        }
    }

    Box {
        val onClick: () -> Unit = {
            when {
                isAssignee -> onRequest(PillRequest.Assignee(def, value))
                def.kind == PropertyKind.SELECT -> menu = true
                isDue -> if (value?.vDate != null) menu = true else onRequest(PillRequest.Due(def, value))
                def.kind == PropertyKind.DATE ->
                    if (value?.vDate != null) menu = true else onRequest(PillRequest.Date(def, value))
                def.kind == PropertyKind.CHECKBOX ->
                    if (value?.vBool == true) onClear() else onSet(null, null, null, true)
                else -> onRequest(PillRequest.Text(def, value))
            }
        }

        if (chip != null) {
            // chipStyleFor(chip), not chip.color: a set Due that has gone past reads red here
            // too, so the page header and the row chips can never disagree about urgency.
            val s = chipStyleFor(chip)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(s.bg, RoundedCornerShape(YantraRadius.key))
                    .clickable(onClick = onClick)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                if (chip.mark != null) {
                    YantraIcon(chip.mark, size = YantraIcons.Small, tint = s.dot)
                } else {
                    Box(Modifier.size(6.dp).background(s.dot, androidx.compose.foundation.shape.CircleShape))
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    // A login already reads as a person, and "Assignee · @batunii" says the same
                    // thing twice in a row that has no room to. Every other field needs its name
                    // because "· High" alone means nothing.
                    if (isAssignee) chip.label else "${def.name} · ${chip.label}",
                    fontSize = YantraType.caption,
                    fontWeight = FontWeight.W600,
                    color = s.text,
                )
            }
        } else {
            GhostPill(label = "+ ${def.name}", onClick = onClick)
        }

        // ---- inline editors ----
        YantraMenu(expanded = menu, onDismiss = { menu = false }) {
            when {
                isDue -> {
                    YantraMenuItem(
                        text = "Change…",
                        onClick = { menu = false; onRequest(PillRequest.Due(def, value)) },
                    )
                    YantraMenuItem(text = "Clear", quiet = true, onClick = { menu = false; onClear() })
                }
                else -> when (def.kind) {
                PropertyKind.SELECT -> {
                    selectConfig(def).options.forEach { option ->
                        YantraMenuItem(
                            text = option.name,
                            selected = value?.vText == option.name,
                            lead = {
                                val c = selectOptionColor(def, option.name) ?: Yantra.colors.textDim
                                Box(
                                    Modifier
                                        .size(9.dp)
                                        .background(c, CircleShape)
                                )
                            },
                            onClick = { menu = false; onSet(option.name, null, null, null) },
                        )
                    }
                    if (value?.vText != null) {
                        YantraMenuItem(text = "Clear", quiet = true, onClick = { menu = false; onClear() })
                    }
                }
                PropertyKind.DATE -> {
                    YantraMenuItem(
                        text = "Change date…",
                        onClick = { menu = false; onRequest(PillRequest.Date(def, value)) },
                    )
                    YantraMenuItem(text = "Clear", quiet = true, onClick = { menu = false; onClear() })
                }
                else -> Unit
                }
            }
        }
    }

}

/**
 * An offer, not a fact: "+ Due", "+ Label". The raised surface at a pill's size, in the quiet ink —
 * findable without competing with what the task has. It had a dashed outline; nothing has one.
 */
@Composable
private fun GhostPill(label: String, onClick: () -> Unit) {
    NeutralChip(text = label, onClick = onClick, compact = true, quiet = true)
}
