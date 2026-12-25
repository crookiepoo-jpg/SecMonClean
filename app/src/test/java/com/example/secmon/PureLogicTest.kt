package com.example.secmon

import com.example.secmon.core.*
import com.example.secmon.core.Signal
import com.example.secmon.core.Source
import org.junit.Assert.*
import org.junit.Test

class PureLogicTest {
    @Test fun appleDeviceIsNotUpnpExposure() {
        val phone = PentestLogic.hostFindings("192.168.4.21",
            listOf(OpenPort(49152, "UPnP"), OpenPort(62078, "iPhone sync")))
        assertEquals(2, phone.size); assertTrue(phone.all { it.severity == Severity.INFO })
        assertEquals(Severity.MEDIUM, PentestLogic.hostFindings("192.168.4.50",
            listOf(OpenPort(49152, "UPnP")))[0].severity)
    }
    @Test fun everyScreenAgreesOnDeviceHealth() {
        // The 2026-12-25 screenshots: Scan said "all 3 answering", Home said repair.
        val open = mapOf("samsung:47821" to true, "samsung:15557" to false,
            "verde:8022" to true, "verde:18788" to false,
            "tv:8022" to false, "tv:2222" to true)
        val rows = MeshGuardLogic.unify(MeshGuardLogic.DEVICES, open)
        assertEquals(listOf("OK", "WARN", "OK"), rows.map { it.verdict })
        assertEquals(listOf("OK", "WARN", "OK"), StatusLogic.rows(open).map { it.verdict })
        assertTrue(VerdeLiveLogic.summary(open).contains("2/3 OK · verde needs repair"))
        assertEquals(2, VerdeLiveLogic.okCount(open))
        val up = open + ("verde:18788" to true)
        assertTrue(VerdeLiveLogic.summary(up).contains("all 3 devices OK"))
        assertTrue(MeshGuardLogic.unify(rows, up).all { it.verdict == "OK" })
        // Worst first, and a down helper is a fault.
        val adb = listOf(GuardRow("samsung", "s", "", "", listOf(
            GuardFinding("WARN", "w"), GuardFinding("EXPOSED", "ADB open"))))
        val r = MeshGuardLogic.unify(adb, up + ("samsung:47821" to false))[0]
        assertEquals("EXPOSED", r.findings[0].sev)
        assertTrue(r.findings.any { it.text == VerdeLiveLogic.HELPER_DOWN })
    }
    @Test fun bleWaitEndsWhenAdvertsFlow() {
        val t0 = 1_000_000L
        assertFalse(BleFixLogic.scanReady(t0, 0L, t0 + 5_000))            // nothing yet
        assertTrue(BleFixLogic.scanReady(t0, 0L, t0 + 6_000))             // gave up
        assertTrue(BleFixLogic.scanReady(t0, t0 - 2_000, t0))             // already flowing
        assertFalse(BleFixLogic.scanReady(t0, t0 - 60_000, t0 + 1_000))   // stale
        assertFalse(BleFixLogic.scanReady(t0, t0 + 100, t0 + 500))        // settling
        assertTrue(BleFixLogic.scanReady(t0, t0 + 100, t0 + 1_000))
    }
    @Test fun captureReadIsCapped() {
        assertArrayEquals(ByteArray(100_000) { 7 }, PacketLabLogic.readCapped(
            ByteArray(100_000) { 7 }.inputStream(), 100_000))
        assertNull(PacketLabLogic.readCapped(ByteArray(100_001).inputStream(), 100_000))
        assertNull(PacketLabLogic.readCapped(ByteArray(0).inputStream()))
    }
    @Test fun repairJobsUseReservedLaneOnce() {
        listOf("Mesh contain", "Node repair (manual)", "Status widget repair")
            .forEach { assertTrue(it, HelperLogic.isUrgent(it)) }
        assertFalse(HelperLogic.isUrgent("Cyberdeck capture"))
        assertFalse(StatusLogic.REPAIR_CMD.contains("||"))
    }
    @Test fun imeiLuhn() {
        assertTrue(Geo.imeiLuhnValid("490154203237617"))
        assertFalse(Geo.imeiLuhnValid("490154203237618"))
        assertFalse(Geo.imeiLuhnValid("123"))
    }
    @Test fun tacAndCarrier() {
        assertEquals("49015420", Geo.tacOf("490154203237618"))
        assertEquals("T-Mobile US", Geo.carrierOf("310260"))
        assertEquals("unknown carrier", Geo.carrierOf("999999"))
    }
    @Test fun bearingAndSpread() {
        assertEquals("N", Geo.bearingLabel(0.0)); assertEquals("E", Geo.bearingLabel(90.0))
        assertEquals(Geo.spreadAngle("wifi:aa"), Geo.spreadAngle("wifi:aa"), 0.001)
    }
    @Test fun rangeEstimate() {
        assertEquals(5.0, Signal("a", Source.WIFI, "x", "", -40).estRangeM, 0.01)
        assertEquals(140.0, Signal("a", Source.WIFI, "x", "", -95).estRangeM, 0.01)
    }
    @Test fun fusionMergesSensors() {
        val lan = Signal("lan:192.168.4.26", Source.LAN, "192.168.4.26", "host · MAC aa:bb:cc:dd:ee:ff", rssi = null, confidence = 90)
        val verde = Signal("verde:node-tunnel", Source.VERDE, "127.0.0.1:18788", "node-ssh tunnel", rssi = null, confidence = 95)
        val fused = FusionLogic.fuse(listOf(lan, verde))
        assertEquals(1, fused.size); assertEquals(99, fused[0].confidence)
        assertTrue(fused[0].sensors.contains("LAN")); assertTrue(fused[0].sensors.contains("VERDE"))
        assertTrue(FusionLogic.modeLabel(false, true).contains("OFF-Wi-Fi"))
    }
    @Test fun rfDiagnosticsFixes() {
        val fx = RfLogic.fixes(true, false, false, false, false, false, true, false)
        assertTrue(fx.any { it.contains("Bluetooth ON") }); assertTrue(fx.any { it.contains("Precise location") })
        assertTrue(fx.any { it.contains("NFC ON") })
        val j = RfLogic.diagJson(true, true, true, true, true, true, true, true, true, false, false, false)
        assertTrue(j.contains("\"nfc_present\":false")); assertTrue(j.contains("NFC not present"))
        assertTrue(BleExportLogic.devicesJson(emptyList()) == "[]")
    }
    @Test fun portSeverityAndRanking() {
        val adb = PentestLogic.portFinding("192.168.4.23", OpenPort(5555, "ADB"))!!
        assertEquals(Severity.CRITICAL, adb.severity); assertEquals("adb-exposure", adb.libraryId)
        val https = PentestLogic.portFinding("192.168.4.1", OpenPort(443, "HTTPS"))!!
        val ranked = PentestLogic.rank(listOf(https, adb, adb))
        assertEquals(2, ranked.size); assertEquals(Severity.CRITICAL, ranked[0].severity)
        assertEquals("SMB", PentestLogic.serviceFor(445))
    }
    @Test fun wifiAudit() {
        val open = Signal("wifi:aa", Source.WIFI, "Cafe", "aa · 2412 MHz · [ESS]", -50)
        val wep = Signal("wifi:bb", Source.WIFI, "Old", "bb · 2412 MHz · [WEP][ESS]", -60)
        val twin1 = Signal("wifi:cc", Source.WIFI, "Home", "cc · 5180 MHz · [WPA2-PSK-CCMP][ESS]", -55)
        val twin2 = Signal("wifi:dd", Source.WIFI, "Home", "dd · 2412 MHz · [ESS]", -52)
        val f = PentestLogic.wifiFindings(listOf(open, wep, twin1, twin2))
        assertTrue(f.any { it.severity == Severity.CRITICAL })
        assertTrue(f.any { it.title.contains("evil twin", true) })
    }
    @Test fun nmapParseAndReport() {
        val text = """
            Nmap scan report for tv.lan (192.168.4.23)
            Host is up (0.01s latency).
            5555/tcp open  adb
            8008/tcp open  http    Chromecast
            MAC Address: D8:EB:46:11:22:33 (TCL)
            Nmap scan report for 192.168.4.1
            443/tcp open  https
        """.trimIndent()
        val (hosts, findings) = PentestLogic.parseNmap(text)
        assertEquals(2, hosts.size); assertEquals("TCL", hosts[0].vendor)
        assertTrue(findings.any { it.severity == Severity.CRITICAL })
        val report = PentestLogic.reportMarkdown(PentestResult(0, "192.168.4.0/24", hosts, findings, listOf("phase")))
        assertTrue(report.contains("CRITICAL")); assertTrue(report.contains("192.168.4.23"))
    }
    @Test fun librarySearchAndLinks() {
        assertTrue(Library.entries.size >= 20)
        assertTrue(Library.search("adb", null, null).any { it.id == "adb-exposure" })
        assertTrue(Library.search("", "Wi-Fi", null).all { it.category == "Wi-Fi" })
        assertTrue(Library.search("", null, Severity.HIGH).all { it.severity.rank <= Severity.HIGH.rank })
        // every finding library link used by port/wifi logic resolves
        listOf(5555, 23, 445, 1900, 554).forEach { port ->
            val id = PentestLogic.portFinding("h", OpenPort(port, ""))!!.libraryId
            assertNotNull("missing library $id", Library.byId(id))
        }
        Library.entries.forEach { e ->
            assertTrue(e.useIt.isNotBlank() && e.steps.isNotBlank() && e.reading.isNotBlank() && e.fix.isNotBlank())
        }
        assertTrue(Library.phaseHelp.size >= 6)
    }
    @Test fun vendorDecode() {
        assertEquals("Raspberry Pi", PentestLogic.vendorForMac("b8:27:eb:00:00:01"))
        assertEquals("", PentestLogic.vendorForMac(""))
    }
    @Test fun layoutOrderPersistence() {
        val defaults = LayoutLogic.HOME_TOOLS
        // encode/decode round-trip
        assertEquals(defaults, LayoutLogic.decode(LayoutLogic.encode(defaults)))
        // saved order wins, unknowns dropped, new defaults appended, nothing lost
        val saved = listOf("node", "scan", "bogus", "node")
        val reconciled = LayoutLogic.reconcile(saved, defaults)
        assertEquals(listOf("node", "scan"), reconciled.take(2))
        assertEquals(defaults.toSet(), reconciled.toSet())
        assertEquals(defaults.size, reconciled.size)
        // empty/corrupt saved -> defaults
        assertEquals(defaults, LayoutLogic.reconcile(LayoutLogic.decode(null), defaults))
        assertEquals(defaults, LayoutLogic.reconcile(LayoutLogic.decode(",,,"), defaults))
        // move semantics + bounds
        assertEquals(listOf("b", "c", "a"), LayoutLogic.move(listOf("a", "b", "c"), 0, 2))
        assertEquals(listOf("a", "b", "c"), LayoutLogic.move(listOf("a", "b", "c"), 0, 9))
        assertEquals(LayoutLogic.NAV_TABS, LayoutLogic.reconcile(LayoutLogic.NAV_TABS, LayoutLogic.NAV_TABS))
    }
    @Test fun widgetSnapAndHealth() {
        assertEquals(0f, LayoutLogic.snap(10f, listOf(0f, 90f)), 0.001f)
        assertEquals(90f, LayoutLogic.snap(70f, listOf(0f, 90f)), 0.001f)
        assertEquals(50f, LayoutLogic.snap(50f, listOf(0f, 90f)), 0.001f)
        val (cx, cy) = LayoutLogic.clampWidget(999f, -999f)
        assertEquals(220f, cx, 0.001f); assertEquals(-420f, cy, 0.001f)
        val h = LayoutLogic.health(true, true, 5, true, true)
        assertTrue(h.all { it.ok })
        val bad = LayoutLogic.health(false, false, null, false, false)
        assertTrue(bad.none { it.ok }); assertTrue(bad.all { it.fixLabel.isNotBlank() })
        assertEquals(1, LayoutLogic.firstPendingStep(listOf(true, false, true)))
        assertEquals(-1, LayoutLogic.firstPendingStep(listOf(true, true)))
    }
    @Test fun approvedMineMatchingAndMapSuppression() {
        val ap1 = Signal("wifi:aa:bb:cc:00:00:01", Source.WIFI, "Henson",
            "aa:bb:cc:00:00:01 · 5180 MHz · [WPA2-PSK-CCMP][ESS]", -40)
        val ap2 = Signal("wifi:aa:bb:cc:00:00:02", Source.WIFI, "Henson",
            "aa:bb:cc:00:00:02 · 2437 MHz · [ESS]", -45) // extender/backhaul-looking
        val neighbour = Signal("wifi:dd:ee:ff:00:00:03", Source.WIFI, "Cafe",
            "dd:ee:ff:00:00:03 · 2412 MHz · [ESS]", -70)
        val tv = Signal("lan:192.168.4.23", Source.LAN, "192.168.4.23", "BeyondTV5")
        val conn = ConnectionInfo("Henson", "AA:BB:CC:00:00:01", "192.168.4.28", "192.168.4.1")
        val cands = ApprovedLogic.identifyMine(listOf(ap1, ap2, neighbour, tv), conn)
        // connected AP + same-SSID extender + gateway + phone + LAN host; neighbour excluded
        assertEquals(5, cands.size)
        assertTrue(cands.any { it.kind.contains("connected") })
        assertTrue(cands.any { it.kind == "Gateway" && it.label == "192.168.4.1" })
        assertFalse(cands.any { it.label == "Cafe" })
        var approved = ApprovedSet()
        cands.forEach { approved += it.approval }
        assertTrue(ApprovedLogic.isApproved(ap1, approved))
        assertTrue(ApprovedLogic.isApproved(ap2, approved)) // by SSID + BSSID
        assertTrue(ApprovedLogic.isApproved(tv, approved))  // by IP
        assertFalse(ApprovedLogic.isApproved(neighbour, approved))
        // OSINT/Home view hides mine; neighbour remains
        val visible = ApprovedLogic.visibleOutsideLan(listOf(ap1, ap2, neighbour, tv), approved)
        assertEquals(listOf(neighbour), visible)
        // Pentest is NOT suppressed: wifi findings still include approved AP noise + real exposure
        val findings = PentestLogic.wifiFindings(listOf(ap1, ap2))
        assertTrue(findings.any { it.title == "Open Wi-Fi network" })
        assertNotNull(PentestLogic.portFinding("192.168.4.1", OpenPort(1900, "UPnP/SSDP")))
        // unapprove by subtracting one signal's keys (SSID key removed too)
        val reduced = approved - ApprovedLogic.approvalFor(ap1)
        assertFalse("Henson" in reduced.ssids)
        assertTrue(ApprovedLogic.describe(ApprovedSet()).contains("approve mine"))
        assertTrue(ApprovedLogic.describe(approved).contains("Pentest"))
    }
    @Test fun mgrsShape() { assertTrue(Geo.mgrsApprox(32.9, -96.9).matches(Regex("\\d{2}[A-Z] \\d{5} \\d{5}"))) }

    @Test fun consoleHistory() {
        var h = LayoutLogic.pushHistory(emptyList(), "bridge status")
        h = LayoutLogic.pushHistory(h, "help")
        h = LayoutLogic.pushHistory(h, "bridge status") // dedupe, moves to front
        assertEquals(listOf("bridge status", "help"), h)
        assertEquals(h, LayoutLogic.pushHistory(h, "  ")) // blank ignored
        assertEquals(0, LayoutLogic.historyCursor(-1, 1, h.size))
        assertEquals(1, LayoutLogic.historyCursor(0, 1, h.size))
        assertEquals(1, LayoutLogic.historyCursor(1, 1, h.size)) // clamped old end
        assertEquals(-1, LayoutLogic.historyCursor(0, -1, h.size))
        assertEquals(-1, LayoutLogic.historyCursor(-1, -1, h.size)) // clamped new end
        assertEquals("help", LayoutLogic.historyAt(h, 1))
        assertEquals("", LayoutLogic.historyAt(h, -1))
        assertEquals(20, (1..30).fold(emptyList<String>()) { acc, i ->
            LayoutLogic.pushHistory(acc, "cmd$i") }.size)
    }

    @Test fun approveCandidateToggleKeys() {
        val ap = Signal("wifi:C8-C6-FE-B6-98-A5", Source.WIFI, "Henson", "c8:c6:fe:b6:98:a5", -48)
        val cand = MineCandidate("AP / extender", "Henson", ap.detail, ApprovedLogic.approvalFor(ap))
        var approved = ApprovedSet()
        assertFalse(ApprovedLogic.candidateApproved(cand, approved))
        approved += cand.approval
        assertTrue(ApprovedLogic.candidateApproved(cand, approved))
        assertTrue(ApprovedLogic.isApproved(ap, approved))
        assertTrue(ApprovedLogic.visibleOutsideLan(listOf(ap), approved).isEmpty())
        approved -= cand.approval
        assertFalse(ApprovedLogic.candidateApproved(cand, approved))
        assertFalse(ApprovedLogic.isApproved(ap, approved))
    }

    @Test fun mapLogicPerf() {
        assertEquals(19, MapLogic.zoomForRange(30)); assertEquals(18, MapLogic.zoomForRange(80))
        assertEquals(17, MapLogic.zoomForRange(160)); assertEquals(16, MapLogic.zoomForRange(320))
        val (x, y) = MapLogic.tileXY(32.9, -96.9, 17)
        assertTrue(x in 0 until 131072); assertTrue(y in 0 until 131072)
        assertEquals(MapLogic.tileXY(32.9, -96.9, 17), MapLogic.tileXY(32.9, -96.9, 17))
        assertEquals(1.0, MapLogic.radiusFrac(500.0, 160), 0.001) // pinned to edge
        assertTrue(MapLogic.beyondRange(500.0, 160)); assertFalse(MapLogic.beyondRange(50.0, 160))
        assertEquals("hybrid/17/1/2", MapLogic.tileKey("hybrid", 17, 2, 1))
        val near = MapLogic.nearest(listOf(
            Signal("a", Source.WIFI, "far", "", -95),
            Signal("b", Source.WIFI, "near", "", -40)), 1)
        assertEquals("near", near[0].label)
    }
    @Test fun pentestVerdictFilterMine() {
        val crit = PentestLogic.portFinding("192.168.4.23", OpenPort(5555, "ADB"))!!
        val info = PentestLogic.portFinding("192.168.4.1", OpenPort(443, "HTTPS"))!!
        assertTrue(PentestLogic.verdict(listOf(crit)).startsWith("ACT NOW"))
        assertTrue(PentestLogic.verdict(emptyList()).startsWith("Clean run"))
        assertTrue(PentestLogic.countsLine(listOf(crit, info)).contains("CRITICAL 1"))
        assertEquals(listOf(crit), PentestLogic.filterFindings(listOf(crit, info), "", Severity.HIGH.rank))
        assertEquals(listOf(crit), PentestLogic.filterFindings(listOf(crit, info), "adb", null))
        assertEquals(2, PentestLogic.filterFindings(listOf(crit, info), "", null).size)
        val approved = ApprovedSet(ips = setOf("192.168.4.23"), ssids = setOf("Henson"))
        assertTrue(PentestLogic.isMineTarget("192.168.4.23", approved))
        assertTrue(PentestLogic.isMineTarget("Henson", approved))
        assertFalse(PentestLogic.isMineTarget("192.168.4.99", approved))
        // approved/mine still produces findings (label only, never suppressed)
        assertNotNull(PentestLogic.portFinding("192.168.4.23", OpenPort(5555, "ADB")))
        assertEquals(0.25, PentestLogic.progress(1, 1.0), 0.001)
        assertEquals(1.0, PentestLogic.progress(4, 1.0), 0.001)
        assertEquals(0.0, PentestLogic.progress(1, 0.0), 0.001)
    }

    @Test fun bleExportJson() {
        val j = BleExportLogic.toJson(listOf(
            BleDevice("TV \"remote\"", "AA:BB:CC:DD:EE:FF", -55, "HID keyboard/mouse",
                listOf("00001812-0000-1000-8000-00805f9b34fb"), "004c:0215", -59, true, true, 123L),
            BleDevice("beacon", "11:22:33:44:55:66", -90, "BLE peripheral")), "ok: 2 devices")
        assertTrue(j.contains("\"source\":\"secmon-ble\"")); assertTrue(j.contains("\"count\":2"))
        assertTrue(j.contains("TV \\\"remote\\\"")); assertTrue(j.contains("\"rssi\":-55"))
        assertTrue(j.indexOf("AA:BB") < j.indexOf("11:22")) // strongest first
        assertEquals("HID keyboard/mouse", BleExportLogic.kindOf(listOf("00001812-x"), "", false))
        assertEquals("Apple device/beacon", BleExportLogic.kindOf(emptyList(), "004c:0215", false))
    }
    @Test fun tagClassifyAndBeacon() {
        assertTrue(TagLogic.classify(listOf("0000feaa-x"), "").isTag)
        assertEquals("iBeacon tag", TagLogic.classify(emptyList(), "004c:0215aabb").kind)
        assertTrue(TagLogic.classify(emptyList(), "004c:120100").kind.contains("FindMy"))
        assertFalse(TagLogic.classify(listOf("00001812-x"), "").isTag)
        assertFalse(TagLogic.classify(listOf("0000fd6f-x"), "").isTag)
        assertEquals("MIFARE Ultralight/NTAG tag",
            TagLogic.nfcKind(listOf("android.nfc.tech.MifareUltralight")))
        assertEquals("04…c3", TagLogic.maskUid("04a1b2c3"))
        assertTrue(TagLogic.beaconJson(true, "broadcasting").contains("CORE-SAMSUNG"))
        val lines = TagLogic.hubLines(listOf(BleDevice("t", "AA:BB", -60,
            tagKind = "iBeacon tag")), true, "NDEF tag uid=04…c3")
        assertEquals(3, lines.size); assertTrue(lines[0].startsWith("CORE-TAG"))
    }

    @Test fun companionNoAdb418() {
        assertEquals(0f, CompanionLogic.clamp01(-1.0)); assertEquals(1f, CompanionLogic.clamp01(2.0))
        assertEquals(720 to 1600, CompanionLogic.scaled(1080, 2400))
        assertEquals(800 to 600, CompanionLogic.scaled(800, 600))
        assertEquals(0 to 0, CompanionLogic.scaled(0, 10))
        assertTrue(CompanionLogic.durationMs("tap") > 0)
        assertTrue(CompanionLogic.durationMs("longpress") > CompanionLogic.durationMs("tap"))
        assertEquals(0L, CompanionLogic.durationMs("shell"))
        assertTrue(CompanionLogic.globalAction("back") >= 0)
        assertEquals(-1, CompanionLogic.globalAction("copy"))
        assertTrue(CompanionLogic.nodeAction("copy") >= 0)
        assertEquals(-1, CompanionLogic.nodeAction("rm"))
        assertTrue(CompanionLogic.validCode("123456"))
        assertFalse(CompanionLogic.validCode("12345")); assertFalse(CompanionLogic.validCode("abcdef"))
        assertTrue(CompanionLogic.BASE.startsWith("http://127.0.0.1:"))
    }
}
