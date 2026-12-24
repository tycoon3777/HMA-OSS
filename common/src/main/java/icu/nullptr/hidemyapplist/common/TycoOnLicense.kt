package icu.nullptr.hidemyapplist.common

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

object TycoOnLicense {
    private const val PUBLIC_KEY_B64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE5fLcJlH6WOBVs2rg9bBLRRthkhbcyUOSuGVROGm/BRINZ6OPtcWnJhXs4OrAhzRKjKyvyXMpt+fcbPpDQq23ZA=="

    fun computeHwid(
        androidId: String,
        brand: String,
        device: String,
        hardware: String,
        model: String,
    ): String {
        val raw = "TYCOON-OSS|$androidId|$brand|$device|$hardware|$model"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02X".format(it) }.take(12)
        return "TOSS-${hex.substring(0, 4)}-${hex.substring(4, 8)}-${hex.substring(8, 12)}"
    }

    private fun trimLeadingZeros(arr: ByteArray): ByteArray {
        var i = 0
        while (i < arr.size - 1 && arr[i] == 0.toByte()) i++
        val sliced = arr.copyOfRange(i, arr.size)
        return if ((sliced[0].toInt() and 0x80) != 0) {
            byteArrayOf(0) + sliced
        } else {
            sliced
        }
    }

    private fun p1363ToDer(sig64: ByteArray): ByteArray {
        require(sig64.size == 64) { "Invalid signature size" }
        val r = trimLeadingZeros(sig64.copyOfRange(0, 32))
        val s = trimLeadingZeros(sig64.copyOfRange(32, 64))
        val body = ByteArrayOutputStream().apply {
            write(0x02)
            write(r.size)
            write(r)
            write(0x02)
            write(s.size)
            write(s)
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write(0x30)
            if (body.size >= 0x80) write(0x81)
            write(body.size)
            write(body)
        }.toByteArray()
    }

    fun verifyKey(hwid: String, licenseKey: String): Boolean {
        val normalizedHwid = hwid.trim().uppercase()
        val trimmedKey = licenseKey.trim()
        if (normalizedHwid.isEmpty() || !trimmedKey.startsWith("TYC1-")) return false

        return runCatching {
            val b64Part = trimmedKey.removePrefix("TYC1-")
            val sig64 = Base64.decode(
                b64Part,
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
            val derSig = p1363ToDer(sig64)

            val pubBytes = Base64.decode(PUBLIC_KEY_B64, Base64.DEFAULT)
            val pubKey = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(pubBytes))

            val sig = Signature.getInstance("SHA256withECDSA")
            sig.initVerify(pubKey)
            sig.update(normalizedHwid.toByteArray(Charsets.UTF_8))
            sig.verify(derSig)
        }.getOrDefault(false)
    }
}
