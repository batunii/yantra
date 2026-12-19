package ie.shoonya.yantra.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The launcher aliases, in two places that have to agree.
 *
 * [LauncherIcon] builds an alias's name from the colour and the style; the manifest declares each
 * one by hand. Nothing checks them against each other at build time, and the failure is the worst
 * kind — enabling a component that does not exist throws on the device, when someone changes their
 * icon — so the manifest is read here and the two lists are compared.
 */
class LauncherIconTest {

    private val manifest: String = sequenceOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml")
        .map(::File).first { it.exists() }.readText()

    private val declared: Map<String, String> =
        Regex("""<activity-alias\s+android:name="\.(Launch\w+)"[\s\S]*?</activity-alias>""")
            .findAll(manifest).associate { it.groupValues[1] to it.value }

    @Test
    fun `every icon a person can choose has an alias, and there are no others`() {
        val wanted = AccentColor.entries.flatMap { a -> IconStyle.entries.map { s -> LauncherIcon.aliasFor(a, s) } }
        assertEquals(wanted.toSet(), declared.keys)
        assertEquals("two choices share an alias", wanted.size, wanted.toSet().size)
    }

    @Test
    fun `names are the colour then the style`() {
        assertEquals("LaunchCobaltDay", LauncherIcon.aliasFor(AccentColor.COBALT, IconStyle.DAY))
        assertEquals("LaunchRaniNight", LauncherIcon.aliasFor(AccentColor.RANI, IconStyle.NIGHT))
    }

    /** Two enabled would be two icons on the home screen; none would be an app with no way in. */
    @Test
    fun `exactly one alias is enabled in the manifest, and it is the default`() {
        val enabled = declared.filterValues { """android:enabled="true"""" in it }.keys
        assertEquals(setOf(LauncherIcon.aliasFor(AccentColor.DEFAULT, IconStyle.DEFAULT)), enabled)
    }

    @Test
    fun `each alias carries its own icon and opens the trampoline`() {
        for (a in AccentColor.entries) for (s in IconStyle.entries) {
            val xml = declared.getValue(LauncherIcon.aliasFor(a, s))
            val icon = "@mipmap/ic_launcher_${a.name.lowercase()}_${s.name.lowercase()}"
            assertTrue("${a.label} ${s.label} does not name $icon", """android:icon="$icon"""" in xml)
            // Never MainActivity: disabling an alias removes every task rooted at it.
            assertTrue("${a.label} ${s.label} opens the app directly", """android:targetActivity=".LauncherTrampoline"""" in xml)
        }
    }
}
