package com.example.secmon.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.method.ScrollingMovementMethod
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.secmon.data.Store
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Temporary floating DEBUG console — a draggable overlay that tails CORE's
 *  live event log + last crash in real time, so problems can be watched on
 *  screen instead of pulled from logcat. Same overlay plumbing as StatusFloat. */
object DebugFloat {
    const val ACTION_STOP = "com.example.secmon.DEBUG_FLOAT_STOP"
    const val ACTION_REFRESH = "com.example.secmon.DEBUG_FLOAT_REFRESH"
    private const val PREFS = "debug_float"

    fun canOverlay(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)
    private fun overlaySettings(ctx: Context) {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:" + ctx.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    fun running(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("running", false)
    fun openIntent(ctx: Context): Intent =
        ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
            ?: Intent().setClassName(ctx, "com.example.secmon.ui.MainActivity")

    fun start(ctx: Context): String {
        if (!canOverlay(ctx)) { overlaySettings(ctx)
            return "WARN overlay permission needed — allow CORE 'Display over other apps', then Debug float again" }
        return CrashGuard.guard(ctx, "debug-float-start",
            "WARN debug-float start blocked by Android — open CORE and tap again (logged)") {
            ctx.startForegroundService(Intent(ctx, DebugFloatService::class.java))
            "OK debug float starting — tails live log + last crash" }
    }
    fun stop(ctx: Context): String {
        ctx.stopService(Intent(ctx, DebugFloatService::class.java))
        return "OK debug float closed"
    }
    fun toggle(ctx: Context): String = if (running(ctx)) stop(ctx) else start(ctx)
}

class DebugFloatService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main +
        CrashGuard.handler(this, "debug-float-scope"))
    private var wm: WindowManager? = null
    private var root: FrameLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var logView: TextView? = null
    private var pollJob: Job? = null
    private val prefs get() = getSharedPreferences("debug_float", MODE_PRIVATE)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
        CrashGuard.guard(this, "debug-float-fgs", Unit) { startForegroundCompat() }
        if (!DebugFloat.canOverlay(this)) { stopSelf(); return }
        val shown = CrashGuard.guard(this, "debug-float-window", false) { showWindow(); true }
        if (!shown) { stopSelf(); return }
        prefs.edit().putBoolean("running", true).apply()
        startPolling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            DebugFloat.ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            DebugFloat.ACTION_REFRESH -> startPolling()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        pollJob?.cancel(); scope.cancel()
        root?.let { r -> runCatching { wm?.removeView(r) } }
        root = null
        prefs.edit().putBoolean("running", false).apply()
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val ch = NotificationChannel("debug_float", "Floating debug console",
            NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        fun pi(action: String, code: Int): PendingIntent = PendingIntent.getService(
            this, code, Intent(this, DebugFloatService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 23, DebugFloat.openIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, "debug_float")
            .setContentTitle("CORE debug console")
            .setContentText("Live log + last crash — drag to move")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_rotate, "Refresh", pi(DebugFloat.ACTION_REFRESH, 21))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close", pi(DebugFloat.ACTION_STOP, 22))
            .build()
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(9, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(9, n)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun screenW(): Int = resources.displayMetrics.widthPixels
    private fun screenH(): Int = resources.displayMetrics.heightPixels

    private fun pill(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label; textSize = 13f; setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(StatusLogic.STRIPE_LO); cornerRadius = dp(14).toFloat()
                setStroke(dp(1), StatusLogic.STRIPE) }
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { onClick() }
        }

    private fun showWindow() {
        wm = getSystemService(WindowManager::class.java)
        val w = StatusLogic.clampW(prefs.getInt("w", dp(360)), screenW())
        val h = StatusLogic.clampH(prefs.getInt("h", dp(380)), screenH())
        params = WindowManager.LayoutParams(w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("x", dp(10)).coerceIn(0, maxOf(0, screenW() - w / 2))
            y = prefs.getInt("y", dp(60)).coerceIn(0, maxOf(0, screenH() - 160))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(StatusLogic.MATTE); cornerRadius = dp(16).toFloat()
                setStroke(dp(2), StatusLogic.STRIPE) }
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }
        col.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(StatusLogic.STRIPE_LO, StatusLogic.STRIPE, Color.rgb(0xff, 0x6b, 0x6b)))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(6))
        })
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val title = TextView(this).apply {
            text = "CORE DEBUG"; textSize = 16f; setTextColor(StatusLogic.PHOSPHOR)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        header.addView(title)
        header.addView(pill("⟳") { startPolling() })
        header.addView(pill("⧉") { copyLog() })
        header.addView(pill("✕") { stopSelf() })
        col.addView(header)
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) }
        logView = TextView(this).apply {
            textSize = 10f; setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
            movementMethod = ScrollingMovementMethod()
            setPadding(dp(2), dp(4), dp(2), dp(4))
            text = "debug console starting…"
        }
        scroll.addView(logView)
        col.addView(scroll)
        val frame = FrameLayout(this)
        frame.addView(col, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val grip = TextView(this).apply {
            text = "◢"; textSize = 20f; setTextColor(Color.rgb(0xff, 0x55, 0x66))
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM or Gravity.END) }
        frame.addView(grip)
        root = frame
        attachDrag(header)
        attachResize(grip)
        wm!!.addView(frame, params)
    }

    private fun attachDrag(v: View) {
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        v.setOnTouchListener { _, e ->
            val p = params ?: return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; true }
                MotionEvent.ACTION_MOVE -> {
                    p.x = startX + (e.rawX - downX).toInt()
                    p.y = startY + (e.rawY - downY).toInt()
                    applyParams(save = false); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { applyParams(); true }
                else -> false
            }
        }
    }
    private fun attachResize(v: View) {
        var downX = 0f; var downY = 0f; var startW = 0; var startH = 0
        v.setOnTouchListener { _, e ->
            val p = params ?: return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startW = p.width; startH = p.height; true }
                MotionEvent.ACTION_MOVE -> {
                    p.width = startW + (e.rawX - downX).toInt()
                    p.height = startH + (e.rawY - downY).toInt()
                    applyParams(save = false); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { applyParams(); true }
                else -> false
            }
        }
    }
    private fun applyParams(save: Boolean = true) {
        val p = params ?: return; val r = root ?: return
        p.width = StatusLogic.clampW(p.width, screenW())
        p.height = StatusLogic.clampH(p.height, screenH())
        p.x = p.x.coerceIn(0, maxOf(0, screenW() - p.width / 2))
        p.y = p.y.coerceIn(0, maxOf(0, screenH() - 160))
        runCatching { wm?.updateViewLayout(r, p) }
        if (save) prefs.edit().putInt("x", p.x).putInt("y", p.y)
            .putInt("w", p.width).putInt("h", p.height).apply()
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                val text = withContext(Dispatchers.IO) { buildLog() }
                logView?.text = text
                delay(1500L)
            }
        }
    }

    private fun hhmmss(ts: Long): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ts))

    private fun buildLog(): String = runCatching {
        val sb = StringBuilder()
        sb.append("CORE ").append(CoreVersion.VERSION)
            .append("  ").append(hhmmss(System.currentTimeMillis())).append('\n')
        val last = CrashGuard.lastCrash(this)
        if (last.isNotBlank()) sb.append("⚠ LAST CRASH: ").append(last).append('\n')
        sb.append("──────── live log ────────\n")
        val events = runCatching { Store(this).timeline(120) }.getOrDefault(emptyList())
        if (events.isEmpty()) sb.append("(no events yet)\n")
        else events.forEach { sb.append(hhmmss(it.ts)).append(' ')
            .append(it.kind).append(": ").append(it.text).append('\n') }
        sb.toString()
    }.getOrDefault("debug console error")

    private fun copyLog() {
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("CORE debug", buildLog()))
        }
    }
}
