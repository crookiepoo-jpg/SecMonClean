# CORE consolidation audit (v2.4.0, streamlined v2.6.0, intuitive v2.7.0)
One app, one button per capability (Exec > All projects). Registry:
core/Consolidated.kt — unique ids/labels enforced by mock test.

## v2.15.0 shell-listener flag
- shellwatch added (28 tools): sniffer flag engine (ss/proc/log/keys),
  complements mesh-guard (mesh containment owner) — one Scan runs both,
  no second watchdog/shield, contain delegated reversible.

## Duplicates found -> merged
- Mesh status x3 (Exec connection manager, mesh status, conn status):
  same probe data; Exec shows it live, one Mesh status button verifies.
- Proxy fix x3 (Home Fix proxy, proxy-fix CLI, self-adb chain): Home
  button is the remedy; Proxy check is read-only recognition (Tailscale
  benign vs unknown MITM, v2.3.7 overlay folded in). No second clear path.
- Self-ADB x2 (script + CORE remedy script): script owns connect/watchdog;
  CORE button only queues it. Pair-once limit unchanged.
- Scan digest x3 (CORE Scan, HUB digest, TV scanner): TV scanner is a
  source (source=TV) feeding the one digest; HUB hardcore is the deep
  LAN pass feeding CORE identity. Not three competing digests.
- Optimize x3 (Samsung/TV/verde persistence): same settings pattern,
  different device each — kept per-device, reversible, identity-verified.
- Backup/restore TV: one pair, backup writes, restore reads; no overlap.
- Verde Guard/lock vs server: Guard removed (server-only verde);
  CORE Verde tab = camera/node/server, no lock buttons resurrected.
- Shield/gate vs mesh: removed earlier; relay/tunnel are fallback paths,
  mesh direct is primary. TV relay only when verde direct fails.

## Complements (kept, labelled)
- Canary (fake-credential rate) vs Attack sim (vector exposure): score
  vs surface map; run sim to find, canary to gauge.
- TV Termux (full pkg/ssh) vs SimpleSSHD (shell fallback :2222).
- Investigate (case) vs Pentest deep (nmap): unknown-host vs known-LAN.

## Missing-tool honesty
Button queues via Bridge; tool absent -> PENDING + exact zip name.
Nothing is faked as done; helper must be polling.

## v2.6.0 streamline
- mesh-fix-verde removed: symbiotic heal covers status/relay/heal (one button).
- Signal dedupe x3 (Scanner distinctBy, refresh compare, live tick compare)
  merged into OverhaulLogic.dedupe + materiallyChanged.
- Mesh probes: one MESH_TARGETS list, parallel; WAN cached 5 min.

## v2.7.0 intuitive
- hub-tags added (18 tools): sensor fusion complement to hub-digest, not a duplicate.
- One next-action + one mesh-health score shared by Home/Devices/Exec (no per-screen copies).
