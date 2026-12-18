# CORE v3.0.0 consolidation — simplify, lose NO capability
Cody 2026-12-17: eliminate waste only. Retired = duplicate cards /
buttons / entry points. Kept = every engine, detail access, and
every old Exec command as an alias. Single owner per capability.

## Home (one screen)
Live 3-device digest + exactly 5 buttons: Scan | Contain | Connect |
Push | Issues. Was 8 cards / 21 buttons / 6 sections (scroll).
Exec All-projects: 30 buttons -> 9 core rows. Exec was 8 cards /
18 buttons -> posture + core family + command box + report.

## Dedupe audit (keep / merge / retire, single owner)
| Capability | Was | v3.0.0 | Owner |
|---|---|---|---|
| Live 3-device digest | Home Live card + Exec nodes + Devices mesh | merge | Home digest; detail Scan>Contain |
| Mesh Security scan/contain | Home card + Exec + Devices fix chips | merge | Scan>Contain; core scan/contain |
| Shell-listener flag | Home rows + Packet Lab card + tool | merge | core scan (flag in Scan); detail Packet Lab + Contain |
| Remedy proxy/self-ADB | Home Remedy card + Exec pipe + tool | merge | Scan>Contain remedy; alias fix proxy |
| Toolchain caps x6 | Exec Toolchain group 6 buttons | merge | core caps (+go/node/docker/verde/docker-alt aliases); Caps doctor in Contain |
| FTP scan/cycle | Pentest card + tool + Exec cmds | keep detail | Scan>Pentest FTP; core ftp |
| Packet Lab snoop | Scan>Packet Lab + btcap tool | keep detail | Scan>Packet Lab; core bt |
| Bridge auto-connect/doctor | Home 4 buttons + Exec + Devices | merge | Home Connect (Samsung first, no-type); core connect/doctor; detail Contain |
| Verde optimize/live | Home Live buttons + 2 tools | merge | Scan>Contain; core contain |
| Health/Attention/Safe/Setup/Vault/NetCore/APK/layout | Home cards+tools list 13 | merge | Scan>Contain More/Health/Attention |
| DO-THIS-NEXT + metric boxes + digest card + scan card | Home x4 | retire (duplicate of digest+5 buttons) | Home digest; IntuitiveLogic kept, used in Devices/Exec posture |
| Exec Offense/Defense/Connection/Pipelines cards | Exec x4 duplicating Scan/Verde/Home | retire buttons, keep engines | Scan>Pentest, Verde tab, core family, pipe <id> aliases |
| All-projects 30 buttons | Exec list | retire buttons, keep tools | 9 core rows + tool <legacy-id> aliases |
| ADB debugging-OFF fix buttons/cmd | Home/Exec/Devices + adbOffCmd | retire action, keep flag | ADB flagged only, left running, never auto-disabled; adb-off-* aliases return flag line |
| Executive report | Exec card | keep | Exec Report; alias exec report |
| Posture score | Exec card | keep compact | Exec posture line |

## Capability checklist — every pre-v3 function mapped
Tabs kept: Home, Scan (Digest/Contain/Packet Lab/OSINT/Network/
Pentest), Verde (camera/Guard/intrusion), Devices (group/Mesh/
Timeline), Exec (core family + command box + report). Panels kept:
Vault, Network Core, APK Analyzer, Safe, Setup wizard (Contain>More).
Engines kept: scanner BLE/WiFi/cell/LAN/mDNS/SSDP/NFC/tags/beacon,
classic BT + advert debugger, Packet Lab btsnoop/SMP/CVE view,
pentest + deep nmap + import, FTP probe/cycle/export, mesh-guard,
shellwatch, verde-live/optimize, Bridge helper lifecycle +
auto-connect + doctor, clipboard ISSUES, identity DB, approved/mine,
OSINT rings (no fake bearings, LAN counted not plotted), HUB digest,
server-push (core push), scope guard own-LAN/tailnet only.
Exec aliases kept: all pre-v3 runConsole commands (help lists them),
pipe <id> x8 pipelines, tool <legacy-id> x30, caps/ftp/bt/packetlab/
mesh-guard/shellwatch/live/bridge/helper/issues/shell/token/scan/
net/lan/verde/mesh/digest/report/approve/ble/tag/beacon/nfc/rf.

### Legacy tools (30) — merged, alias-kept
| id | group | verdict | v3 owner |
|---|---|---|---|
| self-adb | Samsung | merged | core connect / Contain remedy |
| samsung-optimize | Samsung | merged | tool alias (Exec) |
| proxy-status | Samsung | merged | Contain remedy / tool alias |
| canary | Security | merged | tool alias (Exec) |
| ftp-scan | Security | merged | core ftp / Scan>Pentest FTP |
| shellwatch | Security | merged | core scan+contain / Scan>Packet Lab |
| attack-sim | Security | merged | tool alias (Exec) |
| mesh-status | Mesh/HUB | merged | core doctor / Devices>Mesh |
| hub-digest | Mesh/HUB | merged | core scan / Scan>Digest |
| hub-hardcore | Mesh/HUB | merged | core scan / tool alias |
| btcap | Mesh/HUB | merged | core bt / Scan>Packet Lab |
| mesh-guard | Mesh/HUB | merged | core scan+contain / Scan>Contain |
| hub-tags | Mesh/HUB | merged | Scan>Digest tags / tool alias |
| tv-scanner | TV | merged | core scan (source=TV) / tool alias |
| tv-relay | TV | merged | core connect / tool alias |
| tv-optimize | TV | merged | tool alias (Exec) |
| tv-termux | TV | merged | Devices>Mesh / tool alias |
| tv-backup | TV | merged | tool alias (Exec) |
| tv-restore | TV | merged | tool alias (Exec) |
| verde-srv | Verde | merged | Verde tab / tool alias |
| verde-persistence | Verde | merged | core contain restart / tool alias |
| verde-live | Verde | merged | Home digest / core scan |
| verde-optimize | Verde | merged | core contain / Scan>Contain |
| symbiotic | Verde | merged | core connect / tool alias |
| caps-doctor | Toolchain | merged | core caps / Scan>Contain |
| caps-go | Toolchain | merged | core caps go alias |
| caps-node | Toolchain | merged | core caps node alias |
| caps-docker | Toolchain | merged | core caps docker alias |
| caps-verde | Toolchain | merged | core caps verde alias |
| caps-docker-alt | Toolchain | merged | core caps docker-alt alias |

## Contain/Connect restart (live ISSUES WARN=2)
Cam tunnel / TV sshd :8022 unreachable: core contain and core
connect queue ONE helper job: `core cam restart` (ONE owner;
control/health/restart/watchdog ONLY over Tailscale SSH :8022 to
verde tailnet 100.86.112.88/MagicDNS verde, no LAN cam path, no
ADB cam fallback) -> TV SimpleSSHD :2222 start Termux sshd ->
probe Samsung tunnel end 127.0.0.1:18788 + TV 100.80.21.46:8022
-> VERIFY PASS/FAIL, clipboard ISSUES. ADB flagged only.

## Counts
Home buttons 21->5, cards 8->1, sections 6->0, scroll removed.
Exec buttons 18->3 (+9 core Run chips), cards 8->3, tools shown
30->9 (30 legacy aliases kept). Capabilities retired: 0.
Duplicate entry points retired: 16 Home buttons + 21 All-projects
buttons + 4 Exec duplicate cards (engines/aliases kept).

Cam: single owner `core cam` (core-tools v1.0.9, Tailscale SSH
:8022 tunnel only); GUI [V]CAM/[X]ADB-FIX; CORE Home Cam -> Verde
stream via 127.0.0.1:18788. srv web :8080 separate, never
restarted for cam. Ports.kt = one ports map (receiver:8787
proxy:15557 bridge:47821 verde ssh:8022/web:8080 TV 8022+2222);
duplicate LAN/tailnet node probes retired, capability kept via
tunnel. Conceal/guard deferred (not re-added).
