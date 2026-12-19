package com.example.secmon.core

import android.content.Context
import android.widget.Toast

/** v3.7.9 repeat-notification stop: one gate for every toast.
 * Same normalized message shows once, then suppressed until the
 * message CHANGES or 5 minutes pass. Volatile ids/times stripped
 * so "FAILED abc123 21s" repeats dedupe. Banner/feedback in-app
 * unchanged — only the pop-up repeats stop. */
object NotifyLogic {
    const val REPEAT_WINDOW_MS = 300_000L
    fun key(msg: String): String = msg.lowercase()
        .replace(Regex("[0-9a-f]{8,}"), "#")
        .replace(Regex("\\d+"), "#")
        .replace(Regex("\\s+"), " ").trim()
    fun shouldShow(lastKey: String, lastAt: Long, msg: String,
                   now: Long): Boolean =
        key(msg) != lastKey || now - lastAt >= REPEAT_WINDOW_MS
}

object Notify {
    private var lastKey = ""
    private var lastAt = 0L
    @Synchronized fun toast(ctx: Context, msg: String,
                              long: Boolean = true) {
        val now = System.currentTimeMillis()
        if (!NotifyLogic.shouldShow(lastKey, lastAt, msg, now)) return
        lastKey = NotifyLogic.key(msg); lastAt = now
        runCatching { Toast.makeText(ctx.applicationContext,
            msg.take(180),
            if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show() }
    }
}
