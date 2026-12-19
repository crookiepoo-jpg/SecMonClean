#!/data/data/com.termux/files/usr/bin/bash
# HUB v3.1.0 - XPipe-equivalent connection hub for Cody's Samsung Termux.
# One menu for verde / TV / SecMon Bridge / GitHub. No ADB steady state:
# ADB is explicit-confirm recovery only. Secrets live in env files, never
# printed: NODE_TOKEN in ~/.oldphone-node.env, bridge token ~/.secmon_token.
# Install: bash ~/downloads/xpipe-hub.sh --install   then: hub
set -u
VERSION=3.1.0
# ---- config (override in ~/.hub.env, no secrets there) ----
VERDE_LAN=192.168.4.26; VERDE_TS=100.86.112.88; NODE_HOST=127.0.0.1; NODE_PORT=18788 # cam tunnel end ONLY (Tailscale SSH :8022)
TV=192.168.4.23; SAMSUNG_LAN=192.168.4.28; ROUTER=192.168.4.1
BRIDGE_HOST=127.0.0.1; BRIDGE_PORT=47821; TV_RX_PORT=8787; SSH_PORT=8022
DOWNLOADS=$HOME/downloads; LOG=$HOME/.hub.log; SEEN=$HOME/.hub-seen; APPROVED=$HOME/.hub-approved; SUBNET=${SUBNET:-192.168.4.0/22}
_ASSESS_ENV=${HUB_BLE_ASSESS:-}; _ASSESS_MENU_ENV=${HUB_ASSESS_MENU:-}
[ -f ~/.hub.env ] && { set -a; . ~/.hub.env; set +a; }
[ -f ~/.oldphone-node.env ] && { set -a; . ~/.oldphone-node.env; set +a; }
[ -n "$_ASSESS_ENV" ] && HUB_BLE_ASSESS=$_ASSESS_ENV
[ -n "$_ASSESS_MENU_ENV" ] && HUB_ASSESS_MENU=$_ASSESS_MENU_ENV
HUB_BLE_ASSESS=${HUB_BLE_ASSESS:-on}; HUB_ASSESS_MENU=${HUB_ASSESS_MENU:-on}
# ---- v2.1.0 consistent high-contrast color-coded outputs ----
# Auto color on TTY only. Force: HUB_COLOR=1. Plain: NO_COLOR=1 or
# HUB_COLOR=0 or TERM=dumb or piped/redirected output (reports/logs plain).
COLOR_ON=0
if [ -z "${NO_COLOR+x}" ] && [ "${HUB_COLOR:-auto}" != 0 ]; then
  if [ "${HUB_COLOR:-auto}" = 1 ] || { [ "${TERM:-}" != dumb ] && [ -t 1 ]; }; then COLOR_ON=1; fi
fi
if [ "$COLOR_ON" = 1 ]; then
  GREEN='\033[1;32m'; RED='\033[1;31m'; YELLOW='\033[1;33m'; AMBER=$YELLOW
  CYAN='\033[1;36m'; MAGENTA='\033[1;35m'; BLUE='\033[1;34m'
  ORANGE='\033[1;38;5;208m'; VIOLET='\033[1;38;5;141m'; WHITE='\033[1;37m'
  DIM='\033[2m'; OFF='\033[0m'
else
  GREEN=''; RED=''; YELLOW=''; AMBER=''; CYAN=''; MAGENTA=''; BLUE=''
  ORANGE=''; VIOLET=''; WHITE=''; DIM=''; OFF=''
fi
MINT=$GREEN
say(){ printf '%b\n' "$*"; }
color_legend(){
  say "${CYAN}COLORS:${OFF} ${GREEN}● OK/approved${OFF} ${YELLOW}● WARN/unknown${OFF} ${RED}● CRITICAL/fail${OFF} ${CYAN}● info/header${OFF} ${MAGENTA}● BLE${OFF} ${BLUE}● Wi-Fi${OFF} ${ORANGE}● cell${OFF} ${VIOLET}● NFC${OFF} ${WHITE}● device${OFF}"
}
colorize_stream(){
  [ "$COLOR_ON" = 1 ] || { cat; return; }
  command -v python3 >/dev/null || { cat; return; }
  python3 -u /dev/fd/3 3<<'COLORPY'
import os, re, sys
C = {
 'green':'\033[1;32m','red':'\033[1;31m','yellow':'\033[1;33m',
 'cyan':'\033[1;36m','magenta':'\033[1;35m','blue':'\033[1;34m',
 'orange':'\033[1;38;5;208m','violet':'\033[1;38;5;141m',
 'white':'\033[1;37m','dim':'\033[2m','off':'\033[0m'}
ANSI = re.compile(r'\x1b\[[0-9;]*m')
def wrap(line, color):
    return C[color] + line + C['off'] if line else line
def hi(line, pattern, color, base):
    return re.sub(pattern, lambda m: C[color] + m.group(0) + C[base], line, flags=re.I)
def colorize(raw):
    line = ANSI.sub('', raw.rstrip('\n'))
    if not line.strip(): return line
    low = line.lower()
    # Legend: color each labelled token, keep labels readable in plain logs.
    if line.startswith('COLORS:'):
        out = C['cyan'] + 'COLORS:' + C['off']
        for label, color in [('● OK/approved','green'),('● WARN/unknown','yellow'),
                ('● CRITICAL/fail','red'),('● info/header','cyan'),('● BLE','magenta'),
                ('● Wi-Fi','blue'),('● cell','orange'),('● NFC','violet'),('● device','white')]:
            out += ' ' + C[color] + label + C['off']
        return out
    # Priority severity first, regardless of category.
    if re.match(r'\s*\d+!', line):
        base = 'red'
    elif re.match(r'\s*\d+\?', line):
        base = 'yellow'
    elif re.search(r'!!!|CRITICAL|\bFAIL(?:ED|URE)?\b|REFUSED|NO BLE/Wi-Fi DATA|ADB .*OPEN|risk (?:[7-9]\d|100)/100', line, re.I):
        base = 'red'
    elif re.search(r'!! WARNING !!|^\s*WARN\b|WARNING|UNKNOWN|low confidence|not exposed|unreachable|\bDOWN\b|offline|no ping|pending|\[OPEN\]|CASE OPEN|OPEN case', line, re.I):
        base = 'yellow'
    elif re.search(r'\bADB\b.*\bOPEN\b', line):
        base = 'red'
    elif re.match(r'\s*\[\d+\]\s+!?\s*ADB\b', line) or line.startswith('-- ADB'):
        base = 'yellow'
    elif re.match(r'\s*\[\d+\]\s+!?\s*WAN\b', line) or line.startswith('-- WAN'):
        base = 'yellow'
    elif re.match(r'\s*\[\d+\]\s+!?\s*Verde\b', line) or line.startswith('-- Verde'):
        base = 'green'
    elif re.match(r'\s*\[\d+\]\s+!?\s*TV\b', line) or line.startswith('-- TV'):
        base = 'yellow'
    elif re.match(r'\s*\[\d+\]\s+!?\s*SecMon\b', line) or line.startswith('-- SecMon'):
        base = 'cyan'
    elif re.match(r'\s*(BLE|Bluetooth)\b', line) or ' BLE ' in line or 'Bluetooth/BLE' in line:
        base = 'magenta'
    elif re.match(r'\s*Wi-?Fi\b', line) or ' WiFi=' in line or 'wifi_count=' in line:
        base = 'blue'
    elif re.match(r'\s*Cell\b', line) or ' cell=' in line:
        base = 'orange'
    elif 'NFC' in line:
        base = 'violet'
    elif re.match(r'\s*(OK\b|DONE\b|PASS\b|RF LIVE DONE|EXHAUSTED|\[x\])', line) or 'APPROVED/mine' in line or 'approved/mine: yes' in low or 'ADB closed' in line or 'single gateway shape' in low:
        base = 'green'
    elif re.match(r'\s*(\[\d+/\d+\]|==|╔|║|╚|CASE |Checklist:|NEXT:|Verdict|Target\(s\):|Question|Scope|Known|COLORS:)', line) or 'HUB DASHBOARD' in line or 'Network-shape' in line or 'Likely network shape' in line:
        base = 'cyan'
    elif line.startswith('┌─'):
        base = 'yellow' if 'unknown' in low else 'white'
    elif re.match(r'\s*Fix:', line) or 'Fix:' in line:
        base = 'cyan'
    elif re.match(r'\s*\d{4}-\d\d-\d\d \d\d:\d\d:\d\d', line):
        base = 'dim'
    else:
        base = 'white' if re.search(r'\b(?:gateway|extender|smart-tv|streaming|server|phone|camera|printer|iot)\b.*\d+%', low) else 'off'
    out = line
    # Semantic token highlights inside the line; restore base after each.
    if base != 'off':
        out = hi(out, r'APPROVED/mine|approved/mine: yes|\bclosed\b|\bDONE\b|\bPASS\b|EXHAUSTED|\[x\]', 'green', base)
        out = hi(out, r'\bUNKNOWN\b|\bWARN(?:ING)?\b|\bpending\b|\[ \]', 'yellow', base)
        out = hi(out, r'!!! CRITICAL !!!|\bCRITICAL\b|\bFAIL(?:ED)?\b|\bOPEN\b(?=.*(?:ADB|port))', 'red', base)
        out = hi(out, r'\bBLE\b|\bBluetooth\b', 'magenta', base)
        out = hi(out, r'\bWi-?Fi\b', 'blue', base)
        out = hi(out, r'\bCell\b', 'orange', base)
        out = hi(out, r'\bNFC\b', 'violet', base)
        # Numeric risk/confidence/RSSI thresholds.
        def risk_sub(m):
            n = int(m.group(1)); col = 'red' if n >= 70 else ('yellow' if n >= 40 else 'green')
            return C[col] + m.group(0) + C[base]
        out = re.sub(r'risk (\d+)/100', risk_sub, out, flags=re.I)
        def conf_sub(m):
            n = int(m.group(2)); col = 'green' if n >= 80 else ('cyan' if n >= 50 else 'yellow')
            return m.group(1) + C[col] + str(n) + '%' + C[base]
        out = re.sub(r'((?:ID-conf|confidence|conf)[ =]*)(\d+)%', conf_sub, out, flags=re.I)
        def rssi_sub(m):
            n = int(m.group(1)); col = 'green' if n >= -60 else ('yellow' if n >= -80 else 'red')
            return C[col] + m.group(0) + C[base]
        out = re.sub(r'(-\d+)dBm', rssi_sub, out)
        return C[base] + out + C['off']
    return out
buf = b''
while True:
    chunk = os.read(0, 4096)
    if not chunk: break
    buf += chunk
    while b'\n' in buf:
        raw, buf = buf.split(b'\n', 1)
        sys.stdout.write(colorize(raw.decode(errors='replace')) + '\n')
        sys.stdout.flush()
    if buf:  # prompt/partial line: show immediately, do not wait for newline
        sys.stdout.write(ANSI.sub('', buf.decode(errors='replace')))
        sys.stdout.flush(); buf = b''
COLORPY
}
run_colored(){ # run_colored [--no-legend] command...
  legend=1; [ "${1:-}" = --no-legend ] && { legend=0; shift; }
  if [ "$COLOR_ON" != 1 ]; then "$@"; return $?; fi
  { [ "$legend" = 1 ] && color_legend; "$@"; } | colorize_stream
  return ${PIPESTATUS[0]}
}
hub_legend(){
  color_legend
  printf '%s\n' 'OK verde approved/mine ADB closed' 'WARN unknown device pending' \
    '!!! CRITICAL !!! FAIL ADB 5555 OPEN risk 85/100' '== HUB info/header ==' \
    'BLE Tracker AA:BB -55dBm APPROVED/mine' 'WiFi Henson -67dBm' \
    'Cell serving -94dBm' 'NFC present-off' '┌─ 192.168.4.161 Roku type=streaming ID-conf 86% risk 20/100' \
    | colorize_stream
  say "Plain fallback: NO_COLOR=1 hub dashboard   Force color: HUB_COLOR=1 hub dashboard"
}
log(){ printf '%s %s\n' "$(date '+%F %T')" "$*" >>"$LOG" 2>/dev/null; }
step(){ say "${CYAN}[$1/$2]${OFF} $3"; }
fail(){ say "${RED}FAIL:${OFF} $1"; [ -n "${2:-}" ] && say "  ${CYAN}Fix:${OFF} $2"; log "FAIL $1"; }
ok(){ say "${MINT}OK${OFF}  $1"; }
warn(){ say "${AMBER}WARN${OFF} $1"; }
# v1.6.0 strong warnings: color + plain !!! markers (visible even if ANSI stripped)
crit(){ say "${RED}!!! CRITICAL !!!${OFF} $1"; log "CRITICAL $1"; }
strong_warn(){ say "${AMBER}!! WARNING !!${OFF} $1"; log "WARNING $1"; }
crit_banner(){ say "${RED}╔══════════════════════════════════════════════╗${OFF}"; say "${RED}║ !!! $1 !!!${OFF}"; say "${RED}╚══════════════════════════════════════════════╝${OFF}"; }
confirm(){ # confirm "question" -> 0 yes. Destructive/ADB gate. Never auto-yes.
  printf '%b' "${AMBER}$1 [y/N] ${OFF}"; { [ -r /dev/tty ] && read -r a </dev/tty; } 2>/dev/null || read -r a || a=""
  case "$a" in y|Y|yes|YES) return 0;; *) say "Cancelled."; return 1;; esac
}
port_open(){ timeout ${3:-1} bash -c "</dev/tcp/$1/$2" 2>/dev/null; }
ensure_state(){ mkdir -p "$HOME" 2>/dev/null; touch "$SEEN" "$APPROVED" "$LOG" 2>/dev/null || true; }
count_lines(){ ensure_state; awk 'END{print NR+0}' "$1" 2>/dev/null || echo 0; }
count_matches(){ ensure_state; awk -v pat="$2" '$0 ~ pat{c++} END{print c+0}' "$1" 2>/dev/null || echo 0; }
jfield(){ printf '%s' "$1" | sed -n "s/.*\"$2\": *\"\{0,1\}\([^\",}]*\).*/\1/p" | head -1; }
compact_guard(){ g=$1; say "     guard: locked=$(jfield "$g" locked) enabled=$(jfield "$g" enabled) checks=$(jfield "$g" check_count) restarts=$(jfield "$g" restart_count) node_uptime=$(jfield "$g" node_uptime_sec)s"; }
compact_update(){ u=$1; say "     update: phase=$(jfield "$u" phase) bundle=$(jfield "$u" bundle_version) server_push=$(jfield "$u" server_push) adb_open=$(jfield "$u" adb_tcp_open)"; }
compact_health(){ say "verde node $BASE v$(jfield "$HEALTH" version)"; }
http_get(){ curl -s --connect-timeout 3 -m "${3:-6}" ${NODE_TOKEN:+-H "X-Node-Token: $NODE_TOKEN"} "http://$NODE_HOST:$NODE_PORT$2" 2>/dev/null; } # tunnel only, host arg ignored
# Cam ONLY via Samsung tunnel end (Tailscale SSH :8022 to verde tailnet).
# No LAN cam path. Sets BASE/HOST or fails loud.
detect_verde(){
  out=$(curl -s --connect-timeout 3 -m 6 "http://$NODE_HOST:$NODE_PORT/health" 2>/dev/null)
  case "$out" in *'"ok"'*) BASE="http://$NODE_HOST:$NODE_PORT"; HOST=$VERDE_TS; HEALTH=$out; return 0;; esac
  BASE=""; HOST=""; return 1
}
need_token(){ [ -n "${NODE_TOKEN:-}" ] || { fail "NODE_TOKEN missing" "it lives in ~/.oldphone-node.env (600). Re-pair via push-all-devices bootstrap; never paste it in chat"; return 1; }; }
need_verde(){ detect_verde || { fail "cam tunnel 127.0.0.1:18788 down" "run: core cam restart (Tailscale SSH :8022 to verde), then hub status"; return 1; }; }
# Wrong-device guard: refuse to act if target IP answers as something else.
guard_target(){ # guard_target ip expected-substring label
  body=$(curl -s --connect-timeout 3 -m 5 "http://$NODE_HOST:$NODE_PORT/health" 2>/dev/null) # tunnel only
  case "$body" in *"$2"*) return 0;; "") warn "$3 $1 no health answer (down or wrong device)"; return 1;;
    *) fail "$3 $1 answered but is NOT verde node: $body" "check IP in ~/.hub.env; refusing to send commands to wrong device"; return 1;; esac
}
ensure_state
preflight(){
  step 1 4 "Preflight: tools"
  miss=""; for t in curl timeout; do command -v $t >/dev/null || miss="$miss $t"; done
  [ -n "$miss" ] && { fail "missing tools:$miss" "pkg install curl coreutils"; return 1; }
  for t in nmap adb gh ssh scp rsync termux-dialog; do command -v $t >/dev/null || warn "optional $t missing (that feature will say so)"; done
  step 2 4 "Preflight: secrets (metadata only, never printed)"
  if [ -n "${NODE_TOKEN:-}" ]; then ok "NODE_TOKEN present (len ${#NODE_TOKEN})"; else warn "NODE_TOKEN missing - guard/push actions disabled"; fi
  if [ -f ~/.secmon_token ]; then p=$(stat -c %a ~/.secmon_token 2>/dev/null); [ "$p" = 600 ] && ok "bridge token file 600" || warn "bridge token file mode $p, want 600: chmod 600 ~/.secmon_token"
  else warn "no ~/.secmon_token - SecMon Bridge pairing needed"; fi
  step 3 4 "Preflight: network auto-detect"
  if detect_verde; then ok "$(compact_health)"; else warn "cam tunnel down — core cam restart"; fi
  port_open "$TV" 5555 && warn "TV ADB 5555 OPEN (exposure - turn USB debugging OFF when done)" || ok "TV ADB closed"
  step 4 4 "Preflight: downloads/repos"
  [ -d "$DOWNLOADS" ] && ok "$DOWNLOADS exists" || warn "$DOWNLOADS missing"
  log "preflight done"
}
status(){
  say "${MINT}== HUB v$VERSION connections ==${OFF}"
  if detect_verde; then ok "$(compact_health)"
    if [ -n "${NODE_TOKEN:-}" ]; then g=$(http_get "$HOST" /guard/status); [ -n "$g" ] && compact_guard "$g" || warn "guard status empty (token?)"; fi
    u=$(http_get "$HOST" /update/status); [ -n "$u" ] && compact_update "$u"
  else fail "cam tunnel DOWN" "core cam restart (Tailscale SSH :8022)"; fi
  port_open "$VERDE_LAN" 5555 && warn "verde ADB 5555 OPEN - turn Wireless debugging OFF" || ok "verde ADB closed (steady state)"
  if ping -c1 -W2 "$TV" >/dev/null 2>&1; then ok "TV $TV ping"; else warn "TV $TV no ping (standby?)"; fi
  port_open "$TV" 5555 && warn "TV ADB 5555 OPEN" || ok "TV ADB closed"
  rx=$(curl -s --connect-timeout 2 -m 4 "http://$SAMSUNG_LAN:$TV_RX_PORT/health" 2>/dev/null)
  [ -n "$rx" ] && ok "TV receiver $rx" || warn "TV receiver :$TV_RX_PORT down (title alerts paused)"
  port_open "$BRIDGE_HOST" "$BRIDGE_PORT" && ok "SecMon Bridge $BRIDGE_HOST:$BRIDGE_PORT" || warn "SecMon Bridge down - open SecMon, Bridge ON"
  if command -v gh >/dev/null; then gh auth status >/dev/null 2>&1 && ok "GitHub gh authed" || warn "gh not authed: gh auth login"; else warn "gh missing: pkg install gh"; fi
  for d in "$DOWNLOADS"/secmon-clean "$DOWNLOADS"/verde-guard "$DOWNLOADS"/verde-portal "$DOWNLOADS"/tv-agent; do
    [ -d "$d/.git" ] && say "     repo $(basename $d): $(git -C $d status --porcelain 2>/dev/null | wc -l) dirty, $(git -C $d log -1 --format=%h\ %s 2>/dev/null)"
  done
}
guard_cmd(){ # lock|unlock|check|restart
  need_token || return 1; need_verde || return 1
  guard_target "$HOST" '"ok"' verde || return 1
  case "$1" in
    lock) confirm "LOCK verde now? Samsung-only unlock after." || return 1; path=/guard/command; body='{"command":"lock"}';;
    unlock) path=/guard/command; body='{"command":"unlock"}';;
    check) path=/guard/check; body='{}';;
    restart) confirm "RESTART verde node?" || return 1; path=/guard/check; body='{"restart":true}';;
  esac
  step 1 2 "Sending $1 to $BASE$path"
  r=$(curl -s --connect-timeout 3 -m 10 -X POST "$BASE$path" -H "X-Node-Token: $NODE_TOKEN" -H 'Content-Type: application/json' -d "$body" -w '\nHTTP %{http_code}')
  say "$r"; log "guard $1 -> $r"
  step 2 2 "Verifying guard status"; sleep 2; http_get "$HOST" /guard/status; echo
}
server_push(){
  [ -f "$DOWNLOADS/server-push.sh" ] || { fail "server-push.sh missing in $DOWNLOADS" "download it from chat, then rerun"; return 1; }
  need_verde || return 1; ok "verde reachable $BASE - pushing via server (no ADB)"
  bash "$DOWNLOADS/server-push.sh" "$@"
}
scan(){
  command -v nmap >/dev/null || { fail "nmap missing" "pkg install nmap"; return 1; }
  step 1 3 "Scan verde tailnet $VERDE_TS + cam tunnel"; nmap -Pn -p 5555,8022,8080 "$VERDE_TS" 2>/dev/null | grep -E '^[0-9]+/tcp|Host is'; port_open 127.0.0.1 18788 1 && say "cam-ssh tunnel 127.0.0.1:18788 UP" || say "cam-ssh tunnel DOWN — core cam restart"
  step 2 3 "Scan TV $TV"; nmap -Pn -p 5555,8008,8009,8443 "$TV" 2>/dev/null | grep -E '^[0-9]+/tcp|Host is'
  step 3 3 "Scan router $ROUTER"; nmap -Pn -p 53,80,443,1900,7547 "$ROUTER" 2>/dev/null | grep -E '^[0-9]+/tcp|Host is'
  say "Want: verde ssh:8022 web:8080 cam-ssh:18788(tunnel) up, 5555 closed. TV 5555 closed."
}
shell_verde(){
  # SSH to verde Termux sshd (8022). One-time enable on verde: pkg install openssh; sshd
  need_verde || return 1
  port_open "$HOST" "$SSH_PORT" || { fail "verde SSH :$SSH_PORT closed" "one-time on verde Termux: pkg install openssh && sshd  (then hub shell). No ADB needed after"; return 1; }
  say "SSH verde $HOST:$SSH_PORT (exit to return)"; ssh -p "$SSH_PORT" "$HOST"
}
files(){ # files push|pull local remote  (scp/rsync over verde SSH)
  need_verde || return 1
  port_open "$HOST" "$SSH_PORT" || { fail "verde SSH closed, cannot transfer" "enable sshd on verde once (see hub shell)"; return 1; }
  case "${1:-}" in
    push) [ -e "${2:-}" ] || { fail "local file missing: ${2:-}" "hub files push <local> <verde-path>"; return 1; }
      confirm "Copy $2 -> verde:$3 ?" || return 1
      if command -v rsync >/dev/null; then rsync -avP -e "ssh -p $SSH_PORT" "$2" "$HOST:$3"; else scp -P "$SSH_PORT" -r "$2" "$HOST:$3"; fi;;
    pull) confirm "Copy verde:$2 -> $3 ?" || return 1
      if command -v rsync >/dev/null; then rsync -avP -e "ssh -p $SSH_PORT" "$HOST:$2" "$3"; else scp -P "$SSH_PORT" -r "$HOST:$2" "$3"; fi;;
    *) say "hub files push <local> <verde-path> | hub files pull <verde-path> <local>";;
  esac
}
tv_shell(){
  warn "TV ADB shell = recovery only, not steady state."
  confirm "Open TV ADB shell $TV:5555? Turn USB debugging OFF after." || return 1
  command -v adb >/dev/null || { fail "adb missing" "pkg install android-tools"; return 1; }
  adb connect "$TV:5555" && adb -s "$TV:5555" shell
}
bridge(){
  port_open "$BRIDGE_HOST" "$BRIDGE_PORT" && ok "Bridge listening $BRIDGE_HOST:$BRIDGE_PORT" || fail "Bridge down" "open SecMon > Console, Bridge ON, helper in tmux"
  [ -f ~/.secmon_token ] && ok "token file present (never printed)" || warn "no token file"
  for s in ~/termux-bridge.sh "$DOWNLOADS/termux-bridge.sh"; do [ -f "$s" ] && { say "Doctor: $s --doctor"; bash "$s" --doctor; break; }; done
}
github(){
  command -v gh >/dev/null || { fail "gh missing" "pkg install gh && gh auth login"; return 1; }
  gh auth status 2>&1 | head -5
  for r in SecMonClean VerdeGuard VerdePortal TVAgent; do
    say "-- crookiepoo-jpg/$r"; gh run list -R "crookiepoo-jpg/$r" --limit 1 2>/dev/null || warn "no runs / repo missing"
  done
}
logs(){
  say "== hub log"; tail -20 "$LOG" 2>/dev/null || say "(none yet)"
  if detect_verde && [ -n "${NODE_TOKEN:-}" ]; then say "== verde security events"; http_get "$HOST" /security/events; echo; fi
  [ -f "$DOWNLOADS/tv-title-history.txt" ] && { say "== TV titles"; tail -10 "$DOWNLOADS/tv-title-history.txt"; }
}
install_hub(){ ensure_state;
  step 1 3 "Installing hub to ~/bin/hub"; mkdir -p ~/bin ~/.shortcuts
  cp "$0" ~/bin/hub && chmod +x ~/bin/hub || { fail "copy failed" "run from downloaded xpipe-hub.sh"; return 1; }
  step 2 3 "Termux:Widget shortcuts"
  for n in digest status lock unlock check push discover gui dashboard fix hardcore ble rf report probe sources info investigate shape legend chart assess ble-assess orbit nav macro micro; do
    case $n in push) c="hub push";; *) c="hub $n";; esac
    printf '#!/data/data/com.termux/files/usr/bin/bash\n%s\n' "$c" > ~/.shortcuts/hub-$n; chmod +x ~/.shortcuts/hub-$n
  done
  step 3 3 "PATH check"
  case ":$PATH:" in *":$HOME/bin:"*) ok "~/bin on PATH";; *) warn "add to ~/.bashrc: export PATH=\$HOME/bin:\$PATH";; esac
  ok "Installed. Run: hub   (widget: add Termux:Widget, pick hub-status etc)"
  preflight
}
# ---- v1.1.0 device discovery + GUI ----
identify(){ # ip -> label (known mine first)
  case "$1" in
    "$VERDE_LAN"|"$VERDE_TS") echo "verde node (mine)";;
    "$TV") echo "BeyondTV5 TV (mine, untrusted)";;
    "$ROUTER") echo "router/gateway (mine)";;
    "$SAMSUNG_LAN"|100.68.211.98) echo "Samsung Galaxy A42 (mine)";;
    192.168.4.31|192.168.4.159) echo "extender/AP candidate (verify)";;
    *) if [ -f "$APPROVED" ] && grep -qx "$1" "$APPROVED" 2>/dev/null; then echo "approved/mine"; else echo "unknown"; fi;;
  esac
}
card(){ # ip mac name
  lbl=$(identify "$1"); dot="${MINT}●${OFF}"; [ "$lbl" = unknown ] && dot="${AMBER}●${OFF}"
  say "┌─ $dot $1  $lbl"
  say "│  mac: ${2:-?}  name: ${3:-?}"
  extra=""
  case "$1" in "$VERDE_LAN"|"$VERDE_TS"|"$TV"|"$ROUTER")
    [ "$1" = "$VERDE_TS" ] && port_open 127.0.0.1 18788 1 && extra="$extra cam-ssh:18788(tunnel)"; port_open "$1" 8080 1 && extra="$extra web:8080"
    port_open "$1" 5555 1 && extra="$extra ${RED}ADB:5555-OPEN${OFF}"
    port_open "$1" 8022 1 && extra="$extra ssh:8022"
    port_open "$1" 8008 1 && extra="$extra cast:8008";;
  esac
  [ -n "$extra" ] && say "│  ports:$extra"
  say "└─ actions: hub info $1 | hub device $1"
}
discover(){
  step 1 5 "LAN discovery $SUBNET (own network only)"
  command -v nmap >/dev/null || { fail "nmap missing" "pkg install nmap"; return 1; }
  raw=$(timeout 90 nmap -sn "$SUBNET" 2>/dev/null)
  ips=$(printf '%s\n' "$raw" | sed -n 's/.*(\([0-9.]*\)).*/\1/p; s/^Nmap scan report for \([0-9.]*\)$/\1/p' | sort -u)
  [ -n "$ips" ] || { fail "no hosts found on $SUBNET" "check Wi-Fi Henson, subnet in ~/.hub.env SUBNET="; return 1; }
  step 2 5 "ARP / neighbour table"
  neigh=$(ip neigh 2>/dev/null || arp -a 2>/dev/null || true); [ -n "$neigh" ] && say "$neigh" | head -30 || warn "no neighbour table (normal unrooted)"
  step 3 5 "mDNS / Bonjour services"
  if command -v avahi-browse >/dev/null; then timeout 8 avahi-browse -art 2>/dev/null | head -30
  elif command -v dns-sd >/dev/null; then timeout 8 dns-sd -B _services._dns-sd._udp 2>/dev/null | head -30
  else warn "mDNS tool missing (optional): pkg install avahi"; fi
  step 4 5 "Tailscale peers"
  if command -v tailscale >/dev/null; then timeout 10 tailscale status 2>/dev/null | head -20 || warn "tailscale CLI not logged in on Samsung"
  else say "  verde tailnet $VERDE_TS  Samsung 100.68.211.98 (CLI optional)"; fi
  step 5 5 "Device cards + new-device check"
  touch "$SEEN" "$APPROVED" 2>/dev/null; new=0; count=0
  for ip in $ips; do
    count=$((count+1))
    mac=$(printf '%s\n' "$neigh" | grep -w "$ip" | grep -oE '([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}' | head -1)
    name=$(printf '%s\n' "$raw" | grep -B0 -A0 "($ip)" | sed 's/Nmap scan report for //;s/ (.*//' | head -1)
    card "$ip" "$mac" "$name"
    if ! grep -qx "$ip" "$SEEN" 2>/dev/null; then
      lbl=$(identify "$ip")
      if [ "$lbl" = unknown ]; then new=$((new+1)); warn "NEW unknown device $ip - approve if mine: hub approve $ip"
        command -v termux-notification >/dev/null && termux-notification -t "HUB new device" -c "$ip unknown on LAN" 2>/dev/null
        log "NEW-DEVICE $ip"
      fi
      echo "$ip" >> "$SEEN"
    fi
  done
  ok "Discovery done: $count hosts, $new new unknown. Approved/mine still listed here + Pentest."
}
approve_device(){ [ -n "${1:-}" ] || { fail "usage hub approve <ip>" "hub discover first"; return 1; }
  touch "$APPROVED"; grep -qx "$1" "$APPROVED" || echo "$1" >> "$APPROVED"; ok "Approved/mine $1 (hidden OSINT noise only, still in discovery/pentest)"; }
device_menu(){ ip=${1:-}; [ -n "$ip" ] || { fail "usage hub device <ip>" "hub discover"; return 1; }
  say "${MINT}== DEVICE $ip ==${OFF} $(identify "$ip")"; device_intel "$ip" "" "drill" "99"; hub_ble 8
  say " 1 Ping  2 Ports  3 Approve/mine  4 Verde controls (verde only)  0 Back"
  printf 'Pick: '; { [ -r /dev/tty ] && read -r c </dev/tty; } 2>/dev/null || read -r c || c=0
  case "$c" in
    1) ping -c3 -W2 "$ip";;
    2) command -v nmap >/dev/null && nmap -Pn -p 22,53,80,443,5555,8008,8022,8080,8443 "$ip" 2>/dev/null | grep -E '^[0-9]+/tcp|Host is' || fail "nmap missing" "pkg install nmap";;
    3) approve_device "$ip";;
    4) if [ "$ip" = "$VERDE_LAN" ] || [ "$ip" = "$VERDE_TS" ]; then guard_cmd check; else fail "wrong-device guard: $ip is not verde" "verde controls refused"; fi;;
    *) say "Back.";;
  esac
}
gui(){
  if command -v termux-dialog >/dev/null; then
    out=$(termux-dialog radio -t "HUB v$VERSION" -v "Digest one-screen,Path nav macro/micro,Orbit solar chart,Signal charts,Assess signals,Expand signal assess,Color legend,RF live (SecMon),Network shape,Info any address,Report export,Deep probe,BLE scan (SecMon),Fix all,Hardcore discovery,Dashboard,Status,Discover devices,LOCK verde,UNLOCK verde,CHECK node,Server-push,Port scan,Logs" 2>/dev/null)
    pick=$(printf '%s' "$out" | tr -d '\\' | sed -n 's/.*"text": *"\([^"]*\)".*/\1/p')
    case "$pick" in
      "Digest one-screen") run_colored hub_digest;; "Path nav macro/micro") run_colored hub_nav;; "Orbit solar chart") run_colored hub_orbit;; "Signal charts") run_colored hub_chart;; "Assess signals") run_colored hub_assess;; "Expand signal assess") run_colored hub_assess expand;; "Color legend") hub_legend;; "RF live (SecMon)") run_colored hub_rf 30 2;; "Network shape") run_colored hub_shape;; "Info any address") run_colored hub_info "";; "Report export") hub_report;; "Deep probe") printf 'IP: '; read -r a; run_colored hub_probe "$a";;
      "BLE scan (SecMon)") run_colored hub_ble 8;; "Fix all") fix_all;; "Hardcore discovery") hardcore;; Dashboard) run_colored --no-legend dashboard;; Status) run_colored status;; "Discover devices") run_colored discover;; "LOCK verde") guard_cmd lock;;
      "UNLOCK verde") guard_cmd unlock;; "CHECK node") guard_cmd check;;
      "Server-push") server_push;; "Port scan") scan;; Logs) logs;;
      *) warn "GUI cancelled - opening menu"; menu;;
    esac
  else warn "termux-dialog missing: pkg install termux-api (+ Termux:API app). Mint menu:"; menu; fi
}


# ---- v1.4.0 dashboard detailed intel (dashboard only, defensive own network) ----
INTEL_PORTS=${INTEL_PORTS:-21,22,23,53,80,111,135,139,443,445,554,631,1900,3389,5000,5353,5555,5900,8008,8009,8022,8080,8443,8787,9100,62078}
HUB_PROBE=${HUB_PROBE:-deep}  # deep|fast ; deep = -sV intensity7 + banner/http-title/ssl-cert NSE + OS guess (own LAN only)
vendor_mac(){ case "$(printf '%s' "${1:-}" | tr 'A-F' 'a-f' | cut -c1-8)" in
  ae:7f:b2) echo "verde randomized MAC";; 00:1a:11|3c:5a:b4|f4:f5:d8) echo Google;;
  dc:a6:32|b8:27:eb|e4:5f:01) echo RaspberryPi;; 00:17:88) echo PhilipsHue;;
  44:65:0d|fc:a6:67|68:37:e9) echo Amazon;; b0:be:76|8c:85:90) echo Apple;;
  5c:3c:27|78:bd:bc|cc:07:ab) echo Samsung;; 00:0c:29|00:50:56) echo VMware;;
  00:1d:d8|d8:50:e6|24:6f:28) echo "eero/Amazon";; 8c:3b:ad|00:0e:58) echo Sonos;;
  5c:aa:fd|b8:ee:7b|d4:6d:6d) echo Roku;; 3c:22:fb|a4:83:e7|f0:18:98) echo Apple;;
  48:b0:2d|7c:2f:80|94:08:53) echo Samsung;; 00:24:32|24:5e:be) echo Synology;;
  00:11:32|00:08:9b) echo "NAS/QNAP";; 00:1c:c0|e0:63:da) echo Ubiquiti;;
  00:0f:b5|00:18:39) echo Netgear;; 00:1f:33|00:24:01) echo "TP-Link/D-Link";;
  b4:fb:e4|18:b4:30|64:16:66) echo Nest/Google;; 74:c2:46|50:dc:e7) echo Amazon;;
  *) echo "vendor? (randomized/unknown OUI)";; esac; }
# v1.6.0 auto identification: type + OS + confidence from label/ports/vendor/hostname
device_type(){ # ip label ports_text hostname vendor
  case "$1" in "$VERDE_LAN"|"$VERDE_TS") echo "server-node/camera"; return;; "$TV") echo "smart-TV"; return;;
    "$ROUTER") echo "router/gateway"; return;; "$SAMSUNG_LAN"|100.68.211.98) echo "phone"; return;; esac
  case "$3 $4 $5" in *Roku*|*roku*|*8008*|*Cast*|*cast*) echo "streaming/TV";;
    *554*|*RTSP*|*camera*|*Camera*) echo "camera";;
    *9100*|*631*|*printer*|*Printer*) echo "printer";;
    *445*|*SMB*|*Synology*|*NAS*) echo "NAS/file-server";;
    *1900*|*eero*|*extender*|*AP*) echo "extender/AP";;
    *62078*|*Apple*|*iPhone*) echo "Apple-device";;
    *Samsung*|*Galaxy*) echo "Samsung-device";;
    *5555*|*ADB*|*Android*) echo "Android-device";;
    *22*|*SSH*|*RaspberryPi*) echo "Linux-host";;
    *) echo "unknown-type";; esac; }
id_confidence(){ # label ports hostname vendor mac -> pct
  c=35; [ "$1" != unknown ] && c=$((c+35)); [ -n "$2" ] && c=$((c+15))
  [ -n "$3" ] && [ "$3" != "?" ] && c=$((c+10)); case "$4" in *'?'*) :;; *) c=$((c+10));; esac
  [ -n "$5" ] && c=$((c+5)); [ "$c" -gt 99 ] && c=99; echo "$c"; }
risk_score(){ # ports_text label -> score 0-100 + crit ports handled by caller
  s=0; for pp in 5555 23 21 3389 5900 445 1900 554 80 8080 8008; do
    case " $1 " in *" $pp/"*|*" $pp "*) case $pp in 5555) s=$((s+50));; 23|21) s=$((s+35));; 3389|5900) s=$((s+30));; 445|1900|554) s=$((s+20));; *) s=$((s+10));; esac;; esac
  done; [ "$2" = unknown ] && s=$((s+15)); [ "$s" -gt 100 ] && s=100; echo "$s"; }
ttl_os(){ ttl=$(ping -c1 -W2 "$1" 2>/dev/null | sed -n 's/.*ttl=\([0-9]*\).*/\1/p' | head -1)
  case "${ttl:-}" in ''|*[!0-9]*) echo "OS? ttl=?";; *)
    if [ "$ttl" -le 64 ]; then echo "Linux/Android ttl=$ttl"; elif [ "$ttl" -le 128 ]; then echo "Windows ttl=$ttl"; else echo "network-device ttl=$ttl"; fi;; esac; }
os_guess(){ ip=$1; lbl=$(identify "$ip")
  case "$ip" in "$VERDE_LAN"|"$VERDE_TS") echo "Android (verde Hotpepper)"; return;;
    "$TV") echo "Android TV 9 BeyondTV5"; return;; "$SAMSUNG_LAN"|100.68.211.98) echo "Android 13 Galaxy A42"; return;;
    "$ROUTER") echo "router firmware"; return;; esac
  ttl_os "$ip"; }
port_risk(){ case "$1" in
  21) echo "FTP cleartext creds -> disable/use SFTP";; 23) echo "Telnet cleartext shell -> disable";;
  53) echo "DNS open -> LAN-only, no WAN recursion";; 80) echo "HTTP admin cleartext -> HTTPS/strong pass";;
  443) echo "HTTPS admin -> strong pass, patch";; 445) echo "SMB file share -> patch, strong pass, LAN-only";;
  554) echo "RTSP camera -> change default pass, LAN/Tailscale only";; 1900) echo "UPnP/SSDP -> UPnP OFF on router";;
  3389) echo "RDP remote desktop -> disable/VPN-only, MFA";; 5555) echo "ADB shell CRITICAL -> debugging OFF";;
  8008|8009) echo "Cast -> trusted LAN only, guest isolation";; 8022|22) echo "SSH -> key auth, no password";;
  8443) echo "HTTPS alt admin -> strong pass, patch";; 8787) echo "TV receiver -> HMAC secret, LAN-only";;
  18788) echo "cam tunnel localhost-only -> Tailscale SSH :8022, never LAN";;   9100) echo "printer raw -> LAN-only, patch";; 111) echo "RPC portmapper -> disable/LAN-only";;
  135|139) echo "Windows RPC/NetBIOS -> patch, LAN-only, disable if unused";;
  631) echo "IPP printing -> LAN-only, patch";; 5000) echo "UPnP/app service -> identify, LAN-only";;
  5353) echo "mDNS -> LAN-only, identify service";; 5900) echo "VNC remote desktop -> disable/VPN-only, strong pass";;
  8080) echo "HTTP alt admin -> HTTPS/strong pass";; 62078) echo "Apple sync/lockdown -> trusted LAN only";;
  *) echo "service -> patch, strong pass, LAN-only";; esac; }
banner_grab(){ # ip port -> short banner/title, 2s cap, read-only
  case "$2" in 80|8008|8080|8443|8787|443)
    timeout 3 curl -skI --connect-timeout 2 -m 3 "http://$1:$2/" 2>/dev/null | grep -iE '^(HTTP|Server:|Location:)' | head -2 | tr '\r\n' ' ' | cut -c1-90;;
  *) timeout 2 bash -c "exec 3<>/dev/tcp/$1/$2; head -c 80 <&3" 2>/dev/null | tr -cd '[:print:] ' | cut -c1-80;; esac; }
ports_intel(){ # ip -> lines "port/service banner | risk"
  ip=$1
  if command -v nmap >/dev/null; then
    if [ "$HUB_PROBE" = deep ]; then _nm="timeout 35 nmap -Pn -T4 --max-retries 1 --host-timeout 30s -sV --version-intensity 7 --osscan-guess --script banner,http-title,ssl-cert -p $INTEL_PORTS $ip"
    else _nm="timeout 15 nmap -Pn -T4 --max-retries 1 --host-timeout 12s -sV --version-light -p $INTEL_PORTS $ip"; fi
    $_nm 2>/dev/null | grep -E '^[0-9]+/tcp +open|^\|.*(banner|http-title|ssl-cert|Subject|commonName)|^Running:|^OS details:|^Aggressive OS guesses:' | while read -r line; do
      case "$line" in '|'*|Running:*|'OS details:'*|'Aggressive OS guesses:'*) say "│    probe: $(printf '%s' "$line" | cut -c1-110)"; continue;; esac
      port=$(printf '%s' "$line" | cut -d/ -f1); svc=$(printf '%s' "$line" | awk '{print $3}'); ver=$(printf '%s' "$line" | cut -d' ' -f4- | cut -c1-50)
      b=$(banner_grab "$ip" "$port"); [ -n "$b" ] && ver="$ver [$b]"
      say "│  $port/$svc $ver"
      say "│    way-in: $(port_risk "$port")"
    done
  else
    for port in $(printf '%s' "$INTEL_PORTS" | tr ',' ' '); do port_open "$ip" "$port" 1 && { say "│  $port/open $(banner_grab "$ip" "$port")"; say "│    way-in: $(port_risk "$port")"; }; done
  fi; }
device_intel(){ # ip mac sensors conf
  ip=$1; mac=${2:-}; [ -z "$mac" ] && mac=$(ip neigh 2>/dev/null | grep -w "$ip" | grep -oE '([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}' | head -1)
  lbl=$(identify "$ip"); vendor=$(vendor_mac "$mac")
  host=$(timeout 3 getent hosts "$ip" 2>/dev/null | awk '{print $2}' | head -1); [ -z "$host" ] && host="?"
  pingline=$(ping -c2 -W2 "$ip" 2>/dev/null | grep -E 'time=|rtt|round-trip' | tail -1)
  latency=$(printf '%s' "$pingline" | sed -n 's/.*time=\([0-9.]*\).*/\1ms/p; s/.*= [0-9.]*\/\([0-9.]*\)\/.*/avg \1ms/p' | head -1); [ -z "$latency" ] && latency="?"
  ports_out=$(ports_intel "$ip")
  open_ports=$(printf '%s\n' "$ports_out" | sed -n 's/^│  \([0-9]*\)\/.*/\1/p' | tr '\n' ' ')
  nopen=$(printf '%s' "$open_ports" | wc -w); nopen=$(printf '%s' "$nopen" | tr -d ' ')
  dtype=$(device_type "$ip" "$lbl" "$ports_out $open_ports" "$host" "$vendor")
  idconf=$(id_confidence "$lbl" "$open_ports" "$host" "$vendor" "$mac")
  # fuse caller confidence with identification confidence
  conf=${4:-$idconf}; [ "$idconf" -gt "$conf" ] 2>/dev/null && conf=$idconf
  risk=$(risk_score "$open_ports" "$lbl")
  crit_ports=""; for pp in 5555 23 21 3389 5900; do case " $open_ports " in *" $pp "*) crit_ports="$crit_ports $pp";; esac; done
  dot="${MINT}●${OFF}"; [ "$lbl" = unknown ] && dot="${AMBER}●${OFF}"; [ -n "$crit_ports" ] && dot="${RED}●${OFF}"
  say "┌─ $dot $ip  $lbl  type=$dtype  ID-conf ${conf}%  risk $risk/100  sensors ${3:-LAN}"
  say "│  OS: $(os_guess "$ip")  vendor: $vendor  MAC: ${mac:-?}"
  say "│  host: $host  latency: $latency  open-ports: $nopen ${open_ports:-none}"
  [ -n "$ports_out" ] && printf '%s\n' "$ports_out" || say "│  no open ports in probe set (closed/filtered or off)"
  if [ -n "$crit_ports" ]; then crit "$ip $lbl CRITICAL way-in port(s):$crit_ports - fix first (see way-in lines)"
  elif [ "$risk" -ge 40 ]; then strong_warn "$ip $lbl elevated risk $risk/100 - review way-in lines"
  elif [ "$lbl" = unknown ]; then strong_warn "$ip UNKNOWN device type=$dtype ID-conf ${conf}% - identify or: hub approve $ip if yours"; fi
  say "└─ drill: hub info $ip | hub device $ip | deep: hub probe $ip"
}
hub_probe(){ hub_info "${1:-}"; }  # v1.7.0 any form; private deep, public info-only
# ---- v1.7.0 hub info <any address/destination form>: way-in + info ----
# Forms: IPv4, IPv6, hostname, host:port, ip:port, [ipv6]:port, URL,
# MAC (aa:bb:.. / aa-bb-.. / aabb.ccdd.eeff), BLE address, Tailscale
# name/IP (*.ts.net, 100.64/10), aliases verde|tv|router|samsung.
# Private/LAN/tailnet = deep probing (own network). Public = DNS/reverse
# info ONLY, no port scan/banner/probe, defensive guidance.
is_ipv4(){ case "$1" in *[!0-9.]*|.*|*.|*..*) return 1;; esac
  _oIFS=$IFS; IFS=.; set -- $1; IFS=$_oIFS; [ $# -eq 4 ] || return 1
  for _o in "$@"; do [ -n "$_o" ] && [ "$_o" -le 255 ] 2>/dev/null || return 1; done; }
is_ipv6(){ case "$1" in *:*::*|*:*:*) case "$1" in *[!0-9a-fA-F:.]*) return 1;; *) return 0;; esac;; *) return 1;; esac; }
norm_mac(){ m=$(printf '%s' "$1" | tr 'A-F' 'a-f' | tr -d ':. -')
  case "$m" in *[!0-9a-f]*|'') return 1;; esac; [ "${#m}" -eq 12 ] || return 1
  printf '%s' "$m" | sed 's/\(..\)/\1:/g;s/:$//'; }
ip_scope(){ # ip -> private|tailnet|loopback|public
  case "$1" in
    127.*|::1) echo loopback;;
    192.168.*|10.*|169.254.*) echo private;;
    172.*) o=$(printf '%s' "$1" | cut -d. -f2); if [ "$o" -ge 16 ] && [ "$o" -le 31 ] 2>/dev/null; then echo private; else echo public; fi;;
    100.*) o=$(printf '%s' "$1" | cut -d. -f2); if [ "$o" -ge 64 ] && [ "$o" -le 127 ] 2>/dev/null; then echo tailnet; else echo public; fi;;
    fe80:*|FE80:*|fd*:*|FD*:*|fc*:*|FC*:*) echo private;;
    *) echo public;; esac; }
resolve_host(){ # hostname -> first IP (getent/dig/nslookup), empty if none
  r=$(timeout 4 getent hosts "$1" 2>/dev/null | awk '{print $1}' | head -1); [ -n "$r" ] && { echo "$r"; return; }
  if command -v dig >/dev/null; then r=$(timeout 5 dig +short "$1" A 2>/dev/null | grep -E '^[0-9.]+$' | head -1); [ -n "$r" ] && { echo "$r"; return; }
    r=$(timeout 5 dig +short "$1" AAAA 2>/dev/null | grep ':' | head -1); [ -n "$r" ] && { echo "$r"; return; }; fi
  if command -v nslookup >/dev/null; then timeout 5 nslookup "$1" 2>/dev/null | awk '/^Address: /{print $2}' | tail -1; fi; }
reverse_dns(){ # ip -> PTR/hostname or empty
  r=$(timeout 4 getent hosts "$1" 2>/dev/null | awk '{print $2}' | head -1); [ -n "$r" ] && { echo "$r"; return; }
  if command -v dig >/dev/null; then timeout 5 dig +short -x "$1" 2>/dev/null | head -1; return; fi
  if command -v nslookup >/dev/null; then timeout 5 nslookup "$1" 2>/dev/null | sed -n 's/.*name = //p' | head -1; fi; }
dns_records(){ # hostname -> A/AAAA/CNAME/MX lines (info only)
  if command -v dig >/dev/null; then
    for t in A AAAA CNAME MX; do v=$(timeout 5 dig +short "$1" "$t" 2>/dev/null | head -4 | tr '\n' ' ' | sed 's/^ *//;s/ *$//')
      [ -n "$v" ] && say "│  DNS $t: $v"; done
  elif command -v nslookup >/dev/null; then timeout 5 nslookup "$1" 2>/dev/null | grep -E '^(Name|Address|Aliases):' | head -6 | sed 's/^/│  DNS /'
  else warn "no dig/nslookup (pkg install dnsutils) - resolve only"; fi; }
ble_lookup(){ # mac -> 0 + card lines if in last SecMon BLE import
  [ -f "$HOME/.hub-ble.json" ] || return 1
  if command -v python3 >/dev/null; then
    HUB_BLE_MAC="$1" python3 - <<'PYEOF'
import json, os, sys
try: d = json.load(open(os.path.expanduser("~/.hub-ble.json")))
except Exception: sys.exit(1)
mac = os.environ["HUB_BLE_MAC"].lower()
for dev in d.get("devices", []):
    if str(dev.get("address","")).lower() == mac:
        print("│  BLE name=%s kind=%s rssi=%s tx=%s connectable=%s bonded=%s" % (
            dev.get("name","?"), dev.get("kind","?"), dev.get("rssi","?"),
            dev.get("tx","?"), dev.get("connectable","?"), dev.get("bonded","?")))
        print("│  BLE services=%s manufacturer=%s" % (dev.get("services","?"), dev.get("manufacturer","?")))
        sys.exit(0)
sys.exit(1)
PYEOF
  else grep -qi "$1" "$HOME/.hub-ble.json" && say "│  BLE: present in last SecMon import (hub ble for cards)"; fi; }
wayin_public(){ say "│  WAY-IN (public destination, defensive):"
  say "│   - No probing done: public address = DNS/reverse info only."
  say "│   - If this is YOUR service: patch it, strong unique pass/MFA, close unused ports at router/firewall, prefer Tailscale/VPN over WAN exposure, UPnP OFF."
  say "│   - If unknown: do not log in / do not trust links to it; check router clients + hub discover for a local device phoning home."
  say "│   - Verify ownership via DNS/reverse above before sending any credentials/data."; }
wayin_ble(){ say "│  WAY-IN (Bluetooth/BLE, defensive):"
  say "│   - HID/keyboard unknown = !!! CRITICAL !!! pairing-injection risk: never accept pairing prompts you did not start."
  say "│   - Tracker unknown: check belongings/vehicle, use phone tracker alerts, note first-seen (hub ble history)."
  say "│   - Strong connectable unknown (close by): identify owner, Bluetooth OFF when unused, forget stale bonds."
  say "│   - Yours? hub approve <address> to label mine (still shown in discovery/pentest)."; }
hub_info(){ raw=${1:-}
  if [ -z "$raw" ]; then printf 'Address (ip/host/MAC/BLE/url/tailscale): '; { [ -r /dev/tty ] && read -r raw </dev/tty; } 2>/dev/null || read -r raw || raw=""; fi
  [ -n "$raw" ] || { fail "usage hub info <ip|hostname|MAC|BLE|url|tailscale-name>" "examples: hub info 192.168.4.161 | hub info verde | hub info aa:bb:cc:dd:ee:ff | hub info https://example.com"; return 1; }
  form=""; host=""; port=""; scheme=""; path=""
  target=$(printf '%s' "$raw" | tr -d ' \t\r\n')
  case "$(printf '%s' "$target" | tr 'A-Z' 'a-z')" in
    verde) target=$VERDE_LAN; form="alias(verde)";;
    tv|beyondtv5) target=$TV; form="alias(tv)";;
    router|gateway) target=$ROUTER; form="alias(router)";;
    samsung|galaxy) target=$SAMSUNG_LAN; form="alias(samsung)";;
  esac
  case "$target" in
    *://*) form="url"; scheme=$(printf '%s' "$target" | sed 's|://.*||' | tr 'A-Z' 'a-z')
      rest=$(printf '%s' "$target" | sed 's|^[^:]*://||')
      rest=$(printf '%s' "$rest" | sed 's|^[^/@]*@||')   # strip userinfo, never shown/logged
      hostport=$(printf '%s' "$rest" | cut -d/ -f1 | cut -d'?' -f1)
      path=/$(printf '%s' "$rest" | cut -sd/ -f2- | cut -d'?' -f1)
      case "$hostport" in \[*\]:*) host=$(printf '%s' "$hostport" | sed 's/^\[//;s/\]:.*//'); port=$(printf '%s' "$hostport" | sed 's/.*\]://');;
        \[*\]) host=$(printf '%s' "$hostport" | tr -d '[]');;
        *:*) host=$(printf '%s' "$hostport" | cut -d: -f1); port=$(printf '%s' "$hostport" | cut -d: -f2);;
        *) host=$hostport;; esac
      [ -z "$port" ] && case "$scheme" in https) port=443;; http) port=80;; ssh) port=22;; ftp) port=21;; esac
      target=$host;;
  esac
  # host:port / ip:port (not MAC, not bare IPv6)
  if [ -z "$form" ] || [ "$form" = url ]; then :; fi
  if [ "$form" != url ] && ! norm_mac "$target" >/dev/null 2>&1 && ! is_ipv6 "$target"; then
    case "$target" in *:*) h=$(printf '%s' "$target" | cut -d: -f1); p=$(printf '%s' "$target" | cut -d: -f2)
      case "$p" in ''|*[!0-9]*) :;; *) host=$h; port=$p; target=$h; form="host:port";; esac;; esac
  fi
  mac=$(norm_mac "$target" 2>/dev/null || true)
  crit_banner "HUB INFO $target"
  if [ -n "$mac" ]; then
    say "┌─ form=MAC/BLE-address  normalized=$mac  vendor=$(vendor_mac "$mac")"
    say "│  approved/mine: $(grep -qix "$mac" "$APPROVED" 2>/dev/null && echo yes || echo no)"
    ble_found=0; ble_lookup "$mac" && ble_found=1
    [ "$ble_found" = 0 ] && say "│  BLE: not in last SecMon import (run hub ble, then hub info $mac)"
    ip=$(ip neigh 2>/dev/null | grep -i "$mac" | awk '{print $1}' | head -1)
    if [ -n "$ip" ] && is_ipv4 "$ip"; then
      say "│  LAN IP for this MAC: $ip ($(identify "$ip")) - deep intel:"
      HUB_PROBE=deep device_intel "$ip" "$mac" "info-MAC" ""
    else say "│  LAN IP: none in neighbour table (BLE-only, off-LAN, or randomized MAC)"; fi
    wayin_ble
    say "└─ actions: hub ble 15 | hub approve $mac | hub discover"
    log "info MAC $mac ble=$ble_found ip=${ip:-none}"; return 0
  fi
  if is_ipv4 "$target" || is_ipv6 "$target"; then
    ip=$target; [ -z "$form" ] && form=$(is_ipv4 "$ip" && echo IPv4 || echo IPv6)
  else
    case "$target" in *[!A-Za-z0-9._-]*|'') fail "unrecognized address form: $target" "use ip, hostname, MAC/BLE, url, or tailscale name (hub info verde)"; return 1;; esac
    host=$target
    case "$host" in *.ts.net) form=${form:-tailscale-name};; *) form=${form:-hostname};; esac
    say "┌─ form=$form  host=$host${port:+  port=$port}${scheme:+  scheme=$scheme}${path:+  path=$path}"
    dns_records "$host"
    ip=$(resolve_host "$host")
    [ -n "$ip" ] || { fail "cannot resolve $host" "check spelling/DNS/Wi-Fi; Tailscale name needs Tailscale ON; LAN name try hub discover"; return 1; }
    say "│  resolved: $host -> $ip"
  fi
  scope=$(ip_scope "$ip")
  [ "$scope" = tailnet ] && form="$form/tailscale"
  say "┌─ form=$form  address=$ip  scope=$scope  label=$(identify "$ip")"
  rev=$(reverse_dns "$ip"); say "│  reverse DNS: ${rev:-none}"
  [ -n "$port" ] && say "│  specified port $port way-in: $(port_risk "$port")"
  case "$scope" in
    private|tailnet|loopback)
      say "│  own/private/tailnet: deep probing (defensive)"
      if [ -n "$port" ]; then port_open "$ip" "$port" 2 && strong_warn "specified port $port OPEN on $ip - $(port_risk "$port")" || ok "specified port $port closed/filtered on $ip"; fi
      HUB_PROBE=deep device_intel "$ip" "" "info-$form" ""
      ;;
    *) say "│  type/OS/vendor: public destination - not probed (no scan/banner). Use DNS/reverse above + ownership check."
       wayin_public;;
  esac
  say "└─ actions: hub info <any> | hub device $ip | hub approve $ip | hub report"
  log "info $form $ip scope=$scope port=${port:-none}"
}
# v1.6.0 report export (detailed, shareable, no secrets)
hub_report(){ ensure_state; mkdir -p "$DOWNLOADS" "$HOME/.hub-intel" 2>/dev/null
  out=${1:-$DOWNLOADS/hub-report-$(date +%Y%m%d-%H%M%S).txt}
  { echo "HUB REPORT v$VERSION $(date '+%F %T')"; echo "verde=$VERDE_LAN/$VERDE_TS TV=$TV router=$ROUTER subnet=$SUBNET"
    echo; echo "== STATUS =="; status 2>&1 | sed 's/\x1b\[[0-9;]*m//g'
    echo; echo "== SOURCES =="; source_capabilities ${HUB_REPORT_LIGHT:+light} ${HUB_REPORT_LIGHT:-full} 2>&1 | sed 's/\x1b\[[0-9;]*m//g'
    echo; echo "== DEVICE INTEL (cached, auto-sorted by risk in dashboard) =="
    for f in "$HOME"/.hub-intel/*.txt; do [ -f "$f" ] && cat "$f"; done | sed 's/\x1b\[[0-9;]*m//g'
    echo; echo "== BLE IMPORT =="; [ -f "$HOME/.hub-ble.json" ] && cat "$HOME/.hub-ble.json" || echo "(none - run hub ble)"
    echo; echo "== BLE HISTORY (last 30) =="; tail -30 "$HOME/.hub-ble-history" 2>/dev/null || echo "(none)"
    echo; echo "== ALERTS / LOG (last 40) =="; tail -40 "$LOG" 2>/dev/null
    echo; echo "Secrets: none included (tokens never printed)."
  } > "$out" 2>/dev/null || { fail "report write failed $out" "check $DOWNLOADS writable"; return 1; }
  cp -f "$out" "$HOME/.hub-report.txt" 2>/dev/null
  ok "Report exported: $out"; ls -lh "$out" 2>/dev/null; log "report exported $out"
}

# ---- v1.5.0 SecMon BLE scan import (dashboard triggers SecMon via Bridge) ----
secmon_ble_import(){ # [seconds] -> 0 imported+rendered, 1 fallback needed
  secs=${1:-8}; case "$secs" in ''|*[!0-9]*) secs=8;; esac; [ "$secs" -gt 20 ] && secs=20
  [ -f ~/.secmon_token ] || { warn "SecMon BLE: no ~/.secmon_token - pair: SecMon Console [copy token], Termux clipboard one-liner, chmod 600"; return 1; }
  port_open "$BRIDGE_HOST" "$BRIDGE_PORT" 2 || { warn "SecMon BLE: Bridge :$BRIDGE_PORT down - open SecMon, Console Bridge ON, then hub ble"; return 1; }
  say "  SecMon BLE scan ${secs}s via Bridge (token file, never printed)..."
  out=$(
    tok=$(tr -d '\n\r' < ~/.secmon_token)
    { exec 3<>"/dev/tcp/$BRIDGE_HOST/$BRIDGE_PORT"; } 2>/dev/null || exit 1
    printf '%s ble scan %s\n' "$tok" "$secs" >&3
    IFS= read -r -t $((secs+10)) line <&3 || exit 1
    printf '%s' "$line"
  ) || { warn "SecMon BLE: Bridge no reply - SecMon foreground? Bridge ON? then hub ble"; return 1; }
  case "$out" in *secmon-ble*) : ;;
    *DENIED*) warn "SecMon BLE: token denied - re-pair token (SecMon Console copy token -> ~/.secmon_token 600)"; return 1;;
    *UNKNOWN*) warn "SecMon BLE: old SecMon (no ble scan) - ship/install SecMon v1.3.4, then hub ble"; return 1;;
    *) warn "SecMon BLE: unexpected Bridge reply - update SecMon v1.3.4 + Bridge ON"; return 1;; esac
  [ -f "$HOME/.hub-ble.json" ] && cp -f "$HOME/.hub-ble.json" "$HOME/.hub-ble-prev.json" 2>/dev/null
  printf '%s\n' "$out" > "$HOME/.hub-ble.json" 2>/dev/null
  if command -v python3 >/dev/null; then
    HUB_FULL=${HUB_FULL:-0} HUB_BLE_JSON="$out" APPROVED_FILE="$APPROVED" FUSION_FILE="$HOME/.hub-fusion" BLE_PREV_FILE="$HOME/.hub-ble-prev.json" BLE_SEEN_FILE="$HOME/.hub-ble-seen" BLE_HISTORY_FILE="$HOME/.hub-ble-history" HUB_LOG_FILE="$LOG" python3 - <<'PYEOF'
import json, os, time, math, subprocess
from collections import Counter
d = json.loads(os.environ["HUB_BLE_JSON"])
approved = set()
try: approved = {l.strip().lower() for l in open(os.environ["APPROVED_FILE"]) if l.strip()}
except Exception: pass
prev = {}
try:
    pd = json.load(open(os.environ["BLE_PREV_FILE"]))
    prev = {x.get("address",""): x for x in pd.get("devices", [])}
except Exception: pass
seen = {}
try:
    for l in open(os.environ["BLE_SEEN_FILE"]):
        a, first, last, cnt = l.rstrip("\n").split("\t"); seen[a] = [int(first), int(last), int(cnt)]
except Exception: pass
now = int(time.time())
devs = d.get("devices", [])
# auto-sort: critical first (HID/tracker/strong-unknown), then RSSI strongest
def sev(dev):
    addr, name, kind, rssi = dev.get("address",""), dev.get("name",""), dev.get("kind",""), dev.get("rssi") or -999
    mine = addr.lower() in approved or name.lower() in approved or dev.get("bonded")
    if mine: return 3
    if "HID" in kind or "tracker" in kind: return 0
    if dev.get("connectable") and rssi >= -60: return 1
    if addr not in prev and prev: return 2
    return 3
devs.sort(key=lambda x: (sev(x), -(x.get("rssi") or -999)))
kinds = Counter((x.get("kind") or "BLE") for x in devs)
crits = [x for x in devs if sev(x) == 0]
strong_unknown = [x for x in devs if sev(x) == 1]
new_devs = [x for x in devs if prev and x.get("address","") not in prev]
gone = [a for a in prev if a not in {x.get("address","") for x in devs}]
FULL=os.environ.get("HUB_FULL")=="1"
_P=print if FULL else (lambda *a,**k: None)
print(f"  SecMon BLE imported: {d.get('count',0)} devices - {d.get('status','')}")
print(f"  kinds: " + (", ".join(f"{k}={v}" for k,v in kinds.most_common()) or "-") +
      f" | new={len(new_devs)} gone={len(gone)} strong-unknown={len(strong_unknown)} critical={len(crits)}")
if crits:
    print("!!! CRITICAL BLE !!! HID/tracker unknown present - see cards below, reject pairing, check tracker alerts")
if strong_unknown:
    print(f"!! WARNING !! {len(strong_unknown)} strong connectable unknown BLE (>= -60dBm, close by) - identify now")
fusion = []
for dev in devs:
    name, addr, rssi, kind = dev.get("name","?"), dev.get("address","?"), dev.get("rssi"), dev.get("kind","BLE")
    svcs = dev.get("services") or []
    mine = addr.lower() in approved or name.lower() in approved
    s = sev(dev)
    tag = " !!! CRITICAL !!!" if s == 0 else (" !! WARNING !!" if s in (1,2) else "")
    # trend + seen history
    old = prev.get(addr); trend = "new" if (prev and not old) else ""
    if old and rssi is not None and old.get("rssi") is not None:
        delta = rssi - old["rssi"]; trend = f"trend {delta:+d}dB" + (" approaching" if delta >= 8 else (" leaving" if delta <= -8 else " stable"))
    rec = seen.get(addr, [now, now, 0]); rec[1] = now; rec[2] += 1; seen[addr] = rec
    # rough distance from RSSI/tx (honest estimate only)
    dist = "?"
    try:
        tx = dev.get("tx"); tx = int(tx) if tx is not None else -59
        if rssi is not None: dist = f"~{max(0.2, 10 ** ((tx - rssi) / 20.0)):.1f}m est"
    except Exception: pass
    # vendor/type guess from manufacturer/kind/services
    mfr = str(dev.get("manufacturer") or "-")
    vendor = {"76":"Apple","6":"Microsoft","117":"Samsung","224":"Google","89":"Nordic","48":"ST"}.get(mfr.split()[0].strip("[](),"), mfr)
    _P(f"┌─ ● {name}  {addr}  RSSI {rssi if rssi is not None else '?'}dBm  {kind}{'  APPROVED/mine' if mine else ''}{tag}")
    _P(f"│  type={kind} vendor={vendor} dist={dist} {trend} seen x{rec[2]} first={time.strftime('%H:%M', time.localtime(rec[0]))}")
    _P(f"│  services {len(svcs)}: {', '.join(s[4:8] for s in svcs[:10]) or '-'}  mfr {mfr}  tx {dev.get('tx')}  connectable {dev.get('connectable')}  bonded {dev.get('bonded')}")
    if dev.get("bonded") or mine:
        risk = "known/bonded - keep firmware updated, unpair if unused"
    elif "HID" in kind:
        risk = "!!! HID pairing/injection prompt risk - reject unknown pair requests, BT non-discoverable NOW"
    elif "tracker" in kind:
        risk = "!!! tracker-like - if it follows you, check AirTag/Tile alerts, locate + disable unknown tracker"
    elif dev.get("connectable") and (rssi or -999) >= -60:
        risk = "!! STRONG connectable unknown close by - no-auth GATT possible; identify it, hub approve <addr> if yours"
    elif dev.get("connectable") and (rssi or -999) >= -65:
        risk = "strong connectable unknown - no-auth GATT possible; identify it, hub approve <addr> if yours"
    else:
        risk = "unknown BLE - identify; approve if yours, BT non-discoverable, reject unknown pairing"
    _P(f"│  way-in: {risk}")
    _P(f"└─ sensors SECMON-BLE conf {90 if dev.get('bonded') else 70}%")
    fusion.append(f"{addr} SECMON-BLE")
for a in gone: _P(f"  BLE gone since last scan: {a} {prev[a].get('name','?')}")
try:
    with open(os.environ["BLE_SEEN_FILE"], "w") as f:
        for a, r in sorted(seen.items()): f.write(f"{a}\t{r[0]}\t{r[1]}\t{r[2]}\n")
    with open(os.environ["BLE_HISTORY_FILE"], "a") as f:
        f.write(f"{time.strftime('%F %T')} ble count={len(devs)} new={len(new_devs)} gone={len(gone)} crit={len(crits)} strong_unknown={len(strong_unknown)}\n")
    # fusion dedupe
    lines = []
    try: lines = [l.rstrip("\n") for l in open(os.environ["FUSION_FILE"]) if l.strip()]
    except Exception: pass
    for l in fusion:
        if l not in lines: lines.append(l)
    with open(os.environ["FUSION_FILE"], "w") as f: f.write("\n".join(lines) + ("\n" if lines else ""))
    if crits or strong_unknown:
        with open(os.environ["HUB_LOG_FILE"], "a") as f:
            f.write(f"{time.strftime('%F %T')} CRITICAL BLE crit={len(crits)} strong_unknown={len(strong_unknown)}\n")
        subprocess.run(["termux-notification","-t","HUB BLE WARNING","-c",f"crit={len(crits)} strong-unknown={len(strong_unknown)} - run hub ble"],
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=5)
except Exception: pass
PYEOF
  else
    warn "python3 missing for BLE cards (pkg install python) - raw import saved ~/.hub-ble.json"
    printf '%s\n' "$out" | head -c 2000; echo
  fi
  log "secmon ble import ok"
  return 0
}
hub_ble(){ # hub ble [sec] [--full] [--no-assess] [--no-menu]  default: grouped digest, no card dump
  local secs _assess _menu _rc a; secs=8; _assess=1; _menu=1
  for a in "$@"; do case "$a" in --full) HUB_FULL=1;; --no-assess) _assess=0;; --assess) _assess=1;; --no-menu) _menu=0;; [0-9]*) secs=$a;; esac; done
  step 1 2 "SecMon BLE scan + import"
  if secmon_ble_import "$secs"; then
    [ "$_assess" = 1 ] && signal_assess_condensed "" "$_menu"
    return 0
  fi
  step 2 2 "Fallback Bluetooth intel"; bluetooth_intel_fallback; _rc=$?
  [ "$_assess" = 1 ] && ble_assess_enabled && say "  SIGNAL ASSESS skipped: no fresh SecMon BLE data (last data: hub assess --condensed)"
  return $_rc
}
bluetooth_intel_fallback(){
  say "${MINT}Bluetooth signals (BLE + classic, every kind Termux:API exposes)${OFF}"
  found=0
  if command -v termux-bluetooth-scaninfo >/dev/null; then
    out=$(timeout 15 termux-bluetooth-scaninfo 2>/dev/null)
    if [ -n "$out" ]; then found=1; printf '%s\n' "$out" | head -60
      say "  kind guide: BLE=advertising/services, Classic=paired audio/HID/serial; unknown tracker-like = check AirTag/Tile alerts, disable BT pairing discoverable"
    fi
  fi
  if command -v bluetoothctl >/dev/null; then found=1; timeout 10 bluetoothctl devices 2>/dev/null | head -30; timeout 10 bluetoothctl scan on >/dev/null 2>&1 & sleep 5; timeout 5 bluetoothctl devices 2>/dev/null | head -30; fi
  [ "$found" = 0 ] && warn "Bluetooth scan unavailable in Termux:API build - SecMon BLE scan covers BLE; classic paired list: Android Settings > Bluetooth. Fix: pkg install termux-api + Termux:API app, BT+Location ON"
  say "  BT way-in risks: discoverable pairing, old BLE no-auth services, HID injection pairing prompts -> BT non-discoverable, reject unknown pair requests, unpair unused"
}

print_intel_sorted(){ # ips... -> cards sorted risk desc, then ID-conf desc
  for ip in "$@"; do f="$HOME/.hub-intel/$ip.txt"; [ -f "$f" ] || continue
    r=$(sed -n 's/.*risk \([0-9]*\)\/100.*/\1/p' "$f" | head -1); r=${r:-0}
    printf '%03d %s\n' "$r" "$ip"; done | sort -r | while read -r _r ip; do cat "$HOME/.hub-intel/$ip.txt"; done
}
bar(){ n=$(printf '%s' "${1:-0}" | tr -cd '0-9'); n=${n:-0}; [ "$n" -gt 20 ] && n=20; printf '['; i=0; while [ $i -lt $n ]; do printf '█'; i=$((i+1)); done; printf '] %s\n' "$n"; }
# v1.6.0 server/apps capabilities: Termux is limited, fuse verde/SecMon/Guard/TV
source_capabilities(){ # [full] full also tries SecMon wifi/cell bridge commands
  say "  sources: Termux(LAN/nmap) + verde(node/wifi/camera/compute) + SecMon(BLE/wifi/cell) + Guard(power/lock) + TV(vantage)"
  if detect_verde >/dev/null 2>&1; then
    vs=""; [ -n "${NODE_TOKEN:-}" ] && vs=$(http_get "$HOST" /status 8)
    if [ -n "$vs" ]; then ok "verde node $BASE wifi_count=$(jfield "$vs" wifi_count) bssids=$(jfield "$vs" bssids_seen_total) battery=$(jfield "$vs" battery_pct)% motion=$(jfield "$vs" motion_events)"
      say "     verde compute/camera: profile=$(jfield "$vs" profile) fps_cap=$(jfield "$vs" fps_cap) camera=$(jfield "$vs" camera_online) scene=$(jfield "$vs" scene) brightness=$(jfield "$vs" brightness)"
    else warn "verde status needs token - node health only (fallback: LAN/nmap)"; fi
    if [ -n "${NODE_TOKEN:-}" ]; then pw=$(http_get "$HOST" /power/status 6); [ -n "$pw" ] && say "     Guard power: profile=$(jfield "$pw" profile) trend=$(jfield "$pw" trend_pct_hr)%/hr charging=$(jfield "$pw" charging) temp=$(jfield "$pw" temp_c)C"
      cam=$(http_get "$HOST" /camera/health 6); [ -n "$cam" ] && say "     verde camera: $(printf '%s' "$cam" | cut -c1-140)"; fi
  else warn "verde source DOWN - fallback Termux LAN + SecMon sensors + TV vantage"; fi
  if port_open "$BRIDGE_HOST" "$BRIDGE_PORT" 2; then ok "SecMon Bridge source up (BLE import; wifi/cell in SecMon OSINT/Network)"
    if [ "${1:-}" = full ] && [ -f ~/.secmon_token ]; then
      for cmd in "wifi scan" "cell status"; do
        out=$( tok=$(tr -d '\n\r' < ~/.secmon_token); { exec 3<>"/dev/tcp/$BRIDGE_HOST/$BRIDGE_PORT"; } 2>/dev/null || exit 1
               printf '%s %s\n' "$tok" "$cmd" >&3; IFS= read -r -t 6 line <&3 || exit 1; printf '%s' "$line" ) 2>/dev/null
        case "$out" in ""|*UNKNOWN*) say "     SecMon '$cmd': not exposed by Bridge yet - fallback: SecMon app scan + hub hardcore wifi/cell";; *) say "     SecMon $cmd: $(printf '%s' "$out" | cut -c1-220)";; esac
      done
    fi
  else warn "SecMon source down - fallback Termux:API wifi/BLE/cell (hub hardcore), Bridge ON for BLE import"; fi
  if ping -c1 -W2 "$TV" >/dev/null 2>&1; then ok "TV vantage $TV online cast=$(port_open "$TV" 8008 1 && echo open || echo closed) adb=$(port_open "$TV" 5555 1 && echo LISTED-OPEN || echo closed) receiver=:8787"
  else warn "TV vantage offline - fallback verde+SecMon+Termux"; fi
  command -v termux-wifi-scaninfo >/dev/null && ok "Termux wifi scaninfo available" || warn "Termux wifi limited - using SecMon wifi + verde wifi_count fallback"
  command -v termux-telephony-cellinfo >/dev/null && ok "Termux cellinfo available" || warn "Termux cell limited - using SecMon cell fallback"
}
# ---- v2.0.0 live RF pull: SecMon scans BLE/Wi-Fi/cell/NFC, HUB displays stream ----
hub_tags(){ # hub tags: CORE tag sniff + beacon + NFC from last RF/tags export -> fusion
  command -v python3 >/dev/null || { warn "python3 missing (pkg install python)"; return 1; }
  python3 - <<'TAGPY'
import json, os
home=os.path.expanduser("~"); d=None
for p in (home+"/.hub-tags.json",):
    try: d=json.load(open(p)); break
    except Exception: pass
if d is None:
    try:
        lines=[l for l in open(home+"/.hub-rf.jsonl") if l.strip()]
        d=json.loads(lines[-1]) if lines else None
    except Exception: d=None
if not d:
    print("PENDING no CORE sensor data yet - run: hub rf 30 (Bridge ON), then hub tags"); raise SystemExit(2)
tags=d.get("tags") or [b for b in (d.get("ble") or []) if b.get("tag")]
beacon=d.get("beacon") or {}; nfc=d.get("nfc") or {}
print(f"== CORE TAGS {len(tags)} beacon={'ON '+str(beacon.get('label','')) if beacon.get('on') else 'off'} NFC={nfc.get('last_tag') or ('on' if nfc.get('on') else 'off/absent')}")
fusion=[]
for x in sorted(tags, key=lambda z:-(z.get("rssi") or -999)):
    print(f"  TAG {x.get('tag') or x.get('kind')} {x.get('address')} rssi={x.get('rssi')} {x.get('name','')} detected=CORE BLE advert way-in=identify/approve if yours, reject pairing")
    fusion.append(f"CORE-TAG {x.get('tag') or x.get('kind')} {x.get('address')} rssi={x.get('rssi')} {x.get('name','')}")
fusion.append(f"CORE-BEACON {'on' if beacon.get('on') else 'off'} {beacon.get('label','CORE-SAMSUNG')}")
if nfc.get("last_tag"): fusion.append("CORE-NFC "+str(nfc["last_tag"]))
try:
    old=open(home+"/.hub-fusion").read().splitlines()
except Exception: old=[]
keep=[l for l in old if not l.startswith(("CORE-TAG","CORE-BEACON","CORE-NFC"))]
open(home+"/.hub-fusion","w").write("\n".join(keep+fusion)+"\n")
print(f"  fusion: {len(fusion)} CORE sensor lines -> ~/.hub-fusion (hub digest reads them)")
TAGPY
}
hub_rf(){ # hub rf [seconds] [interval] [--full] [--no-assess] [--no-menu] default compact + digest
  local secs intv _assess _menu _n a rc; secs=30; intv=2; _assess=1; _menu=1; _n=0
  for a in "$@"; do case "$a" in --full) HUB_FULL=1;; --no-assess) _assess=0;; --assess) _assess=1;; --no-menu) _menu=0;;
    [0-9]*) _n=$((_n+1)); [ "$_n" = 1 ] && secs=$a; [ "$_n" = 2 ] && intv=$a;; esac; done
  case "$secs" in ''|*[!0-9]*) secs=30;; esac; [ "$secs" -gt 300 ] && secs=300; [ "$secs" -lt 1 ] && secs=1
  case "$intv" in ''|*[!0-9]*) intv=2;; esac; [ "$intv" -gt 10 ] && intv=10; [ "$intv" -lt 1 ] && intv=1
  step 1 2 "SecMon RF live pull ${secs}s every ${intv}s (BLE/Wi-Fi/cell/NFC)"
  [ -f ~/.secmon_token ] || { fail "no ~/.secmon_token" "SecMon Console [copy token], then: termux-clipboard-get | tr -d '\n' > ~/.secmon_token && chmod 600 ~/.secmon_token, then hub rf"; return 1; }
  port_open "$BRIDGE_HOST" "$BRIDGE_PORT" 2 || { fail "SecMon Bridge :$BRIDGE_PORT down - no RF data" "open SecMon > Console > Bridge ON (keep SecMon foreground), then hub rf"; return 1; }
  command -v python3 >/dev/null || { fail "python3 missing" "pkg install python"; return 1; }
  step 2 2 "Live stream (Ctrl+C stops; auto-sorted, warnings, trend)"
  HUB_FULL=${HUB_FULL:-0} RF_SECS=$secs RF_INTV=$intv BRIDGE_HOST=$BRIDGE_HOST BRIDGE_PORT=$BRIDGE_PORT APPROVED_FILE=$APPROVED \
  RF_LOG=$HOME/.hub-rf.jsonl BLE_OUT=$HOME/.hub-ble.json HUB_LOG_FILE=$LOG python3 - <<'RFPY'
import json, os, socket, sys, time
secs, intv = int(os.environ["RF_SECS"]), int(os.environ["RF_INTV"])
tok = open(os.path.expanduser("~/.secmon_token")).read().strip()
approved = set()
try: approved = {l.strip().lower() for l in open(os.environ["APPROVED_FILE"]) if l.strip()}
except Exception: pass
def sev(d):
    kind, rssi = d.get("kind",""), d.get("rssi") or -999
    if d.get("address","").lower() in approved or d.get("name","").lower() in approved or d.get("bonded"): return 3
    if "HID" in kind or "tracker" in kind: return 0
    if d.get("connectable") and rssi >= -60: return 1
    return 2
prev, snaps, crit_total = {}, 0, 0
FULL=os.environ.get("HUB_FULL")=="1"
try:
    s = socket.create_connection((os.environ["BRIDGE_HOST"], int(os.environ["BRIDGE_PORT"])), timeout=10)
except Exception as e:
    print(f"FAIL: Bridge connect {e} - Fix: SecMon foreground, Console Bridge ON, then hub rf"); sys.exit(1)
s.sendall(f"{tok} rf live {secs} {intv}\n".encode()); s.settimeout(secs + 15)
buf = b""
try:
    while True:
        chunk = s.recv(65536)
        if not chunk: break
        buf += chunk
        while b"\n" in buf:
            line, buf = buf.split(b"\n", 1)
            line = line.decode(errors="replace").strip()
            if not line: continue
            if line.startswith("DENIED"):
                print("FAIL: token denied - Fix: SecMon Console [copy token] -> ~/.secmon_token (600), then hub rf"); sys.exit(1)
            if line == "UNKNOWN":
                print("FAIL: old SecMon (no rf live) - Fix: ship/install SecMon v1.3.4, Bridge ON, then hub rf"); sys.exit(2)
            try: d = json.loads(line)
            except Exception:
                print(f"WARN unexpected Bridge line: {line[:160]}"); continue
            snaps += 1
            with open(os.environ["RF_LOG"], "a") as f: f.write(line + "\n")
            ble = sorted(d.get("ble") or [], key=lambda x: (sev(x), -(x.get("rssi") or -999)))
            wifi = sorted(d.get("wifi") or [], key=lambda x: -(x.get("rssi") or -999))
            cell, nfc, diag = d.get("cell") or [], d.get("nfc") or {}, d.get("diagnostics") or {}
            crits = [x for x in ble if sev(x) == 0]; strong = [x for x in ble if sev(x) == 1]
            crit_total += len(crits)
            print(f"== RF #{d.get('seq')} {time.strftime('%H:%M:%S')} BLE={len(ble)} WiFi={len(wifi)} cell={len(cell)} NFC={'on' if nfc.get('on') else ('present-off' if nfc.get('present') else 'absent')} crit={len(crits)} strong-unknown={len(strong)}")
            if crits: print("!!! CRITICAL RF !!! HID/tracker unknown BLE - reject pairing, check tracker alerts")
            if strong: print(f"!! WARNING !! {len(strong)} strong connectable unknown BLE (>= -60dBm close by) - identify: hub approve <addr> if yours")
            for x in (ble[:20] if FULL else [y for y in ble if sev(y)<2][:5]):
                addr, rssi = x.get("address","?"), x.get("rssi")
                old = prev.get(addr); trend = ""
                if old is not None and rssi is not None:
                    dl = rssi - old; trend = f" trend {dl:+d}dB" + (" approaching" if dl >= 8 else (" leaving" if dl <= -8 else ""))
                tag = " !!! CRITICAL !!!" if sev(x) == 0 else (" !! WARNING !!" if sev(x) == 1 else "")
                mine = " APPROVED/mine" if addr.lower() in approved or x.get("bonded") else ""
                print(f"  BLE {x.get('name','?')} {addr} {rssi}dBm {x.get('kind','BLE')} conn={x.get('connectable')} bonded={x.get('bonded')}{mine}{trend}{tag}")
                if rssi is not None: prev[addr] = rssi
            for w in wifi[:10 if FULL else 0]:
                print(f"  WiFi {w.get('ssid','?')} {w.get('bssid','?')} {w.get('rssi')}dBm ch{w.get('channel')} {w.get('freq')}MHz {str(w.get('caps',''))[:40]}")
            for c in cell[:6 if FULL else 0]:
                print(f"  Cell {'serving' if c.get('registered') else 'neighbour'} {c.get('dbm')}dBm {str(c.get('identity',''))[:90]}")
            if not ble and not wifi:
                print("  NO BLE/Wi-Fi DATA this snapshot - diagnostics fixes:")
                for fx in diag.get("fixes") or ["SecMon foreground? Bluetooth+Location+Wi-Fi ON? Bridge ON? then hub rf"]:
                    print(f"   Fix: {fx}")
            elif diag.get("fixes"):
                for fx in diag["fixes"][:4]: print(f"   Fix: {fx}")
            try:
                with open(os.environ["BLE_OUT"], "w") as f:
                    json.dump({"ok": True, "source": "secmon-ble", "status": d.get("ble_status","rf live"),
                               "count": len(ble), "devices": ble}, f)
            except Exception: pass
            sys.stdout.flush()
except KeyboardInterrupt:
    print("\nRF live stopped by user")
except socket.timeout:
    print("FAIL: RF stream timed out - Fix: SecMon foreground + Bridge ON, then hub rf"); sys.exit(1)
print(f"RF LIVE DONE snapshots={snaps} critical-hits={crit_total} log=~/.hub-rf.jsonl")
sys.exit(0 if snaps else 1)
RFPY
  rc=$?
  if [ $rc -eq 2 ]; then warn "Falling back to one-shot BLE import"
    if [ "$_assess" = 1 ] && [ "$_menu" = 1 ]; then hub_ble 8; elif [ "$_assess" = 1 ]; then hub_ble 8 --no-menu; else hub_ble 8 --no-assess; fi
    return $?; fi
  [ $rc -ne 0 ] && log "rf live failed rc=$rc"
  [ $rc -eq 0 ] && [ "$_assess" = 1 ] && signal_assess_condensed "" "$_menu"
  return $rc
}

# ---- v2.2.0 signal charts + summary + assess (BLE OS/manufacturer inference) ----
hub_signal_engine(){ # chart|assess [--compact|--brief]
  command -v python3 >/dev/null || { fail "python3 missing" "pkg install python"; return 1; }
  ensure_state
  HUB_MODE=${1:-chart} HUB_OPT=${2:-} HUB_SECTION=${HUB_SECTION:-} HUB_DEVICE=${HUB_DEVICE:-} APPROVED_FILE=$APPROVED SEEN_FILE=$SEEN HUB_LOG_FILE=$LOG python3 -u /dev/fd/3 3<<'SIGPY'
import json, os, re, sys, time
from collections import Counter
HOME=os.path.expanduser('~'); mode=os.environ.get('HUB_MODE','chart'); opt=os.environ.get('HUB_OPT','')
def load_json(path):
    try: return json.load(open(path))
    except Exception: return None
def rf_snaps():
    out=[]
    try:
        for l in open(HOME+'/.hub-rf.jsonl'):
            try:
                d=json.loads(l)
                if isinstance(d,dict) and ('ble' in d or 'wifi' in d): out.append(d)
            except Exception: pass
    except Exception: pass
    return out[-50:]
snaps=rf_snaps(); latest=snaps[-1] if snaps else {}; prev=snaps[-2] if len(snaps)>1 else {}
ble=latest.get('ble') or []
def _age(path):
    try: return max(0,int(time.time()-os.path.getmtime(path)))
    except Exception: return None
rf_age=_age(HOME+'/.hub-rf.jsonl') if snaps else None
ble_src='rf-live' if ble else 'none'; ble_age=rf_age if ble else None
if not ble:
    d=load_json(HOME+'/.hub-ble.json') or {}; ble=d.get('devices') or []
    if ble: ble_src='ble-import'; ble_age=_age(HOME+'/.hub-ble.json')
    pd=load_json(HOME+'/.hub-ble-prev.json') or {}
    if pd.get('devices') and not prev: prev={'ble':pd['devices']}
wifi=latest.get('wifi') or []; cell=latest.get('cell') or []; nfc=latest.get('nfc') or {}
approved=set()
try: approved={l.strip().lower() for l in open(os.environ['APPROVED_FILE']) if l.strip()}
except Exception: pass
def lines(path):
    try: return [l.strip() for l in open(path) if l.strip()]
    except Exception: return []
seen=lines(os.environ['SEEN_FILE']); log=lines(os.environ['HUB_LOG_FILE'])
alerts=[l for l in log if 'NEW-DEVICE' in l or 'FAIL' in l or 'CRITICAL' in l]
# LAN intel cards
intel=[]
try:
    for fn in sorted(os.listdir(HOME+'/.hub-intel')):
        if not fn.endswith('.txt'): continue
        txt=open(HOME+'/.hub-intel/'+fn,errors='ignore').read()
        risk=re.search(r'risk\s+(\d+)/100',txt); conf=re.search(r'(?:ID-conf|confidence|conf)[ =]*(\d+)%',txt)
        typ=re.search(r'type=([^\s]+)',txt)
        intel.append({'ip':fn[:-4],'risk':int(risk.group(1)) if risk else 0,
                      'conf':int(conf.group(1)) if conf else 0,'type':typ.group(1) if typ else 'device'})
except Exception: pass
intel.sort(key=lambda x:(-x['risk'],-x['conf']))
COMPANY={76:('Apple','iOS/macOS'),6:('Microsoft','Windows'),117:('Samsung','Android/Tizen'),224:('Google','Android/ChromeOS'),
89:('Nordic','embedded RTOS'),48:('STMicro','embedded RTOS'),301:('Sony','Android/embedded'),135:('Bose','embedded'),
87:('Garmin','embedded'),241:('Fitbit','embedded'),255:('Tile','tracker/embedded'),76:('Apple','iOS/macOS'),
194:('Amazon','FireOS/embedded'),145:('LG','webOS/Android'),208:('Roku','Roku OS'),205:('Sonos','embedded Linux')}
SVC={'180d':'heart-rate','1812':'HID keyboard/mouse','180f':'battery','180a':'device-info','1816':'cycling','1814':'running',
'fe2c':'Google Fast Pair','fd6f':'Apple exposure','fef3':'Google','fe9f':'Google','181a':'environment','1826':'fitness'}
def infer(d):
    name=str(d.get('name') or '?'); low=name.lower(); kind=str(d.get('kind') or 'BLE')
    mfr=str(d.get('manufacturer') or ''); nums=[int(x) for x in re.findall(r'-?\d+',mfr)]
    vendor='unknown'; os_guess='unknown/embedded'; conf=25; ev=[]
    if nums:
        cid=nums[0] & 0xffff
        if cid in COMPANY: vendor,os_guess=COMPANY[cid]; conf+=40; ev.append(f'mfr {cid}={vendor}')
        else: ev.append(f'mfr id {cid}')
    svcs=[str(s).lower() for s in (d.get('services') or [])]
    svc_names=[]
    for s in svcs:
        key=s[4:8] if len(s)>=8 else s
        if key in SVC: svc_names.append(SVC[key])
    if svc_names: conf+=12; ev.append('svc '+','.join(sorted(set(svc_names))))
    pats=[(r'iphone|ipad|airpods|apple watch|macbook|imac','Apple','iOS/macOS'),(r'galaxy|samsung','Samsung','Android/Tizen'),
          (r'pixel|nest|chromecast|google','Google','Android/ChromeOS'),(r'roku','Roku','Roku OS'),
          (r'surface|windows|xbox','Microsoft','Windows'),(r'fire tv|echo|alexa|amazon','Amazon','FireOS/embedded'),
          (r'bravia|sony|wh-|wf-','Sony','Android/embedded'),(r'lg |webos','LG','webOS/Android'),
          (r'fitbit|garmin|tile|airtag|tracker','tracker/wearable','embedded RTOS'),
          (r'keyboard|mouse|hid','HID peripheral','embedded HID'),(r'tv|soundbar|speaker','TV/audio','embedded Linux')]
    for pat,v,o in pats:
        if re.search(pat,low): vendor=v if vendor=='unknown' else vendor; os_guess=o; conf+=25; ev.append('name match'); break
    if 'HID' in kind: os_guess='embedded HID'; conf+=10; ev.append('kind HID')
    if 'tracker' in kind: os_guess='tracker/embedded'; conf+=10; ev.append('kind tracker')
    if d.get('bonded'): conf+=8; ev.append('bonded')
    return vendor,os_guess,min(conf,92),svc_names,ev
def sev(d):
    if str(d.get('address','')).lower() in approved or str(d.get('name','')).lower() in approved or d.get('bonded'): return 3
    kind=str(d.get('kind') or ''); rssi=d.get('rssi') or -999
    if 'HID' in kind or 'tracker' in kind: return 0
    if d.get('connectable') and rssi>=-60: return 1
    return 2
ble_sorted=sorted(ble,key=lambda x:(sev(x),-(x.get('rssi') or -999)))
wifi_sorted=sorted(wifi,key=lambda x:-(x.get('rssi') or -999))
cell_sorted=sorted(cell,key=lambda x:-(x.get('dbm') or -999))
crit=[d for d in ble if sev(d)==0]; strong=[d for d in ble if sev(d)==1]
prev_ble={d.get('address'):d for d in (prev.get('ble') or [])}
cur_addrs={d.get('address') for d in ble}
new=[d for d in ble if prev_ble and d.get('address') not in prev_ble]
gone=[a for a in prev_ble if a not in cur_addrs]
approaching=[]
for d in ble:
    o=prev_ble.get(d.get('address'))
    if o and d.get('rssi') is not None and o.get('rssi') is not None and d['rssi']-o['rssi']>=8:
        approaching.append((d,d['rssi']-o['rssi']))
def bar(val,lo,hi,width=18):
    if val is None: return '['+'░'*width+'] ?'
    frac=max(0,min(1,(val-lo)/(hi-lo))) if hi>lo else 0; n=int(round(frac*width))
    return '['+'█'*n+'░'*(width-n)+f'] {val}'
def count_bar(label,n,total):
    width=18; frac=(n/total) if total else 0; k=int(round(frac*width))
    print(f"  {label:<22} {'█'*k}{'░'*(width-k)} {n}")
def spark(vals):
    if not vals: return '-'
    blocks='▁▂▃▄▅▆▇█'; lo,hi=min(vals),max(vals)
    if hi==lo: return blocks[3]*len(vals)
    return ''.join(blocks[min(7,int((v-lo)/(hi-lo)*7.999))] for v in vals)
# history snapshot (throttled: append if >60s or counts changed)
hist_path=HOME+'/.hub-chart-history.tsv'; hist=[]
try:
    for l in open(hist_path):
        p=l.rstrip('\n').split('\t')
        if len(p)>=6: hist.append([int(float(x)) for x in p[:6]])
except Exception: pass
now=int(time.time()); row=[now,len(ble),len(wifi),len(cell),len(intel),len(crit)+len(strong)]
if not hist or now-hist[-1][0]>=60 or hist[-1][1:]!=row[1:]:
    hist.append(row)
    try:
        with open(hist_path,'a') as f: f.write('\t'.join(map(str,row))+'\n')
    except Exception: pass
hist=hist[-24:]
verdict='OK'; reasons=[]
if crit: verdict='CRITICAL'; reasons.append(f'{len(crit)} HID/tracker unknown BLE')
elif strong or any(x['risk']>=70 for x in intel): verdict='WARNING'; reasons.append(f'{len(strong)} strong unknown BLE, {sum(1 for x in intel if x["risk"]>=70)} LAN risk>=70')
elif not ble and not wifi: verdict='WARNING'; reasons.append('no BLE/Wi-Fi data - run hub rf 30, check SecMon Bridge/permissions')
else: reasons.append('no critical/strong unknown signals')

# ---- v2.3.0 condensed all-signal assess + expand section/device ----
def _age_s(a):
    if a is None: return 'no-data'
    return f'{a}s' if a<120 else f'{a//60}m'
def wifi_security(caps):
    c=str(caps or '').upper()
    if 'WPA3' in c or 'SAE' in c: return 'WPA3'
    if 'WPA2' in c: return 'WPA2'
    if 'WPA' in c: return 'WPA'
    if 'WEP' in c: return 'WEP'
    if c: return 'open?'
    return 'unknown'
def _mine_ble(d):
    return str(d.get('address','')).lower() in approved or str(d.get('name','')).lower() in approved or bool(d.get('bonded'))
serving=[c for c in cell if c.get('registered')]
open_wifi=[w for w in wifi if wifi_security(w.get('caps')) in ('open?','WEP')]
lan_high=[x for x in intel if x['risk']>=70]; lan_warn=[x for x in intel if 40<=x['risk']<70]
def ble_verdict():
    if crit: return 'CRITICAL'
    if strong or new or approaching: return 'WARNING'
    if not ble: return 'WARNING'
    return 'OK'
def wifi_verdict():
    if any(wifi_security(w.get('caps'))=='WEP' for w in wifi): return 'CRITICAL'
    if open_wifi or not wifi: return 'WARNING'
    return 'OK'
def cell_verdict():
    if not serving: return 'WARNING'
    return 'OK' if (serving[0].get('dbm') or -999)>=-110 else 'WARNING'
def lan_verdict():
    if lan_high: return 'CRITICAL'
    if lan_warn or not intel: return 'WARNING'
    return 'OK'
def nfc_verdict():
    return 'OK' if nfc.get('on') else ('INFO' if nfc.get('present') else 'INFO')
def overall_verdict():
    vs=[ble_verdict(),wifi_verdict(),cell_verdict(),lan_verdict()]
    if 'CRITICAL' in vs: return 'CRITICAL'
    if 'WARNING' in vs: return 'WARNING'
    return 'OK'
def print_condensed():
    print(f"== SIGNAL ASSESS (condensed) {overall_verdict()} | BLE data={ble_src} age={_age_s(ble_age)} RF age={_age_s(rf_age)} | expand: hub assess expand")
    top=ble_sorted[0] if ble_sorted else None
    top_s=''
    if top:
        v,o,c,sv,ev=infer(top); top_s=f" top={top.get('name','?')} {top.get('address','?')} {top.get('rssi')}dBm {top.get('kind','BLE')} {v}/{o} conf {c}%"
    nxt='reject pairing/check tracker, identify crit' if crit else ('identify/approve strong unknown' if strong else ('identify new BLE' if new else ('hub rf 30 (Bridge/BT/Location ON)' if not ble else 'none - approve known: hub approve <addr>')))
    print(f"  BLE {ble_verdict()} total={len(ble)} crit={len(crit)} strong={len(strong)} new={len(new)} gone={len(gone)} approaching={len(approaching)} approved/bonded={sum(1 for d in ble if _mine_ble(d))} unknown={sum(1 for d in ble if not _mine_ble(d))} |{top_s} | next: {nxt}")
    kinds=Counter(str(d.get('kind') or 'BLE') for d in ble)
    vos=Counter(f"{infer(d)[0]}/{infer(d)[1]}" for d in ble)
    print('    BLE kinds: '+(', '.join(f'{k}={v}' for k,v in kinds.most_common(5)) or '-')+' | vendor/OS: '+(', '.join(f'{k}={v}' for k,v in vos.most_common(4)) or '-'))
    wtop=wifi_sorted[0] if wifi_sorted else None
    print(f"  WiFi {wifi_verdict()} total={len(wifi)} open/WEP={len(open_wifi)}"+(f" strongest={wtop.get('ssid','?')} {wtop.get('bssid','?')} {wtop.get('rssi')}dBm ch{wtop.get('channel')} {wifi_security(wtop.get('caps'))}" if wtop else ' none')+f" | next: {'secure open/WEP AP, WPA3/WPA2' if open_wifi else ('hub rf 30 / hub hardcore' if not wifi else 'none')}")
    ctop=serving[0] if serving else (cell_sorted[0] if cell_sorted else None)
    print(f"  Cell {cell_verdict()} serving={len(serving)} neighbours={len(cell)-len(serving)}"+(f" best={ctop.get('dbm')}dBm {str(ctop.get('identity',''))[:70]}" if ctop else ' none')+f" | next: {'hub rf 30 (cell perm?)' if not serving else 'none'}")
    ltop=intel[0] if intel else None
    print(f"  LAN {lan_verdict()} intel={len(intel)} risk>=70={len(lan_high)} risk40-69={len(lan_warn)} seen={len(seen)} approved={len(approved)} alerts={len(alerts)}"+(f" top={ltop['ip']} risk {ltop['risk']}/100 conf {ltop['conf']}% {ltop['type']}" if ltop else '')+f" | next: {'hub info '+ltop['ip']+' fix way-ins' if lan_high and ltop else ('hub dashboard deep probe' if not intel else 'none')}")
    print(f"  NFC {nfc_verdict()} present={bool(nfc.get('present'))} on={bool(nfc.get('on'))} | next: {'tap tag with SecMon foreground to read' if nfc.get('on') else ('Settings > Connected devices > NFC ON if wanted' if nfc.get('present') else 'none - no NFC hardware reported')}")
    risks=[]
    for d in ble_sorted[:3]:
        if sev(d)<3:
            v,o,c,sv,ev=infer(d); risks.append(f"BLE {d.get('name','?')} {d.get('address','?')} {d.get('rssi')}dBm {v}/{o}")
    for x in intel[:2]:
        if x['risk']>=40: risks.append(f"LAN {x['ip']} risk {x['risk']}/100 {x['type']}")
    print('  top risks: '+(' ; '.join(risks) if risks else 'none'))
def ble_detail(d):
    v,o,c,sv,ev=infer(d); addr=d.get('address','?')
    old=prev_ble.get(addr); trend='new since prev' if (prev_ble and not old) else 'no prev baseline'
    if old and d.get('rssi') is not None and old.get('rssi') is not None:
        dl=d['rssi']-old['rssi']; trend=f"{dl:+d}dB "+('approaching' if dl>=8 else ('leaving' if dl<=-8 else 'stable'))
    seen_rec=''
    try:
        for l in open(HOME+'/.hub-ble-seen'):
            q=l.rstrip('\n').split('\t')
            if len(q)>=4 and q[0]==addr: seen_rec=f" seen x{q[3]} first={time.strftime('%F %T',time.localtime(int(q[1])))} last={time.strftime('%H:%M:%S',time.localtime(int(q[2])))}"
    except Exception: pass
    dist='?'
    try:
        tx=int(d.get('tx')) if d.get('tx') is not None else -59
        if d.get('rssi') is not None: dist=f"~{max(0.2,10**((tx-d['rssi'])/20.0)):.1f}m est"
    except Exception: pass
    tag=' !!! CRITICAL !!!' if sev(d)==0 else (' !! WARNING !!' if sev(d)==1 else '')
    print(f"== BLE DEVICE {d.get('name','?')} {addr}{tag}")
    print(f"  RSSI {d.get('rssi')}dBm dist={dist} trend={trend}{seen_rec}")
    print(f"  kind={d.get('kind','BLE')} vendor={v} OS={o} conf {c}% evidence={'; '.join(ev) or 'weak'}")
    print(f"  services={','.join(sv) or '-'} raw={','.join(str(s) for s in (d.get('services') or [])) or '-'}")
    print(f"  manufacturer={d.get('manufacturer')} tx={d.get('tx')} connectable={d.get('connectable')} bonded={d.get('bonded')} approved/mine={_mine_ble(d)}")
    if _mine_ble(d): fix='known/bonded - firmware updated, unpair if unused'
    elif sev(d)==0: fix='reject unknown pairing, BT non-discoverable, check tracker alerts, locate/disable unknown tracker/HID'
    elif sev(d)==1: fix='strong connectable unknown close by - identify now, no-auth GATT possible, hub approve '+str(addr)+' only if yours'
    else: fix='identify; hub approve '+str(addr)+' if yours, reject unknown pairing'
    print(f"  way-in/fix: {fix}")
def wifi_detail(w):
    sec=wifi_security(w.get('caps'))
    print(f"== WiFi AP {w.get('ssid','?')} {w.get('bssid','?')}")
    print(f"  RSSI {w.get('rssi')}dBm channel={w.get('channel')} freq={w.get('freq')}MHz width={w.get('width')} security={sec}")
    print(f"  caps={w.get('caps')}")
    print('  way-in/fix: '+('OPEN/WEP - do not join unknown, secure own AP WPA3/WPA2, WPS PIN OFF' if sec in ('open?','WEP') else 'known security; approve own AP/extenders, watch evil-twin same SSID new BSSID'))
def cell_detail(c):
    dbm=c.get('dbm') or -999
    cls='strong' if dbm>=-85 else ('usable' if dbm>=-100 else ('weak' if dbm>=-110 else 'very weak'))
    print(f"== Cell {'serving' if c.get('registered') else 'neighbour'} {c.get('dbm')}dBm ({cls})")
    print(f"  identity={c.get('identity')}")
    print('  note: passive radio readout only; no IMSI/SS7/carrier-core access. Fix weak: move/reposition, check carrier coverage.')
def lan_detail(x):
    print(f"== LAN DEVICE {x['ip']} risk {x['risk']}/100 conf {x['conf']}% type={x['type']}")
    try:
        txt=open(HOME+'/.hub-intel/'+x['ip']+'.txt',errors='ignore').read().strip()
        print(txt if txt else '  (intel cache empty)')
    except Exception:
        print('  no cached intel - Fix: hub dashboard (deep probe) or hub info '+x['ip'])
    print(f"  expand/fix: hub info {x['ip']} | hub device {x['ip']} | hub approve {x['ip']} if yours")
def nfc_detail():
    print(f"== NFC via SecMon NFC status present={bool(nfc.get('present'))} on={bool(nfc.get('on'))} raw={nfc}")
    print('  limit: tag reads need tag tap with SecMon foreground (Android NFC dispatch); no background sniffing.')
    print('  fix: Settings > Connected devices > NFC ON if wanted; keep NFC off if unused.')
def print_section(name):
    name=name.lower()
    if name=='ble':
        print(f"== BLE SECTION {ble_verdict()} total={len(ble)} crit={len(crit)} strong={len(strong)} new={len(new)} gone={len(gone)} approaching={len(approaching)} data={ble_src} age={_age_s(ble_age)}")
        for d in ble_sorted: ble_detail(d); print('  --')
        if not ble: print('  BLE none - Fix: hub rf 30 (SecMon Bridge ON, Bluetooth+Location ON), screenshot Fix lines if zero')
        if gone: print('  gone: '+', '.join(str(a) for a in gone))
    elif name in ('wifi','wi-fi'):
        print(f"== WiFi SECTION {wifi_verdict()} total={len(wifi)} open/WEP={len(open_wifi)} RF age={_age_s(rf_age)}")
        for w in wifi_sorted: wifi_detail(w); print('  --')
        if not wifi: print('  WiFi none - Fix: hub rf 30 / hub hardcore (Wi-Fi+Location ON)')
    elif name=='cell':
        print(f"== Cell SECTION {cell_verdict()} serving={len(serving)} neighbours={len(cell)-len(serving)} RF age={_age_s(rf_age)}")
        for c in cell_sorted: cell_detail(c); print('  --')
        if not cell: print('  Cell none - Fix: hub rf 30 (phone-state permission), SecMon Cell')
    elif name=='lan':
        print(f"== LAN SECTION {lan_verdict()} intel={len(intel)} seen={len(seen)} approved={len(approved)} alerts={len(alerts)}")
        for x in intel: lan_detail(x); print('  --')
        if not intel: print('  LAN intel none - Fix: hub dashboard (deep probe) / hub hardcore / hub shape')
    elif name=='nfc':
        nfc_detail()
    else:
        print('FAIL: section must be ble|wifi|cell|lan|nfc')
def _items():
    items=[]
    for d in ble_sorted[:20]: items.append(('ble',d,f"BLE {d.get('name','?')} {d.get('address','?')} {d.get('rssi')}dBm {d.get('kind','BLE')}"))
    for w in wifi_sorted[:10]: items.append(('wifi',w,f"WiFi {w.get('ssid','?')} {w.get('bssid','?')} {w.get('rssi')}dBm ch{w.get('channel')} {wifi_security(w.get('caps'))}"))
    for c in cell_sorted[:6]: items.append(('cell',c,f"Cell {'serving' if c.get('registered') else 'neighbour'} {c.get('dbm')}dBm"))
    for x in intel[:12]: items.append(('lan',x,f"LAN {x['ip']} risk {x['risk']}/100 {x['type']}"))
    return items
def print_device(query):
    q=str(query or '').strip(); items=_items()
    if q.isdigit() and 6<=int(q)<=5+len(items):
        kind,obj,label=items[int(q)-6]
    else:
        ql=q.lower(); found=None
        for kind,obj,label in items:
            hay=label.lower()+' '+str(obj).lower()
            if ql and ql in hay: found=(kind,obj,label); break
        if not found:
            print(f"FAIL: no signal device matches '{q}' - run hub assess expand to list, or hub info {q}")
            return
        kind,obj,label=found
    {'ble':ble_detail,'wifi':wifi_detail,'cell':cell_detail,'lan':lan_detail}[kind](obj)
def expand_loop():
    print_condensed()
    items=_items()
    print('== EXPAND MENU sections: 1 BLE  2 WiFi  3 Cell  4 LAN  5 NFC  0 done')
    for i,(kind,obj,label) in enumerate(items,6):
        print(f"  {i} {label}")
    if not items: print('  (no individual signals yet - hub rf 30 first)')
    tty=None
    try: tty=open('/dev/tty','r+')
    except Exception:
        if os.environ.get('HUB_ASSESS_INTERACTIVE')=='1': tty=sys.stdin
        else:
            print('  non-interactive: hub assess ble|wifi|cell|lan|nfc ; hub assess device <addr/ip/ssid>')
            return
    while True:
        try:
            if tty is sys.stdin:
                sys.stdout.write('Expand [0 done, 1-5 section, 6+ device]: '); sys.stdout.flush(); line=tty.readline()
            else:
                tty.write('Expand [0 done, 1-5 section, 6+ device]: '); tty.flush(); line=tty.readline()
        except Exception: break
        if not line: break
        pick=line.strip().lower()
        if pick in ('','0','q','quit','done'): print('Expand done.'); break
        secs={'1':'ble','2':'wifi','3':'cell','4':'lan','5':'nfc','ble':'ble','wifi':'wifi','wi-fi':'wifi','cell':'cell','lan':'lan','nfc':'nfc'}
        if pick in secs: print_section(secs[pick])
        elif pick.isdigit() and 6<=int(pick)<=5+len(items): print_device(pick)
        else: print_device(pick)
        sys.stdout.flush()
if opt=='--condensed':
    print_condensed(); sys.exit(0)
if opt=='--expand':
    expand_loop(); sys.exit(0)
if opt=='--section':
    print_section(os.environ.get('HUB_SECTION','')); sys.exit(0)
if opt=='--device':
    print_device(os.environ.get('HUB_DEVICE','')); sys.exit(0)
if opt=='--brief':
    print(f"  ASSESS {verdict}: {'; '.join(reasons)} | BLE={len(ble)} WiFi={len(wifi)} cell={len(cell)} LAN={len(intel)} crit={len(crit)} strong={len(strong)}")
    sys.exit(0)
if mode=='chart':
    print(f"== SIGNAL CHARTS {time.strftime('%F %T')} BLE={len(ble)} WiFi={len(wifi)} cell={len(cell)} LAN={len(intel)} NFC={'on' if nfc.get('on') else ('present-off' if nfc.get('present') else 'absent')}")
    total=max(1,len(ble)+len(wifi)+len(cell)+len(intel))
    print('-- counts'); count_bar('BLE',len(ble),total); count_bar('Wi-Fi',len(wifi),total)
    count_bar('Cell',len(cell),total); count_bar('LAN intel',len(intel),total)
    count_bar('seen devices',len(seen),max(total,len(seen))); count_bar('approved/mine',len(approved),max(total,len(approved)))
    count_bar('alerts/fails',len(alerts),max(total,len(alerts)))
    print('-- trend history (oldest->newest)')
    for i,label in [(1,'BLE'),(2,'WiFi'),(3,'cell'),(4,'LAN'),(5,'warn+crit')]:
        vals=[h[i] for h in hist]; print(f"  {label:<10} {spark(vals)} {vals[-1] if vals else 0}")
    if snaps:
        print(f"  strongest BLE trend {spark([max([d.get('rssi') or -100 for d in (s.get('ble') or [])],default=-100) for s in snaps])}")
        print(f"  strongest WiFi trend {spark([max([d.get('rssi') or -100 for d in (s.get('wifi') or [])],default=-100) for s in snaps])}")
    print('-- BLE RSSI top (magenta, OS/manufacturer inference)')
    for d in ble_sorted[:10 if opt!='--compact' else 5]:
        v,o,c,sv,ev=infer(d); tag=' !!! CRITICAL !!!' if sev(d)==0 else (' !! WARNING !!' if sev(d)==1 else '')
        print(f"  BLE {str(d.get('name') or '?')[:22]:<22} {bar(d.get('rssi'),-100,-30)}dBm {d.get('kind','BLE')} vendor={v} OS={o} conf {c}%{tag}")
        if opt!='--compact': print(f"      addr={d.get('address','?')} services={','.join(sv) or '-'} evidence={'; '.join(ev) or 'name/kind only'} conn={d.get('connectable')} bonded={d.get('bonded')}")
    if not ble: print('  BLE none - Fix: hub rf 30 (SecMon Bridge ON, Bluetooth+Location ON)')
    print('-- Wi-Fi RSSI top')
    for w in wifi_sorted[:8 if opt!='--compact' else 4]:
        print(f"  WiFi {str(w.get('ssid') or '?')[:22]:<22} {bar(w.get('rssi'),-100,-30)}dBm ch{w.get('channel')} {w.get('bssid','?')}")
    if not wifi: print('  WiFi none in RF snapshot - Fix: hub rf 30 / hub hardcore')
    print('-- Cell dBm')
    for c in cell_sorted[:6]:
        print(f"  Cell {'serving' if c.get('registered') else 'neighbour':<9} {bar(c.get('dbm'),-120,-60)}dBm {str(c.get('identity',''))[:60]}")
    print('-- LAN risk / confidence')
    for x in intel[:10 if opt!='--compact' else 5]:
        print(f"  LAN {x['ip']:<15} | risk {bar(x['risk'],0,100,12)}/100 conf {bar(x['conf'],0,100,12)}% {x['type']}")
    if not intel: print('  LAN intel none cached - Fix: hub dashboard (deep probe) or hub hardcore')
    print('-- summary')
    print(f"  ASSESS {verdict}: {'; '.join(reasons)}")
    print(f"  changes new={len(new)} gone={len(gone)} approaching={len(approaching)} crit={len(crit)} strong-unknown={len(strong)}")
    for d,dl in approaching[:5]: print(f"  !! WARNING !! approaching BLE {d.get('name','?')} {d.get('address','?')} trend {dl:+d}dB")
    kinds=Counter(str(d.get('kind') or 'BLE') for d in ble)
    print('  BLE kinds: '+(', '.join(f'{k}={v}' for k,v in kinds.most_common()) or '-'))
    vendors=Counter(infer(d)[0] for d in ble); print('  BLE vendors: '+(', '.join(f'{k}={v}' for k,v in vendors.most_common()) or '-'))
else: # assess
    print(f"== SIGNAL ASSESS {time.strftime('%F %T')}")
    print(f"ASSESS VERDICT {verdict}: {'; '.join(reasons)}")
    print(f"  counts BLE={len(ble)} WiFi={len(wifi)} cell={len(cell)} LAN={len(intel)} seen={len(seen)} approved={len(approved)} alerts={len(alerts)}")
    print('-- risks / anomalies')
    if crit:
        for d in crit: v,o,c,sv,ev=infer(d); print(f"  !!! CRITICAL !!! BLE {d.get('name','?')} {d.get('address','?')} {d.get('rssi')}dBm {d.get('kind')} vendor={v} OS={o} conf {c}%")
    if strong:
        for d in strong: v,o,c,sv,ev=infer(d); print(f"  !! WARNING !! strong unknown BLE {d.get('name','?')} {d.get('address','?')} {d.get('rssi')}dBm vendor={v} OS={o} conf {c}%")
    for x in intel:
        if x['risk']>=70: print(f"  !!! CRITICAL !!! LAN {x['ip']} risk {x['risk']}/100 conf {x['conf']}% {x['type']} - hub info {x['ip']}")
        elif x['risk']>=40: print(f"  !! WARNING !! LAN {x['ip']} risk {x['risk']}/100 conf {x['conf']}% {x['type']}")
    if new: print(f"  !! WARNING !! new BLE since last snapshot: {len(new)} ({', '.join(str(d.get('name') or d.get('address')) for d in new[:6])})")
    if approaching: print(f"  !! WARNING !! approaching BLE: {', '.join(f"{d.get('name','?')} {dl:+d}dB" for d,dl in approaching[:6])}")
    if not ble and not wifi: print('  !! WARNING !! no BLE/Wi-Fi data - stale/absent RF pull')
    if not (crit or strong or new or approaching or any(x['risk']>=40 for x in intel)):
        print('  OK no critical/strong/new/approaching signals, no LAN risk>=40')
    print('-- BLE OS/manufacturer inference (all, auto-sorted)')
    for d in ble_sorted[:20]:
        v,o,c,sv,ev=infer(d)
        print(f"  BLE {d.get('name','?')} {d.get('address','?')} {d.get('rssi')}dBm kind={d.get('kind','BLE')} vendor={v} OS={o} conf {c}% services={','.join(sv) or '-'} evidence={'; '.join(ev) or 'weak'}")
    if not ble: print('  BLE none - cannot infer OS/manufacturer without SecMon scan data')
    print('-- top signals')
    for d in ble_sorted[:3]: print(f"  BLE top {d.get('name','?')} {d.get('rssi')}dBm {infer(d)[0]}/{infer(d)[1]}")
    for w in wifi_sorted[:3]: print(f"  WiFi top {w.get('ssid','?')} {w.get('rssi')}dBm ch{w.get('channel')}")
    for c in cell_sorted[:2]: print(f"  Cell top {c.get('dbm')}dBm {'serving' if c.get('registered') else 'neighbour'}")
    print('-- next actions')
    if crit: print('  1. Reject unknown pairing; check tracker alerts; identify HID/tracker, hub approve <addr> only if yours')
    if strong: print('  2. Identify strong unknown BLE now; approve yours, BT non-discoverable')
    if any(x['risk']>=70 for x in intel): print('  3. hub info <highest-risk IP>, fix way-ins (ADB/UPnP/cleartext first)')
    if not ble or not wifi: print('  4. hub rf 30 with SecMon foreground Bridge ON, Bluetooth+Location+Wi-Fi ON; screenshot Fix lines if zero')
    print('  5. hub chart for trends; hub dashboard full refresh; hub investigate start <target> for unknowns')
SIGPY
}
hub_chart(){ hub_signal_engine chart "${1:-}"; }
hub_assess(){ # hub assess [--condensed|--brief|expand|ble|wifi|cell|lan|nfc|device <id>|<id>]
  case "${1:-}" in
    ""|--full) hub_signal_engine assess;;
    --condensed|condensed|digest) hub_digest --no-menu;;
    --brief) hub_signal_engine assess --brief;;
    expand|menu) hub_signal_engine assess --expand;;
    ble|wifi|wi-fi|cell|lan|nfc) HUB_SECTION=$1 hub_signal_engine assess --section;;
    device) HUB_DEVICE=${2:-} hub_signal_engine assess --device;;
    *) HUB_DEVICE=$1 hub_signal_engine assess --device;;
  esac
}
ble_assess_enabled(){ case "${HUB_BLE_ASSESS:-on}" in off|0|no|OFF|NO) return 1;; *) return 0;; esac; }
assess_menu_enabled(){ case "${HUB_ASSESS_MENU:-on}" in off|0|no|OFF|NO) return 1;; *) return 0;; esac; }
assess_tty_ok(){ [ "${HUB_ASSESS_INTERACTIVE:-}" = 1 ] && return 0; ( exec 9<>/dev/tty ) 2>/dev/null; }
signal_assess_condensed(){ # [force] [menu 1/0] - auto after full scans
  ble_assess_enabled || return 0
  [ "${1:-}" = force ] || [ "${HUB_BLE_ASSESS_SUPPRESS:-0}" != 1 ] || return 0
  if [ "${2:-1}" = 1 ]; then hub_digest; else hub_digest --no-menu; fi
}
ble_assess_condensed(){ signal_assess_condensed "$@"; }
set_hub_env(){ # KEY VALUE - persist toggle in ~/.hub.env, preserve other lines
  touch ~/.hub.env 2>/dev/null || return 1
  grep -v "^$1=" ~/.hub.env > ~/.hub.env.tmp 2>/dev/null || true
  printf '%s=%s\n' "$1" "$2" >> ~/.hub.env.tmp && mv ~/.hub.env.tmp ~/.hub.env
}
hub_ble_assess_cmd(){ # hub ble-assess [on|off|toggle|menu-on|menu-off|status|expand]
  case "${1:-}" in
    on) HUB_BLE_ASSESS=on; set_hub_env HUB_BLE_ASSESS on && ok "condensed signal assess ON (after ble/rf/dashboard/hardcore)";;
    off) HUB_BLE_ASSESS=off; set_hub_env HUB_BLE_ASSESS off && ok "condensed signal assess OFF (manual: hub assess --condensed)";;
    toggle) if ble_assess_enabled; then hub_ble_assess_cmd off; else hub_ble_assess_cmd on; fi;;
    menu-on) HUB_ASSESS_MENU=on; set_hub_env HUB_ASSESS_MENU on && ok "expand menu ON after condensed assess";;
    menu-off) HUB_ASSESS_MENU=off; set_hub_env HUB_ASSESS_MENU off && ok "expand menu OFF (condensed only; manual: hub assess expand)";;
    status) say "condensed signal assess: $(ble_assess_enabled && echo ON || echo OFF) | expand menu: $(assess_menu_enabled && echo ON || echo OFF) | toggle: hub ble-assess on|off|menu-on|menu-off";;
    expand|menu) hub_signal_engine assess --expand;;
    "") signal_assess_condensed force 1;;
    *) fail "usage hub ble-assess [on|off|toggle|menu-on|menu-off|status|expand]" "hub ble-assess status"; return 2;;
  esac
}

# ---- v3.0.0 ONE-SCREEN DIGEST (overhaul: cumbersome -> digestible) ----
# Default after every full scan. BLE grouped/deduped, readable labels
# (vendor/OS/kind/RSSI/distance), raw IDs hidden until number=detail.
# Old detailed views remain: hub assess / chart / orbit / nav / --full.
digest_sys_probe(){ # cached ~/.hub-digest-sys.json: WAN/ADB/Verde/TV/SecMon/router rows for digest
  _f=$HOME/.hub-digest-sys.json; _ttl=${HUB_DIGEST_SYS_TTL:-20}
  if [ -f "$_f" ]; then _age=$(( $(date +%s) - $(stat -c %Y "$_f" 2>/dev/null || echo 0) )); [ "$_age" -lt "$_ttl" ] && return 0; fi
  _vup=0; _route=down; _host=""; _vver=""; _locked=""; _enabled=""; _checks=""
  if port_open "$NODE_HOST" "$NODE_PORT" 1; then _vup=1; _route=ssh-tunnel; _host=$NODE_HOST; fi
  if [ "$_vup" = 1 ]; then
    _h=$(curl -s --connect-timeout 2 -m 4 "http://$_host:$NODE_PORT/health" 2>/dev/null); _vver=$(jfield "$_h" version)
    if [ -n "${NODE_TOKEN:-}" ]; then _g=$(http_get "$_host" /guard/status 4)
      _locked=$(jfield "$_g" locked); _enabled=$(jfield "$_g" enabled); _checks=$(jfield "$_g" check_count); fi
  fi
  _vadb=0; port_open "$VERDE_LAN" 5555 1 && _vadb=1
  _tadb=0; port_open "$TV" 5555 1 && _tadb=1
  _tvup=0; ping -c1 -W1 "$TV" >/dev/null 2>&1 && _tvup=1
  _cast=0; port_open "$TV" 8008 1 && { _cast=1; _tvup=1; }
  _rx=0; port_open "$SAMSUNG_LAN" "$TV_RX_PORT" 1 && _rx=1
  _router=0; ping -c1 -W1 "$ROUTER" >/dev/null 2>&1 && _router=1
  _upnp=0; port_open "$ROUTER" 1900 1 && _upnp=1
  _bridge=0; port_open "$BRIDGE_HOST" "$BRIDGE_PORT" 1 && _bridge=1
  _token=0; [ -f ~/.secmon_token ] && _token=1
  _wan=${HUB_WAN_IP:-}
  if [ -z "$_wan" ] && [ "${HUB_WAN_LOOKUP:-on}" != off ]; then
    _wf=$HOME/.hub-wan; _wage=999999
    [ -f "$_wf" ] && _wage=$(( $(date +%s) - $(stat -c %Y "$_wf" 2>/dev/null || echo 0) ))
    if [ "$_wage" -lt 600 ]; then _wan=$(cat "$_wf" 2>/dev/null)
    else _wan=$(curl -s -m 3 https://api.ipify.org 2>/dev/null)
      if is_ipv4 "$_wan"; then printf '%s\n' "$_wan" > "$_wf"; else _wan=""; fi; fi
  fi
  HUB_SYS_F=$_f VUP=$_vup ROUTE=$_route VHOST=$_host VVER=$_vver LOCKED=$_locked ENABLED=$_enabled CHECKS=$_checks \
  VADB=$_vadb TADB=$_tadb TVUP=$_tvup CAST=$_cast RX=$_rx ROUTERUP=$_router UPNP=$_upnp BRIDGEUP=$_bridge \
  TOKENF=$_token WANIP=$_wan VERDE_LAN_IP=$VERDE_LAN TV_IP=$TV ROUTER_IP=$ROUTER BRIDGE_P=$BRIDGE_PORT RX_P=$TV_RX_PORT \
  python3 - <<'SYSPY' 2>/dev/null
import json, os, time
e=os.environ; b=lambda k: e.get(k)=='1'
d={'ts':int(time.time()),
 'wan':{'ip':e.get('WANIP',''),'upnp_tcp':b('UPNP'),'router_up':b('ROUTERUP'),'router':e.get('ROUTER_IP','')},
 'adb':{'verde':b('VADB'),'tv':b('TADB'),'verde_ip':e.get('VERDE_LAN_IP',''),'tv_ip':e.get('TV_IP','')},
 'verde':{'up':b('VUP'),'route':e.get('ROUTE','down'),'host':e.get('VHOST',''),'version':e.get('VVER',''),
          'locked':e.get('LOCKED',''),'enabled':e.get('ENABLED',''),'checks':e.get('CHECKS','')},
 'tv':{'up':b('TVUP'),'cast':b('CAST'),'receiver':b('RX'),'ip':e.get('TV_IP',''),'rx_port':e.get('RX_P','')},
 'secmon':{'bridge':b('BRIDGEUP'),'token':b('TOKENF'),'port':e.get('BRIDGE_P','')},
 'router':{'up':b('ROUTERUP'),'upnp_tcp':b('UPNP'),'ip':e.get('ROUTER_IP','')}}
tmp=e['HUB_SYS_F']+'.tmp'
open(tmp,'w').write(json.dumps(d)); os.replace(tmp,e['HUB_SYS_F'])
SYSPY
}
hub_digest(){ # hub digest [ble|wifi|lan|cell|wan|adb|verde|tv|secmon|nfc|all|<n>] [--keys 1,a,q] [--no-menu]
  command -v python3 >/dev/null || { fail "python3 missing" "pkg install python"; return 1; }
  ensure_state; digest_sys_probe; local _arg="" _keys="" _menu=1 a
  while [ $# -gt 0 ]; do case "$1" in
    --keys) _keys=${2:-}; shift 2;; --keys=*) _keys=${1#--keys=}; shift;;
    --no-menu) _menu=0; shift;; *) _arg=$1; shift;; esac; done
  HUB_DIGEST_ARG=$_arg HUB_DIGEST_KEYS=$_keys \
  HUB_DIGEST_INTERACTIVE=$([ "$_menu" = 1 ] && assess_menu_enabled && assess_tty_ok && echo 1 || echo 0) \
  APPROVED_FILE=$APPROVED python3 -u /dev/fd/3 3<<'DIGESTPY'
import json, os, re, sys, time
from collections import Counter, defaultdict
HOME=os.path.expanduser('~')
arg=os.environ.get('HUB_DIGEST_ARG',''); keys_env=os.environ.get('HUB_DIGEST_KEYS','')
interactive=os.environ.get('HUB_DIGEST_INTERACTIVE','')=='1'
def load_json(p):
    try: return json.load(open(p))
    except Exception: return None
def snaps():
    out=[]
    try:
        for l in open(HOME+'/.hub-rf.jsonl'):
            try:
                d=json.loads(l)
                if isinstance(d,dict) and ('ble' in d or 'wifi' in d): out.append(d)
            except Exception: pass
    except Exception: pass
    return out[-50:]
S=snaps(); latest=S[-1] if S else {}; prev=S[-2] if len(S)>1 else {}
ble_raw=latest.get('ble') or []; src='rf' if ble_raw else 'none'
if not ble_raw:
    d=load_json(HOME+'/.hub-ble.json') or {}; ble_raw=d.get('devices') or []
    if ble_raw: src='ble'
    pd=load_json(HOME+'/.hub-ble-prev.json') or {}
    if pd.get('devices') and not prev: prev={'ble':pd['devices']}
wifi=latest.get('wifi') or []; cell=latest.get('cell') or []; nfc=latest.get('nfc') or {}
approved=set()
try: approved={l.strip().lower() for l in open(os.environ.get('APPROVED_FILE',HOME+'/.hub-approved')) if l.strip()}
except Exception: pass
# dedupe BLE by address, keep strongest; unnamed rotating tags stay separate
# here and get collapsed by signature below (that is the readability fix).
by={}
for d in ble_raw:
    k=str(d.get('address') or (str(d.get('name'))+'|'+str(d.get('rssi')))).lower()
    if k not in by or (d.get('rssi') or -999)>(by[k].get('rssi') or -999): by[k]=d
ble=list(by.values())
prev_ble={str(d.get('address','')).lower():d for d in (prev.get('ble') or [])}
COMPANY={76:('Apple','iOS/macOS'),6:('Microsoft','Windows'),117:('Samsung','Android/Tizen'),224:('Google','Android'),
89:('Nordic','embedded'),48:('STMicro','embedded'),301:('Sony','Android/embedded'),135:('Bose','embedded'),
87:('Garmin','wearable'),241:('Fitbit','wearable'),194:('Amazon','FireOS'),145:('LG','webOS'),
208:('Roku','Roku OS'),205:('Sonos','embedded Linux'),255:('Tile','tracker')}
SVC={'180d':'heart-rate','1812':'HID','180f':'battery','180a':'device-info','fe2c':'Fast Pair','fd6f':'exposure','181a':'sensor'}
def infer(d):
    name=str(d.get('name') or ''); low=name.lower(); kind=str(d.get('kind') or 'BLE')
    nums=[int(x) for x in re.findall(r'-?\d+',str(d.get('manufacturer') or ''))]
    vendor='Unknown'; os_g='embedded?'; conf=25; ev=[]
    if nums and (nums[0]&0xffff) in COMPANY:
        vendor,os_g=COMPANY[nums[0]&0xffff]; conf+=40; ev.append('manufacturer='+vendor)
    sv=[SVC[s[4:8]] for s in [str(x).lower() for x in (d.get('services') or [])] if len(s)>=8 and s[4:8] in SVC]
    if sv: conf+=12; ev.append('services='+','.join(sorted(set(sv))))
    for pat,v,o in [(r'iphone|ipad|airpods|apple watch|macbook','Apple','iOS/macOS'),(r'galaxy|samsung','Samsung','Android/Tizen'),
      (r'pixel|nest|chromecast|google','Google','Android'),(r'roku','Roku','Roku OS'),(r'surface|xbox|windows','Microsoft','Windows'),
      (r'fire tv|echo|alexa','Amazon','FireOS'),(r'bravia|sony|wh-|wf-','Sony','Android/embedded'),
      (r'fitbit|garmin','wearable','embedded'),(r'keyboard|mouse','HID','embedded HID'),(r'tv|soundbar|speaker','TV/audio','embedded Linux')]:
        if re.search(pat,low):
            if vendor=='Unknown': vendor=v
            os_g=o; conf+=25; ev.append('name match'); break
    if 'HID' in kind: os_g='embedded HID'; conf+=10
    if 'tracker' in kind: os_g='tracker'; conf+=10
    if d.get('bonded'): conf+=8; ev.append('bonded')
    return vendor,os_g,min(conf,92),sorted(set(sv)),ev
def mine(d):
    return str(d.get('address','')).lower() in approved or str(d.get('name','')).lower() in approved or bool(d.get('bonded'))
def is_new(d): return bool(prev_ble) and str(d.get('address','')).lower() not in prev_ble
def trend_db(d):
    o=prev_ble.get(str(d.get('address','')).lower())
    if o and d.get('rssi') is not None and o.get('rssi') is not None: return d['rssi']-o['rssi']
    return None
def sev(d): # 0 crit 1 strong 2 watch(new/approaching) 3 normal/mine
    if mine(d): return 3
    kind=str(d.get('kind') or ''); rssi=d.get('rssi') or -999
    if 'HID' in kind or 'tracker' in kind: return 0
    if d.get('connectable') and rssi>=-60: return 1
    if (trend_db(d) or 0)>=8 or (is_new(d) and rssi>=-65): return 2  # rotating tags are always 'new' - only flag new if close
    return 3
def real_name(d):
    n=str(d.get('name') or '').strip()
    if not n or n=='?' or n.lower() in ('unknown','ble','bluetooth','unnamed'): return ''
    if re.fullmatch(r'([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}',n): return ''
    if re.fullmatch(r'[0-9A-Fa-f]{8,}',n): return ''
    return n[:26]
def kind_word(d):
    k=str(d.get('kind') or 'BLE').lower()
    for w,label in [('tracker','tracker-like'),('hid','keyboard/mouse'),('wearable','wearable'),('watch','watch'),
      ('audio','audio'),('headphone','headphones'),('speaker','speaker'),('tv','TV'),('beacon','beacon'),
      ('heart','heart-rate'),('phone','phone'),('computer','computer'),('peripheral','device'),('bonded','paired device')]:
        if w in k: return label
    sv=infer(d)[3]
    if 'heart-rate' in sv: return 'wearable'
    if 'HID' in sv: return 'keyboard/mouse'
    if 'Fast Pair' in sv: return 'audio/device'
    return 'beacon' if not d.get('connectable') else 'device'
def short_tag(d):
    a=re.sub(r'[^0-9A-Fa-f]','',str(d.get('address') or ''))
    return '#'+a[-4:].upper() if len(a)>=4 else ''
def label(d):
    n=real_name(d)
    if n: return n
    v=infer(d)[0]
    return (('' if v=='Unknown' else v+' ')+kind_word(d)).strip().capitalize()
def dist(d):
    try:
        tx=int(d.get('tx')) if d.get('tx') is not None else -59
        return '~%.1fm' % max(0.2,10**((tx-d['rssi'])/20.0)) if d.get('rssi') is not None else ''
    except Exception: return ''
def flags(d):
    f=[]
    if sev(d)==0: f.append('CRITICAL')
    elif sev(d)==1: f.append('STRONG?')
    if is_new(d): f.append('NEW')
    t=trend_db(d)
    if t is not None and t>=8: f.append('approaching')
    if mine(d): f.append('mine')
    return ' '.join(f)
# group background unnamed by signature; attention/mine/named stay individual
groups=defaultdict(list); singles=[]
for d in ble:
    if sev(d)<3 or mine(d) or real_name(d): singles.append(d)
    else:
        v,o,c,sv,ev=infer(d)
        key=(v,kind_word(d),tuple(sv),str(d.get('manufacturer') or ''),bool(d.get('connectable')))
        groups[key].append(d)
rows=[]  # (sortkey, type, obj) type dev|group
for d in singles: rows.append((((1.5 if mine(d) else sev(d)),-(d.get('rssi') or -999)),'dev',d))
for key,mem in groups.items():
    mem.sort(key=lambda x:-(x.get('rssi') or -999))
    if len(mem)>=2: rows.append(((3,-(mem[0].get('rssi') or -999)),'group',(key,mem)))
    else: rows.append(((3,-(mem[0].get('rssi') or -999)),'dev',mem[0]))
rows.sort(key=lambda x:x[0])
crit=[d for d in ble if sev(d)==0]; strong=[d for d in ble if sev(d)==1]
watch=[d for d in ble if sev(d)==2]; mine_n=sum(1 for d in ble if mine(d))
gone=[a for a in prev_ble if a not in {str(d.get('address','')).lower() for d in ble}]
# LAN intel
intel=[]
try:
    for fn in sorted(os.listdir(HOME+'/.hub-intel')):
        if fn.endswith('.txt'):
            txt=open(HOME+'/.hub-intel/'+fn,errors='ignore').read()
            r=re.search(r'risk\s+(\d+)/100',txt); t=re.search(r'type=([^\s]+)',txt)
            intel.append({'ip':fn[:-4],'risk':int(r.group(1)) if r else 0,'type':t.group(1) if t else 'device','txt':txt})
except Exception: pass
intel.sort(key=lambda x:-x['risk'])
def sec(caps):
    c=str(caps or '').upper()
    return 'WPA3' if ('WPA3' in c or 'SAE' in c) else 'WPA2' if 'WPA2' in c else 'WPA' if 'WPA' in c else 'WEP' if 'WEP' in c else ('open?' if c else '?')
wifi_s=sorted(wifi,key=lambda x:-(x.get('rssi') or -999))
open_w=[w for w in wifi if sec(w.get('caps')) in ('open?','WEP')]
serving=[c for c in cell if c.get('registered')]
def age():
    p=HOME+('/.hub-rf.jsonl' if src=='rf' else '/.hub-ble.json')
    try:
        a=int(time.time()-os.path.getmtime(p)); return f'{a}s' if a<120 else f'{a//60}m'
    except Exception: return 'no-data'
sysd=load_json(HOME+'/.hub-digest-sys.json') or {}
wan=sysd.get('wan') or {}; adbs=sysd.get('adb') or {}; verde=sysd.get('verde') or {}
tvs=sysd.get('tv') or {}; secm=sysd.get('secmon') or {}
adb_open=sum(1 for k in ('verde','tv') if adbs.get(k))
verdict='CRITICAL' if crit or adb_open or any(x['risk']>=70 for x in intel) else \
  'WARNING' if strong or watch or open_w or wan.get('upnp_tcp') or not verde.get('up') or not secm.get('bridge') or (not ble and not wifi) else 'OK'
def row_line(i,typ,obj):
    if typ=='dev':
        d=obj; v,o,c,sv,ev=infer(d)
        mark='!' if sev(d)==0 else ('?' if sev(d) in (1,2) else ' ')
        return f"[{i}] {mark} BLE {label(d):<24} | {str(d.get('rssi'))+'dBm':>7} {dist(d):>6} | {v}/{o} | {flags(d)}".rstrip()
    key,mem=obj; v=key[0]
    return f"[{i}]   BLE {len(mem)}x {(v+' ' if v!='Unknown' else '')+key[1]+' (grouped)':<22} | {str(mem[0].get('rssi'))+'dBm':>7} {dist(mem[0]):>6} | strongest of {len(mem)}"
def detail_dev(d):
    v,o,c,sv,ev=infer(d)
    print(f"== {label(d)} {short_tag(d)}")
    print(f"  {d.get('rssi')}dBm {dist(d)} {flags(d)}  vendor={v} OS={o} conf {c}%")
    print(f"  detected: SecMon BLE advertisement scan (Bridge import/RF live)")
    print(f"  kind={d.get('kind','BLE')} connectable={d.get('connectable')} bonded={d.get('bonded')} mine={mine(d)}")
    print(f"  services={','.join(sv) or '-'}  evidence={'; '.join(ev) or 'weak'}")
    print(f"  raw id={d.get('address','?')} manufacturer={d.get('manufacturer')} tx={d.get('tx')}")
    print("  way-in: "+('HID pairing-injection / tracker-following' if sev(d)==0 else 'strong connectable unknown, no-auth GATT possible' if sev(d)==1 else 'pairing prompts / stale bonds / discoverable Bluetooth'))
    if mine(d): fix='known/mine - firmware updated, unpair if unused'
    elif sev(d)==0: fix='reject unknown pairing, BT non-discoverable, check tracker alerts, locate/disable if following'
    elif sev(d)==1: fix='strong connectable unknown - identify now; approve only if yours: hub approve '+str(d.get('address'))
    else: fix='identify; approve if yours: hub approve '+str(d.get('address'))
    print(f"  fix: {fix}")
def detail_group(key,mem):
    print(f"== {len(mem)}x {(key[0]+' ' if key[0]!='Unknown' else '')}{key[1]} (grouped background, via SecMon BLE scan)")
    for d in mem:
        print(f"  {label(d):<26} {short_tag(d)} {d.get('rssi')}dBm {dist(d)} raw={d.get('address','?')}")
    print("  way-in: low (background beacons); one turning strong/new/following = investigate")
    print("  fix: normally neighbours/beacons; investigate only if one is strong, new, or follows you")
def urow(sec,line,detail): return {'sec':sec,'line':line,'detail':detail}
def ble_urow(i,typ,obj):
    line=re.sub(r'^\[\d+\]\s*','',row_line(i,typ,obj))
    return urow('BLE',line,('ble',typ,obj))
def wifi_rows():
    if not wifi_s: return [urow('WiFi','WiFi none yet | Fix: hub rf 30 (SecMon Bridge ON, Wi-Fi+Location ON)',
        ['== WiFi none','  detected: SecMon RF Wi-Fi scan (no data yet)','  way-in: unknown APs / evil-twin cannot be assessed without scan','  fix: hub rf 30, then hub digest wifi'])]
    out=[]
    for w in wifi_s:
        s=sec(w.get('caps')); bad=s in ('open?','WEP')
        out.append(urow('WiFi',f"{'! ' if bad else ''}WiFi {str(w.get('ssid','?'))[:22]:<22} | {w.get('rssi')}dBm ch{w.get('channel')} {s} | way-in: {'OPEN/WEP cleartext' if bad else 'evil-twin watch'}",
          [f"== WiFi {w.get('ssid','?')}",f"  {w.get('rssi')}dBm ch{w.get('channel')} width={w.get('width')} security={s} bssid={w.get('bssid','?')}",
           '  detected: SecMon RF Wi-Fi scan',
           '  way-in: '+('OPEN/WEP - cleartext, rogue AP, do not join' if bad else 'evil-twin same SSID new BSSID, WPS PIN, weak passphrase'),
           '  fix: own AP WPA3/WPA2 strong pass, WPS PIN OFF, approve own AP/extenders; unknown open = ignore/isolate']))
    return out
def cell_rows():
    if not cell: return [urow('Cell','Cell none yet | Fix: hub rf 30 (SecMon cell readout)',
        ['== Cell none','  detected: SecMon RF cell readout (no data yet)','  way-in: rogue-tower cannot be assessed without cell data','  fix: hub rf 30, then hub digest cell'])]
    out=[]
    for c in sorted(cell,key=lambda x:-(x.get('dbm') or -999)):
        out.append(urow('Cell',f"Cell {'serving' if c.get('registered') else 'neighbour'} | {c.get('dbm')}dBm {str(c.get('identity',''))[:34]} | way-in: rogue-tower watch",
          [f"== Cell {'serving' if c.get('registered') else 'neighbour'} {c.get('dbm')}dBm",
           f"  identity={str(c.get('identity',''))[:120]}",'  detected: SecMon RF cell readout',
           '  way-in: rogue tower/IMSI-catcher signs = sudden 2G downgrade, unknown TAC/PCI, serving cell far stronger than neighbours',
           '  fix: compare hub rf history; airplane-mode toggle if suspect; carrier is the authority, do not chase PCI alone']))
    return out
def lan_rows():
    if not intel: return [urow('LAN','LAN none cached | Fix: hub dashboard full (deep probe intel)',
        ['== LAN none cached','  detected: nmap deep-probe intel cache (empty)','  way-in: unknown LAN devices cannot be assessed yet','  fix: hub dashboard full, then hub digest lan'])]
    out=[]
    for x in intel:
        out.append(urow('LAN',f"{'! ' if x['risk']>=70 else ''}LAN {x['ip']:<15} {x['type']:<14} | risk {x['risk']}/100 | way-in: open ports (detail)",
          [f"== LAN {x['ip']} {x['type']} risk {x['risk']}/100",'  detected: nmap deep-probe intel cache']+
          ['  '+l.strip() for l in x['txt'].splitlines() if 'way-in' in l or '/tcp' in l or 'open-ports' in l][:8]+
          [f"  fix: hub info {x['ip']} - close ADB/UPnP/cleartext first, patch, strong pass, LAN/Tailscale only"]))
    return out
def wan_rows():
    ip=wan.get('ip') or 'unknown'; up=bool(wan.get('upnp_tcp'))
    return [urow('WAN',f"{'! ' if up else ''}WAN {ip:<15} public | router {wan.get('router','?')} UPnP-tcp1900 {'OPEN' if up else 'closed'} | way-in: WAN exposure",
      [f"== WAN {ip} (public, info only - never probed)",
       f"  router={wan.get('router','?')} up={bool(wan.get('router_up'))} upnp_tcp1900={'OPEN' if up else 'closed'}",
       '  detected: public-IP lookup (cached) + router TCP check',
       '  way-in: UPnP auto port-forward, remote admin, exposed services (ADB/camera/NAS) reachable from internet',
       '  fix: router UPnP OFF, WPS PIN OFF, remote admin OFF, no WAN port-forwards - use Tailscale; hub info <public> = DNS only'])]
def adb_rows():
    out=[]
    for name,ip in (('verde',adbs.get('verde_ip','?')),('TV',adbs.get('tv_ip','?'))):
        o=bool(adbs.get(name.lower() if name=='TV' else 'verde'))
        out.append(urow('ADB',f"{'! ' if o else ''}ADB {name:<6} {ip}:5555 {'OPEN' if o else 'closed'} | way-in: {'ADB shell CRITICAL' if o else 'none (steady state)'}",
          [f"== ADB {name} {ip}:5555 {'OPEN' if o else 'closed'}",
           '  detected: TCP port check 5555 (listed only, never auto-used; no Samsung ADB)',
           '  way-in: ' + ('unauthenticated ADB shell = full device control from LAN' if o else 'none while closed'),
           '  fix: ' + ('debugging OFF now (verde Wireless debugging / TV USB debugging), then hub digest adb' if o else 'keep OFF; server-push/Tailscale is the steady state')]))
    return out
def verde_rows():
    up=bool(verde.get('up'))
    return [urow('Verde',f"{'' if up else '! '}Verde server {verde.get('route','down')} {verde.get('host','')} v{verde.get('version') or '?'} locked={verde.get('locked') or '?'} | way-in: token+allowlist",
      [f"== Verde server {'UP' if up else 'DOWN'} route={verde.get('route','down')} host={verde.get('host','-')} version={verde.get('version') or '?'}",
       f"  guard locked={verde.get('locked') or '?'} enabled={verde.get('enabled') or '?'} checks={verde.get('checks') or '?'}",
       '  detected: node /health + /guard/status (LAN first, tailnet fallback)',
       '  way-in: node token + Samsung allowlist; risk = token leak, ADB left on, Portal push dropping Guard endpoints',
       '  fix: hub check | hub lock | bash ~/downloads/server-push.sh; keep ADB OFF, token in env files only'])]
def tv_rows():
    up=bool(tvs.get('up'))
    return [urow('TV',f"TV BeyondTV5 {'online' if up else 'offline/standby'} Cast={'open' if tvs.get('cast') else 'closed'} receiver={'up' if tvs.get('receiver') else 'down'} | way-in: Cast/ADB/receiver",
      [f"== TV BeyondTV5 {tvs.get('ip','?')} {'online' if up else 'offline/standby'}",
       f"  cast8008={'open' if tvs.get('cast') else 'closed'} receiver:{tvs.get('rx_port','8787')}={'up' if tvs.get('receiver') else 'down'} adb5555={'OPEN' if adbs.get('tv') else 'closed'}",
       '  detected: ping + Cast port + Samsung receiver port check (TV 5555/8787 listed)',
       '  way-in: Cast guest control, ADB shell if debugging on, old Android TV patch level = untrusted LAN device',
       '  fix: USB debugging OFF, guest isolation for Cast, receiver HMAC secret LAN-only; hub fix restarts receiver'])]
def secmon_rows():
    up=bool(secm.get('bridge'))
    return [urow('SecMon',f"{'' if up else '! '}SecMon Bridge {'up' if up else 'DOWN'} :{secm.get('port','47821')} token={'file' if secm.get('token') else 'MISSING'} RF {src} {age()} | way-in: localhost token",
      [f"== SecMon Bridge {'up' if up else 'DOWN'} 127.0.0.1:{secm.get('port','47821')} token-file={'present' if secm.get('token') else 'MISSING'}",
       f"  RF/BLE data source={src} age={age()} ble={len(ble)} wifi={len(wifi)} cell={len(cell)}",
       '  detected: Bridge TCP port + token-file presence (value never printed) + RF import age',
       '  way-in: localhost Bridge token = Termux shell bridge; risk = token pasted in chat/screenshot, stale pairing',
       '  fix: SecMon Console Bridge ON, rotate token if exposed, re-pair via clipboard to ~/.secmon_token; hub rf 30 for fresh RF'])]
def nfc_rows():
    st='on' if nfc.get('on') else ('present-off' if nfc.get('present') else 'absent')
    return [urow('NFC',f"NFC {st} | way-in: tag tap only (foreground)",
      [f"== NFC {st}",'  detected: SecMon RF NFC status',
       '  way-in: malicious tag/card skim needs close tap; no background tag sniffing on Android',
       '  fix: NFC OFF when unused; only tap tags you trust, SecMon foreground to read'])]
def build_sections():
    ble_top=[ble_urow(i+1,typ,obj) for i,(k,typ,obj) in enumerate(rows[:5])]
    return [('BLE',ble_top),('WiFi',wifi_rows()[:2]),('Cell',cell_rows()[:1]),('LAN',lan_rows()[:2]),
            ('WAN',wan_rows()),('ADB',adb_rows()),('Verde',verde_rows()),('TV',tv_rows()),
            ('SecMon',secmon_rows()),('NFC',nfc_rows())]
def section_header(name,n):
    if name=='BLE': return "-- BLE top via SecMon BLE scan (grouped, raw IDs hidden; number = detail)" if ble else "-- BLE 0 via SecMon BLE scan - Fix: hub rf 30"
    if name=='WiFi': return f"-- WiFi {len(wifi)} via SecMon RF scan"+(f"  ! {len(open_w)} open/WEP" if open_w else '')
    if name=='Cell': return f"-- Cell via SecMon RF ({len(cell)} cells)"
    if name=='LAN':
        if intel: return f"-- LAN {len(intel)} via nmap/intel cache: top risk {intel[0]['ip']} {intel[0]['risk']}/100 {intel[0]['type']}"
        return "-- LAN 0 via nmap/intel cache - Fix: hub dashboard full"
    if name=='WAN': return "-- WAN via public-IP lookup + router check (info only, no probing)"
    if name=='ADB': return "-- ADB via TCP 5555 check (listed, never auto-used)"
    if name=='Verde': return "-- Verde server via node health/guard (LAN/tailnet)"
    if name=='TV': return "-- TV via ping/Cast/receiver check"
    if name=='SecMon': return "-- SecMon via Bridge port/token-file check"
    if name=='NFC': return "-- NFC via SecMon RF"
    return f"-- {name}"
def print_digest():
    print(f"== DIGEST {verdict}  BLE {len(ble)} ({len(crit)} crit, {len(strong)} strong?, {len(watch)} new/near, {mine_n} mine)  WiFi {len(wifi)}  LAN {len(intel)}  WAN {wan.get('ip') or '?'}  ADB {adb_open}/2open  Verde {'up' if verde.get('up') else 'DOWN'}  TV {'up' if tvs.get('up') else 'down'}  SecMon {'up' if secm.get('bridge') else 'DOWN'}  data {src} {age()}")
    if crit: print(f"!! {len(crit)} CRITICAL BLE (HID/tracker unknown) - reject pairing, check tracker alerts")
    if adb_open: print(f"!! {adb_open} ADB 5555 OPEN - debugging OFF (detail in ADB section)")
    elif strong: print(f"! {len(strong)} strong unknown BLE close by - identify (number below)")
    if not ble and not wifi:
        print("No signal data yet. Fix: hub rf 30  (SecMon Bridge ON, Bluetooth+Location+Wi-Fi ON)")
    shown=[]
    for name,srows in build_sections():
        print(section_header(name,len(srows)))
        for r in srows:
            shown.append(r); print(f"[{len(shown)}] {r['line']}")
        if name=='BLE' and ble:
            hidden=len(ble)-sum(len(o[1]) if t=='group' else 1 for _,t,o in rows[:5])
            if hidden>0: print(f"   +{hidden} more BLE in background groups  (a = all grouped)")
    print("   [number]=detail  a=BLE w=WiFi l=LAN o=WAN x=ADB v=Verde t=TV s=SecMon c=cell n=NFC q=quit")
    return shown
def all_ble():
    print(f"== ALL BLE grouped via SecMon BLE scan: {len(ble)} signals -> {len(rows)} rows")
    out=[ble_urow(i+1,typ,obj) for i,(k,typ,obj) in enumerate(rows)]
    for i,r in enumerate(out,1): print(f"[{i}] {r['line']}")
    return out
def section(name):
    if name=='ble': return all_ble()
    builders={'wifi':wifi_rows,'cell':cell_rows,'lan':lan_rows,'wan':wan_rows,'adb':adb_rows,
              'verde':verde_rows,'tv':tv_rows,'secmon':secmon_rows,'nfc':nfc_rows}
    srows=builders[name]()
    print(section_header(name.capitalize() if name not in ('wifi','lan','wan','adb','nfc') else name.upper() if name!='wifi' else 'WiFi',len(srows)))
    for i,r in enumerate(srows,1): print(f"[{i}] {r['line']}")
    return srows
def pick(n,shown):
    if 1<=n<=len(shown):
        d=shown[n-1]['detail']
        if isinstance(d,tuple):
            _,typ,obj=d
            detail_dev(obj) if typ=='dev' else detail_group(obj[0],obj[1])
        else:
            for l in d: print(l)
    else: print(f"  no row {n} (1-{len(shown)}, a=all BLE)")
shown=print_digest() if arg in ('','digest') else [r for _,sr in build_sections() for r in sr]
if arg in ('ble','wifi','lan','cell','wan','adb','verde','tv','secmon','nfc','all'):
    section('ble' if arg=='all' else arg); sys.exit(0)
if arg.isdigit():
    pick(int(arg),shown); sys.exit(0)
# interactive / scripted keys
scripted=[k.strip() for k in keys_env.split(',') if k.strip()] if keys_env else None
if scripted is None and not interactive:
    # TTY check: stdin may be pipe from colorizer; use /dev/tty
    try:
        tty=open('/dev/tty','r+'); interactive=True
    except Exception:
        sys.exit(0)
else:
    tty=None
    if interactive and scripted is None:
        try: tty=open('/dev/tty','r+')
        except Exception: tty=sys.stdin
idx=0
while True:
    if scripted is not None:
        if idx>=len(scripted): break
        choice=scripted[idx]; idx+=1
    else:
        try:
            if tty is sys.stdin:
                sys.stdout.write('digest> '); sys.stdout.flush(); line=tty.readline()
            else:
                tty.write('digest> '); tty.flush(); line=tty.readline()
        except Exception: break
        if not line: break
        choice=line.strip()
    c=choice.lower()
    if c in ('','q','quit','done','0'): break
    elif c=='a': shown=all_ble()
    elif c in ('w','wifi'): shown=section('wifi')
    elif c in ('l','lan'): shown=section('lan')
    elif c in ('o','wan'): shown=section('wan')
    elif c in ('x','adb'): shown=section('adb')
    elif c in ('v','verde'): shown=section('verde')
    elif c in ('t','tv'): shown=section('tv')
    elif c in ('s','secmon'): shown=section('secmon')
    elif c in ('c','cell'): shown=section('cell')
    elif c in ('n','nfc'): shown=section('nfc')
    elif c in ('d','digest','b','back'): shown=print_digest()
    elif c=='?': print("  number=detail a=BLE w=WiFi l=LAN o=WAN x=ADB v=Verde t=TV s=SecMon c=cell n=NFC d=digest q=quit")
    elif c.isdigit(): pick(int(c),shown)
    else: print("  ? number / a / w / l / o / x / v / t / s / c / n / q")
    sys.stdout.flush()
DIGESTPY
}
dashboard_once(){ ensure_state; HUB_BLE_ASSESS_SUPPRESS=1; _dash_assess=${HUB_DASH_ASSESS:-1}; _dash_menu=${HUB_DASH_MENU:-1}
  clear 2>/dev/null || true
  say "${CYAN}╔══════════════════════════════════════════════╗${OFF}"
  say "${CYAN}║ HUB DASHBOARD v$VERSION  $(date '+%F %T')        ║${OFF}"
  say "${CYAN}╚══════════════════════════════════════════════╝${OFF}"
  color_legend
  step 1 8 "Devices / services live"
  if detect_verde; then ok "$(compact_health)"
    [ -n "${NODE_TOKEN:-}" ] && { compact_guard "$(http_get "$HOST" /guard/status)"; compact_update "$(http_get "$HOST" /update/status)"; }
  else fail "verde DOWN LAN+tailnet" "wake verde, start-node.sh, hub discover"; fi
  port_open "$VERDE_LAN" 5555 && crit "verde ADB 5555 OPEN exposure - Wireless debugging OFF" || ok "verde ADB closed"
  ping -c1 -W2 "$TV" >/dev/null 2>&1 && ok "TV $TV online" || warn "TV $TV offline/standby"
  port_open "$TV" 5555 && strong_warn "TV ADB 5555 listed/open - hub fix uses it, turn USB debugging OFF when done" || ok "TV ADB closed"
  ping -c1 -W2 "$ROUTER" >/dev/null 2>&1 && ok "router $ROUTER online" || warn "router no ping"
  port_open "$BRIDGE_HOST" "$BRIDGE_PORT" && ok "SecMon Bridge :$BRIDGE_PORT" || warn "SecMon Bridge down - Fix: hub fix (opens SecMon, Bridge ON tap if needed)"
  rx=$(curl -s --connect-timeout 2 -m 4 "http://$SAMSUNG_LAN:$TV_RX_PORT/health" 2>/dev/null); [ -n "$rx" ] && ok "TV receiver up" || warn "TV receiver down - Fix: hub fix (restarts receiver :8787)"
  step 2 8 "Server/apps capability fusion (verde/SecMon/Guard/TV, Termux fallback)"
  source_capabilities
  step 3 8 "Detailed device intel AUTO-SORTED risk/OS/type/vendor/ID-conf (deep probe)"
  ensure_state; touch "$HOME/.hub-fusion" 2>/dev/null
  intel_ips=$( { awk '$1 ~ /^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$/{print $1}' "$HOME/.hub-fusion" 2>/dev/null; echo "$VERDE_LAN"; echo "$TV"; echo "$ROUTER"; echo "$SAMSUNG_LAN"; } | sort -u | head -12 )
  # v1.4.1: parallel (4 at a time) + 10-min cache, so dashboard/watch/fix never hang on 12 sequential scans.
  # Force fresh: HUB_INTEL_REFRESH=1 hub dashboard
  mkdir -p "$HOME/.hub-intel"
  if [ "${HUB_DASH_LIGHT:-0}" = 1 ]; then
    say "  intel cached/light refresh (full: hub dashboard)"
    print_intel_sorted $intel_ips
  else
    _jobs=0
    for ip in $intel_ips; do
      sensors=$(awk -v i="$ip" '$1==i{print $2}' "$HOME/.hub-fusion" 2>/dev/null | sort -u | tr '\n' '+' | sed 's/+$//'); [ -z "$sensors" ] && sensors=known
      n=$(awk -v i="$ip" '$1==i{print $2}' "$HOME/.hub-fusion" 2>/dev/null | sort -u | wc -l); [ "$n" -eq 0 ] && n=1; conf=$((60+(n-1)*15)); [ "$conf" -gt 99 ] && conf=99
      _cache="$HOME/.hub-intel/$ip.txt"; _age=999999
      [ -f "$_cache" ] && _age=$(( $(date +%s) - $(stat -c %Y "$_cache" 2>/dev/null || echo 0) ))
      if [ "${HUB_INTEL_REFRESH:-0}" != 1 ] && [ "$_age" -lt 600 ]; then
        : # fresh cache, printed below in order
      else
        ( device_intel "$ip" "" "$sensors" "$conf" > "$_cache.tmp.$$" 2>/dev/null; mv "$_cache.tmp.$$" "$_cache" ) &
        _jobs=$((_jobs+1)); [ $((_jobs % 4)) -eq 0 ] && wait
      fi
    done
    wait
    print_intel_sorted $intel_ips
  fi
  step 4 8 "RF live pull SecMon BLE/Wi-Fi/cell/NFC (auto-sort/warnings/trend)"
  if [ "${HUB_DASH_LIGHT:-0}" = 1 ]; then say "  RF skipped on light refresh (full: hub dashboard | hub rf 30)"; else hub_rf 6 2 || hub_ble 8; fi
  step 5 8 "Signal charts + summary + assess"
  hub_chart --compact; hub_assess --brief
  step 6 8 "Alerts"
  if detect_verde >/dev/null 2>&1 && [ -n "${NODE_TOKEN:-}" ]; then intr=$(http_get "$HOST" /security/intrusion); say "  intrusion: enabled=$(jfield "$intr" intrusion_enabled) unacked=$(jfield "$intr" unacked) lockdown=$(jfield "$intr" lockdown)"; fi
  [ -f "$LOG" ] && grep -E 'NEW-DEVICE|FAIL' "$LOG" 2>/dev/null | tail -5 || say "  none logged"
  step 7 8 "Report export"
  HUB_REPORT_LIGHT=1 hub_report "$HOME/.hub-report.txt" >/dev/null 2>&1 && ok "report: ~/.hub-report.txt (full: hub report)" || warn "report export failed"
  step 8 8 "Logs + Actions"
  tail -8 "$LOG" 2>/dev/null || say "  (no hub log yet)"
  say "  hub fix | hub discover | hub lock|unlock|check|restart | hub push | hub gui"
  say "  hub info <ip/host/MAC/BLE/url/tailscale> way-in+info any form | hub dashboard watch | hub device <ip> | hub report"
  HUB_BLE_ASSESS_SUPPRESS=0
  if [ "${HUB_DASH_LIGHT:-0}" != 1 ] && [ "$_dash_assess" = 1 ]; then signal_assess_condensed force "$_dash_menu"; fi
}
dashboard(){ # v3: default ONE SCREEN (status+digest). hub dashboard full = old 8-step. watch = digest refresh.
  _mode=digest; HUB_DASH_ASSESS=1; HUB_DASH_MENU=1
  for a in "$@"; do case "$a" in watch) _mode=watch;; full) _mode=full;; full-watch) _mode=full-watch;; --no-assess) HUB_DASH_ASSESS=0;; --no-menu) HUB_DASH_MENU=0;; esac; done
  case "$_mode" in
    full) dashboard_once;;
    full-watch) dashboard_once; while true; do sleep 5; HUB_DASH_LIGHT=1 dashboard_once; done;;
    watch) while true; do clear 2>/dev/null; hub_digest --no-menu; sleep 5; done;;
    *) say "${CYAN}== HUB v$VERSION $(date '+%H:%M:%S') ==${OFF}  (full: hub dashboard full)"
       if [ "$HUB_DASH_MENU" = 1 ]; then hub_digest; else hub_digest --no-menu; fi;;
  esac; }

# ---- hub fix: cam via Tailscale SSH tunnel + TV, no Samsung ADB ----
# ADB connections stay LISTED (verde/TV 5555 shown in status/dashboard);
# actions run over cam tunnel 127.0.0.1:18788, TV shell :5555, receiver :8787.
fix_all(){
  ensure_state; fixed=0; remain=0
  step 1 5 "Verde cam via Tailscale SSH tunnel"
  if detect_verde; then ok "$(compact_health) route=$HOST"
    if [ -n "${NODE_TOKEN:-}" ]; then r=$(curl -s --connect-timeout 3 -m 10 -X POST "$BASE/guard/check" -H "X-Node-Token: $NODE_TOKEN" -H 'Content-Type: application/json' -d '{}' -w ' HTTP %{http_code}'); say "     CHECK: $r"; case "$r" in *"HTTP 200"*) fixed=$((fixed+1));; *) remain=$((remain+1)); warn "verde CHECK not 200 - hub check for detail";; esac
    else warn "NODE_TOKEN missing, CHECK skipped"; remain=$((remain+1)); fi
  else fail "cam tunnel down" "core cam restart, rerun hub fix"; remain=$((remain+1)); fi
  port_open "$VERDE_LAN" 5555 && warn "verde ADB 5555 listed OPEN (not used; Wireless debugging OFF when done)" || ok "verde ADB 5555 listed closed"
  step 2 5 "TV via 5555 shell (listed connection, confirm gate)"
  if port_open "$TV" 5555; then
    warn "TV ADB $TV:5555 listed OPEN - using it for fix, turn USB debugging OFF after"
    if confirm "Use TV ADB $TV:5555 to check/restart TV Agent?"; then
      if command -v adb >/dev/null; then
        adb connect "$TV:5555" >/dev/null 2>&1
        pid=$(timeout 8 adb -s "$TV:5555" shell pidof com.crookiepoo.tvagent 2>/dev/null | tr -d '\r')
        if [ -n "$pid" ]; then ok "TV Agent running pid $pid"; fixed=$((fixed+1))
        else say "     TV Agent not running - starting"; timeout 8 adb -s "$TV:5555" shell monkey -p com.crookiepoo.tvagent -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 2
          pid=$(timeout 8 adb -s "$TV:5555" shell pidof com.crookiepoo.tvagent 2>/dev/null | tr -d '\r')
          [ -n "$pid" ] && { ok "TV Agent started pid $pid"; fixed=$((fixed+1)); } || { warn "TV Agent still not running - open it on TV once, check usage/notification grants"; remain=$((remain+1)); }
        fi
        # Re-assert grants that reinstalls drop (usage stats + notification listener list read-only check)
        timeout 8 adb -s "$TV:5555" shell appops set com.crookiepoo.tvagent GET_USAGE_STATS allow >/dev/null 2>&1 && ok "TV Agent usage-stats grant re-asserted"
        lst=$(timeout 8 adb -s "$TV:5555" shell settings get secure enabled_notification_listeners 2>/dev/null | tr -d '\r')
        case "$lst" in *tvagent*) ok "TV Agent notification listener enabled";; *) warn "TV Agent notification listener NOT in enabled list - TV Settings > Apps > Special access > Notification access > TV Agent ON (title alerts need it)"; remain=$((remain+1));; esac
      else fail "adb missing on Samsung Termux" "pkg install android-tools"; remain=$((remain+1)); fi
    else warn "TV 5555 fix skipped by user"; remain=$((remain+1)); fi
  else ok "TV ADB 5555 listed closed (no TV shell fix needed/possible)"; fi
  step 3 5 "TV receiver :$TV_RX_PORT restart + verify"
  rx=$(curl -s --connect-timeout 2 -m 4 "http://$SAMSUNG_LAN:$TV_RX_PORT/health" 2>/dev/null)
  if [ -n "$rx" ]; then ok "TV receiver already up :$TV_RX_PORT"; fixed=$((fixed+1))
  else
    recv=""; for f in "$DOWNLOADS/tv-agent/receiver/tv_receiver.py" "$HOME/tv_receiver.py" "$DOWNLOADS/tv_receiver.py"; do [ -f "$f" ] && { recv=$f; break; }; done
    if [ -n "$recv" ]; then
      [ -f ~/.tvagent.env ] && { set -a; . ~/.tvagent.env; set +a; }
      pkill -f tv_receiver.py 2>/dev/null; sleep 1
      if command -v tmux >/dev/null; then tmux kill-session -t tvagent 2>/dev/null; tmux new-session -d -s tvagent "python3 '$recv'"; say "     receiver started in tmux tvagent: $recv"
      else nohup python3 "$recv" >"$HOME/.tv-receiver.log" 2>&1 & say "     receiver started nohup: $recv"; fi
      i=0; while [ $i -lt 8 ]; do sleep 1; rx=$(curl -s --connect-timeout 2 -m 3 "http://$SAMSUNG_LAN:$TV_RX_PORT/health" 2>/dev/null); [ -n "$rx" ] && break; i=$((i+1)); done
      [ -n "$rx" ] && { ok "TV receiver up :$TV_RX_PORT"; fixed=$((fixed+1)); } || { fail "receiver still down" "tmux attach -t tvagent  (see error), check ~/.tvagent.env"; remain=$((remain+1)); }
    else fail "tv_receiver.py not found" "expected $DOWNLOADS/tv-agent/receiver/tv_receiver.py - re-download tv-agent zip / hub github"; remain=$((remain+1)); fi
  fi
  step 4 5 "SecMon Bridge check / open SecMon"
  if port_open "$BRIDGE_HOST" "$BRIDGE_PORT"; then ok "SecMon Bridge listening :$BRIDGE_PORT"; fixed=$((fixed+1))
  else
    say "     Bridge down - opening SecMon (tap Bridge ON in Console if shown OFF)"
    am start -n com.example.secmon/.MainActivity >/dev/null 2>&1 || monkey -p com.example.secmon -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
    i=0; while [ $i -lt 10 ]; do sleep 1; port_open "$BRIDGE_HOST" "$BRIDGE_PORT" && break; i=$((i+1)); done
    if port_open "$BRIDGE_HOST" "$BRIDGE_PORT"; then ok "SecMon Bridge up :$BRIDGE_PORT"; fixed=$((fixed+1))
    else warn "Bridge still down - in SecMon: Console > Bridge ON, then hub fix again"; remain=$((remain+1)); fi
  fi
  [ -f ~/.secmon_token ] && ok "bridge token file present (never printed)" || { warn "no ~/.secmon_token - pair in SecMon Console"; remain=$((remain+1)); }
  step 5 5 "Verify dashboard warnings"
  log "hub fix done fixed=$fixed remain=$remain"
  HUB_DASH_LIGHT=1 dashboard_once
  say "${MINT}HUB FIX DONE:${OFF} fixed/ok=$fixed remaining=$remain (ADB connections listed above, none used on Samsung; verde=Tailscale/LAN, TV=5555/8787)"
  [ "$remain" -eq 0 ]
}

# ---- v1.3.0 hardcore discovery: all sensors, Wi-Fi on AND off ----
# Own network only. Passive/read-only: no deauth, no tracking other people.
FUSION=$HOME/.hub-fusion
hardcore(){ # hub hardcore [--no-assess] [--no-menu]
  local _assess _menu a; _assess=1; _menu=1
  for a in "$@"; do case "$a" in --full) HUB_FULL=1;; --no-assess) _assess=0;; --no-menu) _menu=0;; esac; done
  ensure_state; : > "$FUSION.tmp" 2>/dev/null; HUB_BLE_ASSESS_SUPPRESS=1
  step 1 8 "Mode detect (Wi-Fi on/off)"
  wifi_info=$(termux-wifi-connectioninfo 2>/dev/null || true)
  ssid=$(jfield "$wifi_info" ssid); myip=$(jfield "$wifi_info" ip)
  if [ -n "$myip" ] && [ "$myip" != "0.0.0.0" ]; then ok "Wi-Fi ON ssid=$ssid ip=$myip"
  else warn "Wi-Fi OFF/unassociated - OFF-Wi-Fi mode: cellular + Tailscale + BLE/cell + verde tailnet"; fi
  step 2 8 "Wi-Fi scan BSSID/RSSI/channel (Termux:API)"
  if command -v termux-wifi-scaninfo >/dev/null; then
    if [ "${HUB_FULL:-0}" = 1 ]; then timeout 20 termux-wifi-scaninfo 2>/dev/null | grep -E '"ssid"|"bssid"|"rssi"' | head -60; else say "  wifi scan: $(timeout 20 termux-wifi-scaninfo 2>/dev/null | grep -c '"ssid"') APs (detail in digest; --full for raw)"; fi
  else warn "termux-wifi-scaninfo missing - pkg install termux-api + Termux:API app; SecMon OSINT Map has Wi-Fi scan"; fi
  step 3 8 "BLE + cell sensors (SecMon RF live: BLE/Wi-Fi/cell/NFC)"
  if hub_rf 8 2 --no-assess; then ok "SecMon RF fresh (BLE/Wi-Fi/cell/NFC imported)"
  elif secmon_ble_import 8; then ok "SecMon BLE fresh (RF unavailable)"
  elif command -v termux-bluetooth-scaninfo >/dev/null; then timeout 15 termux-bluetooth-scaninfo 2>/dev/null | head -40
  else warn "BLE scaninfo unavailable in Termux:API build - SecMon BLE scan covers it"; fi
  if command -v termux-telephony-cellinfo >/dev/null; then timeout 15 termux-telephony-cellinfo 2>/dev/null | grep -E '"registered"|"dbm"' | head -6
  else warn "cellinfo missing - SecMon Cell covers serving/neighbours"; fi
  step 4 8 "LAN ARP/nmap/DHCP (own subnet $SUBNET)"
  [ "${HUB_FULL:-0}" = 1 ] && { ip route 2>/dev/null | head -5; ip neigh 2>/dev/null | head -30; } || say "  neighbours: $(ip neigh 2>/dev/null | wc -l)"
  getprop 2>/dev/null | grep -iE 'dhcp.*(gateway|dns|ipaddress)' | head -10
  if command -v nmap >/dev/null && [ -n "$myip" ] && [ "$myip" != "0.0.0.0" ]; then
    raw=$(timeout 90 nmap -sn "$SUBNET" 2>/dev/null)
    [ "${HUB_FULL:-0}" = 1 ] && printf '%s\n' "$raw" | grep -E 'Nmap scan report|MAC Address' | head -60 || say "  LAN hosts: $(printf '%s\n' "$raw" | grep -c 'Nmap scan report') (detail in digest/shape)"
    printf '%s\n' "$raw" | grep -oE '([0-9]{1,3}\.){3}[0-9]{1,3}' | sort -u | while read -r ip; do echo "$ip LAN" >> "$FUSION.tmp"; done
  else warn "LAN sweep skipped (off-Wi-Fi or nmap missing: pkg install nmap)"; fi
  step 5 8 "mDNS + SSDP/UPnP"
  if command -v avahi-browse >/dev/null; then timeout 8 avahi-browse -art 2>/dev/null | head -30
  else warn "mDNS: pkg install avahi (SecMon mDNS covers in-app)"; fi
  if command -v python3 >/dev/null; then
    timeout 10 python3 - <<'PYEOF' 2>/dev/null | head -30
import socket
m=b"M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ssdp:all\r\n\r\n"
s=socket.socket(socket.AF_INET,socket.SOCK_DGRAM); s.settimeout(3)
s.sendto(m,("239.255.255.250",1900)); seen=set()
try:
 while True:
  d,a=s.recvfrom(2048)
  if a[0] in seen: continue
  seen.add(a[0]); srv=[l for l in d.decode(errors="ignore").splitlines() if l.lower().startswith("server:")]
  print(a[0],"SSDP",srv[0][7:].strip() if srv else "UPnP")
except Exception: pass
PYEOF
  else warn "SSDP needs python3: pkg install python"; fi
  step 6 8 "Tailscale + verde node Wi-Fi + TV vantage"
  if command -v tailscale >/dev/null; then timeout 10 tailscale status 2>/dev/null | head -20
  else say "  verde tailnet $VERDE_TS · Samsung 100.68.211.98 (CLI optional)"; fi
  if detect_verde; then ok "$(compact_health) via $HOST"
    echo "$HOST VERDE" >> "$FUSION.tmp"
    if [ -n "${NODE_TOKEN:-}" ]; then vs=$(http_get "$HOST" /status 8)
      say "     verde wifi_count=$(jfield "$vs" wifi_count) bssids_seen=$(jfield "$vs" bssids_seen_total) battery=$(jfield "$vs" battery_pct)%"
    fi
  else warn "verde down LAN+tailnet"; fi
  ping -c2 -W2 "$TV" >/dev/null 2>&1 && { ok "TV $TV reachable (vantage)"; echo "$TV TV" >> "$FUSION.tmp"; } || warn "TV $TV unreachable"
  port_open "$TV" 5555 && warn "TV ADB 5555 listed/open - read-only vantage only, turn USB debugging OFF when done" || ok "TV ADB closed"
  step 7 8 "GPS stationary"
  if command -v termux-location >/dev/null; then timeout 20 termux-location -p gps -r once 2>/dev/null | grep -E '"latitude"|"longitude"|"accuracy"|"provider"' | head -6
  else warn "termux-location missing - SecMon map GPS covers it"; fi
  step 8 8 "Fusion device cards + new/unknown alerts"
  sort -u "$FUSION.tmp" > "$FUSION" 2>/dev/null; rm -f "$FUSION.tmp"
  new=0; total=0
  for ip in $(awk '{print $1}' "$FUSION" 2>/dev/null | sort -u); do
    total=$((total+1)); sensors=$(awk -v i="$ip" '$1==i{print $2}' "$FUSION" | sort -u | tr '\n' '+' | sed 's/+$//')
    n=$(awk -v i="$ip" '$1==i{print $2}' "$FUSION" | sort -u | wc -l); conf=$((60 + (n-1)*15)); [ "$conf" -gt 99 ] && conf=99
    card "$ip" "" "confidence ${conf}% sensors $sensors"
    if ! grep -qx "$ip" "$SEEN" 2>/dev/null; then
      [ "$(identify "$ip")" = unknown ] && { new=$((new+1)); warn "NEW unknown $ip conf ${conf}% - approve if mine: hub approve $ip"
        command -v termux-notification >/dev/null && termux-notification -t "HUB new device" -c "$ip unknown conf ${conf}%" 2>/dev/null; log "NEW-DEVICE $ip hardcore"; }
      echo "$ip" >> "$SEEN"; fi
  done
  ok "Hardcore discovery done: $total fused devices, $new new unknown. Approved/mine still listed here + Pentest, hidden OSINT only."
  log "hardcore done total=$total new=$new"
  HUB_BLE_ASSESS_SUPPRESS=0
  [ "$_assess" = 1 ] && signal_assess_condensed force "$_menu"
}

# ---- v1.8.0 investigation query system (Flagship Query Standard v1) ----
hub_investigate(){ # delegate to hub-investigate (case stays open, checklist exhausted, evidence/close)
  if [ -f ~/bin/hub-investigate ]; then bash ~/bin/hub-investigate "$@";
  elif [ -f ~/downloads/hub-investigate.sh ]; then bash ~/downloads/hub-investigate.sh "$@";
  else fail "investigation system not installed" "download hub-investigate.sh then: bash ~/downloads/hub-investigate.sh --install"; return 1; fi
}
# ---- v1.9.0 network-shape algorithm (Bayesian, industry priors + intel) ----
# In-house inference: P(role | evidence) ∝ P(role) x Π P(evidence | role).
# Priors/likelihoods are curated from public industry basis: IEEE OUI vendor
# registry, IANA service-name/port registry, UPnP/SSDP + DNS-SD (mDNS)
# service types, and the standard home-LAN shape (one gateway/DHCP server,
# 1-3 mesh extenders, entertainment cluster, randomized-MAC phones, IoT).
# Evidence fused from Termux (nmap/ARP/SSDP/mDNS/TTL/hostname), verde node
# (Wi-Fi/battery/compute), SecMon (BLE import/bridge), hub history/approved.
# Corrections learned locally: hub shape learn <ip> <role>.
SHAPE_LEARNED=$HOME/.hub-shape-learned; SHAPE_HISTORY=$HOME/.hub-shape-history
shape_priors(){
  say "${MINT}== Network-shape priors (public industry basis) ==${OFF}"
  say " Basis: IEEE OUI registry (vendor from MAC) · IANA ports/services ·"
  say " UPnP/SSDP + DNS-SD/mDNS device/service types · standard home topology:"
  say " 1 gateway (.1, DHCP+DNS) → 1-3 mesh extenders/APs → entertainment"
  say " (TV/streamer Cast/Roku), personal (phones, randomized MAC), shared"
  say " (NAS/printer), IoT/smart-home, camera, server-node (allowlisted)."
  say " Security shape: TV/IoT untrusted segment, admin LAN-only, UPnP OFF,"
  say " ADB closed, server reachable Samsung+Tailscale only."
  say " Priors are curated typical values from those public sources (offline,"
  say " no download); your corrections (hub shape learn) retune them locally."
  say " Roles: gateway extender smart-tv streaming phone computer nas camera"
  say "        printer iot server unknown"
}
shape_learn(){ ip=${1:-}; role=${2:-}
  [ -n "$ip" ] && [ -n "$role" ] || { fail "usage hub shape learn <ip> <role>" "roles: gateway extender smart-tv streaming phone computer nas camera printer iot server unknown"; return 1; }
  case "$role" in gateway|extender|smart-tv|streaming|phone|computer|nas|camera|printer|iot|server|unknown) ;;
    *) fail "unknown role: $role" "hub shape priors lists roles"; return 1;; esac
  ensure_state; touch "$SHAPE_LEARNED" 2>/dev/null
  printf '%s %s %s\n' "$ip" "$role" "$(date '+%F')" >> "$SHAPE_LEARNED"
  ok "learned $ip = $role (boosts this device + role prior on next hub shape)"
  log "shape learn $ip $role"; }
shape_gather(){ # -> TSV evidence file path on stdout: ip mac host ttl ports ssdp label approved
  ev=$(mktemp "${TMPDIR:-/tmp}/hub-shape.XXXXXX") || return 1
  step 1 5 "Shape: LAN hosts + MACs (own subnet $SUBNET)" >&2
  raw=""
  if command -v nmap >/dev/null; then raw=$(timeout 90 nmap -sn "$SUBNET" 2>/dev/null); fi
  hosts=$(printf '%s\n' "$raw" | awk '/^Nmap scan report for/{ip=$NF; gsub(/[()]/,"",ip); cur=ip; print cur"\t"} /^MAC Address:/{print cur"\t"$3}' )
  ips=$(printf '%s\n' "$hosts" | cut -f1 | sort -u)
  # neighbour table supplements (ARP cache, verde/TV vantage history)
  neigh=$(ip neigh 2>/dev/null | grep -oE '^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+.*' )
  for ip in $(printf '%s\n' "$neigh" | awk '{print $1}'); do
    case " $ips " in *" $ip "*) ;; *) case "$ip" in 192.168.*|10.*|172.1[6-9].*|172.2[0-9].*|172.3[01].*) ips="$ips $ip";; esac;; esac
  done
  # known anchors always considered (may be asleep/standby)
  for ip in "$ROUTER" "$TV" "$VERDE_LAN" "$SAMSUNG_LAN"; do case " $ips " in *" $ip "*) ;; *) ips="$ips $ip";; esac; done
  ips=$(printf '%s\n' $ips | sort -u -t. -k1,1n -k2,2n -k3,3n -k4,4n)
  step 2 5 "Shape: SSDP/UPnP identities" >&2
  ssdp_file=$(mktemp "${TMPDIR:-/tmp}/hub-ssdp.XXXXXX")
  if [ -n "${HUB_SHAPE_SSDP_FILE:-}" ] && [ -f "$HUB_SHAPE_SSDP_FILE" ]; then cp "$HUB_SHAPE_SSDP_FILE" "$ssdp_file"
  elif command -v python3 >/dev/null; then
    timeout 8 python3 - >"$ssdp_file" 2>/dev/null <<'PYEOF' || true
import socket
msg = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n"
       "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ssdp:all\r\n\r\n").encode()
s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.settimeout(3)
try: s.sendto(msg, ("239.255.255.250", 1900))
except Exception: pass
seen = {}
try:
    while True:
        data, addr = s.recvfrom(4096)
        srv = ""
        for line in data.decode(errors="ignore").splitlines():
            if line.lower().startswith("server:"): srv = line.split(":",1)[1].strip()
        if srv: seen[addr[0]] = srv
except Exception: pass
for ip, srv in seen.items(): print(ip + "\t" + srv)
PYEOF
  fi
  step 3 5 "Shape: open ports (IANA service set, own LAN)" >&2
  portmap=$(mktemp "${TMPDIR:-/tmp}/hub-ports.XXXXXX")
  SHAPE_PORTS=21,22,23,53,80,139,443,445,554,631,1900,3389,5000,5353,5555,5900,8008,8009,8022,8060,8080,8443,8787,9100,62078
  if command -v nmap >/dev/null; then
    # shellcheck disable=SC2086
    timeout 120 nmap -Pn -T4 --max-retries 1 --host-timeout 20s -p "$SHAPE_PORTS" $ips 2>/dev/null | awk '
      /^Nmap scan report for/{ip=$NF; gsub(/[()]/,"",ip); cur=ip}
      /^[0-9]+\/tcp +open/{split($1,a,"/"); print cur"\t"a[1]}' > "$portmap"
  else
    for ip in $ips; do for p in $(printf '%s' "$SHAPE_PORTS" | tr ',' ' '); do
      port_open "$ip" "$p" 1 && printf '%s\t%s\n' "$ip" "$p" >> "$portmap"; done; done
  fi
  step 4 5 "Shape: hostname/TTL/vendor + hub history" >&2
  for ip in $ips; do
    mac=$(printf '%s\n' "$hosts" | awk -F'\t' -v i="$ip" '$1==i && $2!=""{print $2; exit}')
    [ -z "$mac" ] && mac=$(printf '%s\n' "$neigh" | grep -w "$ip" | grep -oE '([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}' | head -1)
    host=$(timeout 3 getent hosts "$ip" 2>/dev/null | awk '{print $2}' | head -1)
    ttl=$(ping -c1 -W2 "$ip" 2>/dev/null | sed -n 's/.*ttl=\([0-9]*\).*/\1/p' | head -1)
    ports=$(awk -F'\t' -v i="$ip" '$1==i{printf "%s ", $2}' "$portmap")
    ssdp=$(awk -F'\t' -v i="$ip" '$1==i{print $2; exit}' "$ssdp_file")
    appr=no; [ -f "$APPROVED" ] && grep -qx "$ip" "$APPROVED" 2>/dev/null && appr=yes
    printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$ip" "${mac:-}" "${host:-}" "${ttl:-}" "${ports:-}" "${ssdp:-}" "$(identify "$ip")" "$appr" >> "$ev"
  done
  rm -f "$ssdp_file" "$portmap"
  echo "$ev"
}
shape_engine(){ # evidence-tsv -> ranked guesses + topology (python Bayesian)
  command -v python3 >/dev/null || { fail "python3 missing for shape engine" "pkg install python"; return 1; }
  HUB_SHAPE_EV="$1" HUB_SHAPE_LEARNED="$SHAPE_LEARNED" HUB_SHAPE_HISTORY="$SHAPE_HISTORY" \
  HUB_ANCHORS="$ROUTER gateway $TV smart-tv $VERDE_LAN server $SAMSUNG_LAN phone" python3 - <<'PYEOF'
import math, os, time
from collections import Counter, defaultdict
ROLES = ["gateway","extender","smart-tv","streaming","phone","computer","nas",
         "camera","printer","iot","server","unknown"]
# Industry/home-topology priors: typical share of roles on a home LAN.
PRIOR = {"gateway":.04,"extender":.10,"smart-tv":.07,"streaming":.08,"phone":.20,
         "computer":.10,"nas":.04,"camera":.05,"printer":.03,"iot":.16,
         "server":.03,"unknown":.10}
SEGMENT = {"gateway":"edge (WAN boundary)","extender":"mesh backhaul",
  "smart-tv":"entertainment","streaming":"entertainment","phone":"personal",
  "computer":"workstation","nas":"shared services","camera":"surveillance",
  "printer":"shared services","iot":"IoT (untrusted)","server":"server segment",
  "unknown":"unplaced"}
# IANA port -> role likelihood multipliers (strong service fingerprints).
PORT_W = {53:{"gateway":6,"extender":5},1900:{"gateway":3,"extender":3,"streaming":2,"smart-tv":2,"iot":2},
 8008:{"smart-tv":8,"streaming":6},8009:{"smart-tv":8,"streaming":6},8060:{"streaming":30},
 554:{"camera":25},9100:{"printer":30},631:{"printer":15},445:{"nas":10,"computer":6},
 139:{"computer":6,"nas":5},3389:{"computer":15},5900:{"computer":10,"server":4},
 22:{"server":6,"computer":5,"nas":4},8022:{"server":10,"phone":3},
 8022:{"server":20},8080:{"server":15},8787:{"server":8},5555:{"phone":6,"smart-tv":5,"streaming":4},
 62078:{"phone":20},5353:{"iot":3,"smart-tv":3,"streaming":3,"phone":2},
 80:{"gateway":2,"extender":2,"camera":2,"printer":2,"iot":2},
 443:{"gateway":2,"extender":2,"nas":2},8080:{"camera":3,"iot":3,"nas":2},
 8443:{"gateway":2,"nas":2,"server":2},5000:{"nas":6,"iot":3},23:{"iot":4,"camera":3},
 21:{"nas":4,"camera":3}}
# SSDP/mDNS/hostname keyword fingerprints (UPnP + DNS-SD device types).
KEY_W = [("roku",{"streaming":40}),("chromecast",{"streaming":25,"smart-tv":8}),
 ("eero",{"extender":25,"gateway":8}),("mesh",{"extender":10}),
 ("router",{"gateway":15}),("gateway",{"gateway":12}),("bravia",{"smart-tv":25}),
 ("smarttv",{"smart-tv":25}),("android tv",{"smart-tv":25}),("tv",{"smart-tv":5}),
 ("iphone",{"phone":25}),("galaxy",{"phone":20}),("pixel",{"phone":20}),
 ("synology",{"nas":30}),("qnap",{"nas":30}),("nas",{"nas":10}),
 ("camera",{"camera":20}),("ipcam",{"camera":25}),("printer",{"printer":25}),
 ("hue",{"iot":20}),("sonos",{"iot":15}),("nest",{"iot":15}),
 ("echo",{"iot":15}),("alexa",{"iot":15}),("verde",{"server":30})]
# IEEE OUI vendor -> role lean (curated subset, same table family as hub).
OUI_W = {"eero":("extender",8),"roku":("streaming",15),"samsung":("phone",5),
 "apple":("phone",8),"sonos":("iot",12),"synology":("nas",15),"ubiquiti":("extender",10),
 "netgear":("gateway",6),"tp-link":("gateway",5),"nest":("iot",10),"philips":("iot",10),
 "amazon":("iot",6),"google":("iot",5),"raspberry":("server",6)}
def vendor_of(mac):
    oui = mac.lower()[:8]
    table = {"00:1d:d8":"eero","d8:50:e6":"eero","24:6f:28":"eero","5c:aa:fd":"roku",
     "b8:ee:7b":"roku","d4:6d:6d":"roku","5c:3c:27":"samsung","78:bd:bc":"samsung",
     "cc:07:ab":"samsung","48:b0:2d":"samsung","b0:be:76":"apple","8c:85:90":"apple",
     "3c:22:fb":"apple","8c:3b:ad":"sonos","00:0e:58":"sonos","00:24:32":"synology",
     "00:1c:c0":"ubiquiti","e0:63:da":"ubiquiti","00:0f:b5":"netgear","00:18:39":"netgear",
     "00:1f:33":"tp-link","18:b4:30":"nest","00:17:88":"philips","44:65:0d":"amazon",
     "00:1a:11":"google","dc:a6:32":"raspberry","b8:27:eb":"raspberry"}
    return table.get(oui, "")
anchors = {}
parts = os.environ.get("HUB_ANCHORS","").split()
for i in range(0, len(parts)-1, 2): anchors[parts[i]] = parts[i+1]
learned_ip, learned_role = {}, Counter()
try:
    for line in open(os.environ["HUB_SHAPE_LEARNED"]):
        f = line.split()
        if len(f) >= 2 and f[1] in ROLES:
            learned_ip[f[0]] = f[1]; learned_role[f[1]] += 1
except Exception: pass
rows = []
for line in open(os.environ["HUB_SHAPE_EV"]):
    f = line.rstrip("\n").split("\t")
    while len(f) < 8: f.append("")
    rows.append(f)
results = []
for ip, mac, host, ttl, ports_s, ssdp, label, appr in rows:
    ports = [int(p) for p in ports_s.split() if p.isdigit()]
    score = {r: math.log(PRIOR[r]) + 0.15*learned_role.get(r,0) for r in ROLES}
    why = defaultdict(list)
    def bump(role, mult, reason):
        if mult > 1: score[role] += math.log(mult); why[role].append(reason)
    last = int(ip.split(".")[-1]) if ip.count(".") == 3 else 0
    # IP-position prior: standard addressing shape.
    if last == 1: bump("gateway", 40, "IP .1 = standard gateway address")
    elif last <= 30: bump("extender",2,"low/static IP = infrastructure"); bump("server",2,"low/static IP"); bump("smart-tv",1.6,"low/static IP")
    elif last >= 100: bump("phone",1.8,"DHCP-pool IP = client"); bump("iot",1.8,"DHCP-pool IP = client/IoT"); bump("streaming",1.5,"DHCP-pool IP")
    for p in ports:
        for role, m in PORT_W.get(p, {}).items(): bump(role, m, "port %d open (IANA service)" % p)
    text = (host + " " + ssdp + " " + label).lower()
    for kw, weights in KEY_W:
        if kw in text:
            for role, m in weights.items(): bump(role, m, "identity text '%s'" % kw)
    vend = vendor_of(mac)
    if vend and vend in OUI_W:
        role, m = OUI_W[vend]; bump(role, m, "IEEE OUI vendor %s" % vend)
    if mac and mac[1] in "26ae":  # locally-administered = randomized MAC
        bump("phone", 3, "randomized MAC (modern phone privacy)")
    try:
        t = int(ttl)
        if t <= 64: bump("phone",1.4,"TTL<=64 Linux/Android"); bump("iot",1.4,"TTL<=64"); bump("streaming",1.3,"TTL<=64")
        elif t <= 128: bump("computer",4,"TTL<=128 Windows-like")
        else: bump("gateway",3,"TTL>128 network device"); bump("extender",2,"TTL>128")
    except Exception: pass
    if appr == "yes": score["unknown"] -= 2.0; why["unknown"].append("approved/mine (not unknown)")
    if ip in anchors: bump(anchors[ip], 200, "known anchor device (yours)")
    if ip in learned_ip: bump(learned_ip[ip], 60, "your correction (learned)")
    # tempering: evidence is correlated (ports+SSDP+OUI), scale log-scores
    score = {r: score[r]/2.5 for r in ROLES}
    mx = max(score.values()); exps = {r: math.exp(score[r]-mx) for r in ROLES}
    tot = sum(exps.values()); post = {r: exps[r]/tot for r in ROLES}
    ranked = sorted(ROLES, key=lambda r: -post[r])
    results.append((ip, mac, host, ports, ranked, post, why, label))
order = {"gateway":0,"extender":1,"server":2,"smart-tv":3,"streaming":4,"camera":5,
         "nas":6,"printer":7,"computer":8,"phone":9,"iot":10,"unknown":11}
results.sort(key=lambda x: (order[x[4][0]], -x[5][x[4][0]]))
print("== Ranked device/role/position guesses (Bayesian posterior) ==")
for ip, mac, host, ports, ranked, post, why, label in results:
    top = ranked[0]
    alts = "  ".join("%s %d%%" % (r, round(post[r]*100)) for r in ranked[1:3] if post[r] >= .03)
    print("┌─ %s  likely %s %d%%  position: %s" % (ip, top, round(post[top]*100), SEGMENT[top]))
    print("│  label: %s  host: %s  MAC: %s  ports: %s" % (label, host or "?", mac or "?",
          " ".join(map(str,ports)) or "none"))
    if alts: print("│  alternatives: " + alts)
    ev = why.get(top, [])[:4]
    if ev: print("│  evidence: " + "; ".join(ev))
    if top == "unknown" or post[top] < .45:
        print("│  !! low confidence - investigate: hub investigate start %s | correct: hub shape learn %s <role>" % (ip, ip))
    print("└─ drill: hub info %s" % ip)
counts = Counter(r[4][0] for r in results)
print("")
print("== Likely network shape (topology) ==")
print(" Internet")
for role in ["gateway","extender","server","smart-tv","streaming","camera","nas","printer","computer","phone","iot","unknown"]:
    members = [r[0] for r in results if r[4][0] == role]
    if members:
        print("  └─ %-9s x%-2d [%s] %s" % (role, len(members), SEGMENT[role], ", ".join(members)))
print(" shape counts: " + " ".join("%s=%d" % (r, counts[r]) for r in ROLES if counts[r]))
print("")
print("== Shape anomalies / security architecture ==")
gw = [r[0] for r in results if r[4][0] == "gateway" and r[5]["gateway"] > .5]
if len(gw) > 1: print(" !! WARNING !! %d gateway-like devices %s - rogue router/DHCP? investigate" % (len(gw), gw))
elif not gw: print(" !! WARNING !! no confident gateway found - check .1 / scan scope")
else: print(" OK single gateway shape: " + gw[0])
ext = counts.get("extender",0)
print(" mesh extenders likely: %d (standard home shape 1-3)%s" % (ext, " - verify each is yours" if ext > 3 else ""))
adb = [r[0] for r in results if 5555 in r[3]]
if adb: print(" !!! CRITICAL !!! ADB 5555 open on %s - debugging OFF" % ", ".join(adb))
unk = [r[0] for r in results if r[4][0] == "unknown"]
if unk: print(" !! WARNING !! unplaced/unknown: %s - identify, approve if yours, else isolate" % ", ".join(unk))
print(" segmentation advice: TV/IoT untrusted, camera/server LAN+Tailscale only,")
print(" admin pages LAN-only, UPnP OFF, guest Wi-Fi for visitors/IoT if available.")
try:
    with open(os.environ["HUB_SHAPE_HISTORY"], "a") as fh:
        fh.write("%d %s\n" % (int(time.time()),
            " ".join("%s=%s:%d" % (r[0], r[4][0], round(r[5][r[4][0]]*100)) for r in results)))
except Exception: pass
PYEOF
}
hub_shape(){ # [priors|learn <ip> <role>|history] default: scan + infer
  ensure_state; touch "$SHAPE_LEARNED" "$SHAPE_HISTORY" 2>/dev/null
  case "${1:-}" in
    priors|basis) shape_priors; return 0;;
    learn) shift; shape_learn "$@"; return $?;;
    history) tail -10 "$SHAPE_HISTORY" 2>/dev/null || say "(no shape history yet)"; return 0;;
  esac
  say "${MINT}╔══════════════════════════════════════════════╗${OFF}"
  say "${MINT}║ NETWORK SHAPE v$VERSION  Bayesian inference   ║${OFF}"
  say "${MINT}╚══════════════════════════════════════════════╝${OFF}"
  if [ "${HUB_SHAPE_SELFTEST:-}" = 1 ]; then
    ev=$(mktemp "${TMPDIR:-/tmp}/hub-shape-test.XXXXXX")
    printf '%s\n' \
      "192.168.4.1	00:1d:d8:00:00:01	eero	255	53 80 443 1900	eeroOS UPnP eero	router/gateway (mine)	yes" \
      "192.168.4.159	00:1d:d8:00:00:02	eero-node	255	53 1900	eeroOS UPnP eero	extender/AP candidate (verify)	no" \
      "192.168.4.161	5c:aa:fd:00:00:03	roku	64	1900 8060	Roku/16.0.4 UPnP Roku	unknown	no" \
      "192.168.4.23	aa:bb:cc:00:00:04	beyondtv	64	8008 8009 8443	Linux Chromecast	BeyondTV5 TV (mine, untrusted)	yes" \
      "192.168.4.26	ae:7f:b2:00:00:05	verde	64	8022 8080		verde ssh/web (mine)	yes" \
      "192.168.4.28	5c:3c:27:00:00:06	galaxy-a42	64	62078		Samsung Galaxy A42 (mine)	yes" \
      "192.168.4.170	00:17:88:00:00:07	hue-bridge	64	80 5353	Philips hue	unknown	no" > "$ev"
    shape_engine "$ev"; rc=$?; rm -f "$ev"; return $rc
  fi
  ev=$(shape_gather) || { fail "evidence gather failed" "check Wi-Fi/subnet, pkg install nmap python"; return 1; }
  step 5 5 "Shape: Bayesian inference (priors x evidence) + topology"
  if detect_verde >/dev/null 2>&1; then
    vs=""; [ -n "${NODE_TOKEN:-}" ] && vs=$(http_get "$HOST" /status 6)
    [ -n "$vs" ] && say " compute sources: verde node wifi_count=$(jfield "$vs" wifi_count) battery=$(jfield "$vs" battery_pct)% (server vantage) + Termux LAN + SecMon BLE import"
  else warn "verde source down - inference on Termux+SecMon evidence only"; fi
  port_open "$BRIDGE_HOST" "$BRIDGE_PORT" 2 && say " SecMon Bridge up (BLE/sensor fusion source)" || warn "SecMon Bridge down - BLE evidence stale/absent, Bridge ON for full fusion"
  shape_engine "$ev"; rc=$?; rm -f "$ev"
  log "shape done rc=$rc"
  say "Correct a guess: hub shape learn <ip> <role>   Basis: hub shape priors"
  return $rc
}
# ---- v2.4.0 solar-system chart UI: macro planets / micro moons ----
# hub orbit [planet] [--html [path]] [--open] [--keys 1,+,b,q] [--json]
# Planets: BLE WiFi Cell LAN NFC Verde TV SecMon. Moons = devices/signals.
# Navigate: number=pick planet/moon  +=expand  -=shrink  b=back  h=HTML  r=refresh  q=quit
hub_orbit(){
  command -v python3 >/dev/null || { fail "python3 missing" "pkg install python"; return 1; }
  ensure_state
  HUB_ORBIT_ARGS="$*" HUB_ORBIT_TTY=$([ -t 0 ] && echo 1 || echo 0) \
  VERDE_LAN=$VERDE_LAN VERDE_TS=$VERDE_TS TV_IP=$TV ROUTER_IP=$ROUTER SAMSUNG_IP=$SAMSUNG_LAN \
  APPROVED_FILE=$APPROVED SEEN_FILE=$SEEN DOWNLOADS_DIR=$DOWNLOADS \
  python3 -u /dev/fd/3 3<<'ORBITPY'
import html, json, math, os, re, sys, time
HOME=os.path.expanduser('~'); ARGS=os.environ.get('HUB_ORBIT_ARGS','').split()
def load(p):
    try: return json.load(open(p))
    except Exception: return None
def lines(p):
    try: return [l.strip() for l in open(p) if l.strip()]
    except Exception: return []
def build():
    snaps=[]
    for l in lines(HOME+'/.hub-rf.jsonl'):
        try:
            d=json.loads(l)
            if isinstance(d,dict) and ('ble' in d or 'wifi' in d): snaps.append(d)
        except Exception: pass
    latest=snaps[-1] if snaps else {}
    ble=latest.get('ble') or (load(HOME+'/.hub-ble.json') or {}).get('devices') or []
    wifi=latest.get('wifi') or []; cell=latest.get('cell') or []; nfc=latest.get('nfc') or {}
    approved={l.lower() for l in lines(os.environ.get('APPROVED_FILE',''))}
    intel=[]
    try:
        for fn in sorted(os.listdir(HOME+'/.hub-intel')):
            if fn.endswith('.txt'):
                t=open(HOME+'/.hub-intel/'+fn,errors='ignore').read()
                r=re.search(r'risk\s+(\d+)/100',t); c=re.search(r'(?:ID-conf|conf)[ =]*(\d+)%',t)
                ty=re.search(r'type=([^\s]+)',t)
                intel.append((fn[:-4],int(r.group(1)) if r else 0,int(c.group(1)) if c else 0,ty.group(1) if ty else 'device'))
    except Exception: pass
    seen=lines(os.environ.get('SEEN_FILE',''))
    def moon(name,mid,detail,sev=2,metric=''):
        return {'name':str(name or '?'),'id':str(mid or '?'),'detail':str(detail),'sev':sev,'metric':str(metric)}
    def ble_sev(d):
        if str(d.get('address','')).lower() in approved or d.get('bonded'): return 3
        k=str(d.get('kind') or '')
        if 'HID' in k or 'tracker' in k: return 0
        if d.get('connectable') and (d.get('rssi') or -999)>=-60: return 1
        return 2
    P=[]
    P.append({'key':'ble','name':'BLE','glyph':'◉','color':'magenta','hex':'#ff4dff','orbit':1,
      'moons':[moon(d.get('name'),d.get('address'),"%s %sdBm kind=%s svc=%s mfr=%s bonded=%s connectable=%s"%(
        d.get('address'),d.get('rssi'),d.get('kind','BLE'),','.join(map(str,d.get('services') or [])) or '-',
        d.get('manufacturer','-'),bool(d.get('bonded')),bool(d.get('connectable'))),ble_sev(d),"%sdBm"%d.get('rssi'))
        for d in sorted(ble,key=lambda x:(ble_sev(x),-(x.get('rssi') or -999)))]})
    def wsec(caps):
        c=str(caps or '').upper()
        return 'WPA3' if 'WPA3' in c or 'SAE' in c else 'WPA2' if 'WPA2' in c else 'WEP' if 'WEP' in c else 'open?' if c else 'unknown'
    P.append({'key':'wifi','name':'WiFi','glyph':'◎','color':'blue','hex':'#4da6ff','orbit':2,
      'moons':[moon(w.get('ssid'),w.get('bssid'),"%s %sdBm ch%s %s caps=%s"%(w.get('bssid'),w.get('rssi'),
        w.get('channel'),wsec(w.get('caps')),w.get('caps','-')),
        0 if wsec(w.get('caps'))=='WEP' else 1 if wsec(w.get('caps'))=='open?' else 3,"%sdBm"%w.get('rssi'))
        for w in sorted(wifi,key=lambda x:-(x.get('rssi') or -999))]})
    P.append({'key':'cell','name':'Cell','glyph':'◐','color':'orange','hex':'#ff9933','orbit':3,
      'moons':[moon(('serving' if c.get('registered') else 'neighbour'),c.get('pci') or c.get('id') or i,
        "%s %sdBm pci=%s tac=%s mcc/mnc=%s/%s"%(c.get('type','lte'),c.get('dbm'),c.get('pci'),c.get('tac'),
        c.get('mcc'),c.get('mnc')),3 if c.get('registered') and (c.get('dbm') or -999)>=-110 else 1,"%sdBm"%c.get('dbm'))
        for i,c in enumerate(sorted(cell,key=lambda x:-(x.get('dbm') or -999)))]})
    lan=[moon(ip,ip,"type=%s risk %d/100 ID-conf %d%% drill: hub info %s"%(ty,r,c,ip),
        0 if r>=70 else 1 if r>=40 else 3,"risk %d"%r) for ip,r,c,ty in sorted(intel,key=lambda x:-x[1])]
    known={m['id'] for m in lan}
    for s in seen:
        ip=s.split()[0] if s.split() else s
        if ip not in known: lan.append(moon(ip,ip,'seen in discovery; drill: hub info '+ip,2,'seen'))
    P.append({'key':'lan','name':'LAN','glyph':'⬢','color':'white','hex':'#e8e8e8','orbit':4,'moons':lan})
    P.append({'key':'nfc','name':'NFC','glyph':'◍','color':'violet','hex':'#b388ff','orbit':5,
      'moons':[moon('NFC radio','nfc',"present=%s on=%s; tag reads need tap with SecMon foreground"%(
        bool(nfc.get('present')),bool(nfc.get('on'))),3 if nfc.get('on') else 2,'on' if nfc.get('on') else 'off')] if nfc else []})
    vl=os.environ.get('VERDE_LAN','192.168.4.26'); vt=os.environ.get('VERDE_TS','100.86.112.88')
    P.append({'key':'verde','name':'Verde','glyph':'●','color':'green','hex':'#33ff77','orbit':6,'moons':[
      moon('verde cam',vt,'cam via Tailscale SSH :8022 tunnel 127.0.0.1:18788; hub check',3,'cam-ssh'),
      moon('VerdeCam','camera','camera/compute via node; Portal live view',2,'cam'),
      moon('Verde Guard','guard','Samsung-only lock/unlock; hub lock|unlock|check',2,'guard'),
      moon('power','power','TV-USB 500mA cap; optimizer profile in dashboard',1,'power')]})
    tv=os.environ.get('TV_IP','192.168.4.23')
    P.append({'key':'tv','name':'TV','glyph':'▣','color':'yellow','hex':'#ffe14d','orbit':7,'moons':[
      moon('BeyondTV5',tv,'%s untrusted LAN; Cast/ADB listed only, debugging OFF steady state'%tv,1,'TV'),
      moon('TV receiver','8787','Samsung receiver :8787 title/source alerts',2,':8787'),
      moon('TV USB','usb','verde charging 500mA cap, reconnects = cable/port',1,'USB')]})
    P.append({'key':'secmon','name':'SecMon','glyph':'✦','color':'cyan','hex':'#33e6ff','orbit':8,'moons':[
      moon('Bridge','47821','127.0.0.1:47821 token-auth; Bridge ON in SecMon',3 if ble or wifi else 1,'bridge'),
      moon('BLE scanner','ble','feeds BLE planet via hub rf/ble',3 if ble else 1,str(len(ble))),
      moon('WiFi/cell/NFC','rf','feeds WiFi/Cell/NFC planets via hub rf',3 if wifi else 1,str(len(wifi))),
      moon('pentest/map','secmon','approved/mine hidden OSINT only, shown Pentest/LAN',2,'app')]})
    for p in P:
        sevs=[m['sev'] for m in p['moons']]
        p['verdict']='CRITICAL' if 0 in sevs else 'WARNING' if 1 in sevs or not sevs else 'OK'
        p['count']=len(p['moons'])
    return P
PLANETS=build()
SEV={0:'!!! CRITICAL !!!',1:'!! WARNING !!',2:'INFO',3:'OK'}
def find(key):
    key=(key or '').lower()
    for p in PLANETS:
        if key in (p['key'],p['name'].lower()): return p
    return None
def macro():
    print('╔══════════════════════════════════════════════════════════════╗')
    print('║ HUB ORBIT solar-system chart  ☀ SAMSUNG HUB (center)        ║')
    print('╚══════════════════════════════════════════════════════════════╝')
    print('COLORS: ● OK/approved ● WARN/unknown ● CRITICAL/fail ● BLE ● Wi-Fi ● cell ● NFC ● device')
    # orbit rings: inner -> outer, planet glyph + moons count
    for p in PLANETS:
        ring='·'*(p['orbit']*3)
        size='●' if p['count']>=10 else '◉' if p['count']>=4 else '○' if p['count'] else '·'
        print("  orbit %d %s %s %s %-7s moons=%-3d %s"%(p['orbit'],ring,size,p['glyph'],p['name'],p['count'],p['verdict']))
    print('MACRO planets (pick number/name):')
    for i,p in enumerate(PLANETS,1):
        top=p['moons'][0]['name'] if p['moons'] else 'no data - hub rf 30 / hub hardcore'
        print("  %d %s %-7s %-8s moons=%-3d top: %s"%(i,p['glyph'],p['name'],p['verdict'],p['count'],top))
    print('Navigate: <planet#> expand planet | + expand | - shrink | h HTML chart | r refresh | q quit')
def expand(p,limit=None):
    print('== PLANET %s %s %s moons=%d (micro view) =='%(p['glyph'],p['name'],p['verdict'],p['count']))
    if not p['moons']:
        print('  no moons/data yet. Fix: hub rf 30 (SecMon Bridge/BT/Location/Wi-Fi ON) or hub hardcore'); return
    for i,m in enumerate(p['moons'][:limit],1):
        print("  %d.%d %s %-28s %-12s %s"%(p['orbit'],i,SEV[m['sev']],m['name'][:28],m['metric'],m['id']))
    if limit and p['count']>limit: print('  … +%d more moons (+ expand all)'%(p['count']-limit))
    print('Pick moon number for detail | - shrink to macro | b back | h HTML | q quit')
def moon_detail(p,m):
    print('== MOON %s / %s %s =='%(p['name'],m['name'],SEV[m['sev']]))
    print('  id: %s'%m['id']); print('  metric: %s'%m['metric']); print('  detail: %s'%m['detail'])
    print('  next: hub assess device %s | hub info %s | approve if yours: hub approve %s'%(m['id'],m['id'],m['id']))
def write_html(path):
    data=json.dumps(PLANETS).replace('</','<\\/')
    doc='''<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>HUB Orbit solar-system chart</title><style>
body{background:#050807;color:#e8fff2;font-family:system-ui;margin:0;padding:12px}h1{font-size:20px;margin:4px 0}
button{background:#102018;color:#b6ffd2;border:1px solid #2a6;border-radius:999px;padding:8px 14px;margin:2px;font-size:15px}
#wrap{display:flex;flex-wrap:wrap;gap:12px}svg{background:radial-gradient(circle,#0a1a12,#050807);border:1px solid #1d4;border-radius:16px;max-width:96vw;height:auto}
#panel{flex:1;min-width:260px;background:#0a140e;border:1px solid #1d4;border-radius:16px;padding:12px}
.moon{cursor:pointer;padding:6px;border-bottom:1px solid #143}.crit{color:#ff5555}.warn{color:#ffe14d}.ok{color:#33ff77}.info{color:#33e6ff}
text{fill:#e8fff2;font-size:13px}.plabel{font-weight:700}</style></head><body>
<h1>☀ HUB ORBIT — solar-system signal chart</h1>
<div><button onclick="zoom(1.25)">+ Expand</button><button onclick="zoom(.8)">− Shrink</button>
<button onclick="selectPlanet(null)">Macro (all planets)</button><span id="crumb">macro</span></div>
<div id="wrap"><svg id="sky" viewBox="0 0 720 720" width="720" height="720"></svg><div id="panel"></div></div>
<script>const P=__DATA__;let scale=1,current=null;const sky=document.getElementById('sky'),panel=document.getElementById('panel');
const esc=s=>String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));const sevC=['#ff5555','#ffe14d','#33e6ff','#33ff77'],sevN=['CRITICAL','WARNING','INFO','OK'];
function el(n,a){const e=document.createElementNS('http://www.w3.org/2000/svg',n);for(const k in a)e.setAttribute(k,a[k]);return e}
function draw(){sky.innerHTML='';const g=el('g',{transform:`translate(360 360) scale(${scale})`});sky.appendChild(g);
 g.appendChild(el('circle',{r:34,fill:'#ffe14d'}));const t=el('text',{x:0,y:5,'text-anchor':'middle'});t.textContent='☀ HUB';g.appendChild(t);
 P.forEach((p,i)=>{const R=55+p.orbit*36;g.appendChild(el('circle',{r:R,fill:'none',stroke:p.hex,'stroke-opacity':.35}));
  const a=i/P.length*Math.PI*2-.6,x=Math.cos(a)*R,y=Math.sin(a)*R,r=13+Math.min(17,p.count);
  const c=el('circle',{cx:x,cy:y,r:r,fill:p.hex,stroke:current===p?'#fff':'none','stroke-width':3,style:'cursor:pointer'});
  c.onclick=()=>selectPlanet(p);g.appendChild(c);
  const tx=el('text',{x:x,y:y-r-5,'text-anchor':'middle',class:'plabel'});tx.textContent=p.name+' '+p.count;g.appendChild(tx);
  if(current===p){p.moons.slice(0,24).forEach((m,j)=>{const ma=j/Math.max(1,Math.min(24,p.moons.length))*Math.PI*2;
   const mx=x+Math.cos(ma)*(r+26),my=y+Math.sin(ma)*(r+26);
   const mc=el('circle',{cx:mx,cy:my,r:6,fill:sevC[m.sev],style:'cursor:pointer'});mc.onclick=()=>moon(p,m);g.appendChild(mc);});}});}
function selectPlanet(p){current=p;document.getElementById('crumb').textContent=p?('planet '+p.name):'macro';draw();
 panel.innerHTML=p?('<h2 style="color:'+p.hex+'">'+p.glyph+' '+p.name+' '+p.verdict+' moons='+p.count+'</h2>'+
  (p.moons.map((m,i)=>'<div class="moon" onclick="moon(P['+P.indexOf(p)+'],P['+P.indexOf(p)+'].moons['+i+'])"><b class="'+
   ['crit','warn','info','ok'][m.sev]+'">'+sevN[m.sev]+'</b> '+m.name+' <small>'+m.metric+' '+m.id+'</small></div>').join('')||'no data — hub rf 30'))
  :'<h2>Macro planets</h2>'+P.map(p=>'<div class="moon" onclick="selectPlanet(P['+P.indexOf(p)+'])"><b style="color:'+p.hex+'">'+p.glyph+' '+p.name+'</b> '+p.verdict+' moons='+p.count+'</div>').join('');}
function moon(p,m){panel.innerHTML='<h2>'+p.name+' / '+esc(m.name)+'</h2><p class="'+['crit','warn','info','ok'][m.sev]+'">'+sevN[m.sev]+'</p><p>id: '+m.id+'</p><p>'+m.detail+'</p><button onclick="selectPlanet(P['+P.indexOf(p)+'])">Back to planet</button>';}
function zoom(f){scale=Math.max(.35,Math.min(3,scale*f));draw();}
selectPlanet(null);</script></body></html>'''.replace('__DATA__',data)
    os.makedirs(os.path.dirname(path) or '.',exist_ok=True)
    open(path,'w').write(doc); return path
# ---- args / navigation ----
args=list(ARGS); html_path=None; want_html=False; want_open=False; keys=None; start=None; moon_id=None
i=0
while i<len(args):
    a=args[i]
    if a=='--html': want_html=True; html_path=args[i+1] if i+1<len(args) and not args[i+1].startswith('-') else None; i+=2 if html_path else 1; continue
    if a=='--open': want_html=True; want_open=True
    elif a=='--keys': keys=args[i+1] if i+1<len(args) else ''; i+=1
    elif a=='--json': print(json.dumps(PLANETS)); sys.exit(0)
    elif a=='--moon': moon_id=args[i+1] if i+1<len(args) else ''; i+=1
    elif not a.startswith('-'): start=a
    i+=1
if want_html:
    path=html_path or os.path.join(os.environ.get('DOWNLOADS_DIR',HOME+'/downloads'),'hub-orbit.html')
    write_html(path); print('OK HTML solar-system chart: '+path)
    print('Open in browser: tap file in Downloads, or: hub orbit --open')
    if want_open: os.system("termux-open '%s' >/dev/null 2>&1 || xdg-open '%s' >/dev/null 2>&1"% (path,path))
    if not start and not keys: sys.exit(0)
cur=find(start) if start else None
if start and not cur:
    print('FAIL unknown planet '+start+' - pick: '+' '.join(p['key'] for p in PLANETS)); sys.exit(2)
zoom=1 if cur else 0
def render():
    if zoom==0 or not cur: macro()
    elif zoom==1: expand(cur,limit=12)
    else: expand(cur)
render()
if moon_id and cur:
    m=next((x for x in cur['moons'] if x['id'].lower()==moon_id.lower() or x['name'].lower()==moon_id.lower()),None)
    if m: moon_detail(cur,m)
    else: print('WARN moon not found: '+moon_id)
# interactive keyboard/menu (TTY) or scripted --keys for mock/navigation
seq=[]
if keys is not None: seq=[k.strip() for k in keys.split(',') if k.strip()!='']
elif os.environ.get('HUB_ORBIT_TTY')=='1':
    seq=None
else: seq=[]
def handle(k):
    global cur,zoom,PLANETS
    k=k.strip().lower()
    if k in ('q','quit','0') and zoom==0: return False
    if k=='q': return False
    if k in ('b','back','macro'): cur=None; zoom=0; macro(); return True
    if k in ('+','expand','e'):
        if not cur: cur=PLANETS[0]
        zoom=min(2,zoom+1); render(); return True
    if k in ('-','shrink','s'):
        zoom=max(0,zoom-1)
        if zoom==0: cur=None
        render(); return True
    if k in ('h','html'):
        path=os.path.join(os.environ.get('DOWNLOADS_DIR',HOME+'/downloads'),'hub-orbit.html')
        write_html(path); print('OK HTML solar-system chart: '+path); return True
    if k in ('r','refresh'):
        PLANETS=build(); print('OK refreshed orbit data'); render(); return True
    if k.isdigit():
        n=int(k)
        if zoom==0 and 1<=n<=len(PLANETS): cur=PLANETS[n-1]; zoom=1; expand(cur,limit=12); return True
        if cur and 1<=n<=len(cur['moons']): moon_detail(cur,cur['moons'][n-1]); return True
    p=find(k)
    if p: cur=p; zoom=1; expand(cur,limit=12); return True
    if cur:
        m=next((x for x in cur['moons'] if x['id'].lower()==k or x['name'].lower()==k),None)
        if m: moon_detail(cur,m); return True
    print('WARN pick planet 1-%d / name, + expand, - shrink, b back, h HTML, r refresh, q quit'%len(PLANETS))
    return True
if seq is None:
    while True:
        try: k=input('orbit> ')
        except EOFError: break
        if not handle(k): break
else:
    for k in seq:
        print('orbit> '+k)
        if not handle(k): break
ORBITPY
}
# ---- v2.5.0 macro/micro path navigation (file-structure style) ----
# Paths: macro | micro | macro/system | macro/orbit | orbit/<planet>
#        <planet> | <planet>/moon | <planet>/moon/<n|id|name> | <planet>/<id>
#        micro/<planet>/<moon> | individual/<id> | .. | / | relative paths
# Planets: ble wifi cell lan nfc verde tv secmon. cwd persists in ~/.hub-path
# so: hub cd orbit/ble ; hub ls ; hub cd moon/1 ; hub pwd ; hub go ..
# Interactive: hub nav  (ls/cd/pwd/go/complete/help/q, prompt shows path)
HUB_PATH_FILE=${HUB_PATH_FILE:-$HOME/.hub-path}
hub_path_cwd(){ c=$(cat "$HUB_PATH_FILE" 2>/dev/null); [ -n "$c" ] && printf '%s' "$c" || printf 'macro'; }
hub_path_save(){ printf '%s\n' "$1" > "$HUB_PATH_FILE" 2>/dev/null || true; }
hub_path_py(){ # mode path cwd   (orbit JSON on stdin)
  HUB_PATH_MODE=$1 HUB_PATH_ARG=${2:-} HUB_PATH_CWD=${3:-macro} \
  python3 -u /dev/fd/3 3<<'PATHPY'
import difflib, json, os, re, sys
mode=os.environ.get('HUB_PATH_MODE','view'); arg=(os.environ.get('HUB_PATH_ARG') or '').strip()
cwd=(os.environ.get('HUB_PATH_CWD') or 'macro').strip().strip('/') or 'macro'
try: PLANETS=json.load(sys.stdin)
except Exception: PLANETS=[]
SEV={0:'!!! CRITICAL !!!',1:'!! WARNING !!',2:'INFO',3:'OK'}
ALIAS={'bt':'ble','bluetooth':'ble','wi-fi':'wifi','wi_fi':'wifi','wlan':'wifi',
 'cellular':'cell','lte':'cell','network':'lan','ethernet':'lan','server':'verde',
 'node':'verde','camera':'verde','television':'tv','bridge':'secmon','app':'secmon'}
def slug(s): return re.sub(r'[^a-z0-9]+','-',str(s).lower()).strip('-')
def planet(k):
    k=ALIAS.get((k or '').lower(),(k or '').lower())
    for p in PLANETS:
        if k in (p['key'],p['name'].lower()): return p
    return None
def moon(p,k):
    k=(k or '').strip(); kl=k.lower()
    if k.isdigit() and 1<=int(k)<=len(p['moons']): return int(k),p['moons'][int(k)-1]
    for i,m in enumerate(p['moons'],1):
        if kl in (str(m['id']).lower(),str(m['name']).lower(),slug(m['name'])): return i,m
    hits=[(i,m) for i,m in enumerate(p['moons'],1) if kl and kl in str(m['name']).lower()]
    return hits[0] if len(hits)==1 else (None,None)
def all_paths():
    out=['macro','micro','macro/system','macro/orbit','orbit','system','solar']
    for p in PLANETS:
        out += ['orbit/'+p['key'],'macro/'+p['key'],'micro/'+p['key'],p['key'],p['key']+'/moon']
        for i,m in enumerate(p['moons'],1):
            out += ['%s/moon/%d'%(p['key'],i),'%s/%s'%(p['key'],m['id']),'individual/'+str(m['id'])]
    return out
def fail(msg):
    print('FAIL '+msg)
    cand=all_paths()+[p['key'] for p in PLANETS]
    near=difflib.get_close_matches(arg,cand,n=5,cutoff=.35)
    if near: print('  did you mean: '+'  '.join(near))
    print('  examples: hub go macro | hub go macro/system | hub go macro/orbit | hub go orbit/ble')
    print('            hub go ble/moon | hub go ble/moon/1 | hub ls micro | hub complete orbit/')
    print('  planets: '+' '.join(p['key'] for p in PLANETS))
    sys.exit(2)
# ---- resolve path -> (kind, canonical, planet, moon_index, moon) ----
def resolve(raw):
    raw=(raw or '').strip()
    if raw in ('','.') : raw=cwd
    if raw=='~': raw='macro'
    if raw.startswith('/'): segs=[s for s in raw.strip('/').split('/') if s]
    elif raw.split('/')[0].lower() in ('macro','micro','orbit','system','solar','individual') or planet(raw.split('/')[0]):
        segs=[s for s in raw.strip('/').split('/') if s]
    else:  # relative to saved cwd
        segs=[s for s in cwd.split('/') if s]+[s for s in raw.strip('/').split('/') if s]
    out=[]
    for s in segs:
        if s=='..':
            if out: out.pop()
        elif s!='.': out.append(s)
    segs=out or ['macro']
    low=[s.lower() for s in segs]
    if low==['macro']: return ('macro','macro',None,None,None)
    if low==['micro']: return ('micro','micro',None,None,None)
    if low in (['macro','system'],['macro','orbit'],['macro','solar'],['orbit'],['system'],['solar']):
        return ('system','macro/system',None,None,None)
    if low==['orbit','planet'] or low==['macro','orbit','planet'] or low==['planet']:
        return ('planets','orbit/planet',None,None,None)
    if low in (['moon'],['moon','individual'],['individual']):
        return ('needplanet','moon/individual',None,None,None)
    if low[0]=='individual' and len(segs)==2:
        for p in PLANETS:
            i,m=moon(p,segs[1])
            if m: return ('individual','%s/moon/%d'%(p['key'],i),p,i,m)
        fail('individual not found: '+segs[1]+' (run hub rf 30 / hub hardcore first)')
    # strip scope prefixes
    scope='macro'
    if low[0] in ('macro','micro'): scope=low[0]; segs=segs[1:]; low=low[1:]
    if low and low[0] in ('orbit','system','solar'): segs=segs[1:]; low=low[1:]
    if not segs: return ('system' if scope=='macro' else 'micro','macro/system' if scope=='macro' else 'micro',None,None,None)
    p=planet(segs[0])
    if not p: fail('unknown path segment: '+segs[0])
    if len(segs)==1: return ('planet','%s/%s'%(scope,p['key']) if scope=='micro' else 'orbit/'+p['key'],p,None,None)
    rest=segs[1:]
    if rest[0].lower()=='moon':
        if len(rest)==1: return ('moons',p['key']+'/moon',p,None,None)
        if rest[1].lower()=='individual':
            if len(rest)==2: return ('moons',p['key']+'/moon',p,None,None)
            rest=['moon']+rest[2:]
        i,m=moon(p,rest[1])
        if not m: fail('moon not found in %s: %s (hub ls %s/moon)'%(p['key'],rest[1],p['key']))
        return ('individual','%s/moon/%d'%(p['key'],i),p,i,m)
    if rest[0].lower()=='individual' and len(rest)>=2:
        i,m=moon(p,rest[1])
        if not m: fail('individual not found in %s: %s'%(p['key'],rest[1]))
        return ('individual','%s/moon/%d'%(p['key'],i),p,i,m)
    i,m=moon(p,rest[0])
    if not m: fail('moon not found in %s: %s (hub ls %s/moon)'%(p['key'],rest[0],p['key']))
    return ('individual','%s/moon/%d'%(p['key'],i),p,i,m)
def crumb(canon): print('== HUB path: /'+canon+' ==')
def planet_line(p):
    top=p['moons'][0]['name'] if p['moons'] else 'no data - hub rf 30 / hub hardcore'
    print("  %s %-7s %-8s moons=%-3d top: %s   path: orbit/%s"%(p['glyph'],p['name'],p['verdict'],p['count'],top,p['key']))
def moon_line(p,i,m):
    print("  %s/moon/%d %s %-28s %-12s %s"%(p['key'],i,SEV[m['sev']],m['name'][:28],m['metric'],m['id']))
def children(kind,p):
    if kind in ('macro','system','planets'):
        yield 'system/','macro/system solar-system chart'
        yield 'orbit/','macro/orbit planet rings'
        for q in PLANETS: yield 'orbit/%s/'%q['key'],'%s planet moons=%d %s'%(q['name'],q['count'],q['verdict'])
        yield 'micro/','all planets expanded (micro)'
    elif kind=='micro':
        for q in PLANETS: yield 'micro/%s/'%q['key'],'%s moons=%d %s'%(q['name'],q['count'],q['verdict'])
    elif kind in ('planet','moons'):
        yield p['key']+'/moon/','list moons/individuals'
        for i,m in enumerate(p['moons'],1):
            yield '%s/moon/%d'%(p['key'],i),'%s %s %s'%(SEV[m['sev']],m['name'],m['metric'])
    elif kind=='individual':
        yield '../','back to planet'; yield '../../','back to macro/system'
def render(kind,canon,p,mi,m):
    crumb(canon)
    if kind=='macro':
        tot=sum(q['count'] for q in PLANETS)
        crit=sum(1 for q in PLANETS for x in q['moons'] if x['sev']==0)
        warn=sum(1 for q in PLANETS for x in q['moons'] if x['sev']==1)
        print('MACRO all categories: planets=%d moons/signals=%d critical=%d warning=%d'%(len(PLANETS),tot,crit,warn))
        for q in PLANETS: planet_line(q)
        print('ls: system/ orbit/ '+' '.join('orbit/'+q['key']+'/' for q in PLANETS)+' micro/')
        print('go: hub go macro/system | hub go orbit/ble | hub go micro | hub nav')
    elif kind=='system':
        print('╔══════════════════════════════════════════════════════════════╗')
        print('║ HUB ORBIT solar-system chart  ☀ SAMSUNG HUB (center)        ║')
        print('╚══════════════════════════════════════════════════════════════╝')
        for q in PLANETS:
            ring='·'*(q['orbit']*3)
            size='●' if q['count']>=10 else '◉' if q['count']>=4 else '○' if q['count'] else '·'
            print("  orbit %d %s %s %s %-7s moons=%-3d %s  path: orbit/%s"%(q['orbit'],ring,size,q['glyph'],q['name'],q['count'],q['verdict'],q['key']))
        print('MACRO planets: '+' | '.join('%d %s'%(i,q['name']) for i,q in enumerate(PLANETS,1)))
        print('go: hub go orbit/<planet>   ls: hub ls macro/orbit   HTML: hub orbit --open')
    elif kind=='planets':
        print('orbit/planet - pick a planet:')
        for q in PLANETS: planet_line(q)
    elif kind=='micro':
        print('MICRO all categories expanded (top moons per planet):')
        for q in PLANETS:
            print('== PLANET %s %s %s moons=%d path: micro/%s =='%(q['glyph'],q['name'],q['verdict'],q['count'],q['key']))
            if not q['moons']: print('  no moons/data yet. Fix: hub rf 30 or hub hardcore')
            for i,x in enumerate(q['moons'][:12],1): moon_line(q,i,x)
            if q['count']>12: print('  … +%d more: hub go %s/moon'%(q['count']-12,q['key']))
    elif kind in ('planet','moons'):
        print('== PLANET %s %s %s moons=%d (micro view) path: orbit/%s =='%(p['glyph'],p['name'],p['verdict'],p['count'],p['key']))
        if not p['moons']: print('  no moons/data yet. Fix: hub rf 30 (SecMon Bridge/BT/Location/Wi-Fi ON) or hub hardcore')
        for i,x in enumerate(p['moons'],1): moon_line(p,i,x)
        print('go individual: hub go %s/moon/1 | hub go %s/<id> | hub cd moon/1 (from here)'%(p['key'],p['key']))
    elif kind=='needplanet':
        print('WARN moon/individual needs a planet first.')
        print('  examples: hub go ble/moon/1 | hub go wifi/moon/1 | hub go lan/moon/1 | hub go individual/<id>')
        for q in PLANETS: planet_line(q)
    elif kind=='individual':
        print('== MOON %s / %s %s path: %s =='%(p['name'],m['name'],SEV[m['sev']],canon))
        print('  id: %s'%m['id']); print('  metric: %s'%m['metric']); print('  detail: %s'%m['detail'])
        print('  next: hub assess device %s | hub info %s | approve if yours: hub approve %s'%(m['id'],m['id'],m['id']))
        print('  back: hub go .. (planet) | hub go ../.. (macro/system) | hub ls %s/moon'%(p['key']))
if mode=='complete':
    pref=arg.strip().lstrip('/')
    hits=[x for x in all_paths() if x.startswith(pref)]
    for h in hits[:60]: print(h)
    if not hits: print('WARN no path starts with '+pref+' - try: hub complete orbit/ | hub complete ble/')
    sys.exit(0)
kind,canon,p,mi,m=resolve(arg)
print('__HUB_PATH__='+canon)
if mode=='ls':
    crumb(canon); print('ls /'+canon+':')
    for name,desc in children(kind,p): print('  %-24s %s'%(name,desc))
elif mode=='pwd':
    print('/'+canon)
else:
    render(kind,canon,p,mi,m)
PATHPY
}
hub_path(){ # hub_path view|ls|cd|go|pwd [path]
  mode=$1; shift; target=${*:-}
  cur=$(hub_path_cwd)
  case "$mode" in pwd) target=$cur;; ls) [ -n "$target" ] || target=$cur;; esac
  out=$(hub_orbit --json 2>/dev/null | hub_path_py "$mode" "$target" "$cur"); rc=$?
  canon=$(printf '%s\n' "$out" | sed -n 's/^__HUB_PATH__=//p' | head -1)
  printf '%s\n' "$out" | grep -v '^__HUB_PATH__='
  if [ $rc -eq 0 ] && [ -n "$canon" ]; then
    case "$mode" in cd|go) hub_path_save "$canon"; say "cwd: /$canon  (hub ls | hub cd .. | hub nav)";; esac
  fi
  return $rc
}
hub_complete(){ hub_orbit --json 2>/dev/null | hub_path_py complete "${1:-}" "$(hub_path_cwd)"; }
hub_nav(){ # interactive ls/cd file-structure navigation
  [ -n "${1:-}" ] && hub_path cd "$1" >/dev/null
  say "${CYAN}== HUB NAV macro/micro paths ==${OFF}"
  say "Paths: macro | micro | macro/system | macro/orbit | orbit/ble | ble/moon | ble/moon/1"
  say "Commands: ls [path] | cd <path> | go <path> | pwd | complete <prefix> | help | q"
  hub_path view "$(hub_path_cwd)"
  while true; do
    printf '%b' "${CYAN}hub:/$(hub_path_cwd)> ${OFF}"
    if [ -t 0 ]; then read -r line || break; else read -r line || break; fi
    case "$line" in
      q|quit|exit) break;;
      ""|pwd) say "/$(hub_path_cwd)";;
      ls) hub_path ls "";;
      ls\ *) hub_path ls "${line#ls }";;
      cd) hub_path cd macro;;
      cd\ *) hub_path cd "${line#cd }";;
      go\ *) hub_path go "${line#go }";;
      complete\ *) hub_complete "${line#complete }";;
      help|examples|\?) say "examples: cd macro/system | cd orbit/ble | ls | cd moon/1 | cd .. | cd / | go micro/wifi | complete ble/";;
      /*|macro*|micro*|orbit*|system*|ble*|wifi*|cell*|lan*|nfc*|verde*|tv*|secmon*|individual*|..*) hub_path go "$line";;
      *) warn "nav: ls | cd <path> | go <path> | pwd | complete <prefix> | help | q";;
    esac
  done
}
menu(){
  while true; do
    say ""; say "${CYAN}╔══════════════════════════════════════╗${OFF}"; say "${CYAN}║  HUB v$VERSION  verde·TV·SecMon·GitHub  ║${OFF}"; say "${CYAN}╚══════════════════════════════════════╝${OFF}"; color_legend
    detect_verde >/dev/null 2>&1 && say " verde ${MINT}●${OFF} $BASE" || say " verde ${RED}●${OFF} down"
    say "37 ${MAGENTA}DIGEST${OFF} one-screen scan summary (number=detail)   30 RF scan+digest   23 BLE scan+digest"
    say " 1 Status all        2 Verde health     3 LOCK verde"
    say " 4 UNLOCK verde      5 CHECK node       6 RESTART node"
    say " 7 Server-push       8 Port scan        9 Verde shell (SSH)"
    say "10 Files push/pull  11 TV shell (ADB*) 12 SecMon Bridge"
    say "13 GitHub           14 Logs            15 Preflight"
    say "16 ${MINT}Discover devices${OFF} 17 GUI dialog      18 Approve device"
    say "19 ${MINT}DASHBOARD${OFF}        20 Dashboard watch"
    say "21 ${MINT}FIX ALL${OFF} (Tailscale+TV 5555/8787, no Samsung ADB)"
    say "22 ${MINT}HARDCORE DISCOVERY${OFF} all sensors Wi-Fi on/off"
    say "23 ${MINT}BLE SCAN (SecMon)${OFF} import to dashboard cards"
    say "24 ${MINT}REPORT EXPORT${OFF}      25 DEEP PROBE <ip>   26 SOURCES"
    say "27 ${MINT}INFO ANY ADDRESS${OFF} ip/host/MAC/BLE/url/tailscale way-in+info"
    say "28 ${MINT}INVESTIGATE${OFF} target case: open/checklist/evidence/close"
    say "29 ${MINT}NETWORK SHAPE${OFF} Bayesian device/role/position + topology"
  say "30 ${MINT}RF LIVE (SecMon)${OFF} BLE/Wi-Fi/cell/NFC live pull + warnings/trend"
    say "31 ${CYAN}COLOR LEGEND${OFF}  32 ${MAGENTA}SIGNAL CHARTS${OFF}  33 ${RED}ASSESS SIGNALS${OFF}  34 ${MAGENTA}EXPAND ASSESS${OFF} section/device  35 ${CYAN}ORBIT SOLAR CHART${OFF} planets/moons expand/shrink  36 ${CYAN}PATH NAV${OFF} macro/micro/orbit/planet/moon  0 Quit  *ADB=confirm"
    printf 'Pick: '; { [ -r /dev/tty ] && read -r c </dev/tty; } 2>/dev/null || read -r c || c=0
    case "$c" in
      1) run_colored status;; 2) need_verde && say "$HEALTH";; 3) guard_cmd lock;; 4) guard_cmd unlock;;
      5) guard_cmd check;; 6) guard_cmd restart;; 7) server_push;; 8) scan;; 9) shell_verde;;
      10) printf 'push/pull: '; read -r a; printf 'src: '; read -r b; printf 'dst: '; read -r d; files "$a" "$b" "$d";;
      11) tv_shell;; 12) bridge;; 13) github;; 14) logs;; 15) preflight;;
      16) run_colored discover;; 22) run_colored hardcore;; 23) run_colored hub_ble 8;; 24) hub_report;; 26) run_colored source_capabilities full;; 25) printf 'IP: '; read -r a; run_colored hub_probe "$a";; 27) run_colored hub_info "";; 28) run_colored hub_investigate status;; 29) run_colored hub_shape;; 30) run_colored hub_rf 30 2;; 31) hub_legend;; 32) run_colored hub_chart;; 33) run_colored hub_assess;; 34) run_colored hub_assess expand;; 35) run_colored hub_orbit;; 36) run_colored hub_nav;; 37|d) run_colored hub_digest;; 17) gui;; 19) run_colored --no-legend dashboard;; 20) run_colored --no-legend dashboard watch;; 21) fix_all;; 18) printf 'IP: '; read -r a; approve_device "$a";; 0|q) break;;
      *) warn "pick 0-37";;
    esac
  done
}
case "${1:-menu}" in
  menu|"") menu;; status) run_colored status;; preflight) run_colored preflight;;
  lock|unlock|check|restart) guard_cmd "$1";;
  push) shift; server_push "$@";; scan) run_colored scan;; shell) shell_verde;;
  files) shift; files "$@";; dashboard) shift; run_colored --no-legend dashboard "$@";; ble) shift; run_colored hub_ble "$@";; tags|tag) run_colored hub_tags;; rf) shift; run_colored hub_rf "$@";; report) shift; hub_report "$@";; sources) run_colored source_capabilities full;; probe) shift; run_colored hub_probe "${1:-}";; info|wayin|lookup) shift; run_colored hub_info "${1:-}";; investigate|case|query) shift; run_colored hub_investigate "$@";; shape|topology|infer) shift; run_colored hub_shape "$@";; fix) fix_all;; discover|devices) run_colored discover;; hardcore|discover-hard) shift; run_colored hardcore "$@";; gui) gui;; approve) shift; approve_device "$1";; device) shift; run_colored device_menu "$1";; tv) tv_shell;; bridge) run_colored bridge;; github) run_colored github;; logs) run_colored logs;; legend|colors|color) hub_legend;; go) shift; run_colored hub_path go "$@";; ls) shift; run_colored hub_path ls "$@";; cd) shift; run_colored hub_path cd "$@";; pwd) run_colored hub_path pwd;; nav|paths) shift; run_colored hub_nav "$@";; complete) shift; hub_complete "${1:-}";; macro|micro) run_colored hub_path go "$1";; orbit|solar|system) shift; if [ $# -eq 0 ]; then run_colored hub_orbit; else run_colored hub_path go "orbit/$1"; fi;; digest|quick|now|summary) shift; run_colored hub_digest "$@";; chart|charts) shift; run_colored hub_chart "$@";; assess|review|verdict) shift; run_colored hub_assess "$@";; ble-assess|signal-assess) shift; run_colored hub_ble_assess_cmd "$@";;
  --install|install) install_hub;; --version) echo "hub $VERSION";;
  */*) run_colored hub_path go "$1";;
  ble|wifi|cell|lan|nfc|verde|tv|secmon) run_colored hub_path go "$1";;
  *) say "hub [tags|digest [ble|wifi|lan|cell|nfc|all|<n>] [--keys 1,a,q]|rf [sec]|ble [sec]|dashboard [full|watch]|go <path>|ls [path]|cd <path>|pwd|nav|complete <prefix>|macro|micro|macro/system|orbit/<planet>|<planet>/moon/<n>|orbit [planet] [--html] [--open] [--keys 1,+,b,q]| [planet] [--html] [--open] [--keys 1,+,b,q]|chart|assess [--condensed|expand|ble|wifi|cell|lan|nfc|device <id>]|ble-assess on|off|menu-on|menu-off|status|legend|rf [sec] [interval]|shape [priors|learn <ip> <role>]|investigate start|run|status|step|note|close|list|info <any-address>|sources|report|probe <any>|ble [sec]|fix|hardcore|menu|gui|dashboard [watch]|status|discover|device <ip>|approve <ip>|preflight|lock|unlock|check|restart|push|scan|shell|files|tv|bridge|github|logs|--install]"; exit 2;;
esac
