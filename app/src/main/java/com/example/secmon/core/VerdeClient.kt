package com.example.secmon.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Verde Portal client, merged into CORE. Node endpoints preserved exactly:
 *  /health /api/login /status /camera/snapshot|stream|mode|health
 *  /security/events|ack|intrusion|lockdown|allowlist
 *  /power/status|optimize|rollback /update/status
 *  v4.0.9: Verde Guard lane REMOVED (deferred). CHECK NODE is
 *  GET /health + GET /status over the tunnel — the old guard
 *  check 403'd ("only the Samsung may control Verde Guard")
 *  because tunnel traffic arrives at verde as 127.0.0.1.
 *  Token: Keystore AES-GCM encrypted, never printed, never in zip/APK. */
object VerdeLogic {
    val ENDPOINTS = listOf(Ports.CAM_BASE)  // tunnel only, no LAN cam path
    fun routeLabel(base: String) = "SSH TUNNEL via Tailscale :8022"
    fun tokenLooksValid(t: String?): Boolean =
        !t.isNullOrBlank() && t.trim().length >= 16 && !t.contains(" ") && !t.contains("<")
    // v4.0.9 node check: health (no auth) + status (session).
    val NODE_CHECK_PATHS = listOf("/health", "/status")
    fun nodeCheckLine(healthCode: Int, version: String, statusCode: Int): String =
        if (healthCode == 200)
            "CHECK NODE OK · health HTTP 200" +
                (if (version.isNotBlank()) " · node v$version" else "") +
                (if (statusCode > 0) " · status HTTP $statusCode"
                 else " · status not checked (Connect first)")
        else "CHECK NODE FAILED · health HTTP $healthCode — tap Connect / core cam restart"
}

data class VerdeState(
    val phase: String = "IDLE", val base: String = "", val detail: String = "Not connected yet",
    val status: JSONObject? = null,
    val events: JSONObject? = null, val healthCode: Int = 0, val loginCode: Int = 0,
    val tokenState: String = "checking", val banner: String = "",
)

class VerdeTokenStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("core_verde", Context.MODE_PRIVATE)
    val deviceId: String get() {
        var id = prefs.getString("device_id", null)
        if (id.isNullOrBlank()) { id = "core-" + UUID.randomUUID().toString().take(12)
            prefs.edit().putString("device_id", id).commit() }
        return id
    }
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry("core_verde_token", null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder("core_verde_token",
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return gen.generateKey()
    }
    fun save(token: String) {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key())
        val ct = c.doFinal(token.trim().toByteArray())
        prefs.edit()
            .putString("tok_iv", android.util.Base64.encodeToString(c.iv, android.util.Base64.NO_WRAP))
            .putString("tok_ct", android.util.Base64.encodeToString(ct, android.util.Base64.NO_WRAP))
            .commit()
    }
    fun token(): String? {
        return try {
        val iv = prefs.getString("tok_iv", null) ?: return null
        val ct = prefs.getString("tok_ct", null) ?: return null
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(),
            GCMParameterSpec(128, android.util.Base64.decode(iv, android.util.Base64.NO_WRAP)))
        String(c.doFinal(android.util.Base64.decode(ct, android.util.Base64.NO_WRAP)))
        } catch (e: Throwable) { null }
    }
    fun clear() {
        prefs.edit().remove("tok_iv").remove("tok_ct").commit()
        try { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            .deleteEntry("core_verde_token") } catch (e: Throwable) {}
    }
}

data class NetResult(val code: Int, val body: String, val cookie: String?)

class VerdeClient(ctx: Context) {
    val store = VerdeTokenStore(ctx.applicationContext)
    @Volatile var cookie: String? = null; private set
    @Volatile var base: String = ""; private set

    suspend fun http(method: String, url: String, cookie: String? = this.cookie,
                     json: String? = null, timeout: Int = 6000,
                     tokenHeader: Boolean = false): NetResult = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method; c.connectTimeout = timeout; c.readTimeout = timeout
            c.setRequestProperty("Accept", "application/json")
            if (cookie != null) c.setRequestProperty("Cookie", cookie)
            if (tokenHeader) store.token()?.let { c.setRequestProperty("X-Node-Token", it) }
            if (json != null) { c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(json.toByteArray()) } }
            val code = c.responseCode
            val stream = if (code in 200..399) c.inputStream else c.errorStream
            val body = stream?.use { inp ->
                val buf = ByteArray(8192); val out = java.io.ByteArrayOutputStream(); var total = 0
                while (true) { val n = inp.read(buf); if (n < 0) break; total += n
                    if (total > 1_000_000) throw Exception("response too large"); out.write(buf, 0, n) }
                out.toString("UTF-8")
            } ?: ""
            NetResult(code, body,
                c.headerFields["Set-Cookie"]?.firstOrNull()?.substringBefore(";"))
        } finally { try { c.disconnect() } catch (e: Throwable) {} }
    }

    /** Tunnel only: 127.0.0.1:18788 over Tailscale SSH :8022 to verde
     *  tailnet. Token login primary (Portal v1.5+). */
    suspend fun connect(tokenOverride: String? = null): VerdeState {
        val token = when {
            VerdeLogic.tokenLooksValid(tokenOverride) -> tokenOverride!!.trim()
            else -> store.token()
        }
        if (token == null) {
            for (b in VerdeLogic.ENDPOINTS) {
                val h = runCatching { http("GET", "$b/health", cookie = null, timeout = 3000) }.getOrNull()
                if (h != null && h.code == 200) return VerdeState("NEED TOKEN", b,
                    "Verde cam tunnel reachable (${VerdeLogic.routeLabel(b)}) but no token saved. " +
                    "Paste node token in Verde tab or run verde-complete.sh to inject it.",
                    healthCode = h.code, tokenState = "none")
            }
            return VerdeState("OFFLINE", "", "Cam tunnel down — run core cam restart (Tailscale SSH :8022 to verde), check Tailscale.",
                tokenState = "none")
        }
        var lastErr = ""
        for (b in VerdeLogic.ENDPOINTS) {
            try {
                val health = http("GET", "$b/health", cookie = null, timeout = 3500)
                if (health.code != 200) { lastErr = "health HTTP ${health.code}"; continue }
                val login = http("POST", "$b/api/login", cookie = null,
                    json = JSONObject().put("token", token)
                        .put("device_id", store.deviceId).toString())
                if (login.code != 200 || login.cookie == null) {
                    lastErr = "login HTTP ${login.code} ${login.body.take(80)}"
                    if (login.body.contains("wrong_token") || login.body.contains("lockdown")) break
                    continue
                }
                cookie = login.cookie; base = b; store.save(token)
                return refresh(VerdeState("LIVE", b,
                    "LIVE token session · ${VerdeLogic.routeLabel(b)}",
                    healthCode = health.code, loginCode = login.code,
                    tokenState = "saved-encrypted"))
            } catch (e: Throwable) { lastErr = e.message ?: "connect failed" }
        }
        return VerdeState("CONNECT FAILED", "", "Connect failed — $lastErr",
            tokenState = if (store.token() != null) "saved-encrypted" else "none")
    }

    suspend fun refresh(prev: VerdeState): VerdeState {
        val b = base.ifBlank { prev.base }; if (b.isBlank() || cookie == null) return prev
        return try {
            val st = http("GET", "$b/status")
            if (st.code == 401) { cookie = null; return connect() }
            val ev = runCatching { http("GET", "$b/security/events") }.getOrNull()
            prev.copy(phase = "LIVE", base = b,
                status = runCatching { JSONObject(st.body) }.getOrNull(),
                events = ev?.let { runCatching { JSONObject(it.body) }.getOrNull() },
                detail = "LIVE · ${VerdeLogic.routeLabel(b)} · status HTTP ${st.code}")
        } catch (e: Throwable) {
            prev.copy(detail = "Refresh failed: ${e.message} — tap Connect")
        }
    }

    /** v4.0.9 CHECK NODE: GET /health (tunnel, no auth) + GET
     *  /status when a session exists. Never the removed guard
     *  lane, so no Samsung-only 403 through the tunnel. */
    suspend fun checkNode(): NetResult {
        val b = base.ifBlank { VerdeLogic.ENDPOINTS[0] }
        val health = http("GET", "$b/health", cookie = null, timeout = 4000)
        val version = runCatching {
            JSONObject(health.body).optString("version", "") }.getOrDefault("")
        val statusCode = if (cookie != null)
            runCatching { http("GET", "$b/status", timeout = 4000).code }
                .getOrDefault(0)
        else 0
        return NetResult(health.code,
            VerdeLogic.nodeCheckLine(health.code, version, statusCode), null)
    }

    suspend fun command(path: String, json: String? = null,
                        tokenHeader: Boolean = false): NetResult {
        val b = base.ifBlank { VerdeLogic.ENDPOINTS[0] }
        return http("POST", "$b$path", json = json ?: "{}", tokenHeader = tokenHeader)
    }

    suspend fun snapshot(): Bitmap? = withContext(Dispatchers.IO) {
        val b = base; val ck = cookie
        if (b.isBlank() || ck == null) return@withContext null
        val c = URL("$b/camera/snapshot?t=${System.currentTimeMillis()}")
            .openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 5000; c.readTimeout = 8000
            c.setRequestProperty("Cookie", ck); c.setRequestProperty("Cache-Control", "no-cache")
            if (c.responseCode != 200) return@withContext null
            val bytes = c.inputStream.use { it.readBytes() }
            if (bytes.size > 4_000_000) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 16..4096 || bounds.outHeight !in 16..4096)
                return@withContext null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 1280) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                BitmapFactory.Options().apply {
                    inSampleSize = sample; inPreferredConfig = Bitmap.Config.RGB_565 })
        } catch (e: Throwable) { null }
        finally { try { c.disconnect() } catch (e: Throwable) {} }
    }
}
