# Privacy
SecMon clean runs on-device. External calls: map tiles (Esri) when OSINT Map is open,
and jadx/commands you run through your own Termux Bridge. No analytics, no accounts,
no cloud sync. Vault is AES-256-GCM with a Keystore-bound key; export is your backup.
Bridge listens on 127.0.0.1 only and requires the paired token; paired token + helper
running = full Termux shell on your phone. Rotate token in Console if exposed.
Location/Wi-Fi/BLE/cell data stays on the phone unless you export/share it.
