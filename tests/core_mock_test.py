#!/usr/bin/env python3
"""CORE 2.0.0 mock: structure, endpoint preservation, digest mirror, hygiene."""
import math, pathlib, re, sys
ROOT = pathlib.Path(__file__).resolve().parent.parent
fails = []
def check(name, cond):
    print(("PASS " if cond else "FAIL ") + name)
    if not cond: fails.append(name)

check("version 2.0.0", (ROOT/"version.txt").read_text().strip() == "2.0.0")
check("no .gitignore", not (ROOT/".gitignore").exists())
check("stable keystore present", (ROOT/"debug.keystore").stat().st_size > 1000)
gradle = (ROOT/"app/build.gradle.kts").read_text()
check("same package updates in place", 'applicationId = "com.example.secmon"' in gradle)
check("debug signing fallback", 'signingConfigs.getByName("debug")' in gradle)
manifest = (ROOT/"app/src/main/AndroidManifest.xml").read_text()
check("deep links core+verdeportal", 'android:scheme="core"' in manifest and 'verdeportal' in manifest)
check("cleartext scoped config", "networkSecurityConfig" in manifest)
nsc = (ROOT/"app/src/main/res/xml/network_security_config.xml").read_text()
check("cleartext only verde/tv/router", all(ip in nsc for ip in
      ["192.168.4.26","100.86.112.88","192.168.4.23"]) and 'cleartextTrafficPermitted="false"' in nsc)

node = (ROOT/"node/node_server.py").read_text()
for ep in ["/health","/api/login","/status","/camera/snapshot","/camera/stream",
           "/security/events","/security/ack","/security/intrusion","/security/lockdown",
           "/guard/status","/guard/command","/guard/check","/guard/unlock",
           "/power/optimize","/update/status"]:
    check(f"node endpoint {ep}", ep in node)
client = (ROOT/"app/src/main/java/com/example/secmon/core/VerdeClient.kt").read_text()
for ep in ["/api/login","/status","/security/events","/guard/status","/camera/snapshot"]:
    check(f"client endpoint {ep}", ep in client)
check("token keystore encrypted", "AndroidKeyStore" in client and "AES/GCM" in client)

layout = (ROOT/"app/src/main/java/com/example/secmon/core/Layout.kt").read_text()
check("nav 5 tabs", '"home", "scan", "verde", "devices", "console"' in layout)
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
print(f"\n{'ALL PASS' if not fails else 'FAILURES: ' + str(fails)}")
sys.exit(1 if fails else 0)
