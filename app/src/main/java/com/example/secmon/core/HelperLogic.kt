package com.example.secmon.core

/** Bridge helper lifecycle (v2.15.0 fix): QUEUED -> RUNNING ->
 *  DONE/FAILED with timeouts, stale-job recovery and output tail on
 *  the card. Fixes the dead "watching for helper…" state: every job
 *  reaches a named end state, helper-not-polling becomes honest
 *  PENDING with the exact command, stale queued jobs are failed
 *  (never executed late by surprise), exit!=0 is FAILED not DONE. */
object HelperLogic {
    const val QUEUE_TIMEOUT_SEC = 45    // queued, helper never polled
    const val RUN_TIMEOUT_SEC = 300     // running, no done report
    const val HELPER_CMD =
        "tmux new -As secbridge 'bash ~/downloads/secmon-clean/scripts/termux-bridge.sh'"
    const val DOCTOR_CMD =
        "bash ~/downloads/secmon-clean/scripts/termux-bridge.sh --doctor; " +
        "ls -la ~/bin/mesh-guard ~/bin/shellwatch ~/downloads/secmon-bridge/ " +
        "~/storage/downloads/secmon-bridge/ 2>&1; command -v mesh-guard shellwatch"
    const val INSTALL_CMD =
        "unzip -o ~/downloads/mesh-guard-v1.1.0.zip -d ~/downloads && " +
        "bash ~/downloads/mesh-guard/install.sh; " +
        "unzip -o ~/downloads/shellwatch-v1.0.0.zip -d ~/downloads && " +
        "bash ~/downloads/shellwatch/install.sh; " + DOCTOR_CMD

    /** Lifecycle decision for one job at [nowMs]. Pure, mock-tested.
     *  Returns QUEUED/RUNNING/DONE/FAILED/PENDING/STALE. */
    fun phase(state: String, queuedAt: Long, startedAt: Long,
              nowMs: Long): String = when (state) {
        "done" -> "DONE"
        "failed", "cancelled" -> "FAILED"
        "running" ->
            if (startedAt > 0 && nowMs - startedAt > RUN_TIMEOUT_SEC * 1000L)
                "FAILED" else "RUNNING"
        else -> // queued
            if (queuedAt > 0 && nowMs - queuedAt > QUEUE_TIMEOUT_SEC * 1000L)
                "STALE" else "QUEUED"
    }

    fun isTerminal(phase: String): Boolean =
        phase in setOf("DONE", "FAILED", "STALE")

    fun outputTail(output: String, lines: Int = 3): String =
        output.trim().lines().filter { it.isNotBlank() }
            .takeLast(lines).joinToString(" · ").take(300)
            .ifBlank { "(no output)" }

    /** Card line for a job. Never a dead watching state: queued shows
     *  countdown, stale/pending shows exact helper command. */
    fun jobLine(label: String, id: String, phase: String, exit: Int?,
                output: String, waitedSec: Long): String = when (phase) {
        "QUEUED" -> "$label QUEUED $id · helper poll ${waitedSec}s/" +
            "${QUEUE_TIMEOUT_SEC}s — if stuck: $HELPER_CMD"
        "RUNNING" -> "$label RUNNING $id in Termux · ${waitedSec}s/" +
            "${RUN_TIMEOUT_SEC}s"
        "DONE" -> "$label DONE $id exit=${exit ?: 0} — ${outputTail(output)}"
        "STALE" -> "PENDING $label $id STALE queued ${waitedSec}s — helper " +
            "not polling, job failed safe (not run late). Run helper: " +
            "$HELPER_CMD then tap Contain again"
        else -> "$label FAILED $id exit=${exit ?: "?"} — ${outputTail(output)}" +
            " · doctor: $DOCTOR_CMD"
    }

    /** One-time pairing file (secmon-bridge/pairing.txt). Helper imports
     *  token to ~/.secmon_token mode 600 then deletes this file.
     *  Token value is never shown in CORE UI/logs. */
    fun pairingFile(token: String): String =
        "core-bridge-pairing v1\naddr=127.0.0.1:47821\n" +
        "queue=secmon-bridge\ntoken=$token\n"

    fun parsePairing(text: String): String? {
        if (!text.contains("core-bridge-pairing")) return null
        val t = text.lineSequence()
            .firstOrNull { it.startsWith("token=") }
            ?.removePrefix("token=")?.trim()
        return t?.takeIf { it.length >= 16 }
    }

    /** Auto-reconnect backoff (one watchdog owner in helper script). */
    fun backoffSec(attempt: Int): Int =
        minOf(60, 2 shl minOf(attempt, 5))

    fun heartbeatLine(lastSeenMs: Long, nowMs: Long): String =
        if (helperAlive(lastSeenMs, nowMs)) "CONNECTED"
        else "PENDING helper not polling — run: $HELPER_CMD"

    fun helperAlive(lastSeenMs: Long, nowMs: Long): Boolean =
        lastSeenMs > 0 && nowMs - lastSeenMs < 15_000L

    fun helperLine(running: Boolean, lastSeenMs: Long, nowMs: Long,
                   queued: Int, runningJobs: Int): String {
        val seen = if (lastSeenMs == 0L) "never"
            else "${(nowMs - lastSeenMs) / 1000}s ago"
        val state = when {
            !running -> "BRIDGE OFF"
            helperAlive(lastSeenMs, nowMs) -> "HELPER OK"
            else -> "HELPER PENDING (not polling)"
        }
        return "$state · bridge ${if (running) "ON" else "OFF"} · " +
            "helper last seen $seen · queued $queued running $runningJobs" +
            if (state != "HELPER OK") " · run: $HELPER_CMD" else ""
    }
}
