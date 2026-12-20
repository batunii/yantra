package ie.shoonya.yantra.ui.pair

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Seals the pairing bundle so only the laptop's browser tab can open it.
 *
 * ECDH on P-256 between a throwaway key made here and the laptop's key from the QR code, HKDF-SHA256
 * into an AES-256-GCM key, and the session id bound in as associated data so a parcel cannot be
 * replayed into another session. The relay carries the result and can read none of it.
 *
 * **The browser half is `web/src/pair/crypto.ts`, and every constant here must match it byte for
 * byte.** `conformance/pair/vector.json` holds an envelope sealed by this code that the web tests
 * open; `PairCryptoTest` rewrites it with `YANTRA_WRITE_FIXTURES=1`.
 *
 * Plain JCA, nothing added to the APK: P-256, HMAC-SHA256 and AES-GCM are in every Android since 1.
 */
object PairCrypto {
    const val VERSION = 1
    private const val HKDF_INFO = "yantra-pair v1"
    private const val AAD_PREFIX = "yantra-pair v1|"
    private const val CODE_LABEL = "yantra-pair code v1"

    @Serializable
    data class Envelope(val v: Int, val epk: String, val n: String, val ct: String)

    private val json = Json { ignoreUnknownKeys = true }
    private val random = SecureRandom()

    /** The six digits both screens show: SHA-256(label ‖ key), first four bytes, mod a million. */
    fun confirmationCode(laptopKey: ByteArray): String {
        val h = MessageDigest.getInstance("SHA-256").digest(CODE_LABEL.toByteArray() + laptopKey)
        val n = ((h[0].toLong() and 0xFF) shl 24) or ((h[1].toLong() and 0xFF) shl 16) or
            ((h[2].toLong() and 0xFF) shl 8) or (h[3].toLong() and 0xFF)
        val s = (n % 1_000_000).toString().padStart(6, '0')
        return "${s.substring(0, 3)} ${s.substring(3)}"
    }

    /** Seals [plaintext] for the laptop that showed [laptopKey] in session [sessionId]. Returns the envelope's JSON bytes. */
    fun seal(laptopKey: ByteArray, sessionId: String, plaintext: ByteArray): ByteArray {
        val laptop = publicKey(laptopKey)
        val phone = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), random) }
            .generateKeyPair()
        val phoneRaw = raw(phone.public as ECPublicKey)
        val key = aesKey(phone.private, laptop, laptopKey, phoneRaw, sessionId)
        val nonce = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
            updateAAD((AAD_PREFIX + sessionId).toByteArray())
        }
        val ct = cipher.doFinal(plaintext)
        val b64 = Base64.getUrlEncoder().withoutPadding()
        return json.encodeToString(
            Envelope.serializer(),
            Envelope(VERSION, b64.encodeToString(phoneRaw), b64.encodeToString(nonce), b64.encodeToString(ct)),
        ).toByteArray()
    }

    /**
     * The laptop's half. The app never opens a parcel — only the browser does — but the test proves
     * the round trip with it, against the same test-only key the web suite uses.
     */
    internal fun open(laptopPrivate: PrivateKey, laptopKey: ByteArray, sessionId: String, envelope: ByteArray): ByteArray {
        val e = json.decodeFromString(Envelope.serializer(), envelope.decodeToString())
        require(e.v == VERSION) { "unsupported version ${e.v}" }
        val dec = Base64.getUrlDecoder()
        val phoneRaw = dec.decode(e.epk)
        val key = aesKey(laptopPrivate, publicKey(phoneRaw), laptopKey, phoneRaw, sessionId)
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, dec.decode(e.n)))
            updateAAD((AAD_PREFIX + sessionId).toByteArray())
        }.doFinal(dec.decode(e.ct))
    }

    /** A private key from its scalar, for [open] in tests. */
    internal fun privateKey(d: ByteArray): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(BigInteger(1, d), p256()))

    private fun aesKey(ours: PrivateKey, theirs: PublicKey, laptopRaw: ByteArray, phoneRaw: ByteArray, sid: String): SecretKeySpec {
        val shared = KeyAgreement.getInstance("ECDH").apply { init(ours); doPhase(theirs, true) }.generateSecret()
        val okm = hkdf(ikm = shared, salt = sid.toByteArray(), info = HKDF_INFO.toByteArray() + laptopRaw + phoneRaw, length = 32)
        shared.fill(0)
        return SecretKeySpec(okm, "AES")
    }

    /** RFC 5869, SHA-256. One or two blocks is all this ever needs. */
    internal fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(salt, "HmacSHA256")) }.doFinal(ikm)
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(prk, "HmacSHA256")) }
        val out = java.io.ByteArrayOutputStream()
        var t = ByteArray(0)
        var i = 1
        while (out.size() < length) {
            mac.update(t); mac.update(info); mac.update(i.toByte())
            t = mac.doFinal()
            out.write(t)
            i++
        }
        return out.toByteArray().copyOf(length)
    }

    private fun p256(): ECParameterSpec = AlgorithmParameters.getInstance("EC")
        .apply { init(ECGenParameterSpec("secp256r1")) }
        .getParameterSpec(ECParameterSpec::class.java)

    /**
     * An uncompressed point, checked to be on the curve before it is used.
     *
     * Some providers check this inside ECDH and some do not; a point off the curve is the classic
     * way to make a key agreement leak, so it is refused here whatever the provider does.
     */
    internal fun publicKey(raw: ByteArray): PublicKey {
        require(raw.size == 65 && raw[0] == 0x04.toByte()) { "not an uncompressed P-256 point" }
        val x = BigInteger(1, raw.copyOfRange(1, 33))
        val y = BigInteger(1, raw.copyOfRange(33, 65))
        val spec = p256()
        val field = spec.curve.field as java.security.spec.ECFieldFp
        val p = field.p
        require(x < p && y < p) { "coordinate out of range" }
        val lhs = y.modPow(BigInteger.valueOf(2), p)
        val rhs = x.modPow(BigInteger.valueOf(3), p).add(spec.curve.a.multiply(x)).add(spec.curve.b).mod(p)
        require(lhs == rhs) { "point is not on P-256" }
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), spec))
    }

    private fun raw(key: ECPublicKey): ByteArray {
        fun fixed(n: BigInteger): ByteArray {
            val b = n.toByteArray()
            return when {
                b.size == 32 -> b
                b.size > 32 -> b.copyOfRange(b.size - 32, b.size)
                else -> ByteArray(32 - b.size) + b
            }
        }
        return byteArrayOf(0x04) + fixed(key.w.affineX) + fixed(key.w.affineY)
    }
}
