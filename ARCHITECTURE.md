# CORE Tailscale-max architecture (v3.9.7 / core-tools v1.4.6)

Samsung = admin/control. Verde = server/camera node (wall USB-C,
Termux wake-lock, Boot sshd, screensaver). TV = client + sshd
(background only, video untouched). Muse = MCP/SSH client on the
tailnet. No new hardware, no mini-PC.

## ACL (saved 2026-12-19, host grants, no tags)
- samsung 100.68.211.98 -> verde/tv/muse, all ports (admin outbound)
- verde 100.86.112.88 / tv 100.80.21.46 / muse 100.80.90.121
  -> verde/tv/muse, all ports (muse SSHes verde/tv directly)
- muse -> samsung tcp:8795 ONLY (termux-mcp-ts, approval-gated);
  every other inbound port to Samsung is ACL-blocked
- Key expiry disabled on all machines; TV renamed `tv`;
  no Tailscale SSH section; new devices get no access until added
  to hosts+grants in the admin console.

## Routes (maximized, simplified)
- Primary and only control route: Tailscale SSH :8022
  Samsung->verde, Samsung->tv, muse->verde, muse->tv (keys,
  IdentitiesOnly, accept-new pinning, multiplexing).
- Cam: Samsung 127.0.0.1:18788 -> SSH tunnel -> verde node
  127.0.0.1:8788. Node/cam-site bind loopback on verde.
- Samsung services loopback: bridge 47821, receiver 8787,
  proxy 15557, cam-tunnel 18788, logs 8793, hardax 8792;
  MCP 8795 loopback+tailnet, muse-only by ACL.
- Verde tailnet: web 8080, Homedroid 8800 (optional);
  TV tailnet: ssh 8022, SimpleSSHD 2222.
- REMOVED: reverse SSH tunnels (ACL-dead), no LAN control fallback
  (LAN addresses are scan/identity labels only), tag ACL policy.
- ADB bootstrap/flag-only last, identity-verified, never
  auto-disabled; Wireless-debugging ports rotate, never hardcoded.

## Operations
- Manual-only cam/connect: no auto-repair/connect/prewarm loops;
  explicit tap/command = one pass. Bridge helper is infrastructure
  (Boot + wake-lock, polling-verified).
- Desired state: ~/.core-pro/desired.json; `core pro reconcile`
  check-only by default, `--heal` explicit. `core tailscale` =
  one-screen ACL/route matrix + live verde/tv SSH + MCP probe.
- Observability: metrics JSONL, bridge v2 metrics, stored ISSUES
  only (zero automatic clipboard), change-only notifications.
- Deploy: zip-only, filename==inner version.txt, snapshot/rollback,
  CI builds, in-place update, manual Update after BUILD PASSED.
- Secrets: env/keystore/files mode 600, never chat/git/logs.

Daily: core tailscale · core connect · core repair (manual)
Exec: tailscale · pro doctor|reconcile|acl|ssh|metrics|bind|secrets|backup
Conceal/guard deferred. No clipboard ISSUES. No repeat notifications.
