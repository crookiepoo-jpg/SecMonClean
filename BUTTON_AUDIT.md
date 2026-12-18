# CORE v3.7.0 button audit — no dead / save-only buttons

Cody report 2026-12-18: "Lots of buttons when I hit them just say save…"
(cam-share card screenshot). Root causes found and fixed:

1. **Feedback below the fold** — cam-share verdict rendered after all
   buttons, off-screen. Now verdict is ABOVE the buttons, busy label
   "Working…", plus a global action banner above the bottom nav on
   every tab and a toast on job start + terminal verdict.
2. **Feedback clobbering** — `publishJob` wrote every job line into
   every feedback field every second; any concurrent job (cam
   auto-repair, mesh) overwrote the cam-share/hashcat/deck result.
   Now routed: only the owning card updates (`HelperLogic.feedbackRoute`).
3. **Duplicate-tap pile-up** — helper is serial; re-tapping queued the
   same long job again behind itself. Now same-label queued/running =
   "already running — not queued twice"; cam-share has a busy guard.
4. **QUEUED clipboard copy** — deck/hashcat copied ISSUES at queue time
   ("Issues copied" toast, no outcome). Now ISSUES copy at terminal
   DONE/FAILED/STALE with the verdict (cam-share link-last preserved).
5. **Slow cam-share remote** — every tap did 6 SSH round trips pushing
   the payload. Now one SSH hash-check; push skipped when verde payload
   is current. ServerAlive timeouts added.
6. **Silent busy returns** — Verde Connect/Refresh/commands and Pentest
   returned silently when busy. Now banner + toast "busy — wait".
7. **Unwatched queue calls** — deep scan, self-ADB proxy fix, shell
   ping/run, jadx queued directly with no watcher/verdict. All now go
   through `enqueueRemedy` (QUEUED→RUNNING→DONE/FAILED/STALE + ISSUES).
   Only `enqueueRemedy` itself calls `bridge.enqueue` (mock-asserted).
8. **Navigation-only / dead-page buttons** — Home Contain only navigated
   (now runs contain + navigates); GUI OPS CENTER opened a possibly-dead
   localhost page (now starts `gui web 8790` watched, then opens).
9. **Auto-connect clipboard clobber** — pairing token overwrote clipboard
   (could erase a cam-share link) and re-entry spawned watchers. Now
   pairing-file lane only, clipboard only if file write failed, 20s guard.

Audited lanes (all real execution + verify/feedback): Home
Scan/Contain/Connect/Push/Cam/Status Float/Issues/GUI; Verde
Connect/Refresh/Float/Pin/cam-share create/text/dashboard/status/
public/log/revoke/revoke-device, camera modes, Guard/Intrusion commands
(HTTP verdict + ISSUES); Scan Digest Fix/Boost BLE, NFC, Tag/Beacon,
Platco probe, Classic, Contain, Caps/Bridge/Auto-connect/Doctor;
Cyberdeck status/install/capture/nmap/hashcat/import/export; Pentest
run/FTP/hashcat/deep-scan/import; Packet Lab import/pause/export/shell;
Devices fix chips/verify/approve; Exec run/report/issues; Panels
vault/jadx/safe; Map layers/rescan/case/export; Setup grants/save.
Legit save-only actions kept and labelled as such: approve/label,
case note, vault store, layout order, TV endpoint save, copy chips
(each shows ✓/feedback where tapped). Conceal/guard deferred.
