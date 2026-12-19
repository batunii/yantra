package ie.shoonya.yantra.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ie.shoonya.yantra.ui.appContainer
import ie.shoonya.yantra.ui.components.APP_ICON_CORNER
import ie.shoonya.yantra.ui.components.AppIconMark
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.theme.AccentColor
import ie.shoonya.yantra.ui.theme.HomeScreenPreview
import ie.shoonya.yantra.ui.theme.IconStyle
import ie.shoonya.yantra.ui.theme.LauncherIcon
import ie.shoonya.yantra.ui.theme.LocalThemeController
import ie.shoonya.yantra.ui.theme.ThemeMode
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraRadius
import ie.shoonya.yantra.ui.theme.YantraType
import kotlinx.coroutines.launch

/**
 * How the app looks: three choices, and they are three.
 *
 *  - **Theme** is how dark the page is.
 *  - **App icon** is which icon sits on the home screen: a colour tile, or a black one.
 *  - **Colour** is which of the three colours the icon and the app's own ink are.
 *
 * The icon is not read off the theme. A person may read on a white page and still want the black
 * icon against their wallpaper, so each of the three moves alone — and the preview at the foot
 * shows the icon on a light and a dark home screen whatever the app's own theme is, because that
 * is where the choice is actually judged.
 */
@Composable
internal fun AppearanceSection() {
    val ctx = LocalContext.current
    val container = appContainer()
    val theme = LocalThemeController.current
    val y = Yantra.colors

    // Off the main thread: enabling a component makes the package manager rebuild and the launcher
    // re-read, which is far too slow to do under a tap. App.onCreate reconciles anyway, so a
    // dropped call self-heals.
    fun relaunch(accent: AccentColor, style: IconStyle) {
        container.appScope.launch { LauncherIcon.apply(ctx, accent, style) }
    }

    SectionLabel("Theme")
    Spacer(Modifier.height(10.dp))
    // Three, not four. True black is still honoured for anyone already on it and reads here as
    // Dark, which is what it is a kind of; it is no longer offered, because the dark page is now
    // near enough to black that the two were one choice asked twice.
    Segmented(
        options = listOf("System" to ThemeMode.SYSTEM, "Light" to ThemeMode.LIGHT, "Dark" to ThemeMode.DARK),
        selected = if (theme.mode == ThemeMode.OLED) ThemeMode.DARK else theme.mode,
        onSelect = { theme.update(ctx, mode = it) },
    )

    Spacer(Modifier.height(28.dp))
    SectionLabel("App icon")
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconStyle.entries.forEach { style ->
            IconChoice(
                accent = theme.accent,
                style = style,
                selected = theme.iconStyle == style,
                onClick = {
                    theme.update(ctx, iconStyle = style)
                    relaunch(theme.accent, style)
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    Text(
        "The icon doesn't change with the theme. Pick the one you want on your home screen; " +
            "the add key wears it too.",
        color = y.textMuted,
        fontSize = YantraType.meta,
    )

    Spacer(Modifier.height(28.dp))
    // One choice, not a wheel. The set is closed so the effort ink can never land on the priority
    // hues, which is the constraint the colour law actually rests on.
    SectionLabel("Colour")
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AccentColor.entries.forEach { option ->
            ColourChoice(
                accent = option,
                selected = theme.accent == option,
                onClick = {
                    theme.update(ctx, accent = option)
                    relaunch(option, theme.iconStyle)
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    Spacer(Modifier.height(28.dp))
    SectionLabel("On your home screen")
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Wall(theme.accent, theme.iconStyle, light = true, Modifier.weight(1f))
        Wall(theme.accent, theme.iconStyle, light = false, Modifier.weight(1f))
    }
}

/** A row of equal segments where exactly one is on: the control for a choice with no order to it. */
@Composable
private fun <T> Segmented(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    val y = Yantra.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(YantraRadius.card))
            .background(y.tileWarm)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (label, value) ->
            val on = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(YantraRadius.key))
                    .then(if (on) Modifier.background(y.page) else Modifier)
                    .clickable { onSelect(value) }
                    .semantics { role = Role.RadioButton; this.selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = YantraType.body,
                    fontWeight = FontWeight.W700,
                    color = if (on) y.textPrimary else y.textMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

/** One of the two icons, drawn in the colour currently chosen, with its name. */
@Composable
private fun IconChoice(
    accent: AccentColor,
    style: IconStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val y = Yantra.colors
    val shape = RoundedCornerShape(YantraRadius.sheet)
    Column(
        modifier
            .clip(shape)
            .background(y.cardBg)
            // The ring is the accent because this is a thing *chosen*; the same reason a selected
            // chip wears it. Two points wide inside the card, so selecting moves nothing.
            .border(2.dp, if (selected) y.accent else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.RadioButton; this.selected = selected }
            .padding(top = 16.dp, bottom = 14.dp, start = 10.dp, end = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIconMark(accent, style, Modifier.size(60.dp))
        Spacer(Modifier.height(10.dp))
        Text(style.label, fontSize = YantraType.card, fontWeight = FontWeight.W800, color = y.textPrimary)
        Text(
            if (style == IconStyle.DAY) "Colour tile" else "Black tile",
            fontSize = YantraType.meta,
            color = y.textMuted,
        )
    }
}

/** One of the three colours: its Day tile as a disc, and its name. */
@Composable
private fun ColourChoice(
    accent: AccentColor,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val y = Yantra.colors
    Column(
        modifier
            .clip(RoundedCornerShape(YantraRadius.card))
            .then(if (selected) Modifier.background(y.cardBg) else Modifier)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.RadioButton; this.selected = selected }
            .padding(top = 12.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            // The ring stands off the disc by a gap of the surface behind it, so it reads as a
            // ring around the colour rather than a darker edge on it.
            Modifier
                .size(48.dp)
                .then(if (selected) Modifier.border(2.dp, y.textPrimary, CircleShape) else Modifier)
                .padding(4.dp)
                .background(accent.tile, CircleShape),
        )
        Spacer(Modifier.height(8.dp))
        Text(accent.label, fontSize = YantraType.label, fontWeight = FontWeight.W700, color = y.textPrimary)
    }
}

/**
 * The icon on a home screen: one row of three, the app's among two blanks.
 *
 * Drawn on a wallpaper that is fixed light or fixed dark, never the app's theme — see
 * [HomeScreenPreview]. The point is to answer "will I find it" before the launcher does.
 */
@Composable
private fun Wall(accent: AccentColor, style: IconStyle, light: Boolean, modifier: Modifier = Modifier) {
    val ground = if (light) HomeScreenPreview.lightWall else HomeScreenPreview.darkWall
    val blank = if (light) HomeScreenPreview.lightTile else HomeScreenPreview.darkTile
    val ink = if (light) HomeScreenPreview.lightLabel else HomeScreenPreview.darkLabel
    Column(
        modifier
            .clip(RoundedCornerShape(YantraRadius.sheet))
            .background(Brush.linearGradient(ground))
            .semantics(mergeDescendants = true) {
                contentDescription =
                    "${accent.label} ${style.label} icon on a ${if (light) "light" else "dark"} home screen"
            }
            .padding(top = 16.dp, bottom = 12.dp, start = 8.dp, end = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            val tile = Modifier.size(40.dp)
            Box(tile.clip(RoundedCornerShape(percent = APP_ICON_CORNER)).background(blank))
            AppIconMark(accent, style, tile)
            Box(tile.clip(RoundedCornerShape(percent = APP_ICON_CORNER)).background(blank))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (light) "Light wallpaper" else "Dark wallpaper",
            fontSize = YantraType.caption,
            fontWeight = FontWeight.W700,
            color = ink.copy(alpha = 0.75f),
            textAlign = TextAlign.Center,
        )
    }
}
