#!/data/data/com.termux/files/usr/bin/bash
# CORE <-> Termux Bridge helper v2.15.2: current, active all devices.
# Samsung first/default route; verde/TV relay fallback via ssh.
# One-tap Auto-connect in CORE writes secmon-bridge/pairing.txt; this
# helper auto-discovers queue dir + pairing file, imports token to
# ~/.secmon_token (mode 600), deletes pairing file, heartbeats by
# polling 127.0.0.1:47821. Token never printed. One watchdog owner:
# pid lockfile, auto-reconnect backoff, stale lock recovery.
#   bash termux-bridge.sh --install   ~/bin/core-helper + Boot autostart
#   bash termux-bridge.sh --doctor    pairing/queue/tools/heartbeat truth
#   bash termux-bridge.sh             poll loop (Ctrl+C stop)
set -u
export PATH="$HOME/bin:$PATH"
TOKEN_FILE="$HOME/.secmon_token"
LOCK="$HOME/.core-helper.lock"
CANDIDATES="$HOME/storage/downloads/secmon-bridge $HOME/downloads/secmon-bridge"
SHARED=""
for d in $CANDIDATES; do
  if mkdir -p "$d" 2>/dev/null && [ -w "$d" ]; then SHARED="$d"; break; fi
done
[ -n "$SHARED" ] || SHARED="$HOME/downloads/secmon-bridge"

import_pairing() {
  for d in $CANDIDATES; do
    f="$d/pairing.txt"
    [ -f "$f" ] || continue
    tok=$(sed -n 's/^token=//p' "$f" | head -1 | tr -d '\r\n ')
    if [ "${#tok}" -ge 16 ]; then
      umask 077; printf '%s' "$tok" > "$TOKEN_FILE"; chmod 600 "$TOKEN_FILE"
      rm -f "$f"
      echo "paired: token imported (mode 600), pairing file deleted"
      return 0
    fi
    echo "pairing file present but invalid — tap Auto-connect in CORE again"
    return 1
  done
  if [ ! -s "$TOKEN_FILE" ] && command -v termux-clipboard-get >/dev/null 2>&1; then
    tok=$(termux-clipboard-get 2>/dev/null | tr -d '\r\n ')
    case "$tok" in *[!0-9a-f]*|"") ;;
      *) if [ "${#tok}" -ge 32 ]; then
           umask 077; printf '%s' "$tok" > "$TOKEN_FILE"; chmod 600 "$TOKEN_FILE"
           echo "paired: token imported from clipboard (mode 600)"
         fi ;;
    esac
  fi
  [ -s "$TOKEN_FILE" ]
}

send() {
  local token; token=$(cat "$TOKEN_FILE" 2>/dev/null)
  [ -n "$token" ] || { echo "DENIED no token — tap Auto-connect in CORE, then rerun helper"; return 1; }
  exec 3<>"/dev/tcp/127.0.0.1/47821" 2>/dev/null || { echo "bridge unreachable — CORE Bridge ON? tap Auto-connect"; return 1; }
  printf '%s %s\n' "$token" "$1" >&3
  head -1 <&3
  exec 3>&- 3<&-
}

ISSUES_FILE="$HOME/.bridge-issues.txt"
copy_issues() {
  if command -v termux-clipboard-set >/dev/null 2>&1 && termux-clipboard-set < "$ISSUES_FILE" 2>/dev/null; then
    echo "Issues copied to clipboard — paste to Bodhi"
  else
    mkdir -p "$HOME/downloads" 2>/dev/null && cp "$ISSUES_FILE" "$HOME/downloads/issues.txt" 2>/dev/null       && echo "Issues saved to $HOME/downloads/issues.txt — paste to Bodhi"       || { echo "Issues (clipboard unavailable):"; cat "$ISSUES_FILE"; }
  fi
}
doctor() {
  out=$(doctor_body 2>&1); rc=$?
  printf '%s\n' "$out"
  { echo "ISSUES bridge v2.15.2 cmd=doctor rc=$rc"
    printf '%s\n' "$out" | grep -iE 'FAIL|PENDING|EXPOSED|WARN|CONNECTED|fix' | sed 's/^/- /' | head -n 40
  } > "$ISSUES_FILE"
  copy_issues
  return $rc
}
doctor_body() {
  echo "SecMon Bridge v2.15.2 doctor — Samsung first/default, verde/TV relay fallback"
  import_pairing >/dev/null 2>&1 || true
  [ -s "$TOKEN_FILE" ] && chmod 600 "$TOKEN_FILE" && echo "PASS token file mode 600" \
    || echo "FAIL token — tap Auto-connect in CORE (no typing), rerun --doctor"
  echo "queue dir: $SHARED"
  ls -la "$SHARED" 2>/dev/null | head -5
  for t in mesh-guard shellwatch tmux; do
    command -v "$t" >/dev/null 2>&1 && echo "PASS $t $(command -v "$t")" \
      || echo "PENDING $t missing — unzip its zip to ~/downloads, run install.sh"
  done
  r=$(send ping 2>/dev/null)
  [ "$r" = "PONG" ] && echo "Samsung A42 bridge CONNECTED (default route, heartbeat+auth)" \
    || echo "Samsung A42 bridge PENDING heartbeat: $r fix: tap Auto-connect in CORE, run core-helper"
  for dev in verde tv; do
    if ssh -o BatchMode=yes -o ConnectTimeout=5 "$dev" 'echo ok' >/dev/null 2>&1; then
      echo "$dev bridge CONNECTED (relay fallback, ssh)"
    else
      echo "$dev bridge PENDING (relay fallback) fix: connect; mesh-guard contain"
    fi
  done
  echo "queue proof: helper polls shell jobs, DONE/FAILED reported to CORE; autostart Termux:Boot or tmux secbridge"
}

install_helper() {
  mkdir -p "$HOME/bin"
  cp -f "$0" "$HOME/bin/core-helper" 2>/dev/null || \
    cp -f ~/downloads/secmon-clean/scripts/termux-bridge.sh "$HOME/bin/core-helper"
  chmod +x "$HOME/bin/core-helper"
  if [ -d "$HOME/.termux/boot" ] || command -v termux-boot >/dev/null 2>&1; then
    mkdir -p "$HOME/.termux/boot"
    printf '#!/data/data/com.termux/files/usr/bin/bash\ntermux-wake-lock\ntmux new -As secbridge "%s/bin/core-helper"\n' "$HOME" \
      > "$HOME/.termux/boot/core-helper"
    chmod +x "$HOME/.termux/boot/core-helper"
    echo "autostart: Termux:Boot script installed ~/.termux/boot/core-helper"
  else
    echo "PENDING autostart: Termux:Boot not present — install Termux:Boot app, rerun --install; until then one command:"
    echo "  tmux new -As secbridge 'bash ~/downloads/secmon-clean/scripts/termux-bridge.sh'"
  fi
  echo "installed: ~/bin/core-helper"
  doctor
}

case "${1:-}" in
  --install) install_helper; exit 0 ;;
  --doctor) doctor; exit $? ;;
  --issues) [ -f "$ISSUES_FILE" ] || echo "ISSUES bridge v2.15.2 — no previous run" > "$ISSUES_FILE"; copy_issues; exit 0 ;;
  --once) import_pairing >/dev/null 2>&1; send ping; exit $? ;;
  --setup)
    pkg install -y tmux termux-api 2>/dev/null || true
    termux-wake-lock 2>/dev/null || true
    install_helper; exit 0 ;;
esac

if [ -f "$LOCK" ]; then
  old=$(cat "$LOCK" 2>/dev/null)
  if [ -n "$old" ] && kill -0 "$old" 2>/dev/null; then
    echo "helper already running pid $old — one owner, exiting"; exit 0
  fi
  echo "stale lock pid ${old:-?} recovered"
fi
echo $$ > "$LOCK"
trap 'rm -f "$LOCK"; echo "helper stopped"; exit 0' INT TERM

import_pairing || echo "waiting pairing: tap Auto-connect in CORE (no typing)"
echo "CORE helper polling 127.0.0.1:47821 queue=$SHARED (Ctrl+C stop)"
backoff=2; attempt=0
while true; do
  import_pairing >/dev/null 2>&1 || true
  reply=$(send "shell poll") || {
    attempt=$((attempt+1)); backoff=$((backoff<60?backoff*2:60))
    echo "reconnect in ${backoff}s (attempt $attempt)"; sleep $backoff; continue; }
  backoff=2; attempt=0
  case "$reply" in
    JOB*)
      id=$(echo "$reply" | awk '{print $2}')
      cmd=""
      for d in $CANDIDATES; do
        [ -f "$d/cmd.txt" ] && { cmd=$(cat "$d/cmd.txt"); SHARED="$d"; break; }
      done
      echo "job $id RUNNING: $cmd"
      ( cd "${CWD:-$HOME}" && timeout 300 bash -lc "$cmd" ) > "$SHARED/out.tmp" 2>&1
      code=$?
      head -c 524288 "$SHARED/out.tmp" > "$SHARED/out.txt"
      send "shell done $id $code" >/dev/null
      echo "job $id DONE exit $code" ;;
    NONE) sleep 2 ;;
    DENIED*) echo "$reply"; import_pairing || true; sleep 5 ;;
    *) echo "unexpected: $reply"; sleep 5 ;;
  esac
done
