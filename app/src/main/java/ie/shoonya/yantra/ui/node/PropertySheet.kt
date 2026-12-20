package ie.shoonya.yantra.ui.node

import ie.shoonya.yantra.ui.format.Dates
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import ie.shoonya.yantra.ui.components.SectionLabel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.db.PropertyDefEntity
import ie.shoonya.yantra.data.db.PropertyKind
import ie.shoonya.yantra.data.db.PropertyValueEntity
import ie.shoonya.yantra.ui.components.ButtonTone
import ie.shoonya.yantra.ui.components.DueSheet
import ie.shoonya.yantra.ui.components.DateSheet
import ie.shoonya.yantra.ui.components.WordKey
import ie.shoonya.yantra.ui.components.YantraField
import ie.shoonya.yantra.ui.components.YantraSheet
import ie.shoonya.yantra.ui.components.YantraSwitch
import androidx.compose.ui.text.input.KeyboardType
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.components.SelectChip
import ie.shoonya.yantra.ui.components.YantraButton
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraDisplay
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.components.selectConfig
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi

/**
 * Bottom sheet editing one node's built-in properties (Priority/Due) plus its labels.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PropertySheet(
    vm: NodePageViewModel,
    targetId: String,
    onDismiss: () -> Unit,
) {
    val defs by vm.defs.collectAsStateWithLifecycle()
    val values by remember(targetId) {
        vm.valuesFor(targetId).map { list -> list.associateBy { it.defId } }
    }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val allLabels by vm.allLabels.collectAsStateWithLifecycle()
    val attachedLabels by remember(targetId) { vm.labelsFor(targetId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    YantraSheet(onDismiss = onDismiss, title = "Properties", scrollable = true, spacing = 14.dp) {
            defs.forEach { def ->
                PropertyEditor(
                    def = def,
                    value = values[def.id],
                    onSet = { text, number, date, bool ->
                        vm.setProperty(targetId, def, text, number, date, bool)
                    },
                    onSetDue = { d, hasTime, remMin -> vm.setDue(targetId, d, hasTime, remMin) },
                    onSetDeadline = { d -> vm.setDeadline(targetId, d) },
                    onClear = { vm.clearProperty(targetId, def.id) },
                )
            }

            // Space and a label say a new group starts; a rule across the sheet said it twice.
            Spacer(Modifier.height(8.dp))
            SectionLabel("Labels")
            LabelChipsRow(
                allLabels = allLabels,
                attached = attachedLabels,
                onDetach = { label -> vm.detachLabel(targetId, label.id) },
                onAttach = { label -> vm.attachLabel(targetId, label.id) },
                onCreateAndAttach = { name, colour -> vm.createAndAttachLabel(targetId, name, colour) },
                onRecolour = { label, colour -> vm.setLabelColor(label.id, colour) },
            )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PropertyEditor(
    def: PropertyDefEntity,
    value: PropertyValueEntity?,
    onSet: (text: String?, number: Double?, date: Long?, bool: Boolean?) -> Unit,
    onSetDue: (dateMillis: Long, hasTime: Boolean, reminders: List<Int>) -> Unit,
    onSetDeadline: (dateMillis: Long) -> Unit,
    onClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel(def.name)
        // Assignee before the kind switch, exactly as in the pill row. It is stored as text and the
        // text branch would give it a free-typing field — which is the escape hatch, not the
        // affordance: a login typed one character wrong assigns the task to nobody and no layer of
        // this app is in a position to notice.
        if (def.id == BuiltIns.ASSIGNEE_DEF_ID) {
            AssigneeButton(current = value?.vText, onPick = { onSet(it, null, null, null) }, onClear = onClear)
            return@Column
        }
        when (def.kind) {
            PropertyKind.SELECT -> {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    selectConfig(def).options.forEach { option ->
                        val selected = value?.vText == option.name
                        SelectChip(
                            label = option.name,
                            selected = selected,
                            onClick = { if (selected) onClear() else onSet(option.name, null, null, null) },
                        )
                    }
                }
            }
            PropertyKind.DATE -> {
                var showPicker by remember { mutableStateOf(false) }
                val isDue = def.name == BuiltIns.DUE_NAME
                val isDeadline = def.name == BuiltIns.DEADLINE_NAME
                Row(verticalAlignment = Alignment.CenterVertically) {
                    YantraButton(
                        label = value?.vDate?.let {
                            if (isDue && value.vBool == true) Dates.labelWithTime(it) else Dates.label(it)
                        } ?: "Set date",
                        onClick = { showPicker = true },
                        tone = ButtonTone.Quiet,
                    )
                    if (value?.vDate != null) {
                        Spacer(Modifier.width(8.dp))
                        WordKey("Clear", onClick = onClear)
                    }
                }
                if (showPicker && isDue) {
                    DueSheet(
                        initialDateMillis = value?.vDate,
                        initialHasTime = value?.vBool == true,
                        initialReminders = ie.shoonya.yantra.data.format.Reminders.parse(value?.vReminders),
                        onDismiss = { showPicker = false },
                        onSet = onSetDue,
                        onClear = value?.let { { onClear() } },
                    )
                } else if (showPicker) {
                    DateSheet(
                        title = def.name,
                        initial = value?.vDate?.let {
                            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
                        },
                        onDismiss = { showPicker = false },
                        onSet = { picked ->
                            val local = picked.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                            if (isDeadline) onSetDeadline(local) else onSet(null, null, local, null)
                        },
                    )
                }
            }
            PropertyKind.CHECKBOX -> {
                YantraSwitch(
                    checked = value?.vBool == true,
                    onCheckedChange = { onSet(null, null, null, it) },
                )
            }
            PropertyKind.NUMBER -> {
                var text by remember(value?.vNumber) {
                    mutableStateOf(value?.vNumber?.let {
                        if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
                    }.orEmpty())
                }
                YantraField(
                    value = text,
                    onValue = { t ->
                        text = t
                        t.toDoubleOrNull()?.let { onSet(null, it, null, null) }
                        if (t.isBlank()) onClear()
                    },
                    placeholder = "0",
                    keyboard = KeyboardType.Decimal,
                )
            }
            else -> {
                var text by remember(def.id) { mutableStateOf(value?.vText.orEmpty()) }
                YantraField(
                    value = text,
                    onValue = { t ->
                        text = t
                        if (t.isBlank()) onClear() else onSet(t, null, null, null)
                    },
                    placeholder = "Value",
                )
            }
        }
    }
}

/**
 * The assignee, as a line in a sheet of lines.
 *
 * A button that opens [AssigneeSheet] rather than the sheet's contents inlined here: this sheet is
 * a list of every property at once, and a searchable list of people unfolding inside one row of it
 * would push everything below off the screen.
 */
@Composable
private fun AssigneeButton(current: String?, onPick: (String) -> Unit, onClear: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val source = LocalPeople.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        YantraButton(
            label = current?.let { "@$it" } ?: "Assign to someone",
            onClick = { open = true },
            tone = ButtonTone.Quiet,
        )
        if (current != null) {
            Spacer(Modifier.width(8.dp))
            WordKey("Clear", onClick = onClear)
        }
    }
    if (open) {
        AssigneeSheet(
            current = current,
            people = source.people,
            onRefresh = source.onRefresh,
            refreshing = source.refreshing,
            refreshNote = source.note,
            onPick = { onPick(it); open = false },
            onClear = { onClear(); open = false },
            onDismiss = { open = false },
        )
    }
}
