package com.example.secmon.core

/** v2.8.0 sandboxed BLE signal dashboard (pure logic, unit-testable).
 *  Sandbox contract: the dashboard READS advertisements already
 *  collected by the scanner and renders meters/labels. The one
 *  exception is the explicit-tap Platco probe: read-only GATT Device
 *  Info/HID/battery reads to confirm controller/Xbox identity. It
 *  never writes, bonds, clones, spoofs or replays another device. The only
 *  transmissions CORE ever makes are (a) its own clearly-labelled
 *  CORE-SAMSUNG beacon (own UUID, non-connectable, auto-off test) and
 *  (b) Android's own pairing UI, opened only on Cody's tap for his own
 *  controller. Labelling/approving is local prefs only. */
data class BleDashRow(
    val id: String, val address: String, val label: String, val kind: String,
    val rssi: Int?, val zone: String, val bonded: Boolean, val approved: Boolean,
    val suggested: String, val action: String, val platco: Boolean,
)

object BleDashboardLogic {
    val SANDBOX_RULES = listOf(
        "read-only adverts — no write/clone/spoof/replay; Platco probe = explicit-tap read-only GATT only",
        "broadcast = own CORE-SAMSUNG beacon only, non-connectable, auto-off",
        "pairing only via Android Settings UI on your tap (own gear)",
        "labels/approvals stay in local prefs, nothing sent out",
    )
    const val PLATCO_LABEL = "Xbox controller (Platco PR1)"
    const val BEACON_TEST_SECONDS = 30

    fun isPlatco(label: String, detail: String): Boolean =
        "platco" in label.lowercase() || "platco" in detail.lowercase()

    fun addressOf(s: Signal): String =
        s.id.removePrefix("ble:").ifBlank { ApprovedLogic.macOf(s) }

    fun bondedOf(s: Signal): Boolean = "bonded" in s.detail.lowercase()

    /** Suggested own-gear label. Platco PR1 HID at close range is
     *  Cody's controller candidate; Xbox confirmation needs the
     *  read-only GATT probe (manufacturer/model/PnP), advert alone
     *  is not proof. */
    fun suggestedLabel(s: Signal): String = when {
        isPlatco(s.label, s.detail) -> PLATCO_LABEL
        "hid" in s.detail.lowercase() -> "HID input — yours? label it"
        "TAG " in s.detail -> "tracker tag — yours? label it"
        else -> ""
    }

    fun actionFor(bonded: Boolean, approved: Boolean, platco: Boolean): String = when {
        bonded && approved -> "paired + mine ✓"
        bonded -> "paired — tap Label mine"
        platco -> "tap Pair (Settings) + Label Xbox"
        approved -> "mine ✓ — pair in Settings if wanted"
        else -> "identify, or Label mine if yours"
    }

    fun rows(signals: List<Signal>, labels: Map<String, String>): List<BleDashRow> =
        signals.filter { it.source == Source.BLE }
            .sortedByDescending { it.rssi ?: -999 }
            .map { s ->
                val addr = addressOf(s)
                val platco = isPlatco(s.label, s.detail)
                val bonded = bondedOf(s)
                BleDashRow(
                    id = s.id, address = addr,
                    label = labels[addr.lowercase()] ?: s.label,
                    kind = HubDigest.bleKind(s), rssi = s.rssi,
                    zone = HubDigest.meterZone(s.rssi), bonded = bonded,
                    approved = s.approved, suggested = suggestedLabel(s),
                    action = actionFor(bonded, s.approved, platco), platco = platco)
            }

    fun summary(rows: List<BleDashRow>, beaconOn: Boolean): String {
        val strongest = rows.firstOrNull { it.rssi != null }
        return "BLE sandbox: ${rows.size} signals · " +
            "${rows.count { it.approved }} mine · ${rows.count { it.bonded }} paired · " +
            "strongest ${strongest?.let { "${it.label} ${it.rssi} dBm ${it.zone}" } ?: "none"} · " +
            "beacon ${if (beaconOn) "ON (own CORE-SAMSUNG)" else "off"}"
    }

    /** Own-beacon broadcast test plan (powerful but own-only + timed). */
    fun beaconTestPlan(seconds: Int = BEACON_TEST_SECONDS): List<String> = listOf(
        "start own CORE-SAMSUNG beacon, HIGH tx power, non-connectable",
        "broadcast ${seconds}s max, then auto-off (no indefinite beacon)",
        "verify from TV/verde scan or hub tags — phone cannot reliably hear itself",
        "never spoof/clone another device's advert, name, UUID or address",
    )

    fun beaconTestLine(step: String, secondsLeft: Int): String =
        "beacon test: $step · ${secondsLeft}s left · own CORE-SAMSUNG only"

    fun encodeLabels(labels: Map<String, String>): String =
        labels.entries.joinToString(";") { "${it.key.lowercase()}=${it.value.replace(";", ",")}" }

    fun decodeLabels(raw: String): Map<String, String> =
        raw.split(";").mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else part.substring(0, i).lowercase() to part.substring(i + 1)
        }.toMap()
}
