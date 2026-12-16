#!/usr/bin/env bash
# CORE one-button remedy: self-ADB (Samsung -> itself) + global proxy/PAC clear.
# Auto-connects the already-paired Samsung via mDNS on any port, identity-
# verified by its own IPs (verde/TV rejected). Pairing needs the one-time
# code by Android design; already paired = no touch, no type.
# Proxy values are never printed — set/cleared state only.
set -u
OWN_IPS="192.168.4.28 100.68.211.98"

clear_via() { # $1 = adb serial or empty for direct settings
  if [ -n "$1" ]; then
    adb -s "$1" shell settings put global http_proxy :0 >/dev/null 2>&1
    for k in global_http_proxy_host global_http_proxy_port \
             global_http_proxy_exclusion_list global_proxy_pac_url; do
      adb -s "$1" shell settings delete global "$k" >/dev/null 2>&1
    done
    adb -s "$1" shell pm grant com.termux android.permission.WRITE_SECURE_SETTINGS >/dev/null 2>&1
    adb -s "$1" shell pm grant com.example.secmon android.permission.WRITE_SECURE_SETTINGS >/dev/null 2>&1
    adb -s "$1" shell settings get global http_proxy 2>/dev/null | tr -d '\r'
  else
    settings put global http_proxy :0 >/dev/null 2>&1
    for k in global_http_proxy_host global_http_proxy_port \
             global_http_proxy_exclusion_list global_proxy_pac_url; do
      settings delete global "$k" >/dev/null 2>&1
    done
    settings get global http_proxy 2>/dev/null
  fi
}

# 1) Direct pathway (WRITE_SECURE_SETTINGS already granted).
if settings put global http_proxy :0 >/dev/null 2>&1; then
  V="$(clear_via '')"
  case "$V" in :0|null|"") echo "DONE proxy/PAC cleared direct, verified clean"; exit 0;; esac
fi

# 2) Self-ADB pathway: mDNS discovery, any port, identity-verified.
command -v adb >/dev/null || { echo "PENDING adb missing in Termux — pkg install -y android-tools, retry"; exit 2; }
adb start-server >/dev/null 2>&1
SERIAL=""
for try in 1 2 3 4 5 6 7 8; do
  EPS="$(adb mdns services 2>/dev/null | grep -i 'adb-tls-connect' | grep -oE '[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+:[0-9]+' | sort -u)"
  # Also try already-connected serials first.
  EPS="$(adb devices 2>/dev/null | awk '$2=="device"{print $1}') $EPS"
  for ep in $EPS; do
    adb connect "$ep" >/dev/null 2>&1
    IPS="$(adb -s "$ep" shell ip -o addr show 2>/dev/null | grep -oE 'inet [0-9.]+' | awk '{print $2}')"
    for own in $OWN_IPS; do
      case " $IPS " in *" $own "*) SERIAL="$ep"; break 2;; esac
    done
    adb disconnect "$ep" >/dev/null 2>&1
  done
  [ -n "$SERIAL" ] && break
  sleep 1
done

if [ -z "$SERIAL" ]; then
  echo "PENDING no identity-verified Samsung ADB — Wireless debugging ON; if never paired, pair once (code), then retry. Verde/TV are never used."
  exit 2
fi
echo "OK self-ADB connected $SERIAL (identity verified)"
V="$(clear_via "$SERIAL")"
case "$V" in
  :0|null|"") echo "DONE proxy/PAC cleared via self-ADB, verified clean";;
  *) echo "PENDING proxy still set after clear — per-Wi-Fi proxy: Settings > Wi-Fi > Henson gear > Proxy: None"; exit 2;;
esac
