package ie.shoonya.yantra.widget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.App
import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.db.PropertyDefEntity
import ie.shoonya.yantra.data.people.assignableLogins
import ie.shoonya.yantra.data.repo.SelectOption
import ie.shoonya.yantra.ui.components.rememberCaptureHighlight
import kotlinx.coroutines.flow.map
import ie.shoonya.yantra.ui.components.selectConfig
import ie.shoonya.yantra.ui.theme.SuperTasksTheme
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.loadThemeController
import kotlinx.coroutines.launch
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

/**
 * Instant capture from the quick-add widget: translucent dialog-style activity, keyboard up
 * immediately, one save into the Inbox, gone. Deliberately not MainActivity — no splash, no
 * nav stack, nothing left in recents (manifest: noHistory + excludeFromRecents + translucent).
 *
 * Capture, not a form. The old sheet led with a title ("Add to Inbox") and framed a bordered
 * field with an Add button — three pieces of chrome around one line of typing. Now the line of
 * typing *is* the sheet, the destination is stated as a chip instead of a heading, and the
 * chips let a task arrive already dated and flagged so it doesn't need a second visit in the app.
 */
class QuickAddActivity : ComponentActivity() {

    companion object {
        const val EXTRA_TARGET_NODE = "ie.shoonya.yantra.widget.TARGET_NODE"
        const val EXTRA_TARGET_IS_SMART = "ie.shoonya.yantra.widget.TARGET_IS_SMART"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as App).container
        val theme = loadThemeController(this)
        val targetNode = intent.getStringExtra(EXTRA_TARGET_NODE)
        val targetIsSmart = intent.getBooleanExtra(EXTRA_TARGET_IS_SMART, false)
        val target = QuickAddTarget.of(targetNode, targetIsSmart)
        // Every route reads the line as typing — see [file]. A target that has since been deleted
        // answers null and the line goes to the Inbox instead of being lost.
        val capture = object : QuickAddCapture {
            override suspend fun intoInbox(text: String) =
                container.nodes.captureTask(null, text, container.labels, container.properties, container.people)

            override suspend fun intoList(listId: String, text: String) =
                container.nodes.byId(listId)?.let {
                    container.nodes.captureTask(listId, text, container.labels, container.properties, container.people)
                }

            override suspend fun intoSmartList(smartListId: String, text: String) =
                container.smartLists.defById(smartListId)?.let { def ->
                    container.nodes.captureIntoSmartList(
                        def, text, container.smartLists, container.labels, container.properties, container.people,
                    )
                }
        }

        fun save(title: String, dueToday: Boolean, priority: String?, priorityDef: PropertyDefEntity?) {
            val trimmed = title.trim()
            if (trimmed.isNotEmpty()) {
                // appScope: outlives this activity, which finishes immediately.
                container.appScope.launch {
                    val newId: String? = capture.file(target, trimmed)
                    if (newId != null) {
                        // Applied after creation so a smart list's own apply-on-create values
                        // land first and an explicit chip choice wins over them.
                        if (dueToday) {
                            container.properties.setDue(
                                newId, System.currentTimeMillis(),
                                hasTime = false, reminderOffsets = emptyList(),
                            )
                        }
                        if (priority != null && priorityDef != null) {
                            container.properties.setValue(newId, priorityDef.id, text = priority)
                        }
                    }
                    WidgetRefresh.refreshListWidgets(applicationContext)
                }
            }
            finish()
        }

        setContent {
            SuperTasksTheme(mode = theme.mode) {
                val y = Yantra.colors
                var text by remember { mutableStateOf("") }
                var dueToday by remember { mutableStateOf(false) }
                var priority by remember { mutableStateOf<String?>(null) }
                var priorityDef by remember { mutableStateOf<PropertyDefEntity?>(null) }
                var priorityOptions by remember { mutableStateOf<List<SelectOption>>(emptyList()) }
                // Where the task will actually land — resolved, not assumed. The widget's own
                // title is not the destination: tapping + on a *Today* widget files the task in
                // that smart list's home list (Inbox), so labelling the chip "Today" would name
                // the button you pressed instead of the place the task goes.
                var destination by remember { mutableStateOf("Inbox") }
                val focus = remember { FocusRequester() }
                // What the line is read against, so what it tints is what the commit will do. The
                // same four inputs the app's capture bar hands the same highlighter: nothing the
                // grammar understands may leave the title without the field having said so first.
                val allLabels by remember { container.labels.all() }.collectAsState(initial = emptyList())
                val listNames by remember {
                    container.nodes.allLists().map { rows ->
                        rows.filter { it.type == NodeType.LIST }.mapNotNull { it.title }
                    }
                }.collectAsState(initial = emptyList())
                var people by remember { mutableStateOf<List<String>>(emptyList()) }
                LaunchedEffect(Unit) {
                    people = assignableLogins(
                        personal = container.people.loginsFor(""),
                        shared = container.openWorkspaces()
                            .filter { it.id.isNotEmpty() }
                            .map { container.people.loginsFor(it.id) },
                    )
                }
                var linkIds by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
                LaunchedEffect(text) { linkIds = container.nodes.linkIdsFor(text) }
                val highlight = rememberCaptureHighlight(allLabels, listNames, people, linkIds)
                LaunchedEffect(Unit) { focus.requestFocus() }
                LaunchedEffect(Unit) {
                    val resolved = when {
                        targetNode == null -> null
                        targetIsSmart -> container.smartLists.defById(targetNode)
                            ?.homeParentId?.let { container.nodes.byId(it)?.title }
                        else -> container.nodes.byId(targetNode)?.title
                    }
                    destination = resolved?.takeIf { it.isNotBlank() } ?: "Inbox"
                }
                LaunchedEffect(Unit) {
                    val def = container.properties.builtInDefsOnce()
                        .firstOrNull { it.name.equals(BuiltIns.PRIORITY_NAME, ignoreCase = true) }
                    priorityDef = def
                    priorityOptions = def?.let { selectConfig(it).options }.orEmpty()
                }
                val send = { save(text, dueToday, priority, priorityDef) }
                val pickedColor = priority
                    ?.let { name -> priorityOptions.firstOrNull { it.name == name }?.color?.let { Color(it) } }

                Box(
                    Modifier.fillMaxSize().imePadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(20.dp)
                            // A sheet: its fill and corner, no outline (design-system C10).
                            .background(y.cardBg, RoundedCornerShape(YantraRadius.sheet))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        BasicTextField(
                            value = text,
                            onValueChange = { text = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                color = y.textPrimary,
                                fontSize = YantraType.card,
                                fontWeight = FontWeight.W500,
                            ),
                            cursorBrush = SolidColor(y.accent),
                            // A date or tag typed here leaves the title, so say so as it is typed.
                            visualTransformation = highlight,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { send() }),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (text.isEmpty()) {
                                        Text(
                                            "What needs doing?",
                                            fontSize = YantraType.card,
                                            fontWeight = FontWeight.W500,
                                            color = y.textMuted,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // The chips share what the send key leaves them, rather than being
                            // measured first: a long list name used to wrap its chip onto two lines
                            // and squeeze the send key to nothing.
                            Row(
                                Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CaptureChip(
                                    mark = YantraMark.Calendar,
                                    label = "Today",
                                    on = dueToday,
                                    onClick = { dueToday = !dueToday },
                                )
                                if (priorityOptions.isNotEmpty()) {
                                    CaptureChip(
                                        mark = YantraMark.Priority,
                                        label = priority ?: "Priority",
                                        on = priority != null,
                                        onColor = pickedColor,
                                        // Cycles the options and back off — a menu for three values
                                        // costs more taps than it saves at capture speed.
                                        onClick = {
                                            val i = priorityOptions.indexOfFirst { it.name == priority }
                                            priority = priorityOptions.getOrNull(i + 1)?.name
                                        },
                                    )
                                }
                                // The destination, stated rather than titled. Not a picker — the
                                // widget you tapped already chose the list — so it is styled as
                                // information, not as a control that happens to be disabled.
                                CaptureChip(
                                    mark = YantraMark.List,
                                    label = destination,
                                    on = false,
                                    readOnly = true,
                                    // The one chip whose label is the user's, so the one that gives.
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            // Drawn at 38dp, pressed at 48: the sheet's one control should not be
                            // the smallest thing on it to hit.
                            Box(
                                Modifier
                                    .size(48.dp)
                                    .clickable(onClick = send),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    Modifier
                                        .size(38.dp)
                                        .background(
                                            if (text.isBlank()) y.neutralChipBg else y.accentFill,
                                            // A key: a circle at this size (design-system C10).
                                            androidx.compose.foundation.shape.CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    YantraIcon(
                                        YantraMark.Send,
                                        contentDescription = "Add task",
                                        tint = if (text.isBlank()) y.textDim else y.accent,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Capture-sheet chip. Reuses the in-app pill language so the widget doesn't look like an app of its own. */
@Composable
private fun CaptureChip(
    mark: YantraMark,
    label: String,
    on: Boolean,
    onClick: (() -> Unit)? = null,
    onColor: Color? = null,
    readOnly: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val y = Yantra.colors
    // A read-only chip is a statement, so it reads at the same strength as an untoggled control
    // rather than being dimmed — dimming would say "disabled", which invites a tap that does
    // nothing. Only its icon steps back, to mark it as not-a-button.
    val tint = if (on) onColor ?: y.accent else y.textSecondary
    Row(
        modifier
            // A chip is pressed, so a capsule — the shape law, as SelectChip now draws it
            // (design-system C10).
            .background(
                if (on) (onColor ?: y.accent).copy(alpha = 0.14f) else y.neutralChipBg,
                RoundedCornerShape(YantraRadius.key),
            )
            // A chip is a switch, not a stop on the way through the form: taking focus would pull
            // the caret out of the field it sits under.
            .focusProperties { canFocus = false }
            .let { if (onClick != null && !readOnly) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        YantraIcon(
            mark,
            size = YantraIcons.Small,
            tint = if (readOnly) y.textDim else tint,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            fontSize = YantraType.section,
            fontWeight = FontWeight.W600,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
