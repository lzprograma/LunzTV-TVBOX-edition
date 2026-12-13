/*
 * LunzTV offline license verification.
 *
 * Tokens are issued by the maintainer's Termux tool and signed with ECDSA P-256.
 * The APK contains only the public key; the private key must never be committed.
 */
package app.opentv.core

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

object LicenseManager {
    // SubjectPublicKeyInfo DER, ECDSA P-256. The matching private key stays with the issuer.
    private const val PUBLIC_KEY_DER_BASE64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEW6Vr0eyMCN7qZc+gs1lasJzA2EjVUvlVSl11J+Vf7ykur2efdJk53mDu7AMKPY80hUkkJ1D4Z6nx+rSP/2s32w=="

    private const val TOKEN_PREFIX = "lunz-"
    private const val PREFS_NAME = "lunztv_license"
    private const val KEY_ACTIVATED = "activated"
    private const val KEY_TYPE = "license_type"
    private const val KEY_EXPIRES = "license_expires"
    private const val KEY_ID = "license_id"

    internal data class LicenseInfo(
        val id: String,
        val type: String,
        val expiresAtMillis: Long,
    )

    private val publicKey by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val encoded = Base64.decode(PUBLIC_KEY_DER_BASE64, Base64.DEFAULT)
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(encoded))
    }

    /**
     * Old installations that were already activated by the previous 6841 test gate remain
     * activated. New installations must present a signed token; the old public code is not
     * accepted as a fresh activation.
     */
    fun isActivated(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ACTIVATED, false)) return false

        val type = prefs.getString(KEY_TYPE, null) ?: return true
        val expires = prefs.getLong(KEY_EXPIRES, 0L)
        val valid = when (type) {
            "PERMANENT" -> expires == 0L
            "MONTHLY" -> expires > System.currentTimeMillis()
            else -> false
        }
        if (!valid) {
            prefs.edit()
                .putBoolean(KEY_ACTIVATED, false)
                .remove(KEY_TYPE)
                .remove(KEY_EXPIRES)
                .remove(KEY_ID)
                .apply()
        }
        return valid
    }

    fun activate(context: Context, submittedCode: String): Boolean {
        val license = verifyToken(submittedCode.trim()) ?: return false
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ACTIVATED, true)
            .putString(KEY_TYPE, license.type)
            .putLong(KEY_EXPIRES, license.expiresAtMillis)
            .putString(KEY_ID, license.id)
            .apply()
        return true
    }

    /** Internal so deterministic signed fixtures can exercise verification in unit tests. */
    internal fun verifyToken(rawToken: String, nowMillis: Long = System.currentTimeMillis()): LicenseInfo? =
        runCatching {
            val token = rawToken.trim()
            require(token.startsWith(TOKEN_PREFIX))
            require(token.length <= 4096)

            val bodyAndSignature = token.removePrefix(TOKEN_PREFIX).split('.', limit = 2)
            require(bodyAndSignature.size == 2)
            val payloadBytes = Base64.decode(
                bodyAndSignature[0],
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
            )
            val signatureBytes = Base64.decode(
                bodyAndSignature[1],
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
            )
            require(payloadBytes.isNotEmpty() && payloadBytes.size <= 1024)
            require(signatureBytes.isNotEmpty())

            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(publicKey)
            verifier.update(payloadBytes)
            require(verifier.verify(signatureBytes))

            val payload = JSONObject(String(payloadBytes, StandardCharsets.UTF_8))
            require(payload.optInt("version", -1) == 1)
            val type = payload.optString("type", "")
            val expires = payload.optLong("expires", -1L)
            val id = payload.optString("id", "")
            require(id.isNotBlank() && id.length <= 128 && id.none(Char::isWhitespace))

            when (type) {
                "PERMANENT" -> require(expires == 0L)
                "MONTHLY" -> require(expires > nowMillis)
                else -> error("Unsupported license type")
            }
            LicenseInfo(id = id, type = type, expiresAtMillis = expires)
        }.getOrNull()
}
