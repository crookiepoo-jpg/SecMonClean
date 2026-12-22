## v4.0.20 — verde cam REMOVED, DVR is camera source
- Verde is server/node only. Removed: Verde tab camera segment (default segment is now Node; segments Node/Intrusion only), floating verde cam overlay + home widget, CamShare/cam-share SMS link + dashboard, cam-site card, `scripts/cam-share/`, FloatCamService/VerdeCamWidgetProvider manifest entries, `core://float` deep link (no-op), Ports cam-tunnel (renamed node-tunnel 127.0.0.1:18788 — same Tailscale SSH :8022 lane, now node/health/intrusion only), Exec `cam`/`cam-share`/`cam-site`/`float` commands (use `verde node` / `node repair`).
- Preserved: mesh/server/node/intrusion, TV display companion, DVR references (DVR analog cameras are the camera source; verde pulls RTSP, DVR stays isolated off main LAN/internet).
- Node (`node/node_server.py` v2.2.0): `/camera/*`, `/snapshot`, `/compute*` answer 410 Gone; cam watchdog/compute threads not started; `/health` `/status` `/security/*` `/power/*` `/update/*` preserved. Dead cam helper code remains in the file but is unreachable via endpoints/threads.
- Legacy ops alias: node restart still queues `core cam restart` until core-tools renames it; labels say Node repair.

## v3.9.7 — buttonExecutionAudit test fix
CI failed CoreLogicTest:1017: stale assert expected Auto-connect in STALE toast. Manual-only loops changed it to manual: tap Connect (already asserted in manualOnlyLoops394). Aligned buttonExecutionAudit, no behavior change. No clipboard ISSUES copying, no repeat notifications; conceal/guard deferred.

## v3.9.4 — cloudflared install ladder + pinggy + Cam website
Evidence: PUBLIC-VERIFIED False, serveo refused, cloudflared pkg outcome invisible. Fix: cam-share payload v1.8.0 — pkg install output captured to ~/.cam-share/cloudflared-install.log (tail in WARN, update+retry once), else official GitHub binary arch-mapped to ~/bin with --version verify; tunnel ladder cloudflared → pinggy (ssh -p 443 a.pinggy.io, *.pinggy.link) → localhost.run → serveo, per-provider wait/verify caps, failure DIAG arch/dns/outbound; public gate/EULA/token/revoke unchanged. Verde cam-share card gains Cam website / Site public / Site status via Bridge allowlist site|public|status (missing controller = honest PENDING naming cam-site-v1.1.0.zip); Exec `cam-site site|public|status` allowlisted, other cam-site args refused. Pair cam-site v1.1.0 + core-tools v1.4.2. No clipboard ISSUES copying, no repeat notifications; conceal/guard deferred, ADB flag-only, no capability lost.

## v3.9.2 — cam-share public tunnel fix (cloudflared)
Root cause: cloudflared was only used if already present and was never installed on verde, so public attempts fell through to localhost.run/serveo SSH tunnels with no verified URL (PUBLIC-VERIFIED False). Fix: payload v1.7.0 auto-installs cloudflared on verde (`pkg install -y cloudflared`, pkg update+retry once, install time extends deadline), quick tunnel first over http2/TCP, route=cloudflared, public /healthz verified before any text; localhost.run/serveo remain fallback. First run caps raised (remote ssh 190s, CORE 200s, progress+Cancel); warm prewarmed route still seconds. Pair core-tools v1.4.1. No clipboard ISSUES copying, no repeat notifications; conceal/guard deferred.

## v3.9.2 — professional architecture, everything except mini-PC
Samsung=control, verde=server/camera node, TV=client+sshd; no new hardware. Tailscale ACL tag policy (core-control/node/tv, least-privilege ports, tag-first lockout-safe apply) + SSH key aliases/hardening, desired-state reconcile (parallel probe, drift, one safe heal, re-probe), localhost/tailnet bind audit, metrics JSONL + bridge metrics, versioned deploy ledger (filename==inner version, traversal reject, sha256) + snapshot/rollback tools/config, secrets perm audit 600 (contents never read), config backup keep-7. Exec `pro doctor|reconcile|acl|ssh|metrics|bind|secrets|deploy list|snapshot|rollback|backup` allowlisted via Bridge v2 + Exec Pro card buttons. ARCHITECTURE.md. Pair core-tools v1.4.0 (`core pro …`). No clipboard ISSUES copying, no repeat notifications; conceal/guard deferred, ADB flag-only, no capability lost.

## v3.8.2 — Bridge helper pipeline v2 overhaul (performance soft spot)
- Old: helper slept 2s between polls, ONE serial lane (long scan/repair blocked cam-share), cmd/output via shared files only at job end, two helpers with different locks could both run, unbounded job list, no metrics, watcher republished every 1s.
- New: long-poll dispatch (`shell pollwait`, enqueue wakes helper ~instant), 3 concurrent lanes with 3rd reserved urgent, priority aging (no starvation), inline JOB2, streamed output chunks live on card + cancel kill, pipeline metrics (`shell metrics`, doctor/status, `core bridge metrics`), unified one-owner lock, constant-time token, socket timeouts/TCP_NODELAY, terminal-job pruning, watcher 250ms change-only publish. Legacy poll/done kept; pair with core-tools v1.3.0. No clipboard ISSUES copying, no repeat notifications; conceal/guard deferred, no capability lost.

## v3.8.2 — zero automatic clipboard ISSUES, ALL sources
- Cam auto-repair silent (no copy/toast); install core-tools v1.2.5 clip-guard too — it filters ISSUES from verde-live/hub/gui/delegates/every shell job. Manual Copy issues + cam-share link only. Conceal/guard deferred.

## v3.8.2 — cam-share text simplified: one tap, fast, works
- Evidence: helper not polling, QUEUED 21s/45s stale, slow/cumbersome. Fix: auto-heal helper BEFORE cam-share (RUN_COMMAND force-start + pairing, throttle bypassed), prewarm public link on Verde open (Text = instant Messages, or tap during warm = Messages auto-opens), cam-share priority in serial helper queue + queued cam-share superseded (no pileup), queue stale verdict 8s, run cap 15s, verde budget 8s with prewarmed persisted-base verify first, remote one-ssh warm path (direct tailnet IP, multiplexed, payload-hash cache, 12s ssh cap). Clipboard ISSUES, conceal/guard deferred, no capability lost.

## v3.7.2 — cam-share text hang fix (113s/300s)
- Root cause: public-route worst case stacked sequential timeouts (Funnel 3x20s + status 3x8s + verify 3x6s + persisted probes + 2 tunnels x 24s wait + verify) past 200s with output captured, so CORE showed RUNNING 113s/300s and no verdict.
- Fix: hard 40s budget on verde public route (deadline-aware funnel/verify/tunnel, fast-fail NOT SENT verdict), 55s hard timeout on Samsung->verde SSH in cam-share-remote, CORE cam-share job fails fast at 75s (not 300s) with stage progress + Cancel button; clipboard ISSUES, conceal/guard deferred, no capability lost.

## v3.7.1 — cam-share girlfriend didn't get text/link
- Root causes: (1) cam-share-remote redacted ALL verde output, so CORE extracted/texted/copied ".../s/REDACTED" — no working link; (2) formatted numbers "(555) 123-4567" were rejected by phoneValid; (3) no tailscale CLI in Android Termux meant Funnel never verified and link was never texted; (4) duplicate Termux-background SMS intent raced CORE's foreground Messages intent.
- Fix: structured CAM_SHARE_RESULT line carries real link to CORE exactly once (human lines/display/logs/ISSUES redacted, /s/REDACTED never accepted); formatted numbers valid; public route order persisted base -> Tailscale Funnel -> MagicDNS probe -> verified HTTPS tunnel fallback (localhost.run/serveo, token+EULA gated, Revoke/stop kills it, CAM_SHARE_NO_TUNNEL=1 opts out); CORE owns Messages intent; clear TEXT READY (tap SEND) / NOT SENT verdicts; Messages again + Copy link + Share link fallback (last link in-memory only, number survives tab switch); clipboard link LAST, ISSUES stored/copied terminal. Conceal/guard deferred, no capability lost.

## v3.7.1 — compile fix AppState.kt:360
- Self-ADB proxy-fix log: undefined `job.id` replaced with enqueueRemedy returned line. Conceal/guard deferred, clipboard ISSUES preserved, no capability lost.

## v3.7.1 — BLE + NFC weak/not-working fix
- BLE: one continuous low-latency scan (no per-Refresh force-restart = Android scan throttle/0 results), extended-advert/all-PHY settings, classic-inquiry radio throttle, Start/Fix requests Nearby-devices + location, 6s scan wait.
- NFC: live state, always-visible BLE+NFC diagnostics card with Fix BLE / Boost BLE / NFC settings / Write NFC tag remedy buttons, foreground reader NDEF text/URI read + own-tag write, Exec ble fix|boost|status, nfc status|settings|write <text>|clear. Clipboard ISSUES after remedies.

# CORE v3.7.1 — button execution audit
Buttons v3.7.1: every tap shows running + verdict where tapped (cam-share verdict above buttons, global action banner, toast), routed feedback no clobber, duplicate taps not queued twice, terminal ISSUES only, cam-share remote hash fast path. See BUTTON_AUDIT.md.
 — Virtual Cyberdeck + Samsung new-ports, cam via Tailscale SSH only
Status float v3.7.1: Home STATUS FLOAT = floating connections overlay (Samsung/verde/TV/Bridge/cam, big readable, carbon/red decor, drag/resize/collapse, REPAIR tap). Home-screen widget: long-press home > Widgets > CORE > CORE Status (FLOAT toggles overlay, REPAIR queues core repair, tap card opens CORE). Exec `status float`, deep link core://status. Allow Display over other apps once.
Cyberdeck v3.7.1: Scan > Cyberdeck combines Wireshark/Packet Lab + LAN
capture analysis (import .pcap metadata-only / btsnoop, filters, talkers,
Termux `deck capture`) + Nmap profiles (own scope only) + Hashcat lab.
Exec `deck status|capture|nmap|hashcat`. Own LAN/tailnet, read-only.
Cam control/health/stream/restart/watchdog ONLY over Tailscale SSH :8022
to verde tailnet 100.86.112.88 (MagicDNS verde); Samsung dials only the
local tunnel end 127.0.0.1:18788. No LAN cam path, no external node
listener (verde node binds localhost). Ports map: Samsung receiver:8787
proxy:15557 bridge:47821 cam-tunnel:18788 · verde ssh:8022 web:8080 ·
TV ssh:8022 sshd:2222. Exec: `ports` / `cam` + `core scan|contain|
connect|push|ftp|bt|caps|issues|doctor` (old commands = aliases).
Home: Live 3-device digest + Scan|Contain|Connect|Push|Cam|Issues.
Design v3.4.1: Scan-tab CoreStyle tokens + ScreenHeader on every tab, float widget colours mirror tokens.
OSINT v3.7.1: tap ring/badge/row = investigation case (identity confidence, timeline, case notes, manual label lock, watch, export JSON); pinch/drag/double-tap zoom-pan; WiFi/BLE/Cell/LAN layer toggles; refresh scans with feedback. Range/RSSI only, LAN counted not plotted. Floating verde cam: Verde tab FLOAT CAM (allow Display over other
apps once) — drag/resize/expand/collapse/close/snapshot/modes over other
apps; home-screen widget Widgets>CORE>Verde Cam Float tap toggles;
Pin home shortcut in Verde tab; Exec `float` / `float stop`.
Digest v3.7.1: one-screen digest first, BLE separated/open, other sections tap-expand summary rows, nRF advert detail behind tap. Cam-share v3.7.1: Verde tab SMS widget-only link + dashboard (connected/viewing devices, access list, revoke per device/all), analytics explicit Allow only, Funnel public HTTPS auto/honest setup, token hidden in CORE. Exec `cam-share dashboard|text <number>|revoke`. Platco probe v3.7.1: Scan > Digest > BLE SANDBOX DASHBOARD detail > Probe Platco (Exec `platco probe`) read-only GATT Device Info manufacturer/model/PnP + Battery + HID report-map; controller/Xbox confidence separate, advert alone never confirms Xbox, no write/bond/notifications, pairing Settings-only on your tap, serial masked, clipboard ISSUES. ADB flagged only, left running. Conceal/guard deferred. See CONSOLIDATION.md.

# CORE 2.9.0 — whole-Bluetooth package: classic BT discovery (headphones/speakers that never BLE-advertise) + bonded names/class, merged one row per device, nRF-style advert debugger (raw AD decode, company/service/appearance, PHY/legacy, name-source verdicts), sandboxed read-only — was 2.8.0 — sandboxed BLE dashboard + own-beacon broadcast test (HIGH tx 30s auto-off, Platco=Xbox label/pair via Settings) — was 2.7.0 all-out safe intuitive batch: DO-THIS-NEXT one-tap Home card, metric boxes, polished buttons/boxes (16dp, role=Button, centred), identity tiers + confidence bars + household seeds locked (Samsung/verde/TV/router/Xboxes), mesh health score, HUB tags tool (18 deduped), Exec tool boxes — was 2.6.0 safe overhaul
Unified redesign. Same package `com.example.secmon` + same stable signing
keystore + same repo (`secmon-clean`) = **updates in place over SecMon**,
prefs/token/layout/approvals survive. Verde Portal and HUB are no longer
separate front doors: their functionality lives in CORE tabs; the verde
node server (`node/node_server.py`, Guard v1.6 / node v2.1 endpoints) and
HUB Termux scripts (`scripts/hub/`) ship in this zip, endpoints preserved.

## Tabs (5, never more)
- **Home** — digest verdict, Verde/ADB/Bridge state, health Fix list,
  attention, Safe Mode, drag-reorder tools.
- **Scan** — Digest (HUB v3.1 one-screen, all sections BLE/WiFi/Cell/LAN/
  WAN/ADB/Verde/TV/SecMon/NFC, color-coded, BLE grouped, way-in + detected
  source per row, tap to expand) · OSINT Map · Network · Pentest.
- **Verde** — Camera (snapshot poll, boost/balanced/quality) · Guard
  (LOCK NOW/UNLOCK/CHECK/RESTART/APPROVE/DENY, power optimize) ·
  Intrusion Center (events, ack-all, intrusion ON/OFF, lockdown).
  Token login via cam tunnel `127.0.0.1:18788` (Tailscale SSH :8022),
  token Keystore-encrypted, deep-link `core://connect?token=…`
  (legacy `verdeportal://connect` still works).
- **Devices** — group table (Samsung parent, verde/TV peers), Mesh state
  (shield/gate removed: verde node/ssh, TV ssh/receiver, proxy, LAN ADB
  exposure) + WAN, fused scan devices with Approve, Timeline.
- **Exec** (v2.1, replaces Console UI) — whitehat executive offense/defense:
  posture score/grade, pentest/deep-scan/import, Guard LOCK/CHECK/UNLOCK,
  Safe Mode, connection manager (Samsung parent, verde/TV peers, router,
  WAN), Mesh proxy start / Mesh upgrade TV+verde via Bridge, 7 pipelines
  (RF assess · pentest deep · investigate · mesh verify · server push ·
  stream · report), executive report generate/copy/share. Bridge remains
  internal backend; internal commands `exec report`, `conn status`,
  `pipe <id>`, `mesh check|proxy start|upgrade`, `scope <host>` (own LAN/tailnet only,
  public targets refused info-only).

## Preserved, not duplicated
- SecMon RF/BLE/cell/NFC scanner, Bridge `rf live`/`ble export` JSON for HUB,
  pentest + library, OSINT map, Vault, Network Core, APK Analyzer.
- Verde node endpoints exactly: `/health /api/login /status
  /camera/snapshot|stream|mode|health /security/* /guard/* /power/*
  /update/*`. Server-push updates verde; Portal app can be retired once
  CORE camera/guard verified on-device (keep until then).
- HUB digest logic ported to `HubDigest.kt` (grouping, verdict, way-in,
  sane distance, cell carrier decode); `hub` CLI still in `scripts/hub/`.
- Approved/mine hidden OSINT/Home attention only; Pentest + Network/LAN
  still show them. ADB listed, never auto-used; debugging OFF steady-state.

## Ship (exact SecMon 4-part, zip only)
```bash
ls ~/downloads/core-v3.7.1.zip
unzip -o ~/downloads/core-v3.7.1.zip -d ~/downloads/secmon-clean
cat ~/downloads/secmon-clean/version.txt  # must read 3.8.2
bash ~/downloads/secmon-clean/scripts/ship.sh
bash ~/downloads/secmon-clean/scripts/install-core.sh
```
APK auto-downloads exact version, opens at exact file; tap Update manually
(installer hangs if auto-launched). Signing keys left blank as directed;
release falls back to stable committed debug keystore.


---
# SecMon clean 1.3.4
Fresh rebuild — not a patch on the v0.43-v0.57 line. Kotlin + Jetpack Compose,
package com.example.secmon (installs over existing SecMon with same signing key).

## OSINT map + pentest (1.3.0)
- Map: cached tiles (memory+disk), parallel fetch, no flicker on range/base
  change, 100ft/1/2/3+blk, Hybrid/Satellite/Streets, Signals/Rings/Show-mine
  layers, legend + tile status, floating nearest readout. Approved/mine
  hidden on OSINT only; Pentest + Network/LAN still show them.
- Pentest: one tap "Run my-LAN pentest" (that tap confirms own-LAN scope),
  progress bar, verdict + fix-first, filter/search findings, share report.
  Library/hosts/phase order expand on tap; drag-reorder still works.

## Ease of use (1.2.1)
- Console: type command, tap big ▶ RUN (or keyboard Send). Tap a chip to run
  it instantly. ↑Prev/↓Next walks command history.
- Highlight/copy: long-press output, findings, library text, reports,
  timeline, host details, map readout to select + copy; Copy buttons
  throughout (Console also Copy all + Share). Drag-reorder stays on ⠿
  handles/tiles so it never fights text selection.
- Every field has a visible action button beside it — nothing needs the
  keyboard Enter key alone.

## Ease of use (1.2)
- First run: setup wizard, one step at a time, done steps auto-skipped.
  Re-run: Home tool "Setup wizard" or Console `setup`.
- Drag-and-drop: long-press Home tiles / bottom nav / Console chips / Pentest
  phase cards and drag; order saves. Home Undo/Reset layout if you mess it up.
- Map readout: drag it, it snaps and remembers. Findings: Pin to keep on top.
- Home Health checklist: anything broken shows a one-tap Fix.

## Screens
Home (situation, scan, attention, Safe Mode, grouped tools) | Network (discovery,
abstract topology) | OSINT Map (hybrid street map, 100ft/1/2/3+blk, signals on
range rings, floating readout, MGRS~) | Timeline (case log) | Console (visible
input, chips, bridge status/shell run/token rotate).
Panels: Vault, Network Core, APK Analyzer (jadx via Bridge), Safe Mode info.

## Architecture
ui/ screens + Theme tokens + AppState (state hoisting) · core/ Scanner, Bridge,
Vault, Geo, Apk, ScanService · data/ Store. No god files; each screen one file.

## Bridge
Console [Copy token] -> Termux:
  termux-clipboard-get | tr -d '\n' > ~/.secmon_token && chmod 600 ~/.secmon_token
  cp scripts/termux-bridge.sh ~/ && bash ~/termux-bridge.sh --setup
  bash ~/termux-bridge.sh --doctor
  tmux new -s secbridge 'bash ~/termux-bridge.sh'
Then Console: bridge status / shell run <full Termux syntax>.

## Migration from old SecMon
- Same package: installs over the top if signed with same key.
- Vault format is NEW (alias secmon_clean_v1): export old Vault before installing
  if it holds anything you need. (Cody's old Vault was empty/test.)
- Rotate bridge token on first run (Console: token rotate, then clipboard install).

## Roadmap / omitted deliberately
- OSM building footprints/cameras: omitted in clean v1 (tile labels carry streets/
  buildings); add as layer once map core is proven on-device.
- Room database, Shizuku, WiGLE/OpenCellID: omitted; Store is prefs+timeline file.
- BundleVerifier signed case bundles: omitted pending real public key.
- SS7/silent SMS/IMSI catching/other-device tracking: never — carrier/LE only.

## Build
GitHub Actions (gradle 8.9, JDK 17) testReleaseUnitTest + assembleRelease.
Signing via KEYSTORE_BASE64/KEYSTORE_PASSWORD/KEY_ALIAS/KEY_PASSWORD secrets.

## Approve mine — cut OSINT noise (own network/extenders)
1. Join home Wi-Fi, Start scan, Refresh.
2. Console: `approve mine` — lists connected AP, same-SSID extenders,
   gateway, this phone, LAN hosts.
3. `approve mine all`, or pick: `approve mine 1,3`. (Or Network →
   Identify mine → Approve per item.)
4. Result: approved gear disappears from OSINT Map + Home attention.
   It STILL shows in Pentest findings and Network/LAN (Approved/mine) —
   pentest is never suppressed. Map "Show mine" peeks temporarily.
5. Manage: `approved list`, `approved clear`, Network row Unapprove.

## Pentest quick-start (own LAN, end to end)
Goal: find what your home network exposes and fix the worst first. ~2 minutes.
1. Join your home Wi-Fi. Home → **Pentest** (or Network → Pentest this network).
2. Read Scope, tap **Confirm scope: my own LAN**. Run stays honest: active
   probes only go to your current Wi-Fi /24, rate-limited, no logins/exploits.
3. Tap **▶ Run pentest**. Watch phases: 1 Recon (hosts/MAC/vendor) →
   2 Ports & banners → 3 Wi-Fi audit (passive) → 4 Exposure & ranking.
   Cancel anytime; partial results still rank.
4. Read findings top-down (CRITICAL first). Example good/bad:
   - CRITICAL "ADB open" on the TV = debugging left on; anyone on Wi-Fi gets a
     shell. Fix: TV Settings → debugging OFF, re-run to verify it disappears.
   - HIGH Telnet/FTP/SMB = cleartext or file-sharing exposure; disable/patch.
   - INFO HTTPS = expected service; just confirm it is yours.
5. Tap any finding → library entry with Use it / Steps / Reading results / Fix.
6. Optional deep scan: Console bridge status (helper alive) → Pentest →
   **Deep scan (bridge)** runs `nmap -sV --top-ports 100 -T4 <your>/24` in
   Termux (command shown on screen) → **Import bridge nmap output** merges
   service versions into findings. Helper offline? Native results still count.
7. **Share report** exports markdown (findings, evidence, fixes, hosts).
   Run is logged to Timeline; last report persists on the Pentest screen.
8. Fix the top finding, re-run, confirm it is gone. Repeat weekly.

### Android pentest library — how to use
Pentest screen → **Android pentest library**: search (e.g. "adb", "webview"),
filter by category (Network/Wi-Fi/Android app/Device/Radio) or severity.
Tap an entry for: what it is, when to use it, exact SecMon taps/commands
(incl. bridge/Termux grep over jadx output), how SecMon detects it safely,
evidence fields, how to read results (good vs bad), fix, and references
(OWASP MASVS/MASTG, CWE, CVE). APK Analyzer + Pentest findings link straight
to the matching entry.

### Pentest boundary (read this)
Detection, safe validation on your own device/apps/network, and education
only. No weaponized exploit code, no privilege-escalation payloads, no
credential attacks or theft, no deauth/jamming, no bypass tooling for
third-party apps, no SS7/IMSI, no targeting networks you do not own.

Hashcat lab (v3.7.1): Pentest > HASHCAT or Exec `caps hashcat status|test|benchmark|verde|identify <hash>`; wordlist/mask own-lab only via core-tools v1.1.6 `caps hashcat`.

## v3.8.2
Repeat notifications stopped: one toast gate, same message suppressed until change or 5 minutes; foreground notifications silent/alert-once. No clipboard ISSUES copying.
