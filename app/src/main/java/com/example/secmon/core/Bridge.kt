package com.example.secmon.core

import android.util.Base64
import com.example.secmon.data.Store
import kotlinx.coroutines.*
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

/**
 * CORE <-> Termux Bridge, pipeline v2 (v3.9.2 overhaul).
 * Localhost only, paired token (constant-time compare).
 * Old pipeline soft spots: helper slept 2s between polls, ONE serial
 * lane (long scan blocked urgent jobs), command/output via shared
 * files only at job end, unbounded job list, no metrics.
 * v2: `shell pollwait <ms> any|urgent` long-poll — server holds the
 * request and wakes it the instant a job is enqueued (dispatch
 * ~0ms). Helper runs 3 lanes, 3rd reserved urgent. `JOB2` carries
 * prio/timeout/label/cmd inline base64 (no shared-file race).
 * `shell chunk <id> <b64>` streams output live (CANCELLED reply =
 * kill), `shell done2` finishes without file read, `shell metrics`
 * reports counters/averages. Legacy file dispatch is gone: any app
 * with storage access could swap the command or forge the output.
 */
class Bridge(private val store: Store, private val sharedDir: File, private val scanner: Scanner? = null) {
    companion object {
        @Volatile private var current: Bridge? = null
        /** Is a Termux helper really talking to the running bridge? */
        fun helperUp(): Boolean = current?.isHelperAlive() == true
    }
    init { current = this }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: ServerSocket? = null
    val jobs = ConcurrentLinkedQueue<ShellJob>()
    @Volatile var helperLastSeen: Long = 0; private set
    @Volatile var lastError: String = ""; private set
    val running: Boolean get() = server != null

    // pipeline metrics (lock-free counters)
    private val seqGen = AtomicLong(0)
    private val mEnqueued = AtomicLong(0); private val mDispatched = AtomicLong(0)
    private val mDone = AtomicLong(0); private val mFailed = AtomicLong(0)
    private val mStale = AtomicLong(0); private val mLongpolls = AtomicLong(0)
    private val mChunks = AtomicLong(0); private val mQueueMs = AtomicLong(0)
    private val mRunMs = AtomicLong(0)
    private val mDenied = AtomicLong(0); private val mRestarts = AtomicLong(0)
    @Volatile private var startedAt = 0L
    @Volatile private var wantRunning = false
    @Volatile private var helperWaiters = 0
    private val wakeLock = Object()
    private var wakeGen = 0L  // guarded by wakeLock: no missed wakeups
    private fun wakeAll() = synchronized(wakeLock) { wakeGen++; wakeLock.notifyAll() }

    /** Helper present = longpoll held open OR seen in last 15s. */
    fun isHelperAlive(nowMs: Long = System.currentTimeMillis()): Boolean =
        helperWaiters > 0 || HelperLogic.helperAlive(helperLastSeen, nowMs)

    fun metrics(): String {
        val d = maxOf(1L, mDispatched.get()); val f = maxOf(1L, mDone.get() + mFailed.get())
        return HelperLogic.metricsLine(mEnqueued.get(), mDispatched.get(),
            mDone.get(), mFailed.get(), mStale.get(), mLongpolls.get(),
            mChunks.get(), mQueueMs.get() / d, mRunMs.get() / f, helperWaiters,
            mDenied.get(), mRestarts.get(),
            if (startedAt > 0) (System.currentTimeMillis() - startedAt) / 1000 else 0)
    }

    private fun prune(nowMs: Long) {
        // bounded memory: terminal jobs pruned after 30min / past 120
        jobs.removeIf { j -> j.state in setOf("done", "failed", "cancelled") &&
            j.finishedAt > 0 && nowMs - j.finishedAt > 1_800_000L }
        if (jobs.size > 120) {
            jobs.filter { it.state in setOf("done", "failed", "cancelled") }
                .sortedBy { it.finishedAt }
                .take(jobs.size - 120).forEach { jobs.remove(it) }
        }
    }

    @Synchronized
    fun enqueue(cmd: String, label: String = ""): ShellJob {
        sweepStale()
        // no pileup: a fresh urgent tap supersedes queued
        // jobs instead of queueing behind them.
        if (label.startsWith("Cam-share") && label != "Cam-share prewarm") {
            jobs.filter { it.state == "queued" &&
                it.label.startsWith("Cam-share") }
                .forEach { it.state = "cancelled"; it.finishedAt =
                    System.currentTimeMillis()
                    it.output = "superseded by $label — not run" }
        }
        val job = ShellJob(UUID.randomUUID().toString().take(8), cmd, label = label)
        job.seq = seqGen.incrementAndGet()
        // v4.0.7 queue cap: never unbounded pileup behind a dead helper
        if (jobs.count { it.state == "queued" || it.state == "running" } >=
                HelperLogic.QUEUE_CAP) {
            job.state = "failed"; job.finishedAt = System.currentTimeMillis()
            job.output = "QUEUE FULL ${HelperLogic.QUEUE_CAP} active — " +
                "not queued. Doctor: " + HelperLogic.DOCTOR_CMD
            jobs += job; mFailed.incrementAndGet(); prune(job.finishedAt)
            store.log("shell", "queue-full ${job.id} rejected")
            return job
        }
        jobs += job; mEnqueued.incrementAndGet(); prune(System.currentTimeMillis())
        store.log("shell", "queued ${job.id}: $cmd")
        wakeAll()  // wake longpoll now
        return job
    }
    /** Stale recovery: queued past timeout = failed safe, never run late;
     *  running past timeout = failed, output tail kept for the card. */
    @Synchronized
    fun sweepStale(nowMs: Long = System.currentTimeMillis()): Int {
        var swept = 0
        jobs.forEach { j ->
            when (HelperLogic.phase(j.state, j.queuedAt, j.startedAt, nowMs,
                    HelperLogic.runTimeoutFor(j.label),
                    HelperLogic.queueTimeoutFor(j.label))) {
                "STALE" -> { j.state = "failed"; j.finishedAt = nowMs
                    j.output = "STALE queued — helper not polling; " +
                        "failed safe, not executed late. Run: " +
                        HelperLogic.HELPER_CMD
                    mStale.incrementAndGet(); mFailed.incrementAndGet()
                    store.log("shell", "stale ${j.id} failed safe"); swept++ }
                "FAILED" -> if (j.state == "running") {
                    j.state = "failed"; j.finishedAt = nowMs
                    if (j.output.isBlank()) j.output =
                        "RUN TIMEOUT ${HelperLogic.runTimeoutFor(j.label)}s — " +
                        "helper died mid-job? doctor: " + HelperLogic.DOCTOR_CMD
                    mFailed.incrementAndGet()
                    store.log("shell", "timeout ${j.id} failed"); swept++ }
            }
        }
        return swept
    }
    @Synchronized
    fun cancel(id: String?): String {
        val job = jobs.firstOrNull { it.id == id } ?: jobs.firstOrNull { it.state == "running" || it.state == "queued" }
            ?: return "no cancellable job"
        job.state = "cancelled"; job.finishedAt = System.currentTimeMillis()
        return "cancelled ${job.id}"  // helper learns via next chunk reply
    }
    fun status(): String {
        sweepStale()
        var queued = 0; var runningJobs = 0; var done = 0; var failed = 0
        jobs.forEach { when (it.state) {
            "queued" -> queued++; "running" -> runningJobs++
            "done" -> done++; "failed", "cancelled" -> failed++ } }
        return HelperLogic.helperLine(running,
            if (helperWaiters > 0) System.currentTimeMillis() else helperLastSeen,
            System.currentTimeMillis(), queued, runningJobs) +
            " · done $done failed $failed · " + metrics() +
            if (lastError.isNotBlank()) " · last error: $lastError" else ""
    }

    /** Claim next queued job: effective priority (aging) then FIFO.
     *  urgentOnly = reserve-lane claim (prio<=1 only). Atomic. */
    @Synchronized
    private fun claimNext(urgentOnly: Boolean): ShellJob? {
        sweepStale()
        val now = System.currentTimeMillis()
        val job = jobs.filter { it.state == "queued" &&
                (!urgentOnly || HelperLogic.isUrgent(it.label)) }
            .minWithOrNull(compareBy<ShellJob>(
                { HelperLogic.effectivePriority(it.label, (now - it.queuedAt) / 1000) },
                { it.seq })) ?: return null
        job.state = "running"; job.startedAt = now
        mDispatched.incrementAndGet(); mQueueMs.addAndGet(now - job.queuedAt)
        return job
    }

    @Synchronized
    private fun finish(job: ShellJob, exit: Int?) {
        // v4.0.7 duplicate done/done2 after terminal = ignored, no
        // double counters, no resurrecting a cancelled job
        if (HelperLogic.isTerminalState(job.state)) return
        job.exit = exit
        job.finishedAt = System.currentTimeMillis()
        if (job.startedAt > 0) mRunMs.addAndGet(job.finishedAt - job.startedAt)
        // exit!=0 or PENDING echo = FAILED, never fake DONE
        job.state = if ((job.exit ?: 0) == 0 &&
            !job.output.contains("PENDING")) "done" else "failed"
        if (job.state == "done") mDone.incrementAndGet() else mFailed.incrementAndGet()
        store.log("shell", "${job.state} ${job.id} exit ${job.exit}")
        prune(job.finishedAt)
    }

    private fun b64(s: String): String =
        Base64.encodeToString(s.toByteArray(), Base64.NO_WRAP)

    /** v4.0.7 bulletproof server: bind/accept retry with backoff —
     *  a transient bind clash or accept failure never kills Bridge
     *  for the session. stop() is the only off switch. */
    fun start() {
        if (wantRunning) return
        wantRunning = true
        scope.launch {
            var backoffMs = 500L
            while (wantRunning) {
                var ss: ServerSocket? = null
                try {
                    ss = ServerSocket()
                    ss.reuseAddress = true
                    ss.bind(java.net.InetSocketAddress(
                        InetAddress.getByName("127.0.0.1"), 47821), 64)
                    server = ss; startedAt = System.currentTimeMillis()
                    backoffMs = 500L
                    while (wantRunning && !ss.isClosed) {
                        val client = ss.accept()
                        launch { runCatching { handle(client) }.onFailure {
                            lastError = "bridge handle " + it.javaClass.simpleName +
                                ": " + (it.message ?: "") } }
                    }
                } catch (e: Exception) {
                    if (wantRunning) {
                        mRestarts.incrementAndGet()
                        lastError = "bridge restart: " + (e.message ?: e.javaClass.simpleName)
                        delay(backoffMs)
                        backoffMs = minOf(backoffMs * 2, 10_000L)
                    }
                } finally {
                    if (server === ss) server = null
                    runCatching { ss?.close() }
                }
            }
        }
    }
    fun stop() {
        wantRunning = false
        runCatching { server?.close() }; server = null
        wakeAll()
    }
    /** v4.0.7 proof job: server nonce echoed by a real helper job. */
    fun enqueueProof(): Pair<ShellJob, String> {
        val nonce = UUID.randomUUID().toString().replace("-", "").take(16)
        return enqueue(HelperLogic.proofCmd(nonce), "Bridge proof") to nonce
    }
    fun jobStateLine(id: String?): String {
        val job = jobs.firstOrNull { it.id == id } ?: return "JOBSTATE unknown"
        return "JOBSTATE ${job.id} ${job.state} ${job.exit ?: -1} " +
            b64(job.output.takeLast(2000))
    }

    private fun handle(client: java.net.Socket) {
        client.use { s ->
            s.tcpNoDelay = true; s.soTimeout = 30_000
            val line = s.getInputStream().bufferedReader().readLine() ?: return
            val out = s.getOutputStream().bufferedWriter()
            val parts = line.split(" ", limit = 2)
            val tokenOk = parts.size >= 2 && MessageDigest.isEqual(
                parts[0].toByteArray(), store.token().toByteArray())
            if (!tokenOk) {
                mDenied.incrementAndGet()
                lastError = "helper token mismatch — tap Connect in CORE"
                out.write("DENIED bad token — tap Auto-connect in CORE (no typing)\n")
                out.flush(); return
            }
            helperLastSeen = System.currentTimeMillis()
            if (lastError.startsWith("helper token mismatch")) lastError = ""
            val cmd = parts[1].trim()
            when {
                cmd == "ping" -> out.write("PONG\n")
                cmd.startsWith("shell hello") ->
                    out.write("HELLO ${HelperLogic.PROTOCOL} lanes=${HelperLogic.LANES} " +
                        "longpoll=${HelperLogic.LONGPOLL_MS} stream=chunk\n")
                cmd == "shell metrics" -> out.write(metrics() + "\n")
                cmd == "shell proof" -> {
                    val (job, nonce) = enqueueProof()
                    out.write("PROOF ${job.id} $nonce\n")
                }
                cmd.startsWith("shell job ") ->
                    out.write(jobStateLine(cmd.removePrefix("shell job ").trim()) + "\n")
                cmd == "rf diag" || cmd == "rf status" || cmd == "wifi scan" || cmd == "cell status" || cmd == "nfc status" -> {
                    val json = scanner?.rfSnapshotJson(0, "rf_status")
                        ?: "{\"ok\":false,\"type\":\"rf_status\",\"source\":\"secmon-rf\",\"status\":\"scanner unavailable\"}"
                    runCatching { sharedDir.mkdirs(); File(sharedDir, "rf.json").writeText(json) }
                    out.write(json + "\n")
                }
                cmd.startsWith("rf live") -> {
                    // rf live [seconds] [intervalSec] -> JSON-lines stream, flushed per snapshot.
                    val p = cmd.split(" ").mapNotNull { it.toIntOrNull() }
                    val secs = (p.getOrNull(0) ?: 30).coerceIn(1, 300)
                    val interval = (p.getOrNull(1) ?: 2).coerceIn(1, 10)
                    val end = System.currentTimeMillis() + secs * 1000L
                    var seq = 0
                    while (System.currentTimeMillis() < end) {
                        val json = scanner?.rfSnapshotJson(seq)
                            ?: "{\"ok\":false,\"type\":\"rf_snapshot\",\"source\":\"secmon-rf\",\"seq\":$seq,\"status\":\"scanner unavailable\"}"
                        out.write(json + "\n"); out.flush()
                        runCatching { sharedDir.mkdirs(); File(sharedDir, "rf.json").writeText(json) }
                        seq++
                        if (System.currentTimeMillis() + interval * 1000L < end) Thread.sleep(interval * 1000L) else break
                    }
                    store.log("rf", "live stream ${secs}s interval=${interval}s snapshots=$seq")
                }
                cmd.startsWith("tag") || cmd.startsWith("beacon") || cmd == "nfc tag" -> {
                    val json = when {
                        cmd == "beacon on" -> { scanner?.beacon?.start(); scanner?.tagExportJson(0) }
                        cmd == "beacon off" -> { scanner?.beacon?.stop(); scanner?.tagExportJson(0) }
                        cmd.startsWith("tag scan") -> scanner?.tagExportJson(
                            cmd.removePrefix("tag scan").trim().toIntOrNull() ?: 8)
                        else -> scanner?.tagExportJson(0)
                    } ?: "{\"ok\":false,\"source\":\"core-tags\",\"count\":0,\"tags\":[]}"
                    runCatching { sharedDir.mkdirs(); File(sharedDir, "tags.json").writeText(json) }
                    store.log("tags", cmd)
                    out.write(json + "\n")
                }
                cmd == "ble export" || cmd == "ble status" || cmd.startsWith("ble scan") -> {
                    val secs = if (cmd.startsWith("ble scan"))
                        cmd.removePrefix("ble scan").trim().toIntOrNull() ?: 8 else 0
                    val json = scanner?.bleExportJson(secs)
                        ?: "{\"ok\":false,\"source\":\"secmon-ble\",\"status\":\"scanner unavailable\",\"count\":0,\"devices\":[]}"
                    runCatching { sharedDir.mkdirs(); File(sharedDir, "ble.json").writeText(json) }
                    store.log("ble", "export ${json.length} bytes scan=${secs}s")
                    out.write(json + "\n")
                }
                cmd.startsWith("shell pollwait") -> {
                    // Long-poll: hold until a claimable job exists or
                    // deadline. Enqueue notifies wakeLock -> instant.
                    val p = cmd.split(" ")
                    val waitMs = (p.getOrNull(2)?.toLongOrNull()
                        ?: HelperLogic.LONGPOLL_MS.toLong())
                        .coerceIn(0, HelperLogic.LONGPOLL_MS.toLong())
                    val urgentOnly = p.getOrNull(3) == "urgent"
                    mLongpolls.incrementAndGet()
                    val deadline = System.currentTimeMillis() + waitMs
                    var gen = synchronized(wakeLock) { helperWaiters++; wakeGen }
                    var job = claimNext(urgentOnly)
                    try {
                        while (job == null && server != null) {
                            val left = deadline - System.currentTimeMillis()
                            if (left <= 0) break
                            synchronized(wakeLock) {
                                if (wakeGen == gen) wakeLock.wait(minOf(left, 1000L))
                                gen = wakeGen
                            }
                            helperLastSeen = System.currentTimeMillis()
                            job = claimNext(urgentOnly)
                        }
                    } finally {
                        synchronized(wakeLock) { helperWaiters-- }
                    }
                    helperLastSeen = System.currentTimeMillis()
                    if (job == null) out.write("NONE\n") else out.write(
                        "JOB2 ${job.id} ${HelperLogic.jobPriority(job.label)} " +
                        "${HelperLogic.runTimeoutFor(job.label)} " +
                        "${b64(job.label.ifBlank { "job" })} ${b64(job.cmd)}\n")
                }
                cmd == "shell poll" -> {
                    // Legacy dispatch removed. A reset (not an empty reply)
                    // makes a helper stuck in protocol 1 renegotiate v2.
                    s.setSoLinger(true, 0)
                    return
                }
                cmd.startsWith("shell chunk") -> {
                    val p = cmd.split(" ", limit = 4)
                    val job = jobs.firstOrNull { it.id == p.getOrNull(2) }
                    when {
                        job == null -> out.write("UNKNOWN-JOB\n")
                        job.state == "cancelled" -> out.write("CANCELLED\n")
                        HelperLogic.isTerminalState(job.state) ->
                            out.write("TERMINAL\n")
                        else -> {
                            val payload = p.getOrNull(3)
                            if (!payload.isNullOrBlank() && payload != "-") {
                                val text = runCatching { String(
                                    Base64.decode(payload, Base64.NO_WRAP)) }
                                    .getOrDefault("")
                                if (text.isNotEmpty()) {
                                    job.output = (job.output + text)
                                        .takeLast(HelperLogic.STREAM_CAP)
                                    mChunks.incrementAndGet()
                                }
                            }
                            out.write("OK\n")
                        }
                    }
                }
                cmd.startsWith("shell done2") -> {
                    val p = cmd.split(" ")
                    jobs.firstOrNull { it.id == p.getOrNull(2) }
                        ?.let { finish(it, p.getOrNull(3)?.toIntOrNull()) }
                    out.write("OK\n")
                }
                cmd.startsWith("shell done") -> {
                    val p = cmd.split(" ")
                    jobs.firstOrNull { it.id == p.getOrNull(2) }
                        ?.let { finish(it, p.getOrNull(3)?.toIntOrNull()) }
                    out.write("OK\n")
                }
                else -> out.write("UNKNOWN\n")
            }
            out.flush()
        }
    }
}
