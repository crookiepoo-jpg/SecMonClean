package com.example.secmon.core

/** Clipboard ISSUES (v3.7.4): failures only, short, deduped.
 *  Automatic copy happens ONLY when something failed; success leaves
 *  the clipboard untouched. Max 5 failure lines, no OK/counts/
 *  boilerplate. Manual Copy issues still forces a short copy.
 *  Secrets, tokens and proxy values are redacted, never copied. */
object IssuesLogic {
    const val VERSION = "3.7.4"
    const val MAX_LINES = 5
    private val failRe = Regex(
        "\\b(EXPOSED|FAILED|FAIL|PENDING|MISSING|WEAK|REFUSED|" +
            "UNREACHABLE|SHELL-LISTENER|WEB-SHELL|NOT SENT|CANCELLED|WARN)\\b",
        RegexOption.IGNORE_CASE)
    private val secretRe = Regex(
        "((?:token|password|passwd|secret|api[_-]?key|authorization|" +
            "proxy(?:_pac)?(?:_url)?|pac)\\s*[:=]\\s*)\\S+",
        RegexOption.IGNORE_CASE)

    fun redact(line: String): String {
        var out = line.trim().removePrefix("- ").trim()
        out = secretRe.replace(out) { it.groupValues[1] + "[redacted]" }
        out = Regex("(https?://)[^/@\\s]+@").replace(out) {
            it.groupValues[1] + "[redacted]@" }
        return out.take(160)
    }

    /** Dedupe key: same failure with new pid/job/time = same issue. */
    fun norm(line: String): String = line.lowercase()
        .replace(Regex("pid[= ]\\d+"), "pid")
        .replace(Regex("\\b[0-9a-f]{8}\\b"), "id")
        .replace(Regex("\\d{2}:\\d{2}(:\\d{2})?"), "time")
        .replace(Regex("\\s+"), " ").trim()

    fun failureLines(lines: List<String>): List<String> {
        val seen = mutableSetOf<String>(); val out = mutableListOf<String>()
        for (raw in lines.flatMap { it.split("\n") }) {
            val l = redact(raw)
            if (l.isBlank() || !failRe.containsMatchIn(l)) continue
            if (seen.add(norm(l))) out.add(l)
            if (out.size >= MAX_LINES) break
        }
        return out
    }

    fun build(tool: String, cmd: String, lines: List<String>,
              rc: Int = 0): String {
        val fails = failureLines(lines)
        val head = "ISSUES " + tool + " v" + VERSION + " " + cmd + " rc=" + rc
        val body = if (fails.isEmpty()) listOf("OK no failures") else fails
        return head + "\n" + body.joinToString("\n") { "- " + it } + "\n"
    }

    fun hasIssues(text: String): Boolean =
        text.lines().any { it.startsWith("- ") && failRe.containsMatchIn(it) }

    /** Automatic copy gate: failure only, never on success. */
    fun shouldCopy(rc: Int, lines: List<String>): Boolean =
        rc != 0 || failureLines(lines).isNotEmpty()
}
