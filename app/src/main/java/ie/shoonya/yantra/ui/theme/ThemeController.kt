package ie.shoonya.yantra.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Holds the user's three live choices about how the app looks: how dark the page is ([mode]),
 * which colour means "your effort" ([accent]), and whether the icon is the Day or the Night one
 * ([iconStyle]).
 *
 * They are three choices and not two. The icon's style is deliberately not read off the theme —
 * see [IconStyle] — so a dark page does not force a black icon.
 *
 * The Material You toggle used to live here too and is not coming back — a wallpaper-derived hue
 * could land anywhere, including on priority's crimson or amber, which is exactly what the colour
 * law forbids. [accent] is safe where a wallpaper is not, because it is a closed set that cannot
 * reach the priority band (see [AccentColor]).
 */
class ThemeController(
    mode: ThemeMode,
    accent: AccentColor = AccentColor.DEFAULT,
    iconStyle: IconStyle = IconStyle.DEFAULT,
) {
    var mode by mutableStateOf(mode)
    var accent by mutableStateOf(accent)
    var iconStyle by mutableStateOf(iconStyle)

    fun update(
        context: Context,
        mode: ThemeMode = this.mode,
        accent: AccentColor = this.accent,
        iconStyle: IconStyle = this.iconStyle,
    ) {
        this.mode = mode
        this.accent = accent
        this.iconStyle = iconStyle
        persist(context, mode, accent, iconStyle)
        // Widgets read the stored theme when they render, so a change has to make them render.
        (context.applicationContext as? ie.shoonya.yantra.App)?.container?.let {
            ie.shoonya.yantra.widget.WidgetRefresh.request(context, it.appScope)
        }
    }
}

val LocalThemeController = staticCompositionLocalOf<ThemeController> {
    error("LocalThemeController not provided")
}

private const val PREFS = "yantra_settings"
private const val KEY_MODE = "theme_mode"
private const val KEY_ACCENT = "theme_accent"
private const val KEY_ICON = "icon_style"

fun loadThemeController(context: Context): ThemeController {
    val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val mode = runCatching { ThemeMode.valueOf(p.getString(KEY_MODE, null) ?: ThemeMode.DARK.name) }
        .getOrDefault(ThemeMode.DARK)
    return ThemeController(
        mode,
        AccentColor.from(p.getString(KEY_ACCENT, null)),
        IconStyle.from(p.getString(KEY_ICON, null)),
    )
}

private fun persist(context: Context, mode: ThemeMode, accent: AccentColor, iconStyle: IconStyle) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_MODE, mode.name)
        .putString(KEY_ACCENT, accent.name)
        .putString(KEY_ICON, iconStyle.name)
        .apply()
}
