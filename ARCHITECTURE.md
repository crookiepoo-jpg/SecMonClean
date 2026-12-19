# CORE pro architecture — everything except mini-PC (v3.9.1 / tools v1.4.0)

Samsung = control plane. Verde = server/camera node (wall USB-C,
Termux wake-lock foreground service, Boot+watchdog, screensaver).
TV = client + sshd (background only, video untouched). No new hardware.

## Planes
- Mesh: Tailscale/WireGuard, ACL tags core-control/core-node/core-tv,
  least-privilege ports only (core pro acl; tag FIRST, then paste —
  ACL replaces allow-all). Rename TV 3->tv, disable key expiry.
- Control: SSH keys primary (core-verde/core-tv aliases, IdentitiesOnly,
  accept-new pinning, multiplexing), reverse SSH tunnel fallback,
  ADB bootstrap/flag-only last, never auto-disabled.
- Services: localhost/tailnet only. Bridge 47821, cam tunnel 18788,
  node 8788, cam-share 18888 loopback; proxy 15557 tailnet;
  receiver 8787 LAN TV-intended; verde web 8080/Homedroid 8800 tailnet.
  core pro bind audits actual listeners.
- Desired state: ~/.core-pro/desired.json; core pro reconcile probes
  in parallel, reports drift, ONE safe heal (core repair), re-probes.
  Idempotent; optional Homedroid down = WARN.
- Observability: ~/.core-pro/metrics.jsonl (latency/up, cap 500),
  bridge v2 metrics, change-only notifications, stored ISSUES only.
- Deploy: zip-only, filename==inner version.txt gate + sha256 ledger
  (core pro deploy check), snapshot/rollback tools+config (keep 7,
  no secrets), CORE APK rollback = ship previous zip + manual Update.
  CI builds, in-place update, same package/signing.
- Secrets: env/keystore/files mode 600, contents never in chat/git/logs;
  core pro secrets [--fix] audits perms only.
- Backup: core pro backup config/state tar.gz, verified, keep 7.

Daily: core pro doctor · core pro reconcile · core repair
Exec: pro doctor|reconcile|acl|ssh|metrics|bind|secrets|deploy list|snapshot|rollback|backup
Conceal/guard deferred. No clipboard ISSUES copying. No repeat notifications.
