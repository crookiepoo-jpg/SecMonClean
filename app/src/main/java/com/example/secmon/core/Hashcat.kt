package com.example.secmon.core

/** Hashcat lab lane (v3.6.9): OWN hashes / lab only.
 *  Identify locally, run via Termux `caps hashcat` (core-tools lane,
 *  Bridge-queued, watched). No credential theft, no cracking other
 *  people's hashes, no network-capture modes. Wordlist/mask runs are
 *  gated behind the own-lab confirmation (--own / button label). */
data class HashId(val name: String, val mode: Int, val confidence: String,
                  val note: String)

object HashcatLogic {
    const val SAFE_WORD = "core-lab"
    // md5("core-lab") — generated lab hash, safe to crack anywhere.
    const val SAFE_HASH = "284a48b063127b0bc32299c92ce3a5bf"
    const val SAFE_MODE = 0
    const val DEFAULT_WORDLIST = "~/downloads/wordlist.txt"
    const val DEFAULT_MASK = "?l?l?l?l?d?d"
    // Lab modes only. Network-capture / handshake modes deliberately absent.
    val ALLOWED_MODES = setOf(0, 100, 500, 1000, 1300, 1400, 1700,
        1800, 3200, 7400, 10800)

    fun identify(raw: String): HashId {
        val h = raw.trim()
        if (h.isEmpty()) return HashId("empty", -1, "none",
            "paste your own lab hash, or tap Safe test")
        when {
            h.startsWith("\$2a\$") || h.startsWith("\$2b\$") ||
                h.startsWith("\$2y\$") ->
                return HashId("bcrypt", 3200, "high", "slow by design; benchmark first")
            h.startsWith("\$6\$") ->
                return HashId("sha512crypt", 1800, "high", "Unix crypt, own-lab only")
            h.startsWith("\$5\$") ->
                return HashId("sha256crypt", 7400, "high", "Unix crypt, own-lab only")
            h.startsWith("\$1\$") ->
                return HashId("md5crypt", 500, "high", "Unix crypt, own-lab only")
            h.startsWith("\$argon2") ->
                return HashId("argon2", -1, "high",
                    "hashcat lane does not run argon2 here; use the issuing app to verify")
        }
        if (!h.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' })
            return HashId("unknown", -1, "low",
                "not plain hex / known crypt prefix — check for salt/format")
        return when (h.length) {
            32 -> HashId("MD5 (or NTLM)", 0, "medium",
                "32 hex is ambiguous: MD5 mode 0, NTLM mode 1000 — pick by source")
            40 -> HashId("SHA1", 100, "high", "plain SHA1, unsalted")
            56 -> HashId("SHA224", 1300, "medium", "plain SHA2-224")
            64 -> HashId("SHA256", 1400, "high", "plain SHA2-256, unsalted")
            96 -> HashId("SHA384", 10800, "medium", "plain SHA2-384")
            128 -> HashId("SHA512", 1700, "high", "plain SHA2-512, unsalted")
            else -> HashId("unknown hex ${h.length}", -1, "low",
                "hex length ${h.length} matches no lab mode here")
        }
    }

    fun describe(raw: String): String {
        val id = identify(raw)
        return if (id.mode >= 0)
            "${id.name} · hashcat -m ${id.mode} · confidence ${id.confidence} · ${id.note}"
        else "${id.name} · no lab mode · ${id.note}"
    }

    fun maskValid(mask: String): Boolean {
        val m = mask.trim()
        if (m.isEmpty() || m.length > 64) return false
        if (m.any { it.isWhitespace() || it in "'\";|&\$`\\<>()" }) return false
        return m.contains("?l") || m.contains("?u") || m.contains("?d") ||
            m.contains("?s") || m.contains("?a") || m.contains("?h") ||
            m.contains("?H")
    }

    fun wordlistValid(path: String): Boolean {
        val p = path.trim()
        return p.isNotEmpty() && p.length <= 200 &&
            p.none { it.isWhitespace() || it in "'\";|&\$`\\<>()" }
    }

    fun hashValid(hash: String): Boolean {
        val h = hash.trim()
        return h.isNotEmpty() && h.length <= 512 &&
            h.none { it.isWhitespace() || it in "'\";|&`\\<>()" }
    }

    private fun q(s: String): String = "'" + s.trim().replace("'", "") + "'"

    /** Termux command CORE queues via Bridge. caps = core-tools lane. */
    fun command(action: String, hash: String = "", mode: Int = -1,
                wordlist: String = DEFAULT_WORDLIST,
                mask: String = DEFAULT_MASK): String = when (action) {
        "status" -> "caps hashcat status"
        "install" -> "caps hashcat install"
        "benchmark" -> "caps hashcat benchmark"
        "test" -> "caps hashcat test"
        "verde" -> "caps hashcat verde"
        "verde-test" -> "caps hashcat verde-test"
        "identify" -> "caps hashcat identify " + q(hash)
        "wordlist" -> "caps hashcat wordlist " + q(hash) +
            " --mode " + mode + " --wordlist " + q(wordlist) + " --own"
        "mask" -> "caps hashcat mask " + q(hash) +
            " --mode " + mode + " --mask " + q(mask) + " --own"
        else -> "caps hashcat status"
    }

    fun summary(): String =
        "Hashcat lab: identify · status/install · benchmark · safe test " +
        "(md5 core-lab) · wordlist/mask own-lab only · verde remote check. " +
        "No other people's hashes, no capture modes."
}
