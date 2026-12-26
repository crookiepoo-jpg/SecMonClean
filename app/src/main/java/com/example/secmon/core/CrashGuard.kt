package com.example.secmon.core

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineExceptionHandler

/** v3.9.8 crash guards + log capture.
 *  CORE crashed with no evidence (widget tap / float / bridge paths
 *  threw uncaught). Every entry point now: installs an uncaught
 *  handler that writes a redacted crash log BEFORE delegating (the
 *  process still dies honestly, but the next launch can show why),
 *  wraps risky starts (foreground service from widget/background,
 *  overlay window add, bridge socket handle, coroutine launches)
 *  so one failure degrades to a WARN line instead of killing CORE.
 *  Log: filesDir/crash.log + last_crash.txt (app-private, capped,
 *  secrets redacted via IssuesLogic). NEVER clipboard, no repeat
 *  notifications, no auto-repair/connect loops added. */
object CrashLogic {
    const val MAX_LOG_BYTES = 64_000
    fun stamp(nowMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(nowMs))
    fun headline(where: String, t: Throwable): String =
        "CRASH $where ${t.javaClass.simpleName}: " +
            IssuesLogic.redact(t.message ?: "no message")
    fun format(where: String, t: Throwable, nowMs: Long): String {
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        val trace = sw.toString().lines().take(40)
            .joinToString("\n") { IssuesLogic.redact(it) }
        return stamp(nowMs) + " " + headline(where, t) + "\n" + trace + "\n"
    }
    /** Keep the tail: newest crashes survive the cap. */
    fun cap(text: String): String =
        if (text.length <= MAX_LOG_BYTES) text
        else text.takeLast(MAX_LOG_BYTES)
    fun lastLine(text: String): String =
        text.lines().lastOrNull { it.contains(" CRASH ") }?.trim() ?: ""
}

object CrashGuard {
    @Volatile private var installed = false

    fun logFile(ctx: Context): File = File(ctx.filesDir, "crash.log")
    fun lastFile(ctx: Context): File = File(ctx.filesDir, "last_crash.txt")

    /** Append one redacted crash entry; never throws. */
    fun log(ctx: Context, where: String, t: Throwable) {
        runCatching {
            val entry = CrashLogic.format(where, t, System.currentTimeMillis())
            val f = logFile(ctx)
            val old = if (f.exists()) f.readText() else ""
            f.writeText(CrashLogic.cap(old + entry))
            lastFile(ctx).writeText(CrashLogic.headline(where, t) + "\n")
        }
        // Mirror the FULL entry to the shared bridge folder so a crash can be
        // read from Termux without adb: ~/storage/downloads/secmon-bridge/last_crash.txt
        runCatching {
            val ext = File(android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_DOWNLOADS), "secmon-bridge").apply { mkdirs() }
            File(ext, "last_crash.txt").writeText(
                CrashLogic.format(where, t, System.currentTimeMillis()))
        }
    }

    fun lastCrash(ctx: Context): String = runCatching {
        if (lastFile(ctx).exists()) lastFile(ctx).readText().trim() else ""
    }.getOrDefault("")

    /** Install once per process. Delegates to the previous handler
     *  after logging so Android crash reporting still happens. */
    fun install(ctx: Context) {
        if (installed) return
        installed = true
        val app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, t ->
            log(app, "uncaught:${thread.name}", t)
            if (prev != null) prev.uncaughtException(thread, t)
            else { android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10) }
        }
    }

    /** Coroutine handler: a failed launch logs + degrades, never
     *  kills the process (SupervisorJob alone does NOT stop this). */
    fun handler(ctx: Context, where: String): CoroutineExceptionHandler =
        CoroutineExceptionHandler { _, t -> log(ctx, where, t) }

    /** Run block; on failure log + return fallback. */
    inline fun <T> guard(ctx: Context, where: String, fallback: T,
                         block: () -> T): T =
        try { block() } catch (t: Throwable) { log(ctx, where, t); fallback }
}
