package ie.shoonya.yantra.pair

import ie.shoonya.yantra.ui.pair.PairPayload
import ie.shoonya.yantra.ui.pair.ParsedInvite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder

/**
 * The QR code is the one input on this path that a stranger can write, so the parser is tested for
 * what it refuses as much as for what it reads. The good case is the exact text
 * `web/src/pair/payload.ts` produces.
 */
class PairPayloadTest {
    private val key = "BM_ITEeraIdZW4mlN76Ng6k4PTIr07LNh79TXDmXIXFybEalw5T16qz2vJX52tDTYwCT-3Ra8YuOonKgKdHnd7Y"
    private val sid = "lK2e-XzInWXTWn7rlZiC1Q"

    private fun link(
        v: String = "1",
        r: String = "https://yantra-relay.example.workers.dev",
        s: String = sid,
        k: String = key,
        u: String = "WDJB-MJHT",
        extra: String = "",
    ) = "yantra://pair?v=$v&r=${URLEncoder.encode(r, "UTF-8")}&s=$s&k=$k&u=$u$extra"

    private fun ok(text: String, local: Boolean = false) =
        (PairPayload.parse(text, local) as? ParsedInvite.Ok)?.invite
            ?: throw AssertionError("refused: ${PairPayload.parse(text, local)}")

    private fun refused(text: String, local: Boolean = false) =
        assertTrue("accepted: $text", PairPayload.parse(text, local) is ParsedInvite.Bad)

    @Test fun `reads what the web app writes`() {
        // Byte for byte what URLSearchParams in qrText() produces.
        val invite = ok("yantra://pair?v=1&r=https%3A%2F%2Fyantra-relay.example.workers.dev&s=$sid&k=$key&u=WDJB-MJHT")
        assertEquals("https://yantra-relay.example.workers.dev", invite.relay)
        assertEquals(sid, invite.sessionId)
        assertEquals(65, invite.laptopKey.size)
        assertEquals(0x04.toByte(), invite.laptopKey[0])
        assertEquals("WDJB-MJHT", invite.userCode)
    }

    @Test fun `drops a trailing slash from the relay`() {
        assertEquals("https://relay.example", ok(link(r = "https://relay.example/")).relay)
    }

    @Test fun `refuses anything that is not a pairing link`() {
        refused("https://batunii.github.io/yantra")
        refused("hello")
        refused("")
        refused(link().replace("yantra://pair?", "yantra://pear?"))
    }

    @Test fun `refuses a newer version with its own sentence`() {
        val bad = PairPayload.parse(link(v = "2")) as ParsedInvite.Bad
        assertTrue(bad.reason, "newer" in bad.reason)
    }

    @Test fun `refuses plain http unless debugging against this machine or the local network`() {
        refused(link(r = "http://relay.example"))
        refused(link(r = "http://10.0.2.2:8787"))
        assertEquals("http://10.0.2.2:8787", ok(link(r = "http://10.0.2.2:8787"), local = true).relay)
        assertEquals("http://192.168.1.20:8787", ok(link(r = "http://192.168.1.20:8787"), local = true).relay)
        refused(link(r = "http://relay.example"), local = true)
        refused(link(r = "ftp://relay.example"))
        refused(link(r = "https://user:pw@relay.example"))
        refused(link(r = "https://relay.example?x=1"))
        refused(link(r = "javascript:alert(1)"))
    }

    @Test fun `refuses a session id that is not 128 bits`() {
        refused(link(s = "short"))
        refused(link(s = sid + "A"))
        refused(link(s = "lK2e/XzInWXTWn7rlZiC1Q"))
    }

    @Test fun `refuses a key that is not an uncompressed P-256 point`() {
        refused(link(k = key.dropLast(4)))
        refused(link(k = "A" + key.drop(1)))
        refused(link(k = "not base64!"))
    }

    @Test fun `refuses a user code GitHub would not issue`() {
        refused(link(u = "wdjb-mjht"))
        refused(link(u = "WDJBMJHT"))
        refused(link(u = "<script>"))
    }

    @Test fun `refuses repeated, missing and unknown fields`() {
        refused(link(extra = "&u=AAAA-BBBB"))
        refused(link(extra = "&x=1"))
        refused("yantra://pair?v=1&s=$sid&k=$key&u=WDJB-MJHT")
        refused(link() + "&")
    }

    @Test fun `refuses an oversized code`() {
        refused(link(r = "https://relay.example/" + "a".repeat(1100)))
    }
}
