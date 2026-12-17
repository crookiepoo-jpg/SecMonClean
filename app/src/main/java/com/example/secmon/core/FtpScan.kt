package com.example.secmon.core

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/** FTP probe as a scan (v2.12.0). Own LAN/tailnet only (ScopeGuard),
 *  read-only sequence: banner -> FEAT -> SYST -> USER anonymous ->
 *  PASS probe@localhost only if 331 -> TYPE I -> EPSV/PASV -> QUIT.
 *  No brute force, no upload/delete, no listing beyond the anon verdict.
 *  Timeout 3s, full probes rate-limited 1 host/sec, cycle mode targets
 *  ONE host per interval (no parallel hammering). */

data class FtpStep(val cmd: String, val code: Int, val text: String)

data class FtpRow(
    val host: String,
    val verdict: String,           // EXPOSED | WEAK | OK | CLOSED | FILTERED
    val banner: String = "",
    val tls: Boolean = false,
    val anon: String = "unknown",  // allowed | denied | unknown
    val syst: String = "",
    val features: List<String> = emptyList(),
    val passive: String = "",
    val rttMs: Long = -1,
    val steps: List<FtpStep> = emptyList(),
    val ts: Long = System.currentTimeMillis(),
) {
    val open: Boolean get() = verdict != "CLOSED" && verdict != "FILTERED"
    fun digest(): String = FtpLogic.digestLine(this)
    fun detail(): String = FtpLogic.detailText(this)
    fun fix(): String = FtpLogic.fixFor(verdict)
}

object FtpLogic {
    const val PORT = 21
    const val TIMEOUT_MS = 3000
    const val RATE_MS = 1000L
    val CYCLE_INTERVALS = listOf(5, 10, 30, 60)
    const val CYCLE_DEFAULT_SEC = 10

    fun normalizeInterval(sec: Int): Int =
        CYCLE_INTERVALS.minByOrNull { kotlin.math.abs(it - sec) } ?: CYCLE_DEFAULT_SEC

    /** Wait after probing one cycle host: closed/filtered skip fast (1s),
     *  open host holds the full interval slot. Pure, tested. */
    fun cycleWaitMs(verdict: String, intervalSec: Int, elapsedMs: Long): Long {
        if (verdict == "CLOSED" || verdict == "FILTERED") return 1000L
        return (intervalSec * 1000L - elapsedMs).coerceAtLeast(0L)
    }

    fun cycleProgress(done: Int, total: Int, host: String, leftSec: Int): String =
        "cycle $done/$total · target $host · next in ${leftSec}s"

    /** Reply code from first line, 0 if none/garbled. */
    fun replyCode(lines: List<String>): Int =
        lines.firstOrNull()?.take(3)?.toIntOrNull() ?: 0

    /** True when a multiline reply (211-...) is complete (211 ...). */
    fun replyComplete(lines: List<String>): Boolean {
        if (lines.isEmpty()) return false
        val first = lines.first()
        if (first.length < 4 || first[3] != '-') return first.take(3).toIntOrNull() != null
        val code = first.take(3)
        return lines.drop(1).any { it.startsWith(code + " ") || it == code }
    }

    /** FEAT feature tokens from a 211 reply (AUTH TLS, UTF8, EPSV...). */
    fun parseFeatures(lines: List<String>): List<String> =
        lines.map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("211") }
            .map { it.uppercase() }
            .distinct()

    fun tlsOffered(features: List<String>): Boolean =
        features.any { it.startsWith("AUTH TLS") || it.startsWith("AUTH SSL") }

    fun anonVerdict(userCode: Int, passCode: Int): String = when {
        userCode == 230 || passCode == 230 -> "allowed"
        userCode == 530 || passCode == 530 -> "denied"
        else -> "unknown"
    }

    /** EXPOSED anon 230 · WEAK plain/no AUTH TLS · OK anon denied + TLS. */
    fun verdictFor(anon: String, tls: Boolean): String = when {
        anon == "allowed" -> "EXPOSED"
        tls && anon == "denied" -> "OK"
        else -> "WEAK"
    }

    fun fixFor(verdict: String): String = when (verdict) {
        "EXPOSED" -> "Disable anonymous FTP now; require auth over FTPS/SFTP, or turn FTP off."
        "WEAK" -> "Plain FTP sends credentials cleartext. Disable FTP or switch to SFTP/FTPS (AUTH TLS)."
        "OK" -> "Anonymous denied and AUTH TLS offered. Keep patched; prefer SFTP; never port-forward 21."
        "CLOSED" -> "No FTP here. Nothing to fix."
        else -> "No answer (filtered/offline). Confirm the host is yours and expected."
    }

    /** Passive data port from EPSV 229 (|||port|) or PASV 227 (h,h,h,h,p1,p2). */
    fun passivePort(text: String): Int {
        Regex("""\(\|\|\|(\d+)\|\)""").find(text)?.let {
            return it.groupValues[1].toIntOrNull() ?: -1
        }
        Regex("""\((\d+),(\d+),(\d+),(\d+),(\d+),(\d+)\)""").find(text)?.let {
            val p1 = it.groupValues[5].toIntOrNull() ?: return -1
            val p2 = it.groupValues[6].toIntOrNull() ?: return -1
            return p1 * 256 + p2
        }
        return -1
    }

    fun digestLine(r: FtpRow): String {
        val tls = if (r.tls) "TLS" else "no-TLS"
        val rtt = if (r.rttMs >= 0) " ${r.rttMs}ms" else ""
        val banner = if (r.banner.isBlank()) "" else " · " + r.banner.take(42)
        return "${r.host}:21 ${r.verdict} anon=${r.anon} $tls$rtt$banner"
    }

    fun detailText(r: FtpRow): String = buildString {
        appendLine(digestLine(r))
        if (r.syst.isNotBlank()) appendLine("SYST: ${r.syst}")
        if (r.features.isNotEmpty()) appendLine("FEAT: " + r.features.joinToString(", "))
        if (r.passive.isNotBlank()) appendLine("Passive: ${r.passive}")
        appendLine("Fix: " + fixFor(r.verdict))
        appendLine("Packet sequence:")
        r.steps.forEach { s -> appendLine("  > ${s.cmd}  < ${s.code} ${s.text.take(90)}") }
    }.trim()

    fun summary(rows: List<FtpRow>): String {
        if (rows.isEmpty()) return "FTP scan: no rows yet — tap FTP scan (LAN) or Cycle"
        val counts = listOf("EXPOSED", "WEAK", "OK", "CLOSED", "FILTERED")
            .map { v -> v to rows.count { it.verdict == v } }
            .filter { it.second > 0 }
            .joinToString(" · ") { "${it.first} ${it.second}" }
        return "FTP ${rows.size} hosts · $counts"
    }

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\n", " ").replace("\r", " ")

    fun exportJson(rows: List<FtpRow>): String = buildString {
        append("{\"tool\":\"core-ftp-scan\",\"version\":\"2.12.0\",\"rows\":[")
        rows.forEachIndexed { i, r ->
            if (i > 0) append(",")
            append("{\"host\":\"${r.host}\",\"port\":21,\"verdict\":\"${r.verdict}\",")
            append("\"banner\":\"${esc(r.banner)}\",\"tls\":${r.tls},\"anon\":\"${r.anon}\",")
            append("\"syst\":\"${esc(r.syst)}\",\"passive\":\"${esc(r.passive)}\",")
            append("\"rttMs\":${r.rttMs},\"features\":[")
            append(r.features.joinToString(",") { "\"${esc(it)}\"" })
            append("],\"codes\":[")
            append(r.steps.joinToString(",") { it.code.toString() })
            append("]}")
        }
        append("]}")
    }

    /** Rank worst first for the one-screen digest. */
    fun rank(rows: List<FtpRow>): List<FtpRow> {
        val order = mapOf("EXPOSED" to 0, "WEAK" to 1, "OK" to 2, "FILTERED" to 3, "CLOSED" to 4)
        return rows.sortedWith(compareBy({ order[it.verdict] ?: 5 }, { it.host }))
    }

    /** Bounded candidate list: known LAN hosts first, then /24 sweep. */
    fun candidates(known: List<String>, base: String): List<String> {
        val knownClean = known.map { it.trim() }
            .filter { ScopeGuard.isAuthorized(it) }.distinct()
        if (base.isBlank()) return knownClean
        val sweep = (1..254).map { base + it }
        return (knownClean + sweep).distinct()
    }
}

class FtpEngine(private val ctx: Context) {
    @Volatile var cancelled = false

    fun subnetBase(): String {
        val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
        @Suppress("DEPRECATION") val ipInt = wm?.connectionInfo?.ipAddress ?: 0
        if (ipInt == 0) return ""
        return "${ipInt and 0xff}.${ipInt shr 8 and 0xff}.${ipInt shr 16 and 0xff}."
    }

    private fun readReply(reader: BufferedReader): List<String> {
        val lines = mutableListOf<String>()
        while (lines.size < 40) {
            val line = reader.readLine() ?: break
            lines += line
            if (FtpLogic.replyComplete(lines)) break
        }
        return lines
    }

    /** Full read-only probe of one host. Blocking; call on IO. */
    fun probe(host: String): FtpRow {
        if (!ScopeGuard.isAuthorized(host))
            return FtpRow(host, "FILTERED", banner = "REFUSED outside own LAN/tailnet")
        val steps = mutableListOf<FtpStep>()
        val t0 = System.currentTimeMillis()
        var rtt = -1L
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, FtpLogic.PORT), FtpLogic.TIMEOUT_MS)
                rtt = System.currentTimeMillis() - t0
                s.soTimeout = FtpLogic.TIMEOUT_MS
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val out = s.getOutputStream()
                fun cmd(c: String): List<String> {
                    out.write((c + "\r\n").toByteArray()); out.flush()
                    val lines = readReply(reader)
                    steps += FtpStep(c, FtpLogic.replyCode(lines),
                        lines.joinToString(" | ").take(160))
                    return lines
                }
                val greeting = readReply(reader)
                steps += FtpStep("(connect)", FtpLogic.replyCode(greeting),
                    greeting.joinToString(" | ").take(160))
                val banner = greeting.firstOrNull()?.drop(4)?.trim() ?: ""
                val feat = cmd("FEAT")
                val features = if (FtpLogic.replyCode(feat) == 211)
                    FtpLogic.parseFeatures(feat) else emptyList()
                val systLines = cmd("SYST")
                val syst = systLines.firstOrNull()?.drop(4)?.trim() ?: ""
                val user = cmd("USER anonymous")
                val userCode = FtpLogic.replyCode(user)
                var passCode = 0
                if (userCode == 331) passCode = FtpLogic.replyCode(cmd("PASS probe@localhost"))
                cmd("TYPE I")
                var passive = ""
                val epsv = cmd("EPSV")
                val epsvPort = FtpLogic.passivePort(epsv.joinToString(" "))
                if (epsvPort > 0) passive = "EPSV port $epsvPort"
                else {
                    val pasv = cmd("PASV")
                    val pasvPort = FtpLogic.passivePort(pasv.joinToString(" "))
                    if (pasvPort > 0) passive = "PASV port $pasvPort"
                }
                runCatching { cmd("QUIT") }
                val anon = FtpLogic.anonVerdict(userCode, passCode)
                val tls = FtpLogic.tlsOffered(features)
                return FtpRow(host, FtpLogic.verdictFor(anon, tls), banner, tls,
                    anon, syst, features, passive, rtt, steps)
            }
        } catch (e: ConnectException) {
            return FtpRow(host, "CLOSED", rttMs = System.currentTimeMillis() - t0, steps = steps)
        } catch (e: SocketTimeoutException) {
            return FtpRow(host, "FILTERED", rttMs = System.currentTimeMillis() - t0, steps = steps)
        } catch (e: Exception) {
            return FtpRow(host, "FILTERED", banner = (e.message ?: "error").take(60),
                rttMs = System.currentTimeMillis() - t0, steps = steps)
        }
    }

    private fun portOpen(host: String): Boolean = try {
        Socket().use { s ->
            s.connect(InetSocketAddress(host, FtpLogic.PORT), 320); true
        }
    } catch (e: Exception) { false }

    /** Full-LAN default: known hosts + bounded /24 :21 sweep, then deep
     *  probe open hosts sequentially at 1 host/sec. Rows stream via onRow. */
    suspend fun scanLan(
        known: List<String>,
        onPhase: (String) -> Unit,
        onRow: (FtpRow) -> Unit,
    ): List<FtpRow> = withContext(Dispatchers.IO) {
        cancelled = false
        val base = subnetBase()
        val cands = FtpLogic.candidates(known, base)
        if (cands.isEmpty()) {
            onPhase("FTP scan blocked: not on Wi-Fi and no known LAN hosts")
            return@withContext emptyList()
        }
        onPhase("FTP sweep ${cands.size} hosts tcp/21 (known first, bounded /24)…")
        val sem = Semaphore(32)
        val open = coroutineScope {
            cands.map { host ->
                async { sem.withPermit { if (!cancelled && portOpen(host)) host else null } }
            }.awaitAll().filterNotNull()
        }
        onPhase("FTP open on ${open.size} host(s); probing 1/sec read-only…")
        val rows = mutableListOf<FtpRow>()
        var lastStart = 0L
        for (host in open) {
            if (cancelled) break
            val wait = FtpLogic.RATE_MS - (System.currentTimeMillis() - lastStart)
            if (lastStart > 0 && wait > 0) delay(wait)
            lastStart = System.currentTimeMillis()
            val row = probe(host)
            rows += row; onRow(row)
            onPhase("FTP ${rows.size}/${open.size} ${row.digest()}")
        }
        onPhase("FTP scan done: " + FtpLogic.summary(rows) +
            " · ${cands.size - open.size} closed/filtered" +
            if (cancelled) " (cancelled, partial)" else "")
        FtpLogic.rank(rows)
    }
}
