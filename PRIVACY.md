# Privacy
SecMon clean runs on-device. External calls: map tiles (Esri) when OSINT Map is open,
and jadx/commands you run through your own Termux Bridge. No analytics, no accounts,
no cloud sync. Vault is AES-256-GCM with a Keystore-bound key; export is your backup.
Bridge listens on 127.0.0.1 only and requires the paired token; paired token + helper
running = full Termux shell on your phone. Rotate token in Console if exposed.
Location/Wi-Fi/BLE/cell data stays on the phone unless you export/share it.

## Pentest (1.1.0)
Pentest probes only your confirmed own Wi-Fi /24 (TCP connect + banner),
audits Wi-Fi passively from scan results, and statically checks installed
user apps. Reports stay on-device unless you share them. Optional bridge
deep scan runs nmap in your Termux on your confirmed subnet. No data is
sent to SecMon servers (there are none).

## CORE 2.0.0
Verde camera/guard traffic goes only to your verde node (LAN/tailnet),
token Keystore-encrypted on the Samsung, never embedded in APK/zip.
WAN public-IP lookup (api.ipify.org) runs only on Mesh check.
Cleartext HTTP is scoped to verde/TV/router IPs; everything else HTTPS.
