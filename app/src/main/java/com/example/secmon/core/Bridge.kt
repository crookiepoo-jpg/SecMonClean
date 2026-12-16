package com.example.secmon.core

import com.example.secmon.data.Store
import kotlinx.coroutines.*
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Straight Termux bridge. Localhost only, paired token, full native shell syntax
 * executed by scripts/termux-bridge.sh polling this server.
 * Protocol (one line in, lines out): "<token> <command>"
 *   shell poll            -> "JOB <id>" + command via shared file, or "NONE"
 *   shell done <id> <exit>-> records completion, output read from shared file
 *   ping                  -> "PONG"
 */
class Bridge(private val store: Store, private val sharedDir: File, private val scanner: Scanner? = null) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: ServerSocket? = null
    val jobs = ConcurrentLinkedQueue<ShellJob>()
    @Volatile var helperLastSeen: Long = 0; private set
    @Volatile var lastError: String = ""; private set
    val running: Boolean get() = server != null

    fun enqueue(cmd: String): ShellJob {
        val job = ShellJob(UUID.randomUUID().toString().take(8), cmd)
        jobs += job; store.log("shell", "queued: $cmd"); return job
    }
    fun cancel(id: String?): String {
        val job = jobs.firstOrNull { it.id == id } ?: jobs.firstOrNull { it.state == "running" || it.state == "queued" }
            ?: return "no cancellable job"
        job.state = "cancelled"; return "cancelled ${job.id}"
    }
    fun status(): String {
        val seen = if (helperLastSeen == 0L) "never" else "${(System.currentTimeMillis() - helperLastSeen) / 1000}s ago"
        return "bridge ${if (running) "ON" else "OFF"} · helper last seen $seen · " +
            "queued ${jobs.count { it.state == "queued" }} running ${jobs.count { it.state == "running" }} " +
            "done ${jobs.count { it.state == "done" }}" + if (lastError.isNotBlank()) " · last error: $lastError" else ""
    }

    fun start() {
        if (server != null) return
        scope.launch {
            runCatching {
                val ss = ServerSocket(47821, 8, InetAddress.getByName("127.0.0.1"))
                server = ss
                while (!ss.isClosed) {
                    val client = ss.accept()
                    launch { handle(client) }
                }
            }.onFailure { lastError = it.message ?: "bridge failed"; server = null }
        }
    }
    fun stop() { runCatching { server?.close() }; server = null }

    private fun handle(client: java.net.Socket) {
        client.use { s ->
            val line = s.getInputStream().bufferedReader().readLine() ?: return
            val out = s.getOutputStream().bufferedWriter()
            val parts = line.split(" ", limit = 2)
            if (parts.size < 2 || parts[0] != store.token()) {
                out.write("DENIED bad token. Fix: SecMon Console [copy token], then Termux: termux-clipboard-get | tr -d '\\n' > ~/.secmon_token && chmod 600 ~/.secmon_token\n")
                out.flush(); return
            }
            helperLastSeen = System.currentTimeMillis()
            val cmd = parts[1].trim()
            when {
                cmd == "ping" -> out.write("PONG\n")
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
                cmd == "shell poll" -> {
                    val job = jobs.firstOrNull { it.state == "queued" }
                    if (job == null) out.write("NONE\n") else {
                        job.state = "running"
                        sharedDir.mkdirs()
                        val tmp = File(sharedDir, "cmd.tmp"); val dst = File(sharedDir, "cmd.txt")
                        tmp.writeText(job.cmd); tmp.renameTo(dst)
                        out.write("JOB ${job.id}\n")
                    }
                }
                cmd.startsWith("shell done") -> {
                    val p = cmd.split(" ")
                    val job = jobs.firstOrNull { it.id == p.getOrNull(2) }
                    if (job != null) {
                        job.exit = p.getOrNull(3)?.toIntOrNull()
                        job.output = runCatching { File(sharedDir, "out.txt").readText().take(512_000) }.getOrDefault("")
                        job.state = "done"; store.log("shell", "done ${job.id} exit ${job.exit}")
                    }
                    out.write("OK\n")
                }
                else -> out.write("UNKNOWN\n")
            }
            out.flush()
        }
    }
}
