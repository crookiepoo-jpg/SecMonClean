#!/data/data/com.termux/files/usr/bin/bash
# CORE <-> Termux Bridge helper v3.7.4: Samsung first/default, 47821.
# Auto-connect (CORE RUN_COMMAND background / core bridge repair) starts
# this one-owner watchdog; pairing file imported to ~/.secmon_token
# mode 600 then deleted; token never printed. Independent heartbeat
# thread keeps CONNECTED during long jobs. Conceal/guard deferred.
#   --install [--no-doctor]  ~/bin/core-helper + Boot autostart
#   --start                  start watchdog detached (one owner)
#   --doctor                 pairing/heartbeat truth + clipboard ISSUES
#   (no args)                poll loop (watchdog owns restart)
set -u
export PATH="$HOME/bin:/data/data/com.termux/files/usr/bin:$PATH"
TOKEN_FILE="$HOME/.secmon_token"
LOCK="$HOME/.core-helper.lock"
LOG="$HOME/.core-helper.log"
CANDIDATES="$HOME/storage/downloads/secmon-bridge $HOME/downloads/secmon-bridge"
SHARED=""
for d in $CANDIDATES; do
  if mkdir -p "$d" 2>/dev/null && [ -w "$d" ]; then SHARED="$d"; break; fi
done
[ -n "$SHARED" ] || SHARED="$HOME/downloads/secmon-bridge"

import_pairing() {
  for d in $CANDIDATES; do
    f="$d/pairing.txt"; [ -f "$f" ] || continue
    tok=$(sed -n 's/^token=//p' "$f" | head -1 | tr -d '\r\n ')
    if [ "${#tok}" -ge 16 ]; then
      umask 077; printf '%s' "$tok" > "$TOKEN_FILE"; chmod 600 "$TOKEN_FILE"
      rm -f "$f"; echo "paired: token imported (mode 600), pairing file deleted"; return 0
    fi
    echo "pairing file present but invalid — tap Auto-connect in CORE again"; return 1
  done
  [ -s "$TOKEN_FILE" ]
}

send() {
  # Robust socket send: bridge down returns rc=1, NEVER kills helper
  # (old dev-tcp exec could terminate the shell on failure).
  [ -s "$TOKEN_FILE" ] || { echo "DENIED no token — tap Auto-connect in CORE"; return 1; }
  python3 - "$1" "$TOKEN_FILE" <<'PY' 2>/dev/null
import socket,sys
cmd,tf=sys.argv[1],sys.argv[2]
try: tok=open(tf).read().strip()
except Exception: print("DENIED no token"); sys.exit(1)
try:
    s=socket.create_connection(("127.0.0.1",47821),timeout=5)
    s.sendall((tok+" "+cmd+"\n").encode())
    data=b""
    while b"\n" not in data:
        chunk=s.recv(65536)
        if not chunk: break
        data+=chunk
    print(data.decode(errors="replace").splitlines()[0] if data else "")
except Exception as e:
    print("bridge unreachable 127.0.0.1:47821 — CORE Bridge ON? tap Auto-connect"); sys.exit(1)
PY
}

ISSUES_FILE="$HOME/.bridge-issues.txt"
copy_issues() {
  if command -v termux-clipboard-set >/dev/null 2>&1 && termux-clipboard-set < "$ISSUES_FILE" 2>/dev/null; then
    echo "Issues copied to clipboard — paste to Bodhi"
  else
    mkdir -p "$HOME/downloads" 2>/dev/null && cp "$ISSUES_FILE" "$HOME/downloads/issues.txt" 2>/dev/null \
      && echo "Issues saved to $HOME/downloads/issues.txt — paste to Bodhi" \
      || { echo "Issues (clipboard unavailable):"; cat "$ISSUES_FILE"; }
  fi
}
doctor() {
  out=$(doctor_body 2>&1); rc=$?
  printf '%s\n' "$out"
  { echo "ISSUES bridge v3.7.4 doctor rc=$rc"
    printf '%s\n' "$out" | grep -iE 'FAIL|PENDING|WARN' | awk '!seen[$0]++' | sed 's/^/- /' | head -n 5
  } > "$ISSUES_FILE"
  # v3.7.4 failures only: success leaves clipboard untouched
  if [ "$rc" -ne 0 ]; then copy_issues; else echo "OK — clipboard untouched"; fi
  return $rc
}
doctor_body() {
  echo "SecMon Bridge v3.7.4 doctor — Samsung first/default 47821, verde/TV relay fallback; conceal/guard deferred"
  import_pairing >/dev/null 2>&1 || true
  [ -s "$TOKEN_FILE" ] && chmod 600 "$TOKEN_FILE" && echo "PASS token file mode 600" \
    || echo "FAIL token — tap Auto-connect in CORE (no typing), rerun core bridge doctor"
  echo "queue dir: $SHARED"
  if [ -f "$LOCK" ] && kill -0 "$(cat "$LOCK" 2>/dev/null)" 2>/dev/null; then
    echo "PASS helper watchdog running pid=$(cat "$LOCK") one owner"
  else echo "WARN helper watchdog not running — fix: core bridge repair"; fi
  [ -x "$HOME/.termux/boot/core-helper" ] && echo "PASS Boot autostart ~/.termux/boot/core-helper" \
    || echo "WARN Boot autostart missing — fix: core bridge install"
  grep -qs '^allow-external-apps=true' "$HOME/.termux/termux.properties" 2>/dev/null \
    && echo "PASS allow-external-apps=true (CORE auto-start)" \
    || echo "WARN allow-external-apps missing — fix: core bridge install"
  r=$(send ping 2>/dev/null)
  if [ "$r" = "PONG" ]; then echo "Samsung A42 bridge CONNECTED 127.0.0.1:47821 (default route, heartbeat+auth)"; else
    echo "Samsung A42 bridge PENDING heartbeat: $r fix: core bridge repair"; return 2; fi
  for dev in verde tv; do
    if ssh -o BatchMode=yes -o ConnectTimeout=5 "$dev" 'echo ok' >/dev/null 2>&1; then
      echo "$dev bridge CONNECTED (relay fallback, ssh)"
    else echo "$dev bridge PENDING (relay fallback) fix: core repair"; fi
  done
}
install_helper() {
  mkdir -p "$HOME/bin" "$HOME/.termux" "$HOME/.termux/boot"
  src="$0"; [ -f "$src" ] || src="$HOME/downloads/secmon-clean/scripts/termux-bridge.sh"
  cp -f "$src" "$HOME/bin/core-helper" 2>/dev/null || \
    cp -f "$HOME/downloads/secmon-clean/scripts/termux-bridge.sh" "$HOME/bin/core-helper"
  chmod +x "$HOME/bin/core-helper"
  grep -qs '^allow-external-apps=true' "$HOME/.termux/termux.properties" 2>/dev/null || \
    echo 'allow-external-apps=true' >> "$HOME/.termux/termux.properties"
  printf '#!/data/data/com.termux/files/usr/bin/bash\ntermux-wake-lock\n"%s/bin/core-helper" --start\n' "$HOME" \
    > "$HOME/.termux/boot/core-helper"
  chmod +x "$HOME/.termux/boot/core-helper"
  echo "installed: ~/bin/core-helper + Boot autostart + allow-external-apps=true"
  [ "${1:-}" = "--no-doctor" ] || doctor
}
start_helper() {
  install_helper --no-doctor >/dev/null 2>&1 || true
  termux-wake-lock 2>/dev/null || true
  if [ -f "$LOCK" ] && kill -0 "$(cat "$LOCK" 2>/dev/null)" 2>/dev/null; then
    echo "helper already running pid=$(cat "$LOCK") — one owner"; return 0; fi
  rm -f "$LOCK"
  setsid nohup bash "$HOME/bin/core-helper" --watchdog >>"$LOG" 2>&1 < /dev/null &
  sleep 2
  if [ -f "$LOCK" ] && kill -0 "$(cat "$LOCK" 2>/dev/null)" 2>/dev/null; then
    echo "OK helper watchdog started pid=$(cat "$LOCK") log=$LOG"
  else echo "PENDING helper start — see $LOG; fix: core bridge doctor"; return 2; fi
}
case "${1:-}" in
  --install) install_helper "${2:-}"; exit 0 ;;
  --start) start_helper; exit $? ;;
  --doctor) doctor; exit $? ;;
  --issues) [ -f "$ISSUES_FILE" ] || echo "ISSUES bridge v3.7.4 — no previous run" > "$ISSUES_FILE"; copy_issues; exit 0 ;;
  --once) import_pairing >/dev/null 2>&1; send ping; exit $? ;;
  --setup) pkg install -y tmux termux-api python 2>/dev/null || true; install_helper; start_helper; exit 0 ;;
  --watchdog) ;;  # fall through to poll loop with restart wrapper below
  "") ;;
  *) echo "usage: core-helper [--install|--start|--doctor|--once]"; exit 2 ;;
esac
# One owner: flock if available, else pid lock with stale recovery.
exec 9>"$LOCK.flock" 2>/dev/null || true
if command -v flock >/dev/null 2>&1; then
  flock -n 9 || { echo "helper already running — one owner (flock), exiting"; exit 0; }
fi
if [ -f "$LOCK" ]; then
  old=$(cat "$LOCK" 2>/dev/null)
  if [ -n "$old" ] && [ "$old" != "$$" ] && kill -0 "$old" 2>/dev/null; then
    echo "helper already running pid $old — one owner, exiting"; exit 0; fi
fi
echo $$ > "$LOCK"
trap 'rm -f "$LOCK"; kill ${HB:-} 2>/dev/null; echo "helper stopped"; exit 0' INT TERM
termux-wake-lock 2>/dev/null || true
import_pairing || echo "waiting pairing: tap Auto-connect in CORE (no typing)"
echo "CORE helper polling 127.0.0.1:47821 queue=$SHARED"
# Independent heartbeat: CONNECTED even while a long job runs.
( while true; do import_pairing >/dev/null 2>&1 || true; send ping >/dev/null 2>&1 || true; sleep 5; done ) &
HB=$!
backoff=2
while true; do
  import_pairing >/dev/null 2>&1 || true
  reply=$(send "shell poll") || { echo "bridge down, retry ${backoff}s"; sleep $backoff; backoff=$((backoff<30?backoff*2:30)); continue; }
  backoff=2
  case "$reply" in
    JOB*)
      id=$(echo "$reply" | awk '{print $2}'); cmd=""
      for d in $CANDIDATES; do [ -f "$d/cmd.txt" ] && { cmd=$(cat "$d/cmd.txt"); SHARED="$d"; break; }; done
      echo "job $id RUNNING: $cmd"
      ( cd "${CWD:-$HOME}" && timeout 300 bash -lc "$cmd" ) > "$SHARED/out.tmp" 2>&1; code=$?
      head -c 524288 "$SHARED/out.tmp" > "$SHARED/out.txt"
      send "shell done $id $code" >/dev/null || true
      echo "job $id DONE exit $code" ;;
    NONE) sleep 2 ;;
    DENIED*) echo "$reply"; import_pairing || true; sleep 5 ;;
    *) echo "unexpected: $reply"; sleep 5 ;;
  esac
done
