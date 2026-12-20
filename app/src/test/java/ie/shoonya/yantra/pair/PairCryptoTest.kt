package ie.shoonya.yantra.pair

import ie.shoonya.yantra.ui.pair.PairBundle
import ie.shoonya.yantra.ui.pair.PairCrypto
import ie.shoonya.yantra.ui.pair.PairSettings
import ie.shoonya.yantra.ui.pair.PairWorkspace
import ie.shoonya.yantra.ui.pair.encode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.util.Base64

/**
 * The phone's half of the pairing crypto, against `conformance/pair/vector.json` — the same
 * test-only laptop key the web suite uses. With `YANTRA_WRITE_FIXTURES=1` this also writes a fresh
 * Kotlin-sealed envelope into the vector, which `web/src/pair/crypto.test.ts` must then open: that is
 * the Android-encrypt → browser-decrypt check.
 */
class PairCryptoTest {
    private val file: File = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
        .map { File(it, "conformance/pair/vector.json") }
        .first { it.exists() }
    private val vector = Json.parseToJsonElement(file.readText()).jsonObject
    private fun str(k: String) = vector.getValue(k).jsonPrimitive.content
    private val dec = Base64.getUrlDecoder()
    private val laptopKey = dec.decode(str("laptopPublic"))
    private val laptopPrivate = PairCrypto.privateKey(dec.decode(vector.getValue("laptopPrivateJwk").jsonObject.getValue("d").jsonPrimitive.content))
    private val sid = str("sid")

    @Test fun `derives the number the browser shows`() {
        assertEquals(str("code"), PairCrypto.confirmationCode(laptopKey))
    }

    @Test fun `seals a parcel the laptop's key opens, and writes the shared vector`() {
        val plaintext = str("plaintext").toByteArray()
        val envelope = PairCrypto.seal(laptopKey, sid, plaintext)
        assertArrayEquals(plaintext, PairCrypto.open(laptopPrivate, laptopKey, sid, envelope))

        if (System.getenv("YANTRA_WRITE_FIXTURES") == "1") {
            val next = JsonObject(vector + ("envelope" to JsonPrimitive(envelope.decodeToString())))
            file.writeText(Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), next) + "\n")
        }
    }

    @Test fun `opens the envelope already in the vector`() {
        val envelope = vector["envelope"]?.takeIf { it !is JsonNull } ?: return
        assertArrayEquals(
            str("plaintext").toByteArray(),
            PairCrypto.open(laptopPrivate, laptopKey, sid, envelope.jsonPrimitive.content.toByteArray()),
        )
    }

    @Test fun `a parcel is bound to its session`() {
        val envelope = PairCrypto.seal(laptopKey, sid, "x".toByteArray())
        assertThrows(Exception::class.java) {
            PairCrypto.open(laptopPrivate, laptopKey, "AAAAAAAAAAAAAAAAAAAAAA", envelope)
        }
    }

    @Test fun `refuses a key that is not on the curve`() {
        val bad = laptopKey.copyOf().also { it[64] = (it[64].toInt() xor 1).toByte() }
        assertThrows(IllegalArgumentException::class.java) { PairCrypto.seal(bad, sid, "x".toByteArray()) }
    }

    @Test fun `hkdf matches RFC 5869 test case 1`() {
        fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val okm = PairCrypto.hkdf(
            ikm = hex("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b"),
            salt = hex("000102030405060708090a0b0c"),
            info = hex("f0f1f2f3f4f5f6f7f8f9"),
            length = 42,
        )
        assertArrayEquals(hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"), okm)
    }

    @Test fun `the bundle carries names and places and no credential`() {
        val text = PairBundle(
            ack = "WDJB-MJHT", login = "octocat", method = "Full", device = "Pixel",
            workspaces = listOf(PairWorkspace("Personal", "octocat/yantra-tasks", color = "Moss")),
            settings = PairSettings("DARK", "RANI"),
        ).encode().decodeToString()
        assertEquals(
            """{"v":1,"ack":"WDJB-MJHT","login":"octocat","method":"Full","device":"Pixel","workspaces":[{"name":"Personal","slug":"octocat/yantra-tasks","branch":"yantra-tasks","color":"Moss"}],"settings":{"theme":"DARK","accent":"RANI"}}""",
            text,
        )
    }
}
