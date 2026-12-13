# SecMon clean 1.0
Fresh rebuild — not a patch on the v0.43-v0.57 line. Kotlin + Jetpack Compose,
package com.example.secmon (installs over existing SecMon with same signing key).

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
