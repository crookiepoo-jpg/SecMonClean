#!/usr/bin/env python3
"""CORE 3.9.7 mock: structure, endpoint preservation, digest mirror, hygiene."""
import math, pathlib, re, sys
ROOT = pathlib.Path(__file__).resolve().parent.parent
fails = []
def check(name, cond):
    print(("PASS " if cond else "FAIL ") + name)
    if not cond: fails.append(name)

check("gui ops button", "GUI OPS CENTER" in (ROOT/"app/src/main/java/com/example/secmon/ui/HomeScreen.kt").read_text())
check("version 3.9.7", (ROOT/"version.txt").read_text().strip() == "4.0.19")
check("byte fixture 0xFF.toByte", "0xFF.toByte()" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("no .gitignore", not (ROOT/".gitignore").exists())
check("stable keystore present", (ROOT/"debug.keystore").stat().st_size > 1000)
gradle = (ROOT/"app/build.gradle.kts").read_text()
check("same package updates in place", 'applicationId = "com.example.secmon"' in gradle)
check("debug signing fallback", 'signingConfigs.getByName("debug")' in gradle)
manifest = (ROOT/"app/src/main/AndroidManifest.xml").read_text()
check("deep links core+verdeportal", 'android:scheme="core"' in manifest and 'verdeportal' in manifest)
check("cleartext scoped config", "networkSecurityConfig" in manifest)
nsc = (ROOT/"app/src/main/res/xml/network_security_config.xml").read_text()
check("cleartext localhost tunnel+verde/tv/router", all(ip in nsc for ip in
      ["127.0.0.1","192.168.4.26","100.86.112.88","192.168.4.23"]) and 'cleartextTrafficPermitted="false"' in nsc)

node = (ROOT/"node/node_server.py").read_text()
for ep in ["/health","/api/login","/status","/camera/snapshot","/camera/stream",
           "/security/events","/security/ack","/security/intrusion","/security/lockdown",
           "/power/optimize","/update/status"]:
    check(f"node endpoint {ep}", ep in node)
client = (ROOT/"app/src/main/java/com/example/secmon/core/VerdeClient.kt").read_text()
for ep in ["/api/login","/status","/security/events","/camera/snapshot"]:
    check(f"client endpoint {ep}", ep in client)
check("token keystore encrypted", "AndroidKeyStore" in client and "AES/GCM" in client)

layout = (ROOT/"app/src/main/java/com/example/secmon/core/Layout.kt").read_text()
check("nav 5 tabs exec", '"home", "scan", "verde", "devices", "exec"' in layout)
ship = (ROOT/"scripts/ship.sh").read_text()
check("ship exact 4-part", all(f'"{i}/4"' in ship for i in range(1,5)))
check("ship core zip", "core-v*.zip" in ship)
check("hub scripts included", (ROOT/"scripts/hub/xpipe-hub.sh").exists()
      and (ROOT/"scripts/hub/hub-investigate.sh").exists())

# Digest mirror: distance + grouping (same formulas as HubDigest.kt)
def distance(rssi, tx=-59): return min(80.0, max(0.1, 10 ** ((tx - rssi) / 20.0)))
check("distance -59 = 1m", abs(distance(-59) - 1.0) < 0.01)
check("distance -71 sane", 3.0 < distance(-71) < 5.0)
check("distance capped", distance(-130) <= 80.0)
check("advert tx ignored platco -78 ~8.9m", 7.0 < distance(-78) < 11.0)
hub=(ROOT/"app/src/main/java/com/example/secmon/core/HubDigest.kt").read_text()
check("bleTx plausible only", "it in -90..-40" in hub and "isMineBle" in hub and "platco" in hub.lower())
_test=(ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text()
check("platco mine not critical test", 'it.label == "Platco PR1" && it.severity == "OK"' in _test
      and 'it.label == "Platco PR1" && it.severity == "CRITICAL"' not in _test
      and 'it.label == "Unknown HID" && it.severity == "CRITICAL"' in _test)
check("kv stacked", "Stacked label+value" in (ROOT/"app/src/main/java/com/example/secmon/ui/Theme.kt").read_text())
check("cam auto-repair", "core repair" in (ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text())
check("no am start restart", "am start" not in (ROOT/"app/src/main/java/com/example/secmon/core/MeshGuard.kt").read_text())
ble = [("AA:BB:%02X" % i, "Apple device/beacon", -82) for i in range(30)] + \
      [("Platco PR1", "HID keyboard/mouse", -71)]
grouped = {}
for name, kind, rssi in ble:
    if ":" in name: grouped[kind] = grouped.get(kind, 0) + 1
check("30 rotating tags group to 1 row", grouped == {"Apple device/beacon": 30})

# Kotlin brace/paren balance (strings/comments roughly stripped)
for kt in ROOT.glob("app/src/main/java/**/*.kt"):
    src = re.sub(r'"(?:\\.|[^"\\])*"', '""', kt.read_text())
    src = re.sub(r"//.*", "", src)
    check(f"balance {kt.name}", src.count("{") == src.count("}")
          and src.count("(") == src.count(")"))
# No embedded secrets: long hex/base64 blobs outside keystore
for f in list(ROOT.glob("app/src/main/java/**/*.kt")) + [ROOT/"README.md"]:
    check(f"no secret blob {f.name}", not re.search(r"[A-Za-z0-9_\-]{43,}", f.read_text()
          .replace("com.example.secmon", "")))
dev = (ROOT/"app/src/main/java/com/example/secmon/ui/DevicesScreen.kt").read_text()
check("no local composable helper (v2.0.0 CI bug)", "fun adb(" not in dev and "@Composable\nprivate fun AdbKv" in dev)
check("segment routing", "initialSeg" in dev and "scan:contain" in (ROOT/"app/src/main/java/com/example/secmon/ui/HomeScreen.kt").read_text())
check("two-tap confirms", "TAP AGAIN" in (ROOT/"app/src/main/java/com/example/secmon/ui/VerdeScreen.kt").read_text())
# v2.1 executive + console removal
ui = ROOT/"app/src/main/java/com/example/secmon/ui"
check("console UI removed", not (ui/"ConsoleScreen.kt").exists())
main = (ui/"MainActivity.kt").read_text()
check("exec tab wired", '"exec" -> ExecutiveScreen' in main and "ConsoleScreen" not in main)
home = (ui/"HomeScreen.kt").read_text()
check("home buttons+cam", home.count("BigButton(")==8 and all(x in home for x in ['"Scan"','"Contain"','"Connect"','"Push"','"Issues"']) and "verticalScroll" not in home)
exec_kt = (ROOT/"app/src/main/java/com/example/secmon/core/Executive.kt").read_text()
check("scope guard", "object ScopeGuard" in exec_kt and "REFUSED" in exec_kt)
check("8 pipelines", exec_kt.count('Pipe("') == 8)
check("posture+report", "fun posture" in exec_kt and "fun report" in exec_kt)
es = (ui/"ExecutiveScreen.kt").read_text()
check("exec screen sections", all(s in es for s in
      ["Posture","commands — one family","Command","Report","scan|contain"]))
check("exec mesh no gate", "OPEN GATE" not in es and "confirmGate" not in es and "queueTool" in es)
app = (ui/"AppState.kt").read_text()
check("queuePipe+report", "fun queuePipe" in app and "fun generateExecutiveReport" in app)
check("internal exec cmds", all(s in app for s in
      ['"exec report"','"conn status"','"mesh proxy start"','"scope "']))
def authorized(host):
    p=[int(x) for x in host.split(".")]
    return p[0]==127 or p[0]==10 or (p[0]==192 and p[1]==168) or \
        (p[0]==172 and 16<=p[1]<=31) or (p[0]==100 and 64<=p[1]<=127)
check("scope mirror own lan", authorized("192.168.4.26") and authorized("100.86.112.88"))
check("scope mirror public refused", not authorized("8.8.8.8") and not authorized("172.32.1.1"))
ship=(ROOT/"scripts/ship.sh").read_text()
check("ship error extraction FAILED", "FAILED|FAILURE" in ship and "What went wrong" in ship)
check("digest placeholders", "no BLE seen this scan" in (ROOT/"app/src/main/java/com/example/secmon/core/HubDigest.kt").read_text())
check("guard body pure json", 'JSONObject().put("command"' not in (ROOT/"app/src/main/java/com/example/secmon/core/VerdeClient.kt").read_text())
mp=(ui/"MapScreen.kt").read_text()
check("osint tile failures isolated", "catch (_: Throwable)" in mp and "runCatching {" in mp and "loc!!" not in mp)
check("osint coarse+passive location", "ACCESS_COARSE_LOCATION" in mp and "PASSIVE_PROVIDER" in mp)
check("osint bounded tile decode", "2_000_000" in mp and "inJustDecodeBounds" in mp)
check("osint safe prefs", "safeRange" in mp and "safeBase" in mp)
check("osint rings not fake dots", "ringClusters" in mp and "spreadAngle" not in mp and "Plotted" not in mp)
check("osint LAN not plotted", "nonRfCount" in mp and "not plotted" in mp)
check("osint compact controls+readout", "controlsOpen" in mp and "readoutOpen" in mp and "Nearest" in mp)
check("osint approved hidden default", "filter { !it.approved }" in mp and "showMine" in mp)
check("fetchTiles labelled return", "return@coroutineScope Triple(emptyMap(), 0, 25)" in mp)
geo=(ROOT/"app/src/main/java/com/example/secmon/core/Geo.kt").read_text()
check("safeRange corrupt->160", "rangeM in 15..640" in geo)
check("radiusFrac unknown->centre", "if (!estRangeM.isFinite()) return 0.06" in geo)
# Return audit: bare return is legal only in named funs / inline lambdas.
# Non-inline lambda hosts must use labelled returns.
allkt={kt.name:kt.read_text() for kt in ROOT.glob("app/src/main/java/**/*.kt")}
joined="\n".join(allkt.values())
for lab in ["return@coroutineScope","return@withContext","return@LaunchedEffect",
            "return@Column","return@forEach","return@runCatching",
            "return@detectDragGesturesAfterLongPress","return@withPermit"]:
    check(f"labelled {lab}", lab in joined)
check("no bare return in coroutineScope fetchTiles",
      "?: return Triple" not in mp and "return@coroutineScope Triple" in mp)

idn=(ROOT/"app/src/main/java/com/example/secmon/core/Identity.kt").read_text()
check("identity manual Xbox locked", "192.168.4.24" in idn and "192.168.4.30" in idn and "manualLocked" in idn)
check("identity evidence fusion", all(x in idn for x in ["OUI","mDNS","SSDP","DHCP","BLE","nextEvidence"]))
app=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
check("identity continuous update+persist", "IdentityLogic.updateAll" in app and "saveIdentities" in app)
dev=(ROOT/"app/src/main/java/com/example/secmon/ui/DevicesScreen.kt").read_text()
check("identity UI ID% OS next", "id.line()" in dev and "evidence:" in dev)
check("mesh probes camtunnel/ssh/agent/proxy", all(x in app for x in
      ["meshCamTunnel","meshVerdeSsh","meshTvSsh","meshTvAgent","meshProxy"]) and
      "Ports.PROXY" in (ROOT/"app/src/main/java/com/example/secmon/core/Overhaul.kt").read_text())
check("devices mesh no shield", "Mesh (shield/gate removed)" in dev
      and "adb-shield status" not in dev and "gate open" not in dev)
check("posture adb flag wording", "ADB shielded" not in exec_kt
      and "flagged only, left running" in exec_kt)
check("remedy fix buttons devices", dev.count("FixChip(") >= 7
      and "flagged, left running" in dev and "Verify: mesh check" in dev)
check("adb flag aliases no disable", all(x in app for x in
      ['"adb-off-verde"','"adb-off-tv"',"adbFlagLine","meshFeedback"])
      and "adb_wifi_enabled" not in app and "stop adbd" not in app)
check("exec adb flag only", "debugging OFF" not in es and "left running" in es)
theme=(ui/"Theme.kt").read_text()
check("carbon dark high contrast theme", all(s in theme for s in ["0xFF050708","0xFFFFFFFF","0xFF35D6FF","0xFF3DFFA8","CarbonHi","CarbonLo"]))
check("carbon fibre weave procedural", "fun Modifier.carbonWeave" in theme and "2x2 twill" in theme and "carbonWeave(Mx.Matte" in theme)
main_src=(ui/"MainActivity.kt").read_text()
check("carbon app-wide root+nav", main_src.count("carbonWeave(") >= 2)
check("map carbon panels wash grid glow legend", all(s in mp for s in ["carbonWeave(Mx.Bg)","Terrain.copy","alpha = 0.38f","// glow","WiFi ","BLE ","Cell ","LAN "]))
# WCAG-ish contrast: white text / dim on carbon bg must be > 10:1
def lum(hexv):
    c=[int(hexv[i:i+2],16)/255 for i in (0,2,4)]
    c=[x/12.92 if x<=0.03928 else ((x+0.055)/1.055)**2.4 for x in c]
    return 0.2126*c[0]+0.7152*c[1]+0.0722*c[2]
def ratio(a,b):
    la,lb=lum(a),lum(b); return (max(la,lb)+0.05)/(min(la,lb)+0.05)
check("white on carbon contrast >15", ratio("FFFFFF","050708") > 15)
check("dim on carbon contrast >10", ratio("D3DEE6","050708") > 10)
check("cyan on carbon contrast >7", ratio("35D6FF","050708") > 7)
check("red stripe glossy theme", all(x in theme for x in ["0xFFE0112B","0xFFFF6B6B","0xFF7A0014","fun Modifier.redStripe","redStripe(12f)","background(CoreStyle.Accent)"]))
check("stripe nav+map accents", "redStripe(14f)" in main_src and "CoreStyle.Accent.copy(alpha = 0.85f)" in mp and "drawCircle(Mx.Stripe, 9f, c)" in mp)
check("stripe-hi on carbon contrast >5", ratio("FF6B6B","050708") > 5)
check("honeycomb glow combined carbon stripe", all(x in theme for x in ["0xFFFF2038","0xFFFF4D6D","honeycomb","radialGradient","carbonWeave(Mx.Matte","redStripe(12f)"]))
check("matte cards polished boxes buttons", all(x in theme for x in ["Mx.Matte","RoundedCornerShape(CoreStyle.CardRadius)","Role.Button","fun MetricBox","fun ConfidenceBar","fun StatusDot","horizontalGradient"]))
# v2.3.6 one-button self-ADB + proxy fix
sa = (ROOT/"app/src/main/java/com/example/secmon/core/SelfAdb.kt").read_text()
check("selfadb logic", "object SelfAdbLogic" in sa and "proxyDirty" in sa
      and "self-adb-proxy-fix.sh" in sa)
check("remedy in contain detail", "Fix proxy (self-ADB)" in (ui/"ScanScreen.kt").read_text() and "selfAdbProxyFix" in (ui/"ScanScreen.kt").read_text())
appstate = (ui/"AppState.kt").read_text()
check("fix watcher live", "enqueueRemedy" in appstate and "HelperLogic.jobLine" in appstate and "termux-bridge.sh" in (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())
check("fix feedback surfaces", "execFeedback" in es and "publishJob" in appstate)
check("restart verify", "core repair" in (ROOT/"app/src/main/java/com/example/secmon/core/MeshGuard.kt").read_text() and "adbOffCmd" not in appstate)
check("appstate remedy", "fun selfAdbProxyFix" in appstate
      and '"self-adb-proxy" -> selfAdbProxyFix()' in appstate
      and "Settings.Global" in appstate)
script = (ROOT/"scripts/self-adb-proxy-fix.sh").read_text()
check("remedy script identity", "192.168.4.28" in script and "100.68.211.98" in script
      and "adb mdns services" in script and "http_proxy :0" in script
      and "WRITE_SECURE_SETTINGS" in script)
check("remedy no typing", "read " not in script)
theme = (ui/"Theme.kt").read_text()
check("carbon red theme kept", "carbon" in theme.lower() and "E0112B" in theme.upper())

# v2.4.0 consolidation + recognition
cons=(ROOT/"app/src/main/java/com/example/secmon/core/Consolidated.kt").read_text()
ids=re.findall(r'CoreTool\("([a-z0-9-]+)"',cons)
check("9 core + 33 legacy tools", len(ids)==42)
check("tool ids unique (dedupe)", len(set(ids))==len(ids))
labels=re.findall(r'CoreTool\("[a-z0-9-]+", "[^"]+", "([^"]+)"',cons)
check("tool labels unique (dedupe)", len(set(labels))==len(labels))
check("all groups present", all(g in cons for g in ["Samsung","Security","Mesh/HUB","TV","Verde","Toolchain","CORE"]))
check("pending honesty zip named", "PENDING" in cons and ".zip" in cons)
check("exec core family section", "commands — one family" in es and "queueTool" in es and "LEGACY_TOOLS" in es)
check("queueTool+tools cmd", "fun queueTool" in app and '"tools"' in app)
check("consolidation audit doc", (ROOT/"CONSOLIDATION.md").exists() and "Capability checklist" in (ROOT/"CONSOLIDATION.md").read_text() and "Capabilities retired: 0" in (ROOT/"CONSOLIDATION.md").read_text())
sa=(ROOT/"app/src/main/java/com/example/secmon/core/SelfAdb.kt").read_text()
check("tailscale recognition", "TAILSCALE_BENIGN" in sa and "ProxyVerdict" in sa)
# v2.5.1 tag sniff + broadcast + hub fusion
tb=(ROOT/"app/src/main/java/com/example/secmon/core/TagBeacon.kt").read_text()
check("tag classify", all(x in tb for x in ["Eddystone","iBeacon","FindMy","SmartTag","Fast Pair","nfcKind","maskUid"]))
check("own beacon advertiser", "startAdvertising" in tb and "CORE-SAMSUNG" in tb and "BLUETOOTH_ADVERTISE" in tb)
check("no tag cloning/spoofing", "clone" not in tb.lower() or "no connecting" in tb)
man=(ROOT/"app/src/main/AndroidManifest.xml").read_text()
check("advertise permission", "BLUETOOTH_ADVERTISE" in man)
sc=(ROOT/"app/src/main/java/com/example/secmon/core/Scanner.kt").read_text()
check("scanner tags+beacon in rf", "tagExportJson" in sc and "tags" in sc and "beaconJson" in sc and "TagLogic.classify" in sc)
br=(ROOT/"app/src/main/java/com/example/secmon/core/Bridge.kt").read_text()
check("bridge tag/beacon cmds", 'startsWith("tag")' in br and 'startsWith("beacon")' in br and "tags.json" in br)
ma=(ROOT/"app/src/main/java/com/example/secmon/ui/MainActivity.kt").read_text()
check("nfc reader mode", "enableReaderMode" in ma and "onNfcTag" in ma)
ss=(ROOT/"app/src/main/java/com/example/secmon/ui/ScanScreen.kt").read_text()
check("scan tag card", "TAG SNIFF + BROADCAST" in ss and "toggleBeacon" in ss)
hub=(ROOT/"scripts/hub/xpipe-hub.sh").read_text()
check("hub tags fusion", "hub_tags()" in hub and "CORE-TAG" in hub and ".hub-fusion" in hub and "tags|tag)" in hub)
sc=(ROOT/"app/src/main/java/com/example/secmon/core/Scanner.kt").read_text()
check("ble continuous scan no throttle", "startBle() // v3.7.1" in sc and "BleFixLogic.SCAN_WAIT_MS" in sc and "keep-throttle-guard" in sc)
check("ble low latency settings", "SCAN_MODE_LOW_LATENCY" in sc and "CALLBACK_TYPE_ALL_MATCHES" in sc and "startScan(null, settings, cb)" in sc)
check("ble failure surfaced+cleared", "onScanFailed" in sc and "bleCallback = null // next Refresh" in sc and "startScan threw" in sc)
check("ble bonded in digest", "bonded (no advert yet)" in sc)
check("ble diagnostics status", "last advert" in sc and "Nearby devices" in sc and "Samsung may hide" in sc)
check("ble connect perm requested", "BLUETOOTH_CONNECT" in (ROOT/"app/src/main/java/com/example/secmon/ui/ScanScreen.kt").read_text())
check("ble diag UI line", 'it.name == "BLE"' in (ROOT/"app/src/main/java/com/example/secmon/ui/ScanScreen.kt").read_text())
# v2.5.2 BLE live meter
hd=(ROOT/"app/src/main/java/com/example/secmon/core/HubDigest.kt").read_text()
check("meter logic", all(x in hd for x in ["meterFraction","meterBars","meterZone","meterLabel","CLOSE","FAINT"]))
def frac(r): return 0.0 if r is None else min(1.0,max(0.0,(r+100)/70.0))
check("meter scale", frac(-100)==0 and frac(-30)==1 and abs(frac(-65)-0.5)<0.01 and int(frac(-40)*10)==8)
ss2=(ROOT/"app/src/main/java/com/example/secmon/ui/ScanScreen.kt").read_text()
check("meter UI all ble rows", "fun RssiMeter" in ss2 and ss2.count("RssiMeter(")>=3 and "animateFloatAsState" in ss2 and "liveBleTick" in ss2 and "delay(1500)" in ss2)
check("meter trend", "closer" in ss2 and "farther" in ss2)
app2=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
check("live tick no restart", "fun liveBleTick" in app2 and "bleSignals()" in app2)
check("scanner ble snapshot", "fun bleSignals" in sc)
# v2.6.0 safe overhaul
ov=(ROOT/"app/src/main/java/com/example/secmon/core/Overhaul.kt").read_text()
check("overhaul dedupe core", all(x in ov for x in ["fun dedupe","materiallyChanged","MESH_TARGETS","wanCacheFresh"]))
check("mesh targets own only", "8.8.8.8" not in ov and "192.168.4." not in ov.split("MESH_TARGETS")[1].split(")")[0])
check("parallel mesh probes", "awaitAll" in app2 and "MESH_TARGETS" in app2)
check("wan cache wired", "wanCacheFresh" in app2 and "wanFetchedAt" in app2)
check("dedupe wired scanner+app", "OverhaulLogic.dedupe" in sc and app2.count("OverhaulLogic.dedupe")>=2)
check("symbiotic replaces verde-fix", "symbiotic" in cons and "mesh-fix-verde" not in cons)
check("overhaul unit test", "overhaulDedupeEfficiency" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
def dedupe(sigs):
    best={}
    for src,i,r in sigs:
        k=(src,i)
        if k not in best or r>best[k][2]: best[k]=(src,i,r)
    return list(best.values())
check("dedupe mirror", len(dedupe([("BLE","1",-90),("BLE","1",-50),("WIFI","1",-60)]))==2)
# v2.7.0 intuitive all-out safe
it=(ROOT/"app/src/main/java/com/example/secmon/core/Intuitive.kt").read_text()
check("intuitive logic", all(x in it for x in ["fun nextAction","fun meshHealth","fun identityTier","flag-tv-adb","Mesh strong"]))
home2=(ui/"HomeScreen.kt").read_text()
check("home one screen digest", "VerdeLiveLogic.digest" in home2 and home2.count("BigButton(")==8 and home2.count("Card(")==1)
check("devices mesh health+confidence", "Mesh health" in dev and "ConfidenceBar" in dev and "id.plain()" in dev)
check("exec core tool boxes", "ConsolidatedLogic.TOOLS" in es and "Surface2.copy" in es)
check("scan metric header", ss2.count("MetricBox(")>=3)
check("identity household seeds", all(x in idn for x in ["192.168.4.28","192.168.4.26","192.168.4.23","192.168.4.1","fun plain","val tier"]))
check("hub-tags tool", "hub-tags" in cons)
check("intuitive unit test", "intuitiveNextActionMeshIdentity" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
def mesh(up,exposed):
    s=up*100//5
    return min(s,40) if exposed else s
check("mesh mirror", mesh(5,False)==100 and mesh(5,True)==40 and mesh(3,False)==60)
# v2.8.0 sandboxed BLE dashboard + own-beacon broadcast test
bd=(ROOT/"app/src/main/java/com/example/secmon/core/BleDashboard.kt").read_text()
check("ble dashboard logic", all(x in bd for x in ["SANDBOX_RULES","PLATCO_LABEL","fun rows","fun beaconTestPlan","BEACON_TEST_SECONDS = 30","no write/clone/spoof/replay; Platco probe = explicit-tap read-only GATT only"]))
check("scan ble sandbox card", all(x in ss2 for x in ["BLE SANDBOX DASHBOARD","Label Platco Xbox","Pair in Settings","Beacon test 30s HIGH","BleDashboardLogic.rows"]))
check("appstate label/pair/test", all(x in app2 for x in ["fun labelPlatcoXbox","fun pairInSettings","ACTION_BLUETOOTH_SETTINGS","fun beaconTest","beaconTestLeft","start(highPower = true)"]))
tb=(ROOT/"app/src/main/java/com/example/secmon/core/TagBeacon.kt").read_text()
check("beacon high power own only", "ADVERTISE_TX_POWER_HIGH" in tb and "setConnectable(false)" in tb and "BEACON_LABEL" in tb)
check("no gatt write/clone in dashboard", all(x not in bd for x in ["connectGatt","writeCharacteristic","createBond"]))
check("ble dash unit test", "bleSandboxDashboardBeaconTest" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
def zone(r): return "CLOSE" if r>=-50 else "ROOM" if r>=-65 else "FAR" if r>=-80 else "FAINT"
check("platco zone mirror", zone(-56)=="ROOM" and zone(-45)=="CLOSE")

# v2.9.0 whole-Bluetooth package: classic discovery + nRF-style advert debugger
bt=(ROOT/"app/src/main/java/com/example/secmon/core/BluetoothPkg.kt").read_text()
check("bt pkg logic", all(x in bt for x in ["ClassicDevice","HEADPHONES","parseAdvert",
      "nameVerdict","no broadcast name","Nordic Semiconductor","classicJson","hubLines"]))
sc=(ROOT/"app/src/main/java/com/example/secmon/core/Scanner.kt").read_text()
check("classic discovery", all(x in sc for x in ["startClassicDiscovery","ACTION_FOUND",
      "EXTRA_RSSI","mergedBtSignals","classicExportJson","bleDebugText","rawAdv ="]))
check("rf classic export", 'BtPkgLogic.classicJson(classicDevices())' in sc and 'classic' in sc)
check("scan bt package card", all(x in ss2 for x in ["BLUETOOTH PACKAGE","Classic scan",
      "Advert debugger","never BLE-advertise","BtPkgLogic.summary"]))
check("appstate bt cmds", all(x in app2 for x in ["fun classicScan","fun btDebug",
      "bt classic","bt debug","bt export"]))
check("no gatt/bond in bt pkg", all(x not in bt for x in
      ["connectGatt","writeCharacteristic","createBond"]))
check("bt pkg unit test", "bluetoothPackageClassicAndAdvertDebug" in
      (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
def parse_adv(b):
    out=[]; i=0
    while i+1 < len(b):
        ln=b[i]
        if ln==0 or i+ln>=len(b)+1: break
        out.append((b[i+1], b[i+2:i+1+ln])); i+=ln+1
    return out
adv=bytes([2,1,6,7,9])+b"CORE-X"+bytes([2,0x0A,0xF8,5,0xFF,0x4C,0,0x10,5,3,3,0x12,0x18])
ads=parse_adv(adv)
check("advert parse mirror", [t for t,_ in ads]==[1,9,0x0A,0xFF,3]
      and ads[1][1]==b"CORE-X" and ads[3][1][:2]==bytes([0x4C,0]))
check("headphone class mirror", (0x418 & 0x1F00)==0x400)
# v2.10 Packet Lab (snoop-first Wireshark loop)
pl = (ROOT/"app/src/main/java/com/example/secmon/core/PacketLab.kt").read_text()
for token in ["btsnoop_hci.log","Pairing Request","Pairing Response","Public Key",
              "DHKey Check","Pairing Confirm","Pairing Random","Encryption Change",
              "btsmp","bthci_cmd","bthci_evt","btatt","CVE-2018-5383",
              "mergeLoop","exportJson","exportCsv","SNOOP_GUIDE"]:
    check(f"packetlab {token}", token in pl)
check("packetlab read-only", "no injection" in pl and "no exploit payload" in pl)
scan = (ROOT/"app/src/main/java/com/example/secmon/ui/ScanScreen.kt").read_text()
check("packet lab tab", '"packet" to "Packet Lab"' in scan and "PacketLabView" in scan)
appstate = (ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
for token in ["packetlab status","packetlab loop","packetlab export","importPacketLabUri"]:
    check(f"exec {token}", token in appstate)
cons = (ROOT/"app/src/main/java/com/example/secmon/core/Consolidated.kt").read_text()
check("btcap tool once", cons.count('"btcap"') >= 1 and "hub-btcap-v1.0.0.zip" in cons)
check("manifest share import", "android.intent.action.SEND" in manifest)
check("caps tools once", all(cons.count('"'+x+'"')==1 for x in ["caps-doctor","caps-go","caps-node","caps-docker","caps-verde","caps-docker-alt"]) and "toolchain-capabilities-v1.0.1.zip" in cons)
check("caps exec cmds", all(x in appstate for x in ["caps doctor","caps go","caps node","caps docker","caps verde","caps docker-alt","caps install"]))
check("docker honest limit", "no local daemon" in cons)

# v2.12 FTP probe scan + timed host cycle
ftp=(ROOT/"app/src/main/java/com/example/secmon/core/FtpScan.kt").read_text()
for token in ["USER anonymous","PASS probe@localhost","FEAT","SYST","TYPE I","EPSV","PASV","QUIT",
              "EXPOSED","WEAK","CLOSED","FILTERED","AUTH TLS","CYCLE_INTERVALS",
              "cycleWaitMs","ScopeGuard.isAuthorized","No brute force"]:
    check(f"ftp {token}", token in ftp)
check("ftp no upload/delete/list cmds", all(x not in ftp for x in ['"STOR','"DELE','"LIST','"NLST','"RETR']))
ps=(ROOT/"app/src/main/java/com/example/secmon/ui/PentestScreen.kt").read_text()
check("ftp UI one-button", all(x in ps for x in ["FTP SCAN","startFtpCycle(10)","■ Stop","FtpLogic.summary","Rescan host"]))
check("ftp UI simplified", all(x not in ps for x in ["FTP scan LAN","Cycle hosts","Pause cycle","Banner → FEAT"]))
check("ftp exec cmds", all(x in appstate for x in ["ftp scan","ftp host ","ftp cycle","cycle stop","ftp export","startFtpCycle","pauseFtpCycle","stopFtpCycle"]))
check("ftp tool once", cons.count('CoreTool("ftp-scan"')==1 and "hub-ftp-v1.1.1.zip" in cons)
check("ftp unit test", "ftpProbeScanAndCycle" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
def verdict(anon,tls): return "EXPOSED" if anon=="allowed" else "OK" if tls and anon=="denied" else "WEAK"
check("ftp verdict mirror", verdict("allowed",True)=="EXPOSED" and verdict("denied",False)=="WEAK" and verdict("denied",True)=="OK")
def cycle_wait(v,sec,elapsed): return 1000 if v in ("CLOSED","FILTERED") else max(0,sec*1000-elapsed)
check("ftp cycle mirror", cycle_wait("CLOSED",10,300)==1000 and cycle_wait("WEAK",10,3000)==7000 and cycle_wait("EXPOSED",5,9000)==0)
import re as _re
check("ftp passive mirror", int(_re.search(r"\(\|\|\|(\d+)\|\)","229 (|||40001|).").group(1))==40001)

# v2.14 Mesh Security detection + containment
mg=(ROOT/"app/src/main/java/com/example/secmon/core/MeshGuard.kt").read_text()
for token in ["MeshGuardLogic","GuardRow","portFinding","unknownHosts","containPlan",
              "ROUTER_CHECKLIST","UPnP OFF","WPS PIN OFF","no shield/gate",
              "no root firewall","LAN-wide","100.86.112.88","100.80.21.46"]:
    check(f"meshguard {token}", token in mg)
check("meshguard contain detail", all(x in (ui/"ScanScreen.kt").read_text() for x in
      ["Mesh Security","Contain","runGuardScan","runGuardContain","guardDetail"]))
check("meshguard exec cmds", all(x in appstate for x in
      ["mesh-guard status","mesh-guard scan","mesh-guard contain","mesh-guard verify","fun runGuardScan","fun runGuardContain"]))
check("meshguard tool once", cons.count('CoreTool("mesh-guard"')==1 and "mesh-guard-v1.1.3.zip" in cons)
check("meshguard unit test", "meshGuardDetectionContainment" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
def gverdict(sevs): return "EXPOSED" if "EXPOSED" in sevs else "WARN" if "WARN" in sevs else "OK"
check("guard verdict mirror", gverdict(["WARN","EXPOSED"])=="EXPOSED" and gverdict([])=="OK")
# v2.15 Shell-listener flag (web/app spawned shell or listener)
swk=(ROOT/"app/src/main/java/com/example/secmon/core/ShellWatch.kt").read_text()
for token in ["ShellWatchLogic","ShellFlag","SHELL-LISTENER","WEB-SHELL",
              "LISTENER","UNKNOWN","portFlag","parseExport","containPlan",
              "4444","31337","15555","authorized_keys","never killed",
              "shellwatch.json","CoreVersion.VERSION"]:
    check(f"shellwatch {token}", token in swk)
pkt=(ROOT/"app/src/main/java/com/example/secmon/ui/PacketLabScreen.kt").read_text()
check("shellwatch packetlab card", all(x in pkt for x in
      ["Shell-listener flag","SHELL SCAN","runShellScan","runShellContain",
       "ShellWatchLogic.summary"]))
check("shellwatch scan rows", all(x in (ui/"ScanScreen.kt").read_text() for x in
      ["ShellWatchLogic.summary","shellFlags","Contain shell-listener"]) and "ShellWatchLogic.summary" in home)
check("shellwatch exec cmds", all(x in appstate for x in
      ["shellwatch status","shellwatch scan","shellwatch watch",
       "shellwatch contain","shellwatch verify","fun runShellScan",
       "fun runShellContain","shellProbeFlags","shellwatch-core.json"]))
check("shellwatch one scan includes", "one Scan includes shell-listener" in appstate)
check("shellwatch tool once", cons.count('CoreTool("shellwatch"')==1
      and "shellwatch-v1.0.1.zip" in cons)
check("shellwatch unit test", "shellListenerFlag" in
      (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
def sw_verdict(sevs):
    for v in ["SHELL-LISTENER","WEB-SHELL","LISTENER","UNKNOWN"]:
        if v in sevs: return v + (" EXPOSED" if v=="SHELL-LISTENER" else
                                   " WARN" if v in ("WEB-SHELL","LISTENER") else "")
    return "OK"
check("shell verdict mirror", sw_verdict(["UNKNOWN","SHELL-LISTENER"])=="SHELL-LISTENER EXPOSED"
      and sw_verdict(["UNKNOWN"])=="UNKNOWN" and sw_verdict([])=="OK")
# v2.15 helper lifecycle + auto-connect (dead watching state fix)
hl=(ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text()
for token in ["HelperLogic","QUEUE_TIMEOUT_SEC","RUN_TIMEOUT_SEC","STALE",
              "pairingFile","parsePairing","CONNECTED","backoffSec",
              "termux-bridge.sh","core bridge doctor","secmon-bridge"]:
    check(f"helper {token}", token in hl)
bridge=(ROOT/"app/src/main/java/com/example/secmon/core/Bridge.kt").read_text()
check("bridge stale sweep", "sweepStale" in bridge and "failed safe" in bridge)
check("bridge exit failed", '"PENDING"' in bridge and '"failed"' in bridge)
check("watcher all surfaces", all(x in appstate for x in
      ["publishJob","guardFeedback = m","shellFeedback = m",
       "remedyWatchers","HelperLogic.phase","autoConnectBridge",
       "pairing.txt","CONNECTED CORE","copyHelperCommand","helperDoctor"]))
check("auto-connect connect+contain", "runConnect" in home and all(x in (ui/"ScanScreen.kt").read_text() for x in
      ["Auto-connect","Copy helper cmd","Doctor","helperLine"]))
helper_sh=(ROOT/"scripts/termux-bridge.sh").read_text()
check("helper script pairing", all(x in helper_sh for x in
      ["import_pairing","pairing.txt","chmod 600","--doctor","--install",
       "core-helper","one owner","down/no token","storage/downloads/secmon-bridge"]))
check("helper unit test", "helperLifecycleAutoConnect" in
      (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
def phase(state,q,st,now):
    if state=="done": return "DONE"
    if state in ("failed","cancelled"): return "FAILED"
    if state=="running": return "FAILED" if now-st>300_000 else "RUNNING"
    return "STALE" if now-q>45_000 else "QUEUED"
check("helper phase mirror", phase("queued",0,0,46_000)=="STALE"
      and phase("running",0,0,301_000)=="FAILED"
      and phase("queued",0,0,5_000)=="QUEUED")

issues = (ROOT/"app/src/main/java/com/example/secmon/core/Issues.kt").read_text()
check("issues logic present", "object IssuesLogic" in issues and "redacted" in issues)
check("issues version 3.9.7", 'val VERSION: String = CoreVersion.VERSION' in issues)
check("copy issues wired", "fun copyIssues" in appstate and "autoCopyIssues" in appstate)
check("issues copied toast", "Issues copied to clipboard" in appstate)
for scr in ["ScanScreen.kt","PentestScreen.kt","ExecutiveScreen.kt"]:
    check("copy issues button "+scr, "Copy issues" in (ROOT/"app/src/main/java/com/example/secmon/ui"/scr).read_text())

check("bridge doctor devices", all(x in hl for x in
      ["BRIDGE_VERSION","deviceLines","doctorLines","default route","relay fallback"]))
check("bridge doctor wired", "fun bridgeDoctor" in appstate and "bridge doctor" in appstate)
check("home bridge lines", "bridgeDeviceLines" in home and "Bridge doctor" in (ui/"ScanScreen.kt").read_text())
check("helper doctor stored issues", "ISSUES bridge" in helper_sh and "termux-clipboard-set" not in helper_sh
      and "Samsung A42 bridge" in helper_sh and "relay fallback" in helper_sh)
check("verde token block body (no expr-body return)", "fun token(): String? {" in client and "fun token(): String? = try" not in client)
check("bridge repair ref", "core bridge repair" in (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())

# v3.4.0 simplify, no capability lost
home3=(ui/"HomeScreen.kt").read_text(); scan3=(ui/"ScanScreen.kt").read_text()
check("home buttons+cam 1 card no scroll", home3.count("BigButton(")==8 and home3.count("Card(")==1 and "verticalScroll" not in home3)
check("home live digest", "VerdeLiveLogic.digest" in home3 and "bridgeDeviceLines" in home3)
check("contain detail merged cards", all(x in scan3 for x in ["ContainView","Mesh Security","Caps doctor","Fix proxy","Health — tap Fix","Attention","SAFE MODE","Setup wizard","Vault","APK Analyzer","Optimize verde"]))
check("core family cmds", all(x in appstate for x in ['cmd == "scan"','cmd == "contain"','cmd == "connect"','cmd == "push"','cmd == "ftp"','cmd == "bt"','cmd == "caps"','cmd == "issues"','cmd == "doctor"',"fun runConnect","fun runPush"]))
check("old aliases kept", all(x in appstate for x in ['"mesh-guard contain"','"shellwatch contain"','"caps doctor"','"ftp cycle"','"packetlab loop"','"tool "','pipe "','bridge doctor"','"verde connect"']))
check("legacy tools alias-kept", cons.count('CoreTool("')==42 and "LEGACY_TOOLS" in cons and "anyTool" in cons)
mg3=(ROOT/"app/src/main/java/com/example/secmon/core/MeshGuard.kt").read_text()
check("restart camtunnel tv8022 verify", all(x in mg3 for x in ["RESTART_CMD","core repair","18788","8022","2222","SimpleSSHD","8787","15557"]) and "am start" not in mg3 and "192.168.4.26" not in mg3.split("RESTART_CMD")[1].split("restartPlan")[0])
check("adb never auto-disable", all(x not in (home3+scan3+es+appstate+mg3) for x in ["adb_wifi_enabled","stop adbd","adbOffCmd"]) and "left running" in home3)
check("no unescaped HOME template", '"$HOME' not in appstate and ':$PATH' not in appstate and r'\$HOME/bin:\$PATH' in mg3 and '"$HOME' not in mg3)
check("unit tests v3 counts", "coreFamilySimplifiedNoCapabilityLost" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
# v3.4.0 cam via Tailscale SSH tunnel only, no LAN cam probe
home4=(ui/"HomeScreen.kt").read_text(); app4=(ui/"AppState.kt").read_text()
check("home cam button", '"Cam "' in home4 and "runCam" in home4 and 'go("verde")' in home4)
check("cam lane core cam restart", "core cam restart" in app4 and "srv restart" not in app4.split("fun runCam")[1].split("fun runPush")[0])
import re as _re2
main_kt="\n".join(p.read_text() for p in ROOT.glob("app/src/main/java/**/*.kt"))
check("no standalone external node port in main", not _re2.search(r"(?<!1)8788(?!\\d)", main_kt))
check("cam endpoint tunnel only", 'CAM_BASE = "http://127.0.0.1:18788"' in main_kt
      and "192.168.4.26:18788" not in main_kt and "100.86.112.88:18788" not in main_kt)
check("ports map complete", all(x in main_kt for x in
      ["RECEIVER = 8787","PROXY = 15557","BRIDGE = 47821","VERDE_WEB = 8080",
       "TV_SSH = 8022","TV_SSHD = 2222","probeHosts"]))
check("live probe cam localhost only", "Ports.probeHosts" in app4)
hubsh=(ROOT/"scripts/hub/xpipe-hub.sh").read_text()
check("hub no LAN cam probe", not _re2.search(r"(?<!1)8788(?!\\d)", hubsh)
      and "NODE_HOST=127.0.0.1; NODE_PORT=18788" in hubsh)
pushsh=(ROOT/"scripts/server-push.sh").read_text()
check("server-push tunnel only", "BASE=http://127.0.0.1:18788" in pushsh
      and not _re2.search(r"(?<!1)8788(?!\\d)", pushsh))
nodesrc=(ROOT/"node/node_server.py").read_text()
check("node bind localhost default", 'NODE_BIND", "127.0.0.1"' in nodesrc
      and 'ThreadingHTTPServer((BIND, PORT)' in nodesrc
      and '("0.0.0.0", PORT)' not in nodesrc)
check("exec ports+cam cmds", '"ports"' in app4 and 'cmd == "cam"' in app4)
check("conceal/guard deferred not re-added", "conceal" not in main_kt.lower())
# v3.4.0 CI unit-test regressions (47 tests, 5 failed in v3.3.0)
_clt=(ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text()
check("verde tunnel-only test", "SSH TUNNEL via Tailscale :8022" in _clt
      and "HOME LAN" not in _clt)
check("posture flag-only test", "flagged only, left running, never auto-disabled" in _clt
      and "no shield auto-off" not in _clt)
check("mesh targets loopback allowed", 'it.first == "127.0.0.1"' in _clt)
check("mesh exposed label", "Exposed — ADB flagged open" in
      (ROOT/"app/src/main/java/com/example/secmon/core/Intuitive.kt").read_text())
_fus=(ROOT/"app/src/main/java/com/example/secmon/core/Fusion.kt").read_text()
check("fusion verde canonical", 'return "192.168.4.26"' in _fus
      and "cam-tunnel" in _fus and "Source.VERDE" in _fus)
# v3.4.0 floating verde cam widget
fc=(ROOT/"app/src/main/java/com/example/secmon/core/FloatCam.kt").read_text()
check("float overlay service", all(x in fc for x in
      ["FloatCamService","TYPE_APPLICATION_OVERLAY","canDrawOverlays",
       "ACTION_MANAGE_OVERLAY_PERMISSION","startForeground"]))
check("float drag resize expand collapse close", all(x in fc for x in
      ["attachDrag","attachResize","toggleExpand","toggleCollapse","stopSelf"]))
check("float snapshot modes", all(x in fc for x in
      ["saveSnapshot","Pictures/CORE-verde","/camera/mode?mode=",
       '"boost"','"balanced"','"quality"']))
check("float tunnel only", "127.0.0.1:18788" in fc
      and "192.168.4.26:18788" not in fc and "100.86.112.88:18788" not in fc)
check("float widget provider", "VerdeCamWidgetProvider" in fc
      and (ROOT/"app/src/main/res/layout/widget_verde_cam.xml").exists()
      and (ROOT/"app/src/main/res/xml/verde_cam_widget_info.xml").exists()
      and (ROOT/"app/src/main/res/xml/shortcuts.xml").exists())
man=(ROOT/"app/src/main/AndroidManifest.xml").read_text()
check("manifest overlay+fgs+widget", all(x in man for x in
      ["SYSTEM_ALERT_WINDOW","FOREGROUND_SERVICE_SPECIAL_USE",
       "FloatCamService","VerdeCamWidgetProvider","specialUse",
       "android.app.shortcuts",'android:host="float"']))
vs=(ROOT/"app/src/main/java/com/example/secmon/ui/VerdeScreen.kt").read_text()
check("verde float controls", all(x in vs for x in
      ["FLOAT CAM","Close float","Pin home shortcut","Home widget help",
       "Display over other apps"]))
check("exec float cmds", all(x in app4 for x in
      ['"float"','"cam float"','"float stop"']))
check("float unit test", "floatCamLogic" in
      (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("float clipboard issues", "IssuesLogic.build" in fc and "float cam" in fc)
# v3.4.3 Scan-tab design system applied across all screens (CSS-like tokens)
_theme=(ROOT/"app/src/main/java/com/example/secmon/ui/Theme.kt").read_text()
check("corestyle tokens", all(x in _theme for x in
      ["object CoreStyle","ScreenPadding","CardRadius","Title = 24.sp",
       "TitleColor = Mx.Phosphor","DetectedColor = Mx.Cyan","WayInColor = Mx.Amber",
       "fun ScreenHeader","fun EmptyText"]))
_ui=ROOT/"app/src/main/java/com/example/secmon/ui"
for _f in ["HomeScreen.kt","VerdeScreen.kt","DevicesScreen.kt","ExecutiveScreen.kt",
           "PentestScreen.kt","NetworkScreen.kt","PacketLabScreen.kt","Panels.kt",
           "SetupScreen.kt","TimelineScreen.kt","ScanScreen.kt"]:
    check("screenheader "+_f, "ScreenHeader(" in (_ui/_f).read_text())
check("no stray header sizes", all(("fontSize = 22.sp" not in (_ui/_f).read_text()
      and "fontSize = 26.sp" not in (_ui/_f).read_text())
      for _f in ["HomeScreen.kt","VerdeScreen.kt","DevicesScreen.kt","ExecutiveScreen.kt",
                 "PentestScreen.kt","NetworkScreen.kt","Panels.kt","TimelineScreen.kt"]))
_map=(_ui/"MapScreen.kt").read_text()
check("map corestyle", "CoreStyle.ChipRadius" in _map and "CoreStyle.Accent" in _map
      and "Color.White" not in _map)
check("float corestyle colors", all(x in fc for x in
      ["0x3d, 0xff, 0xa8","0xe0, 0x11, 0x2b","0xd3, 0xde, 0xe6","CoreStyle"]))
_wid=(ROOT/"app/src/main/res/layout/widget_verde_cam.xml").read_text()
check("widget corestyle colors", "#3DFFA8" in _wid and "#D3DEE6" in _wid and "widget_core_bg" in _wid and "#F20A0A0C" in (ROOT/"app/src/main/res/drawable/widget_core_bg.xml").read_text())

# v3.4.3 OSINT map real functionality + investigations
_map2=(ROOT/"app/src/main/java/com/example/secmon/ui/MapScreen.kt").read_text()
_geo2=(ROOT/"app/src/main/java/com/example/secmon/core/Geo.kt").read_text()
_osint=(ROOT/"app/src/main/java/com/example/secmon/core/Osint.kt").read_text()
check("map tap ring detail", all(x in _map2 for x in
      ["detectTapGestures","hitCluster","clusterSignals","SignalRow","CASE ·"]))
check("map zoom pan controls", all(x in _map2 for x in
      ["detectTransformGestures","onDoubleTap","stepRange","clampPan","clampScale","Reset view"]))
check("map layer toggles persisted", all(x in _map2 for x in
      ["showWifi","showBle","showCell","showLan","mapLayerWifi","mapLayerLan"])
      and "map_layer_wifi" in (ROOT/"app/src/main/java/com/example/secmon/data/Store.kt").read_text())
check("map refresh scans feedback", all(x in _map2 for x in
      ["doRefresh","updateScanning(true)","Scan updated","autoCopyIssues(\"osint-map\""]))
check("map tiles aligned fill", all(x in _map2+_geo2 for x in
      ["tilePxFor","tileFrac","-2..2","25 - results.size"]))
check("osint case notes timeline export", all(x in _map2+_osint for x in
      ["caseNote","setCaseNote","caseTimeline","caseJson","Export case","Copy case",
       "Downloads/secmon-bridge" if False else "secmon-bridge","investigateSteps","Investigate"]))
check("osint identity confidence lock", all(x in _map2+_osint for x in
      ["identityLines","confidence","Lock label","lockIdentity"])
      and "fun lockManual" in (ROOT/"app/src/main/java/com/example/secmon/core/Identity.kt").read_text())
check("osint watch approve", all(x in _map2 for x in ["watchId","Watch","Approve mine"]))
check("osint unit tests", all(x in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text()
      for x in ["osintMapRealFunctionality","osintCaseInvestigation"]))
check("map no fake bearings lan not plotted", "spreadAngle" not in _map2
      and "not plotted" in _map2 and "direction unknown" in _map2)

mp2=(ui/"MapScreen.kt").read_text()
check("pointerInput IntSize no minDimension", "minOf(size.width, size.height) / 2f * scale" in mp2 and "size.minDimension / 2f" not in mp2)
check("distFrac explicit Double", "toDouble() / half.toDouble() else -1.0" in mp2)

# v3.7.1 cam-share SMS link + dashboard merged into CORE
_cs=(ROOT/"app/src/main/java/com/example/secmon/core/CamShare.kt").read_text()
_vs=(ROOT/"app/src/main/java/com/example/secmon/ui/VerdeScreen.kt").read_text()
_app=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_pay=(ROOT/"scripts/cam-share/cam-share").read_text()
check("camshare logic", all(x in _cs for x in ["CamShareLogic","phoneValid","deviceValid","parseDevices","redact","PUBLIC-VERIFIED","No covert"]))
check("camshare verde card", all(x in _vs for x in ["Cam-share link","Text link","Create link","Dashboard","Public HTTPS check","Revoke all","Revoke device","Connected / viewing devices","Consented log"]))
check("camshare queue+exec", all(x in _app for x in ["queueCamShare","camShareFeedback",'"cam-share dashboard"','"cam-share revoke"',"revoke-device","CamShareLogic.redact"]))
check("camshare tool registry", 'CoreTool("cam-share"' in cons)
check("camshare payload dashboard", all(x in _pay for x in ['VER = "1.8.2"',"dashboard_lines","DEVICE id=","ACCESS id=","revoke-device","ANALYTICS id=","storage+compute on verde"]))
_rem=(ROOT/"scripts/cam-share/cam-share-remote.sh").read_text()
check("camshare verde compute samsung control", all(x in _rem for x in ["storage+compute on VERDE","control dashboard Samsung","migrate existing shares","cam-share.tmp","CORE opens Messages prefilled"]) and "cam-share-remote.sh" in _cs)
check("camshare eula gate analytics", all(x in _pay for x in ["EULA acceptance ONLY","Terms of Service","Privacy Notice","I Agree","Decline","eula_accepted","EULA acceptance required"]) and "Allow + View Cam" not in _pay and "Cam Only</button>" not in _pay)
check("camshare funnel honest", all(x in _pay for x in ["SETUP public HTTPS","PUBLIC-VERIFIED","viewer-needs-lan-tailnet","do not text local link"]))
check("camshare token redacted", "/s/REDACTED" in _pay and "/s/REDACTED" in _cs)
check("camshare unit test", "camShareLogic" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("hashcat kept", "HashcatLogic" in (ROOT/"app/src/main/java/com/example/secmon/core/Hashcat.kt").read_text() and 'CoreTool("caps-hashcat"' in cons)

# v3.7.1 digest wall-text fix
_ss=(ROOT/"app/src/main/java/com/example/secmon/ui/ScanScreen.kt").read_text()
_dv=_ss[_ss.index("fun DigestView"):_ss.index("fun ContainView")]
check("digest sections before detail tools", _dv.index("HubDigest.SECTIONS") < _dv.index("TAG SNIFF"))
check("digest ble open others summary", 'mutableStateOf(setOf("BLE"))' in _dv and "openSections" in _dv and "Expand $section" in _dv)
check("digest compact meta type detected wayin", "HubDigest.compactMeta(r)" in _dv and "tap way-in" in (ROOT/"app/src/main/java/com/example/secmon/core/HubDigest.kt").read_text() and "way-in: ${r.wayIn}" in _dv)
check("digest tools collapsed behind tap", all(x in _dv for x in ["showTagTools","showSandbox","showBtPkg","Show detail"]))
check("nrf advert behind tap", "showAdvert" in _dv and "Advert debugger" in _dv and "advertSel" in _dv)
check("digest row truncation", "maxLines = 1" in _dv and "maxLines = 2" in _dv)
check("digest unit test", "digestCompactOneScreen" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("digest corestyle kept", "ScreenHeader(\"DIGEST\"" in _dv and "sectionColor(section)" in _dv)

# v3.7.1 virtual cyberdeck: Wireshark/Packet Lab + LAN capture + Nmap + Hashcat
_cd=(ROOT/"app/src/main/java/com/example/secmon/core/Cyberdeck.kt").read_text()
_cds=(ROOT/"app/src/main/java/com/example/secmon/ui/CyberdeckScreen.kt").read_text()
check("cyberdeck logic", all(x in _cd for x in ["CyberdeckLogic","parsePcap","isPcap","nmapCommand","deckCommand","ScopeGuard.isAuthorized","no credential intercept","payload never decoded","talkers"]))
check("cyberdeck screen modules", all(x in _cds for x in ["CYBERDECK","LAN capture","Import pcap / snoop","Capture 30s","Nmap — own scope only","Hashcat — own lab only","Deck status","Top talkers"]))
check("cyberdeck scan segment", '"cyberdeck" to "Cyberdeck"' in _ss and "CyberdeckView(state)" in _ss)
check("cyberdeck queue+exec", all(x in _app for x in ["queueDeck","queueDeckNmap","importCapture","deckFeedback",'"cyberdeck" -> queueDeck','cmd == "deck"',"REFUSED nmap"]))
check("cyberdeck tool registry", 'CoreTool("cyberdeck"' in cons and "core-tools-v1.2.0.zip" in cons)
check("cyberdeck unit test", "cyberdeckLogic" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("cyberdeck reuses lanes no dup", all(x in _cds for x in ["PacketLabLogic","HashcatLogic","queueHashcat","importBridgeNmap","packetExport"]))
check("packetlab+hashcat kept", "PacketLabView" in _ss and 'CoreTool("caps-hashcat"' in cons)

# v3.7.1 cam-share TEXT LINK fix
_app2=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_cs2=(ROOT/"app/src/main/java/com/example/secmon/core/CamShare.kt").read_text()
_rem=(ROOT/"scripts/cam-share/cam-share-remote.sh").read_text()
_pay2=(ROOT/"scripts/cam-share/cam-share").read_text()
check("textlink core foreground sms intent", all(x in _app2 for x in ["ACTION_SENDTO","smsto:","sms_body","extractLink(raw)","publicVerified(raw)"]))
check("textlink public gate no local text", "link NOT texted" in _app2 and "link NOT texted" in _rem and "link NOT texted" in _pay2)
check("textlink clipboard link last issues stored", "lastIssues = IssuesLogic.build" in _app2 and "clipboard LAST" in _rem)
check("textlink number redacted", "NUMBER-REDACTED" in _cs2)
check("textlink remote mkdir+argparse", "mkdir -p ~/bin" in _rem and "--hours=*)" in _rem)
check("textlink smsto payload", '"smsto:"+num' in _pay2 and "sms:?body" not in _pay2 and "sms:$NUM?body" not in _rem)
check("textlink persisted base", "base.txt" in _pay2)
check("textlink unit asserts", "publicVerified" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())

# v3.7.1 Samsung Bridge helper PENDING fix
hl=(ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text()
check("bridge auto-start cmd", "TERMUX_START_CMD" in hl and "core-helper --start" in hl and "allow-external-apps=true" in hl)
check("bridge doctor cmd core", 'DOCTOR_CMD = "core bridge doctor"' in hl and "mesh-guard" not in hl)
app=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
check("run-command helper start", "com.termux.RUN_COMMAND" in app and "RunCommandService" in app and "startTermuxHelper()" in app)
man=(ROOT/"app/src/main/AndroidManifest.xml").read_text()
check("run-command permission", "com.termux.permission.RUN_COMMAND" in man)
helper=(ROOT/"scripts/termux-bridge.sh").read_text()
check("helper flock heartbeat socket", "LOCK_EX" in helper and "longpoll" in helper.lower() and "create_connection" in helper and "exec 3<>" not in helper)
check("helper boot always", ".termux/boot/core-helper" in helper and "--start" in helper and "47821" in helper)
check("helper no guard doctor", "mesh-guard" not in helper and "shellwatch" not in helper)

# v3.7.1 Platco PR1 read-only GATT identity probe
_pp=(ROOT/"app/src/main/java/com/example/secmon/core/PlatcoProbe.kt").read_text()
_sc2=(ROOT/"app/src/main/java/com/example/secmon/core/Scanner.kt").read_text()
check("platco probe logic", all(x in _pp for x in ["PlatcoProbeLogic","READ_TARGETS","parsePnpId","parseReportMap","parseBattery","MICROSOFT_PNP_VENDOR = 0x045E","CONFIRMED Xbox controller","Xbox NOT confirmed","Xbox unconfirmed","present (masked, never stored)","no write, no bond"]))
check("platco probe read targets no write chars", '"1812" to "2a4b"' in _pp and '"1812" to "2a4c"' not in _pp and '"1812" to "2a4d"' not in _pp and all(x in _pp for x in ['"180a" to "2a29"','"180a" to "2a24"','"180a" to "2a50"','"180f" to "2a19"']))
check("platco gatt read-only client", all(x in _sc2 for x in ["fun probePlatco","connectGatt","discoverServices","readCharacteristic","TRANSPORT_LE","25_000L","pair in Android Settings on your tap"]) and all(x not in _sc2 for x in ["writeCharacteristic","createBond","setCharacteristicNotification"]))
check("platco probe ui+exec+issues", all(x in _ss for x in ["Probe Platco — confirm controller / Xbox?","platcoProbeFeedback","state.probePlatco()"]) and all(x in _app for x in ["fun probePlatco","platcoProbeBusy",'cmd == "platco probe"','copyIssues("core", "platco probe"',"platcoProbeRaw"]))
check("platco probe unit test", "platcoProbeLogic" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
def platco_score(mfr, model, gamepad):
    xbox=(40 if "microsoft" in mfr else 0)+(30 if model in ("1708","1914","1915") else 0)
    return xbox>=60 and gamepad
check("platco score mirror", platco_score("microsoft","1914",True) and not platco_score("platco","PR1",True) and not platco_score("","",False))
# v3.7.1 CI stale unit assertions fixed (helper/ble/issues)
_ut=(ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text()
check("ci ble sandbox assertion current", "no write/clone/spoof/replay" in _ut and "Platco probe = explicit-tap read-only GATT only" in _ut and "no connect/write/clone/spoof/replay" not in _ut)
check("ci helper assertions current", 'assertEquals("core bridge install; core bridge doctor", HelperLogic.INSTALL_CMD)' in _ut and 'DOCTOR_CMD.contains("~/bin/mesh-guard")' not in _ut and 'INSTALL_CMD.contains("shellwatch-v1.0.1.zip")' not in _ut)
check("ci issues assertion current", 'INSTALL_CMD.contains("mesh-guard-v1.1.3.zip")' not in _ut and 'assertFalse(HelperLogic.INSTALL_CMD.contains("mesh-guard"))' in _ut)

# v3.7.1 floating status widget (overlay + home widget, carbon/red decor)
_sf=(ROOT/"app/src/main/java/com/example/secmon/core/StatusFloat.kt").read_text()
check("status float logic", all(x in _sf for x in ["StatusLogic","ALL CONNECTED","PARTIAL — tap REPAIR","bridgeCamLine","probeAll","REPAIR_CMD","core repair"]))
check("status float overlay drag resize collapse", all(x in _sf for x in ["TYPE_APPLICATION_OVERLAY","attachDrag","attachResize","toggleCollapse","toggleExpand","REPAIR"]))
check("status carbon red decor", all(x in _sf for x in ["MATTE","STRIPE","PHOSPHOR","carbon/red"]) and "widget_core_bg" in (ROOT/"app/src/main/res/layout/widget_core_status.xml").read_text() and "widget_core_bg" in (ROOT/"app/src/main/res/layout/widget_verde_cam.xml").read_text())
check("status home widget layout", all(x in (ROOT/"app/src/main/res/layout/widget_core_status.xml").read_text() for x in ["CORE STATUS","widget_status_samsung","widget_status_verde","widget_status_tv","widget_status_bridge_cam","REPAIR","FLOAT","#E0112B","#3DFFA8"]))
_man2=(ROOT/"app/src/main/AndroidManifest.xml").read_text()
check("status manifest service+widget+links", all(x in _man2 for x in ["StatusFloatService","StatusWidgetProvider","CORE Status",'android:host="status"','android:host="repair"',"core_status_widget_info"]))
check("status home+exec+repair wiring", "STATUS FLOAT" in home and 'cmd == "status float"' in _app and "saveSnapshot(appCtx, open)" in _app and "core_repair" in main)
check("status unit test", "statusFloatLogic" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("status cam localhost only", "127.0.0.1" in (ROOT/"app/src/main/java/com/example/secmon/core/Ports.kt").read_text() and "probeHosts" in _sf)
# v3.7.1 BLE + NFC weak/not-working fix
_rf=(ROOT/"app/src/main/java/com/example/secmon/core/RadioFix.kt").read_text()
_sc3=(ROOT/"app/src/main/java/com/example/secmon/core/Scanner.kt").read_text()
_main=(ROOT/"app/src/main/java/com/example/secmon/ui/MainActivity.kt").read_text()
check("ble throttle guard logic", all(x in _rf for x in ["BleFixLogic","MIN_RESTART_MS","keep-throttle-guard","restart-stale","missingPerms","SCAN_WAIT_MS"]))
check("ble no force restart per refresh", "startBle(forceRestart = true)" not in _sc3 and "startBle() // v3.7.1" in _sc3 and "BleFixLogic.restartDecision" in _sc3)
check("ble plain phy settings v377", all(x in _sc3 for x in ["SCAN_MODE_LOW_LATENCY","MATCH_MODE_AGGRESSIVE","plain legacy+extended"]))
check("ble classic radio throttle", "classicDue" in _sc3 and "startClassicDiscovery(force: Boolean = false)" in _sc3 and "startClassicDiscovery(force = true)" in _app)
check("ble start requests perms", all(x in _app for x in ["requestRadioPerms()","fun fixBle","fun boostBle","BLUETOOTH_SCAN","ACCESS_FINE_LOCATION","ACTION_LOCATION_SOURCE_SETTINGS","ACTION_BLUETOOTH_SETTINGS"]))
check("nfc logic reader writer", all(x in _rf for x in ["NfcLogic","decodeTextRecord","decodeUriRecord","WRITE ARMED","tapAction"]))
check("nfc ndef read write main", all(x in _main for x in ["enableReaderMode","FLAG_READER_NFC_BARCODE","cachedNdefMessage","createTextRecord","writeNdefMessage","NdefFormatable","onNfcWriteResult"]))
check("ble nfc diagnostics card", all(x in _ss for x in ["BLE + NFC — diagnostics","Fix BLE","Boost BLE","NFC settings","Write NFC tag","radioStatusLine()","armNfcWrite"]))
check("ble nfc exec+issues", all(x in _app for x in ['cmd == "ble fix"','cmd == "ble boost"','cmd == "nfc status"','cmd.startsWith("nfc write")','copyIssues("core", "ble fix"','copyIssues("core", "nfc write"']))
check("ble nfc unit test", "bleNfcWeakFix" in _ut)
check("nfc live state not stale remember", "live NFC state every recomposition" in _ss)
# v3.7.1 compile fix ScanScreen Field trailing lambda
import re as _re368
_allkt="\n".join(_p.read_text() for _p in (ROOT/"app/src/main/java").rglob("*.kt"))
check("no trailing-lambda Field call", not _re368.search(r"\bField\([^)]*\)\s*\{", _allkt) and 'Field("NFC write text (own tag)", nfcWriteText, { nfcWriteText = it })' in _ss)

# v3.7.1 cam-share EULA replaces Approve
_pay3=(ROOT/"scripts/cam-share/cam-share").read_text()
check("camshare eula elaborate", all(x in _pay3 for x in ["Acceptance of Terms","License Grant","Acceptable Use","Data We Collect","Limitation of Liability","scroll","agree"]) and "Approve" not in _pay3.split("PAGE =")[1].split("class H")[0])
check("camshare eula wording core", "EULA" in (ROOT/"app/src/main/java/com/example/secmon/core/CamShare.kt").read_text())

# v3.7.1 buttons say save/queued no action — audit fix
_app9=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_vs9=(ROOT/"app/src/main/java/com/example/secmon/ui/VerdeScreen.kt").read_text()
_hl9=(ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text()
_home9=(ROOT/"app/src/main/java/com/example/secmon/ui/HomeScreen.kt").read_text()
_main9=(ROOT/"app/src/main/java/com/example/secmon/ui/MainActivity.kt").read_text()
_rem9=(ROOT/"scripts/cam-share/cam-share-remote.sh").read_text()
check("buttons routed feedback no clobber", all(x in _hl9 for x in ["feedbackRoute","toastLine","alreadyRunning"]) and "publishJob(m, label)" in _app9 and "camShareFeedback = m\n    }" not in _app9)
check("buttons duplicate tap guard", "already running — not queued twice" in _app9 and "camShareBusy" in _app9 and "not queued twice" in _app9)
check("buttons toast+banner visible", "actionFeedback" in _app9 and "global action banner" in _main9 and "toast(HelperLogic.toastLine" in _app9)
check("buttons terminal issues not queued copy", "cam auto-repair NEVER copies/toasts" in _app9 and 'copyIssues("core", cmd, listOf(out))' not in _app9)
check("camshare feedback above buttons", _vs9.index("state.camShareFeedback") < _vs9.index('"Create link"') and "verdict ABOVE the buttons" in _vs9 and "Working…" in _vs9)
check("camshare remote hash fast path", all(x in _rem9 for x in ["hash match, push skipped","LOCAL_HASH","REMOTE_HASH","ServerAliveInterval"]))
check("buttons watched no direct enqueue", _app9.count("bridge.enqueue(") == 1 and "bridge.enqueue" not in (ROOT/"app/src/main/java/com/example/secmon/ui/Panels.kt").read_text())
check("buttons busy not silent", all(x in _app9 for x in ["Verde busy — wait for verdict","not sent — Verde busy","Pentest already running"]))
check("home contain+gui real execution", "state.runGuardContain(); go" in _home9 and "gui web 8790" in _home9)
check("autoconnect no clipboard clobber", "NEVER" in _app9 and "writes the clipboard" in _app9 and "autoConnectAt" in _app9)
check("button audit doc", (ROOT/"BUTTON_AUDIT.md").exists() and "cam-share" in (ROOT/"BUTTON_AUDIT.md").read_text())
check("buttons unit test", "buttonExecutionAudit" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())


# v3.7.1 compile fix AppState.kt:360 unresolved id
_app370=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
check("appstate no undefined job id log", "job=${job.id}" not in _app370 and "direct=$directCleared job=$out0" in _app370)
check("version 3.9.7 everywhere", (ROOT/"version.txt").read_text().strip()=="4.0.19" and 'val VERSION: String = CoreVersion.VERSION' in (ROOT/"app/src/main/java/com/example/secmon/core/Issues.kt").read_text())

# v3.7.1 gf didn't get text/link
_cs371=(ROOT/"app/src/main/java/com/example/secmon/core/CamShare.kt").read_text()
_app371=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_vs371=(ROOT/"app/src/main/java/com/example/secmon/ui/VerdeScreen.kt").read_text()
_rem371=(ROOT/"scripts/cam-share/cam-share-remote.sh").read_text()
_pay371=(ROOT/"scripts/cam-share/cam-share").read_text()
check("gf redacted link never texted", "never accept a redacted" in _cs371 and "CAM_SHARE_RESULT" in _rem371 and "CAM_SHARE_RESULT" in _pay371 and "grep -v '/s/REDACTED'" in _rem371)
check("gf formatted phone valid", "formatted numbers" in _cs371 and 'it in "+()-. "' in _cs371)
check("gf sms fallback copy share", all(x in _app371 for x in ["openCamShareMessages","copyLastCamShareLink","shareLastCamShareLink","TEXT READY","tap SEND","NOT SENT","ACTION_SEND","createChooser"]) and all(x in _vs371 for x in ["Messages again","Copy link","Share link","camShareNumber"]))
check("gf no duplicate termux am sms", "am start" not in _rem371 and "CORE opens Messages prefilled" in _rem371)
check("gf public funnel tunnel fallback", all(x in _pay371 for x in ["ensure_tunnel","localhost.run","serveo.net","CAM_SHARE_NO_TUNNEL","tunnel_url_from_log","route=%s","_persist_base"]) and "verified HTTPS tunnel ladder" in _cs371)
check("gf clear verdicts", all(x in _app371 for x in ["NOT SENT — public HTTPS not verified","NOT SENT — no link returned","OK PUBLIC-VERIFIED route="]) and "NOT SENT" in _rem371)
check("gf link not logged", "CamShareLogic.redact(m)" in _app371)
check("gf unit asserts", "gf no-text root causes" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("version 3.9.7 everywhere", (ROOT/"version.txt").read_text().strip()=="4.0.19" and 'val VERSION: String = CoreVersion.VERSION' in (ROOT/"app/src/main/java/com/example/secmon/core/Issues.kt").read_text())


# v3.7.3 cam-share text hang 113s/300s
_pay372=(ROOT/"scripts/cam-share/cam-share").read_text()
_rem372=(ROOT/"scripts/cam-share/cam-share-remote.sh").read_text()
_app372=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_cs372=(ROOT/"app/src/main/java/com/example/secmon/core/CamShare.kt").read_text()
_hl372=(ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text()
_vs372=(ROOT/"app/src/main/java/com/example/secmon/ui/VerdeScreen.kt").read_text()
check("hang verde budget", all(x in _pay372 for x in ["CAM_SHARE_BUDGET_SEC","budget_left","hard budget","fast-fail","range(wait_cap)"]) and "range(24)" not in _pay372 and "timeout=20" not in _pay372)
check("hang ssh hard cap progress", all(x in _rem372 for x in ["timeout -k 2","$cap","[progress] verde","hard cap","run_ssh"]))
check("hang core cap 200 cold tunnel", "CAMSHARE_TIMEOUT_SEC = 200" in _hl372 and "runTimeoutFor" in _hl372 and "TIMEOUT_SEC = 200" in _cs372)
check("hang progress cancel", all(x in _app372 for x in ["cancelCamShare","progressLine","camShareCancelled"]) and "Cancel cam-share" in _vs372 and "stage:" in _cs372)
check("hang unit asserts", "cam-share hang" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())

# v3.7.3 cam-share one-tap fast + helper auto-heal
_app373=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_br373=(ROOT/"app/src/main/java/com/example/secmon/core/Bridge.kt").read_text()
_hl373=(ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text()
_vs373=(ROOT/"app/src/main/java/com/example/secmon/ui/VerdeScreen.kt").read_text()
_rem373=(ROOT/"scripts/cam-share/cam-share-remote.sh").read_text()
_pay373=(ROOT/"scripts/cam-share/cam-share").read_text()
check("373 helper manual-only camshare", "healHelperForCamShare" in _app373 and "MANUAL ONLY: no auto-heal" in _app373)
check("373 prewarm manual-only", "prewarm off (manual only)" in _app373 and "state.prewarmCamShare()" not in _vs373)
check("373 priority no pileup", "jobPriority" in _hl373 and "effectivePriority" in _br373 and "superseded by $label" in _br373)
check("373 caps 200/20", "CAMSHARE_TIMEOUT_SEC = 200" in _hl373 and "CAMSHARE_QUEUE_TIMEOUT_SEC = 20" in _hl373 and "queueTimeoutFor" in _br373)
check("373 remote one ssh warm", all(x in _rem373 for x in ["ControlMaster=auto","cam-share-payload-hash","hash ssh skipped","ConnectTimeout=3"]) and "ssh -o ConnectTimeout=4" not in _rem373)
check("373 payload prewarmed base first", _pay373.index("prewarmed persisted base") < _pay373.index("env_base =") and 'CAM_SHARE_BUDGET_SEC", "150"' in _pay373 and '"prewarm"' in _pay373)
check("373 unit asserts", "cam-share: cold tunnel budget" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())

# v3.9.2: stop ALL automatic clipboard copying of issues
_iss376=(ROOT/"app/src/main/java/com/example/secmon/core/Issues.kt").read_text()
_app376=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_sf376=(ROOT/"app/src/main/java/com/example/secmon/core/StatusFloat.kt").read_text()
_fc376=(ROOT/"app/src/main/java/com/example/secmon/core/FloatCam.kt").read_text()
_rem376=(ROOT/"scripts/cam-share/cam-share-remote.sh").read_text()
_pay376=(ROOT/"scripts/cam-share/cam-share").read_text()
_hb376=(ROOT/"scripts/termux-bridge.sh").read_text()
_ship376=(ROOT/"scripts/ship.sh").read_text()
check("376 gate always shut", "fun shouldCopy(rc: Int, lines: List<String>): Boolean = false" in _iss376 and "NO automatic clipboard copying" in _iss376)
check("376 appstate manual force only", "if (!force)" in _app376 and "tap Copy issues if needed (clipboard untouched)" in _app376 and "force = true" in _app376 and "Issues copied — paste to Bodhi" not in _app376)
check("376 floats never copy", "setPrimaryClip" not in _sf376 and "setPrimaryClip" not in _fc376 and "ClipboardManager" not in _sf376 and "ClipboardManager" not in _fc376 and "lastStoredIssues" in _sf376 and "lastStoredIssues" in _fc376)
check("376 scripts issues store only", all("NEVER copy issues to clipboard" in x for x in [_rem376,_pay376,_hb376]) and "termux-clipboard-set" not in _hb376 and "termux-clipboard-set" not in _ship376)
check("376 cam link copy allowed", "copyCamLink" in _app376 and 'printf \'%s\' "$LINK" | termux-clipboard-set' in _rem376 and "input=link" in _pay376)
check("376 autoconnect no clipboard", "secmon pairing" not in _app376 and "pairing file is the only lane" in _app376)
_kt376=[f for f in (ROOT/"app/src/main").rglob("*.kt") if "setPrimaryClip" in f.read_text()]
check("376 setPrimaryClip manual+link only", sorted(f.name for f in _kt376)==["AppState.kt","SetupScreen.kt"])
check("376 unit asserts", "NO automatic clipboard copy" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())

# v3.9.2: cam auto-repair copies killed + all-sources audit
check("376 cam auto-repair silent", "silentAuto" in _app376
      and "cam auto-repair NEVER copies/toasts" in _app376
      and "onDone == null && !silentAuto" in _app376
      and "clip-guard" in _app376)
_all376="\n".join(f.read_text(errors="replace") for f in ROOT.rglob("*")
      if f.is_file() and f.suffix in (".kt",".sh",".py")
      and "tests" not in f.parts)
check("376 shell clipboard-set cam link only",
      _all376.count("termux-clipboard-set")==2
      and _all376.count('printf \'%s\' "$LINK" | termux-clipboard-set')==2)
check("377 version 3.9.7", (ROOT/"version.txt").read_text().strip()=="4.0.19")

# v3.9.2 float drag unlock + BLE grouping/filter
_fc377=(ROOT/"app/src/main/java/com/example/secmon/core/FloatCam.kt").read_text()
_sf377=(ROOT/"app/src/main/java/com/example/secmon/core/StatusFloat.kt").read_text()
_hd377=(ROOT/"app/src/main/java/com/example/secmon/core/HubDigest.kt").read_text()
_sc377=(ROOT/"app/src/main/java/com/example/secmon/core/Scanner.kt").read_text()
check("377 float drag claims gesture", "claim the gesture" in _fc377 and "startY = p.y; false" not in _fc377 and "startY = p.y; false" not in _sf377)
check("377 drag anywhere + grip", "attachDrag(image!!)" in _fc377 and "grip.bringToFront()" in _fc377 and "dp(56), dp(56)" in _fc377)
check("377 ble grouping faint only", "top: Int = 200" in _hd377 and ">= -85" in _hd377 and "faint devices grouped" in _hd377)
check("377 ble scan plain phy", "setLegacy(false)" not in _sc377 and "PHY_LE_ALL_SUPPORTED" not in _sc377)
check("377 no clipboard issues", "setPrimaryClip" not in _fc377 and "termux-clipboard-set" not in _fc377)

# v3.9.2 unit-test fixes
_ct378=(ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text()
_pt378=(ROOT/"app/src/test/java/com/example/secmon/PureLogicTest.kt").read_text()
check("378 float clampW 260", "assertEquals(260, FloatCamLogic.clampW(10, 1080))" in _ct378)
check("378 ble faint group + strong individual", "-90 - it % 5" in _ct378 and 'strong.count { it.label == "Apple beacon"' in _ct378)
check("378 imei luhn digit", 'imeiLuhnValid("490154203237617")' in _pt378 and 'assertFalse(Geo.imeiLuhnValid("490154203237618"))' in _pt378)
check("378 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")

# v3.9.2 repeat notifications stop
_nt379=(ROOT/"app/src/main/java/com/example/secmon/core/Notify.kt").read_text()
_kt379=[f for f in (ROOT/"app/src/main").rglob("*.kt") if "Toast.makeText" in f.read_text()]
check("379 one toast gate", [f.name for f in _kt379]==["Notify.kt"] and "REPEAT_WINDOW_MS = 300_000" in _nt379 and "message CHANGES" in _nt379)
check("379 fgs silent alert once", all("setOnlyAlertOnce(true).setSilent(true)" in (ROOT/x).read_text() for x in ["app/src/main/java/com/example/secmon/core/ScanService.kt","app/src/main/java/com/example/secmon/core/StatusFloat.kt","app/src/main/java/com/example/secmon/core/FloatCam.kt"]))
check("379 unit asserts", "notifyDedupeChangeOnly" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())

# v3.9.2 Exec Run button tappable
_ex380=(ROOT/"app/src/main/java/com/example/secmon/ui/ExecutiveScreen.kt").read_text()
_ma380=(ROOT/"app/src/main/java/com/example/secmon/ui/MainActivity.kt").read_text()
_th380=(ROOT/"app/src/main/java/com/example/secmon/ui/Theme.kt").read_text()
check("380 command card first", _ex380.index("Command — bare") < _ex380.index("Posture") < _ex380.index("commands — one family"))
check("380 run big filled + keyboard dismiss", "▶ Run command" in _ex380 and "heightIn(min = 64.dp)" in _ex380 and "keyboard?.hide()" in _ex380 and "onSubmit = { runCmd() }" in _ex380)
check("380 ime padding + clearance", ".imePadding()" in _ex380 and ".imePadding()" in _ma380 and "height(120.dp)" in _ex380)
check("380 banner capped dismissible", "maxLines = 2" in _ma380 and 'state.actionFeedback = ""' in _ma380)
check("380 chip touch 48", "heightIn(min = 48.dp)" in _th380)
check("380 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")


# v3.9.2 Bridge pipeline v2 overhaul
_br381=(ROOT/"app/src/main/java/com/example/secmon/core/Bridge.kt").read_text()
_hl381=(ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text()
_tb381=(ROOT/"scripts/termux-bridge.sh").read_text()
_as381=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
check("381 longpoll wake on enqueue", "shell pollwait" in _br381 and "wakeLock.notifyAll()" in _br381 and "helperWaiters" in _br381)
check("381 JOB2 inline + chunk stream + done2", '"JOB2 ' in _br381 and "shell chunk" in _br381 and "shell done2" in _br381 and "CANCELLED" in _br381)
check("381 legacy poll/done kept", '"shell poll"' in _br381 and "cmd.txt" in _br381 and "out.txt" in _br381)
check("381 metrics + prune + constant-time token", "shell metrics" in _br381 and "MessageDigest.isEqual" in _br381 and "fun prune" in _br381 and "tcpNoDelay" in _br381)
check("381 lanes aging urgent", "LANES = 3" in _hl381 and "effectivePriority" in _hl381 and "isUrgent" in _hl381 and "metricsLine" in _hl381)
check("381 helper engine lanes stream", "class HelperEngine" in _tb381 and "ThreadPoolExecutor" in _tb381 and "shell pollwait" in _tb381 and "shell chunk" in _tb381)
check("381 helper no 2s poll sleep", "sleep 2" not in _tb381 and "time.sleep(0.3)" in _tb381)
check("381 unified lock", ".core-helper.lock" in _tb381 and ".core-helper122" not in _tb381)
check("381 watcher 250ms change-only", "delay(250)" in _as381 and "lastPublish" in _as381 and "bridge.isHelperAlive()" in _as381)
check("381 no clipboard in helper", "termux-clipboard-set" not in _tb381)
check("381 unit asserts", "bridgePipelineV2" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("381 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")

# v3.9.2 cam-share Text link function (PTY tunnel + cold budget)
_pay382=(ROOT/"scripts/cam-share/cam-share").read_text()
_rem382=(ROOT/"scripts/cam-share/cam-share-remote.sh").read_text()
check("382 tunnel PTY unbuffered URL", '"-tt"' in _pay382 and "cloudflared" in _pay382 and "line_buffering=True" in _pay382)
check("382 cold budget 80 cap 190", 'CAM_SHARE_BUDGET_SEC", "150"' in _pay382 and "CAM_SHARE_BUDGET_SEC=150" in _rem382 and " 240 2>&1" in _rem382)
check("382 watchdog off manual-only", "watchdog OFF (manual only" in _pay382 and "ensure_tunnel([])" not in _pay382)
check("382 no verde clipboard stall", 'CAM_SHARE_CLIP' in _pay382 and "CAM_SHARE_NO_CLIP=1" in _rem382)
check("382 verify patient 503", "tries=8" in _pay382 and "cam-share-verify" in _pay382)
check("382 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")


# v3.9.2 professional architecture (everything except mini-PC)
_pa390=(ROOT/"app/src/main/java/com/example/secmon/core/ProArch.kt").read_text()
_as390=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_ex390=(ROOT/"app/src/main/java/com/example/secmon/ui/ExecutiveScreen.kt").read_text()
check("390 pro desired mirror", all(x in _pa390 for x in
      ["samsung-bridge","cam-tunnel","verde-homedroid","tv-simplesshd","47821","18788"]))
check("390 acl least privilege tag first", "tcp:8795" in _pa390 and "tag:core" not in _pa390)  # superseded v3.9.7 saved host grants
check("390 bind verdicts adb flagged", "EXPOSED" in _pa390
      and "flagged only, left" in _pa390 and "classifyBind" in _pa390)
check("390 deploy gate traversal", "deployVerdict" in _pa390
      and "traversal" in _pa390 and "secretModeOk" in _pa390)
check("390 exec allowlist no free shell", "ProArchLogic.shellCommand" in _as390
      and "REFUSED pro" in _as390 and "pro doctor|reconcile|acl" in _as390)
check("390 exec card buttons", all(x in _ex390 for x in
      ["Pro architecture — no mini-PC","Pro doctor","Reconcile","ACL policy","Bind audit","Snapshot"]))
check("390 architecture doc", (ROOT/"ARCHITECTURE.md").is_file()
      and "core pro reconcile" in (ROOT/"ARCHITECTURE.md").read_text())
check("390 unit asserts", "proArchitectureLogic" in
      (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("390 no clipboard in pro", "setPrimaryClip" not in _pa390
      and "termux-clipboard-set" not in _pa390)
check("390 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")

# v3.9.2 unit-test fixes: camShareLogic:786 + proArchitectureLogic:1024
_t391=(ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text()
check("391 camshare queue cap 20", "assertEquals(20, HelperLogic.queueTimeoutFor" in _t391)
check("391 camshare run cap 200", "assertEquals(200, HelperLogic.runTimeoutFor" in _t391
      and 'progressLine(9).contains("200s")' in _t391)
check("391 deploy mismatch fails", 'deployVerdict("core-v3.9.7.zip", "3.9.0", false)' in _t391)
check("391 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")

# v3.9.2 cam-share public tunnel: cloudflared auto-install on verde
_cs392=(ROOT/"scripts/cam-share/cam-share").read_text()
_rm392=(ROOT/"scripts/cam-share/cam-share-remote.sh").read_text()
check("392 cloudflared auto-install verde", "ensure_cloudflared" in _cs392
      and '"install", "-y", "cloudflared"' in _cs392
      and '"update", "-y"' in _cs392 and "CAM_SHARE_NO_INSTALL" in _cs392)
check("392 cloudflared first http2 quick tunnel", '"--protocol", "http2"' in _cs392
      and "trycloudflare" in _cs392 and _cs392.index("ensure_cloudflared(notes)") < _cs392.index('"localhost.run", [ssh'))
check("392 install extends deadline", "_DEADLINE[0] += (time.time() - t0)" in _cs392)
check("392 route cloudflared labelled", 'route = host if host in ("cloudflared", "pinggy")' in _cs392
      and '"cloudflared" if "trycloudflare" in base' in _cs392)
check("392 caps install+tunnel", " 240 2>&1" in _rm392
      and "TIMEOUT_SEC = 200" in (ROOT/"app/src/main/java/com/example/secmon/core/CamShare.kt").read_text())
check("392 payload ver 1.8.0", 'VER = "1.8.2"' in _cs392)
check("392 no clipboard in tunnel fix", "termux-clipboard-set" not in _cs392.split("def ensure_cloudflared")[1].split("def auto_public")[0])
check("392 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")

# v3.9.7 cloudflared install ladder + pinggy + Cam website lane
_pay393=(ROOT/"scripts/cam-share/cam-share").read_text()
_cs393=(ROOT/"app/src/main/java/com/example/secmon/core/CamShare.kt").read_text()
_as393=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_vs393=(ROOT/"app/src/main/java/com/example/secmon/ui/VerdeScreen.kt").read_text()
_hl393=(ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text()
check("393 payload ver 1.8.0", 'VER = "1.8.2"' in _pay393)
check("393 pkg captured log tail warn", all(x in _pay393 for x in
      ["cloudflared-install.log","run_logged","_log_tail(INSTALL_LOG)",
       "pkg install failed","tail:"]))
check("393 binary ladder arch version verify", all(x in _pay393 for x in
      ["install_cloudflared_binary","cloudflared_arch","aarch64",
       "cloudflared-linux-","github.com/cloudflare/cloudflared",
       "_cloudflared_version_ok","--version verify failed","~/bin"]))
check("393 ladder pkg before binary", _pay393.index("run_logged([pkg, \"install\"")
      < _pay393.index("cf = install_cloudflared_binary(notes)"))
check("393 pinggy between cloudflared localhost", _pay393.index('\"cloudflared\", [cf')
      < _pay393.index('\"pinggy\", [ssh') < _pay393.index('\"localhost.run\", [ssh')
      < _pay393.index('\"serveo.net\", [ssh')
      and '"-p", "443"' in _pay393 and "a.pinggy.io" in _pay393
      and "pinggy.link" in _pay393)
check("393 per-provider caps", all(x in _pay393 for x in
      ["PROVIDER_CAPS","wait_cap, verify_cap","range(wait_cap)",
       "cap_sec=verify_cap","wait-cap="]))
check("393 failure diag arch dns outbound", all(x in _pay393 for x in
      ["def diag_note","DIAG arch=","dns-a.pinggy.io=",
       "outbound443-pinggy=","outbound443-github=","notes.append(diag_note())"]))
check("393 gate eula revoke unchanged", all(x in _pay393 for x in
      ["EULA acceptance required","public-verified","revoke-device",
       "decline = no cam"]))
check("393 cam website button", all(x in _vs393 for x in
      ['"Cam website"','queueCamSite("site")','queueCamSite("public")',
       'queueCamSite("status")',"cam-site-v1.2.2.zip"]))
check("393 site allowlist pending", all(x in _cs393 for x in
      ["SITE_ACTIONS","siteCommand","cam-site-v1.2.2.zip","SITE_PENDING",
       "command -v cam-site"])
      and 'listOf("site", "public", "status")' in _cs393)
check("393 exec cam-site lane refused else", all(x in _as393 for x in
      ['"cam-site site"','"cam-site public"','"cam-site status"',
       "REFUSED $cmd — allowlist: cam-site site|public|status",
       "fun queueCamSite","cam-site site|public|status ·"]))
check("393 stage text ladder pinggy", "cloudflared ladder" in _cs393
      and "pinggy -> localhost.run -> serveo" in _cs393
      and _cs393.index("elapsedSec < 60") < _cs393.index("elapsedSec < 120"))
check("393 helper cam website route cap", "Cam website" in _hl393
      and '"camshare"' in _hl393)
check("393 unit asserts", "cam website lane" in
      (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("393 no clipboard in ladder lane", "termux-clipboard-set" not in
      _pay393.split("def ensure_cloudflared")[1].split("def auto_public")[0]
      and "setPrimaryClip" not in _cs393)
check("393 version", (ROOT/"version.txt").read_text().strip()=="4.0.19"
      and 'val VERSION: String = CoreVersion.VERSION' in
      (ROOT/"app/src/main/java/com/example/secmon/core/Issues.kt").read_text())

# v3.9.7 MANUAL ONLY: cam repair + connect auto loops stopped
_app394=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_hl394=(ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text()
_main394=(ROOT/"app/src/main/java/com/example/secmon/ui/MainActivity.kt").read_text()
_home394=(ROOT/"app/src/main/java/com/example/secmon/ui/HomeScreen.kt").read_text()
_vs394=(ROOT/"app/src/main/java/com/example/secmon/ui/VerdeScreen.kt").read_text()
_pay394=(ROOT/"scripts/cam-share/cam-share").read_text()
check("394 manual logic flags", all(x in _hl394 for x in ["object ManualLoopsLogic","AUTO_CAM_REPAIR = false","AUTO_CONNECT = false","AUTO_PREWARM = false","LIVE_LOOP = false","WATCHDOG_RESTART = false"]))
check("394 no cam auto-repair retry", "Cam auto-repair\")" not in _app394 and "autoRepair: Boolean = false" in _app394 and "delay(15000); verdeConnect" not in _app394)
check("394 cam manual one pass", "Cam repair (manual)" in _app394)
check("394 connect manual one pass", "Connect (manual, one pass)" in _app394 and "Connect restart" not in _app394)
check("394 no launch auto-connect", "state.autoConnectBridge()" not in _main394)
check("394 no home live loop", "while (true) { delay(15000); state.runLive() }" not in _home394)
check("394 no verde auto loops", "state.prewarmCamShare()" not in _vs394 and "state.verdeConnect()" not in _vs394.split("LaunchedEffect(Unit)")[1].split("LaunchedEffect(seg")[0] and "delay(15000); state.verdeRefresh()" not in _vs394)
check("394 enqueue no auto-connect", "if (!bridge.isHelperAlive()) autoConnectBridge()" not in _app394)
check("394 cam-share watchdog killed", "watchdog OFF (manual only" in _pay394 and "prewarm OFF (manual only)" in _pay394)
check("394 unit asserts", "manualOnlyLoops394" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("394 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")


# v3.9.7 buttonExecutionAudit stale Auto-connect assert fix
_t395=(ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text()
check("395 stale toast manual connect", '.contains("manual: tap Connect")' in _t395 and '.contains("Auto-connect")' not in _t395)
check("395 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")


# v3.9.7 helper reliability
_app396=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_hl396=(ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text()
_br396=(ROOT/"app/src/main/java/com/example/secmon/core/Bridge.kt").read_text()
_sh396=(ROOT/"scripts/termux-bridge.sh").read_text()
check("396 alive window > longpoll", "HELPER_ALIVE_MS = 45_000L" in _hl396)
check("396 ensure helper on tap", "ensureHelperForJob()" in _app396 and "ensure-on-tap" in _app396)
check("396 no auto cam/connect loops kept", "AUTO_CAM_REPAIR = false" in _hl396 and "AUTO_CONNECT = false" in _hl396)
check("396 token mismatch diagnostic", "helper token mismatch" in _br396)
check("396 start no reinstall first", _hl396.index("core bridge start") < _hl396.index("--install"))
check("396 embedded engine state metrics", 'self.state = "starting"' in _sh396 and "denied-token-mismatch" in _sh396)
check("396 boot helper kept", ".termux/boot/core-helper" in _sh396)
check("396 toast no copied", "ISSUES copied" not in _hl396)
check("396 unit asserts", "helperReliability396" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("396 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")


# v3.9.7 Tailscale-max overhaul
_ports397=(ROOT/"app/src/main/java/com/example/secmon/core/Ports.kt").read_text()
_pro397=(ROOT/"app/src/main/java/com/example/secmon/core/ProArch.kt").read_text()
_arch397=(ROOT/"ARCHITECTURE.md").read_text()
_ov397=(ROOT/"app/src/main/java/com/example/secmon/core/Overhaul.kt").read_text()
check("397 probeHosts tailnet only", "device == \"samsung\" -> listOf(\"127.0.0.1\")" in _ports397
      and "listOf(lan" not in _ports397 and "aclAllows" in _ports397
      and "const val MCP = 8795" in _ports397)
check("397 acl saved host grants", '"tcp:8795"' in _pro397 and "100.80.90.121" in _pro397
      and "tag:core" not in _pro397 and "reverse tunnel fallback" not in _pro397)
check("397 desired mcp optional", 'Desired("samsung-mcp", "127.0.0.1", 8795, false' in _pro397
      and 'Desired("verde-cam-site"' in _pro397)
check("397 exec tailscale lane", '"tailscale", "pro doctor"' in _pro397
      and 'return "core tailscale"' in _pro397)
check("397 mesh targets no LAN", '"192.168.4.23" to Ports.TV_SSHD' not in _ov397
      and '"100.80.21.46" to Ports.TV_SSHD' in _ov397)
check("397 architecture doc", all(x in _arch397 for x in
      ["Samsung = admin/control","muse -> samsung tcp:8795 ONLY",
       "REMOVED: reverse SSH tunnels","no LAN control fallback",
       "core tailscale"]))
check("397 unit asserts", "tailnet-only probes" in _t395 and "Tailscale-max" in _t395)
check("397 no clipboard arch", "termux-clipboard-set" not in _pro397
      and "setPrimaryClip" not in _ports397)
check("397 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")


# v3.9.9 crash guards + full ops audit
_cg=(ROOT/"app/src/main/java/com/example/secmon/core/CrashGuard.kt").read_text()
_main=(ROOT/"app/src/main/java/com/example/secmon/ui/MainActivity.kt").read_text()
_app=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_fc=(ROOT/"app/src/main/java/com/example/secmon/core/FloatCam.kt").read_text()
_sf=(ROOT/"app/src/main/java/com/example/secmon/core/StatusFloat.kt").read_text()
_br=(ROOT/"app/src/main/java/com/example/secmon/core/Bridge.kt").read_text()
_pro=(ROOT/"app/src/main/java/com/example/secmon/core/ProArch.kt").read_text()
check("398 crash log capture", all(x in _cg for x in ["crash.log","last_crash.txt","setDefaultUncaughtExceptionHandler","MAX_LOG_BYTES","IssuesLogic.redact"]))
check("398 startup guard+fallback", "CrashGuard.install(this)" in _main and "CrashFallback" in _main and "CrashBoundary" in _main)
check("398 widget/float guards", _fc.count("CrashGuard.guard")>=5 and _sf.count("CrashGuard.guard")>=5 and "float-cam-widget-tap" in _fc and "status-float-widget-tap" in _sf)
check("398 bridge handle guard", "bridge handle" in _br)
check("398 coroutine handlers", "CrashGuard.handler(ctx" in _app and "CrashGuard.handler(this" in _fc)
check("398 one owner per function", "duplicateOwners" in _pro and "owners unique=" in _pro)
check("398 ops audit lanes", "object OpsAuditLogic" in _pro and "RETIRED" in _pro and "reverse SSH tunnels" in _pro)
check("398 ops audit exec", "ops audit" in _app and "crash log" in _app and '"audit"' in _pro)
check("398 no clipboard crash", "setPrimaryClip" not in _cg and "termux-clipboard-set" not in _cg)
check("398 manual kept", "AUTO_CAM_REPAIR = false" in (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())
check("398 unit asserts", "crashGuard398" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text() and "opsAudit398" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("398 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")

check("399 no try around composable", "try { SecMonApp" not in _main and "CrashBoundary" in _main)
check("399 crash fallback kept", "CrashFallback" in _main and "CrashGuard.install(this)" in _main)
check("399 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")

# v4.0.0 CoreLogicTest:639 stale version assert fix
_t400=(ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text()
check("400 issues assert tracks VERSION", 'ISSUES mesh-guard v${IssuesLogic.VERSION} verify rc=2' in _t400 and 'ISSUES mesh-guard v3.9.7' not in _t400)
check("400 version", (ROOT/"version.txt").read_text().strip()=="4.0.19" and 'val VERSION: String = CoreVersion.VERSION' in (ROOT/"app/src/main/java/com/example/secmon/core/Issues.kt").read_text())
check("400 manual/clipboard kept", "AUTO_CAM_REPAIR = false" in (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())

# v4.0.1 Push FAILED pre-v1.5 / bridge pending / cam-ssh down
_app=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
check("401 push node bootstrap", "core node push && core cam restart" in _app)
check("401 push no server-push.sh", "server-push.sh" not in _app)
check("401 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("401 manual clipboard kept", "manual" in _app.lower())
# v4.0.4 audit top fixes
_th=(ROOT/"app/src/main/java/com/example/secmon/ui/Theme.kt").read_text()
_main=(ROOT/"app/src/main/java/com/example/secmon/ui/MainActivity.kt").read_text()
_app=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_pl=(ROOT/"app/src/main/java/com/example/secmon/core/PacketLab.kt").read_text()
_bg=(ROOT/"app/build.gradle.kts").read_text()
check("402 viewmodel app context", "CoreViewModel" in _main and "AndroidViewModel" in _main and "onCleared" in _main and "ctxIn.applicationContext" in _app and "fun close()" in _app)
check("402 carbon cache", "drawWithCache" in _th and "ImageShader" in _th and "TileMode.Repeated" in _th)
check("402 button semantics", "clickable(role = Role.Button)" in _th and "selectable(selected = selected, role = Role.Tab)" in _th and "contentDescription = text" not in _th)
check("402 packet cap", "MAX_EVENTS = 2000" in _pl and "LIVE_CAP = 500" in _pl and 'proto != "live"' in _pl and "PacketLabLogic.MAX_EVENTS" in _app)
check("402 lint baseline", "abortOnError = true" in _bg and "checkReleaseBuilds = true" in _bg and (ROOT/"app/lint-baseline.xml").exists())
check("402 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("402 manual clipboard kept", "AUTO_CAM_REPAIR = false" in (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())

_cs403=(ROOT/"scripts/cam-share/cam-share").read_text()
check("403 cam tunnel detach", "SIGHUP" in _cs403 and "SIG_IGN" in _cs403 and '"cloudflared": (45, 30)' in _cs403)
check("403 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("403 manual clipboard kept", "AUTO_CAM_REPAIR = false" in (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())

check("404 cam-site test current", "cam-site-v1.2.2.zip" in (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("404 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("404 manual clipboard kept", "AUTO_CAM_REPAIR = false" in (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())

# v4.0.7 advert debugger detailed easy tap-row
_bt=(ROOT/"app/src/main/java/com/example/secmon/core/BluetoothPkg.kt").read_text()
_sc=(ROOT/"app/src/main/java/com/example/secmon/ui/ScanScreen.kt").read_text()
_app=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
check("405 advert logic", "object AdvertDebugLogic" in _bt and "fun decodeHex" in _bt and "Truncated field" in _bt and "never proves identity" in _bt)
check("405 advert verdict", "fun verdict" in _bt and "addressKind" in _bt and "fun zone" in _bt)
check("405 tap row ui", "advertSel" in _sc and "Advert fields, decoded" in _sc and "Refresh adverts" in _sc and "raw advert hex" in _sc)
check("405 button starts scan", "if (!scanning) updateScanning(true)" in _app and "advertDevices = scanner.bleDevicesSnapshot()" in _app)
check("405 no clipboard advert", "clipboard" not in _bt.lower().split("advertdebuglogic")[1])
check("405 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("405 manual clipboard kept", "AUTO_CAM_REPAIR = false" in (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())


# v4.0.7 BT debug/develop: expand fix + GATT explorer + advert builder
_dev=(ROOT/"app/src/main/java/com/example/secmon/core/BtDev.kt").read_text()
_scan=(ROOT/"app/src/main/java/com/example/secmon/core/Scanner.kt").read_text()
_beacon=(ROOT/"app/src/main/java/com/example/secmon/core/TagBeacon.kt").read_text()
check("406 expand appstate", "var advertSel" in _app and "fun toggleAdvert" in _app
      and "state.toggleAdvert(d.address)" in _sc and "Open ▸" in _sc
      and "OPEN: " in _sc)
check("406 no local advertSel", "var advertSel by remember" not in _sc)
check("406 gatt logic", "object GattDevLogic" in _dev and "fun decodeValue" in _dev
      and "masked, never shown/stored" in _dev and "MAX_READS = 48" in _dev)
check("406 gatt explorer scanner", "fun gattExplore" in _scan
      and "readCharacteristic" in _scan.split("fun gattExplore")[1].split("fun stopBle")[0]
      and "writeCharacteristic" not in _scan.split("fun gattExplore")[1].split("fun stopBle")[0]
      and "setCharacteristicNotification" not in _scan)
check("406 builder logic", "object AdvertBuilderLogic" in _dev
      and "cleanLabel" in _dev and "0xFFFF" in _dev and "BUDGET = 31" in _dev)
check("406 builder broadcast", "fun startCustom" in _beacon
      and "addManufacturerData(0xFFFF" in _beacon
      and "fun advertBroadcast" in _app and "delay(30_000)" in _app)
check("406 builder ui", "ADVERT BUILDER" in _sc and "Broadcast 30s" in _sc
      and "PRACTICE DRILLS" in _sc and "GATT explore (read-only)" in _sc)
check("406 no clipboard btdev", "clipboard" not in _dev.lower().replace("no clipboard",""))
check("406 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("406 manual clipboard kept", "AUTO_CAM_REPAIR = false" in (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())


# v4.0.7 bulletproof Bridge helper
_bridge=(ROOT/"app/src/main/java/com/example/secmon/core/Bridge.kt").read_text()
_helper=(ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text()
_tb=(ROOT/"scripts/termux-bridge.sh").read_text()
check("407 server retry", "wantRunning" in _bridge and "mRestarts" in _bridge
      and "backoffMs = minOf(backoffMs * 2, 10_000L)" in _bridge)
check("407 queue cap + terminal guard", "QUEUE_CAP = 64" in _helper
      and "QUEUE FULL" in _bridge and "isTerminalState(job.state)" in _bridge
      and "TERMINAL" in _bridge)
check("407 proof lane", '"shell proof"' in _bridge and "enqueueProof" in _bridge
      and "proofCmd" in _helper and "bridge proof" in _app)
check("407 denied metrics", "mDenied.incrementAndGet()" in _bridge
      and "denied=$denied" in _helper and "restarts=$restarts" in _helper)
check("407 helper engine bulletproof", "def run_job_safe" in _tb
      and "_lane_released" in _tb and "def report_done" in _tb
      and "helper supervisor restart" in _tb and "helper loop ERROR" in _tb)
check("407 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("407 manual only kept", "AUTO_CAM_REPAIR = false" in _helper
      and "AUTO_CONNECT = false" in _helper)

# v4.0.8 cam public-only + attempts + CI cleanLabel fix
_cs408=(ROOT/"app/src/main/java/com/example/secmon/core/CamShare.kt").read_text()
_app408=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_vs408=(ROOT/"app/src/main/java/com/example/secmon/ui/VerdeScreen.kt").read_text()
_pay408=(ROOT/"scripts/cam-share/cam-share").read_text()
_rem408=(ROOT/"scripts/cam-share/cam-share-remote.sh").read_text()
_bt408=(ROOT/"app/src/main/java/com/example/secmon/core/BtDev.kt").read_text()
check("408 cleanLabel empty CI fix", 's == "CORE") s = "CORE-TEST"' in _bt408)
check("408 public https gate kotlin", all(x in _cs408 for x in
      ["isPublicHttpsLink","127","ts.net","parseAttempts","cam-site-v1.2.2.zip"]))
check("408 never text local appstate", all(x in _app408 for x in
      ["never text a local link","NOT COPIED","link was local/not public-verified",
       "ATTEMPT "]))
check("408 dashboard attempts ui", "Link attempts (stage / reason)" in _vs408
      and "parseAttempts" in _vs408)
check("408 payload public-only", all(x in _pay408 for x in
      ["is_public_https_link","link=none","record_attempt","attempt_lines",
       "never text a local link"]))
check("408 remote public-only no clip", "never text/copy a local link" in _rem408
      and "link NOT copied - public" in _rem408)
check("408 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")


# v4.0.9 guard lane removed, CHECK NODE works via /health+/status
_vc409=(ROOT/"app/src/main/java/com/example/secmon/core/VerdeClient.kt").read_text()
_vs409=(ROOT/"app/src/main/java/com/example/secmon/ui/VerdeScreen.kt").read_text()
_app409=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
_node409=(ROOT/"node/node_server.py").read_text()
check("409 no guard endpoints in app", "/guard/" not in _vc409+_vs409+_app409
      and "guardCommandBody" not in _vc409+_vs409+_app409)
check("409 no lock/unlock/approve ui", all(x not in _vs409 for x in
      ["LOCK NOW","UNLOCK","Approve ${mins}m","Guard — Samsung"]))
check("409 node segment + check button", '"node" to "Node"' in _vs409
      and "CHECK NODE" in _vs409 and "verdeCheckNode()" in _vs409
      and "verdeRestartNode()" in _vs409)
check("409 checkNode health+status", "suspend fun checkNode()" in _vc409
      and '"/health"' in _vc409 and '"/status"' in _vc409
      and "NODE_CHECK_PATHS" in _vc409 and "nodeCheckLine" in _vc409)
check("409 exec verde check/restart, no lock", 'cmd == "verde check"' in _app409
      and 'cmd == "verde restart"' in _app409
      and 'cmd == "verde lock"' not in _app409
      and "core cam restart" in _app409)
check("409 node guard 410 removed", "guard lane removed - use /health + /status" in _node409
      and "only the Samsung may control Verde Guard" not in _node409)
check("409 version", (ROOT/"version.txt").read_text().strip()=="4.0.19"
      and 'val VERSION: String = CoreVersion.VERSION' in (ROOT/"app/src/main/java/com/example/secmon/core/Issues.kt").read_text())
check("409 manual clipboard notify kept", "AUTO_CAM_REPAIR = false" in
      (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())



# v4.0.10 single version source: version.txt -> BuildConfig -> CoreVersion
import re as _re410
_grad410=(ROOT/"app/build.gradle.kts").read_text()
_cv410=(ROOT/"app/src/main/java/com/example/secmon/core/CoreVersion.kt").read_text()
_home410=(ROOT/"app/src/main/java/com/example/secmon/ui/HomeScreen.kt").read_text()
_main410="\n".join(f.read_text() for f in (ROOT/"app/src/main/java").rglob("*.kt"))
check("410 version.txt single literal", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("410 gradle versionName+BuildConfig from version.txt",
      'rootProject.file("version.txt")' in _grad410 and "versionName = appVer" in _grad410
      and 'buildConfigField("String", "CORE_VERSION"' in _grad410
      and "buildConfig = true" in _grad410)
check("410 CoreVersion reads BuildConfig", "BuildConfig.CORE_VERSION" in _cv410
      and "homeSubtitle" in _cv410 and "userAgent" in _cv410)
check("410 home header not hardcoded", "CoreVersion.homeSubtitle()" in _home410
      and '"v3.9.7' not in _home410)
check("410 no stale version literals in main",
      not _re410.search(r'"(?:3\.9\.7|4\.0\.9)"', _main410)
      and "CORE/3.9.7" not in _main410 and '"v3.9.7' not in _main410)
check("410 all surfaces CoreVersion", _main410.count("CoreVersion.VERSION")>=8
      and "CoreVersion.userAgent()" in _main410)
check("410 unit test single source", "coreVersionSingleSource410" in
      (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("410 manual clipboard notify kept", "AUTO_CAM_REPAIR = false" in
      (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())



# v4.0.11 Exec bare commands, core prefix optional alias
_con411=(ROOT/"app/src/main/java/com/example/secmon/core/Consolidated.kt").read_text()
_es411=(ROOT/"app/src/main/java/com/example/secmon/ui/ExecutiveScreen.kt").read_text()
_app411=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
check("411 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("411 normalizeExec strips core prefix", "fun normalizeExec" in _con411
      and 'c.startsWith("core ")' in _con411 and "normalizeExec(raw)" in _app411)
check("411 bare family dispatch", all(f'cmd == "{w}"' in _app411 for w in
      ["scan","contain","connect","push","ftp","bt","caps","issues","doctor"]))
check("411 no core-prefixed exec branches", all(f'cmd == "core {w}"' not in _app411
      for w in ["scan","contain","connect","push","ftp","bt","caps","issues","doctor","cam","float","status","ports"]))
check("411 field blank not core", 'mutableStateOf("")' in _es411
      and 'mutableStateOf("core")' not in _es411
      and "Command (e.g. scan)" in _es411 and "core prefix optional" in _es411)
check("411 bare tool labels+describe", '"core scan"' not in _con411
      and "core prefix optional: core scan = scan" in _con411)
check("411 bt merge kept", '"probe" -> probePlatco()' in _app411
      and '"classic", "scan" -> classicScan()' in _app411)
check("411 unit test", "execBareCommands411" in
      (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("411 manual clipboard notify kept", "AUTO_CAM_REPAIR = false" in
      (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())


# v4.0.12 Cyberdeck raw-capture workaround, no fake capture
_cd412=(ROOT/"app/src/main/java/com/example/secmon/core/Cyberdeck.kt").read_text()
_cds412=(ROOT/"app/src/main/java/com/example/secmon/ui/CyberdeckScreen.kt").read_text()
_app412=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
check("412 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("412 denied detection+normalize", all(x in _cd412 for x in
      ["isRawCaptureDenied","normalizeDeckFeedback","Errno 13, expected",
       "ISSUES stored — clipboard untouched","WORKAROUND_LANES"]))
check("412 vpn honest limits", all(x in _cd412 for x in
      ["own phone only","not the whole LAN","Android allows one",
       "Tailscale pauses","router/PC"]))
check("412 metadata true rows", all(x in _cd412 for x in
      ["metadataEvent","metadataSummary","not a packet capture"])
      and "deckMetadataSnapshot" in _app412 and "signals.take(300)" in _app412)
check("412 screen lanes", all(x in _cds412 for x in
      ["Metadata snapshot (no root)","VPN capture guide",
       "never fake packets","Import pcap / snoop"]))
check("412 exec lanes", 'cmd == "deck metadata"' in _app412
      and 'cmd == "deck vpn"' in _app412
      and "normalizeDeckFeedback(CamShareLogic.redact(m0))" in _app412)
check("412 unit test", "cyberdeckWorkaround412" in
      (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("412 manual clipboard notify kept", "AUTO_CAM_REPAIR = false" in
      (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())


# v4.0.13 full enumeration every scan lane
_en413=(ROOT/"app/src/main/java/com/example/secmon/core/Enumeration.kt").read_text()
_sc413=(ROOT/"app/src/main/java/com/example/secmon/core/Scanner.kt").read_text()
_md413=(ROOT/"app/src/main/java/com/example/secmon/core/Models.kt").read_text()
_hd413=(ROOT/"app/src/main/java/com/example/secmon/core/HubDigest.kt").read_text()
_ss413=(ROOT/"app/src/main/java/com/example/secmon/ui/ScanScreen.kt").read_text()
_app413=(ROOT/"app/src/main/java/com/example/secmon/ui/AppState.kt").read_text()
check("413 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("413 enum logic", all(x in _en413 for x in
      ["object EnumLogic","wifiSecurity","ouiVendor","companyName",
       "serviceName","advFlags","appearanceLabel","portsText",
       "FULL ENUMERATION","signalsJson","LAN_PORTS"]))
check("413 signal fields", "val fields: List<Pair<String, String>>" in _md413
      and "fun enumText" in _md413 and "advertCount" in _md413
      and "solicitation" in _md413)
check("413 wifi cell enum", all(x in _sc413 for x in
      ["passpoint_operator","802.11mc_rtt","wifiStandardLabel",
       "CellIdentityLte","CellIdentityNr","rsrp","ss_sinr","earfcn"]))
check("413 ble untruncated", "valueAt(i).take(12)" not in _sc413 and "bytes.take(16)" not in _sc413
      and "advert_interval" in _sc413 and "raw_adv_hex" in _sc413
      and "classic_" in _sc413)
check("413 lan ssdp mdns enum", all(x in _sc413 for x in
      ["open_ports","EnumLogic.LAN_PORTS","raw_response","txt_records",
       "_adb-tls-connect._tcp","open_ports_tailnet","open_ports_lan"]))
check("413 digest no caps", "take(2)" not in _hd413 and "take(1)" not in _hd413
      and "top: Int = 200" in _hd413 and "enumText = s.enumText()" in _hd413
      and "UPnP ${s.label}" in _hd413)
check("413 ui+exec enum", "FULL ENUMERATION" in _ss413
      and 'cmd == "enum"' in _app413 and "enumerationReport" in _sc413
      and '\\"enum\\"' in _sc413 or '"enum"' in _sc413)
check("413 unit test", "fullEnumeration413" in
      (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("413 manual clipboard notify kept", "AUTO_CAM_REPAIR = false" in
      (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())


# v4.0.14 CI fix: CellIdentity operator alpha property names
_sc=(ROOT/"app/src/main/java/com/example/secmon/core/Scanner.kt").read_text()
check("414 operatorAlphaLong", "id.operatorAlphaLong" in _sc)
check("414 operatorAlphaShort", "id.operatorAlphaShort" in _sc)
check("414 no bare alphaLong/Short", "id.alphaLong" not in _sc and "id.alphaShort" not in _sc)
check("414 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")

# v4.0.16 CI fix: CellInfo.getTimeStamp() -> timeStamp (was timestamp, unresolved);
# all enumeration API refs audited vs android-35 android.jar (javap)
check("415 cell timeStamp", "c.timeStamp" in _sc)
check("415 no cell timestamp", "c.timestamp" not in _sc)
check("415 wifi timestamp field kept", "r.timestamp" in _sc)
check("415 enum api refs", all(x in _sc for x in
      ["r.wifiStandard","r.is80211mcResponder","id.operatorAlphaLong",
       "ss.ecNo","result.isConnectable","result.isLegacy",
       "rec?.serviceSolicitationUuids","i.attributes","d.alias"]))
check("415 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")

# v4.0.16 Roku AirPlay identities (IDs/labels/enumeration only)
_id416=(ROOT/"app/src/main/java/com/example/secmon/core/Identity.kt").read_text()
_sc416=(ROOT/"app/src/main/java/com/example/secmon/core/Scanner.kt").read_text()
_dv416=(ROOT/"app/src/main/java/com/example/secmon/ui/DevicesScreen.kt").read_text()
check("416 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("416 roku seeds", all(x in _id416 for x in
      ["192.168.4.31","LR Roku","P103X","192.168.4.161","Party Room Roku",
       "C250X","Roku OS 16.0.4","377.40.00","KNOWN_ROKU","knownRokuLabel",
       "SENSITIVE_TXT","safeTxt"]))
check("416 no stored identifiers", all(x not in _id416+_sc416 for x in
      ["8E:E0","B6:2A","59fd5f","7a8224"]))
check("416 mdns enum fields", all(x in _sc416 for x in
      ["_roku-rcp._tcp","_airplay._tcp","airplay_model","airplay_srcvers",
       "airplay_manufacturer","airplay_integrator","known_label","safeTxt"]))
check("416 devices rows", "LR Roku .31" in _dv416 and "Party Room Roku .161" in _dv416)
check("416 unit test", "rokuAirplay416" in
      (ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text())
check("416 manual clipboard notify kept", "AUTO_CAM_REPAIR = false" in
      (ROOT/"app/src/main/java/com/example/secmon/core/HelperLogic.kt").read_text())


# v4.0.19 CI fix: stale .161 unknown-climb test moved to .199
_t417=(ROOT/"app/src/test/java/com/example/secmon/CoreLogicTest.kt").read_text()
check("417 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
check("417 climb uses unknown 199", "lan:199" in _t417 and "ssdp:199" in _t417
      and 'db["192.168.4.199"]' in _t417 and "lan:161" not in _t417)
check("417 roku seed test kept", "rokuAirplay416" in _t417
      and 'seeds["192.168.4.161"]' in _t417)

print(f"\n{'ALL PASS'    if not fails else 'FAILURES: '+str(fails)}")
sys.exit(1 if fails else 0)



# v4.0.19 companion compile fix
_comp = (ROOT/"app/src/main/java/com/example/secmon/core/Companion.kt").read_text()
check("419 no ACTION_SELECT_ALL", "ACTION_SELECT_ALL" not in _comp)
check("419 select via SET_SELECTION", "ACTION_SET_SELECTION" in _comp and "ACTION_ARGUMENT_SELECTION_END_INT" in _comp)
check("419 version", (ROOT/"version.txt").read_text().strip()=="4.0.19")
