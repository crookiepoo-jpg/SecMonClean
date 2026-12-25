package com.example.secmon.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.secmon.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Floating connections/status widget (v3.7.1): clear big-readable
 *  overlay over other apps + home-screen widget. Samsung / verde / TV /
 *  Bridge / cam in CORE carbon/red decor (matte carbon card, glossy red
 *  stripe + border, phosphor title, white text, red pill buttons — same
 *  CoreStyle tokens as every CORE screen). Drag header to move, corner
 *  grip to resize, collapse to pill, tap REPAIR = core repair via CORE.
 *  Probes own LAN/tailnet ports only; cam is localhost tunnel only.
 *  Guard lanes deferred. */
object StatusLogic {
    val VERSION: String = CoreVersion.VERSION
    /** Same quick check-then-repair as Contain; full pass: core repair. */
    val REPAIR_CMD: String = MeshGuardLogic.RESTART_CMD
    val ACTIONS = listOf("drag", "resize", "collapse", "expand", "close", "repair", "refresh")
    // CORE carbon/red decor tokens (mirror Mx/CoreStyle, programmatic views)
    const val MATTE = 0xF218181B.toInt()
    const val STRIPE = 0xFFC8102E.toInt()
    const val STRIPE_LO = 0xFF7A0A1C.toInt()
    const val PHOSPHOR = 0xFF3DFFA8.toInt()
    const val AMBER = 0xFFFFC400.toInt()
    const val BAD = 0xFFFF5566.toInt()
    const val DIM = 0xFFD3DEE6.toInt()

    data class Row(val device: String, val verdict: String, val detail: String) {
        fun line(): String = verdict + " " + device + "  " + detail
        fun color(): Int = when (verdict) {
            "OK" -> PHOSPHOR; "WARN" -> AMBER; else -> BAD }
    }

    fun rows(open: Map<String, Boolean>): List<Row> =
        VerdeLiveLogic.DEVICES.map { d ->
            Row(d.name, VerdeLiveLogic.verdict(d, open),
                VerdeLiveLogic.states(d, open).joinToString("  "))
        }

    fun bridgeUp(open: Map<String, Boolean>): Boolean =
        open["samsung:" + Ports.BRIDGE] == true
    fun nodeUp(open: Map<String, Boolean>): Boolean =
        open["verde:" + Ports.NODE_TUNNEL] == true

    fun overall(open: Map<String, Boolean>): String {
        if (open.isEmpty()) return "○ NOT CHECKED YET"
        val r = rows(open)
        return when {
            r.all { it.verdict == "OK" } -> "● ALL CONNECTED"
            r.any { it.verdict == "DOWN" } -> "● DEVICE DOWN — tap REPAIR"
            else -> "● PARTIAL — tap REPAIR"
        }
    }
    fun overallColor(open: Map<String, Boolean>): Int = when {
        open.isEmpty() -> DIM
        rows(open).all { it.verdict == "OK" } -> PHOSPHOR
        rows(open).any { it.verdict == "DOWN" } -> BAD
        else -> AMBER
    }
    fun bridgeNodeLine(open: Map<String, Boolean>): String =
        "Bridge " + (if (bridgeUp(open)) "● CONNECTED" else "○ DOWN") +
            "   Node " + (if (nodeUp(open)) "● LIVE" else "○ DOWN")
    fun lines(open: Map<String, Boolean>): List<String> =
        listOf(overall(open)) + rows(open).map { it.line() } +
            listOf(bridgeNodeLine(open))
    fun issues(open: Map<String, Boolean>): List<String> =
        VerdeLiveLogic.issues(open).map {
            it.replace("verde-optimize / mesh-guard contain", "core repair") }

    /** Blocking probe, own LAN/tailnet only, node localhost tunnel only. */
    fun probeAll(timeoutMs: Int = 700): Map<String, Boolean> {
        fun probe(host: String, port: Int): Boolean = runCatching {
            Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs); true }
        }.getOrDefault(false)
        val targets = VerdeLiveLogic.DEVICES.flatMap { d ->
            d.ports.map { (label, port) -> Triple(d.id + ":" + port, port,
                Ports.probeHosts(d.id, label, d.lan, d.tail)) } }
        // All ports at once: worst case is one timeout, not the sum.
        val m = kotlinx.coroutines.runBlocking(Dispatchers.IO) {
            targets.map { (k, port, hosts) -> async { k to hosts.any { probe(it, port) } } }
                .map { it.await() }.toMap() }
        // CORE's own socket always answers: "bridge up" needs a live helper.
        val b = "samsung:" + Ports.BRIDGE
        return m + (b to (m[b] == true && Bridge.helperUp()))
    }
    fun clampW(w: Int, screenW: Int): Int =
        w.coerceIn(560, maxOf(560, (screenW * 0.98).toInt()))
    fun clampH(h: Int, screenH: Int): Int =
        h.coerceIn(420, maxOf(420, (screenH * 0.85).toInt()))
}

object StatusFloat {
    const val ACTION_TOGGLE = "com.example.secmon.STATUS_TOGGLE"
    const val ACTION_STOP = "com.example.secmon.STATUS_STOP"
    const val ACTION_REFRESH = "com.example.secmon.STATUS_REFRESH"
    private const val PREFS = "status_float"
    fun canOverlay(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)
    fun overlaySettings(ctx: Context) {
        CrashGuard.guard(ctx, "status-float-overlay-settings", Unit) {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:" + ctx.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    fun start(ctx: Context): String {
        if (!canOverlay(ctx)) { overlaySettings(ctx)
            return "WARN overlay permission needed — allow CORE Display over other apps, then STATUS FLOAT again" }
        return CrashGuard.guard(ctx, "status-float-start",
            "WARN status-float start blocked by Android — open CORE and tap again (logged)") {
            ctx.startForegroundService(Intent(ctx, StatusFloatService::class.java))
            "OK status-float starting" }
    }
    fun stop(ctx: Context): String {
        ctx.stopService(Intent(ctx, StatusFloatService::class.java))
        return "OK floating status closed"
    }
    fun running(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("running", false)
    /** Persist last probe so home widget + overlay agree; update widget. */
    fun saveSnapshot(ctx: Context, open: Map<String, Boolean>) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("lines", StatusLogic.lines(open).joinToString("\n"))
            .putString("overall", StatusLogic.overall(open))
            .putInt("overall_color", StatusLogic.overallColor(open))
            .putString("time", time).apply()
        updateWidgets(ctx)
    }
    fun snapshotLines(ctx: Context): List<String> =
        (ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("lines", null) ?: "○ NOT CHECKED YET\nTap FLOAT or open CORE")
            .split("\n")
    fun snapshotTime(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("time", "") ?: ""
    fun updateWidgets(ctx: Context) {
        runCatching {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(
                ComponentName(ctx, StatusWidgetProvider::class.java))
            for (id in ids) StatusWidgetProvider.update(ctx, mgr, id)
        }
    }
    /** Per-install secret: proves a repair link came from CORE's own widget. */
    @Synchronized
    fun nonce(ctx: Context): String {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getString("nonce", null) ?: java.util.UUID.randomUUID().toString()
            .also { p.edit().putString("nonce", it).apply() }
    }
    /** Tap repair: CORE foreground queues core repair via Bridge. */
    fun repairIntent(ctx: Context): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("core://repair"))
            .setClassName(ctx.packageName, "com.example.secmon.ui.MainActivity")
            .putExtra("core_repair", true)
            .putExtra("core_nonce", nonce(ctx))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    fun openIntent(ctx: Context): Intent =
        Intent(ctx, Class.forName("com.example.secmon.ui.MainActivity"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

class StatusFloatService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main +
        CrashGuard.handler(this, "status-float-scope"))
    private var wm: WindowManager? = null
    private var root: FrameLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var body: LinearLayout? = null
    private var overallView: TextView? = null
    private var rowViews: List<TextView> = emptyList()
    private var bridgeNodeView: TextView? = null
    private var timeView: TextView? = null
    private var pollJob: Job? = null
    private var collapsed = false
    private var expanded = false
    private var prevW = 0; private var prevH = 0
    private val prefs get() = getSharedPreferences("status_float", MODE_PRIVATE)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
        CrashGuard.guard(this, "status-float-fgs", Unit) { startForegroundCompat() }
        if (!StatusFloat.canOverlay(this)) {
            copyIssues("WARN overlay permission missing fix: CORE Home STATUS FLOAT allow Display over other apps")
            stopSelf(); return
        }
        val shown = CrashGuard.guard(this, "status-float-window", false) {
            showWindow(); true }
        if (!shown) { stopSelf(); return }
        prefs.edit().putBoolean("running", true).apply()
        StatusFloat.updateWidgets(this)
        startPolling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            StatusFloat.ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            StatusFloat.ACTION_REFRESH -> startPolling()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        pollJob?.cancel(); scope.cancel()
        root?.let { r -> runCatching { wm?.removeView(r) } }
        root = null
        prefs.edit().putBoolean("running", false).apply()
        StatusFloat.updateWidgets(this)
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val ch = NotificationChannel("status_float", "Floating connections status",
            NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        fun pi(action: String, code: Int): PendingIntent = PendingIntent.getService(
            this, code, Intent(this, StatusFloatService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 13, StatusFloat.openIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, "status_float")
            .setContentTitle("CORE status floating")
            .setContentText("Samsung · verde · TV · Bridge · cam — drag to move")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_rotate, "Refresh",
                pi(StatusFloat.ACTION_REFRESH, 11))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close",
                pi(StatusFloat.ACTION_STOP, 12))
            .build()
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(8, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(8, n)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun screenW(): Int = resources.displayMetrics.widthPixels
    private fun screenH(): Int = resources.displayMetrics.heightPixels

    // CORE carbon/red decor: red pill button, glossy stripe, matte card
    private fun pill(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label; textSize = 14f; setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(StatusLogic.STRIPE_LO); cornerRadius = dp(14).toFloat()
                setStroke(dp(1), StatusLogic.STRIPE) }
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { onClick() }
        }
    private fun bigText(size: Float, color: Int, bold: Boolean = true): TextView =
        TextView(this).apply {
            textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), dp(3), dp(4), dp(3))
        }

    private fun showWindow() {
        wm = getSystemService(WindowManager::class.java)
        val w = StatusLogic.clampW(prefs.getInt("w", dp(340)), screenW())
        val h = StatusLogic.clampH(prefs.getInt("h", dp(300)), screenH())
        params = WindowManager.LayoutParams(w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("x", dp(12)).coerceIn(0, maxOf(0, screenW() - w / 2))
            y = prefs.getInt("y", dp(72)).coerceIn(0, maxOf(0, screenH() - 160))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(StatusLogic.MATTE); cornerRadius = dp(16).toFloat()
                setStroke(dp(2), StatusLogic.STRIPE) }
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }
        // glossy red stripe band (CORE decor, same as card corner accent)
        col.addView(View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(StatusLogic.STRIPE_LO, StatusLogic.STRIPE, Color.rgb(0xff, 0x6b, 0x6b)))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(6))
        })
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val title = bigText(18f, StatusLogic.PHOSPHOR).apply { text = "CORE STATUS" }
        title.layoutParams = LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        header.addView(title)
        header.addView(pill("⟳") { startPolling() })
        header.addView(pill("⛶") { toggleExpand() })
        header.addView(pill("−") { toggleCollapse() })
        header.addView(pill("✕") { stopSelf() })
        col.addView(header)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        overallView = bigText(20f, StatusLogic.DIM)
        body!!.addView(overallView)
        rowViews = VerdeLiveLogic.DEVICES.map {
            bigText(17f, Color.WHITE).also { v -> body!!.addView(v) } }
        bridgeNodeView = bigText(16f, Color.WHITE)
        body!!.addView(bridgeNodeView)
        timeView = bigText(12f, StatusLogic.DIM, bold = false)
        body!!.addView(timeView)
        val repair = pill("REPAIR") {
            runCatching { startActivity(StatusFloat.repairIntent(this)) } }
        repair.textSize = 17f
        repair.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(52))
        body!!.addView(repair)
        col.addView(body)
        val frame = FrameLayout(this)
        frame.addView(col, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT))
        val grip = TextView(this).apply {
            text = "◢"; textSize = 22f; setTextColor(Color.rgb(0xff, 0x55, 0x66))
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(dp(48), dp(48),
                Gravity.BOTTOM or Gravity.END) }
        frame.addView(grip)
        root = frame
        attachDrag(header)
        attachResize(grip)
        renderSnapshot()
        wm!!.addView(frame, params)
    }

    private fun render(open: Map<String, Boolean>) {
        overallView?.text = StatusLogic.overall(open)
        overallView?.setTextColor(StatusLogic.overallColor(open))
        StatusLogic.rows(open).forEachIndexed { i, row ->
            rowViews.getOrNull(i)?.text = row.line()
            rowViews.getOrNull(i)?.setTextColor(row.color()) }
        bridgeNodeView?.text = StatusLogic.bridgeNodeLine(open)
        bridgeNodeView?.setTextColor(
            if (StatusLogic.bridgeUp(open) && StatusLogic.nodeUp(open))
                StatusLogic.PHOSPHOR else StatusLogic.AMBER)
        timeView?.text = "checked " + StatusFloat.snapshotTime(this) +
            " · drag header · ◢ resize"
    }
    private fun renderSnapshot() {
        val lines = StatusFloat.snapshotLines(this)
        overallView?.text = lines.getOrNull(0) ?: "○ NOT CHECKED YET"
        overallView?.setTextColor(prefs.getInt("overall_color", StatusLogic.DIM))
        rowViews.forEachIndexed { i, v -> v.text = lines.getOrNull(i + 1) ?: "" }
        bridgeNodeView?.text = lines.getOrNull(4) ?: ""
        timeView?.text = "checking…"
    }

    private fun applyParams(save: Boolean = true) {
        val p = params ?: return; val r = root ?: return
        p.width = StatusLogic.clampW(p.width, screenW())
        if (!collapsed) p.height = StatusLogic.clampH(p.height, screenH())
        p.x = p.x.coerceIn(0, maxOf(0, screenW() - p.width / 2))
        p.y = p.y.coerceIn(0, maxOf(0, screenH() - 160))
        runCatching { wm?.updateViewLayout(r, p) }
        if (save) prefs.edit().putInt("x", p.x).putInt("y", p.y)
            .putInt("w", p.width).putInt("h", p.height).apply()
    }
    private fun attachDrag(v: View) {
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        v.setOnTouchListener { _, e ->
            val p = params ?: return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; true } // v3.9.2 claim gesture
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
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startW = p.width; startH = p.height; true }
                MotionEvent.ACTION_MOVE -> {
                    collapsed = false; expanded = false
                    body?.visibility = View.VISIBLE
                    p.width = startW + (e.rawX - downX).toInt()
                    p.height = startH + (e.rawY - downY).toInt()
                    applyParams(save = false); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { applyParams(); true }
                else -> false
            }
        }
    }
    private fun toggleExpand() {
        val p = params ?: return
        collapsed = false; body?.visibility = View.VISIBLE
        if (!expanded) {
            prevW = p.width; prevH = p.height
            p.width = (screenW() * 0.96).toInt(); p.height = (screenH() * 0.55).toInt()
            p.x = 0; expanded = true
        } else {
            p.width = if (prevW > 0) prevW else dp(340)
            p.height = if (prevH > 0) prevH else dp(300)
            expanded = false
        }
        applyParams()
    }
    private fun toggleCollapse() {
        val p = params ?: return
        if (!collapsed) {
            prevW = p.width; prevH = p.height
            body?.visibility = View.GONE
            p.width = dp(260); p.height = dp(64); collapsed = true; expanded = false
            runCatching { wm?.updateViewLayout(root, p) }
        } else {
            body?.visibility = View.VISIBLE
            p.width = if (prevW > 0) prevW else dp(340)
            p.height = if (prevH > 0) prevH else dp(300)
            collapsed = false; applyParams()
        }
    }
    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                val open = withContext(Dispatchers.IO) { StatusLogic.probeAll() }
                StatusFloat.saveSnapshot(this@StatusFloatService, open)
                render(open)
                val bad = StatusLogic.issues(open)
                if (bad.isNotEmpty()) copyIssues(bad.joinToString("\n")) // stored only, no clipboard
                delay(10000L)
            }
        }
    }
    private var lastStoredIssues = ""
    private fun copyIssues(line: String) {
        // v3.9.2: store only — floats NEVER copy issues to clipboard.
        // Manual Copy issues button in CORE is the only copy path.
        runCatching {
            lastStoredIssues =
                IssuesLogic.build("core", "status float", line.split("\n"), rc = 2)
        }
    }
}

/** Home-screen widget: CORE carbon/red card, big readable status lines,
 *  FLOAT toggles overlay, REPAIR queues core repair in CORE, tap card
 *  opens CORE. Lines refresh from overlay/Home probes (snapshot). */
class StatusWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        CrashGuard.install(ctx)
        for (id in ids) CrashGuard.guard(ctx, "status-float-widget", Unit) {
            update(ctx, mgr, id) }
    }
    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        CrashGuard.install(ctx)
        CrashGuard.guard(ctx, "status-float-widget-tap", Unit) {
        if (intent.action == StatusFloat.ACTION_TOGGLE) {
            if (StatusFloat.running(ctx)) StatusFloat.stop(ctx)
            else StatusFloat.start(ctx)
            StatusFloat.updateWidgets(ctx)
        } }
    }
    companion object {
        fun update(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_core_status)
            val lines = StatusFloat.snapshotLines(ctx)
            val prefs = ctx.getSharedPreferences("status_float", Context.MODE_PRIVATE)
            views.setTextViewText(R.id.widget_status_overall,
                lines.getOrNull(0) ?: "○ NOT CHECKED YET")
            views.setTextColor(R.id.widget_status_overall,
                prefs.getInt("overall_color", StatusLogic.DIM))
            views.setTextViewText(R.id.widget_status_samsung, lines.getOrNull(1) ?: "")
            views.setTextViewText(R.id.widget_status_verde, lines.getOrNull(2) ?: "")
            views.setTextViewText(R.id.widget_status_tv, lines.getOrNull(3) ?: "")
            views.setTextViewText(R.id.widget_status_bridge_node, lines.getOrNull(4) ?: "")
            val t = StatusFloat.snapshotTime(ctx)
            views.setTextViewText(R.id.widget_status_time,
                if (t.isBlank()) "tap FLOAT to check" else "checked $t")
            views.setTextViewText(R.id.widget_status_float,
                if (StatusFloat.running(ctx)) "CLOSE FLOAT" else "FLOAT")
            fun broadcast(action: String, code: Int): PendingIntent =
                PendingIntent.getBroadcast(ctx, code,
                    Intent(ctx, StatusWidgetProvider::class.java).setAction(action),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            fun activity(intent: Intent, code: Int): PendingIntent =
                PendingIntent.getActivity(ctx, code, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_status_float,
                broadcast(StatusFloat.ACTION_TOGGLE, id * 10 + 1))
            views.setOnClickPendingIntent(R.id.widget_status_repair,
                activity(StatusFloat.repairIntent(ctx), id * 10 + 2))
            views.setOnClickPendingIntent(R.id.widget_status_root,
                activity(StatusFloat.openIntent(ctx), id * 10 + 3))
            mgr.updateAppWidget(id, views)
        }
    }
}
