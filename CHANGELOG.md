# SecMon changelog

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
