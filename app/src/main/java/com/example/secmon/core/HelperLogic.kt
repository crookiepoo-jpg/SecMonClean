package com.example.secmon.core

/** Bridge helper lifecycle (v3.7.1, current on all devices): QUEUED -> RUNNING ->
 *  DONE/FAILED with timeouts, stale-job recovery and output tail on
 *  the card. Fixes the dead "watching for helper…" state: every job
 *  reaches a named end state, helper-not-polling becomes honest
 *  PENDING with the exact command, stale queued jobs are failed
 *  (never executed late by surprise), exit!=0 is FAILED not DONE. */
/** v3.9.7 MANUAL ONLY: cam repair + connect never run on their
 *  own. No auto-repair retry, no launch auto-connect, no prewarm,
 *  no live/refresh loops, no watchdog restart. Every cam/connect
 *  action is one explicit tap/command, single-shot. */
object ManualLoopsLogic {
    const val AUTO_CAM_REPAIR = false
    const val AUTO_CONNECT = false
    const val AUTO_PREWARM = false
    const val LIVE_LOOP = false
    const val WATCHDOG_RESTART = false
    const val CAM_DOWN_HINT =
        "Cam down — manual only: tap Cam, one repair pass, or run: core repair"
    const val HELPER_DOWN_HINT =
        "Helper not polling — manual only: tap Connect or run: core bridge repair"
    fun autoAllowed(kind: String): Boolean = false
}

object HelperLogic {
    val BRIDGE_VERSION: String = CoreVersion.VERSION
    const val QUEUE_TIMEOUT_SEC = 45    // queued, helper never polled
    const val RUN_TIMEOUT_SEC = 300     // running, no done report
    const val CAMSHARE_TIMEOUT_SEC = 200 // v3.9.2: cold public tunnel, warm = seconds
    const val CAMSHARE_QUEUE_TIMEOUT_SEC = 20 // helper stale = verdict in 8s, auto-healed first
    /** Per-label run cap: cam-share must verdict fast, never 113s/300s. */
    fun runTimeoutFor(label: String): Int =
        if (label.startsWith("Cam-share") ||
            label.startsWith("Cam website")) CAMSHARE_TIMEOUT_SEC
        else RUN_TIMEOUT_SEC
    fun queueTimeoutFor(label: String): Int =
        if (label.startsWith("Cam-share") ||
            label.startsWith("Cam website")) CAMSHARE_QUEUE_TIMEOUT_SEC
        else QUEUE_TIMEOUT_SEC
    /** v3.9.2 priority: cam-share text jumps the queue; prewarm
     *  yields to everything. Helper runs 3 lanes, 3rd reserved for
     *  urgent (prio<=1), so priority is real concurrency, not just
     *  queue order behind a long scan/repair. */
    fun jobPriority(label: String): Int = when {
        label == "Cam-share text" || label == "Cam-share create" -> 0
        label == "Cam-share prewarm" -> 3
        label.startsWith("Cam-share") ||
            label.startsWith("Cam website") -> 1
        else -> 2
    }

    // ---- Bridge pipeline v2 (v3.9.2 overhaul) ----
    const val PROTOCOL = 2
    const val LANES = 3
    const val LONGPOLL_MS = 20_000
    const val STREAM_CAP = 512_000
    const val QUEUE_CAP = 64  // v4.0.7 active queued+running cap
    /** Aging: queued jobs gain priority so general work cannot
     *  starve behind a stream of urgent taps. prio2 -> 0 in 60s. */
    fun effectivePriority(label: String, waitedSec: Long): Int =
        maxOf(0, jobPriority(label) - (waitedSec / 30).toInt())
    fun isUrgent(label: String): Boolean = jobPriority(label) <= 1
    /** One-line pipeline metrics for status/doctor/`shell metrics`. */
    fun metricsLine(enqueued: Long, dispatched: Long, done: Long,
                    failed: Long, stale: Long, longpolls: Long,
                    chunks: Long, avgQueueMs: Long, avgRunMs: Long,
                    helperWaiters: Int, denied: Long = 0,
                    restarts: Long = 0, uptimeSec: Long = 0): String =
        "bridge-v$PROTOCOL lanes=$LANES enqueued=$enqueued " +
        "dispatched=$dispatched done=$done failed=$failed stale=$stale " +
        "longpolls=$longpolls chunks=$chunks avgQueue=${avgQueueMs}ms " +
        "avgRun=${avgRunMs}ms helperWaiters=$helperWaiters " +
        "denied=$denied restarts=$restarts uptime=${uptimeSec}s"
    /** v4.0.7 end-to-end proof: server-generated nonce only, no
     *  arbitrary socket command. Helper must echo it via a real job. */
    fun proofCmd(nonce: String): String =
        "printf 'CORE-BRIDGE-PROOF %s\\n' '$nonce'"
    fun proofOk(output: String, nonce: String): Boolean =
        nonce.length >= 8 && output.contains("CORE-BRIDGE-PROOF $nonce")
    fun isTerminalState(state: String): Boolean =
        state in setOf("done", "failed", "cancelled")
    const val HELPER_CMD = "core bridge repair"
    const val DOCTOR_CMD = "core bridge doctor"
    const val INSTALL_CMD = "core bridge install; core bridge doctor"
    /** Termux RUN_COMMAND background start (no typing): CORE starts the
     *  one-owner helper watchdog itself. Requires allow-external-apps=true
     *  (tools install sets it) + RUN_COMMAND permission grant once. */
    const val TERMUX_START_CMD =
        // v3.9.7: no reinstall on every start (slow, rewrote Boot,
        // raced the running helper). Wake-lock + allow-external-apps
        // + one-owner start; install script only as first-time fallback.
        "termux-wake-lock; mkdir -p ~/bin ~/.termux/boot; " +
        "grep -qs '^allow-external-apps=true' ~/.termux/termux.properties 2>/dev/null || " +
        "echo 'allow-external-apps=true' >> ~/.termux/termux.properties; " +
        "if [ -x ~/bin/core ]; then ~/bin/core bridge start; " +
        "elif [ -x ~/bin/core-helper ]; then ~/bin/core-helper --start; " +
        "else bash ~/downloads/secmon-clean/scripts/termux-bridge.sh --install --no-doctor; " +
        "~/bin/core-helper --start; fi"

    /** Lifecycle decision for one job at [nowMs]. Pure, mock-tested.
     *  Returns QUEUED/RUNNING/DONE/FAILED/PENDING/STALE. */
    fun phase(state: String, queuedAt: Long, startedAt: Long,
              nowMs: Long, runTimeoutSec: Int = RUN_TIMEOUT_SEC,
              queueTimeoutSec: Int = QUEUE_TIMEOUT_SEC): String = when (state) {
        "done" -> "DONE"
        "failed", "cancelled" -> "FAILED"
        "running" ->
            if (startedAt > 0 && nowMs - startedAt > runTimeoutSec * 1000L)
                "FAILED" else "RUNNING"
        else -> // queued
            if (queuedAt > 0 && nowMs - queuedAt > queueTimeoutSec * 1000L)
                "STALE" else "QUEUED"
    }

    fun isTerminal(phase: String): Boolean =
        phase in setOf("DONE", "FAILED", "STALE")

    /** v3.7.1 button audit: feedback routes to the card that owns the
     *  button only. The old publish-to-every-field let any concurrent
     *  job (auto-repair, mesh) overwrite cam-share/hashcat/deck results
     *  every second, so taps looked save/queued-only with no outcome. */
    fun feedbackRoute(label: String): String = when {
        label.startsWith("Cam-share") ||
            label.startsWith("Cam website") -> "camshare"
        label.startsWith("Hashcat") -> "hashcat"
        label.startsWith("Cyberdeck") -> "deck"
        label.startsWith("Mesh contain") -> "guard"
        label.startsWith("Shell-listener") -> "shell"
        label.startsWith("Connect") || label.startsWith("Cam ") ||
            label.startsWith("Helper") -> "helper"
        else -> "general"
    }
    /** Visible toast for every button job: start + terminal verdict.
     *  No button may end at a silent QUEUED/save line below the fold. */
    fun toastLine(label: String, phase: String): String = when (phase) {
        "QUEUED", "RUNNING" -> "▶ $label running in Termux…"
        "DONE" -> "✓ $label done — result on card"
        "STALE" -> "⚠ $label: helper not polling — manual: tap Connect, retry"
        else -> "✗ $label failed — reason on card"
    }
    /** Duplicate-tap guard: same label already queued/running = do not
     *  queue a second serial job behind it (helper runs one at a time;
     *  pile-ups made every later tap look dead). */
    fun alreadyRunning(label: String, activeLabels: List<String>): Boolean =
        label in activeLabels

    fun outputTail(output: String, lines: Int = 3): String =
        output.trim().lines().filter { it.isNotBlank() }
            .takeLast(lines).joinToString(" · ").take(300)
            .ifBlank { "(no output)" }

    /** Card line for a job. Never a dead watching state: queued shows
     *  countdown, stale/pending shows exact helper command. */
    fun jobLine(label: String, id: String, phase: String, exit: Int?,
                output: String, waitedSec: Long,
                runTimeoutSec: Int = RUN_TIMEOUT_SEC): String = when (phase) {
        "QUEUED" -> "$label QUEUED $id · helper poll ${waitedSec}s/" +
            "${queueTimeoutFor(label)}s — manual only, if stuck: $HELPER_CMD"
        "RUNNING" -> "$label RUNNING $id in Termux · ${waitedSec}s/" +
            "${runTimeoutSec}s"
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

    /** Per-device bridge heartbeat. Samsung is first/default route
     *  (CORE Bridge 127.0.0.1:47821 + Termux helper); verde/TV are
     *  relay fallback over SSH/tailnet. CONNECTED only on proof. */
    fun deviceLines(samsungAlive: Boolean, verdeNode: Boolean?,
                    verdeSsh: Boolean?, tvSsh: Boolean?,
                    tvAgent: Boolean?): List<String> {
        fun st(ok: Boolean?) = when (ok) {
            true -> "CONNECTED"; false -> "PENDING"; null -> "PENDING unchecked" }
        return listOf(
            "Samsung A42 bridge " + st(samsungAlive) +
                " (default route, CORE 127.0.0.1:47821 + helper)" +
                if (samsungAlive) "" else
                    " fix: manual tap Connect, run helper: " + HELPER_CMD,
            "verde bridge " + st(verdeNode == true || verdeSsh == true) +
                " (relay fallback, cam-ssh tunnel 127.0.0.1:18788 / ssh :8022 tailnet)" +
                if (verdeNode == true || verdeSsh == true) "" else
                    " fix: core repair",
            "BeyondTV5 TV bridge " + st(tvSsh == true || tvAgent == true) +
                " (relay fallback, SimpleSSHD :2222 / Termux :8022)" +
                if (tvSsh == true || tvAgent == true) "" else
                    " fix: manual core repair")
    }
    fun doctorLines(running: Boolean, lastSeenMs: Long, nowMs: Long,
                    verdeNode: Boolean?, verdeSsh: Boolean?,
                    tvSsh: Boolean?, tvAgent: Boolean?,
                    aliveOverride: Boolean? = null): List<String> =
        listOf("SecMon Bridge v" + BRIDGE_VERSION + " " +
            if (running) "ON" else "OFF") +
            deviceLines(running && (aliveOverride ?: helperAlive(lastSeenMs, nowMs)),
                verdeNode, verdeSsh, tvSsh, tvAgent)

    // v3.9.7: window must exceed LONGPOLL_MS (20s) + margin, else a
    // healthy longpolling helper flaps PENDING between polls.
    const val HELPER_ALIVE_MS = 45_000L
    fun helperAlive(lastSeenMs: Long, nowMs: Long): Boolean =
        lastSeenMs > 0 && nowMs - lastSeenMs < HELPER_ALIVE_MS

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
