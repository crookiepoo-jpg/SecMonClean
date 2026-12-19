#!/data/data/com.termux/files/usr/bin/bash
# SERVER PUSH (ADB OFF): Samsung uploads update bundle via cam tunnel
# 127.0.0.1:18788 ONLY (Tailscale SSH :8022 to verde tailnet; no LAN cam
# path), node token, SHA-256 verified,
# node swaps + restarts, Guard installs APK via PackageInstaller (verde tap
# only if Android demands it). Rollback: bash server-push.sh --rollback
# Bootstrap once with push-all-devices.sh (ADB), then this forever.
set -u
D=~/downloads; LAN=192.168.4.26; BASE=http://127.0.0.1:18788
[ -f ~/.oldphone-node.env ] && { set -a; . ~/.oldphone-node.env; set +a; }
[ -n "${NODE_TOKEN:-}" ] || { echo "FAIL: NODE_TOKEN missing in ~/.oldphone-node.env"; exit 1; }
OUT=$(curl -s --connect-timeout 3 -m 6 -H "X-Node-Token: $NODE_TOKEN" $BASE/update/status 2>/dev/null)
case "$OUT" in *server_push*) echo "Server-push via cam tunnel: $BASE"; echo "$OUT";; *) echo "FAIL: cam tunnel /update/status unreachable - run core cam restart (Tailscale SSH :8022), retry"; exit 1;; esac
if [ "${1:-}" = "--rollback" ]; then
  curl -s --connect-timeout 3 -m 10 -X POST $BASE/update/rollback -H "X-Node-Token: $NODE_TOKEN" -H "Content-Type: application/json" -d '{}'; echo
  echo "Rollback sent. Watch: curl -H \"X-Node-Token: \$NODE_TOKEN\" $BASE/update/status"; exit 0
fi
if [ "${1:-}" = "--status" ]; then
  curl -s --connect-timeout 3 -m 6 -H "X-Node-Token: $NODE_TOKEN" $BASE/update/status; echo; exit 0
fi
# Build bundle: newest Guard zip node + newest built APK + version.
GZ=$(ls -v $D/verde-guard-v*.zip 2>/dev/null | tail -1)
[ -n "$GZ" ] || { echo "FAIL: download verde-guard-v*.zip to ~/downloads first"; exit 1; }
VER=$(unzip -p "$GZ" version.txt 2>/dev/null | tr -d ' \r\n')
APK=$(find $D/verde-guard-apk -name '*.apk' 2>/dev/null | head -1)
[ -n "$APK" ] || APK=$(ls -t $D/*guard*.apk $D/VerdeGuard.apk 2>/dev/null | head -1)
echo "Bundle from $GZ (v$VER) APK=${APK:-none (node-only push)}"
BUNDLE=~/verde-update-bundle.zip; rm -f "$BUNDLE"
STAGE=$(mktemp -d); mkdir -p $STAGE/node
unzip -p "$GZ" node/node_server.py > $STAGE/node/node_server.py || { echo "FAIL: node_server.py missing in zip"; exit 1; }
unzip -p "$GZ" version.txt > $STAGE/version.txt 2>/dev/null || echo "$VER" > $STAGE/version.txt
[ -n "$APK" ] && cp "$APK" $STAGE/VerdeGuard.apk
(cd $STAGE && zip -qr "$BUNDLE" .) || { echo "FAIL: zip bundle (pkg install zip)"; exit 1; }
rm -rf "$STAGE"
SHA=$(sha256sum "$BUNDLE" | cut -d' ' -f1); SIZE=$(stat -c%s "$BUNDLE" 2>/dev/null || wc -c < "$BUNDLE")
echo "Uploading $SIZE bytes sha256=$SHA (token never printed)..."
UP=$(curl -s --connect-timeout 5 -m 300 -X POST "$BASE/update/upload?kind=bundle&sha256=$SHA" \
  -H "X-Node-Token: $NODE_TOKEN" -H "Content-Type: application/zip" --data-binary @"$BUNDLE")
echo "Upload: $UP"
case "$UP" in *'"phase": "staged"'*|*'"phase":"staged"'*) ;; *) echo "FAIL: not staged. Fix above, rerun server-push.sh"; exit 1;; esac
echo "Applying (Samsung approve)..."
AP=$(curl -s --connect-timeout 5 -m 15 -X POST $BASE/update/apply -H "X-Node-Token: $NODE_TOKEN" -H "Content-Type: application/json" -d '{}')
echo "Apply: $AP"
echo "Watching progress (node restarts; APK may need one verde Install tap)..."
for i in $(seq 1 30); do
  sleep 4
  ST=$(curl -s --connect-timeout 3 -m 6 -H "X-Node-Token: $NODE_TOKEN" $BASE/update/status 2>/dev/null)
  echo "  [$i] ${ST:-node restarting...}"
  case "$ST" in *'"phase": "done"'*|*'"phase":"done"'*) echo "SERVER PUSH DONE v$VER. No ADB used."; break;;
    *apk_pending*) echo "  APK pending: tap Install/Update on VERDE if shown (Android requirement), then rerun --status";;
    *'"phase": "failed"'*) echo "FAIL: see status above. Rollback: bash ~/downloads/server-push.sh --rollback"; exit 1;; esac
  [ $i = 30 ] && echo "Still in progress - check: bash ~/downloads/server-push.sh --status"
done
# ADB-off verify: verde :5555 must refuse.
if timeout 3 bash -c "exec 3<>/dev/tcp/$LAN/5555" 2>/dev/null; then
  echo "WARN: verde ADB :5555 still OPEN. Turn Wireless debugging OFF on verde (server push needs no ADB)."
else echo "ADB-off verified: verde :5555 closed ✓"; fi
H=$(curl -s --connect-timeout 3 -m 6 $BASE/health 2>/dev/null); echo "health cam-tunnel 127.0.0.1:18788: ${H:-none}"
