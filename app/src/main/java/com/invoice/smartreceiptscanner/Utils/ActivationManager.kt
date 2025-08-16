package com.invoice.smartreceiptscanner.licensing

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import android.util.Base64
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

object ActivationManager {

    private const val TAG = "LIC"

    private const val PREFS = "lic_prefs"
    private const val KEY_TOKEN = "license_token"

    // Keep this secret and unique per app/build.
    private const val SALT =
        "nB9q$3w!FZ2y7E@x^Vt1L8p&Gc*R5h#oKm%Uj4sDdH0"

    // Your endpoint
    private const val ACTIVATE_URL =
        "https://kheloaurjeeto.net/Apps/smart_scanner/activate_app.php"

    // If your PHP checks an API key header, put it here.
    private const val API_KEY = "123456"

    // ---------- Public API ----------

    suspend fun ensureActivated(context: Context): Boolean {
        val token = getToken(context)
        if (token != null) {
            Log.d(TAG, "ensureActivated: found cached token, verifying…")
            if (verifyToken(context, token)) {
                Log.d(TAG, "ensureActivated: cached token valid (no network call)")
                return true
            } else {
                Log.w(TAG, "ensureActivated: cached token INVALID, will try online")
            }
        } else {
            Log.d(TAG, "ensureActivated: no token, will try online")
        }

        val newToken = tryActivateOnline(context)
        Log.d(TAG, "ensureActivated: server returned token? ${newToken != null}")
        if (newToken == null) return false

        saveToken(context, newToken)
        val ok = verifyToken(context, newToken)
        Log.d(TAG, "ensureActivated: new token verify -> $ok")
        return ok
    }

    fun isActivated(context: Context): Boolean {
        val token = getToken(context) ?: return false
        return verifyToken(context, token)
    }

    /** For testing: wipe the stored license so next launch hits the server. */
    fun clearToken(context: Context) {
        securePrefs(context).edit().remove(KEY_TOKEN).apply()
        Log.w(TAG, "clearToken: local token removed")
    }

    // ---------- Storage ----------

    private fun getToken(context: Context): String? =
        securePrefs(context).getString(KEY_TOKEN, null)

    private fun saveToken(context: Context, token: String) {
        securePrefs(context).edit().putString(KEY_TOKEN, token).apply()
        Log.d(TAG, "saveToken: token saved (${token.length} chars)")
    }

    /**
     * Secure prefs:
     * - API 23+ → EncryptedSharedPreferences (AES-256)
     * - API 21–22 → normal SharedPreferences (optionally obfuscate if you want)
     */
    private fun securePrefs(context: Context): SharedPreferences {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } else {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    // ---------- Device binding ----------

    private fun deviceHash(context: Context): String {
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "unknown"
        val pkg = context.packageName
        val seed = "$androidId|$pkg|$SALT"
        val sha = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        val hex = sha.joinToString("") { "%02x".format(it) }
        Log.d(TAG, "deviceHash: ${hex.take(8)}…")
        return hex
    }

    // ---------- Public key load (PEM in res/raw/lic_pubkey.pem) ----------

    private fun loadPublicKeyDer(context: Context): ByteArray {
        val resId = context.resources.getIdentifier("lic_pubkey", "raw", context.packageName)
        val pem = context.resources.openRawResource(resId).bufferedReader().use { it.readText() }
        val base64 = pem
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("\\s".toRegex(), "")
        return b64Decode(base64)
    }

    // ---------- JWT (RS256) verification, API 21+ safe ----------

    private fun verifyToken(context: Context, jwt: String): Boolean {
        val TAG = "LIC"
        val LEEWAY_SEC = 120L // allow small clock skew

        try {
            if (jwt.isBlank()) {
                Log.w(TAG, "verifyToken: empty token")
                return false
            }
            Log.d(TAG, "verifyToken: token length=${jwt.length}")

            // 1) Split JWT
            val parts = jwt.split(".")
            if (parts.size != 3) {
                Log.w(TAG, "verifyToken: invalid JWT parts=${parts.size}")
                return false
            }
            val headerB64  = parts[0]
            val payloadB64 = parts[1]
            val sigB64     = parts[2]

            // 2) Decode header & payload (URL-safe Base64)
            val headerJson = try { String(b64UrlDecode(headerB64)) } catch (e: Exception) {
                Log.w(TAG, "verifyToken: header decode failed: ${e.message}")
                return false
            }
            val payloadJson = try { String(b64UrlDecode(payloadB64)) } catch (e: Exception) {
                Log.w(TAG, "verifyToken: payload decode failed: ${e.message}")
                return false
            }

            val header = try { JSONObject(headerJson) } catch (e: Exception) {
                Log.w(TAG, "verifyToken: header JSON invalid: ${e.message}")
                return false
            }
            val obj = try { JSONObject(payloadJson) } catch (e: Exception) {
                Log.w(TAG, "verifyToken: payload JSON invalid: ${e.message}")
                return false
            }

            // Optional: enforce alg
            val alg = header.optString("alg")
            val typ = header.optString("typ")
            Log.d(TAG, "verifyToken: header alg=$alg typ=$typ")
            if (alg != "RS256") {
                Log.w(TAG, "verifyToken: unsupported alg=$alg (expected RS256)")
                return false
            }

            // 3) Signature verify
            val signatureBytes = try { b64UrlDecode(sigB64) } catch (e: Exception) {
                Log.w(TAG, "verifyToken: signature base64 decode failed: ${e.message}")
                return false
            }
            val signedBytes = "${headerB64}.${payloadB64}".toByteArray()

            val pubKeySpec = try { X509EncodedKeySpec(loadPublicKeyDer(context)) } catch (e: Exception) {
                Log.w(TAG, "verifyToken: public key load failed: ${e.message}")
                return false
            }
            val pubKey = try { KeyFactory.getInstance("RSA").generatePublic(pubKeySpec) } catch (e: Exception) {
                Log.w(TAG, "verifyToken: public key build failed: ${e.message}")
                return false
            }

            val sig = Signature.getInstance("SHA256withRSA")
            sig.initVerify(pubKey)
            sig.update(signedBytes)
            val sigOk = sig.verify(signatureBytes)
            if (!sigOk) {
                Log.w(TAG, "verifyToken: signature invalid")
                return false
            }
            Log.d(TAG, "verifyToken: signature OK")

            // 4) Claims checks
            val expectedHash = deviceHash(context)
            val gotHash = obj.optString("deviceHash")
            Log.d(TAG, "verifyToken: deviceHash expected=${expectedHash.take(8)}… got=${gotHash.take(8)}…")
            if (gotHash != expectedHash) {
                Log.w(TAG, "verifyToken: deviceHash mismatch")
                return false
            }

            val nowSec = System.currentTimeMillis() / 1000L

            val nbf = obj.optLong("nbf", 0L)
            if (nbf > 0 && nowSec + LEEWAY_SEC < nbf) {
                Log.w(TAG, "verifyToken: not yet valid (nbf=$nbf now=$nowSec)")
                return false
            }

            val exp = obj.optLong("exp", 0L)
            if (exp > 0 && nowSec - LEEWAY_SEC > exp) {
                Log.w(TAG, "verifyToken: token expired (exp=$exp now=$nowSec)")
                return false
            }

            val pkg = obj.optString("pkg")
            Log.d(TAG, "verifyToken: pkg in token='$pkg' app='${context.packageName}'")
            if (pkg.isNotEmpty() && pkg != context.packageName) {
                Log.w(TAG, "verifyToken: pkg mismatch")
                return false
            }

            Log.d(TAG, "verifyToken: OK")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "verifyToken: exception", e)
            return false
        }
    }
    // ---------- One-time online activation ----------

    private suspend fun tryActivateOnline(context: Context): String? =
        suspendCancellableCoroutine { cont ->
            Log.d(TAG, "tryActivateOnline: calling server…")

            val client = OkHttpClient.Builder()
                .callTimeout(12, TimeUnit.SECONDS)
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()

            val bodyJson = JSONObject().apply {
                put("deviceHash", deviceHash(context))
                put("pkg", context.packageName)
                put("model", Build.MODEL)
                put("brand", Build.BRAND)
                put("os", "Android ${Build.VERSION.RELEASE}")
                put("locale", Locale.getDefault().toLanguageTag())
                put("customerId", "client_b") // change per customer build
            }

            val reqBody = bodyJson
                .toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())

            val req = Request.Builder()
                .url(ACTIVATE_URL)
                .post(reqBody)
                .header("Content-Type", "application/json")
                .header("X-API-Key", API_KEY)
                .build()

            val call = client.newCall(req)
            cont.invokeOnCancellation { call.cancel() }

            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    Log.e(TAG, "tryActivateOnline: network failure: ${e.message}")
                    if (!cont.isCancelled) cont.resume(null)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val code = it.code
                        val txt = it.body?.string().orEmpty()
                        Log.d(TAG, "tryActivateOnline: http=$code body=${txt.take(200)}")
                        if (!it.isSuccessful) {
                            if (!cont.isCancelled) cont.resume(null)
                            return
                        }
                        val token = try {
                            JSONObject(txt).optString("token").takeIf { t -> t.isNotBlank() }
                        } catch (_: Exception) { null }
                        if (!cont.isCancelled) cont.resume(token)
                    }
                }
            })
        }

    // ---------- Base64 helpers (API 21+ compatible) ----------

    /** Standard Base64 (not URL-safe), for PEM decode. */
    private fun b64Decode(b64: String): ByteArray =
        Base64.decode(b64, Base64.DEFAULT)

    /** URL-safe Base64 (no padding, no wrap) used by JWT parts. */
    private fun b64UrlDecode(b64url: String): ByteArray {
        var s = b64url.replace('-', '+').replace('_', '/')
        val pad = (4 - s.length % 4) % 4
        if (pad > 0) s += "=".repeat(pad)
        return Base64.decode(s, Base64.NO_WRAP)
    }
}