package ie.shoonya.yantra.ui.debug

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.ui.components.AddKey
import ie.shoonya.yantra.ui.components.AppIconMark
import ie.shoonya.yantra.ui.components.AppMark
import ie.shoonya.yantra.ui.components.BarKey
import ie.shoonya.yantra.ui.components.BarTitle
import ie.shoonya.yantra.ui.components.ButtonTone
import ie.shoonya.yantra.ui.components.ChipData
import ie.shoonya.yantra.ui.components.ChipSize
import ie.shoonya.yantra.ui.components.ChipStatus
import ie.shoonya.yantra.ui.components.ComposedEmpty
import ie.shoonya.yantra.ui.components.ConfirmDialog
import ie.shoonya.yantra.ui.components.DateSheet
import ie.shoonya.yantra.ui.components.DayCell
import ie.shoonya.yantra.ui.components.DueSheet
import ie.shoonya.yantra.ui.components.FocusCount
import ie.shoonya.yantra.ui.components.Heading
import ie.shoonya.yantra.ui.components.InkStrike
import ie.shoonya.yantra.ui.components.InlineStyle
import ie.shoonya.yantra.ui.components.LabelSwatchRow
import ie.shoonya.yantra.ui.components.LargeTitle
import ie.shoonya.yantra.ui.components.Line
import ie.shoonya.yantra.ui.components.ListGlyph
import ie.shoonya.yantra.ui.components.LocalCompletionTempo
import ie.shoonya.yantra.ui.components.LocalYantraHaptics
import ie.shoonya.yantra.ui.components.NavCircle
import ie.shoonya.yantra.ui.components.NeutralChip
import ie.shoonya.yantra.ui.components.Note
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.PageHeader
import ie.shoonya.yantra.ui.components.PropertyChip
import ie.shoonya.yantra.ui.components.QuickAddBar
import ie.shoonya.yantra.ui.components.RunningGlyph
import ie.shoonya.yantra.ui.components.ScreenTitle
import ie.shoonya.yantra.ui.components.SectionHead
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.components.SelectChip
import ie.shoonya.yantra.ui.components.SheetActions
import ie.shoonya.yantra.ui.components.Stat
import ie.shoonya.yantra.ui.components.Swatch
import ie.shoonya.yantra.ui.components.SwitchLine
import ie.shoonya.yantra.ui.components.TaskState
import ie.shoonya.yantra.ui.components.TextFieldDialog
import ie.shoonya.yantra.ui.components.TopBar
import ie.shoonya.yantra.ui.components.WhereMark
import ie.shoonya.yantra.ui.components.WordKey
import ie.shoonya.yantra.ui.components.WordTabs
import ie.shoonya.yantra.ui.components.WorkspaceDot
import ie.shoonya.yantra.ui.components.YantraButton
import ie.shoonya.yantra.ui.components.YantraCheckbox
import ie.shoonya.yantra.ui.components.YantraDatePicker
import ie.shoonya.yantra.ui.components.YantraDialog
import ie.shoonya.yantra.ui.components.YantraField
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.components.YantraInk
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.YantraMenu
import ie.shoonya.yantra.ui.components.YantraMenuItem
import ie.shoonya.yantra.ui.components.YantraSheet
import ie.shoonya.yantra.ui.components.YantraSwitch
import ie.shoonya.yantra.ui.components.YantraTimePicker
import ie.shoonya.yantra.ui.components.highlighterInk
import ie.shoonya.yantra.ui.components.inlineAnnotated
import ie.shoonya.yantra.ui.components.inlineMarks
import ie.shoonya.yantra.ui.components.rememberPulse
import ie.shoonya.yantra.ui.components.rememberTitleScroll
import ie.shoonya.yantra.ui.components.risesIn
import ie.shoonya.yantra.ui.components.spine
import ie.shoonya.yantra.ui.theme.AccentColor
import ie.shoonya.yantra.ui.theme.IconStyle
import ie.shoonya.yantra.ui.theme.LocalThemeController
import ie.shoonya.yantra.ui.theme.MonoBanner
import ie.shoonya.yantra.ui.theme.MonoBreadcrumb
import ie.shoonya.yantra.ui.theme.MonoLarge
import ie.shoonya.yantra.ui.theme.SuperTasksTheme
import ie.shoonya.yantra.ui.theme.ThemeMode
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraColors
import ie.shoonya.yantra.ui.theme.YantraDisplay
import ie.shoonya.yantra.ui.theme.YantraRadius
import ie.shoonya.yantra.ui.theme.YantraSpace
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.resolve
import java.time.LocalDate
import java.time.LocalTime

/*
 * The design system, drawn by its own parts — docs/design-system.md as a screen.
 *
 * Debug and fast builds only: Settings shows the way in when [isCatalogueBuild]. Every token and
 * component is rendered with the real composable (no copies), one part after another on one
 * scrolling page so each can be screenshotted on the phone in turn.
 *
 * The mode and accent at the top are a preview: they wrap this page in its own theme and are never
 * written to preferences.
 */

/** Debug builds and the "fast" build type — the ones a person tests on. */
fun isCatalogueBuild(): Boolean =
    ie.shoonya.yantra.BuildConfig.DEBUG || ie.shoonya.yantra.BuildConfig.BUILD_TYPE == "fast"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesignCatalogueScreen(nav: NavHostController) {
    val controller = LocalThemeController.current
    // 0 = whatever the app is set to, then a forced light or dark preview.
    var modeIx by remember { mutableIntStateOf(0) }
    var accent by remember { mutableStateOf(controller.accent) }
    val systemDark = isSystemInDarkTheme()
    val mode = when (modeIx) {
        1 -> ThemeMode.LIGHT
        2 -> ThemeMode.DARK
        else -> controller.mode.resolve(systemDark)
    }
    SuperTasksTheme(mode = mode, accent = accent, iconStyle = controller.iconStyle) {
        val y = Yantra.colors
        Column(Modifier.fillMaxSize().background(y.page).statusBarsPadding()) {
            val scroll = rememberScrollState()
            val titleScroll = rememberTitleScroll(scroll)
            PageHeader("Design system", onBack = { nav.popBackStack() }, collapsed = titleScroll.past, largeTitle = false)
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(scroll)
                    .navigationBarsPadding()
                    .padding(bottom = YantraSpace.part),
            ) {
                Column(Modifier.padding(horizontal = PAGE_MARGIN)) {
                    LargeTitle("Design system", titleScroll, note = "catalogue")
                    WordTabs(listOf("App", "Light", "Dark"), modeIx, { modeIx = it })
                    Spacer(Modifier.height(YantraSpace.s))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(YantraSpace.s),
                        verticalArrangement = Arrangement.spacedBy(YantraSpace.s),
                    ) {
                        AccentColor.entries.forEach { a ->
                            SelectChip(a.label, selected = a == accent) { accent = a }
                        }
                    }
                    Note("Preview only: nothing here is saved.", Modifier.padding(top = YantraSpace.s))
                }
                ColourPart()
                TypePart()
                SpacePart()
                RadiusPart()
                IconPart()
                ButtonPart()
                ChipPart()
                HeadingPart()
                RowPart()
                TaskPart()
                DayPart()
                FieldPart()
                SwitchPart()
                SwatchPart()
                FloatingPart()
                PickerPart()
                ChromePart()
                EmptyPart()
                InlinePart()
                MotionPart()
                MarkPart()
            }
        }
    }
}

// ---- Scaffolding for the page ---------------------------------------------------------------

@Composable
private fun Part(title: String, file: String, content: @Composable () -> Unit) {
    val y = Yantra.colors
    Column(Modifier.fillMaxWidth().padding(top = YantraSpace.part)) {
        Column(Modifier.padding(horizontal = PAGE_MARGIN)) {
            Heading(title, large = true)
            Text(file, fontSize = YantraType.caption, color = y.textDim)
            Spacer(Modifier.height(YantraSpace.l))
        }
        content()
    }
}

/** A part's content inset the page margin, for anything that is not a full-width row. */
@Composable
private fun Inset(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = PAGE_MARGIN),
        verticalArrangement = Arrangement.spacedBy(YantraSpace.m),
    ) { content() }
}

@Composable
private fun Caption(text: String) {
    Text(text, fontSize = YantraType.caption, color = Yantra.colors.textDim, fontWeight = FontWeight.W600)
}

@Composable
private fun Labelled(label: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(YantraSpace.xs)) {
        content()
        Caption(label)
    }
}

private fun hex(c: Color): String {
    val argb = c.toArgb()
    val a = (argb ushr 24) and 0xFF
    val rgb = String.format("%06X", argb and 0xFFFFFF)
    return if (a == 0xFF) "#$rgb" else "#$rgb @ ${a * 100 / 255}%"
}

private fun label(i: Int, dark: Boolean) = Color(LabelPalette.display(LabelPalette.swatches[i].light, dark))

// ---- Colour ---------------------------------------------------------------------------------

private fun roles(y: YantraColors): List<Pair<String, Color>> = listOf(
    "page" to y.page, "cardBg / band (surface)" to y.cardBg, "tileWarm (raised)" to y.tileWarm,
    "tileWarm2" to y.tileWarm2, "railBg" to y.railBg, "secondaryButton" to y.secondaryButton,
    "hairline" to y.hairline, "tileBorder" to y.tileBorder,
    "textPrimary" to y.textPrimary, "textSecondary" to y.textSecondary, "textMuted" to y.textMuted,
    "textDim" to y.textDim, "checkOutline (frame)" to y.checkOutline,
    "accent / accentText" to y.accent, "accentFill" to y.accentFill, "accentChipBg" to y.accentChipBg,
    "accentBorder" to y.accentBorder, "startedWash" to y.startedWash, "dueChipBg" to y.dueChipBg,
    "onAccent" to y.onAccent, "neutralChipBg" to y.neutralChipBg,
    "overdue (crimson)" to y.overdue, "overdueChipBg" to y.overdueChipBg,
    "warning (amber)" to y.warning, "warningChipBg" to y.warningChipBg,
    "success (= accent)" to y.success, "successChipBg" to y.successChipBg,
    "inkPaper" to y.inkPaper, "inkPageSep" to y.inkPageSep,
    "keyTile" to y.keyTile, "keyPlus" to y.keyPlus, "keyEdge" to y.keyEdge,
)

@Composable
private fun ColourRow(name: String, c: Color) {
    val y = Yantra.colors
    Row(Modifier.fillMaxWidth().padding(vertical = YantraSpace.xs), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).background(c, RoundedCornerShape(YantraRadius.tiny)))
        Spacer(Modifier.width(YantraSpace.m))
        Text(name, fontSize = YantraType.label, fontWeight = FontWeight.W600, color = y.textPrimary, modifier = Modifier.weight(1f))
        Text(hex(c), fontSize = YantraType.meta, color = y.textMuted)
    }
}

@Composable
private fun ColourPart() = Part("Colour", "theme/YantraColors.kt · AccentColor.kt · components/YantraGlyph.kt · data/label/LabelPalette.kt") {
    val y = Yantra.colors
    Inset {
        SectionLabel("Roles, this theme")
        Column { roles(y).forEach { (n, c) -> ColourRow(n, c) } }
        SectionLabel("Accents: ink light, ink dark, tile, glow")
        AccentColor.entries.forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(YantraSpace.s)) {
                Text("${a.label} · ${a.name}", fontSize = YantraType.label, color = y.textPrimary, modifier = Modifier.width(128.dp))
                listOf(a.ink(false), a.ink(true), a.tile, a.glow).forEach {
                    Box(Modifier.size(32.dp).background(it, RoundedCornerShape(YantraRadius.tiny)))
                }
            }
        }
        SectionLabel("Fixed inks: the world, task rows only")
        ColourRow("crimson light", YantraInk.crimsonLight)
        ColourRow("crimson dark", YantraInk.crimsonDark)
        ColourRow("amber light", YantraInk.amberLight)
        ColourRow("amber dark", YantraInk.amberDark)
        ColourRow("neutral (frame)", YantraInk.neutral(y.isDark))
        SectionLabel("Label palette, as shown in this theme")
        LabelPalette.swatches.forEachIndexed { i, s -> ColourRow(s.name, label(i, y.isDark)) }
        SectionLabel("Highlighter")
        ColourRow("highlighterInk", highlighterInk(y))
    }
}

// ---- Type -----------------------------------------------------------------------------------

@Composable
private fun TypePart() = Part("Type", "theme/Theme.kt: YantraType, AppTypography, MonoLarge / MonoBanner / MonoBreadcrumb") {
    val y = Yantra.colors
    Inset {
        SectionLabel("YantraType: size tokens")
        val sizes: List<Triple<String, TextUnit, FontWeight>> = listOf(
            Triple("wordmark 46 (splash only)", YantraType.wordmark, FontWeight.W700),
            Triple("hero 32 (ScreenTitle)", YantraType.hero, FontWeight.W800),
            Triple("screen 24 (Heading large, Stat)", YantraType.screen, FontWeight.W800),
            Triple("title 22", YantraType.title, FontWeight.W700),
            Triple("sheetTitle 19", YantraType.sheetTitle, FontWeight.W700),
            Triple("card 15.5", YantraType.card, FontWeight.W700),
            Triple("row 15", YantraType.row, FontWeight.W500),
            Triple("body 14.5", YantraType.body, FontWeight.W400),
            Triple("label 13.5", YantraType.label, FontWeight.W600),
            Triple("meta 12.5", YantraType.meta, FontWeight.W400),
            Triple("section 12", YantraType.section, FontWeight.W700),
            Triple("caption 11", YantraType.caption, FontWeight.W600),
            Triple("dense 10", YantraType.dense, FontWeight.W600),
        )
        sizes.forEach { (name, size, weight) ->
            Column {
                Text("Yantra 0123", fontFamily = YantraDisplay, fontSize = size, fontWeight = weight, color = y.textPrimary, maxLines = 1)
                Caption("$name · W${weight.weight}")
            }
        }
        SectionLabel("MaterialTheme.typography roles")
        val t = MaterialTheme.typography
        listOf(
            "displaySmall" to t.displaySmall, "headlineLarge" to t.headlineLarge, "headlineMedium" to t.headlineMedium,
            "headlineSmall" to t.headlineSmall, "titleLarge" to t.titleLarge, "titleMedium" to t.titleMedium,
            "titleSmall" to t.titleSmall, "bodyLarge" to t.bodyLarge, "bodyMedium" to t.bodyMedium,
            "bodySmall" to t.bodySmall, "labelLarge" to t.labelLarge, "labelMedium" to t.labelMedium,
            "labelSmall" to t.labelSmall,
        ).forEach { (name, style) ->
            Column {
                Text("The quick task 0123", style = style, color = y.textPrimary, maxLines = 1)
                Caption("$name · ${style.fontSize} · W${style.fontWeight?.weight}")
            }
        }
        SectionLabel("Instrument voice")
        Column {
            Text("24:59", style = MonoLarge, color = y.textPrimary)
            Caption("MonoLarge 46 · W700 · tnum")
        }
        Column {
            Text("12:04", style = MonoBanner, color = y.textPrimary)
            Caption("MonoBanner 19 · W700 · tnum")
        }
        Column {
            Text("LISTS / WORK", style = MonoBreadcrumb, color = y.textMuted)
            Caption("MonoBreadcrumb 10 · W600 · +1.4")
        }
    }
}

// ---- Space and radius -----------------------------------------------------------------------

@Composable
private fun SpacePart() = Part("Space", "theme/Space.kt YantraSpace · components/Panes.kt PAGE_MARGIN") {
    val y = Yantra.colors
    Inset {
        listOf(
            "xs" to YantraSpace.xs, "s" to YantraSpace.s, "m" to YantraSpace.m, "l" to YantraSpace.l,
            "page" to YantraSpace.page, "group" to YantraSpace.group, "part" to YantraSpace.part,
        ).forEach { (n, d) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$n ${d.value.toInt()}", fontSize = YantraType.meta, color = y.textMuted, modifier = Modifier.width(72.dp))
                Box(Modifier.width(d).height(YantraSpace.l).background(y.accent))
            }
        }
        Note("The gap from the screen's edge to this column is the page margin, 22.")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RadiusPart() = Part("Radius", "theme/Theme.kt YantraRadius: the shape law, key or surface") {
    val y = Yantra.colors
    Inset {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(YantraSpace.l), verticalArrangement = Arrangement.spacedBy(YantraSpace.l)) {
            listOf(
                "tiny 4" to YantraRadius.tiny, "block 8" to YantraRadius.block, "surface 16" to YantraRadius.surface,
                "sheet 24" to YantraRadius.sheet, "hero 28" to YantraRadius.hero, "key 999" to YantraRadius.key,
            ).forEach { (n, r) ->
                Labelled(n) { Box(Modifier.size(width = 88.dp, height = 56.dp).background(y.tileWarm, RoundedCornerShape(r))) }
            }
        }
        Note("control, panel and card are all aliases of surface (16); pill is key.")
    }
}

// ---- Marks ----------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IconPart() = Part("Marks", "components/YantraIcons.kt: every YantraMark, drawn by YantraIcon") {
    val y = Yantra.colors
    Inset {
        Row(horizontalArrangement = Arrangement.spacedBy(YantraSpace.l), verticalAlignment = Alignment.Bottom) {
            Labelled("Small 16") { YantraIcon(YantraMark.Task, size = YantraIcons.Small, tint = y.textSecondary) }
            Labelled("Medium 20") { YantraIcon(YantraMark.Task, size = YantraIcons.Medium, tint = y.textSecondary) }
            Labelled("Large 24") { YantraIcon(YantraMark.Task, size = YantraIcons.Large, tint = y.textSecondary) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(YantraSpace.xs), verticalArrangement = Arrangement.spacedBy(YantraSpace.m)) {
            YantraMark.entries.forEach { m ->
                Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    YantraIcon(m, size = YantraIcons.Large, tint = y.textPrimary)
                    Spacer(Modifier.height(YantraSpace.xs))
                    Text(m.name, fontSize = YantraType.dense, color = y.textMuted, maxLines = 1)
                }
            }
        }
    }
}

// ---- Buttons and keys -----------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ButtonPart() = Part("Buttons and keys", "YantraButton.kt · YantraUi.kt · Page.kt WordKey, BarKey · Chrome.kt NavCircle") {
    val y = Yantra.colors
    Inset {
        SectionLabel("YantraButton: Solid, Soft, Quiet")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(YantraSpace.s), verticalArrangement = Arrangement.spacedBy(YantraSpace.s)) {
            YantraButton("Solid", {})
            YantraButton("Soft", {}, tone = ButtonTone.Soft)
            YantraButton("Quiet", {}, tone = ButtonTone.Quiet)
            YantraButton("With mark", {}, mark = YantraMark.Add)
            YantraButton("Disabled", {}, enabled = false)
            YantraButton("Soft off", {}, tone = ButtonTone.Soft, enabled = false)
            YantraButton("Busy", {}, busy = true)
        }
        SectionLabel("NeutralChip")
        Row(horizontalArrangement = Arrangement.spacedBy(YantraSpace.s), verticalAlignment = Alignment.CenterVertically) {
            NeutralChip("Heading", {}, mark = YantraMark.Heading)
            NeutralChip("Compact", {}, compact = true)
            NeutralChip("Quiet", {}, quiet = true)
        }
        SectionLabel("WordKey")
        Row(verticalAlignment = Alignment.CenterVertically) {
            WordKey("Today", {})
            WordKey("On", {}, ink = y.textPrimary, ground = y.tileWarm)
            WordKey("Done", {}, count = 4)
            WordKey("Chosen", {}, ink = y.accentText, ground = y.accentFill)
        }
        SectionLabel("BarKey, NavCircle, AddKey")
        Row(horizontalArrangement = Arrangement.spacedBy(YantraSpace.m), verticalAlignment = Alignment.Bottom) {
            Labelled("BarKey") { BarKey(YantraMark.Calendar, "Calendar", {}) }
            Labelled("on") { BarKey(YantraMark.List, "Rail", {}, on = true) }
            Labelled("NavCircle") { NavCircle("Back", {}, mark = YantraMark.Back) }
            Labelled("accent") { NavCircle("More", {}, accent = true, mark = YantraMark.More) }
            Labelled("AddKey") { AddKey({}, "Add") }
        }
    }
}

// ---- Chips and tabs -------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipPart() = Part("Chips and tabs", "SelectChip.kt · Common.kt PropertyChip, FocusCount · Page.kt WordTabs") {
    val y = Yantra.colors
    Inset {
        SectionLabel("SelectChip: Medium and Small, off and on")
        var on by remember { mutableIntStateOf(1) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(YantraSpace.s), verticalArrangement = Arrangement.spacedBy(YantraSpace.s)) {
            listOf("Task", "Note", "Heading").forEachIndexed { i, s -> SelectChip(s, selected = on == i) { on = i } }
            SelectChip("Mark", selected = true, mark = YantraMark.Clock) {}
            SelectChip("Small", selected = false, size = ChipSize.Small) {}
            SelectChip("Small on", selected = true, size = ChipSize.Small) {}
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(YantraSpace.xs)) {
            listOf("System", "Light", "Dark").forEachIndexed { i, s ->
                SelectChip(s, selected = i == 0, stretch = true, modifier = Modifier.weight(1f)) {}
            }
        }
        Caption("stretch = true: a segmented choice")
        SectionLabel("PropertyChip: statuses")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(YantraSpace.s), verticalArrangement = Arrangement.spacedBy(YantraSpace.s)) {
            PropertyChip(ChipData("c", "None", null, YantraMark.Label))
            PropertyChip(ChipData("c", "Overdue", null, YantraMark.Clock, ChipStatus.Overdue))
            PropertyChip(ChipData("c", "Due today", null, YantraMark.Clock, ChipStatus.Due))
            PropertyChip(ChipData("c", "Warn", null, YantraMark.Priority, ChipStatus.Warn))
            PropertyChip(ChipData("c", "Done", null, YantraMark.Check, ChipStatus.Done))
            PropertyChip(ChipData("c", "#teal", label(1, y.isDark), null, isLabel = true))
            FocusCount(3)
        }
        SectionLabel("WordTabs")
        var tab by remember { mutableIntStateOf(0) }
        WordTabs(listOf("Month", "3 days", "Day"), tab, { tab = it })
    }
}

// ---- Words on the page ----------------------------------------------------------------------

@Composable
private fun HeadingPart() = Part("Words on the page", "Page.kt ScreenTitle, Heading, SectionHead, Note, Stat · Common.kt SectionLabel") {
    Inset {
        ScreenTitle("Screen title", note = "note")
        Heading("Today", large = true, highlighted = true, note = "3 left")
        Heading("Large heading", large = true)
        Heading("Small heading", note = "note")
        SectionHead("Section head, spaced")
        SectionHead("Section head, first", spaced = false)
        SectionLabel("Section label")
        Note("A note: one sentence of explanation, in the quiet ink.")
        Row(horizontalArrangement = Arrangement.spacedBy(YantraSpace.group)) {
            Stat("4h 20m", "focused this week")
            Stat("37", "finished")
        }
    }
}

// ---- Rows -----------------------------------------------------------------------------------

@Composable
private fun RowPart() = Part("Rows", "Page.kt Line, WhereMark, WorkspaceDot · YantraUi.kt spine · ListGlyph.kt") {
    val y = Yantra.colors
    Line("Plain line")
    Line("Pressable, strong", onClick = {}, strong = true, trailing = { YantraIcon(YantraMark.Forward, tint = y.textDim) })
    Line("With a note", note = "The second line, muted", meta = "Mon")
    Line("Lead and meta", lead = { YantraIcon(YantraMark.Calendar, tint = y.textMuted) }, meta = "09:30", onClick = {})
    Line("Struck", struck = true)
    Line("Quiet", quiet = true)
    Line("List glyph lead", lead = { ListGlyph(icon = null, color = "Teal", smart = false, size = 24.dp) }, onClick = {})
    Line("Smart glyph lead", lead = { ListGlyph(icon = null, color = "Violet", smart = true, size = 24.dp) }, onClick = {})
    Inset {
        SectionLabel("WhereMark and WorkspaceDot")
        WhereMark("Groceries", workspace = null)
        WhereMark("Groceries", workspace = label(0, y.isDark))
        WhereMark("Dimmed", workspace = label(2, y.isDark), dim = true)
        Row(horizontalArrangement = Arrangement.spacedBy(YantraSpace.s)) {
            LabelPalette.swatches.indices.forEach { WorkspaceDot(label(it, y.isDark)) }
        }
        SectionLabel("spine")
        Box(
            Modifier.fillMaxWidth().height(48.dp)
                .spine(label(1, y.isDark), inset = YantraSpace.s)
                .padding(start = YantraSpace.m),
            contentAlignment = Alignment.CenterStart,
        ) { Text("A row with a workspace spine", fontSize = YantraType.row, color = y.textPrimary) }
    }
}

// ---- Task glyph and row ---------------------------------------------------------------------

@Composable
private fun TaskPart() = Part("Task glyph and row", "YantraCheckbox.kt YantraCheckbox, InkStrike · Running.kt RunningGlyph · ListSurface.kt started wash") {
    val y = Yantra.colors
    val tempo = LocalCompletionTempo.current
    val haptics = LocalYantraHaptics.current
    Inset {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
            listOf<Triple<String, TaskState, Color?>>(
                Triple("Open", TaskState.OPEN, null),
                Triple("On it", TaskState.IN_PROGRESS, null),
                Triple("Done", TaskState.DONE, null),
                Triple("High", TaskState.OPEN, y.overdue),
                Triple("Medium", TaskState.OPEN, y.warning),
            ).forEach { (name, initial, frame) ->
                var s by remember { mutableStateOf(initial) }
                Labelled(name) {
                    YantraCheckbox(
                        state = s, taskId = "catalogue-$name",
                        onComplete = { s = TaskState.DONE }, onUndo = { s = initial },
                        tempo = tempo, haptics = haptics, darkTheme = y.isDark, frameTint = frame,
                    )
                }
            }
            Labelled("Running") { RunningGlyph(frameTint = y.checkOutline, ringTint = y.accent, size = 22.dp) }
        }
        Caption("Live: tap to complete, tap a done glyph to undo.")
    }
    // A task row assembled the way a list draws it: Line, the 26dp glyph as its lead.
    listOf(false, true).forEach { done ->
        var finished by remember { mutableStateOf(done) }
        Line(
            title = if (finished) "Finished task" else "Open task",
            meta = "Tue",
            ink = if (finished) y.textDim else null,
            lead = {
                YantraCheckbox(
                    state = if (finished) TaskState.DONE else TaskState.OPEN, taskId = "row-$done",
                    onComplete = { finished = true }, onUndo = { finished = false },
                    tempo = tempo, haptics = haptics, darkTheme = y.isDark, size = 26.dp,
                )
            },
        )
    }
    Inset {
        Box(Modifier.width(160.dp).height(20.dp)) {
            Text("Ink strike, drawn", fontSize = YantraType.row, color = y.textDim)
            InkStrike("strike-sample", progress = 1f, modifier = Modifier.fillMaxWidth().height(20.dp), darkTheme = y.isDark)
        }
        Box(Modifier.fillMaxWidth().background(y.startedWash, RoundedCornerShape(YantraRadius.card))) {
            Line("Started wash: a task you are on", inset = YantraSpace.m)
        }
    }
}

// ---- Day cells ------------------------------------------------------------------------------

@Composable
private fun DayPart() = Part("Day cells", "Page.kt DayCell") {
    Inset {
        Row(Modifier.fillMaxWidth()) {
            DayCell(4, "plain", isToday = false, onClick = {}, letter = "M", modifier = Modifier.weight(1f))
            DayCell(5, "today", isToday = true, onClick = {}, letter = "T", modifier = Modifier.weight(1f))
            DayCell(6, "chosen", isToday = false, onClick = {}, letter = "W", chosen = true, modifier = Modifier.weight(1f))
            DayCell(7, "landing", isToday = false, onClick = {}, letter = "T", landing = true, modifier = Modifier.weight(1f))
            DayCell(8, "marked", isToday = false, onClick = {}, letter = "F", marked = true, modifier = Modifier.weight(1f))
            DayCell(9, "faded", isToday = false, onClick = {}, letter = "S", faded = true, modifier = Modifier.weight(1f))
            DayCell(10, "disabled", isToday = false, onClick = {}, letter = "S", enabled = false, modifier = Modifier.weight(1f))
        }
        Caption("plain · today · chosen · landing · marked · faded · disabled")
    }
}

// ---- Fields ---------------------------------------------------------------------------------

@Composable
private fun FieldPart() = Part("Fields", "YantraField.kt · ListSurface.kt QuickAddBar") {
    Inset {
        var a by remember { mutableStateOf("") }
        var b by remember { mutableStateOf("Typed value") }
        var c by remember { mutableStateOf("ghp_secret") }
        YantraField(a, { a = it }, placeholder = "Placeholder")
        YantraField(b, { b = it }, placeholder = "")
        YantraField(c, { c = it }, placeholder = "", secret = true)
        YantraField("owner/repo", {}, placeholder = "", mono = true)
        YantraField("Disabled", {}, placeholder = "", enabled = false)
        Caption("QuickAddBar, below: the capture field and its send key")
    }
    QuickAddBar(onAdd = {})
}

// ---- On and off -----------------------------------------------------------------------------

@Composable
private fun SwitchPart() = Part("On and off", "Sheets.kt YantraSwitch, SwitchLine") {
    Inset {
        Row(horizontalArrangement = Arrangement.spacedBy(YantraSpace.l)) {
            var x by remember { mutableStateOf(false) }
            var z by remember { mutableStateOf(true) }
            Labelled("off") { YantraSwitch(x, { x = it }) }
            Labelled("on") { YantraSwitch(z, { z = it }) }
            Labelled("disabled") { YantraSwitch(true, {}, enabled = false) }
        }
    }
    var line by remember { mutableStateOf(true) }
    SwitchLine("A switch line", line, { line = it }, note = "The whole row toggles")
}

// ---- Swatches -------------------------------------------------------------------------------

@Composable
private fun SwatchPart() = Part("Swatches", "Sheets.kt Swatch, SwatchRow, LabelSwatchRow") {
    Inset {
        var picked by remember { mutableStateOf<Long?>(LabelPalette.swatches[1].light) }
        LabelSwatchRow(picked, { picked = it })
        Row(horizontalArrangement = Arrangement.spacedBy(YantraSpace.s), verticalAlignment = Alignment.CenterVertically) {
            Swatch(Yantra.colors.accent, true, {}, "accent, chosen", size = 32.dp)
            Swatch(Yantra.colors.accent, false, {}, "accent", size = 32.dp)
            Caption("size 32 (default 40)")
        }
    }
}

// ---- Floating surfaces ----------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FloatingPart() = Part("Sheets, dialogs, menus", "Page.kt YantraSheet · Sheets.kt · Common.kt ConfirmDialog, TextFieldDialog · DueSheet.kt") {
    var open by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var menuPick by remember { mutableIntStateOf(0) }
    Inset {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(YantraSpace.s), verticalArrangement = Arrangement.spacedBy(YantraSpace.s)) {
            listOf("Sheet", "Long sheet", "Dialog", "Confirm", "Name", "Date", "Due", "Time").forEach { k ->
                NeutralChip(k, { open = k })
            }
            Box {
                NeutralChip("Menu", { menu = true }, mark = YantraMark.More)
                YantraMenu(expanded = menu, onDismiss = { menu = false }) {
                    listOf("Rename", "Move to group", "Duplicate").forEachIndexed { i, s ->
                        YantraMenuItem(s, { menuPick = i; menu = false }, selected = menuPick == i)
                    }
                    YantraMenuItem("With a lead", {}, lead = { YantraIcon(YantraMark.Copy, size = YantraIcons.Small) })
                    YantraMenuItem("Quiet (None)", {}, quiet = true)
                    YantraMenuItem("Disabled", {}, enabled = false)
                }
            }
        }
        Caption("SheetActions, inline: the act, then a destructive act with an extra")
        SheetActions("Save", {}, onDismiss = {})
        SheetActions("Delete", {}, onDismiss = {}, destructive = true, extra = { WordKey("Clear", {}) })
    }
    val close = { open = null }
    when (open) {
        "Sheet" -> YantraSheet(onDismiss = close, title = "Sheet title", action = { WordKey("Edit", {}) }) {
            Note("Content rises in, inset the page margin, spaced m.")
            YantraField("", {}, placeholder = "A field on a sheet")
            Row(horizontalArrangement = Arrangement.spacedBy(YantraSpace.s)) {
                SelectChip("One", selected = true) {}
                SelectChip("Two", selected = false) {}
            }
            SheetActions("Save", close, onDismiss = close)
        }
        "Long sheet" -> YantraSheet(
            onDismiss = close, title = "Scrollable, with a footer", scrollable = true,
            footer = { SheetActions("Done", close, onDismiss = close) },
        ) {
            repeat(20) { Line("Row ${it + 1}", inset = 0.dp, onClick = {}) }
        }
        "Dialog" -> YantraDialog(onDismiss = close, title = "Dialog title", confirmLabel = "OK", onConfirm = close) {
            Note("A question too small for a sheet.")
        }
        "Confirm" -> ConfirmDialog(title = "Delete this list?", body = "Its tasks go with it.", onDismiss = close, onConfirm = close)
        "Name" -> TextFieldDialog(title = "New list", confirmLabel = "Create", placeholder = "Name", onDismiss = close, onConfirm = { close() })
        "Date" -> DateSheet(title = "Deadline", initial = LocalDate.now(), onDismiss = close, onSet = {}, onClear = {})
        "Due" -> DueSheet(
            initialDateMillis = null, initialHasTime = false, initialReminders = emptyList(),
            onDismiss = close, onSet = { _, _, _ -> }, onClear = null,
        )
        "Time" -> YantraSheet(onDismiss = close, title = "Time") {
            var t by remember { mutableStateOf(LocalTime.of(9, 30)) }
            YantraTimePicker(t, { t = it })
            SheetActions("Set", close, onDismiss = close)
        }
    }
}

// ---- Pickers --------------------------------------------------------------------------------

@Composable
private fun PickerPart() = Part("Pickers, inline", "Sheets.kt YantraDatePicker, YantraTimePicker") {
    Inset {
        var d by remember { mutableStateOf<LocalDate?>(LocalDate.now().plusDays(2)) }
        YantraDatePicker(d, { d = it }, marked = { it.dayOfMonth % 5 == 0 })
        var t by remember { mutableStateOf(LocalTime.of(14, 5)) }
        YantraTimePicker(t, { t = it })
    }
}

// ---- Chrome ---------------------------------------------------------------------------------

@Composable
private fun ChromePart() = Part("Chrome", "Chrome.kt TopBar, BarTitle, PageHeader") {
    SectionLabel("TopBar, folded (title shown)", Modifier.padding(horizontal = PAGE_MARGIN))
    TopBar(onBack = {}, showTitle = true, actions = { NavCircle("More", {}, mark = YantraMark.More) }) {
        BarTitle("Folded title")
    }
    Spacer(Modifier.height(YantraSpace.l))
    SectionLabel("PageHeader, large title in the header", Modifier.padding(horizontal = PAGE_MARGIN))
    PageHeader("Header", onBack = {}, note = "2026")
}

// ---- Empty ----------------------------------------------------------------------------------

@Composable
private fun EmptyPart() = Part("Empty", "Chrome.kt ComposedEmpty") {
    ComposedEmpty("Nothing left today.")
    ComposedEmpty("No lists yet.", action = "New list", onAction = {})
}

// ---- Inline marks ---------------------------------------------------------------------------

@Composable
private fun InlinePart() = Part("Inline marks", "InlineText.kt inlineAnnotated · InlineMarks.kt Modifier.inlineMarks") {
    val y = Yantra.colors
    val sample = "Plain, **bold**, *italic*, ***both***, `code`, ==highlight==, <u>underline</u>, " +
        "a [[Missing task|^nope]] link, and ==a highlight long enough to wrap onto the next line== end."
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Inset {
        Text(
            inlineAnnotated(sample, InlineStyle(marker = y.textDim, link = y.accent, brokenLink = y.textMuted)),
            style = TextStyle(fontSize = YantraType.body, color = y.textPrimary),
            onTextLayout = { layout = it },
            modifier = Modifier.inlineMarks({ layout }, highlight = highlighterInk(y), underline = y.accent),
        )
        Caption("Stored: $sample")
    }
}

// ---- Motion ---------------------------------------------------------------------------------

@Composable
private fun MotionPart() = Part("Motion", "Page.kt ARRIVE_MS 180, LEAVE_MS 120, rememberPulse, risesIn · Motion.kt · Transitions.kt") {
    val y = Yantra.colors
    var n by remember { mutableIntStateOf(0) }
    var pulse by remember { mutableStateOf(false) }
    val p = rememberPulse(pulse, peak = 1.1f)
    Inset {
        Row(horizontalArrangement = Arrangement.spacedBy(YantraSpace.s)) {
            YantraButton("Replay risesIn", { n++ }, tone = ButtonTone.Quiet)
            YantraButton("Pulse", { pulse = !pulse }, tone = ButtonTone.Quiet)
        }
        Text("This sentence rises in ($n)", fontSize = YantraType.row, color = y.textPrimary, modifier = Modifier.risesIn(n))
        Box(
            Modifier.size(48.dp)
                .graphicsLayer { scaleX = p.value; scaleY = p.value }
                .background(y.accentFill, RoundedCornerShape(YantraRadius.surface)),
        )
    }
}

// ---- The mark -------------------------------------------------------------------------------

@Composable
private fun MarkPart() = Part("The mark", "YantraUi.kt AppMark, AppIconMark") {
    Inset {
        Row(horizontalArrangement = Arrangement.spacedBy(YantraSpace.m), verticalAlignment = Alignment.Bottom) {
            Labelled("AppMark") { AppMark(Modifier.size(40.dp)) }
            AccentColor.entries.forEach { a ->
                Labelled(a.label) {
                    Column(verticalArrangement = Arrangement.spacedBy(YantraSpace.xs)) {
                        AppIconMark(a, IconStyle.DAY, Modifier.size(40.dp))
                        AppIconMark(a, IconStyle.NIGHT, Modifier.size(40.dp))
                    }
                }
            }
        }
    }
}
