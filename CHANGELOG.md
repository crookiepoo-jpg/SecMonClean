## v4.1.1 — buttons answer
- Every button shows a press, and its result appears in the banner even when its card is off screen.
- APK Analyzer no longer crashes CORE, and the Pentest APK checks run again. The same fault made every report say "APK checks: 0 findings".
- Pentest: tapping a finding shows its how-to in place, Search says how many match, and Close only shows where it closes something. Verde Refresh reports its result. Submitting a field closes the keyboard.
- Pentest: an iPhone or iPad (port 62078) is named as one, and its port 49152 is no longer reported as exposed UPnP.
- Health: Open Exec opens Exec, Refresh reports what it found, Test checks the helper, Review opens CORE's Android permissions.

## v4.1.0 — noir redesign + core operations overhaul
- Look: near-black surfaces, silver type, crimson as the only accent. Status colours mean status only. No carbon texture, stripes or neon outlines.
- Home is an Overview: one status answer, four recap cards, your devices, then every tool in an icon grid. Icon tab bar.
- Status: Home, Scan, the overlay and the widget share one health rule and one probe. Optional services no longer count as faults, and the bridge counts as up only when a helper is connected.
- Helper: CORE asks for the "Run commands in Termux" permission. It never did, so Android silently blocked every helper start.
- Repair: Contain, Node and the status widget share one check-first command; no path runs a failed repair or push twice.
- Status widget REPAIR works again: core:// links were read as capture files. Links from other apps or web pages now ask before a repair or a Verde token change. Rotation no longer re-runs a link.
- Bridge: the reserved third lane is usable by short repair jobs, no missed wakeups, job state changes are locked, and a dropped hello is retried instead of sticking in legacy mode.
- Security: commands and output no longer pass through cmd.txt/out.txt in public Downloads.
- Scan: LAN ports are probed in parallel, the BLE wait ends once adverts flow, no blocked IO threads. Live probes run together.
- Storage: files are written on one background thread and swapped in whole; the timeline is trimmed at 2 MB.
- Captures are read and parsed off the main thread, with a 64 MB limit.
- Drawing: flat surfaces, no texture bitmaps.

## v4.0.20 — verde cam REMOVED, DVR is camera source
- Verde is server/node only. Removed: Verde tab camera segment (default segment is now Node; segments Node/Intrusion only), floating verde cam overlay + home widget, CamShare/cam-share SMS link + dashboard, cam-site card, `scripts/cam-share/`, FloatCamService/VerdeCamWidgetProvider manifest entries, `core://float` deep link (no-op), Ports cam-tunnel (renamed node-tunnel 127.0.0.1:18788 — same Tailscale SSH :8022 lane, now node/health/intrusion only), Exec `cam`/`cam-share`/`cam-site`/`float` commands (use `verde node` / `node repair`).
- Preserved: mesh/server/node/intrusion, TV display companion, DVR references (DVR analog cameras are the camera source; verde pulls RTSP, DVR stays isolated off main LAN/internet).
- Node (`node/node_server.py` v2.2.0): `/camera/*`, `/snapshot`, `/compute*` answer 410 Gone; cam watchdog/compute threads not started; `/health` `/status` `/security/*` `/power/*` `/update/*` preserved. Dead cam helper code remains in the file but is unreachable via endpoints/threads.
- Legacy ops alias: node restart still queues `core cam restart` until core-tools renames it; labels say Node repair.

## 4.0.19
- Fix CI unit-test compile: ACTION_SELECT_ALL does not exist; select-all via ACTION_SET_SELECTION with 0..len args.

## v4.0.18 — no-ADB tv-display companion: MediaProjection capture FGS + AccessibilityService gesture/global/node input, loopback 127.0.0.1:8796 pair (tv-display companion-code)/frame JPEG q75 max1600 ~15fps/input poll. Verde tab card PAIR/ACCESSIBILITY/START/STOP. Consent dialog every session, accessibility once. Manual-only, no clipboard, token private never shown.
## v4.0.17 — CI fix only: identityConstantRefinementManualLocked used 192.168.4.161 as the unknown-climbing example, but v4.0.16 made .161 a manual-locked seed (100%, Roku OS 16.0.4), so confidence-climb/OS asserts failed in unit tests (run 173). Climb example moved to unknown 192.168.4.199; .161 seed assertions stay in rokuAirplay416. No app behavior change. Manual-only, no clipboard ISSUES, no repeat notifications, conceal/guard deferred.

## v4.0.16 — Roku AirPlay identities: LR .31 TCL P103X + Party Room .161 onn C250X manual-locked seeds, mDNS _airplay/_raop/_roku-rcp enumeration fields (model/manufacturer/integrator/srcvers/fv/protovers, sensitive TXT keys redacted), Devices rows. IDs/labels/enumeration only — AirTunes technique is standalone airtunes-check. Manual-only, no clipboard ISSUES, no repeat notifications, conceal/guard deferred.

## v4.0.15 — CI fix: CellInfo timeStamp (was timestamp, unresolved); all enumeration API refs audited vs android-35 android.jar via javap — Wi-Fi ScanResult fields, cell identity/signal per RAT, BLE ScanResult/ScanRecord, BluetoothDevice/Class, NsdServiceInfo, DhcpInfo/WifiManager all verified present; only timestamp was wrong. Manual-only, no clipboard ISSUES, no repeat notifications, conceal/guard deferred.

## v4.0.14 — CI fix: CellIdentity operatorAlphaLong/Short (was alphaLong/alphaShort, unresolved)

## v4.0.13 — full enumeration, every scan lane
- Cody: all scans Bluetooth/BLE/Wi-Fi/LAN/any = full enumeration. Signal.fields carries every field each OS API exposes; digest row expand, raw BLE list, Exec `enum [ble|wifi|lan|cell|mdns|ssdp|tailnet|all]`, and RF snapshot JSON `enum[]` all render the same complete set. Digest caps removed (all Wi-Fi/cell/LAN rows, BLE top 200, SSDP/mDNS rows added to digest).
- Wi-Fi: SSID/BSSID/vendor-OUI/RSSI/channel/frequency+band/width/center freqs/security decoded (auth+cipher+ESS)/raw capabilities/802.11 standard/802.11mc RTT/passpoint operator+venue/timestamp/distance.
- BLE: un-truncated manufacturer + service data (was 12/16-byte cuts), company name, service UUIDs + assigned names, solicitation UUIDs, AD flags decoded, appearance decoded, PHY/legacy/connectable/bonded/tx, advert count + interval + first-seen, raw advert hex, address vendor/randomized flag. Bonded seed: bond state/type/class/UUIDs/alias. Classic: class raw+label/type/audio/RSSI, merged as classic_* fields.
- LAN: per-host MAC + vendor + open-port enumeration (37 common ports, connect-only own-LAN, service labels), subnet/gateway. SSDP: per-service rows (was deduped by IP) with SERVER/LOCATION/ST/USN/cache/EXT/DATE/boot+config IDs + raw response. mDNS: 22 service types (was 5) + TXT records/host/port service. Cell: per-RAT identity (LTE/NR/GSM/WCDMA/CDMA mcc/mnc/tac/ci/pci/earfcn/bands…) + RSRP/RSRQ/SINR/CQI/TA/ASU/level/alpha names. Verde/TV/tailnet: open-port enumeration.
- Honest limits labelled: randomized MACs flagged not vendor-guessed, ARP MAC only where answered, port service = guess, no raw frames unrooted. Unit test fullEnumeration413. Manual-only, no clipboard ISSUES, no repeat notifications, conceal/guard deferred.

## v4.0.12 — Cyberdeck raw-capture workaround, no fake capture
- Root issue: unrooted Android blocks raw/promiscuous LAN sockets (Errno 13) — expected OS limit, not a CORE failure. Deck feedback now says so plainly instead of FAILED exit=0, and stale "[ISSUES copied to clipboard]" claims in older core-tools output are corrected to stored/clipboard-untouched.
- True lanes: Metadata snapshot button (real current scan rows LAN/Wi-Fi/tailnet/BLE as proto=meta, filterable, no root, labelled not-a-packet-capture); VPN capture guide (VpnService app e.g. PCAPdroid -> export .pcap -> Import; own-phone traffic only, one VPN slot so Tailscale pauses); router/PC Wireshark .pcap import (whole-LAN view); btsnoop import. Capture 30s (Termux) kept, honest PENDING/workaround verdict unrooted.
- Exec: deck metadata|snapshot, deck vpn|workaround. Unit test cyberdeckWorkaround412. Manual-only, no clipboard ISSUES, no repeat notifications, conceal/guard deferred.

## v4.0.11 — Exec bare commands, `core` prefix unnecessary
- Cody: Exec field prefilled `core` — unnecessary. Field now starts blank (e.g. scan); header/section/help/tool labels are bare: scan|contain|connect|push|ftp|bt|caps|issues|doctor.
- Dispatch: ConsolidatedLogic.normalizeExec strips one leading `core ` at runConsole entry, so bare commands work and `core scan` still works as an optional alias for every command (core bt probe = bt probe, core status = status, core crash = crash). `core` alone still lists the family; Termux shell lane (`core repair` etc. via Bridge) unchanged.
- Merges kept functional: bt scan/probe, ftp scan/cycle/host, caps doctor/hashcat args all still dispatch; ftp = family cycle, ftp scan = Pentest panel scan.
- Unit test execBareCommands411. Manual-only cam/connect, no clipboard ISSUES, no repeat notifications, conceal/guard deferred.

## v4.0.10 — wrong-version display fixed, single version source
- Root cause: v4.0.9 installed correctly (version.txt/versionName 4.0.9) but Home header hardcoded "v3.9.7", and Cyberdeck/Bridge/Platco/BLE/NFC/StatusFloat/exports/UA each carried their own stale 3.9.7 literal.
- Fix: version.txt is the ONLY version literal. Gradle reads it into versionName + BuildConfig.CORE_VERSION (buildConfig=true); new CoreVersion reads BuildConfig; Home subtitle, Issues, Bridge, Cyberdeck, Platco, BLE/NFC, StatusFloat, MeshGuard/ShellWatch/OSINT exports and map User-Agent all read CoreVersion. No stale version literal remains in app/src/main (mock-asserted).
- Unit test coreVersionSingleSource410; export/bridge asserts interpolate CoreVersion.VERSION so they cannot go stale again.
- Manual-only cam/connect, no clipboard ISSUES, no repeat notifications, conceal/guard deferred.

## v4.0.9 — Verde Guard lane removed, CHECK NODE fixed
- Root cause: CHECK NODE called POST /guard/check; through the Tailscale SSH tunnel verde sees 127.0.0.1 (local), so the Samsung-only guard gate 403'd "only the Samsung may control Verde Guard" even from the Samsung.
- Guard lane removed (deferred): Verde tab Guard segment -> Node segment (phase/route/version/uptime/battery), LOCK NOW/UNLOCK/Approve/Deny gone, Exec verde lock/unlock gone, VerdeClient no longer fetches guard status, bundled node /guard/* answers 410 guard lane removed.
- CHECK NODE works: GET /health + GET /status via tunnel 127.0.0.1:18788, banner CHECK NODE OK · health HTTP 200 · node version · status HTTP. Exec `verde check` same lane.
- RESTART NODE kept functional: two-tap -> Bridge `core cam restart` (manual, one pass). Exec `verde restart`. Power optimizer kept.
- Manual-only cam/connect, no clipboard ISSUES, no repeat notifications, conceal/guard deferred.

## v4.0.8 — cam-share public-only link + CI unit fix (pair cam-site v1.2.2)
- CI unit failure fixed: AdvertBuilderLogic.cleanLabel("") returned "CORE" (empty -> "CORE-" -> trimmed), expected "CORE-TEST".
- Cam-share/cam-site public-only: unverified public HTTPS = no share minted, no link printed/copied/texted. Local/LAN/tailnet/http links rejected in payload, remote, and CORE extractLink/publicVerified (same RESULT line must carry flag + public link). Messages again/Copy/Share re-check public and clear local links.
- Dashboard link attempts: stage/reason/share-id only (no token, no number) in cam-site + cam-share dashboards and CORE Verde card.
- Exposed share cleanup: cam-site revoke-exposed / CORE Revoke all, then create fresh public-verified link.
- Manual-only cam/connect, no clipboard ISSUES, no repeat notifications, conceal/guard deferred.

## v4.0.7 — bulletproof Bridge helper (pair core-tools v1.4.7)
- Bridge server bind/accept retry with backoff (transient failure never kills Bridge for the session), queue cap 64, duplicate done/chunk-after-terminal ignored, denied/restarts/uptime metrics.
- `shell proof`/`shell job <id>` + Exec `bridge proof|metrics`: server-nonce job echoed by helper = end-to-end queue proof, no arbitrary socket commands.
- Helper engine (both copies identical): lane release in finally, done-report retries x3, loop-iteration exception guard, supervisor restart (already-running exits clean), errors/last-ok/uptime metrics, log rotation 1MB.
- core-tools: `core bridge proof`, `core bridge doctor --proof`, lock/metrics pid + duplicate-helper checks, start retry x3 with wedged-kill between attempts.
- Manual-only cam/connect, no clipboard ISSUES, no repeat notifications, conceal/guard deferred.

## v4.0.6 — Bluetooth debug/develop practice: row-expand fix + GATT explorer + advert builder
- Row expand FIXED: selection moved to AppState (v4.0.5 local remember reset under live 1.5s advert refresh), explicit big Open/Close button per row, detail pinned at top of debugger so expansion is always visible.
- GATT explorer (any row, explicit tap): read-only connect, discover all services, read every readable characteristic (cap 48), decode values (battery/appearance/PnP/HID/text/hex/LE ints), write/notify listed never touched, no bond, serial masked, 25s timeout.
- Advert builder: presets CORE own UUID / Battery 180F / Device Info 180A / manufacturer test FFFF, CORE- label forced (no impersonation), exact AD bytes + 31B budget + plain decode preview, Broadcast 30s hard auto-off, verify on verde/TV/second scan. Practice drills listed in UI.
- Manual-only, no clipboard, no repeat notifications, conceal/guard deferred.

## v4.0.2 — audit top fixes
- AppState in CoreViewModel (AndroidViewModel, applicationContext only, onCleared cancels scopes/stops scanner+bridge); tab rememberSaveable. carbonWeave drawWithCache tile bitmap + ImageShader repeat. BigButton clickable(role=Button), Chip selectable(selected, Role.Tab), Field label clearAndSetSemantics, SectionTitle heading, banner liveRegion, nav Tab semantics. Packet import one cap MAX_EVENTS=2000, imported packets never live-trimmed (LIVE_CAP=500 live only) + unit test. Lint abortOnError/checkReleaseBuilds true + app/lint-baseline.xml. No clipboard ISSUES, no repeat notifications, manual-only cam/connect, conceal/guard deferred.

## v4.0.1 — Push FAILED pre-v1.5 fix
- Push/server-push now queue `core node push && core cam restart` (verde-node v1.5.0 over Tailscale SSH) instead of missing server-push.sh requiring /update/status on old running node. Manual one pass; no clipboard ISSUES, no repeat notifications, conceal/guard deferred.

## v4.0.0 — CoreLogicTest:639 stale version assert fix
- CI testReleaseUnitTest failed 1/65: assert expected ISSUES v3.9.7 while IssuesLogic.VERSION had moved on. Assert now interpolates IssuesLogic.VERSION so it cannot go stale on version bumps. Version 4.0.0. No behavior change; no clipboard ISSUES, no repeat notifications, manual-only cam/connect, conceal/guard deferred.

## v3.9.9 — compile fix MainActivity:267
- Removed try/catch around SecMonApp composable (Compose forbids it); startup failures still CrashFallback, composition crashes logged by CrashGuard uncaught handler. No clipboard, manual-only kept.

## v3.9.8 — crash guards + full ops audit overhaul
CORE crashed with no evidence. CrashGuard installed first in MainActivity, both float services and both widget providers: uncaught handler writes redacted filesDir/crash.log + last_crash.txt (capped 64KB, secrets redacted) before delegating. Startup AppState failure and Compose failure degrade to a readable CrashFallback with the logged cause. Widget/background foreground-service starts, overlay-settings opens, overlay window adds, bridge socket handles, scan FGS start and every coroutine scope (AppState/pentest/scanner/floats) are guarded — one failure = WARN/logged, never a dead app. Exec `crash log` shows last crash. Full ops audit (user-authorized): OpsAuditLogic every lane one owner/best route + retired list (reverse tunnels, LAN fallback, auto loops, duplicate watchdogs, guard/conceal autostart, old MCP, previous zips, clipboard/repeat notify); Exec `ops audit` local report + queues `core pro audit`. No clipboard ISSUES, no repeat notifications, manual-only cam/connect, conceal/guard deferred, ADB flag-only.

## v3.9.7 — Tailscale-max overhaul (pair core-tools v1.4.6)
All operations maximized on the saved 2026-12-19 ACL: Samsung admin outbound to verde/tv/muse, inbound Samsung blocked except muse tcp:8795 MCP, muse direct SSH to verde/tv, key expiry disabled, TV=tv. Ports.probeHosts tailnet-only (Samsung loopback, verde/tv tailnet, LAN never a control fallback) + aclAllows mirror + MCP/muse port map; ProArch actual saved host-grant ACL (tag policy + reverse-tunnel fallback removed), desired adds verde-cam-site + samsung-mcp optional, Exec `tailscale` lane; mesh targets tailnet/loopback only; Executive/Devices/Home tailnet-first labels. ARCHITECTURE.md rewritten. No clipboard ISSUES, no repeat notifications, manual-only cam/connect, conceal/guard deferred, ADB flag-only.

## v3.9.6 — Bridge helper reliability
Helper was terrible: manual-only v3.9.4/5 stripped helper Boot/wake-lock/autostart so Android reaping Termux killed it and nothing restarted it; button jobs queued against a dead helper and went STALE; alive window 15s < 20s longpoll flapped PENDING; start cmd reinstalled helper every start. Fix: explicit tap starts helper if dead (throttled, user-initiated, no loop; cam/connect manual-only unchanged), alive window 45s, token-mismatch named in status, start cmd one-owner without reinstall, embedded engine state metrics + heartbeat. Pair core-tools v1.4.4. No clipboard ISSUES, no repeat notifications, conceal/guard deferred.

## v3.9.5 — buttonExecutionAudit test fix
Stale assert expected Auto-connect; manual-only STALE toast says manual: tap Connect. Test aligned, no behavior change. No clipboard ISSUES, no repeat notifications, manual-only loops, conceal/guard deferred.

## v3.9.4 — cloudflared install ladder + pinggy + Cam website
Payload v1.8.0: pkg log captured (tail in WARN) → official binary arch-mapped ~/bin --version verified; pinggy between cloudflared and localhost.run/serveo; per-provider caps; DIAG arch/dns/outbound on failure. Cam website button + Exec cam-site lane allowlist site|public|status, PENDING names cam-site-v1.1.0.zip. Pair cam-site v1.1.0 + core-tools v1.4.2.

## v3.9.2 — cam-share public tunnel fix (cloudflared)
Payload v1.7.0 auto-installs cloudflared on verde, quick tunnel http2 first, route=cloudflared, verified public before text. Pair core-tools v1.4.1.

## v3.9.2 — professional architecture, everything except mini-PC
Samsung=control, verde=server/camera node, TV=client+sshd; no new hardware. Tailscale ACL tag policy (core-control/node/tv, least-privilege ports, tag-first lockout-safe apply) + SSH key aliases/hardening, desired-state reconcile (parallel probe, drift, one safe heal, re-probe), localhost/tailnet bind audit, metrics JSONL + bridge metrics, versioned deploy ledger (filename==inner version, traversal reject, sha256) + snapshot/rollback tools/config, secrets perm audit 600 (contents never read), config backup keep-7. Exec `pro doctor|reconcile|acl|ssh|metrics|bind|secrets|deploy list|snapshot|rollback|backup` allowlisted via Bridge v2 + Exec Pro card buttons. ARCHITECTURE.md. Pair core-tools v1.4.0 (`core pro …`). No clipboard ISSUES copying, no repeat notifications; conceal/guard deferred, ADB flag-only, no capability lost.

## v3.8.2 — Bridge helper pipeline v2 overhaul (performance soft spot)
- Old: helper slept 2s between polls, ONE serial lane (long scan/repair blocked cam-share), cmd/output via shared files only at job end, two helpers with different locks could both run, unbounded job list, no metrics, watcher republished every 1s.
- New: long-poll dispatch (`shell pollwait`, enqueue wakes helper ~instant), 3 concurrent lanes with 3rd reserved urgent, priority aging (no starvation), inline JOB2, streamed output chunks live on card + cancel kill, pipeline metrics (`shell metrics`, doctor/status, `core bridge metrics`), unified one-owner lock, constant-time token, socket timeouts/TCP_NODELAY, terminal-job pruning, watcher 250ms change-only publish. Legacy poll/done kept; pair with core-tools v1.3.0. No clipboard ISSUES copying, no repeat notifications; conceal/guard deferred, no capability lost.

## v3.8.2 — Exec Run button tappable
- Cody: Exec Run command won't tap. Root cause: command card was below the fold, button clipped by banner/nav and covered by keyboard. Fix: command card FIRST on Exec, big filled 64dp Run button, Field with keyboard Send = run, keyboard/focus dismissed on run, imePadding shell+Exec, banner capped 2 lines tap-to-dismiss, 120dp bottom scroll clearance, Chip touch target 48dp. No clipboard ISSUES copying, no repeat notifications; conceal/guard deferred, no capability lost.

## v3.8.2
- Unit-test fixes: floatCamLogic clampW min 260 (v3.7.7 smaller float), bleGrouping faint tags (-90s) group while stronger unnamed are individual, imeiLuhn valid check digit corrected (…617 valid, …618 invalid). No clipboard ISSUES copying; conceal/guard deferred.

## v3.7.7
- Cam/status float drag unlocked (claim gesture on DOWN, drag anywhere, bigger resize grip, smaller min size).
- BLE: grouping only unnamed faint; individual rows otherwise, top 12; plain scan PHY/legacy settings; BLE section shows real device count.

## v3.7.7 — zero automatic clipboard ISSUES, ALL sources incl cam auto-repair
- Evidence: still copying after v3.7.5; v3.7.4 cam auto-repair copied. Audit: verde-live/hub/gui/tv-sshd/mesh/no-tap/livefix/tv-overhaul/ftp/caps/core-v121 delegate + cam auto-repair shell jobs copy directly via termux-clipboard-set, bypassing delegate shim; old installed CORE/tools also copied. CORE: cam auto-repair terminal now silent store only (no copy, no toast), all other auto paths store-only, manual Copy issues + cam link only. Pair with core-tools v1.2.5 clip-guard (termux-clipboard-set filter, all shell sources). Conceal/guard deferred, no capability lost.

## v3.7.7 — stop ALL automatic clipboard copying of issues
- Cody: stop all clipboard copying of issues. No run — failure or success, CORE app, status/cam floats, bridge doctor, ship build failure, cam-share remote/payload — copies ISSUES to the clipboard anymore. Issues are stored only (in-app lastIssues / ~/downloads/issues.txt / ~/.cam-share-issues.txt). The ONLY issues copy path is manual: Copy issues button in CORE (or typing `issues` / `core issues`). Cam-share link clipboard copy remains allowed (link last, unchanged). Auto-connect pairing-token clipboard fallback removed (pairing file only; manual Copy token button remains). Conceal/guard deferred, no capability lost.

## v3.7.4 — clipboard ISSUES: failures only, short, deduped
- Cody: too much stuff copies to clipboard. Automatic copies now ONLY on failure (success = clipboard untouched, no toast), max 5 deduped failure lines, no OK/counts/boilerplate, identical repeat not re-copied, status-float no longer re-copies every 10s while down (change only), cam-share link never overwritten by ISSUES (link last; stored only), remote/payload/bridge-doctor success copies removed, ship failure paste capped. Manual Copy issues / `issues` still forces a short copy. Conceal/guard deferred, no capability lost.

## v3.7.3 — cam-share text simplified: one tap, fast, works
- Evidence: helper not polling, QUEUED 21s/45s stale, slow/cumbersome. Fix: auto-heal helper BEFORE cam-share (RUN_COMMAND force-start + pairing, throttle bypassed), prewarm public link on Verde open (Text = instant Messages, or tap during warm = Messages auto-opens), cam-share priority in serial helper queue + queued cam-share superseded (no pileup), queue stale verdict 8s, run cap 15s, verde budget 8s with prewarmed persisted-base verify first, remote one-ssh warm path (direct tailnet IP, multiplexed, payload-hash cache, 12s ssh cap). Clipboard ISSUES, conceal/guard deferred, no capability lost.

## v3.7.2 — cam-share text hang fix (113s/300s)
- Root cause: public-route worst case stacked sequential timeouts (Funnel 3x20s + status 3x8s + verify 3x6s + persisted probes + 2 tunnels x 24s wait + verify) past 200s with output captured, so CORE showed RUNNING 113s/300s and no verdict.
- Fix: hard 40s budget on verde public route (deadline-aware funnel/verify/tunnel, fast-fail NOT SENT verdict), 55s hard timeout on Samsung->verde SSH in cam-share-remote, CORE cam-share job fails fast at 75s (not 300s) with stage progress + Cancel button; clipboard ISSUES, conceal/guard deferred, no capability lost.

## v3.7.1 — cam-share girlfriend didn't get text/link
- Root causes: (1) cam-share-remote redacted ALL verde output, so CORE extracted/texted/copied ".../s/REDACTED" — no working link; (2) formatted numbers "(555) 123-4567" were rejected by phoneValid; (3) no tailscale CLI in Android Termux meant Funnel never verified and link was never texted; (4) duplicate Termux-background SMS intent raced CORE's foreground Messages intent.
- Fix: structured CAM_SHARE_RESULT line carries real link to CORE exactly once (human lines/display/logs/ISSUES redacted, /s/REDACTED never accepted); formatted numbers valid; public route order persisted base -> Tailscale Funnel -> MagicDNS probe -> verified HTTPS tunnel fallback (localhost.run/serveo, token+EULA gated, Revoke/stop kills it, CAM_SHARE_NO_TUNNEL=1 opts out); CORE owns Messages intent; clear TEXT READY (tap SEND) / NOT SENT verdicts; Messages again + Copy link + Share link fallback (last link in-memory only, number survives tab switch); clipboard link LAST, ISSUES stored/copied terminal. Conceal/guard deferred, no capability lost.

## v3.7.0 — compile fix AppState.kt:360
- Self-ADB proxy fix log referenced undefined `job.id` (enqueueRemedy returns the queued line, not a job); log now uses that returned line. Mock regression check added. Conceal/guard deferred, clipboard ISSUES preserved, no capability lost.
## v3.7.0 — buttons say save/queued, no action (audit fix)
- Root causes: cam-share verdict below the fold; publishJob clobbered every feedback field (concurrent jobs overwrote cam-share/hashcat/deck results); duplicate taps queued serial jobs behind themselves; deck/hashcat copied ISSUES at QUEUED time; cam-share remote did 6 SSH round trips per tap; Verde/Pentest busy returns were silent; deep-scan/self-ADB/shell/jadx queued unwatched; Home Contain only navigated, GUI opened a dead localhost page; auto-connect overwrote clipboard.
- Fix: verdict above cam-share buttons + Working… + busy guard, global action banner every tab, toast start+terminal, routed feedback (owning card only), duplicate-tap guard, terminal ISSUES only (cam-share link-last kept), cam-share remote one-SSH hash fast path, busy banner/toast, all queue lanes watched via enqueueRemedy, Contain runs, GUI starts gui web then opens. BUTTON_AUDIT.md. Conceal/guard deferred, clipboard ISSUES preserved, no capability lost.
## v3.6.8 — compile fix ScanScreen.kt:179
- Field() NFC write text: onChange is not Field's last parameter, so trailing lambda left `it` unresolved; explicit parenthesised lambda. Mock regression check added. Conceal/guard deferred, clipboard ISSUES preserved, no capability lost.

## v3.6.8 — BLE + NFC weak/not-working fix
- BLE: one continuous low-latency scan (no per-Refresh force-restart = Android scan throttle/0 results), extended-advert/all-PHY settings, classic-inquiry radio throttle, Start/Fix requests Nearby-devices + location, 6s scan wait.
- NFC: live state, always-visible BLE+NFC diagnostics card with Fix BLE / Boost BLE / NFC settings / Write NFC tag remedy buttons, foreground reader NDEF text/URI read + own-tag write, Exec ble fix|boost|status, nfc status|settings|write <text>|clear. Clipboard ISSUES after remedies.

## 3.6.8
- Floating connections/status widget: Home STATUS FLOAT overlay over other apps + home-screen widget (Widgets > CORE > CORE Status), big readable Samsung/verde/TV/Bridge/cam lines, CORE carbon/red decor throughout (matte carbon card, glossy red stripe/border, phosphor title, white text, red pill buttons; verde cam widget restyled to match), drag header, corner resize, collapse to pill, expand, refresh, tap REPAIR queues core repair in CORE, Exec `status float` / core://status, snapshot shared overlay/widget/Home probe, clipboard ISSUES on down ports. Conceal/guard deferred, no capability lost.

## 3.6.8
- CI unit-test fixes helperLifecycleAutoConnect (CoreLogicTest.kt:575), bleSandboxDashboardBeaconTest (:370), issuesClipboardAndBridgeDoctor (:596): stale assertions updated to current intended behavior — BLE sandbox is read-only adverts with explicit-tap Platco read-only GATT probe only (no write/clone/spoof/replay), Bridge doctor/install are `core bridge doctor` / `core bridge install; core bridge doctor` with no mesh-guard/shellwatch lane (conceal/guard deferred). Mock regression checks added. Clipboard ISSUES preserved, no capability lost.

## 3.6.8
- Cam-share link: Approve/Allow + Cam Only removed; elaborate EULA (Terms of Service + Privacy Notice, Meta/Google-style sections, scroll-to-end + checkbox + I Agree/Decline) gates the cam widget server-side (snapshot 403 until accepted). Analytics only on EULA acceptance; decline = no cam, nothing stored. Conceal/guard deferred, clipboard ISSUES preserved, no capability lost.

## 3.6.8
- Platco PR1 identity probe: Scan > Digest > BLE SANDBOX DASHBOARD detail > Probe Platco (Exec `platco probe`) — explicit-tap READ-ONLY GATT reads Device Info manufacturer/model/firmware/hardware/software/PnP ID + Battery + HID info/report-map usage + Generic Access name/appearance; controller vs Xbox confidence scored separately (advert HID 1812 + appearance remote alone = likely controller, Xbox unconfirmed; Microsoft manufacturer/PnP 0x045E + Xbox model + gamepad report-map = CONFIRMED Xbox; non-Microsoft gamepad = controller confirmed, Xbox NOT confirmed). No write/bond/notifications ever; bonding demanded = PENDING pair in Android Settings on Cody tap only; serial masked/never stored; verdict persisted + clipboard ISSUES. Conceal/guard deferred, no capability lost.

## 3.6.8
- Samsung Bridge helper PENDING fix: Auto-connect now starts Termux helper watchdog itself via RUN_COMMAND background (no typing), helper flock one-owner + independent 5s heartbeat + robust socket send (bridge-down no longer kills helper), Boot autostart always installed, doctor drops deferred guard tools. Bridge 47821 CONNECTED Samsung first. Conceal/guard deferred, clipboard ISSUES preserved, no capability lost.

## 3.6.8
- Cam-share TEXT LINK fix: CORE foreground Messages intent (smsto:+sms_body) on verde job completion, public-HTTPS gate (never text local link), link clipboard last / ISSUES stored only, number+token redacted, remote mkdir+arg parse, persisted CAM_SHARE_BASE base.txt.

## 3.6.8
- Virtual Cyberdeck section (Scan > Cyberdeck): Wireshark/Packet Lab + LAN packet capture analysis + Nmap + Hashcat combined. Import .pcap (on-device metadata-only parser: Ethernet/ARP/IPv4/TCP/UDP/DNS/mDNS/SSDP/TLS/HTTP-meta, payload counted never decoded) or btsnoop in one picker; filters + top talkers; Termux `deck` lane (core-tools v1.1.9) status/install/capture/analyze/nmap/hashcat; Nmap profiles discover/services/udp/os own LAN/tailnet scope only (outside REFUSED); Hashcat safe test/status/benchmark/verde + identify, wordlist/mask stays Pentest own-lab gate. Exec deck|cyberdeck|core deck; All-projects cyberdeck tool (legacy 33). Own LAN/tailnet only, read-only, no credential intercept/MITM/deauth. Conceal/guard deferred, clipboard ISSUES preserved, no capability lost.

## 3.6.8
- CI unit-test fix bleGroupingHidesRotatingTags (CoreLogicTest.kt:28): stale assertion expected Platco PR1 CRITICAL; Platco is Cody's Xbox controller, approved/mine, never CRITICAL since v3.5.4. Test now asserts Platco OK/mine/approved and unknown HID still CRITICAL. Mock regression check added. Conceal/guard deferred, clipboard ISSUES preserved, no capability lost.

## 3.6.8
- CI compile fix MeshGuard.kt:114: shell $HOME/$PATH in RESTART_CMD escaped as Kotlin literal (\$HOME/bin:\$PATH), mock+unit regression checks. core repair unchanged. Conceal/guard deferred, clipboard ISSUES preserved, no capability lost.

## 3.6.8
- Screenshot fixes: BLE distance (advert tx power ignored, Platco -78 ~8.9m not 80m), Platco PR1 approved/mine never CRITICAL, Devices KV stacked visible, cam tunnel 18788 auto-repair (core repair + retry), Connect restart = core repair (TV sshd background, no Activity/video interrupt, receiver/proxy included). Conceal/guard deferred.

## v3.6.8 — Digest wall-text fix: one-screen digest first (BLE open, other sections summary rows tap-expand, compact type/detected/tap way-in meta, label/detail truncated), Tag/BLE-sandbox/Classic-BT tools collapsed behind tap detail, nRF advert raw AD behind Show nRF advert detail tap, raw BLE behind chip. No capability lost, Scan CoreStyle, conceal/guard deferred, clipboard ISSUES preserved.

## v3.6.8 — CI unit-test fix: legacy tool count 32 (cam-share + caps-hashcat added, no capability lost), cam-share consent line explicit Allow wording. Conceal/guard deferred, clipboard ISSUES preserved.

## v3.6.8 — Cam-share SMS link merged into CORE: Verde tab create/text/revoke/status + dashboard (connected/viewing devices, access list, revoke per device/all, consented metadata analytics explicit Allow only, Cam Only stores no IP/UA/meta, no covert tracking); bundled cam-share v1.2.0 payload (scripts/cam-share) with storage+compute on verde and Samsung control dashboard via cam-share-remote.sh queued via Bridge, public HTTPS Tailscale Funnel auto-attempt with honest setup WARN (viewer needs no LAN/tailnet once public-verified), token/link redacted in CORE feedback/ISSUES; Exec cam-share auto|create|text <number>|status|dashboard|public|revoke|revoke-device <id>|log|stop; All-projects cam-share tool. Widget only, no CORE access. Scan CoreStyle, OSINT map, floating verde cam, Hashcat kept, cam tunnel 127.0.0.1:18788 only, conceal/guard deferred, clipboard ISSUES preserved, updates in place, no capability lost.

## v3.5.0 — Hashcat lab lane: Pentest HASHCAT section (local hash identify MD5/NTLM/SHA1/224/256/384/512/bcrypt/crypt prefixes + mode/confidence, status/install, benchmark, safe test md5(core-lab), wordlist/mask own-lab only, verde remote check) queued via Bridge to Termux `caps hashcat` (core-tools v1.1.6); Exec caps hashcat|hashcat|core hashcat; All-projects caps-hashcat tool. Own hashes/lab only, no capture modes, no credential theft. Scan CoreStyle, OSINT map, floating verde cam kept, cam tunnel 127.0.0.1:18788 only, conceal/guard deferred, clipboard ISSUES preserved, updates in place, no capability lost.

## v3.5.0 — CI compile fix MapScreen tap hit-test: pointerInput size is IntSize (no minDimension) -> minOf(size.width,size.height); distFrac explicit Double. No capability change; OSINT map/floating verde cam/Scan CoreStyle kept, cam tunnel 127.0.0.1:18788 only, conceal/guard deferred, clipboard ISSUES preserved.

## v3.5.0 — OSINT map real functionality + investigations: tap ring/badge = cluster detail, tap row = signal case (identity confidence/tier/device/OS/evidence/next-evidence, sightings, timeline, case notes persisted, manual label lock 100% never overwritten, approve-mine, watch live RSSI, export case JSON to Downloads/secmon-bridge + copy case, investigate rescan/steps); pinch zoom + drag pan + double-tap zoom + +/-/reset-view; layer toggles WiFi/BLE/Cell/LAN persisted (LAN counted + listed, never plotted); refresh actually scans with status + clipboard ISSUES; 5x5 tiles geographically aligned to rings (tileFrac/tilePxFor) filling portrait; status pill no overlap; nearest list tappable. Range/RSSI only, no fake bearings. Scan-tab CoreStyle, floating verde cam kept, cam tunnel 127.0.0.1:18788 only, conceal/guard deferred, clipboard ISSUES preserved, updates in place, no capability lost.

## v3.4.1 — Scan-tab design system across all CORE: CoreStyle CSS-like tokens (spacing/radii/type/semantic colours) + ScreenHeader/EmptyText in Theme.kt, extracted from Scan/Digest (phosphor 24sp header + verdict Pill, Dim subtitle, MetricBox, SectionTitle, carbon Card); applied Home/Verde/Devices/Exec/Pentest/Map/Network/Packet Lab/Panels/Setup/Timeline + float window/home widget native colours mirror tokens. Carbon/red high contrast, floating verde cam kept, cam tunnel 127.0.0.1:18788 only, conceal/guard deferred, clipboard ISSUES preserved, updates in place, no capability lost.

## v3.4.0 — Floating verde cam widget: overlay window over other apps (drag header, corner resize, expand/collapse/close, snapshot to Pictures/CORE-verde, BOOST/BALANCED/QUALITY), foreground service, overlay permission flow, home-screen AppWidget toggle + pinned shortcut + core://float, Exec float/cam float/float stop. Cam tunnel 127.0.0.1:18788 only, conceal/guard deferred, clipboard ISSUES preserved, updates in place, no capability lost.

## v3.3.1 — CI unit-test fix (47 tests, 5 failed in v3.3.0): verdeLogic tunnel-only endpoint/route, executive posture flag-only wording, overhaul mesh targets allow loopback cam tunnel, mesh health label Exposed — ADB flagged open, fusion canonicalizes cam-tunnel/verde sightings to verde identity. Cam SSH Tailscale 127.0.0.1:18788 only, no external node port, conceal/guard deferred, clipboard ISSUES preserved, no capability lost.

## v3.3.0 — Samsung new-ports: whole cam operation (control/health/stream/restart/watchdog) migrated to Tailscale SSH :8022 tunnel to verde tailnet 100.86.112.88/MagicDNS verde; Samsung endpoint only 127.0.0.1:18788, no LAN cam path, no external node listener (node binds localhost, NODE_BIND honoured). Ports.kt single map receiver:8787 proxy:15557 bridge:47821 verde web:8080 TV ssh:8022+sshd:2222 wired through Home/Exec/digest/Devices/Scanner/server-push/hub. Cleartext config adds 127.0.0.1 (tunnel+GUI). Mock dead checks revived. Conceal/guard deferred, ADB flag-only, clipboard ISSUES preserved, no capability lost.
## v3.2.1 — CI unit-test fix: Home cam in HOME_TOOLS, layout reconcile test uses current ids, hub zip refs restored. No capability lost.
## v3.0.0
- Simplify, lose NO capability: Home one screen (no scroll) = Live 3-device digest + 5 buttons Scan|Contain|Connect|Push|Issues (was 8 cards/21 buttons). Mesh Security/Live/Remedy/Toolchain/Health/Attention/Safe/Tools cards merged into Scan>Contain detail; FTP detail Scan>Pentest, Packet Lab snoop Scan>Packet Lab. Exec one family core scan|contain|connect|push|ftp|bt|caps|issues|doctor; All-projects 30 buttons -> 9 core rows, all 30 legacy tools + every old command kept as aliases (tool <id>, help). CONSOLIDATION.md capability checklist keep/merge/retire single owner, capabilities retired 0.
- Contain/Connect restart+verify: verde node :8788 + TV sshd :8022 via helper/mesh-guard Tailscale/SSH + SimpleSSHD :2222 routes, VERIFY PASS/FAIL, clipboard ISSUES. ADB flagged only, left running, never auto-disabled (adb-off fix buttons/cmd retired, aliases return flag line).
- Preserved: Bridge auto-connect Samsung first no-type, shell-listener flag in Scan, FTP cycle, Packet Lab snoop, mesh contain, Tailscale push, clipboard ISSUES, no fake bearings, own-LAN scope, carbon/red theme, same package/signing/update in place. Fixed unescaped $HOME/$PATH Kotlin templates in queued commands.

## v2.16.0
- Live connections home card: 3 devices ports/RSSI/positioning, tap detail, LIVE + Optimize verde buttons; Exec live|verde-live|verde-optimize.
- Verde-live Termux engine (live 2s loop + verde-optimize), direct file placement ~/bin/live etc. Tools 28->30, mesh-guard ref v1.1.3.

## v2.15.2
- Shell-listener flag for all web/apps: Packet Lab + Home Mesh Security flag rows/count when a web server/app spawns a shell or creates a listener (React2Shell-style). ONE Mesh Security Scan includes shell evidence (shell-port probe 4444/1337/31337/... on Samsung/verde/TV LAN+tailnet + Termux shellwatch.json fusion: ss/proc parent-child, web log patterns, authorized_keys/cron/boot baseline). Levels SHELL-LISTENER EXPOSED / WEB-SHELL WARN / LISTENER WARN / UNKNOWN (blocked, never clean) / OK. Tap flag = evidence + Contain (snapshot/alert/quarantine, reversible, never kills unknown). Exec shellwatch status|scan|watch|contain|verify; All-projects shellwatch tool (28 tools, dedupe: mesh-guard owns mesh containment, shellwatch owns flag). Pairs with shellwatch-v1.0.0 Termux engine. Helper fix: Bridge job lifecycle QUEUED->RUNNING->DONE/FAILED/STALE with timeouts, output tail on Mesh card (all feedback surfaces), stale queued jobs failed safe never run late, exit!=0/PENDING = FAILED. One-tap Auto-connect CORE<->Termux (pairing file import mode 600 + clipboard, heartbeat CONNECTED, rotation no typing, token never displayed), Copy helper cmd + Doctor buttons, helper --install/--doctor + Termux:Boot autostart or honest PENDING. mesh-guard v1.1.0 contain remediates: Tailscale proxy recognition, self-ADB proxy clear, Private DNS UNKNOWN, tailnet TCP fallback, TV debugging OFF identity-verified + verify, service restarts SSH->tailnet->ADB route reported, VERIFY PASS only when EXPOSED cleared.

## v2.14.0
- Mesh Security: 3-device (Samsung/verde/TV) detection + containment card on Home — ONE Scan, ONE Contain when WARN/EXPOSED, tap-device detail + fix buttons, router checklist. Exec mesh-guard status|scan|contain|verify; All-projects mesh-guard tool (27 tools, dedupe: one owner, extends connect/mesh, no shield/gate, no competing watchdog). Pairs with mesh-guard-v1.0.0 Termux engine (reversible contain, verify-after, snapshots).

## v2.13.0
- FTP scan simplified: Pentest > FTP is ONE big FTP SCAN button (auto full-LAN timed cycle 10s/host, one targeted host at a time), one progress line + Stop, one-screen counts EXPOSED/WEAK/OK/CLOSED/FILTERED + worst rows first. Packet sequence/fix/single-IP/interval/export behind tap-row detail only. Same read-only own-LAN engine/verdicts/Exec ftp commands; hub-ftp v1.1.0 no-args.

## v2.12.0
- FTP probe as a scan: Pentest > FTP Scan (full-LAN default known hosts + bounded /24 tcp/21 sweep, single-IP one-off), read-only sequence banner/FEAT/SYST/USER anonymous/PASS only if 331/TYPE I/EPSV-PASV/QUIT, verdicts EXPOSED/WEAK/OK/CLOSED/FILTERED, tap-row packet sequence + fix, Export ftp-scan.json. Timed host cycle: one targeted host per interval (5/10/30/60s chips, default 10s), deep probe, row update, advance, pause/resume/stop, progress x/y + countdown, closed skips fast, no parallel hammering. Exec ftp scan|host <ip>|cycle [sec]|cycle pause|resume|stop|export|status. All-projects adds ftp-scan tool (hub-ftp-v1.0.0.zip, 26 tools). Dedupe: extends Pentest cleartext-FTP finding into deep probe, one engine shared CORE/HUB design; no brute force/upload/delete/list.

## v2.11.0
- Toolchain capabilities: Exec All-projects Toolchain group (Caps doctor / Go smoke / Node smoke / Docker status) via Bridge to Termux `caps` (toolchain-capabilities-v1.0.0.zip); exec caps doctor|go|node|docker|verde|install; Verde host check button (ssh verde versions, Docker READY only on docker info proof). Dedupe: one caps tool, no duplicate runtime buttons. Honest Docker: unrooted Android has no local daemon; CLI + remote DOCKER_HOST + proot-distro lane.

## v2.10.2
- Fix CI compileReleaseUnitTestKotlin CoreLogicTest.kt:298 Int/Byte mismatch: 0xFF in byteArrayOf advert fixture -> 0xFF.toByte() (255 exceeds Byte range; main compile had passed). Audit all main+test Kotlin byteArrayOf/Byte contexts: no other out-of-range byte literal.

## v2.10.1
- Fix CI compileReleaseKotlin syntax error Scanner.kt:569 (missing + between JSON string segments in packetlab RF snapshot). Audit: no other adjacent-string pattern in Packet Lab code; explicit Uri type on share-import extra.

## 2.10.0 — Packet Lab (Wireshark loop, snoop-first)
- Scan > Packet Lab: continuous loop view folding live BLE/classic scan
  events into timestamped packet rows (pause/resume/clear), Wireshark
  filter chips btsmp/bthci_cmd/bthci_evt/btatt + text/address filter,
  tap-row detail hex+decode. Extends v2.8/v2.9 BLE sandbox + advert
  debugger; no duplicate scanner (dedupe audit).
- Primary source Android Bluetooth HCI snoop log: import btsnoop_hci.log
  via file picker or share/open into CORE; guidance in-app (Developer
  Options HCI snoop ON, toggle Bluetooth, pair own device, import).
  Parses btsnoop records, HCI command/event/ACL, L2CAP, SMP pairing
  (Request/Response/Confirm/Random/Public Key/DHKey Check/Failed),
  ATT, Encryption Change. Export packetlab.json/csv to
  Downloads/secmon-bridge for HUB/btcap fusion.
- CVE-2018-5383 research view: pairing timeline, Public Key validation
  verdict unknown/pass/continued, patch note. Read-only own captures;
  no injection/exploit/deauth/clone.
- Exec: packetlab status|loop|pause|export|clear. Exec All-projects
  adds btcap tool (hub-btcap-v1.0.0.zip). RF snapshot carries packetlab
  export pointer for HUB fusion.

## 2.9.0 — Bluetooth package: classic inquiry (ACTION_FOUND name/RSSI/class/bonded) finds headphones invisible to BLE scan, classic+BLE merged per address with name/class enrichment, name-source verdicts (advert vs bonded cache vs classic vs omitted), nRF-style advert inspector (raw AD structures: flags/name/tx/UUIDs/service-data/manufacturer company/appearance, PHY, legacy, connectable), Scan BLUETOOTH PACKAGE card, exec bt classic|debug|export, RF snapshot classic array for HUB; sandbox unchanged (read-only, pair via Settings)
## 2.8.0 — sandboxed BLE dashboard: Scan BLE SANDBOX card (read-only adverts, no connect/write/clone/spoof/replay), Platco PR1 labelled Xbox controller + Pair via Android Settings UI only, live meter rows, own CORE-SAMSUNG beacon broadcast test HIGH tx 30s auto-off (non-connectable, own UUID only), labels in local prefs, exec ble dash / beacon test

## 2.7.0 — all-out safe intuitive: IntuitiveLogic next-action (exposed ADB/proxy first, then scan/bridge/verde/review) + mesh health score + identity tiers; Home DO-THIS-NEXT + metric boxes; buttons/boxes polish (16dp radius, gradient filled, 42dp chips, StatusDot/ConfidenceBar/MetricBox); identity household seeds locked + plain-language line; Exec tool boxes; Scan metric header; hub-tags tool (18 deduped); own-device only

## 2.6.0 — safe overhaul/streamline: OverhaulLogic dedupe (source+id strongest-wins) shared by Scanner/AppState, material-change publish (RSSI>=2dB), mesh probes parallel (8 own targets, was 7 sequential), WAN IP cached 5min, symbiotic heal tool replaces duplicate mesh-fix-verde (still 17 tools), CONSOLIDATION audit updated; own-device only, no new attack surface

## 2.5.2 — BLE live meter: animated RSSI bar + dBm/~m/zone (CLOSE/ROOM/FAR/FAINT) + closer/farther trend on every BLE row (digest + raw), 1.5s live tick while scanning (no scan restart), range only no bearing

## 2.5.1 — BLE 0 fix: every Refresh force-restarts low-latency scan (stale callback cleared), onScanFailed/startScan errors surfaced + auto-retryable, bonded devices in digest, BLUETOOTH_CONNECT requested, BLE diagnostics line in Scan (state/perm/Location/last advert), scan waits 3s for adverts

# Changelog

## 2.5.1 — tag sniff + broadcast: BLE tag classification (Eddystone/iBeacon/FindMy-like/SmartTag-like/tracker/FastPair, passive advert only), NFC foreground reader (UID masked + techs), own CORE-SAMSUNG BLE beacon toggle (off default), sensor export to HUB (rf tags/beacon, Bridge tag/beacon cmds, hub tags -> ~/.hub-fusion)

## 2.4.2 — Fix-button repair: remedy jobs watched live (queued/running/done+output), helper-not-polling PENDING + exact start command, feedback under buttons, robust adb-off + port-closed verify, auto meshCheck
## 2.4.1 — build fix: executivePostureAndReport expects 8 pipelines (self-ADB proxy pipeline added in 2.3.6); no feature change

## 2.4.0 — consolidation: all projects one CORE (Exec > All projects, 17 deduped buttons: Samsung/Security/Mesh-HUB/TV/Verde; Tailscale proxy recognition folded in; CONSOLIDATION.md duplicate audit)

## 2.3.6 — one-button self-ADB + proxy fix remedy on Home (direct clear + Bridge self-ADB mDNS auto-connect, identity-verified, verify); carbon/red theme kept

## 2.3.5 — carbon + glossy red diagonal stripe theme (photo ref): stripe on cards/nav/map panels, red section bars, white high-contrast text

## 2.3.3 — carbon dark mode: procedural 2x2 twill carbon-fibre weave app-wide + map panels, pure-white high-contrast text, bright accents
## 2.3.2 — tactical satellite theme — Mesh upgrade incorporated (shield/gate removed)
- Devices Mesh + Exec connection manager now show direct mesh status:
  verde node :8788, verde ssh :8022 tailnet, TV ssh :2222, TV receiver
  :8787, Samsung mesh proxy :15557, LAN ADB exposure. No shield/gate.
- Gate open/close buttons + commands retired (honest "removed" reply);
  Exec buttons: Mesh proxy start, Mesh upgrade TV+verde (Bridge-queued).
- Posture/digest wording: LAN ADB open = exposed, no shield auto-off;
  debugging OFF steady-state. Pair with mesh-upgrade-v1.0.0.zip.

## 2.3.0 — Constant signal identification
- Persistent identity DB (identity-db.tsv): every refresh fuses OUI/mDNS/SSDP/DHCP/ports/BLE/WiFi evidence; device+OS confidence only climbs; manual Xbox .24/.30 locked 100% never overwritten; Devices shows ID%/OS/next evidence.

## 2.2.0 — OSINT map overhaul (rings, not fake dots)
- Signals no longer plot as dots at hash-spread angles (fake bearings);
  WiFi/BLE/Cell draw as clustered range RINGS around you with count
  badges (B/W/C). Ring = "somewhere this far out", direction unknown.
- LAN/mDNS/SSDP/Tailscale/Verde/TV hosts never plotted geographically;
  counted in the readout, detail stays in Digest/Network.
- Map is full-screen: one status pill, ⌖/↻/⚙ chips, controls behind ⚙,
  readout collapsed to one tappable line. Approved/mine still hidden
  here only. Tile cache/crash guards from 2.1.2-2.1.4 preserved.

## 2.1.4 — osintCrashGuards unit-test fix
- CI testReleaseUnitTest failed at CoreLogicTest:91: safeRange(9999)
  snapped to widest range 320 instead of default. Corrupt/out-of-band
  stored ranges now fall back to 160; plausible legacy values still snap.
- radiusFrac(NaN, 0) pinned unknown signals to map edge (1.0); unknown
  estimate now plots near centre (0.06), invalid range defaults to 160.
- Reproduced locally (kotlinc/JUnit): 29 tests, 1 failure before, all
  29 pass after. Extra safeRange boundary asserts added.

## 2.1.3 — MapScreen compile fix
- fetchTiles: bare `return` inside coroutineScope lambda (prohibited, CI
  MapScreen.kt:280) -> `return@coroutineScope`. Audited all bare returns:
  remaining ones are in named functions, inline lambdas (runCatching/map/
  use/let), or already labelled (@withContext/@LaunchedEffect/@Column/
  @forEach/@detectDragGesturesAfterLongPress/@runCatching).

## 2.1.2 — OSINT crash guards
- Tile fetch failures are isolated per tile; map stays live offline/corrupt cache/OOM-safe bounded decode.
- Null/invalid location, coarse permission, stale range/base/widget prefs, huge signal lists guarded.

## 2.1.1 — CI build fix (run 49672355504) + error capture
- Root cause was 2 unit-test failures, not compile: (1) digest omitted
  BLE section when no BLE seen — HubDigest now emits OK placeholders for
  BLE/WiFi/Cell/LAN so all 10 sections always show; (2) VerdeLogic
  guardCommandBody used org.json (Stub! on JVM) — now pure string JSON.
- ship.sh extracts e:/FAILED/FAILURE/What went wrong/Caused by/Assertion
  (never stack tail); workflow splits Unit tests vs Build, drops
  --stacktrace so logs show the real error first.

## 2.1.0 — whitehat executive upgrade, Console UI removed
- Exec tab replaces Console (ConsoleScreen deleted; stale saved nav
  reconciles console->exec via defaults). Bridge stays internal backend.
- Executive.kt: ScopeGuard (own LAN/tailnet authorized, public refused
  info-only), connection-manager nodes, 7 authorized pipelines, posture
  score/grade, offense/defense playbooks, executive report generator.
- Executive screen: posture dashboard, offense (pentest/deep/import),
  defense (Guard LOCK/CHECK/UNLOCK, Safe Mode), connection manager +
  Bridge toggle + two-tap ADB gate open 15m / gate close (queued via
  Bridge, honest feedback), pipeline Run buttons, server/streaming
  shortcuts, report generate/copy/share (persisted).
- Internal commands: exec report, conn status, pipe <id>, gate open|close,
  scope <host>. Same package/signing/repo, updates in place, keys blank.

## 2.0.1 — build fix + audit (capability / ease / effectiveness)
- Fix CI failure: DevicesScreen local fun calling @Composable KV extracted
  to top-level @Composable AdbKv. No other local composable helpers remain.
- Ease: Home tools now land on the exact segment (OSINT/Network/Pentest/
  Timeline) instead of generic Scan/Devices; camera mode chip shows selected.
- Effectiveness: Home runs mesh check on entry (ADB/WAN verdict real, not
  "?"); unchecked WAN no longer false-WARNINGs the digest; NFC row shows
  real adapter state; mesh check cached 60s + de-duplicated.
- Safety UX: RESTART NODE and LOCKDOWN are two-tap confirm.
- Performance: digest rows + fused devices remembered (no recompute per
  recomposition); Home tick 5s.

## 2.0.0 — unified product: SecMon + Verde Portal + HUB
- One Samsung app, 5 tabs: Home digest / Scan (Digest·OSINT·Network·Pentest)
  / Verde (Camera·Guard·Intrusion) / Devices (group·Mesh·Timeline) / Console.
- HUB v3.1 digest ported in-app: all sections, color-coded, BLE grouped
  (rotating tags collapse), way-in + detected source, sane distance, cell decode.
- Verde Portal merged: token login LAN→tailnet, camera snapshot + modes,
  Guard Samsung-only commands with banner feedback, Intrusion Center,
  power optimizer. Node endpoints preserved; node_server.py (Guard v1.6)
  + HUB scripts included in zip.
- Devices/Mesh: group table, ADB shield check verde/TV, WAN lookup, fused
  devices + Approve. Console: digest/verde/mesh commands + chips.
- Same package/signing/repo: updates in place over SecMon 1.3.4.
  Cleartext scoped to verde/TV/router IPs only (network security config).

## 1.3.4
- Bridge RF live pull: `rf live [sec] [interval]` JSON-lines BLE/Wi-Fi/cell/NFC + diagnostics/fixes; `rf diag|status`, wifi/cell/nfc aliases. Console rf/rf live. NFC status (tag tap foreground only).

## 1.3.4
- BLE scan export: Console/Bridge `ble scan [sec]` / `ble export` JSON (name/address/RSSI/kind/services/manufacturer/tx/connectable/bonded, classic bonded included) for HUB dashboard import; writes Downloads/secmon-bridge/ble.json.

# SecMon changelog

## 1.3.4 — hardcore device discovery, all sensors, Wi-Fi on/off
- Sensors: Wi-Fi BSSID/RSSI/channel/width, BLE services/tx, cell serving+neighbours,
  LAN sweep + ARP MACs + DHCP gw/dns/lease, mDNS (NsdManager), SSDP/UPnP,
  Tailscale VPN + verde tailnet/LAN node, TV vantage ports, GPS stationary status.
- Fusion: same IP/MAC across sensors merges to one device card, confidence
  boosted per sensor, sensors listed. Approved/mine hidden OSINT/Home only,
  still in Network/Pentest. New/unknown stays unapproved until approved.
- Off-Wi-Fi mode: LAN reports off-wifi honestly; cellular + Tailscale + BLE/cell
  discovery keeps running. Own network only, no deauth/tracking others.

## 1.3.0 — OSINT map + pentest performance/ease overhaul
- Map: memory+disk tile cache, parallel fetch of misses only, 4s timeouts,
  previous tiles stay up while loading (no flicker/blank), plotted points
  precomputed, freshest location + ↻ Loc/↻ Scan, tile status/error line,
  Signals/Rings/Show-mine layer toggles persisted, legend, nearest readout
  with per-source counts. Approved/mine still hidden OSINT-only.
- Pentest: ONE tap runs (button label = own-LAN scope confirmation), live
  progress bar + phase + elapsed, plain-English verdict + "fix first",
  severity filter + findings search, pinned first, hosts/library/phase-order
  collapsed until asked (drag-reorder preserved), LazyColumn (was composing
  every finding/host/library entry at once). Approved/mine labelled, still
  shown in Pentest. Share/copy report + bridge deep scan unchanged.
- Engine/scanner perf: no reverse-DNS stalls, shorter timeouts, bounded
  concurrency, overlapping scans dropped, identical signal lists no longer
  recompose every screen, BLE map synchronized.

## 1.2.11 — Approve buttons visible feedback
- Identify-mine candidates already approved now show ✓ Approved; tap toggles remove. Every Approve/Approve-all/Approve-mine tap shows feedback banner with saved key count. Synchronous persistence, MAC/SSID/id normalization.

## 1.2.9 — approve mine: own network/extenders out of OSINT noise
- Console `approve mine` / `identify mine`: identifies connected SSID/BSSID,
  same-SSID mesh/extender BSSIDs, gateway, this phone, LAN hosts; numbered
  list, `approve mine all` or `approve mine 1,3` to pick. Network section:
  Identify mine + Approve mine all + per-candidate/per-row Approve/Unapprove.
- Approved BSSIDs/SSIDs/MACs/IPs saved persistently (Store). Approved/mine
  hidden from OSINT Map (Show mine toggle to peek) + Home attention only.
- Pentest findings and Network/LAN still show approved gear in full,
  labelled Approved/mine — no suppression there, real exposure stays visible.
- Manage: `approved list`, `approved clear`. Help: Pentest phase help
  "Approve mine (noise control)" + README how-to.

## 1.2.1 — Console RUN button + highlight/copy everywhere
- Fix: Console command field had no visible Enter — the tall drag-chip list
  pushed Run off-screen. Command + big mint ▶ RUN (56dp) now pinned under the
  header, always above the keyboard (imePadding); keyboard Send submits too.
- Tap a quick chip = runs it immediately; drag-reorder moved behind
  "⠿ Reorder chips" toggle. Command history ↑Prev/↓Next + recent-command
  chips; field clears after run, command echoed ("> cmd") in output, output
  appends + auto-scrolls instead of overwriting.
- Every input field audited: visible action button beside each (Console RUN,
  command search Go, library/APK search, Vault Store, IMEI Decode, TV
  endpoint Save) + IME Send/Search/Done submits. No keyboard-only submits.
- Highlight + copy app-wide: selectable text (long-press, drag handles, Copy)
  on Console output, pentest findings/hosts, library entries, phase help,
  reports, Timeline, Network details, APK results, Vault entries, map
  readout + MGRS, KV values. Explicit Copy buttons: Copy all + Share
  (Console), Copy finding/target, Copy IP/MAC/host, Copy report/last report,
  Copy entry, Copy package/details, Copy readout, Timeline Copy all.
- Gestures kept distinct: text selection on text areas; drag-reorder only on
  ⠿ handles/tiles (map readout drags by its ⠿ header now).

## 1.2.0 — drag-and-drop + plug-and-play ease of use
- Drag-and-drop everywhere: Home tool tiles, bottom nav (sideways), Console quick
  chips, Pentest phase cards — long-press, lift (scale/shadow/haptic), live swap,
  order persisted. Undo + Reset layout on Home. Findings pin-to-top (persisted).
- Map readout widget: drag with snap anchors + clamp, position/width persisted,
  Snap home button.
- Plug-and-play setup wizard (first run, re-runnable Home/Console `setup`):
  permissions one-by-one with why, scanning on, bridge token by clipboard +
  helper --doctor guidance, optional TV Agent endpoint, pentest scope.
  Auto-skips steps already done; no permission blast on first launch.
- Home health checklist (scan/bridge/helper/permissions/setup) with one-tap Fix.
- Console command search; plain labels, big targets, empty states with action.
- All v1.1 pentest/library functionality retained.

## 1.1.0 — streamlined pentest + Android check library
- Pentest screen (Home tool + Network button, bottom nav unchanged): scope-confirm
  gate (own LAN only), one-tap Run with phases/progress/cancel, persisted results.
  1 Recon (own /24 sweep, MAC/vendor) 2 Top-port connect + banner (rate-limited)
  3 Passive Wi-Fi audit (encryption/WPS/evil-twin) 4 Exposure findings ranked
  CRITICAL→INFO with evidence + fix + library link. APK checks folded in
  (dangerous perms, exported surface, debuggable/backup/cleartext, overlay).
- Bridge deep scan: nmap via Termux straight bridge (command shown), output parsed
  into findings; graceful skip if helper offline.
- Report export: markdown share; Timeline entry per run.
- Android pentest check/reference library (26 entries): exported components, deep
  links, WebView JS bridges, insecure storage, cleartext, backup/debuggable,
  provider permissions, tapjacking, accessibility, root/debug posture, TLS pinning,
  hardcoded-secret patterns, ADB exposure, BLE, NFC + network/Wi-Fi checks.
  Searchable/filterable by category/severity; findings link to entries.
- How-to everywhere: every library entry has Use it / Steps in SecMon / Reading
  results / Fix; phase help in Pentest screen; README pentest quick-start.
- Boundary: detection, safe validation on own device/apps/network, education only.
  No exploit code, no privilege escalation, no credential attacks/theft, no
  deauth/jamming, no bypass tooling for third-party apps, no other-network targeting.

## 1.0 (clean rebuild)
Fresh implementation, not a patch on v0.57. Single-activity Compose, ui/core/data layers,
one theme-token file, every text field through one visible-text component.
Home situation + Safe Mode, Wi-Fi/BLE/cell/LAN scanning with per-source status,
OSINT hybrid street map (100ft-3+blk, range-ring signal plotting, floating readout),
Network discovery + abstract topology, Console with command chips, straight Termux
bridge (paired token, localhost), Keystore Vault (new format), Network Core, APK
Analyzer quick-look with jadx via Bridge, Timeline case log.

## 1.0.1
Fix compile: AppState setScanning/setSafeMode clashed with property setters (platform declaration clash) — renamed updateScanning/updateSafeMode.

## v3.2.0 — verde cam consolidated: Home Cam button (live :8788 status, tap = core cam restart + Verde stream), detached watchdog lane, ADB-fix per-device last resort identity-verified flag-only. No capability lost.

## v3.8.2
Repeat notifications stopped: one toast gate, same message suppressed until change or 5 minutes; foreground notifications silent/alert-once. No clipboard ISSUES copying.

## v4.0.6
- Advert debugger rebuilt: tap starts BLE scan, live tap-row inspector, structured AD decode with plain-English explanation per field, verdict (likely/zone/connectable/name-source/address privacy), malformed-advert warning, raw hex. Read-only.
