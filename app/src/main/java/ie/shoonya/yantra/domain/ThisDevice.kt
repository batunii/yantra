package ie.shoonya.yantra.domain

import android.content.Context
import android.os.Build
import android.provider.Settings

/**
 * What this phone is called, for the focus log's device field: the name its owner gave it in
 * Settings ("Galaxy S24"), else the maker and model. Read once at start (App.onCreate).
 */
object ThisDevice {
    @Volatile var name: String? = null
        private set

    fun read(context: Context) {
        val given = runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
        name = given?.trim()?.takeIf { it.isNotEmpty() }
            ?: listOfNotNull(Build.MANUFACTURER?.replaceFirstChar { it.uppercase() }, Build.MODEL)
                .joinToString(" ").trim().takeIf { it.isNotEmpty() }
    }
}
