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
    }
    @Test fun bleGroupingHidesRotatingTags() {
        val sigs = (1..30).map { ble("ble:AA:BB:CC:DD:EE:%02X".format(it),
            "AA:BB:CC:DD:EE:%02X".format(it), "Apple device/beacon", -80 - it % 5) } +
            ble("ble:11:22:33:44:55:66", "Platco PR1", "HID keyboard/mouse", -71) +
            ble("ble:77:88:99:AA:BB:CC", "Galaxy Watch", "BLE peripheral", -62, approved = true)
        val rows = HubDigest.bleRows(sigs, top = 5)
        assertTrue(rows.any { it.label.contains("30x") && it.count == 30 })
        assertTrue(rows.any { it.label == "Platco PR1" && it.severity == "CRITICAL" })
        assertTrue(rows.any { it.label == "Galaxy Watch" && it.approved })
        assertFalse(rows.any { it.label.contains("AA:BB") })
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
        assertEquals("HOME LAN", VerdeLogic.routeLabel(VerdeLogic.ENDPOINTS[0]))
        assertEquals("TAILNET / VPN", VerdeLogic.routeLabel(VerdeLogic.ENDPOINTS[1]))
        assertTrue(VerdeLogic.tokenLooksValid("a".repeat(32)))
        assertFalse(VerdeLogic.tokenLooksValid("short"))
        assertFalse(VerdeLogic.tokenLooksValid("<redacted>"))
        assertTrue(VerdeLogic.guardCommandBody("approve", 99).contains("30"))
        assertTrue("restart_node" in VerdeLogic.GUARD_COMMANDS)
    }
    @Test fun navIsUnified() {
        assertEquals(listOf("home", "scan", "verde", "devices", "exec"), LayoutLogic.NAV_TABS)
        assertTrue("verde" in LayoutLogic.HOME_TOOLS && "scan" in LayoutLogic.HOME_TOOLS)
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
        assertTrue(bad.reasons.any { it.contains("no shield auto-off") })
        assertEquals(8, ExecutiveLogic.PIPELINES.size)
        val nodes = ExecutiveLogic.nodes("LIVE", "http://192.168.4.26:8788",
            false, false, true, "203.0.113.9")
        assertEquals(5, nodes.size)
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

    @Test fun identityConstantRefinementManualLocked() {
        // Xbox manual seeds locked, inference can never overwrite.
        var db = IdentityLogic.updateAll(emptyMap(), listOf(
            Signal("lan:24", Source.LAN, "192.168.4.24", "roku ssdp printer")), 1000)
        val xb = db["192.168.4.24"]!!
        assertTrue(xb.manualLocked); assertEquals(100, xb.confidence)
        assertTrue(xb.device.contains("Xbox")); assertEquals("Xbox OS", xb.os)
        assertTrue(db["192.168.4.30"]!!.manualLocked)
        // Unknown climbs as evidence accumulates, never drops.
        val s1 = Signal("lan:161", Source.LAN, "192.168.4.161", "host")
        db = IdentityLogic.updateAll(db, listOf(s1), 2000)
        val c1 = db["192.168.4.161"]!!.confidence
        val s2 = Signal("ssdp:161", Source.SSDP, "192.168.4.161", "Roku SSDP dhcp hostname roku")
        db = IdentityLogic.updateAll(db, listOf(s2), 3000)
        val r = db["192.168.4.161"]!!
        assertTrue(r.confidence > c1); assertTrue(r.device.contains("Roku"))
        assertEquals("Roku OS", r.os); assertTrue(r.evidence.size >= 3)
        assertTrue(r.nextEvidence.isNotBlank())
        db = IdentityLogic.updateAll(db, listOf(s1), 4000)
        assertTrue(db["192.168.4.161"]!!.confidence >= r.confidence)
        // BLE HID + OUI inference.
        val ble = IdentityLogic.merge(null,
            Signal("ble:1", Source.BLE, "Platco PR1", "hid 1812 microsoft"), 5000)
        assertTrue(ble.device.contains("HID")); assertTrue(ble.confidence >= 80)
        // Persistence round-trip preserves lock + evidence.
        val back = IdentityLogic.decode(IdentityLogic.encode(db))
        assertEquals(db.size, back.size)
        assertTrue(back["192.168.4.24"]!!.manualLocked)
        assertEquals(r.evidence, back["192.168.4.161"]!!.evidence)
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
}
