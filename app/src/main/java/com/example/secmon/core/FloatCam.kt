package com.example.secmon.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.secmon.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Floating verde cam (v3.4.0): overlay window over other apps +
 *  home-screen widget/shortcut. Cam ONLY via tunnel 127.0.0.1:18788
 *  (Tailscale SSH :8022), saved encrypted token, no LAN cam path. */
object FloatCamLogic {
    val MODES = listOf("boost", "balanced", "quality")
    val ACTIONS = listOf("expand", "collapse", "close", "snapshot",
        "boost", "balanced", "quality", "drag", "resize")
    fun pollMs(mode: String): Long = when (mode) {
        "boost" -> 1000L; "quality" -> 4000L; else -> 2500L }
    fun nextMode(mode: String): String =
        MODES[(MODES.indexOf(mode).coerceAtLeast(0) + 1) % MODES.size]
    fun clampW(w: Int, screenW: Int): Int =
        w.coerceIn(260, maxOf(260, (screenW * 0.98).toInt()))
    fun clampH(h: Int, screenH: Int): Int =
        h.coerceIn(200, maxOf(200, (screenH * 0.92).toInt()))
    fun clampX(x: Int, w: Int, screenW: Int): Int =
        x.coerceIn(0, maxOf(0, screenW - w / 2))
    fun clampY(y: Int, screenH: Int): Int =
        y.coerceIn(0, maxOf(0, screenH - 160))
    fun expandedW(screenW: Int): Int = (screenW * 0.96).toInt()
    fun expandedH(screenH: Int): Int = (screenH * 0.72).toInt()
}

object FloatCam {
    const val ACTION_TOGGLE = "com.example.secmon.FLOAT_CAM_TOGGLE"
    const val ACTION_STOP = "com.example.secmon.FLOAT_CAM_STOP"
    const val ACTION_EXPAND = "com.example.secmon.FLOAT_CAM_EXPAND"
    fun canOverlay(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)
    fun overlaySettings(ctx: Context) {
        CrashGuard.guard(ctx, "float-cam-overlay-settings", Unit) {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:" + ctx.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    /** Returns status line; opens overlay settings if permission missing. */
    fun start(ctx: Context): String {
        if (!canOverlay(ctx)) { overlaySettings(ctx)
            return "WARN overlay permission needed — allow CORE Display over other apps, then Float cam again" }
        return CrashGuard.guard(ctx, "float-cam-start",
            "WARN float-cam start blocked by Android — open CORE and tap again (logged)") {
            ctx.startForegroundService(Intent(ctx, FloatCamService::class.java))
            "OK float-cam starting" }
    }
    fun stop(ctx: Context): String {
        ctx.stopService(Intent(ctx, FloatCamService::class.java))
        return "OK floating verde cam closed"
    }
    fun running(ctx: Context): Boolean =
        ctx.getSharedPreferences("float_cam", Context.MODE_PRIVATE)
            .getBoolean("running", false)
}

class FloatCamService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main +
        CrashGuard.handler(this, "float-cam-scope"))
    private var wm: WindowManager? = null
    private var root: FrameLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var image: ImageView? = null
    private var status: TextView? = null
    private var controls: LinearLayout? = null
    private var pollJob: Job? = null
    private val client by lazy { VerdeClient(this) }
    @Volatile private var lastFrame: Bitmap? = null
    private var mode = "balanced"
    private var expanded = false
    private var collapsed = false
    private var prevW = 0; private var prevH = 0
    private val prefs get() = getSharedPreferences("float_cam", MODE_PRIVATE)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
        mode = prefs.getString("mode", "balanced") ?: "balanced"
        CrashGuard.guard(this, "float-cam-fgs", Unit) { startForegroundCompat() }
        if (!FloatCam.canOverlay(this)) {
            copyIssues("WARN overlay permission missing fix: CORE Verde tab Float cam allow Display over other apps")
            stopSelf(); return
        }
        val shown = CrashGuard.guard(this, "float-cam-window", false) {
            showWindow(); true }
        if (!shown) { stopSelf(); return }
        prefs.edit().putBoolean("running", true).apply()
        updateWidgets()
        startPolling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            FloatCam.ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            FloatCam.ACTION_EXPAND -> toggleExpand()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        pollJob?.cancel(); scope.cancel()
        root?.let { r -> runCatching { wm?.removeView(r) } }
        root = null
        prefs.edit().putBoolean("running", false).apply()
        updateWidgets()
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val ch = NotificationChannel("float_cam", "Floating verde cam",
            NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        fun pi(action: String, code: Int): PendingIntent = PendingIntent.getService(
            this, code, Intent(this, FloatCamService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 3,
            Intent(this, Class.forName("com.example.secmon.ui.MainActivity"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, "float_cam")
            .setContentTitle("Verde cam floating")
            .setContentText("Tunnel 127.0.0.1:18788 · drag to move · corner to resize")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_zoom, "Expand",
                pi(FloatCam.ACTION_EXPAND, 1))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close",
                pi(FloatCam.ACTION_STOP, 2))
            .build()
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(7, n)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun screenW(): Int = resources.displayMetrics.widthPixels
    private fun screenH(): Int = resources.displayMetrics.heightPixels

    private fun btn(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label; textSize = 13f; setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(0x7a, 0x00, 0x14)) // CoreStyle StripeLo
            minWidth = 0; minimumWidth = 0
            setPadding(dp(8), dp(2), dp(8), dp(2))
            setOnClickListener { onClick() }
        }

    private fun showWindow() {
        wm = getSystemService(WindowManager::class.java)
        val w = FloatCamLogic.clampW(prefs.getInt("w", dp(320)), screenW())
        val h = FloatCamLogic.clampH(prefs.getInt("h", dp(300)), screenH())
        params = WindowManager.LayoutParams(w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = FloatCamLogic.clampX(prefs.getInt("x", dp(16)), w, screenW())
            y = FloatCamLogic.clampY(prefs.getInt("y", dp(80)), screenH())
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.rgb(0x0a, 0x0a, 0x0c)); cornerRadius = dp(16).toFloat() // CoreStyle Matte/CardRadius
                setStroke(dp(2), Color.rgb(0xe0, 0x11, 0x2b)) } // CoreStyle Accent/Stripe
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val title = TextView(this).apply {
            text = "VERDE CAM"; setTextColor(Color.rgb(0x3d, 0xff, 0xa8)) // CoreStyle TitleColor/Phosphor
            textSize = 14f; setTypeface(typeface, android.graphics.Typeface.BOLD) }
        status = TextView(this).apply {
            text = " connecting…"; setTextColor(Color.rgb(0xd3, 0xde, 0xe6)); textSize = 11f // CoreStyle DetailColor/Dim
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        header.addView(title); header.addView(status)
        header.addView(btn("⛶") { toggleExpand() })
        header.addView(btn("−") { toggleCollapse() })
        header.addView(btn("✕") { stopSelf() })
        col.addView(header)
        image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.BLACK)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            contentDescription = "Verde camera live frame" }
        col.addView(image)
        controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL }
        for (m in FloatCamLogic.MODES) {
            val b = btn(m.uppercase().take(4)) { setMode(m) }
            b.layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            controls!!.addView(b)
        }
        val snap = btn("📷") { saveSnapshot() }
        snap.layoutParams = LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        controls!!.addView(snap)
        col.addView(controls)
        val frame = FrameLayout(this)
        frame.addView(col, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT))
        val grip = TextView(this).apply {
            text = "◢"; textSize = 20f; setTextColor(Color.rgb(0xff, 0x55, 0x66))
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(dp(56), dp(56),
                Gravity.BOTTOM or Gravity.END) }
        frame.addView(grip)
        root = frame
        // v3.9.2 drag anywhere (header/image/body); buttons still click.
        attachDrag(header); attachDrag(col); attachDrag(title); attachDrag(status!!)
        attachDrag(image!!) { if (collapsed) toggleCollapse() }
        attachResize(grip); grip.bringToFront()
        wm!!.addView(frame, params)
    }

    private fun applyParams(save: Boolean = true) {
        val p = params ?: return; val r = root ?: return
        p.width = FloatCamLogic.clampW(p.width, screenW())
        if (!collapsed) p.height = FloatCamLogic.clampH(p.height, screenH())
        p.x = FloatCamLogic.clampX(p.x, p.width, screenW())
        p.y = FloatCamLogic.clampY(p.y, screenH())
        runCatching { wm?.updateViewLayout(r, p) }
        if (save) prefs.edit().putInt("x", p.x).putInt("y", p.y)
            .putInt("w", p.width).putInt("h", p.height).apply()
    }

    private fun attachDrag(v: View, onTap: (() -> Unit)? = null) {
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        v.setOnTouchListener { _, e ->
            val p = params ?: return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // v3.9.2: claim the gesture — returning false here
                    // meant MOVE was never delivered (float locked).
                    downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; true }
                MotionEvent.ACTION_MOVE -> {
                    p.x = startX + (e.rawX - downX).toInt()
                    p.y = startY + (e.rawY - downY).toInt()
                    applyParams(save = false); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    applyParams()
                    if (e.actionMasked == MotionEvent.ACTION_UP &&
                        kotlin.math.abs(e.rawX - downX) < dp(8) &&
                        kotlin.math.abs(e.rawY - downY) < dp(8)) onTap?.invoke()
                    true }
                else -> false
            }
        }
    }

    private fun attachResize(v: View) {
        var downX = 0f; var downY = 0f; var startW = 0; var startH = 0
        v.setOnTouchListener { _, e ->
            val p = params ?: return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startW = p.width; startH = p.height; true }
                MotionEvent.ACTION_MOVE -> {
                    collapsed = false; expanded = false
                    image?.visibility = View.VISIBLE
                    controls?.visibility = View.VISIBLE
                    p.width = startW + (e.rawX - downX).toInt()
                    p.height = startH + (e.rawY - downY).toInt()
                    applyParams(save = false); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    applyParams(); true }
                else -> false
            }
        }
    }

    private fun toggleExpand() {
        val p = params ?: return
        collapsed = false
        image?.visibility = View.VISIBLE; controls?.visibility = View.VISIBLE
        if (!expanded) {
            prevW = p.width; prevH = p.height
            p.width = FloatCamLogic.expandedW(screenW())
            p.height = FloatCamLogic.expandedH(screenH())
            p.x = 0; expanded = true
        } else {
            p.width = if (prevW > 0) prevW else dp(320)
            p.height = if (prevH > 0) prevH else dp(300)
            expanded = false
        }
        applyParams()
    }

    private fun toggleCollapse() {
        val p = params ?: return
        if (!collapsed) {
            prevW = p.width; prevH = p.height
            image?.visibility = View.GONE; controls?.visibility = View.GONE
            p.width = dp(230); p.height = dp(56); collapsed = true; expanded = false
            runCatching { wm?.updateViewLayout(root, p) }
        } else {
            image?.visibility = View.VISIBLE; controls?.visibility = View.VISIBLE
            p.width = if (prevW > 0) prevW else dp(320)
            p.height = if (prevH > 0) prevH else dp(300)
            collapsed = false; applyParams()
        }
    }

    private fun setMode(m: String) {
        mode = m; prefs.edit().putString("mode", m).apply()
        status?.text = " $m…"
        scope.launch {
            runCatching { client.command("/camera/mode?mode=$m") }
            startPolling()
        }
    }

    private fun saveSnapshot() {
        val bmp = lastFrame
        if (bmp == null) {
            Notify.toast(this, "No frame yet", long = false); return }
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching {
                val name = "verde-" + SimpleDateFormat("yyyyMMdd-HHmmss",
                    Locale.US).format(Date()) + ".png"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CORE-verde") }
                val uri = contentResolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                contentResolver.openOutputStream(uri)?.use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
                true
            }.getOrDefault(false) }
            Notify.toast(this@FloatCamService,
                if (ok) "Snapshot saved Pictures/CORE-verde" else "Snapshot save FAILED",
                long = false)
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            var fails = 0
            while (isActive) {
                val bmp = runCatching {
                    if (client.base.isBlank() || client.cookie == null) {
                        val st = client.connect()
                        if (st.phase != "LIVE") {
                            status?.text = " OFFLINE — core cam restart"
                            if (fails == 0) copyIssues(
                                "WARN floating verde cam offline tunnel 127.0.0.1:18788 fix: core cam restart")
                            null
                        } else client.snapshot()
                    } else client.snapshot()
                }.getOrNull()
                if (bmp != null) {
                    lastFrame = bmp; image?.setImageBitmap(bmp)
                    status?.text = " ● LIVE $mode"; fails = 0
                } else {
                    fails++
                    if (fails > 2) { status?.text = " OFFLINE — retrying" }
                }
                delay(if (bmp == null) 4000L else FloatCamLogic.pollMs(mode))
            }
        }
    }

    private var lastStoredIssues = ""
    private fun copyIssues(line: String) {
        // v3.9.2: store only — floats NEVER copy issues to clipboard.
        // Manual Copy issues button in CORE is the only copy path.
        runCatching {
            lastStoredIssues =
                IssuesLogic.build("core", "float cam", line.split("\n"), rc = 2)
        }
    }

    private fun updateWidgets() {
        runCatching {
            val mgr = AppWidgetManager.getInstance(this)
            val ids = mgr.getAppWidgetIds(
                ComponentName(this, VerdeCamWidgetProvider::class.java))
            for (id in ids) VerdeCamWidgetProvider.update(this, mgr, id)
        }
    }
}

/** Home-screen widget: tap toggles floating verde cam (stays on home
 *  screen, survives reboot as a widget; float restarts on tap). */
class VerdeCamWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        CrashGuard.install(ctx)
        for (id in ids) CrashGuard.guard(ctx, "float-cam-widget", Unit) {
            update(ctx, mgr, id) }
    }
    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        CrashGuard.install(ctx)
        CrashGuard.guard(ctx, "float-cam-widget-tap", Unit) {
        if (intent.action == FloatCam.ACTION_TOGGLE) {
            if (FloatCam.running(ctx)) FloatCam.stop(ctx) else FloatCam.start(ctx)
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(
                ComponentName(ctx, VerdeCamWidgetProvider::class.java))
            for (id in ids) update(ctx, mgr, id)
        } }
    }
    companion object {
        fun update(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_verde_cam)
            views.setTextViewText(R.id.widget_cam_status,
                if (FloatCam.running(ctx)) "● LIVE float — tap close"
                else "○ tap float cam")
            val pi = PendingIntent.getBroadcast(ctx, id,
                Intent(ctx, VerdeCamWidgetProvider::class.java)
                    .setAction(FloatCam.ACTION_TOGGLE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_cam_root, pi)
            mgr.updateAppWidget(id, views)
        }
    }
}
