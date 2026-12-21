package com.example.secmon.core

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** v4.0.19 no-ADB tv-display companion: MediaProjection capture +
 *  AccessibilityService input, loopback only to tv-display server
 *  (127.0.0.1:8796). Pair once with `tv-display companion-code`.
 *  Consent dialog every session is Android-mandated; accessibility
 *  enabled once in Settings. Manual start/stop only, no auto loops
 *  beyond the user-started session. Token private, never shown. */
object CompanionLogic {
    const val BASE = "http://127.0.0.1:8796"
    const val MAX_DIM = 1600
    const val JPEG_Q = 75
    fun clamp01(v: Double): Float = v.coerceIn(0.0, 1.0).toFloat()
    fun scaled(w: Int, h: Int, maxDim: Int = MAX_DIM): Pair<Int, Int> {
        if (w <= 0 || h <= 0) return 0 to 0
        val m = maxOf(w, h); if (m <= maxDim) return w to h
        val s = maxDim.toDouble() / m
        return maxOf(1, (w * s).toInt()) to maxOf(1, (h * s).toInt())
    }
    /** Gesture duration ms by type; 0 = not a gesture. */
    fun durationMs(type: String): Long = when (type) {
        "tap" -> 60L; "longpress" -> 550L; "swipe", "scroll" -> 280L
        "drag" -> 450L; else -> 0L }
    /** Global action code for key events; -1 = node action / unknown. */
    fun globalAction(key: String): Int = when (key.lowercase()) {
        "back" -> AccessibilityService.GLOBAL_ACTION_BACK
        "home" -> AccessibilityService.GLOBAL_ACTION_HOME
        "recents", "app_switch" -> AccessibilityService.GLOBAL_ACTION_RECENTS
        else -> -1 }
    fun nodeAction(key: String): Int = when (key.lowercase()) {
        "copy" -> AccessibilityNodeInfo.ACTION_COPY
        "cut" -> AccessibilityNodeInfo.ACTION_CUT
        "paste" -> AccessibilityNodeInfo.ACTION_PASTE
        "select_all", "selectall" -> AccessibilityNodeInfo.ACTION_SET_SELECTION
        else -> -1 }
    fun validCode(code: String): Boolean =
        code.length == 6 && code.all { it.isDigit() }
}

object CompanionStore {
    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences("companion", Context.MODE_PRIVATE)
    fun token(ctx: Context): String = prefs(ctx).getString("token", "") ?: ""
    fun paired(ctx: Context): Boolean = token(ctx).isNotBlank()
    fun save(ctx: Context, token: String) {
        prefs(ctx).edit().putString("token", token).apply() }
    fun clear(ctx: Context) { prefs(ctx).edit().remove("token").apply() }
}

object CompanionClient {
    private fun conn(path: String, method: String, token: String = ""):
            HttpURLConnection {
        val c = URL(CompanionLogic.BASE + path).openConnection()
                as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 3000
        c.readTimeout = 4000
        if (token.isNotBlank()) c.setRequestProperty("X-Dash-Token", token)
        return c
    }
    /** Exchange 6-digit code for dash token. Returns verdict, no token shown. */
    fun pair(ctx: Context, code: String): String {
        if (!CompanionLogic.validCode(code.trim()))
            return "VERDICT companion pair FAILED. ERROR: code must be 6 digits"
        return try {
            val c = conn("/companion/pair", "POST")
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(
                JSONObject().put("code", code.trim()).toString()
                    .toByteArray()) }
            val body = (if (c.responseCode in 200..299) c.inputStream
                        else c.errorStream)?.bufferedReader()?.readText() ?: ""
            val tok = JSONObject(body).optString("token")
            if (tok.isBlank())
                "VERDICT companion pair FAILED. ERROR: code refused/expired — run tv-display companion-code again"
            else { CompanionStore.save(ctx, tok)
                "VERDICT companion paired. ERROR: none — enable Accessibility, tap START COMPANION" }
        } catch (e: Exception) {
            "VERDICT companion pair FAILED. ERROR: tv-display server not reachable on loopback — run MONITOR first" }
    }
    fun postFrame(token: String, jpeg: ByteArray, w: Int, h: Int): Boolean =
        try {
            val c = conn("/companion/frame", "POST", token)
            c.doOutput = true
            c.setRequestProperty("Content-Type", "image/jpeg")
            c.setRequestProperty("X-Frame-W", w.toString())
            c.setRequestProperty("X-Frame-H", h.toString())
            c.outputStream.use { it.write(jpeg) }
            c.responseCode in 200..299
        } catch (e: Exception) { false }
    fun pollInput(token: String): List<JSONObject> = try {
        val c = conn("/companion/input", "GET", token)
        if (c.responseCode !in 200..299) emptyList()
        else {
            val arr = JSONObject(c.inputStream.bufferedReader().readText())
                .optJSONArray("events")
            if (arr == null) emptyList()
            else (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        }
    } catch (e: Exception) { emptyList() }
}

class CompanionAccessibility : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onDestroy() { if (instance === this) instance = null
        super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    fun dispatch(ev: JSONObject, screenW: Int, screenH: Int) {
        val type = ev.optString("type")
        if (type == "key") {
            val key = ev.optString("key", ev.optString("name"))
            val g = CompanionLogic.globalAction(key)
            if (g >= 0) { performGlobalAction(g); return }
            val n = CompanionLogic.nodeAction(key)
            if (n >= 0) {
                val node = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    ?: rootInActiveWindow
                if (n == AccessibilityNodeInfo.ACTION_SET_SELECTION) {
                    val len = node?.text?.length ?: 0
                    val args = android.os.Bundle().apply {
                        putInt(AccessibilityNodeInfo
                            .ACTION_ARGUMENT_SELECTION_START_INT, 0)
                        putInt(AccessibilityNodeInfo
                            .ACTION_ARGUMENT_SELECTION_END_INT, len) }
                    node?.performAction(n, args)
                } else node?.performAction(n)
            }
            return
        }
        val dur = CompanionLogic.durationMs(type); if (dur == 0L) return
        val x1 = CompanionLogic.clamp01(ev.optDouble("x", .5)) * screenW
        val y1 = CompanionLogic.clamp01(ev.optDouble("y", .5)) * screenH
        val x2 = CompanionLogic.clamp01(
            ev.optDouble("x2", ev.optDouble("x", .5))) * screenW
        val y2 = CompanionLogic.clamp01(
            ev.optDouble("y2", ev.optDouble("y", .5))) * screenH
        val path = Path().apply { moveTo(x1, y1)
            if (type != "tap" && type != "longpress") lineTo(x2, y2) }
        dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, dur))
            .build(), null, null)
    }
    companion object {
        @Volatile var instance: CompanionAccessibility? = null
        fun enabled(ctx: Context): Boolean {
            val s = android.provider.Settings.Secure.getString(
                ctx.contentResolver,
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            return s.contains(ctx.packageName) &&
                s.contains("CompanionAccessibility")
        }
    }
}

class CompanionService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private val running = AtomicBoolean(false)
    private val pool = Executors.newFixedThreadPool(2)
    private var screenW = 1080; private var screenH = 2400
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int,
                                startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33)
            intent?.getParcelableExtra("data", Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra("data")
        val code = intent?.getIntExtra("code", 0) ?: 0
        if (data == null) { stopSelf(); return START_NOT_STICKY }
        startForeground(NOTIF_ID, notification(),
            if (Build.VERSION.SDK_INT >= 29)
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            else 0)
        val mpm = getSystemService(MediaProjectionManager::class.java)
        projection = mpm.getMediaProjection(code, data)
        val wm = getSystemService(WindowManager::class.java)
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(metrics)
        screenW = metrics.widthPixels; screenH = metrics.heightPixels
        val (cw, ch) = CompanionLogic.scaled(screenW, screenH)
        reader = ImageReader.newInstance(cw, ch, PixelFormat.RGBA_8888, 2)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() } },
            Handler(Looper.getMainLooper()))
        display = projection?.createVirtualDisplay("core-companion",
            cw, ch, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader?.surface, null, null)
        running.set(true); CompanionState.live = true
        pool.execute { frameLoop(cw, ch) }
        pool.execute { inputLoop() }
        return START_NOT_STICKY
    }
    private fun frameLoop(w: Int, h: Int) {
        val token = CompanionStore.token(this)
        var lastHash = 0
        while (running.get()) {
            try {
                val img = reader?.acquireLatestImage()
                if (img == null) { Thread.sleep(50); continue }
                val plane = img.planes[0]
                val rowStride = plane.rowStride
                val pixStride = plane.pixelStride
                val bmpW = w + (rowStride - pixStride * w) / pixStride
                val bmp = Bitmap.createBitmap(bmpW, h,
                    Bitmap.Config.ARGB_8888)
                bmp.copyPixelsFromBuffer(plane.buffer); img.close()
                val crop = if (bmpW == w) bmp
                    else Bitmap.createBitmap(bmp, 0, 0, w, h)
                val hash = crop.getPixel(w / 2, h / 2) * 31 +
                    crop.getPixel(w / 4, h / 4)
                if (hash != lastHash) {
                    lastHash = hash
                    val out = ByteArrayOutputStream()
                    crop.compress(Bitmap.CompressFormat.JPEG,
                        CompanionLogic.JPEG_Q, out)
                    CompanionClient.postFrame(token, out.toByteArray(), w, h)
                }
                if (crop !== bmp) crop.recycle(); bmp.recycle()
                Thread.sleep(66) // ~15fps cap, server bucket 30fps
            } catch (e: Exception) { Thread.sleep(200) }
        }
    }
    private fun inputLoop() {
        val token = CompanionStore.token(this)
        while (running.get()) {
            CompanionClient.pollInput(token).forEach { ev ->
                CompanionAccessibility.instance?.dispatch(ev, screenW, screenH) }
            Thread.sleep(150)
        }
    }
    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL,
            "CORE companion", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("CORE companion — TV display live (no ADB)")
            .setContentText("Tap STOP COMPANION in CORE to end")
            .setSmallIcon(android.R.drawable.ic_menu_view).build()
    }
    override fun onDestroy() {
        running.set(false); CompanionState.live = false
        display?.release(); reader?.close(); projection?.stop()
        pool.shutdownNow(); super.onDestroy()
    }
    companion object {
        const val ACTION_STOP = "com.example.secmon.COMPANION_STOP"
        private const val CHANNEL = "companion"; private const val NOTIF_ID = 418
        fun stop(ctx: Context): String {
            ctx.startService(Intent(ctx, CompanionService::class.java)
                .setAction(ACTION_STOP))
            return "VERDICT companion stopped. ERROR: none" }
    }
}

object CompanionState { @Volatile var live = false }
