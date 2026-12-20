package com.example.secmon.core

/** OSINT investigation (v3.7.1): case notes, signal timeline, identity
 *  confidence, export, investigate actions. Pure/testable, no Android deps.
 *  Range/RSSI only — direction is never claimed. Own signals only. */
object OsintLogic {
    fun caseKey(s: Signal): String = IdentityLogic.keyOf(s)

    /** Identity for display: persistent record if present (confidence only
     *  climbs, manual labels locked), else live inference from evidence. */
    fun identityFor(s: Signal, db: Map<String, IdentityRecord>): IdentityRecord =
        db[caseKey(s)] ?: IdentityLogic.merge(null, s, s.lastSeen)

    fun identityLines(s: Signal, db: Map<String, IdentityRecord>): List<String> {
        val id = identityFor(s, db)
        return listOf(
            "ID ${id.confidence}% ${id.tier} · ${id.device} · OS ${id.os}" +
                if (id.manualLocked) " · manual label locked" else "",
            id.plain(),
            "evidence: ${id.evidence.sorted().joinToString(", ").ifBlank { "none yet" }}",
            "sightings ${id.sightings}" +
                if (id.firstSeen > 0) " · first ${MapLogic.ageLabel(id.firstSeen, System.currentTimeMillis())}" else "",
            if (id.manualLocked) "next: locked — manual ID final" else "next evidence: ${id.nextEvidence}",
        )
    }

    /** Timeline events for one case (label or key match), newest first. */
    fun caseTimeline(events: List<TimelineEvent>, s: Signal, cap: Int = 8): List<TimelineEvent> {
        val key = caseKey(s)
        return events.filter { it.text.contains(s.label, ignoreCase = true) ||
                (key.isNotBlank() && it.text.contains(key, ignoreCase = true)) }
            .take(cap.coerceIn(0, 50))
    }

    fun timelineLines(events: List<TimelineEvent>, now: Long): List<String> =
        if (events.isEmpty()) listOf("timeline: no case events yet — Investigate/Note/Export log here")
        else events.map { "${MapLogic.ageLabel(it.ts, now)} · ${it.kind} · ${it.text}" }

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\n", " ").replace("\r", " ")

    fun caseText(s: Signal, db: Map<String, IdentityRecord>, note: String,
                 events: List<TimelineEvent>, now: Long): String = buildString {
        append("CORE OSINT CASE ").append(CoreVersion.LABEL).append("\n")
        MapLogic.detailLines(s, now).forEach { append(it).append("\n") }
        append("key ${caseKey(s)}\n")
        identityLines(s, db).forEach { append(it).append("\n") }
        append("case note: ${note.ifBlank { "(none)" }}\n")
        timelineLines(caseTimeline(events, s), now).forEach { append(it).append("\n") }
        append("range/RSSI only — direction unknown, no bearing claimed\n")
    }

    fun caseJson(s: Signal, db: Map<String, IdentityRecord>, note: String,
                 events: List<TimelineEvent>, now: Long): String {
        val id = identityFor(s, db)
        val q = "\""
        val tl = caseTimeline(events, s).joinToString(",") { e ->
            "{" + q + "ts" + q + ":" + e.ts + "," + q + "kind" + q + ":" + q +
                esc(e.kind) + q + "," + q + "text" + q + ":" + q + esc(e.text) + q + "}"
        }
        val ev = id.evidence.sorted().joinToString(",") { q + esc(it) + q }
        return buildString {
            append("{").append(q).append("tool").append(q).append(":").append(q)
            append("core-osint-case").append(q).append(",")
            append(q).append("version").append(q).append(":").append(q).append(CoreVersion.VERSION).append(q).append(",")
            append(q).append("exported").append(q).append(":").append(now).append(",")
            append(q).append("key").append(q).append(":").append(q).append(esc(caseKey(s))).append(q).append(",")
            append(q).append("source").append(q).append(":").append(q).append(s.source).append(q).append(",")
            append(q).append("label").append(q).append(":").append(q).append(esc(s.label)).append(q).append(",")
            append(q).append("detail").append(q).append(":").append(q).append(esc(s.detail)).append(q).append(",")
            append(q).append("rssi").append(q).append(":").append(s.rssi?.toString() ?: "null").append(",")
            append(q).append("est_range_m").append(q).append(":").append(s.estRangeM.toInt()).append(",")
            append(q).append("direction").append(q).append(":").append(q).append("unknown").append(q).append(",")
            append(q).append("approved").append(q).append(":").append(s.approved).append(",")
            append(q).append("identity").append(q).append(":{")
            append(q).append("label").append(q).append(":").append(q).append(esc(id.label)).append(q).append(",")
            append(q).append("device").append(q).append(":").append(q).append(esc(id.device)).append(q).append(",")
            append(q).append("os").append(q).append(":").append(q).append(esc(id.os)).append(q).append(",")
            append(q).append("confidence").append(q).append(":").append(id.confidence).append(",")
            append(q).append("tier").append(q).append(":").append(q).append(esc(id.tier)).append(q).append(",")
            append(q).append("manual_locked").append(q).append(":").append(id.manualLocked).append(",")
            append(q).append("sightings").append(q).append(":").append(id.sightings).append(",")
            append(q).append("evidence").append(q).append(":[").append(ev).append("]},")
            append(q).append("note").append(q).append(":").append(q).append(esc(note)).append(q).append(",")
            append(q).append("timeline").append(q).append(":[").append(tl).append("]}")
        }
    }

    fun caseFileName(s: Signal): String =
        "osint-case-" + caseKey(s).lowercase()
            .replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "signal" } + ".json"

    /** Investigate checklist: what to do next for this signal, in order. */
    fun investigateSteps(s: Signal, db: Map<String, IdentityRecord>): List<String> {
        val id = identityFor(s, db)
        val steps = mutableListOf("Rescan now (fresh RSSI/range + identity merge)")
        if (!id.manualLocked) steps += "Collect next evidence: ${id.nextEvidence}"
        steps += "Watch live RSSI while moving (range trend, no bearing)"
        if (!s.approved) steps += "Approve as mine if recognised (hides OSINT/Home only)"
        else steps += "Approved/mine — still shown in Pentest + Network/LAN"
        steps += "Add case note + Export case JSON"
        return steps
    }
}
