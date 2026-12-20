package ie.shoonya.yantra.ui.pair

import java.net.URI
import java.net.URLDecoder
import java.util.Base64

/**
 * What the laptop's QR code says: `yantra://pair?v=1&r=<relay>&s=<session>&k=<key>&u=<user code>`.
 *
 * Written by `web/src/pair/payload.ts`; the field names are the contract. A `yantra://` link rather
 * than a web address, so a camera app that is not Yantra shows something nobody can open instead of
 * a website.
 *
 * **Parsed strictly, because the code is the attacker's way in.** Anyone can print a QR code. What a
 * hostile one could do is aim this phone's workspace list at a key it holds, or at a relay it runs,
 * and get the phone to open GitHub for its own device code. So: one version, a relay that is https
 * (plain http only to this machine or the local network, and only in a debuggable build, for
 * `wrangler dev`), a session id of exactly 128 bits, a key that is a P-256 point (checked on the
 * curve in [PairCrypto]), a user code shaped like GitHub's, and nothing repeated or left over. The
 * confirmation number on both screens is the person's half of the check.
 */
data class PairInvite(
    /** The relay's base URL, no trailing slash. */
    val relay: String,
    /** 22 base64url characters: 128 random bits from the laptop. */
    val sessionId: String,
    /** The laptop's P-256 public key, uncompressed (65 bytes, starting 0x04). */
    val laptopKey: ByteArray,
    /** The laptop's GitHub device-flow code, which this phone opens GitHub to approve. */
    val userCode: String,
) {
    override fun equals(other: Any?) = other is PairInvite && other.relay == relay &&
        other.sessionId == sessionId && other.laptopKey.contentEquals(laptopKey) && other.userCode == userCode
    override fun hashCode() = sessionId.hashCode()
}

sealed interface ParsedInvite {
    data class Ok(val invite: PairInvite) : ParsedInvite
    /** [reason] is a sentence for the screen. */
    data class Bad(val reason: String) : ParsedInvite
}

object PairPayload {
    private const val PREFIX = "yantra://pair?"
    private const val MAX_LENGTH = 1024
    private val SESSION = Regex("^[A-Za-z0-9_-]{22}$")
    private val B64URL = Regex("^[A-Za-z0-9_-]+$")
    /** GitHub's user codes are `XXXX-XXXX`; a little room either side in case that grows. */
    private val USER_CODE = Regex("^[A-Z0-9]{4,8}-[A-Z0-9]{4,8}$")
    private val KEYS = setOf("v", "r", "s", "k", "u")

    private const val NOT_OURS = "That is not a Yantra pairing code. Open Yantra on your laptop and scan the code it shows."

    /**
     * [allowLocalHttp] lets `http://` through to loopback and private-network hosts — the emulator's
     * `10.0.2.2`, a laptop on the same Wi-Fi running `wrangler dev`. Pass true only from a
     * debuggable build.
     */
    fun parse(text: String, allowLocalHttp: Boolean = false): ParsedInvite {
        val raw = text.trim()
        if (raw.length > MAX_LENGTH || !raw.startsWith(PREFIX)) return ParsedInvite.Bad(NOT_OURS)

        val fields = HashMap<String, String>()
        for (part in raw.removePrefix(PREFIX).split('&')) {
            val eq = part.indexOf('=')
            if (eq <= 0) return ParsedInvite.Bad(NOT_OURS)
            val key = part.substring(0, eq)
            val value = runCatching { URLDecoder.decode(part.substring(eq + 1), "UTF-8") }.getOrNull()
                ?: return ParsedInvite.Bad(NOT_OURS)
            if (key !in KEYS || fields.put(key, value) != null) return ParsedInvite.Bad(NOT_OURS)
        }
        if (fields.keys != KEYS) return ParsedInvite.Bad(NOT_OURS)

        if (fields["v"] != "1") {
            return ParsedInvite.Bad("This laptop speaks a newer pairing version. Update Yantra on this phone.")
        }
        val relay = relayOf(fields.getValue("r"), allowLocalHttp)
            ?: return ParsedInvite.Bad("This code points somewhere Yantra does not send anything. Scan the code on your own laptop.")
        val sid = fields.getValue("s").takeIf { SESSION.matches(it) } ?: return ParsedInvite.Bad(NOT_OURS)
        val key = fields.getValue("k").takeIf { B64URL.matches(it) }
            ?.let { runCatching { Base64.getUrlDecoder().decode(it) }.getOrNull() }
            ?.takeIf { it.size == 65 && it[0] == 0x04.toByte() }
            ?: return ParsedInvite.Bad(NOT_OURS)
        val code = fields.getValue("u").takeIf { USER_CODE.matches(it) } ?: return ParsedInvite.Bad(NOT_OURS)
        return ParsedInvite.Ok(PairInvite(relay, sid, key, code))
    }

    /** The relay as a clean origin-plus-path, or null if it is not one this phone will post to. */
    private fun relayOf(text: String, allowLocalHttp: Boolean): String? {
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
        when (uri.scheme?.lowercase()) {
            "https" -> {}
            "http" -> if (!allowLocalHttp || !isLocal(host)) return null
            else -> return null
        }
        return text.trimEnd('/')
    }

    private fun isLocal(host: String): Boolean {
        if (host == "localhost" || host == "10.0.2.2" || host.startsWith("127.")) return true
        val parts = host.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        return parts[0] == 10 || (parts[0] == 192 && parts[1] == 168) || (parts[0] == 172 && parts[1] in 16..31)
    }
}
