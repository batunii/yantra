package ie.shoonya.yantra.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Keeps the home-screen icon on the colour and the style the user chose.
 *
 * A launcher icon is a static resource, resolved in the *launcher's* process from the manifest —
 * there is no API to tint one from app state, and the `<monochrome>` layer is no help either
 * because on Android 13+ that is tinted from the user's wallpaper rather than from anything we
 * choose. The one supported mechanism is a set of `<activity-alias>` entries, each carrying its own
 * icon, with exactly one enabled. There are eight: four colours, each as a Day and a Night icon.
 *
 * Two rules make that safe, and both are load-bearing:
 *
 *  - **Enable before disabling.** The enabled aliases are the app's only LAUNCHER entries. Disable
 *    first and there is a window — short, but real, and it survives a crash — in which the app has
 *    no icon and cannot be opened from the launcher at all.
 *  - **Never write a state that already holds.** Every enable/disable makes the launcher drop and
 *    re-add the entry, which is visible. [apply] returns early when the right alias is already
 *    live, so a cold start costs one cheap query and nothing else.
 *
 * And one the manifest keeps: the aliases open `LauncherTrampoline`, never MainActivity. Disabling
 * a component removes every task whose root intent names it, so an alias that opened the app
 * directly closed it the moment [apply] switched it off.
 *
 * **The five aliases this replaced are gone from the manifest, not kept disabled.** A component
 * that is no longer declared cannot be live, so there is nothing for an upgrade to switch off: the
 * package manager drops the old enabled-states with the components, the manifest's default alias
 * shows, and the first [apply] moves to whatever the stored accent maps to (see
 * [AccentColor.from]). Keeping them declared would have meant five more icons to draw for a state
 * nobody can choose.
 *
 * The cost that cannot be designed away: a home-screen *shortcut* pinned to the old alias points at
 * a component that no longer resolves, so it may need re-adding — once on this upgrade, and again
 * whenever the icon is changed. Widgets are unaffected — they bind to their own provider
 * components, and everything else launches MainActivity by class.
 */
object LauncherIcon {

    /**
     * The alias declared in the manifest for each icon, without the package.
     *
     * Names are API — the launcher stores them — so do not rename casually. `LaunchCobaltDay`,
     * `LaunchRaniNight`, and so on: the colour, then the style, each capitalised as a word.
     */
    internal fun aliasFor(accent: AccentColor, style: IconStyle): String =
        "Launch" + accent.name.capitalised() + style.name.capitalised()

    private fun String.capitalised() = lowercase().replaceFirstChar { it.uppercase() }

    /** The one alias the manifest declares enabled. Every other one starts disabled. */
    private fun isManifestDefault(accent: AccentColor, style: IconStyle) =
        accent == AccentColor.DEFAULT && style == IconStyle.DEFAULT

    /**
     * Point the launcher at this icon. Safe to call from anywhere and on any thread — a no-op when
     * nothing needs to change, which is the common case on startup.
     */
    fun apply(context: Context, accent: AccentColor, style: IconStyle) {
        val pm = context.packageManager
        // The aliases are declared under the code's namespace, which is not the package when the
        // build has an application-id suffix — a debug build installed beside the real app.
        fun component(a: AccentColor, s: IconStyle) =
            ComponentName(context.packageName, "$NAMESPACE.${aliasFor(a, s)}")

        // COMPONENT_ENABLED_STATE_DEFAULT means "whatever the manifest says", which for the default
        // alias is enabled and for the rest is disabled — so it is not a synonym for "off".
        fun isLive(a: AccentColor, s: IconStyle): Boolean =
            when (pm.getComponentEnabledSetting(component(a, s))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
                else -> isManifestDefault(a, s)
            }

        if (isLive(accent, style)) return

        // Enable first: these are the app's only launcher entries, and a gap between the two calls
        // is a moment with no way in.
        pm.setComponentEnabledSetting(
            component(accent, style),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        for (a in AccentColor.entries) for (s in IconStyle.entries) {
            if (a == accent && s == style) continue
            if (!isLive(a, s)) continue
            pm.setComponentEnabledSetting(
                component(a, s),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }

    /** The adaptive icon each alias wears, so the same choice can be shown where an alias does not reach. */
    fun mipmapFor(accent: AccentColor, style: IconStyle): Int = when (accent) {
        AccentColor.COBALT -> if (style == IconStyle.DAY) ie.shoonya.yantra.R.mipmap.ic_launcher_cobalt_day else ie.shoonya.yantra.R.mipmap.ic_launcher_cobalt_night
        AccentColor.RANI -> if (style == IconStyle.DAY) ie.shoonya.yantra.R.mipmap.ic_launcher_rani_day else ie.shoonya.yantra.R.mipmap.ic_launcher_rani_night
        AccentColor.EMERALD -> if (style == IconStyle.DAY) ie.shoonya.yantra.R.mipmap.ic_launcher_emerald_day else ie.shoonya.yantra.R.mipmap.ic_launcher_emerald_night
        AccentColor.OCEAN -> if (style == IconStyle.DAY) ie.shoonya.yantra.R.mipmap.ic_launcher_ocean_day else ie.shoonya.yantra.R.mipmap.ic_launcher_ocean_night
    }

    /**
     * Puts the chosen icon on this task's card in Recents.
     *
     * Recents draws the icon of the activity the task was started with — MainActivity, which has
     * only the package's fixed icon (see ic_launcher_foreground.xml) — unless the task says
     * otherwise, and saying otherwise is what a TaskDescription is for. Called on every creation and
     * whenever the choice changes, because a description belongs to the running task, not the app.
     */
    fun describeTask(activity: android.app.Activity, accent: AccentColor, style: IconStyle) {
        val icon = mipmapFor(accent, style)
        val label = activity.getString(ie.shoonya.yantra.R.string.app_name)
        val description = if (android.os.Build.VERSION.SDK_INT >= 33) {
            android.app.ActivityManager.TaskDescription.Builder().setLabel(label).setIcon(icon).build()
        } else {
            @Suppress("DEPRECATION")
            android.app.ActivityManager.TaskDescription(label, icon, 0)
        }
        activity.setTaskDescription(description)
    }

    private const val NAMESPACE = "ie.shoonya.yantra"
}
