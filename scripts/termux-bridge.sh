#!/data/data/com.termux/files/usr/bin/bash
# SecMon clean Termux bridge helper. Straight shell: full native Termux syntax.
# Security plainly: paired token + this helper = full Termux shell on your phone.
# Localhost only. Stop helper to close.
# Setup: SecMon Console [Copy token], then:
#   termux-clipboard-get | tr -d '\n' > ~/.secmon_token && chmod 600 ~/.secmon_token
#   bash termux-bridge.sh --setup   (jadx + wake-lock + tmux)
#   bash termux-bridge.sh --doctor
#   tmux new -s secbridge 'bash ~/termux-bridge.sh'
set -u
TOKEN_FILE="$HOME/.secmon_token"
SHARED="$HOME/storage/downloads/secmon-bridge"
mkdir -p "$SHARED" 2>/dev/null || SHARED="$HOME/downloads/secmon-bridge"; mkdir -p "$SHARED"
send() { # $1 = command; prints reply
  local token; token=$(cat "$TOKEN_FILE" 2>/dev/null)
  [ -n "$token" ] || { echo "DENIED no token. Fix: SecMon Console [Copy token], then termux-clipboard-get | tr -d '\n' > ~/.secmon_token && chmod 600 ~/.secmon_token"; return 1; }
  exec 3<>"/dev/tcp/127.0.0.1/47821" || { echo "bridge unreachable — SecMon Bridge ON?"; return 1; }
  printf '%s %s\n' "$token" "$1" >&3
  head -1 <&3
  exec 3>&- 3<&-
}
case "${1:-}" in
  --setup)
    pkg install -y jadx tmux termux-api 2>/dev/null || pkg install -y tmux termux-api
    command -v jadx >/dev/null || echo "jadx not in pkg; install release zip + openjdk-17, put ~/bin/jadx on PATH"
    termux-wake-lock; echo "setup done. Run --doctor next." ;;
  --doctor)
    [ -f "$TOKEN_FILE" ] && chmod 600 "$TOKEN_FILE" && echo "PASS token file" || echo "FAIL token file — see header fix"
    r=$(send ping); [ "$r" = "PONG" ] && echo "PASS bridge+auth" || echo "FAIL bridge: $r"
    command -v jadx >/dev/null && echo "PASS jadx" || echo "FAIL jadx missing (only needed for APK decompile)"
    command -v tmux >/dev/null && echo "PASS tmux" || echo "FAIL tmux missing" ;;
  --once) send ping ;;
  *)
    echo "SecMon bridge helper polling 127.0.0.1:47821 (Ctrl+C stop)"
    backoff=2
    while true; do
      reply=$(send "shell poll") || { echo "retry in ${backoff}s"; sleep $backoff; backoff=$((backoff<60?backoff*2:60)); continue; }
      backoff=2
      case "$reply" in
        JOB*)
          id=$(echo "$reply" | awk '{print $2}')
          cmd=$(cat "$SHARED/cmd.txt" 2>/dev/null)
          echo "job $id: $cmd"
          ( cd "${CWD:-$HOME}" && timeout 900 bash -lc "$cmd" ) > "$SHARED/out.tmp" 2>&1
          code=$?
          head -c 524288 "$SHARED/out.tmp" > "$SHARED/out.txt"
          send "shell done $id $code" >/dev/null
          echo "job $id done exit $code" ;;
        NONE) sleep 2 ;;
        DENIED*) echo "$reply"; sleep 10 ;;
        *) echo "unexpected: $reply"; sleep 5 ;;
      esac
    done ;;
esac
