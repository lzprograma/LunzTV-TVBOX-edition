/*
 * LunzTV six-digit activation with offline ECDSA entitlement verification.
 *
 * The short code is an opaque, random reference. The API resolves it to the signed
 * entitlement; the APK verifies that entitlement with the pinned ECDSA P-256 public key.
 * The private signing key remains exclusively in the Termux issuer.
 */
package app.opentv.core

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.TimeUnit

object LicenseManager {
    // SubjectPublicKeyInfo DER, ECDSA P-256. The matching private key stays in Termux.
    private const val PUBLIC_KEY_DER_BASE64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEW6Vr0eyMCN7qZc+gs1lasJzA2EjVUvlVSl11J+Vf7ykur2efdJk53mDu7AMKPY80hUkkJ1D4Z6nx+rSP/2s32w=="

    private const val VALIDATE_URL = "https://lunztv-license-api.vercel.app/api/validate"
    private const val PREFS_NAME = "lunztv_license"
    private const val KEY_ACTIVATED = "activated"
    private const val KEY_TYPE = "license_type"
    private const val KEY_EXPIRES = "license_expires"
    private const val KEY_ID = "license_id"
    private const val KEY_TOKEN = "signed_entitlement"
    private const val KEY_LAST_SEEN = "last_seen_at"
    private const val CLOCK_SKEW_TOLERANCE_MS = 5 * 60 * 1000L

    internal data class LicenseInfo(
        val id: String,
        val type: String,
        val expiresAtMillis: Long,
    )

    private val publicKey by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val encoded = Base64.decode(PUBLIC_KEY_DER_BASE64, Base64.DEFAULT)
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(encoded))
    }

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Verifies a previously cached signed entitlement offline.
     * Legacy activations from the earlier signed-token release remain supported.
     */
    fun isActivated(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ACTIVATED, false)) return false

        val now = System.currentTimeMillis()
        val lastSeen = prefs.getLong(KEY_LAST_SEEN, 0L)
        if (lastSeen > 0L && now + CLOCK_SKEW_TOLERANCE_MS < lastSeen) {
            clearActivation(prefs)
            return false
        }

        val cachedToken = prefs.getString(KEY_TOKEN, null)
        if (cachedToken != null) {
            val license = verifyToken(cachedToken, now)
            if (license == null) {
                clearActivation(prefs)
                return false
            }
            prefs.edit().putLong(KEY_LAST_SEEN, maxOf(now, lastSeen)).apply()
            return true
        }

        // Backward compatibility for signed licenses activated by the previous app version.
        val type = prefs.getString(KEY_TYPE, null)
        if (type == null) {
            clearActivation(prefs)
            return false
        }
        val expires = prefs.getLong(KEY_EXPIRES, 0L)
        val valid = when (type) {
            "PERMANENT" -> expires == 0L
            "MONTHLY" -> expires > now
            else -> false
        }
        if (!valid) clearActivation(prefs)
        else prefs.edit().putLong(KEY_LAST_SEEN, maxOf(now, lastSeen)).apply()
        return valid
    }

    /**
     * A six-digit code must be checked online once. The API returns the matching signed
     * entitlement; the app verifies its ECDSA/SHA-256 signature and caches it for offline use.
     */
    suspend fun activate(context: Context, submittedCode: String): Boolean =
        withContext(Dispatchers.IO) {
            val code = submittedCode.trim()
            if (!code.matches(Regex("[0-9]{6}"))) return@withContext false

            val requestBody = JSONObject().put("code", code).toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(VALIDATE_URL)
                .header("Accept", "application/json")
                .post(requestBody)
                .build()

            val verified = try {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        null
                    } else {
                        val responseText = response.body?.string()
                        val token = if (responseText.isNullOrBlank()) {
                            ""
                        } else {
                            JSONObject(responseText).optString("token", "")
                        }
                        verifyToken(token)?.let { license -> token to license }
                    }
                }
            } catch (_: Exception) {
                null
            } ?: return@withContext false

            val (token, license) = verified
            val now = System.currentTimeMillis()
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ACTIVATED, true)
                .putString(KEY_TYPE, license.type)
                .putLong(KEY_EXPIRES, license.expiresAtMillis)
                .putString(KEY_ID, license.id)
                .putString(KEY_TOKEN, token)
                .putLong(KEY_LAST_SEEN, now)
                .apply()
            true
        }

    private fun clearActivation(prefs: android.content.SharedPreferences) {
        prefs.edit()
            .putBoolean(KEY_ACTIVATED, false)
            .remove(KEY_TYPE)
            .remove(KEY_EXPIRES)
            .remove(KEY_ID)
            .remove(KEY_TOKEN)
            .remove(KEY_LAST_SEEN)
            .apply()
    }

    /** Internal so deterministic signed fixtures can exercise signature verification. */
    internal fun verifyToken(
        rawToken: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): LicenseInfo? = runCatching {
        val token = rawToken.trim()
        require(token.startsWith("lunz-"))
        require(token.length <= 4096)

        val bodyAndSignature = token.removePrefix("lunz-").split('.', limit = 2)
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
