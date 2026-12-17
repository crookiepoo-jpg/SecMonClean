package com.example.secmon.core

/** Clipboard ISSUES (v2.15.1): concise paste-to-Bodhi summary after runs.
 *  Same format as Termux tools: tool, version, verdict counts,
 *  EXPOSED/WARN/FAILED lines only, exact next fix. Secrets, tokens and
 *  proxy values are redacted, never copied. */
object IssuesLogic {
    const val VERSION = "2.15.1"
    private val issueRe = Regex(
        "(EXPOSED|WARN|FAILED|FAIL|PENDING|MISSING|WEAK|UNKNOWN|REFUSED|" +
            "UNREACHABLE|SHELL-LISTENER|WEB-SHELL|VERIFY|fix:|next:)",
        RegexOption.IGNORE_CASE)
    private val secretRe = Regex(
        "((?:token|password|passwd|secret|api[_-]?key|authorization|" +
            "proxy(?:_pac)?(?:_url)?|pac)\\s*[:=]\\s*)\\S+",
        RegexOption.IGNORE_CASE)

    fun redact(line: String): String {
        var out = line.trim()
        out = secretRe.replace(out) { it.groupValues[1] + "[redacted]" }
        out = Regex("(https?://)[^/@\\s]+@").replace(out) {
            it.groupValues[1] + "[redacted]@" }
        return out.take(240)
    }

    fun build(tool: String, cmd: String, lines: List<String>,
              rc: Int = 0): String {
        val clean = lines.flatMap { it.split("\n") }
            .map { redact(it) }.filter { it.isNotBlank() }
        val keys = listOf("EXPOSED", "WARN", "FAILED", "WEAK", "PENDING",
            "MISSING", "UNKNOWN", "OK", "CLOSED")
        val counts = keys.mapNotNull { k ->
            val n = clean.count {
                Regex("\\b" + k + "\\b", RegexOption.IGNORE_CASE)
                    .containsMatchIn(it) }
            if (n > 0) k + "=" + n else null
        }
        val issues = clean.filter { issueRe.containsMatchIn(it) }
            .distinct().take(40)
        val head = "ISSUES " + tool + " v" + VERSION + " cmd=" + cmd +
            " rc=" + rc + " counts=" +
            counts.joinToString(",").ifBlank { "none" }
        val body = if (issues.isEmpty())
            listOf("no EXPOSED/WARN/FAILED lines in this run") else issues
        return head + "\n" + body.joinToString("\n") { "- " + it } + "\n"
    }

    fun hasIssues(text: String): Boolean =
        Regex("\\b(EXPOSED|FAILED|WEAK)\\b", RegexOption.IGNORE_CASE)
            .containsMatchIn(text)
}
