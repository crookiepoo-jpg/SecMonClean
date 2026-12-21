package com.example.secmon

import com.example.secmon.core.*
import org.junit.Assert.*
import org.junit.Test

class CoreLogicTest {
    private fun ble(id: String, label: String, kind: String, rssi: Int, approved: Boolean = false) =
        Signal(id, Source.BLE, label, "${id.removePrefix("ble:")} · $kind · 2 services · tx -59",
            rssi, approved = approved)

    @Test fun distanceSane() {
        assertEquals(1.0, HubDigest.distanceM(-59), 0.01)
        assertTrue(HubDigest.distanceM(-71) in 3.0..5.0)
        assertTrue(HubDigest.distanceM(-130) <= 80.0)
        assertEquals(0.0, HubDigest.distanceM(null), 0.01)
        // Advert tx power is not RSSI@1m: Platco -78 must not cap at 80m
        assertTrue(HubDigest.distanceM(-78, 5) in 7.0..11.0)
        assertTrue(HubDigest.distanceM(-72, 12) in 3.0..6.0)
    }
    @Test fun bleGroupingHidesRotatingTags() {
        val sigs = (1..30).map { ble("ble:AA:BB:CC:DD:EE:%02X".format(it),
            "AA:BB:CC:DD:EE:%02X".format(it), "Apple device/beacon", -90 - it % 5) } +
            ble("ble:11:22:33:44:55:66", "Platco PR1", "HID keyboard/mouse", -71) +
            ble("ble:77:88:99:AA:BB:CC", "Galaxy Watch", "BLE peripheral", -62, approved = true) +
            ble("ble:99:AA:BB:CC:DD:EE", "Unknown HID", "HID keyboard/mouse", -65)
        val rows = HubDigest.bleRows(sigs, top = 5)
        assertTrue(rows.any { it.label.contains("30x") && it.count == 30 })
        // Platco PR1 is Cody's Xbox controller: approved/mine, never CRITICAL
        assertTrue(rows.any { it.label == "Platco PR1" && it.severity == "OK" &&
            it.approved && it.detail.contains("mine") })
        // Unknown HID is still CRITICAL (capability kept)
        assertTrue(rows.any { it.label == "Unknown HID" && it.severity == "CRITICAL" })
        assertTrue(rows.any { it.label == "Galaxy Watch" && it.approved })
        assertFalse(rows.any { it.label.contains("AA:BB") })
        // v3.9.2: stronger unnamed devices are individual rows, not grouped away
        val strong = HubDigest.bleRows((1..3).map { ble("ble:AA:BB:CC:DD:EE:%02X".format(it), "AA:BB:CC:DD:EE:%02X".format(it), "Apple device/beacon", -70) }, top = 12)
        assertEquals(3, strong.count { it.label == "Apple beacon" && it.count == 1 })
    }
    @Test fun digestAllSectionsWayIn() {
        val sigs = listOf(
            Signal("wifi:aa", Source.WIFI, "Henson", "aa · ch6 · 2437 MHz · [WPA2-PSK]", -50),
            Signal("cell:0:x", Source.CELL, "Serving cell", "CellIdentityLte:{ mMcc=310 mMnc=260 }", -94),
            Signal("lan:192.168.4.161", Source.LAN, "192.168.4.161", "host reachable"),
            Signal("tv:192.168.4.23", Source.TV, "192.168.4.23", "BeyondTV5 vantage · open 8008,5555 · ADB OPEN exposure"),
        )
        val rows = HubDigest.rows(sigs, verdeUp = true, verdeAdbOpen = false,
            tvAdbOpen = true, bridgeOn = true, wanIp = "203.0.113.9", nfcState = "NFC on")
        assertEquals(HubDigest.SECTIONS.toSet(), rows.map { it.section }.toSet())
        assertTrue(rows.all { it.wayIn.isNotBlank() && it.detected.isNotBlank() })
        assertEquals("CRITICAL", HubDigest.verdict(rows))
        assertTrue(rows.any { it.section == "Cell" && it.label.contains("T-Mobile") })
        assertTrue(HubDigest.summaryLine(sigs, rows).contains("CRITICAL"))
    }
    @Test fun uncheckedWanIsNotWarning() {
        val rows = HubDigest.rows(emptyList(), verdeUp = true, verdeAdbOpen = false,
            tvAdbOpen = false, bridgeOn = true, wanIp = "", nfcState = "NFC on")
        assertEquals("OK", rows.first { it.section == "WAN" }.severity)
        assertEquals("OK", HubDigest.verdict(rows))
    }
    @Test fun verdeLogic() {
        assertEquals(1, VerdeLogic.ENDPOINTS.size)
        assertEquals("http://127.0.0.1:18788", VerdeLogic.ENDPOINTS[0])
        assertEquals("SSH TUNNEL via Tailscale :8022",
            VerdeLogic.routeLabel(VerdeLogic.ENDPOINTS[0]))
        assertTrue(VerdeLogic.tokenLooksValid("a".repeat(32)))
        assertFalse(VerdeLogic.tokenLooksValid("short"))
        assertFalse(VerdeLogic.tokenLooksValid("<redacted>"))
        // v4.0.9 guard lane removed: node check = /health + /status
        assertEquals(listOf("/health", "/status"), VerdeLogic.NODE_CHECK_PATHS)
        assertTrue(VerdeLogic.nodeCheckLine(200, "2.1.0", 200)
            .startsWith("CHECK NODE OK"))
        assertTrue(VerdeLogic.nodeCheckLine(0, "", 0)
            .startsWith("CHECK NODE FAILED"))
    }
    @Test fun navIsUnified() {
        assertEquals(listOf("home", "scan", "verde", "devices", "exec"), LayoutLogic.NAV_TABS)
        assertEquals(listOf("scan","contain","connect","push","cam","issues"), LayoutLogic.HOME_TOOLS)
        assertFalse("console" in LayoutLogic.HOME_TOOLS)
    }
    @Test fun scopeGuardOwnLanOnly() {
        assertTrue(ScopeGuard.isAuthorized("192.168.4.26"))
        assertTrue(ScopeGuard.isAuthorized("100.86.112.88"))
        assertTrue(ScopeGuard.isAuthorized("10.0.0.5"))
        assertTrue(ScopeGuard.isAuthorized("172.16.1.1"))
        assertFalse(ScopeGuard.isAuthorized("8.8.8.8"))
        assertFalse(ScopeGuard.isAuthorized("172.32.1.1"))
        assertFalse(ScopeGuard.isAuthorized("example.com"))
        assertTrue(ScopeGuard.verdict("8.8.8.8").startsWith("REFUSED"))
    }
    @Test fun executivePostureAndReport() {
        val good = ExecutiveLogic.posture(true, false, false, true, true, 0, 0, 0)
        assertEquals(100, good.score); assertEquals("A", good.grade)
        val bad = ExecutiveLogic.posture(false, true, true, false, false, 1, 1, 3)
        assertTrue(bad.score < 50)
        assertTrue(good.reasons.none { it.contains("shielded") })
        assertTrue(bad.reasons.any { it.contains("flagged only, left running, never auto-disabled") })
        assertEquals(8, ExecutiveLogic.PIPELINES.size)
        val nodes = ExecutiveLogic.nodes("LIVE", Ports.CAM_BASE,
            false, false, true, "203.0.113.9")
        assertEquals(5, nodes.size)
        assertTrue(nodes[1].endpoint.contains("127.0.0.1:18788"))
        assertTrue(nodes[1].detail.contains("Tailscale SSH :8022"))
        assertTrue(nodes[0].detail.contains("receiver:8787"))
        val rep = ExecutiveLogic.report("2026-12-15 17:09", good, "OK digest",
            "last run: 9 hosts", nodes, "192.168.4.0/24")
        assertTrue(rep.contains("Posture 100/100 (A)"))
        assertTrue(rep.contains("Authorized scope only"))
    }
    @Test fun osintCrashGuards() {
        assertNull(MapLogic.safeLoc(Double.NaN, 0.0))
        assertNull(MapLogic.safeLoc(91.0, 0.0))
        assertEquals(160, MapLogic.safeRange(9999))
        assertEquals(160, MapLogic.safeRange(0))
        assertEquals(160, MapLogic.safeRange(-50))
        assertEquals(160, MapLogic.safeRange(160))
        assertEquals(80, MapLogic.safeRange(100))
        assertEquals("hybrid", MapLogic.safeBase("bogus"))
        assertTrue(MapLogic.tileXY(Double.NaN, Double.POSITIVE_INFINITY, 99).first in 0..(1 shl 19))
        assertEquals(0.06, MapLogic.radiusFrac(Double.NaN, 0), 0.2)
        assertFalse(MapLogic.beyondRange(Double.NaN, 160))
        assertTrue(Geo.mgrsApprox(Double.NaN, Double.NaN).isNotBlank())
        assertEquals("N", Geo.bearingLabel(Double.NaN))
    }
    @Test fun osintRingsHonestNoFakeBearings() {
        val sigs = listOf(
            Signal("wifi:a", Source.WIFI, "(hidden)", "", -51),          // ~15m near
            Signal("ble:1", Source.BLE, "Platco PR1", "", -71),          // ~35m mid
            Signal("ble:2", Source.BLE, "tag", "", -73),                 // ~35m mid
            Signal("ble:3", Source.BLE, "far tag", "", -95),             // 140m
            Signal("cell:1", Source.CELL, "T-Mobile", "", -94),          // 140m
            Signal("lan:.27", Source.LAN, "192.168.4.27", ""),           // host, not a place
            Signal("lan:.30", Source.LAN, "192.168.4.30", ""),
            Signal("mdns:x", Source.MDNS, "xbox", ""),
            Signal("verde", Source.VERDE, "verde", ""),
        )
        // LAN/hosts never ringed/plotted geographically.
        assertEquals(4, MapLogic.nonRfCount(sigs))
        assertTrue(MapLogic.rfSignals(sigs).none { it.source == Source.LAN })
        val clusters = MapLogic.ringClusters(sigs, 320)
        assertTrue(clusters.none { it.source == Source.LAN || it.source == Source.MDNS })
        // BLE mid band clusters into ONE ring of 2, not two fake dots.
        val bleMid = clusters.single { it.source == Source.BLE && it.band == 1 }
        assertEquals(2, bleMid.count)
        // Every RF signal accounted for exactly once.
        assertEquals(5, clusters.sumOf { it.count })
        // Bands + beyond-range edge ring.
        assertEquals(0, MapLogic.bandOf(15.0, 320))
        assertEquals(3, MapLogic.bandOf(900.0, 320))
        assertTrue(MapLogic.ringClusters(sigs, 80).any { it.beyond && it.radiusFrac > 0.9 })
        // Ring radii ordered near<mid<far, all on-map.
        val radii = clusters.sortedBy { it.band }.map { it.radiusFrac }
        assertTrue(radii.all { it in 0.08..1.0 })
        assertTrue(clusters.first { it.band == 0 }.radiusFrac <
                   clusters.first { it.band == 2 }.radiusFrac)
    }

    @Test fun osintMapRealFunctionality() {
        val sigs = listOf(
            Signal("wifi:a", Source.WIFI, "Henson", "bssid", -51),
            Signal("ble:1", Source.BLE, "Platco PR1", "hid 1812", -71),
            Signal("ble:2", Source.BLE, "tag", "", -73),
            Signal("cell:1", Source.CELL, "T-Mobile", "", -94),
            Signal("lan:.27", Source.LAN, "192.168.4.27", "host"),
        )
        // Layer toggles filter rings; LAN listed, never plotted.
        assertEquals(1, MapLogic.visibleRf(sigs, wifi = true, ble = false, cell = false).size)
        assertEquals(3, MapLogic.visibleRf(sigs, wifi = false, ble = true, cell = true).size)
        assertEquals(0, MapLogic.visibleRf(sigs, wifi = false, ble = false, cell = false).size)
        assertEquals(listOf("192.168.4.27"), MapLogic.lanSignals(sigs).map { it.label })
        // Tap hit-test: on the BLE mid ring selects it, centre/void clears.
        val clusters = MapLogic.ringClusters(sigs, 320)
        val bleMid = clusters.single { it.source == Source.BLE && it.band == 1 }
        assertEquals(bleMid, MapLogic.hitCluster(clusters, bleMid.radiusFrac))
        assertNull(MapLogic.hitCluster(clusters, 0.01))
        assertNull(MapLogic.hitCluster(clusters, Double.NaN))
        // Cluster rows = exactly the ring members, nearest first.
        assertEquals(2, MapLogic.clusterSignals(sigs, bleMid, 320).size)
        // Zoom steps clamp at both ends.
        assertEquals(80, MapLogic.stepRange(160, -1))
        assertEquals(320, MapLogic.stepRange(160, 1))
        assertEquals(30, MapLogic.stepRange(30, -1))
        assertEquals(320, MapLogic.stepRange(320, 1))
        // Pan/scale clamps keep the map recoverable.
        assertEquals(3.0f, MapLogic.clampScale(99f), 0.001f)
        assertEquals(1.0f, MapLogic.clampScale(Float.NaN), 0.001f)
        assertEquals(450f, MapLogic.clampPan(9999f, 1000f), 0.001f)
        assertEquals(0f, MapLogic.clampPan(Float.NaN, 1000f), 0.001f)
        // Tile alignment: frac in 0..1, tile px shares ring scale.
        val (fx, fy) = MapLogic.tileFrac(43.0, -93.0, 17)
        assertTrue(fx in 0.0..1.0 && fy in 0.0..1.0)
        val tilePx = MapLogic.tilePxFor(160, 540f, 43.0, 17)
        assertTrue(tilePx in 400f..1200f)
        assertTrue(MapLogic.tilePxFor(30, 540f, 43.0, 19) > 64f)
        // Detail is honest: range/RSSI, direction unknown.
        val lines = MapLogic.detailLines(sigs[1], sigs[1].lastSeen + 90_000)
        assertTrue(lines.any { it.contains("direction unknown") })
        assertTrue(lines.any { it.contains("1m ago") })
    }

    @Test fun osintCaseInvestigation() {
        val s = Signal("ble:1", Source.BLE, "Platco PR1", "hid 1812 microsoft", -71)
        var db = IdentityLogic.updateAll(emptyMap(), listOf(s), 10_000)
        val idLines = OsintLogic.identityLines(s, db)
        assertTrue(idLines.first().contains("ID "))
        assertTrue(idLines.any { it.contains("evidence:") })
        assertTrue(idLines.any { it.contains("next evidence:") })
        // Manual label lock: 100%, survives later inference, evidence grows.
        db = IdentityLogic.lockManual(db, s, "Xbox controller", 20_000)
        val locked = db[OsintLogic.caseKey(s)]!!
        assertTrue(locked.manualLocked); assertEquals(100, locked.confidence)
        assertEquals("Xbox controller", locked.label)
        db = IdentityLogic.updateAll(db, listOf(
            Signal("ble:1", Source.BLE, "renamed?", "apple 004c", -60)), 30_000)
        val after = db[OsintLogic.caseKey(s)]!!
        assertEquals("Xbox controller", after.label)
        assertEquals(100, after.confidence)
        assertTrue(after.sightings > locked.sightings)
        // Case export JSON/text: identity, note, timeline, no bearing claim.
        val events = listOf(
            TimelineEvent(25_000, "osint", "note Platco PR1: by the couch"),
            TimelineEvent(26_000, "scan", "unrelated"))
        val json = OsintLogic.caseJson(s, db, "by the couch", events, 40_000)
        assertTrue(json.contains("\"version\":\"" + CoreVersion.VERSION + "\""))
        assertTrue(json.contains("\"manual_locked\":true"))
        assertTrue(json.contains("\"direction\":\"unknown\""))
        assertTrue(json.contains("by the couch"))
        assertFalse(json.contains("unrelated"))
        val text = OsintLogic.caseText(s, db, "by the couch", events, 40_000)
        assertTrue(text.contains("CORE OSINT CASE"))
        assertTrue(text.contains("no bearing claimed"))
        assertTrue(OsintLogic.caseFileName(s).startsWith("osint-case-"))
        assertTrue(OsintLogic.caseFileName(s).endsWith(".json"))
        assertTrue(OsintLogic.investigateSteps(s, db).any { it.contains("Rescan") })
        assertEquals(1, OsintLogic.caseTimeline(events, s).size)
    }

    @Test fun identityConstantRefinementManualLocked() {
        // Xbox manual seeds locked, inference can never overwrite.
        var db = IdentityLogic.updateAll(emptyMap(), listOf(
            Signal("lan:24", Source.LAN, "192.168.4.24", "roku ssdp printer")), 1000)
        val xb = db["192.168.4.24"]!!
        assertTrue(xb.manualLocked); assertEquals(100, xb.confidence)
        assertTrue(xb.device.contains("Xbox")); assertEquals("Xbox OS", xb.os)
        assertTrue(db["192.168.4.30"]!!.manualLocked)
        // Unknown climbs as evidence accumulates, never drops.
        // (.161 is a manual-locked seed since v4.0.16 — use unknown .199.)
        val s1 = Signal("lan:199", Source.LAN, "192.168.4.199", "host")
        db = IdentityLogic.updateAll(db, listOf(s1), 2000)
        val c1 = db["192.168.4.199"]!!.confidence
        val s2 = Signal("ssdp:199", Source.SSDP, "192.168.4.199", "Roku SSDP dhcp hostname roku")
        db = IdentityLogic.updateAll(db, listOf(s2), 3000)
        val r = db["192.168.4.199"]!!
        assertTrue(r.confidence > c1); assertTrue(r.device.contains("Roku"))
        assertEquals("Roku OS", r.os); assertTrue(r.evidence.size >= 3)
        assertTrue(r.nextEvidence.isNotBlank())
        db = IdentityLogic.updateAll(db, listOf(s1), 4000)
        assertTrue(db["192.168.4.199"]!!.confidence >= r.confidence)
        // BLE HID + OUI inference.
        val ble = IdentityLogic.merge(null,
            Signal("ble:1", Source.BLE, "Platco PR1", "hid 1812 microsoft"), 5000)
        assertTrue(ble.device.contains("HID")); assertTrue(ble.confidence >= 80)
        // Persistence round-trip preserves lock + evidence.
        val back = IdentityLogic.decode(IdentityLogic.encode(db))
        assertEquals(db.size, back.size)
        assertTrue(back["192.168.4.24"]!!.manualLocked)
        assertEquals(r.evidence, back["192.168.4.199"]!!.evidence)
    }

    @Test fun selfAdbProxyLogic() {
        assertTrue(SelfAdbLogic.proxyDirty("10.0.0.1:8080", null))
        assertTrue(SelfAdbLogic.proxyDirty(":0", "http://x/pac"))
        assertTrue(!SelfAdbLogic.proxyDirty(":0", null))
        assertTrue(!SelfAdbLogic.proxyDirty(null, "null"))
        assertTrue(!SelfAdbLogic.proxyDirty("", ""))
        // Tailscale recognition: active VPN + loopback/tailnet = benign
        assertTrue(!SelfAdbLogic.proxyDirty("127.0.0.1:1055", null, tailscaleActive = true))
        assertTrue(!SelfAdbLogic.proxyDirty("100.68.211.98:1055", null, tailscaleActive = true))
        assertTrue(SelfAdbLogic.proxyVerdict("127.0.0.1:1055", null, true) ==
            SelfAdbLogic.ProxyVerdict.TAILSCALE_BENIGN)
        // anti-mask: external endpoint stays dirty even with Tailscale on
        assertTrue(SelfAdbLogic.proxyDirty("203.0.113.9:8080", null, tailscaleActive = true))
        assertTrue(SelfAdbLogic.proxyDirty(":0", "http://203.0.113.9/pac", tailscaleActive = true))
        // local proxy without Tailscale = unknown
        assertTrue(SelfAdbLogic.proxyDirty("127.0.0.1:1055", null, tailscaleActive = false))
        assertTrue(SelfAdbLogic.proxyLine(SelfAdbLogic.ProxyVerdict.TAILSCALE_BENIGN)
            .contains("Tailscale"))
        assertTrue(SelfAdbLogic.proxyLine(true).contains("SET"))
        assertTrue(SelfAdbLogic.proxyLine(false).contains("clean"))
        assertTrue(SelfAdbLogic.remedyCommand().contains("self-adb-proxy-fix.sh"))
        assertTrue(SelfAdbLogic.queuedLine("j1", true).contains("direct"))
    }

    @Test fun bleLiveMeter() {
        assertTrue(HubDigest.meterFraction(null) == 0f)
        assertTrue(HubDigest.meterFraction(-100) == 0f)
        assertTrue(HubDigest.meterFraction(-30) == 1f)
        assertTrue(HubDigest.meterFraction(-65) in 0.49f..0.51f)
        assertTrue(HubDigest.meterBars(-40) == 8)
        assertTrue(HubDigest.meterBars(null) == 0)
        assertTrue(HubDigest.meterZone(-45) == "CLOSE")
        assertTrue(HubDigest.meterZone(-60) == "ROOM")
        assertTrue(HubDigest.meterZone(-75) == "FAR")
        assertTrue(HubDigest.meterZone(-90) == "FAINT")
        assertTrue(HubDigest.meterLabel(-59).contains("-59 dBm"))
        assertTrue(HubDigest.meterLabel(null) == "no advert yet")
    }

    @Test fun overhaulDedupeEfficiency() {
        val weak = Signal("ble:1", Source.BLE, "Tag", "d", rssi = -90, lastSeen = 1)
        val strong = weak.copy(rssi = -50, lastSeen = 2)
        val otherSrc = Signal("ble:1", Source.WIFI, "AP", "d", rssi = -60)
        val dd = OverhaulLogic.dedupe(listOf(weak, strong, otherSrc))
        assertEquals(2, dd.size) // cross-source kept, same-source deduped
        assertEquals(-50, dd.first { it.source == Source.BLE }.rssi)
        assertTrue(!OverhaulLogic.materiallyChanged(dd, dd.map { it.copy(lastSeen = 99) }))
        assertTrue(!OverhaulLogic.materiallyChanged(dd,
            dd.map { if (it.source == Source.BLE) it.copy(rssi = -51) else it }))
        assertTrue(OverhaulLogic.materiallyChanged(dd,
            dd.map { if (it.source == Source.BLE) it.copy(rssi = -40) else it }))
        assertTrue(OverhaulLogic.MESH_TARGETS.all {
            it.first.startsWith("192.168.4.") || it.first.startsWith("100.") ||
                it.first == "127.0.0.1" })
        assertTrue(OverhaulLogic.wanCacheFresh(1000, 2000))
        assertTrue(!OverhaulLogic.wanCacheFresh(1000, 1000 + 300_001))
        assertTrue(ConsolidatedLogic.legacyTool("symbiotic") != null)
        assertTrue(ConsolidatedLogic.anyTool("mesh-fix-verde") == null)
        assertEquals(9, ConsolidatedLogic.TOOLS.size)
        assertEquals(33, ConsolidatedLogic.LEGACY_TOOLS.size)
    }

    @Test fun execBareCommands411() {
        // v4.0.11: core prefix unnecessary, optional alias only.
        assertEquals("scan", ConsolidatedLogic.normalizeExec("scan"))
        assertEquals("scan", ConsolidatedLogic.normalizeExec("core scan"))
        assertEquals("bt probe", ConsolidatedLogic.normalizeExec(" core bt probe "))
        assertEquals("core", ConsolidatedLogic.normalizeExec("core"))
        assertEquals("", ConsolidatedLogic.normalizeExec("  "))
        assertEquals("shell run core repair",
            ConsolidatedLogic.normalizeExec("shell run core repair"))
        assertTrue(ConsolidatedLogic.TOOLS.none { it.label.startsWith("core ") })
        assertTrue(ConsolidatedLogic.describe()
            .contains("core prefix optional: core scan = scan"))
    }

    @Test fun intuitiveNextActionMeshIdentity() {
        assertEquals("flag-tv-adb", IntuitiveLogic.nextAction(true, true, true,
            false, true, false, 10, 0).id)
        assertEquals("fix-proxy", IntuitiveLogic.nextAction(true, true, true,
            false, false, true, 10, 0).id)
        assertEquals("start-scan", IntuitiveLogic.nextAction(false, true, true,
            false, false, false, 0, 0).id)
        assertEquals("all-good", IntuitiveLogic.nextAction(true, true, true,
            false, false, false, 10, 0).id)
        val strong = IntuitiveLogic.meshHealth(true, true, true, true, true, false, false)
        assertEquals(100, strong.score); assertEquals("Mesh strong", strong.label)
        val exposed = IntuitiveLogic.meshHealth(true, true, true, true, true, false, true)
        assertTrue(exposed.score <= 40); assertTrue(exposed.label.contains("Exposed"))
        assertEquals("Not checked", IntuitiveLogic.meshHealth(null, null, null, null, null, null, null).label)
        assertEquals("Locked", IntuitiveLogic.identityTier(100, true))
        assertEquals("Likely", IntuitiveLogic.identityTier(75, false))
        val db = IdentityLogic.updateAll(mapOf("192.168.4.23" to
            IdentityRecord("192.168.4.23", "unknown", "?", "?", 30)), emptyList(), 1000)
        assertTrue(db["192.168.4.23"]!!.manualLocked)
        assertTrue(db["192.168.4.26"]!!.device.contains("Verde"))
        assertEquals("Locked", db["192.168.4.28"]!!.tier)
        assertTrue(db["192.168.4.1"]!!.plain().contains("Known yours"))
        assertEquals(9, ConsolidatedLogic.TOOLS.size)
        assertEquals(33, ConsolidatedLogic.LEGACY_TOOLS.size)
        assertTrue(ConsolidatedLogic.legacyTool("hub-tags") != null)
        assertTrue(ConsolidatedLogic.legacyTool("caps-doctor") != null)
        assertTrue(ConsolidatedLogic.legacyTool("caps-docker") != null)
        assertTrue(ConsolidatedLogic.legacyTool("caps-verde") != null)
        assertTrue(ConsolidatedLogic.legacyTool("caps-docker-alt") != null)
    }

    @Test fun bleSandboxDashboardBeaconTest() {
        val platco = Signal("ble:B8:C0:65:94:F1:35", Source.BLE, "Platco PR1",
            "B8:C0:65:94:F1:35 · HID keyboard/mouse · 4 services · tx 127", rssi = -56)
        val tag = Signal("ble:CA:9A:4B:75:9D:EB", Source.BLE, "CA:9A:4B:75:9D:EB",
            "CA:9A:4B:75:9D:EB · TAG FindMy/AirTag-like tag · 0 services · tx 127", rssi = -80)
        val rows = BleDashboardLogic.rows(listOf(tag, platco), emptyMap())
        assertEquals(2, rows.size)
        assertTrue(rows[0].platco); assertEquals(-56, rows[0].rssi)
        assertEquals("ROOM", rows[0].zone)
        assertEquals(BleDashboardLogic.PLATCO_LABEL, rows[0].suggested)
        assertTrue(rows[0].action.contains("Pair"))
        val labelled = BleDashboardLogic.rows(listOf(platco.copy(approved = true)),
            mapOf("b8:c0:65:94:f1:35" to BleDashboardLogic.PLATCO_LABEL))
        assertEquals(BleDashboardLogic.PLATCO_LABEL, labelled[0].label)
        assertTrue(BleDashboardLogic.summary(rows, false).contains("Platco"))
        assertTrue(BleDashboardLogic.SANDBOX_RULES.any { "no write/clone/spoof/replay" in it && "Platco probe = explicit-tap read-only GATT only" in it })
        assertTrue(BleDashboardLogic.beaconTestPlan().any { "auto-off" in it })
        assertTrue(BleDashboardLogic.beaconTestPlan().any { "never spoof/clone" in it })
        assertEquals(30, BleDashboardLogic.BEACON_TEST_SECONDS)
        val rt = BleDashboardLogic.decodeLabels(BleDashboardLogic.encodeLabels(
            mapOf("AA:BB" to "Xbox controller (Platco PR1)")))
        assertEquals("Xbox controller (Platco PR1)", rt["aa:bb"])
    }

    @Test fun bluetoothPackageClassicAndAdvertDebug() {
        // Classic headphones: class decode + audio flag (invisible to BLE scan)
        val hp = ClassicDevice("WH-1000XM", "AA:BB:CC:DD:EE:01", -48, 0x418, bonded = true, type = 1)
        assertTrue(hp.isAudio); assertTrue(hp.classLabel.contains("HEADPHONES"))
        assertEquals("classic", BtPkgLogic.typeLabel(1))
        assertTrue(BtPkgLogic.summary(listOf(hp), 4, false).contains("1 audio"))
        assertTrue(BtPkgLogic.classicJson(listOf(hp)).contains("\"audio\":true"))
        assertTrue(BtPkgLogic.hubLines(listOf(hp))[0].startsWith("CORE-BT"))
        // Name verdicts explain missing broadcast names
        assertTrue(BtPkgLogic.nameVerdict(null, null, "WH-1000XM", "AA:BB")
            .contains("classic discovery"))
        assertTrue(BtPkgLogic.nameVerdict(null, null, null, "AA:BB")
            .contains("no broadcast name"))
        assertTrue(BtPkgLogic.nameVerdict("Platco PR1", null, null, "AA:BB")
            .contains("advert"))
        // nRF-style AD decode: flags + complete name + tx + Apple mfr + HID svc
        val adv = byteArrayOf(0x02, 0x01, 0x06,
            0x07, 0x09) + "CORE-X".toByteArray() + byteArrayOf(
            0x02, 0x0A, 0xF8.toByte(),
            0x05, 0xFF.toByte(), 0x4C, 0x00, 0x10, 0x05,
            0x03, 0x03, 0x12, 0x18)
        val lines = BtPkgLogic.parseAdvert(adv)
        assertTrue(lines.any { it.contains("LE general") })
        assertTrue(lines.any { it == "complete name: CORE-X" })
        assertTrue(lines.any { it.contains("tx power -8") })
        assertTrue(lines.any { it.contains("manufacturer Apple") })
        assertTrue(lines.any { it.contains("1812 HID") })
        assertEquals("Nordic Semiconductor", BtPkgLogic.companyName(0x0059))
        val dbg = BtPkgLogic.debugLine(BleDevice("x", "AA:BB", -56,
            rawAdv = BtPkgLogic.hexOf(adv), nameSource = "advert/scan-response"))
        assertTrue(dbg.contains("complete name: CORE-X"))
        // v4.0.6 advert debugger: structured plain-English decode
        val fields = AdvertDebugLogic.decodeHex(BtPkgLogic.hexOf(adv))
        assertTrue(fields.any { it.label == "Name" && it.value == "CORE-X" &&
            it.plain.contains("never proves identity") })
        assertTrue(fields.any { it.label.contains("Apple") })
        assertTrue(fields.any { it.value.contains("1812 HID") })
        assertTrue(AdvertDebugLogic.decodeHex("").first().label
            .contains("No advert"))
        assertTrue(AdvertDebugLogic.decodeHex("05ff4c").any {
            it.label.contains("Truncated") })
        assertTrue(AdvertDebugLogic.addressKind("C4:74:F8:6D:1F:1A")
            .contains("random static"))
        assertTrue(AdvertDebugLogic.zone(-60).contains("same room"))
        val verdict = AdvertDebugLogic.verdict(BleDevice("CORE-X",
            "C4:74:F8:6D:1F:1A", -60, rawAdv = BtPkgLogic.hexOf(adv),
            connectable = true, nameSource = "advert/scan-response"))
        assertTrue(verdict.any { it.contains("Connectable: yes") })
        assertTrue(AdvertDebugLogic.header(emptyList(), true).contains("tap OPEN"))
        // v4.0.6 real BT debug/develop: GATT decode + advert builder
        assertEquals("READ|NOTIFY", GattDevLogic.propsText(0x12))
        assertTrue(GattDevLogic.readable(0x02) && !GattDevLogic.readable(0x10))
        assertEquals("85% battery", GattDevLogic.decodeValue("2a19", byteArrayOf(85)))
        assertTrue(GattDevLogic.decodeValue("2a25", "SECRET123".toByteArray())
            .contains("masked"))
        assertTrue(!GattDevLogic.decodeValue("2a25", "SECRET123".toByteArray())
            .contains("SECRET"))
        assertTrue(GattDevLogic.decodeValue("2a29", "Acme".toByteArray())
            .contains("Acme"))
        assertTrue(GattDevLogic.charLine("2a4d", 0x10, null)
            .contains("never written/subscribed"))
        assertEquals("CORE-TEST", AdvertBuilderLogic.cleanLabel("test"))
        assertEquals("CORE-TEST", AdvertBuilderLogic.cleanLabel(""))
        assertTrue(AdvertBuilderLogic.cleanLabel("xbox controller!")
            .startsWith("CORE-"))
        assertTrue(AdvertBuilderLogic.fits("battery", "CORE-TEST"))
        assertTrue(AdvertBuilderLogic.fits("mfrtest", "CORE-TEST"))
        val built = AdvertBuilderLogic.adBytes("battery", "CORE-TEST")
        assertTrue(AdvertDebugLogic.decode(built).any {
            it.value.contains("180f") || it.label.contains("180f") })
        assertTrue(AdvertBuilderLogic.preview("core", "CORE-TEST")
            .any { it.contains("AD bytes") })
        assertTrue(GattDevLogic.DRILLS.size >= 5)
    }

    @Test fun packetLabBtsnoopSmp() {
        fun rec(pkt: ByteArray): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            fun u32(v: Int) { for (i in 3 downTo 0) out.write((v shr (i * 8)) and 0xFF) }
            u32(pkt.size); u32(pkt.size); u32(1); u32(0)
            val ts = 62167219200000000L
            for (i in 7 downTo 0) out.write(((ts shr (i * 8)) and 0xFF).toInt())
            out.write(pkt); return out.toByteArray()
        }
        fun acl(cid: Int, payload: ByteArray): ByteArray {
            val l2 = byteArrayOf((payload.size and 0xFF).toByte(),
                ((payload.size shr 8) and 0xFF).toByte(),
                (cid and 0xFF).toByte(), ((cid shr 8) and 0xFF).toByte()) + payload
            return byteArrayOf(0x02, 0x40, 0x00,
                (l2.size and 0xFF).toByte(), ((l2.size shr 8) and 0xFF).toByte()) + l2
        }
        val hdr = "btsnoop".toByteArray() + byteArrayOf(0, 0, 0, 0, 1, 0, 0, 3, -18)
        val data = hdr + rec(acl(0x0006, byteArrayOf(0x01, 3, 0, 0x2D, 16, 7, 7))) +
            rec(acl(0x0006, byteArrayOf(0x0C) + ByteArray(64))) +
            rec(acl(0x0006, byteArrayOf(0x05, 0x04)))
        assertTrue(PacketLabLogic.isBtsnoop(data))
        val events = PacketLabLogic.parseBtsnoop(data)
        assertEquals(3, events.size)
        assertEquals("Pairing Request", events[0].type)
        assertEquals("Public Key", events[1].type)
        assertEquals(3, PacketLabLogic.filter(events, "btsmp", "").size)
        assertTrue(PacketLabLogic.cveVerdict(events).startsWith("VALIDATION LIKELY PASS"))
        assertTrue(PacketLabLogic.exportJson(events).contains("core-packetlab"))
        assertTrue(PacketLabLogic.mergeLoop(events, events, paused = true) == events)
        // v4.0.2 audit: imported capture survives live ticks past 500
        val imported = (1..1500).map { PacketEvent(it, it.toLong(), "RX",
            "btsmp", "Public Key", "pkt$it", "", "") }
        val live = listOf(PacketLabLogic.liveEvent(100000, "tag", "AA", "", -60))
        val merged = PacketLabLogic.mergeLoop(imported, live, paused = false)
        assertEquals(1500, merged.count { it.proto == "btsmp" })
        assertEquals(1, merged.count { it.proto == "live" })
    }
    @Test fun ftpProbeScanAndCycle() {
        assertEquals("EXPOSED", FtpLogic.verdictFor("allowed", true))
        assertEquals("WEAK", FtpLogic.verdictFor("denied", false))
        assertEquals("OK", FtpLogic.verdictFor("denied", true))
        assertEquals("allowed", FtpLogic.anonVerdict(331, 230))
        assertEquals("denied", FtpLogic.anonVerdict(530, 0))
        val feat = listOf("211-Features:", " AUTH TLS", " UTF8", " EPSV", "211 End")
        assertTrue(FtpLogic.replyComplete(feat))
        assertEquals(211, FtpLogic.replyCode(feat))
        assertTrue(FtpLogic.tlsOffered(FtpLogic.parseFeatures(feat)))
        assertEquals(40001, FtpLogic.passivePort("229 Entering Extended Passive Mode (|||40001|)."))
        assertEquals(5155, FtpLogic.passivePort("227 Entering Passive Mode (192,168,4,26,20,35)."))
        assertEquals(10, FtpLogic.normalizeInterval(10))
        assertEquals(30, FtpLogic.normalizeInterval(28))
        assertEquals(1000L, FtpLogic.cycleWaitMs("CLOSED", 10, 300))
        assertEquals(7000L, FtpLogic.cycleWaitMs("WEAK", 10, 3000))
        assertEquals(0L, FtpLogic.cycleWaitMs("EXPOSED", 5, 9000))
        assertTrue(FtpLogic.cycleProgress(3, 12, "192.168.4.26", 7).contains("3/12"))
        val row = FtpRow("192.168.4.26", "EXPOSED", "vsFTPd", false, "allowed",
            "UNIX", listOf("UTF8"), "EPSV port 40001", 12,
            listOf(FtpStep("(connect)", 220, "220 vsFTPd"), FtpStep("USER anonymous", 230, "230 ok")))
        assertTrue(row.digest().contains("EXPOSED"))
        assertTrue(row.detail().contains("USER anonymous"))
        assertTrue(FtpLogic.exportJson(listOf(row)).contains("core-ftp-scan"))
        assertTrue(FtpLogic.summary(listOf(row)).contains("EXPOSED 1"))
        assertEquals("192.168.4.26", FtpLogic.candidates(
            listOf("192.168.4.26", "8.8.8.8"), "192.168.4.")[0])
        assertTrue(ConsolidatedLogic.legacyTool("ftp-scan") != null)
        assertEquals(9, ConsolidatedLogic.TOOLS.size)
        assertEquals(33, ConsolidatedLogic.LEGACY_TOOLS.size)
    }

    @Test fun meshGuardDetectionContainment() {
        assertEquals("EXPOSED", MeshGuardLogic.portFinding(
            "ADB", 5555, "bad", true, true)!!.sev)
        assertTrue(MeshGuardLogic.portFinding("ADB", 5555, "bad", false, false) == null)
        assertEquals("WARN", MeshGuardLogic.portFinding(
            "cam-ssh tunnel", 18788, "svc", false, false)!!.sev)
        assertEquals(listOf("192.168.4.99"), MeshGuardLogic.unknownHosts(
            listOf("192.168.4.24", "192.168.4.99", "192.168.4.26")))
        val rows = listOf(
            GuardRow("verde", "verde", "192.168.4.26", "100.86.112.88",
                listOf(GuardFinding("EXPOSED", "ADB :5555 OPEN on LAN"))),
            GuardRow("tv", "BeyondTV5 TV", "192.168.4.23", "100.80.21.46"))
        assertEquals("EXPOSED", rows[0].verdict)
        assertEquals("OK", rows[1].verdict)
        assertTrue(MeshGuardLogic.needsContain(rows))
        assertTrue(MeshGuardLogic.containPlan(rows).any {
            it.contains("adb-flag-only") })
        assertTrue(MeshGuardLogic.summary(rows).contains("EXPOSED 1"))
        assertTrue(MeshGuardLogic.exportJson(rows).contains(CoreVersion.VERSION))
        assertTrue(ConsolidatedLogic.legacyTool("mesh-guard") != null)
        assertEquals(9, ConsolidatedLogic.TOOLS.size)
        assertEquals(33, ConsolidatedLogic.LEGACY_TOOLS.size)
    }

    @Test fun shellListenerFlag() {
        // shell port open on LAN or tailnet = SHELL-LISTENER
        val f = ShellWatchLogic.portFlag("verde", "verde", 4444, true, false)!!
        assertEquals("SHELL-LISTENER", f.sev)
        assertTrue(f.text.contains("4444"))
        assertEquals("SHELL-LISTENER",
            ShellWatchLogic.portFlag("tv", "TV", 31337, false, true)!!.sev)
        // allowlisted + closed shell port = no flag
        assertTrue(ShellWatchLogic.portFlag("verde", "verde", 8080, true, true) == null)
        // external node listener on verde LAN is now flagged (localhost-only)
        assertEquals("LISTENER",
            ShellWatchLogic.portFlag("verde", "verde", 8788, true, false)!!.sev)
        assertTrue(ShellWatchLogic.portFlag("verde", "verde", 4444, false, false) == null)
        // unknown listener = LISTENER warn
        assertEquals("LISTENER",
            ShellWatchLogic.portFlag("samsung", "Samsung", 9999, true, false)!!.sev)
        // verdict precedence + summary counts
        val flags = listOf(f, ShellFlag("WEB-SHELL", "verde", "log pattern"),
            ShellFlag("UNKNOWN", "tv", "blocked"))
        assertEquals("SHELL-LISTENER EXPOSED", ShellWatchLogic.verdictOf(flags))
        assertEquals("UNKNOWN", ShellWatchLogic.verdictOf(
            listOf(ShellFlag("UNKNOWN", "tv", "blocked"))))
        assertEquals("OK", ShellWatchLogic.verdictOf(emptyList()))
        assertTrue(ShellWatchLogic.summary(flags, true)
            .contains("SHELL-LISTENER 1"))
        assertTrue(ShellWatchLogic.needsContain(flags))
        assertTrue(ShellWatchLogic.containPlan(flags)
            .all { it.contains("no kill") })
        // shellwatch.json fusion parse (process evidence)
        val json = "{\"tool\":\"shellwatch\",\"rows\":[{\"flags\":" +
            "[{\"sev\":\"SHELL-LISTENER\",\"device\":\"verde\"," +
            "\"text\":\"web/app spawned shell: node -> bash\"," +
            "\"evidence\":\"pid 200\"}]}]}"
        val fused = ShellWatchLogic.parseExport(json)
        assertEquals(1, fused.size)
        assertEquals("verde", fused[0].device)
        assertTrue(fused[0].text.contains("spawned shell"))
        assertTrue(ShellWatchLogic.parseExport("{}").isEmpty())
        assertTrue(ShellWatchLogic.exportJson(flags).contains(CoreVersion.VERSION))
        assertTrue(ConsolidatedLogic.legacyTool("shellwatch") != null)
        assertEquals(9, ConsolidatedLogic.TOOLS.size)
        assertEquals(33, ConsolidatedLogic.LEGACY_TOOLS.size)
    }

    @Test fun coreVersionSingleSource410() {
        // v4.0.10: version.txt -> BuildConfig -> CoreVersion everywhere
        assertTrue(CoreVersion.VERSION.isNotBlank())
        assertEquals("v" + CoreVersion.VERSION, CoreVersion.LABEL)
        assertTrue(CoreVersion.homeSubtitle().startsWith(CoreVersion.LABEL + " "))
        assertFalse(CoreVersion.homeSubtitle().contains("3.9.7"))
        assertEquals(CoreVersion.VERSION, IssuesLogic.VERSION)
        assertEquals(CoreVersion.VERSION, HelperLogic.BRIDGE_VERSION)
        assertEquals("CORE/" + CoreVersion.VERSION + " (Android)",
            CoreVersion.userAgent())
    }

    @Test fun manualOnlyLoops394() {
        assertFalse(ManualLoopsLogic.AUTO_CAM_REPAIR)
        assertFalse(ManualLoopsLogic.AUTO_CONNECT)
        assertFalse(ManualLoopsLogic.AUTO_PREWARM)
        assertFalse(ManualLoopsLogic.LIVE_LOOP)
        assertFalse(ManualLoopsLogic.WATCHDOG_RESTART)
        assertFalse(ManualLoopsLogic.autoAllowed("cam"))
        assertFalse(ManualLoopsLogic.autoAllowed("connect"))
        assertTrue(ManualLoopsLogic.CAM_DOWN_HINT.contains("manual only"))
        assertTrue(HelperLogic.toastLine("Cam repair (manual)", "STALE")
            .contains("manual: tap Connect"))
    }

    @Test fun helperLifecycleAutoConnect() {
        val t0 = 1_000_000L
        assertEquals("QUEUED", HelperLogic.phase("queued", t0, 0, t0 + 5_000))
        assertEquals("STALE", HelperLogic.phase("queued", t0, 0,
            t0 + (HelperLogic.QUEUE_TIMEOUT_SEC + 1) * 1000L))
        assertEquals("RUNNING", HelperLogic.phase("running", t0, t0 + 2_000,
            t0 + 60_000))
        assertEquals("FAILED", HelperLogic.phase("running", t0, t0,
            t0 + (HelperLogic.RUN_TIMEOUT_SEC + 1) * 1000L))
        assertEquals("DONE", HelperLogic.phase("done", t0, t0, t0 + 9_999_999))
        assertTrue(HelperLogic.isTerminal("STALE"))
        assertFalse(HelperLogic.isTerminal("RUNNING"))
        // no dead watching state: stale line carries exact helper command
        val stale = HelperLogic.jobLine("Mesh contain", "8854a2a8", "STALE",
            null, "", 90)
        assertTrue(stale.contains("PENDING") && stale.contains("core bridge repair"))
        assertTrue(HelperLogic.TERMUX_START_CMD.contains("core-helper --start"))
        assertEquals("core bridge doctor", HelperLogic.DOCTOR_CMD)
        assertTrue(HelperLogic.jobLine("Mesh contain", "x", "DONE", 0,
            "line1\nVERIFY PASS", 12).contains("VERIFY PASS"))
        assertTrue(HelperLogic.outputTail("a\nb\nc\nd") == "b · c · d")
        // pairing file round-trip, token never in helper line
        val pairing = HelperLogic.pairingFile("0123456789abcdef0123456789abcdef")
        assertEquals("0123456789abcdef0123456789abcdef",
            HelperLogic.parsePairing(pairing))
        assertTrue(HelperLogic.parsePairing("junk") == null)
        assertTrue(HelperLogic.helperAlive(t0, t0 + 5_000))
        assertFalse(HelperLogic.helperAlive(t0, t0 + 60_000))
        assertTrue(HelperLogic.heartbeatLine(t0, t0 + 1_000) == "CONNECTED")
        assertTrue(HelperLogic.backoffSec(0) == 2 &&
            HelperLogic.backoffSec(10) == 60)
        assertTrue(HelperLogic.helperLine(true, 0, t0, 1, 0)
            .contains("HELPER PENDING"))
        assertFalse(HelperLogic.DOCTOR_CMD.contains("mesh-guard"))
        assertEquals("core bridge install; core bridge doctor", HelperLogic.INSTALL_CMD)
        assertFalse(HelperLogic.INSTALL_CMD.contains("shellwatch"))
    }


    @Test fun helperReliability396() {
        // alive window exceeds 20s longpoll (no PENDING flap)
        assertTrue(HelperLogic.HELPER_ALIVE_MS > HelperLogic.LONGPOLL_MS)
        assertTrue(HelperLogic.helperAlive(1_000, 1_000 + 30_000))
        assertFalse(HelperLogic.helperAlive(1_000, 1_000 + 60_000))
        // start cmd: no reinstall every start, one-owner lanes kept
        assertTrue(HelperLogic.TERMUX_START_CMD.contains("core bridge start"))
        // v4.0.7 bulletproof: proof nonce + queue cap + terminal guard
        assertEquals(64, HelperLogic.QUEUE_CAP)
        assertTrue(HelperLogic.proofOk("CORE-BRIDGE-PROOF abc12345", "abc12345"))
        assertFalse(HelperLogic.proofOk("CORE-BRIDGE-PROOF other", "abc12345"))
        assertTrue(HelperLogic.proofCmd("abc12345").contains("abc12345"))
        assertTrue(HelperLogic.isTerminalState("done"))
        assertFalse(HelperLogic.isTerminalState("running"))
        assertTrue(HelperLogic.TERMUX_START_CMD.contains("core-helper --start"))
        assertTrue(HelperLogic.TERMUX_START_CMD.indexOf("--install") >
            HelperLogic.TERMUX_START_CMD.indexOf("core bridge start"))
        // toasts never claim clipboard copying
        assertFalse(HelperLogic.toastLine("Scan", "DONE").contains("copied"))
        assertFalse(HelperLogic.toastLine("Scan", "FAILED").contains("copied"))
        // manual-only cam/connect unchanged
        assertFalse(ManualLoopsLogic.AUTO_CAM_REPAIR)
        assertFalse(ManualLoopsLogic.AUTO_CONNECT)
    }

    @Test fun bridgePipelineV2() {
        // longpoll + lanes + aging + metrics (v3.9.2 overhaul)
        assertEquals(2, HelperLogic.PROTOCOL)
        assertEquals(3, HelperLogic.LANES)
        assertEquals(20_000, HelperLogic.LONGPOLL_MS)
        assertTrue(HelperLogic.isUrgent("Cam-share text"))
        assertFalse(HelperLogic.isUrgent("Cyberdeck capture"))
        // aging: general prio2 reaches 0 after 60s, never negative
        assertEquals(2, HelperLogic.effectivePriority("Cyberdeck capture", 0))
        assertEquals(1, HelperLogic.effectivePriority("Cyberdeck capture", 30))
        assertEquals(0, HelperLogic.effectivePriority("Cyberdeck capture", 600))
        assertEquals(0, HelperLogic.effectivePriority("Cam-share text", 0))
        val m = HelperLogic.metricsLine(10, 9, 8, 1, 0, 40, 25, 12, 900, 1)
        assertTrue(m.contains("bridge-v2") && m.contains("lanes=3") &&
            m.contains("avgQueue=12ms") && m.contains("helperWaiters=1"))
        assertTrue(HelperLogic.TERMUX_START_CMD.contains("core bridge start"))
    }

    @Test fun issuesClipboardAndBridgeDoctor() {
        val text = IssuesLogic.build("mesh-guard", "verify", listOf(
            "MESH-GUARD EXPOSED 1 · WARN 2",
            "EXPOSED ADB :5555 OPEN on LAN",
            "fix: ADB flagged only, left running",
            "WARN proxy=203.0.113.9:8080 token=secretvalue"), 2)
        assertTrue(text.startsWith("ISSUES mesh-guard v${IssuesLogic.VERSION} verify rc=2"))
        assertFalse(text.contains("counts="))
        assertTrue(text.lines().size <= 7)
        assertFalse(text.contains("203.0.113"))
        assertFalse(text.contains("secretvalue"))
        assertTrue(IssuesLogic.hasIssues(text))
        // v3.9.2 NO automatic clipboard copy: short, deduped, gate shut
        val dup = IssuesLogic.build("core", "repair", listOf(
            "OK bridge CONNECTED",
            "PENDING bridge down pid=111",
            "PENDING bridge down pid=222",
            "FAIL tv sshd down"), 2)
        assertTrue(dup.lines().size <= 4)
        assertFalse(dup.contains("CONNECTED"))
        assertEquals(1, dup.split("PENDING bridge").size - 1)
        assertFalse(IssuesLogic.shouldCopy(0, listOf("OK all CONNECTED")))
        assertFalse(IssuesLogic.shouldCopy(2, listOf("FAIL x")))
        assertFalse(IssuesLogic.shouldCopy(0, listOf("WARN x")))
        val lines = HelperLogic.doctorLines(true, 1_000_000L, 1_001_000L,
            false, true, true, false)
        assertTrue(lines[0].contains("SecMon Bridge v" + CoreVersion.VERSION + " ON"))
        assertTrue(lines[1].contains("Samsung A42 bridge CONNECTED"))
        assertTrue(lines[2].contains("verde bridge CONNECTED"))
        assertTrue(lines[3].contains("BeyondTV5 TV bridge CONNECTED"))
        assertEquals("core bridge install; core bridge doctor", HelperLogic.INSTALL_CMD)
        assertFalse(HelperLogic.INSTALL_CMD.contains("mesh-guard"))
    }

    @Test fun verdeLiveDigestAndTools() {
        val open = mapOf("verde:8022" to true, "verde:8080" to true,
            "verde:18788" to true, "samsung:8787" to true)
        val lines = VerdeLiveLogic.digest(open, -60, "fix ±20m")
        assertTrue(lines[1].startsWith("OK verde"))
        assertTrue(lines[0].startsWith("WARN Samsung"))
        assertTrue(lines[2].startsWith("DOWN BeyondTV5"))
        assertTrue(lines.last().contains("ring mid"))
        assertTrue(VerdeLiveLogic.summary(open).contains("DOWN"))
        assertTrue(VerdeLiveLogic.issues(open).any { it.contains("TV") })
        assertTrue(ConsolidatedLogic.legacyTool("verde-live")!!.zip ==
            "verde-live-v1.0.0.zip")
        assertTrue(ConsolidatedLogic.legacyTool("verde-optimize")!!.bin ==
            "verde-optimize")
    }

    @Test fun coreFamilySimplifiedNoCapabilityLost() {
        assertEquals(listOf("scan","contain","connect","push","ftp","bt",
            "caps","issues","doctor"), ConsolidatedLogic.FAMILY)
        assertEquals(9, ConsolidatedLogic.TOOLS.size)
        assertEquals(33, ConsolidatedLogic.LEGACY_TOOLS.size)
        assertTrue(ConsolidatedLogic.TOOLS.all { it.group == "CORE" })
        // every legacy id still resolves as an alias
        assertTrue(ConsolidatedLogic.LEGACY_TOOLS.all {
            ConsolidatedLogic.anyTool(it.id) != null })
        assertTrue(ConsolidatedLogic.describe().contains("scan|contain"))
        // restart+verify: cam tunnel + TV sshd :8022, ADB left running
        val cmd = MeshGuardLogic.RESTART_CMD
        assertTrue(cmd.contains("core repair"))
        assertTrue(cmd.contains("\$HOME/bin:\$PATH"))  // shell vars literal, not Kotlin templates
        assertFalse(cmd.contains("192.168.4.26"))  // no LAN cam path
        assertFalse(cmd.contains("am start"))  // TV video never interrupted
        assertTrue(MeshGuardLogic.restartPlan().any { it.contains("18788") })
        assertTrue(MeshGuardLogic.restartPlan().any { it.contains("8022") })
        assertTrue(MeshGuardLogic.restartPlan().any { it.contains("8787") })
        assertTrue(cmd.contains("ADB flagged only, left running"))
        assertFalse(cmd.contains("adb_wifi_enabled"))
        assertFalse(cmd.contains("stop adbd"))
        assertTrue(MeshGuardLogic.restartPlan().any {
            it.contains("left running") })
    }
    @Test fun portsMapCamTunnelOnlyNoLanProbe() {
        assertEquals(8787, Ports.RECEIVER); assertEquals(15557, Ports.PROXY)
        assertEquals(47821, Ports.BRIDGE); assertEquals(18788, Ports.CAM_TUNNEL)
        assertEquals(8080, Ports.VERDE_WEB); assertEquals(8022, Ports.TV_SSH)
        assertEquals(2222, Ports.TV_SSHD)
        assertEquals("http://127.0.0.1:18788", Ports.CAM_BASE)
        assertEquals(listOf("http://127.0.0.1:18788"), VerdeLogic.ENDPOINTS)
        // cam-ssh probed at Samsung localhost ONLY, never verde LAN/tailnet
        assertEquals(listOf("127.0.0.1"), Ports.probeHosts(
            "verde", "cam-ssh", "192.168.4.26", "100.86.112.88"))
        assertTrue(Ports.mapLine().contains("receiver:8787"))
        assertTrue(Ports.mapLine().contains("cam-tunnel:18788"))
        // v3.9.7 tailnet-only probes: LAN never a control fallback
        assertEquals(8795, Ports.MCP)
        assertEquals(listOf("100.86.112.88"), Ports.probeHosts(
            "verde", "ssh", "192.168.4.26", "100.86.112.88"))
        assertEquals(listOf("100.80.21.46"), Ports.probeHosts(
            "tv", "ssh", "192.168.4.23", "100.80.21.46"))
        assertEquals(listOf("127.0.0.1"), Ports.probeHosts(
            "samsung", "bridge", "192.168.4.28", "100.68.211.98"))
        assertTrue(Ports.aclAllows("samsung", "verde", 8022))
        assertTrue(Ports.aclAllows("samsung", "tv", 8022))
        assertTrue(Ports.aclAllows("muse", "verde", 8022))
        assertTrue(Ports.aclAllows("muse", "tv", 8022))
        assertTrue(Ports.aclAllows("muse", "samsung", 8795))
        assertFalse(Ports.aclAllows("muse", "samsung", 8022))
        assertFalse(Ports.aclAllows("verde", "samsung", 8795))
        assertFalse(Ports.aclAllows("tv", "samsung", 22))
        assertTrue(OverhaulLogic.MESH_TARGETS.none {
            it.first.startsWith("192.168.") })
        assertTrue(VerdeLiveLogic.DEVICES[1].ports.any {
            it.first == "cam-ssh" && it.second == 18788 })
        assertTrue(OverhaulLogic.MESH_TARGETS.none { it.second == 8788 })
        assertTrue(OverhaulLogic.MESH_TARGETS.any {
            it.first == "127.0.0.1" && it.second == 18788 })
    }
    @Test fun floatCamLogic() {
        assertEquals(1000L, FloatCamLogic.pollMs("boost"))
        assertEquals(2500L, FloatCamLogic.pollMs("balanced"))
        assertEquals(4000L, FloatCamLogic.pollMs("quality"))
        assertEquals("balanced", FloatCamLogic.nextMode("boost"))
        assertEquals("boost", FloatCamLogic.nextMode("quality"))
        assertTrue(FloatCamLogic.ACTIONS.containsAll(listOf(
            "expand", "collapse", "close", "snapshot", "drag", "resize")))
        assertEquals(260, FloatCamLogic.clampW(10, 1080))
        assertTrue(FloatCamLogic.clampW(9999, 1080) <= 1080)
        assertTrue(FloatCamLogic.clampH(9999, 2400) <= 2400)
        assertEquals(0, FloatCamLogic.clampX(-50, 600, 1080))
        assertTrue(FloatCamLogic.expandedW(1080) in 1000..1080)
        assertTrue(FloatCamLogic.expandedH(2400) in 1600..1800)
    }

    @Test fun hashcatLabLogic() {
        assertEquals(0, HashcatLogic.identify(HashcatLogic.SAFE_HASH).mode)
        assertEquals("core-lab", HashcatLogic.SAFE_WORD)
        assertEquals(100, HashcatLogic.identify("a".repeat(40)).mode)
        assertEquals(1400, HashcatLogic.identify("b".repeat(64)).mode)
        assertEquals(1700, HashcatLogic.identify("c".repeat(128)).mode)
        assertEquals(3200, HashcatLogic.identify("\$2b\$12\$abcdefghijklmnopqrstuu").mode)
        assertEquals(1800, HashcatLogic.identify("\$6\$salt\$hash").mode)
        assertEquals(-1, HashcatLogic.identify("not-a-hash!").mode)
        assertTrue(HashcatLogic.describe(HashcatLogic.SAFE_HASH).contains("-m 0"))
        assertTrue(HashcatLogic.maskValid("?l?l?l?l?d?d"))
        assertFalse(HashcatLogic.maskValid("plain;rm"))
        assertTrue(HashcatLogic.wordlistValid("~/downloads/wordlist.txt"))
        assertFalse(HashcatLogic.wordlistValid("~/x.txt; rm -rf /"))
        assertEquals("caps hashcat test", HashcatLogic.command("test"))
        assertEquals("caps hashcat verde", HashcatLogic.command("verde"))
        assertTrue(HashcatLogic.command("wordlist", HashcatLogic.SAFE_HASH, 0)
            .contains("--own"))
        assertTrue(HashcatLogic.command("mask", HashcatLogic.SAFE_HASH, 0)
            .contains("--mask"))
        assertTrue(0 in HashcatLogic.ALLOWED_MODES)
        assertFalse(22000 in HashcatLogic.ALLOWED_MODES)
    }

    @Test fun camShareLogic() {
        assertTrue(CamShareLogic.phoneValid("+1 555 123 4567"))
        assertFalse(CamShareLogic.phoneValid("555;rm -rf"))
        assertFalse(CamShareLogic.phoneValid("123"))
        assertEquals("+15551234567", CamShareLogic.phoneDigits("+1 (555) 123-4567"))
        assertTrue(CamShareLogic.hoursValid(24))
        assertFalse(CamShareLogic.hoursValid(999))
        assertTrue(CamShareLogic.deviceValid("061773a05a70"))
        assertFalse(CamShareLogic.deviceValid("xyz"))
        assertTrue(CamShareLogic.command("dashboard").endsWith("cam-share-remote.sh dashboard"))
        assertTrue(CamShareLogic.command("text", "+15551234567", 24)
            .contains("cam-share-remote.sh text +15551234567 --hours 24"))
        assertTrue(CamShareLogic.command("revoke-device", deviceId = "061773a05a70")
            .endsWith("cam-share-remote.sh revoke-device 061773a05a70"))
        assertTrue(CamShareLogic.command("auto").contains("scripts/cam-share/cam-share"))
        val red = CamShareLogic.redact("link http://x/s/AbC123_-tokenXYZ done")
        assertFalse(red.contains("AbC123"))
        assertTrue(red.contains("/s/REDACTED"))
        val devs = CamShareLogic.parseDevices(
            "DEVICE id=061773a05a70 state=VIEWING consent=allow views=1 snapshots=2 last=0s-ago share=abc\n" +
            "DEVICE id=53a72a23a3cb state=IDLE consent=cam-only views=1 snapshots=0 last=99s-ago share=abc")
        assertEquals(2, devs.size)
        assertEquals("VIEWING", devs[0].state)
        assertEquals("cam-only", devs[1].consent)
        assertTrue(CamShareLogic.consentLine().contains("EULA"))
        assertTrue(CamShareLogic.consentLine().contains("no Approve"))
        assertTrue(CamShareLogic.consentLine().contains("No covert"))
        assertTrue(CamShareLogic.funnelLine().contains("PUBLIC-VERIFIED"))
        assertTrue(CamShareLogic.funnelLine().contains("no LAN/tailnet"))
        assertTrue(CamShareLogic.summary().contains("revoke"))
        // v3.7.1 TEXT LINK fix: public gate + link extract + redaction
        // v4.0.8: flag alone never unlocks; same RESULT + public link
        assertFalse(CamShareLogic.publicVerified("public-verified=True"))
        assertFalse(CamShareLogic.publicVerified("public-verified=False"))
        assertTrue(CamShareLogic.publicVerified(
            "CAM_SHARE_RESULT public-verified=True route=tunnel " +
            "link=https://x.trycloudflare.com/s/AbC123_-tok"))
        assertFalse(CamShareLogic.publicVerified(
            "PUBLIC-VERIFIED True\nCAM_SHARE_RESULT public-verified=False " +
            "route=none link=http://127.0.0.1:18888/s/AbC123_-tok"))
        assertNull(CamShareLogic.extractLink(
            "link http://127.0.0.1:18888/s/AbC123_-tok done"))
        assertNull(CamShareLogic.extractLink(
            "link https://192.168.4.26/s/AbC123_-tok done"))
        assertFalse(CamShareLogic.isPublicHttpsLink(
            "https://verde.taild5e596.ts.net/s/AbC123_-tok"))
        assertTrue(CamShareLogic.isPublicHttpsLink(
            "https://x.trycloudflare.com/s/AbC123_-tok"))
        val att = CamShareLogic.parseAttempts(
            "ATTEMPT ts=2026-12-20 06:36:00 stage=link-open reason=revoked share=abcd1234")
        assertEquals(1, att.size); assertEquals("link-open", att[0].stage)
        assertEquals("revoked", att[0].reason)
        assertFalse(att[0].line.contains("/s/"))
        assertEquals("https://h.example/s/AbC123_-x",
            CamShareLogic.extractLink("old http://127.0.0.1:18888/s/oldtok123 new https://h.example/s/AbC123_-x"))
        assertTrue(CamShareLogic.smsBody("https://h/s/t").contains("https://h/s/t"))
        assertFalse(CamShareLogic.redact("cam-share text 5551234567 --hours 1")
            .contains("5551234567"))
        // v3.7.1 gf no-text root causes
        assertTrue(CamShareLogic.phoneValid("(555) 123-4567"))
        assertNull(CamShareLogic.extractLink(
            "link https://h.example/s/REDACTED done"))
        assertEquals("https://x.lhr.life/s/AbC123_-tok",
            CamShareLogic.extractLink(
                "human https://x.lhr.life/s/REDACTED\n" +
                "CAM_SHARE_RESULT public-verified=True route=tunnel " +
                "link=https://x.lhr.life/s/AbC123_-tok"))
        assertEquals("tunnel", CamShareLogic.publicRoute(
            "CAM_SHARE_RESULT public-verified=True route=tunnel link=https://x/s/t"))
        assertFalse(CamShareLogic.publicVerified("public-verified=true"))
        // v3.9.2 cam-share: cold tunnel budget, priority, queue stale 20s
        assertEquals(20, HelperLogic.queueTimeoutFor("Cam-share text"))
        assertEquals(45, HelperLogic.queueTimeoutFor("Cyberdeck status"))
        assertTrue(HelperLogic.jobPriority("Cam-share text") <
            HelperLogic.jobPriority("Cyberdeck status"))
        assertTrue(HelperLogic.jobPriority("Cam-share prewarm") >
            HelperLogic.jobPriority("Cyberdeck status"))
        assertEquals("STALE", HelperLogic.phase("queued", 1000, 0,
            1000 + 21_000, 200, HelperLogic.queueTimeoutFor("Cam-share text")))
        // v3.7.2 cam-share hang: fast-fail cap + stage progress
        assertEquals(200, HelperLogic.runTimeoutFor("Cam-share text"))
        assertEquals(300, HelperLogic.runTimeoutFor("Cyberdeck status"))
        assertEquals("FAILED", HelperLogic.phase("running", 0, 1000,
            1000 + 201_000, HelperLogic.runTimeoutFor("Cam-share text")))
        assertEquals("RUNNING", HelperLogic.phase("running", 0, 1000,
            1000 + 113_000, HelperLogic.runTimeoutFor("Cyberdeck status")))
        assertTrue(CamShareLogic.progressLine(9).contains("200s"))
        // v3.9.7 cam website lane: allowlist site/public/status only
        assertTrue(CamShareLogic.siteCommand("site")!!.contains("cam-site site"))
        assertTrue(CamShareLogic.siteCommand("public")!!.contains("cam-site public"))
        assertTrue(CamShareLogic.siteCommand("status")!!.contains("cam-site status"))
        assertTrue(CamShareLogic.siteCommand("site")!!
            .contains("cam-site-v1.2.2.zip"))
        assertTrue(CamShareLogic.siteCommand("site")!!.contains("PENDING"))
        assertNull(CamShareLogic.siteCommand("install"))
        assertNull(CamShareLogic.siteCommand("site; rm -rf /"))
        assertTrue(CamShareLogic.progressLine(30).contains("cloudflared ladder"))
        assertTrue(CamShareLogic.progressLine(90).contains("pinggy"))
        assertEquals(200, HelperLogic.runTimeoutFor("Cam website site"))
        assertEquals("camshare", HelperLogic.feedbackRoute("Cam website site"))
        assertTrue(HelperLogic.jobLine("Cam-share text", "x", "RUNNING",
            null, "", 9, 200).contains("9s/200s"))
    }
    @Test fun digestCompactOneScreen() {
        val r = DigestRow("BLE", "Platco PR1", "HID keyboard/mouse", -72,
            "CRITICAL", "reject pairing, locate", "SecMon BLE advertisement scan")
        assertEquals("BLE · detected: SecMon BLE advertisement scan · tap way-in",
            HubDigest.compactMeta(r))
        assertTrue(r.wayIn.isNotBlank())
    }

    @Test fun fullEnumeration413() {
        assertEquals("2.4GHz", EnumLogic.bandOf(2437))
        assertEquals("5GHz", EnumLogic.bandOf(5180))
        assertEquals("80MHz", EnumLogic.widthLabel(2))
        assertTrue(EnumLogic.wifiSecurity("[WPA2-PSK-CCMP][ESS]")
            .contains("WPA2-PSK"))
        assertTrue(EnumLogic.wifiSecurity("[ESS]").contains("OPEN"))
        assertEquals("randomized/local MAC",
            EnumLogic.ouiVendor("02:11:22:33:44:55"))
        assertEquals("Apple", EnumLogic.ouiVendor("00:1B:63:00:00:01"))
        assertEquals("Apple", EnumLogic.companyName(0x004C))
        assertEquals("HID", EnumLogic.serviceName("1812"))
        assertTrue(EnumLogic.advFlags(0x06).contains("general"))
        assertTrue(EnumLogic.appearanceLabel(0x03C4).contains("gamepad"))
        assertTrue(EnumLogic.portsText(listOf(22, 5555)).contains("adb"))
        val s = Signal("wifi:AA", Source.WIFI, "Henson", "d", -50,
            fields = listOf("ssid" to "Henson", "bssid" to "AA",
                "security" to "WPA2-PSK"))
        val rep = EnumLogic.report(listOf(s), "wifi")
        assertTrue(rep.contains("FULL ENUMERATION wifi: 1 rows"))
        assertTrue(rep.contains("security: WPA2-PSK"))
        assertTrue(EnumLogic.report(listOf(s), "ble").contains("0 rows"))
        assertTrue(EnumLogic.signalsJson(listOf(s)).contains("\"fields\""))
        assertTrue(s.enumText().contains("ssid: Henson"))
    }

    @Test fun cyberdeckWorkaround412() {
        val denied = "Cyberdeck status FAILED x exit=0 — PENDING raw " +
            "LAN capture not permitted unrooted ([Errno 13] " +
            "Permission denied) — metadata fallback scope " +
            "[ISSUES copied to clipboard — paste to Bodhi]"
        assertTrue(CyberdeckLogic.isRawCaptureDenied(denied))
        val m = CyberdeckLogic.normalizeDeckFeedback(denied)
        assertTrue(m.contains("raw LAN blocked unrooted"))
        assertTrue(m.contains("Metadata snapshot"))
        assertTrue(m.contains("clipboard untouched"))
        assertFalse(m.contains("copied to clipboard"))
        assertFalse(CyberdeckLogic.isRawCaptureDenied("deck status OK"))
        val e = CyberdeckLogic.metadataEvent(1, 0L, "LAN",
            "192.168.4.23", "BeyondTV5", "192.168.4.23")
        assertEquals("meta", e.proto)
        assertTrue(CyberdeckLogic.metadataSummary(3)
            .contains("not a packet capture"))
        assertTrue(CyberdeckLogic.VPN_GUIDE.contains("own phone only"))
        assertTrue(CyberdeckLogic.VPN_GUIDE.contains("Tailscale pauses"))
    }

    @Test fun cyberdeckLogic() {
        // scope: own LAN/tailnet only, outside refused
        assertEquals("nmap -sV --top-ports 100 -T4 192.168.4.0/24",
            CyberdeckLogic.nmapCommand("services", "192.168.4.0/24"))
        assertEquals("nmap -sn -T4 100.86.112.88",
            CyberdeckLogic.nmapCommand("discover", "100.86.112.88"))
        assertNull(CyberdeckLogic.nmapCommand("services", "8.8.8.0/24"))
        assertNull(CyberdeckLogic.nmapCommand("services", "192.168.4.0/16"))
        assertEquals("deck capture 30", CyberdeckLogic.deckCommand("capture", "30"))
        assertEquals("deck status", CyberdeckLogic.deckCommand("bogus"))
        // synthetic pcap: 1 DNS/UDP + 1 ARP, headers only
        fun frame(ethertype: Int, payload: ByteArray): ByteArray {
            val f = ByteArray(14 + payload.size)
            for (i in 0..5) { f[i] = 0xAA.toByte(); f[6 + i] = 0xBB.toByte() }
            f[12] = (ethertype shr 8).toByte(); f[13] = ethertype.toByte()
            payload.copyInto(f, 14); return f
        }
        fun ipv4(proto: Int, src: IntArray, dst: IntArray,
                 l4: ByteArray): ByteArray {
            val total = 20 + l4.size
            val b = ByteArray(total)
            b[0] = 0x45; b[2] = (total shr 8).toByte(); b[3] = total.toByte()
            b[9] = proto.toByte()
            src.forEachIndexed { i, v -> b[12 + i] = v.toByte() }
            dst.forEachIndexed { i, v -> b[16 + i] = v.toByte() }
            l4.copyInto(b, 20); return b
        }
        val udp = ByteArray(8 + 4)
        udp[0] = 0xC0.toByte(); udp[1] = 0x00; udp[3] = 53
        val dns = frame(0x0800, ipv4(17, intArrayOf(192,168,4,28),
            intArrayOf(192,168,4,1), udp))
        val arpBody = ByteArray(28)
        arpBody[7] = 1
        intArrayOf(192,168,4,28).forEachIndexed { i, v -> arpBody[14+i] = v.toByte() }
        intArrayOf(192,168,4,1).forEachIndexed { i, v -> arpBody[24+i] = v.toByte() }
        val arp = frame(0x0806, arpBody)
        fun rec(f: ByteArray): ByteArray {
            val r = ByteArray(16 + f.size)
            r[8] = f.size.toByte(); r[12] = f.size.toByte()
            f.copyInto(r, 16); return r
        }
        val hdr = ByteArray(24)
        hdr[0] = 0xd4.toByte(); hdr[1] = 0xc3.toByte()
        hdr[2] = 0xb2.toByte(); hdr[3] = 0xa1.toByte(); hdr[20] = 1
        val pcap = hdr + rec(dns) + rec(arp)
        assertTrue(CyberdeckLogic.isPcap(pcap))
        assertFalse(CyberdeckLogic.isPcap("nope".toByteArray()))
        val ev = CyberdeckLogic.parsePcap(pcap)
        assertEquals(2, ev.size)
        assertEquals("dns", ev[0].proto)
        assertTrue(ev[0].summary.contains("192.168.4.28"))
        assertTrue(ev[0].summary.contains("not decoded"))
        assertEquals("arp", ev[1].proto)
        assertEquals(1, CyberdeckLogic.filter(ev, "dns", "").size)
        assertEquals(2, CyberdeckLogic.filter(ev, "all", "192.168").size)
        assertTrue(CyberdeckLogic.talkers(ev).any { it.contains("own scope") })
        assertTrue(CyberdeckLogic.summary(ev).contains("dns=1"))
        assertTrue(CyberdeckLogic.RULES.contains("no credential intercept"))
        assertEquals(33, ConsolidatedLogic.LEGACY_TOOLS.size)
        assertTrue(ConsolidatedLogic.legacyTool("cyberdeck") != null)
    }

    @Test fun statusFloatLogic() {
        val all = VerdeLiveLogic.DEVICES.flatMap { d ->
            d.ports.map { d.id + ":" + it.second to true } }.toMap()
        assertEquals("● ALL CONNECTED", StatusLogic.overall(all))
        assertTrue(StatusLogic.bridgeUp(all) && StatusLogic.camUp(all))
        assertTrue(StatusLogic.lines(all).any { it.contains("Samsung A42") })
        assertTrue(StatusLogic.lines(all).any { it.contains("BeyondTV5 TV") })
        assertTrue(StatusLogic.bridgeCamLine(all).contains("Bridge ● CONNECTED"))
        val down = all.toMutableMap(); down["verde:18788"] = false
        assertEquals("● PARTIAL — tap REPAIR", StatusLogic.overall(down))
        assertFalse(StatusLogic.camUp(down))
        assertTrue(StatusLogic.issues(down).all { it.contains("core repair") })
        assertEquals("○ NOT CHECKED YET", StatusLogic.overall(emptyMap()))
        assertTrue(StatusLogic.ACTIONS.containsAll(
            listOf("drag", "resize", "collapse", "repair")))
        assertTrue(StatusLogic.clampW(10, 1080) >= 560)
    }
    @Test fun platcoProbeLogic() {
        // Advert only (screenshot evidence): HID+180a+180f+remote appearance
        // = likely controller, Xbox NOT confirmed without GATT identity.
        val advert = PlatcoProbeResult(
            address = "B8:C0:65:94:F1:35", advertName = "Platco PR1",
            rssi = -67, services = listOf("1802", "180f", "180a", "1812"),
            appearance = 384)
        val av = PlatcoProbeLogic.score(advert)
        assertFalse(av.xboxConfirmed)
        assertFalse(av.controllerConfirmed)
        assertTrue(av.controllerConfidence >= 50)
        assertTrue(av.verdict.contains("Xbox unconfirmed"))
        assertTrue(av.nextStep.contains("Probe Platco"))
        // GATT Microsoft + Xbox model + gamepad report map = confirmed.
        val gamepadMap = byteArrayOf(0x05, 0x01, 0x09, 0x05, 0xA1.toByte(), 0x01,
            0x09, 0x30, 0x09, 0x31, 0xC0.toByte())
        val info = PlatcoProbeLogic.parseReportMap(gamepadMap)
        assertTrue(info.gamepad); assertFalse(info.joystick)
        assertTrue(info.summary.contains("gamepad"))
        val pnp = PlatcoProbeLogic.parsePnpId(
            byteArrayOf(2, 0x5E, 0x04, 0x0B, 0x0B, 0x00, 0x05))
        assertEquals(0x045E, pnp!!.first)
        val xbox = advert.copy(gattOk = true, manufacturer = "Microsoft",
            model = "1914", firmware = "5.0", battery = 80,
            pnpVendor = pnp.first, pnpProduct = pnp.second,
            pnpVersion = pnp.third, reportMap = info.summary,
            reportGamepad = true, serialPresent = true)
        val xv = PlatcoProbeLogic.score(xbox)
        assertTrue(xv.controllerConfirmed); assertTrue(xv.xboxConfirmed)
        assertTrue(xv.verdict.contains("CONFIRMED Xbox controller"))
        assertTrue(xv.xboxConfidence >= 90)
        val lines = PlatcoProbeLogic.lines(xbox).joinToString("\n")
        assertTrue(lines.contains("manufacturer=Microsoft"))
        assertTrue(lines.contains("model=1914"))
        assertTrue(lines.contains("serial present (masked"))
        assertTrue(lines.contains("no write/bond/notifications"))
        // Non-Microsoft gamepad = controller confirmed, Xbox not.
        val third = advert.copy(gattOk = true, manufacturer = "Platco",
            model = "PR1", pnpVendor = 0x1234, reportMap = info.summary,
            reportGamepad = true)
        val tv = PlatcoProbeLogic.score(third)
        assertTrue(tv.controllerConfirmed); assertFalse(tv.xboxConfirmed)
        assertTrue(tv.verdict.contains("Xbox NOT confirmed"))
        assertTrue(tv.xboxConfidence <= 20)
        // Parsers + read-only target contract (no HID write/notify chars).
        assertEquals(80, PlatcoProbeLogic.parseBattery(byteArrayOf(80)))
        assertEquals(964, PlatcoProbeLogic.parseAppearance(
            byteArrayOf(0xC4.toByte(), 0x03)))
        assertTrue(PlatcoProbeLogic.parseHidInfo(
            byteArrayOf(0x11, 0x01, 0, 2)).contains("HID 1.11"))
        assertTrue(PlatcoProbeLogic.READ_TARGETS.none {
            it.second == "2a4c" || it.second == "2a4d" })
        assertTrue(PlatcoProbeLogic.RULES.any { it.contains("no write, no bond") })
        assertTrue(PlatcoProbeLogic.RULES.any { it.contains("Settings on your tap") })
    }

    @Test fun bleNfcWeakFix() {
        // Throttle guard: running scan is kept, force inside window kept,
        // dead/failed starts, stale restarts, spaced force restarts.
        assertEquals("keep-running", BleFixLogic.restartDecision(true, false, 0, 9000, 10000, false))
        assertEquals("keep-throttle-guard", BleFixLogic.restartDecision(true, false, 9000, 9000, 10000, true))
        assertEquals("restart", BleFixLogic.restartDecision(true, false, 0, 9000, 10000, true))
        assertEquals("start", BleFixLogic.restartDecision(false, false, 0, 0, 10000, false))
        assertEquals("start", BleFixLogic.restartDecision(true, true, 9000, 9000, 10000, false))
        assertEquals("restart-stale", BleFixLogic.restartDecision(true, false, 0, 1000, 100000, false))
        assertFalse(BleFixLogic.classicDue(false, 9000, 10000, false))
        assertTrue(BleFixLogic.classicDue(false, 0, 100000, false))
        assertTrue(BleFixLogic.classicDue(true, 9000, 10000, true))
        assertEquals(listOf("BLUETOOTH_SCAN", "BLUETOOTH_CONNECT", "ACCESS_FINE_LOCATION"),
            BleFixLogic.missingPerms(33, false, false, false))
        assertTrue(BleFixLogic.missingPerms(33, true, true, true).isEmpty())
        assertEquals(listOf("ACCESS_FINE_LOCATION"), BleFixLogic.missingPerms(30, false, false, false))
        assertTrue(BleFixLogic.statusLine(false, emptyList(), true, 0, 0, "x").contains("BLE OFF"))
        assertTrue(BleFixLogic.statusLine(true, listOf("BLUETOOTH_SCAN"), true, 0, 0, "x").contains("BLOCKED"))
        assertTrue(BleFixLogic.statusLine(true, emptyList(), true, 3, 9, "x").contains("BLE OK"))
        assertEquals("request-permissions", BleFixLogic.remedy(true, listOf("BLUETOOTH_SCAN"), true))
        assertEquals("open-location-settings", BleFixLogic.remedy(true, emptyList(), false))
        // NFC status + NDEF decode + write gate
        assertTrue(NfcLogic.statusLine(false, false, "", "").contains("not present"))
        assertTrue(NfcLogic.statusLine(true, false, "", "").contains("NFC OFF"))
        assertTrue(NfcLogic.statusLine(true, true, "", "CORE").contains("WRITE ARMED"))
        assertEquals("hello", NfcLogic.decodeTextRecord(byteArrayOf(2) + "en".toByteArray() + "hello".toByteArray()))
        assertEquals("https://example.com", NfcLogic.decodeUriRecord(byteArrayOf(4) + "example.com".toByteArray()))
        assertEquals("write", NfcLogic.tapAction("CORE"))
        assertEquals("read", NfcLogic.tapAction(""))
        assertTrue(NfcLogic.writeVerdict(true, "wrote").contains("WRITE OK"))
        assertTrue(NfcLogic.writeVerdict(false, "ro").contains("WRITE FAILED"))
    }
    @Test fun buttonExecutionAudit() {
        // v3.7.1: routed feedback, toast verdicts, duplicate-tap guard
        assertEquals("camshare", HelperLogic.feedbackRoute("Cam-share dashboard"))
        assertEquals("hashcat", HelperLogic.feedbackRoute("Hashcat test"))
        assertEquals("deck", HelperLogic.feedbackRoute("Cyberdeck status"))
        assertEquals("guard", HelperLogic.feedbackRoute("Mesh contain"))
        assertEquals("general", HelperLogic.feedbackRoute("Push"))
        assertTrue(HelperLogic.toastLine("Cam-share dashboard", "QUEUED")
            .contains("running"))
        assertTrue(HelperLogic.toastLine("Cam-share dashboard", "DONE")
            .contains("done"))
        assertTrue(HelperLogic.toastLine("Cam-share dashboard", "STALE")
            .contains("manual: tap Connect"))
        assertTrue(HelperLogic.alreadyRunning("Cam-share dashboard",
            listOf("Cam-share dashboard", "Push")))
        assertFalse(HelperLogic.alreadyRunning("Cam-share status",
            listOf("Cam-share dashboard")))
    }
    @Test fun notifyDedupeChangeOnly() {
        val k = NotifyLogic.key("FAILED abc12345 21s")
        assertFalse(NotifyLogic.shouldShow(k, 1000, "FAILED def67890 99s", 2000))
        assertTrue(NotifyLogic.shouldShow(k, 1000, "DONE", 2000))
        assertTrue(NotifyLogic.shouldShow(k, 0, "FAILED abc12345 21s",
            NotifyLogic.REPEAT_WINDOW_MS))
    }

    @Test fun proArchitectureLogic() {
        // v3.9.7 Tailscale-max: saved host-grant ACL, no tags/reverse
        assertEquals(11, ProArchLogic.DESIRED.size)
        assertEquals(8, ProArchLogic.DESIRED.count { it.required })
        assertTrue(ProArchLogic.DESIRED.any {
            it.name == "samsung-mcp" && it.port == 8795 && !it.required })
        assertTrue(ProArchLogic.aclPolicy().contains("\"muse\": \"100.80.90.121\""))
        assertTrue(ProArchLogic.aclPolicy().contains("\"tcp:8795\""))
        assertFalse(ProArchLogic.aclPolicy().contains("tag:core"))
        assertFalse(ProArchLogic.aclPolicy().contains("\"ssh\""))
        assertTrue(ProArchLogic.aclSteps()[0].contains("already saved"))
        assertTrue(ProArchLogic.summary().contains("inbound Samsung blocked"))
        assertEquals("core tailscale", ProArchLogic.shellCommand("tailscale"))
        assertEquals("OK", ProArchLogic.bindVerdict(8795, "tailnet"))
        assertEquals("EXPOSED", ProArchLogic.bindVerdict(8795, "lan"))
        assertEquals("loopback", ProArchLogic.classifyBind("127.0.0.1"))
        assertEquals("tailnet", ProArchLogic.classifyBind("100.86.112.88"))
        assertEquals("lan", ProArchLogic.classifyBind("192.168.4.28"))
        assertEquals("EXPOSED", ProArchLogic.bindVerdict(47821, "lan"))
        assertEquals("OK", ProArchLogic.bindVerdict(47821, "loopback"))
        assertEquals("WARN", ProArchLogic.bindVerdict(5555, "lan"))
        assertTrue(ProArchLogic.reconcileVerdict(8, 8, 1).startsWith("OK"))
        assertTrue(ProArchLogic.reconcileVerdict(7, 8, 0).startsWith("FAIL"))
        assertTrue(ProArchLogic.deployVerdict("core-v3.9.7.zip", "3.9.7", false)
            .startsWith("OK"))
        assertTrue(ProArchLogic.deployVerdict("core-v3.9.7.zip", "3.9.0", false)
            .startsWith("FAIL"))
        assertTrue(ProArchLogic.deployVerdict("core-v3.9.7.zip", "3.9.7", true)
            .contains("traversal"))
        assertTrue(ProArchLogic.secretModeOk(0b110000000)) // 0o600
        assertFalse(ProArchLogic.secretModeOk(0b110100100)) // 0o644
        assertEquals("core pro reconcile", ProArchLogic.shellCommand("reconcile"))
        assertEquals("core pro deploy check ~/downloads/core-v3.9.7.zip",
            ProArchLogic.shellCommand("deploy check ~/downloads/core-v3.9.7.zip"))
        assertEquals(null, ProArchLogic.shellCommand("reconcile; rm -rf /"))
        assertEquals(null, ProArchLogic.shellCommand("deploy check /etc/passwd"))
    }

    @Test fun crashGuard398() {
        val e = IllegalStateException("token=abc123 boom")
        val f = CrashLogic.format("widget", e, 0L)
        assertTrue(f.contains("CRASH widget IllegalStateException"))
        assertFalse(f.contains("abc123"))
        assertTrue(CrashLogic.headline("float", e).contains("[redacted]"))
        assertEquals(CrashLogic.MAX_LOG_BYTES,
            CrashLogic.cap("x".repeat(CrashLogic.MAX_LOG_BYTES + 500)).length)
        assertTrue(CrashLogic.lastLine(f).contains("CRASH widget"))
    }
    @Test fun opsAudit398() {
        assertEquals(9, OpsAuditLogic.LANES.size)
        assertTrue(OpsAuditLogic.duplicateOwners().isEmpty())
        assertTrue(OpsAuditLogic.RETIRED.any { it.contains("reverse SSH") })
        assertTrue(OpsAuditLogic.verdict(8, 8, "").startsWith("OK"))
        assertTrue(OpsAuditLogic.verdict(8, 8, "CRASH x").startsWith("WARN"))
        assertTrue(OpsAuditLogic.verdict(5, 8, "").startsWith("FAIL"))
        val r = OpsAuditLogic.report(emptyMap(), false, "")
        assertTrue(r.contains("one owner") || r.contains("owner="))
        assertTrue(r.contains("manual-only"))
        assertEquals("core pro audit", ProArchLogic.shellCommand("audit"))
        assertEquals(null, ProArchLogic.shellCommand("audit; rm -rf /"))
    }

    @Test fun rokuAirplay416() {
        val seeds = IdentityLogic.seeds(1000)
        assertTrue(seeds["192.168.4.31"]!!.manualLocked)
        assertEquals(100, seeds["192.168.4.31"]!!.confidence)
        assertTrue(seeds["192.168.4.31"]!!.device.contains("P103X"))
        assertTrue(seeds["192.168.4.161"]!!.device.contains("C250X"))
        assertTrue(seeds["192.168.4.161"]!!.label.contains("Party Room"))
        assertTrue(IdentityLogic.knownRokuLabel("192.168.4.31").contains("LR"))
        assertEquals("", IdentityLogic.knownRokuLabel("192.168.4.99"))
        val safe = IdentityLogic.safeTxt(mapOf("model" to "P103X",
            "deviceid" to "x", "serialNumber" to "y", "pk" to "z",
            "srcvers" to "377.40.00"))
        assertEquals(setOf("model", "srcvers"), safe.keys)
        // Roku model beats generic AirPlay/Apple TV inference.
        val sig = Signal("mdns:192.168.4.31:7000:_airplay._tcp", Source.MDNS,
            "192.168.4.31", "LR _airplay._tcp model=P103X integrator=Roku")
        val rec = IdentityLogic.merge(null, sig, 2000)
        assertTrue(rec.device.contains("Roku"))
        assertTrue(rec.confidence >= 96)
    }
}
