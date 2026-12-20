package com.example.secmon.core

/** CORE v3.3.0 consolidation: Exec shows ONE family — `core` plus
 *  scan|contain|connect|push|ftp|bt|caps|issues|doctor. The 33 legacy
 *  project tools are NOT deleted: they stay in LEGACY_TOOLS as Exec
 *  aliases (`tool <id>`, old commands) and detail access, only their
 *  duplicate All-projects buttons retire. Missing tool -> honest
 *  PENDING + zip name, never faked. See CONSOLIDATION.md checklist. */
data class CoreTool(val id: String, val group: String, val label: String,
                    val desc: String, val bin: String, val args: String, val zip: String)

object ConsolidatedLogic {
    val LEGACY_TOOLS = listOf(
        // Samsung (parent)
        CoreTool("self-adb", "Samsung", "Self-ADB online", "Paired auto-connect + watchdog; feeds proxy fix + optimize", "self-adb", "status", "self-adb-v2.0.0.zip"),
        CoreTool("samsung-optimize", "Samsung", "Optimize Samsung", "Wi-Fi/battery/unrestricted Termux+Tailscale+CORE, reversible", "samsung-optimize", "--apply", "samsung-optimize-v1.0.1.zip"),
        CoreTool("proxy-status", "Samsung", "Proxy check", "Recognizes Tailscale benign vs unknown MITM; Fix proxy button clears unknown", "proxy-fix", "status", "proxy-fix-v1.0.1.zip"),
        // Security validation (complementary, not duplicates)
        CoreTool("canary", "Security", "Credential canary", "Fake-credential detection rate % per surface", "credential-canary", "", "credential-canary-v1.0.0.zip"),
        CoreTool("ftp-scan", "Security", "FTP scan + cycle", "Read-only FTP probe scan own LAN: banner/FEAT/anon/TLS verdicts, timed one-host cycle; same engine as Pentest FTP Scan", "ftp-scan", "", "hub-ftp-v1.1.1.zip"),
        CoreTool("shellwatch", "Security", "Shell-listener flag", "Web/app spawned shell or listener flag: ss/proc/log/authorized_keys evidence, allowlist vs shell ports; same flag as Packet Lab + Mesh Security", "shellwatch", "scan", "shellwatch-v1.0.1.zip"),
        CoreTool("attack-sim", "Security", "Attack simulation", "NFC/BLE/dev/MITM/WAN vectors BLOCKED/EXPOSED + fix", "attack-sim", "", "attack-sim-v1.0.0.zip"),
        // Mesh + HUB (one status, one digest)
        CoreTool("mesh-status", "Mesh/HUB", "Mesh status", "Verde/TV/proxy truth; same data as Exec connection manager", "mesh", "status", "mesh-upgrade-v1.0.5.zip"),
        CoreTool("hub-digest", "Mesh/HUB", "HUB digest", "One-screen all-signal digest incl. TV scanner source=TV", "hub", "digest", "xpipe-hub-v3.1.0.zip"),
        CoreTool("hub-hardcore", "Mesh/HUB", "HUB hardcore scan", "Full-LAN fused scan feeding CORE identity DB", "hub", "hardcore", "xpipe-hub-v3.1.0.zip"),
        CoreTool("btcap", "Mesh/HUB", "Packet Lab btcap", "Wireshark loop on btsnoop_hci.log: SMP/HCI/ATT decode, CVE pairing timeline", "btcap", "loop --once", "hub-btcap-v1.0.0.zip"),
        CoreTool("mesh-guard", "Mesh/HUB", "Mesh Security guard", "3-device detection + reversible containment: ADB exposure, proxy/PAC, unknown LAN, service health; same engine as Home Mesh Security card", "mesh-guard", "status", "mesh-guard-v1.1.3.zip"),
        CoreTool("hub-tags", "Mesh/HUB", "HUB tags", "CORE tag/beacon/NFC sensor fusion lines for the digest", "hub", "tags", "xpipe-hub-v3.1.0.zip"),
        // TV (peer)
        CoreTool("tv-scanner", "TV", "TV scanner node", "TV Wi-Fi/BT/LAN viewpoint into HUB/CORE digest", "tv-scanner", "scan", "tv-scanner-v1.0.0.zip"),
        CoreTool("tv-relay", "TV", "TV relay to verde", "Samsung>TV>verde fallback probe/wake/jump when verde acts up", "tv-relay", "fix", "tv-relay-v1.0.0.zip"),
        CoreTool("tv-optimize", "TV", "Optimize TV", "Wi-Fi/SSH persistence, reversible; complements TV Termux boot", "tv-optimize", "--apply", "tv-optimize-v1.0.0.zip"),
        CoreTool("tv-termux", "TV", "TV Termux status", "Real Termux+OpenSSH on TV, remote from Samsung", "tv-termux", "status", "tv-termux-v1.0.1.zip"),
        CoreTool("tv-backup", "TV", "TV backup", "Settings/apps/account-types fallback snapshot, verified", "tv-backup", "--apply", "tv-backup-v1.0.0.zip"),
        CoreTool("tv-restore", "TV", "TV restore", "One-command return TV to backed-up functional state", "tv-restore", "status", "tv-restore-v1.0.0.zip"),
        // Verde (server peer)
        CoreTool("verde-srv", "Verde", "Verde server status", "Web/files/media/pipe server on verde tailnet", "ssh", "verde srv status", "verde-server-v1.0.0.zip"),
        CoreTool("verde-persistence", "Verde", "Verde persistence", "Diagnose node/web/SSH drops; --apply firms watchdog/boot", "verde-persistence", "diagnose", "verde-persistence-v1.0.0.zip"),
        CoreTool("verde-live", "Verde", "Verde live dashboard", "Live 3-device connections/positioning one-screen; same engine as Home Live card", "live", "--once", "verde-live-v1.0.0.zip"),
        CoreTool("verde-optimize", "Verde", "Optimize verde", "Wake-lock/sshd/srv/boot/watchdog/log-rotate, verify ports, before/after snapshot", "verde-optimize", "", "verde-live-v1.0.0.zip"),
        CoreTool("symbiotic", "Verde", "Symbiotic heal", "Samsung parent + TV/verde peers: status/relay/heal in one (replaces duplicate verde-fix)", "symbiotic", "heal", "symbiotic-mesh-v1.0.0.zip"),
        // Toolchain (Go/Node native; Docker CLI+remote/proot, no local daemon unrooted)
        CoreTool("caps-doctor", "Toolchain", "Caps doctor", "Go/Node/Docker/proot one-screen truth + smoke tests", "caps", "doctor", "toolchain-capabilities-v1.0.1.zip"),
        CoreTool("caps-go", "Toolchain", "Go smoke", "go version + hello build/run in Termux", "caps", "go", "toolchain-capabilities-v1.0.1.zip"),
        CoreTool("caps-node", "Toolchain", "Node smoke", "node/npm versions + node -e smoke", "caps", "node", "toolchain-capabilities-v1.0.1.zip"),
        CoreTool("caps-docker", "Toolchain", "Docker status", "CLI/compose/daemon truth; unrooted = remote host or proot lane", "caps", "docker", "toolchain-capabilities-v1.0.1.zip"),
        CoreTool("caps-verde", "Toolchain", "Verde host check", "ssh verde Go/Node/proot versions; Docker READY only if docker info proves daemon", "caps", "verde", "toolchain-capabilities-v1.0.1.zip"),
        CoreTool("caps-docker-alt", "Toolchain", "Docker alternatives", "Ranked: udocker, proot-distro, GitHub Actions, QEMU, Linux node later", "caps", "docker-alt", "toolchain-capabilities-v1.0.1.zip"),
        CoreTool("cam-share", "Verde", "Cam-share link dashboard", "Verde cam widget-only SMS link: create/text/revoke/status, connected/viewing devices, access list, revoke per device/all; EULA gate in link, analytics on EULA acceptance only; Funnel public HTTPS honest; detail in Verde tab", "cam-share", "dashboard", "cam-share-v1.0.2.zip"),
        CoreTool("caps-hashcat", "Toolchain", "Hashcat lab", "Own-hash/lab only: identify, benchmark, safe test, wordlist/mask, verde check; detail in Pentest HASHCAT", "caps", "hashcat status", "core-tools-v1.1.6.zip"),
        CoreTool("cyberdeck", "Security", "Virtual Cyberdeck", "Wireshark/Packet Lab + LAN capture analysis + Nmap + Hashcat in one section; own LAN/tailnet only, read-only metadata, no credential intercept; detail in Scan>Cyberdeck", "deck", "status", "core-tools-v1.2.0.zip"),
    )
    /** The one visible family (v3.3.0). bin/args = Termux lane where
     *  one exists; internal engines dispatch in AppState.queueTool. */
    val FAMILY = listOf("scan", "contain", "connect", "push", "ftp",
        "bt", "caps", "issues", "doctor")
    val TOOLS = listOf(
        CoreTool("scan", "CORE", "scan", "Live+mesh+shell-listener+digest, one pass; detail in Scan", "mesh-guard", "scan", "mesh-guard-v1.1.3.zip"),
        CoreTool("contain", "CORE", "contain", "Mesh+shell reversible contain, verify-after; ADB flagged only, left running", "mesh-guard", "contain", "mesh-guard-v1.1.3.zip"),
        CoreTool("connect", "CORE", "connect", "Bridge auto-connect Samsung first, no typing + verde LAN/tailnet", "mesh", "status", "mesh-upgrade-v1.0.5.zip"),
        CoreTool("push", "CORE", "push", "Tailscale/LAN server-push to verde, SHA verified", "server-push", "", "verde-live-v1.0.0.zip"),
        CoreTool("ftp", "CORE", "ftp", "FTP scan+timed cycle, own LAN read-only; detail in Scan>Pentest", "ftp-scan", "", "hub-ftp-v1.1.1.zip"),
        CoreTool("bt", "CORE", "bt", "Classic+BLE+Packet Lab snoop; detail in Scan>Packet Lab", "btcap", "loop --once", "hub-btcap-v1.0.0.zip"),
        CoreTool("caps", "CORE", "caps", "Toolchain doctor Go/Node/Docker truth; detail in Contain", "caps", "doctor", "toolchain-capabilities-v1.0.1.zip"),
        CoreTool("issues", "CORE", "issues", "Manual ISSUES summary, secrets redacted", "mesh-guard", "verify", "mesh-guard-v1.1.3.zip"),
        CoreTool("doctor", "CORE", "doctor", "Bridge doctor Samsung first, verde/TV relay fallback", "mesh-guard", "status", "mesh-guard-v1.1.3.zip"),
    )
    val GROUPS = listOf("CORE")
    fun tool(id: String): CoreTool? = TOOLS.firstOrNull { it.id == id }
    /** Legacy alias lookup: every pre-v3 tool id still resolves. */
    fun legacyTool(id: String): CoreTool? =
        LEGACY_TOOLS.firstOrNull { it.id == id }
    fun anyTool(id: String): CoreTool? = tool(id) ?: legacyTool(id)
    /** Bridge command: run installed tool, else honest PENDING with zip. */
    fun command(t: CoreTool): String =
        "command -v ${t.bin} >/dev/null 2>&1 && ${t.bin} ${t.args} || " +
        "echo 'PENDING ${t.label} not installed — download ${t.zip}, unzip to ~/downloads, run its install, retry'"
    /** v4.0.11: Exec commands are bare — `scan`, not `core scan`.
     *  A leading `core ` is stripped once, so the old form still works
     *  as an optional alias. `core` alone stays (family list). */
    fun normalizeExec(raw: String): String {
        val c = raw.trim()
        return if (c.startsWith("core ") || c.startsWith("core\t"))
            c.substring(5).trim() else c
    }
    fun describe(): String =
        FAMILY.joinToString("|") +
        "\ncore prefix optional: core scan = scan" +
        "\nlegacy aliases still work: tool <" +
        LEGACY_TOOLS.joinToString("|") { it.id } + ">"
}
