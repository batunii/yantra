package ie.shoonya.yantra.ui.pair

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * What the phone tells the laptop: where the workspaces are and how the app looks. Read by
 * `parseBundle` in `web/src/pair/payload.ts`.
 *
 * **No credential, ever.** The laptop signs in to GitHub for itself — the device flow it started
 * when it drew the QR code — so this phone's token stays on this phone. Copying it would not even
 * work for long: GitHub rotates refresh tokens on every use, and two devices spending one would sign
 * each other out.
 */
@Serializable
data class PairBundle(
    val v: Int = 1,
    /** The user code from the QR, echoed so the laptop knows this parcel answers *its* code. */
    val ack: String,
    val login: String? = null,
    /** `Full` or `Restricted`, the names of `GitHubAuth.Method`. */
    val method: String? = null,
    val device: String? = null,
    val workspaces: List<PairWorkspace>,
    val settings: PairSettings = PairSettings(),
)

@Serializable
data class PairWorkspace(
    val name: String,
    /** `owner/name`. */
    val slug: String,
    val branch: String = "yantra-tasks",
    /** A label-palette name. */
    val color: String? = null,
)

@Serializable
data class PairSettings(
    /** A `ThemeMode` name. */
    val theme: String? = null,
    /** An `AccentColor` name. */
    val accent: String? = null,
)

internal val pairJson = Json { encodeDefaults = true; explicitNulls = false }

fun PairBundle.encode(): ByteArray = pairJson.encodeToString(PairBundle.serializer(), this).toByteArray()

/** Posting the sealed parcel. */
sealed interface PairPost {
    data object Sent : PairPost
    data class Failed(val reason: String) : PairPost
}

object PairRelay {
    /**
     * Drops the parcel in the session's mailbox. The relay keeps it three minutes and hands it over
     * once, so a code that was already used answers 409 and says so.
     *
     * One retry on a broken connection, for the same reason `GitHubDeviceAuth.post` retries: a
     * mailbox slot accepts only one parcel, so a repeat is refused rather than duplicated.
     */
    fun post(invite: PairInvite, envelope: ByteArray): PairPost {
        val first = postOnce(invite, envelope)
        if (first !is PairPost.Failed || !first.reason.startsWith(OFFLINE)) return first
        return postOnce(invite, envelope)
    }

    private const val OFFLINE = "Could not reach the relay"

    private fun postOnce(invite: PairInvite, envelope: ByteArray): PairPost {
        val conn = (URL("${invite.relay}/v1/pair/${invite.sessionId}").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/octet-stream")
            connectTimeout = 15_000
            readTimeout = 15_000
            instanceFollowRedirects = false
        }
        return try {
            conn.outputStream.use { it.write(envelope) }
            when (val code = conn.responseCode) {
                201 -> PairPost.Sent
                409, 410 -> PairPost.Failed("This code was already used. Ask the laptop for a fresh one.")
                413 -> PairPost.Failed("Too many workspaces to send in one go.")
                429 -> PairPost.Failed("The relay is busy. Try again in a minute.")
                else -> PairPost.Failed("The relay answered $code.")
            }
        } catch (e: IOException) {
            PairPost.Failed("$OFFLINE: ${e.message?.take(80) ?: e.javaClass.simpleName}")
        } finally {
            conn.disconnect()
        }
    }
}
