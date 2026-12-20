#!/usr/bin/env bash
# cam-share-remote: storage+compute on VERDE, control dashboard Samsung.
# Verde runs serve/watchdog/sessions/shares/consent analytics + Funnel
# attempt; Samsung only queues control, clipboard, and SMS intent.
# Token/link never printed (redacted); link goes clipboard/Messages only.
set -u
# v3.9.2 fast: direct tailnet IP (no probe ssh), multiplexed
# connection reuse, 3s connect. One ssh per tap in the warm path.
VERDE_HOST="${CAM_SHARE_VERDE_HOST:-100.86.112.88}"
mkdir -p "$HOME/.ssh" 2>/dev/null
SSH_OPTS="-o ConnectTimeout=3 -o ServerAliveInterval=5 -o ServerAliveCountMax=2 -o BatchMode=yes -o StrictHostKeyChecking=accept-new -o ControlMaster=auto -o ControlPath=$HOME/.ssh/cm-camshare-%r@%h:%p -o ControlPersist=120 -p 8022"
SCP_OPTS="-o ConnectTimeout=3 -o ServerAliveInterval=5 -o ServerAliveCountMax=2 -o BatchMode=yes -o StrictHostKeyChecking=accept-new -o ControlMaster=auto -o ControlPath=$HOME/.ssh/cm-camshare-%r@%h:%p -o ControlPersist=120 -P 8022"
PAYLOAD="$HOME/downloads/secmon-clean/scripts/cam-share/cam-share"
ACTION="${1:-dashboard}"; shift || true

redact() { sed -E 's#/s/[A-Za-z0-9_-]{8,}#/s/REDACTED#g'; }
issues() {
  # v3.9.2: NEVER copy issues to clipboard (cam link copy allowed).
  # Store short redacted summary only.
  local rc="$1"; shift
  { echo "ISSUES cam-share-remote rc=$rc"; for l in "$@"; do echo "- $l"; done; } \
    | head -n 6 | redact > "$HOME/.cam-share-issues.txt" 2>/dev/null || true
  echo "[ISSUES stored ~/.cam-share-issues.txt — clipboard untouched]"
}

if [ ! -f "$PAYLOAD" ]; then
  echo "FAIL payload missing $PAYLOAD — unzip CORE zip into ~/downloads/secmon-clean first"
  issues 2 "payload missing"; exit 2
fi
# v3.7.1 fast path: ONE ssh hash-check; payload push skipped when
# verde already runs this exact payload. The old 6-ssh-round-trip push
# on EVERY tap (dashboard/status included) made buttons look dead.
LOCAL_HASH=$(sha256sum "$PAYLOAD" 2>/dev/null | awk '{print $1}')
CACHE="$HOME/.cache/cam-share-payload-hash"; mkdir -p "$HOME/.cache" 2>/dev/null
CACHED=$(cat "$CACHE" 2>/dev/null)
CACHE_AGE=999999; [ -f "$CACHE" ] && CACHE_AGE=$(( $(date +%s) - $(stat -c %Y "$CACHE" 2>/dev/null || echo 0) ))
if [ -n "$LOCAL_HASH" ] && [ "$LOCAL_HASH" = "$CACHED" ] && [ "$CACHE_AGE" -lt 21600 ] && [ "$ACTION" != "prewarm" ]; then
  # warm path: payload known current (prewarm verified it) — ONE ssh total
  echo "[1/3] cam-share payload cached-current (hash ssh skipped)"
  REMOTE_STORE=store
else
# shellcheck disable=SC2086
REMOTE_STATE=$(timeout -k 2 6 ssh $SSH_OPTS "$VERDE_HOST" 'mkdir -p ~/bin ~/.cam-share && chmod 700 ~/.cam-share; sha256sum ~/bin/cam-share 2>/dev/null | awk "{print \$1}"; test -f ~/.cam-share/shares.json && echo store || echo nostore' 2>/dev/null)
REMOTE_HASH=$(printf '%s\n' "$REMOTE_STATE" | sed -n '1p')
REMOTE_STORE=$(printf '%s\n' "$REMOTE_STATE" | sed -n '2p')
if [ -n "$LOCAL_HASH" ] && [ "$LOCAL_HASH" = "$REMOTE_HASH" ]; then
  echo "[1/3] cam-share payload current on verde (hash match, push skipped)"
  printf '%s' "$LOCAL_HASH" > "$CACHE"
else
  echo "[1/3] push cam-share payload to verde (storage+compute there)"
  # shellcheck disable=SC2086
  if ! scp $SCP_OPTS "$PAYLOAD" "$VERDE_HOST:bin/cam-share.tmp"; then
    echo "FAIL scp to verde $VERDE_HOST:8022 — check Tailscale SSH verde, then retry"
    issues 2 "scp verde failed host=$VERDE_HOST"; exit 2
  fi
  # shellcheck disable=SC2086
  ssh $SSH_OPTS "$VERDE_HOST" 'mkdir -p ~/bin ~/.cam-share && mv ~/bin/cam-share.tmp ~/bin/cam-share && chmod +x ~/bin/cam-share' || {
    echo "FAIL install on verde"; issues 2 "verde install failed"; exit 2; }
  printf '%s' "$LOCAL_HASH" > "$CACHE"
fi
fi
# migrate Samsung-era stores once (hashes/sessions/consent only, no raw token)
if [ "$REMOTE_STORE" = "nostore" ] && [ -f "$HOME/.cam-share/shares.json" ]; then
  echo "[2/3] migrate existing shares/sessions/consent Samsung -> verde (one time)"
  for f in shares.json sessions.json consent.log; do
    [ -f "$HOME/.cam-share/$f" ] && scp $SCP_OPTS "$HOME/.cam-share/$f" "$VERDE_HOST:.cam-share/$f" 2>/dev/null
  done
else
  echo "[2/3] verde store is owner (no migration needed)"
fi

echo "[3/3] verde compute: cam-share $ACTION (Samsung dashboard control only)"
# v3.9.2 hang fix: hard cap every verde ssh (was unbounded — a wedged
# tunnel/public search hung the CORE job to 113s+/300s). timeout(1)
# kills ssh at cap; progress heartbeat every 5s so the job log shows
# life; fast-fail verdict below on rc=124.
run_ssh() { # run_ssh <remote-cmd> [cap-sec] ; v3.9.2 cap 12s warm
  local tmp cap="${2:-12}"; tmp=$(mktemp)
  timeout -k 2 "$cap" ssh $SSH_OPTS "$VERDE_HOST" "$1" >"$tmp" 2>&1 &
  local pid=$! waited=0
  while kill -0 $pid 2>/dev/null; do
    sleep 3; waited=$((waited+3))
    kill -0 $pid 2>/dev/null && echo "[progress] verde $ACTION running ${waited}s/${cap}s hard cap…" >&2
  done
  wait $pid; local rc=$?
  cat "$tmp"; rm -f "$tmp"
  [ $rc -eq 124 ] && echo "FAIL verde $ACTION timed out at ${cap}s hard cap — NOT SENT, retry Text link (prewarm + helper auto-heal)"
  return $rc
}
REMOTE_ENV="CAM_SHARE_NO_CLIP=1 CAM_SHARE_CAM=http://127.0.0.1:8788 CAM_SHARE_PORT=18888 CAM_SHARE_BUDGET_SEC=150"
case "$ACTION" in
  text)
    NUM=""; HOURS=24
    while [ $# -gt 0 ]; do case "$1" in
      --hours) HOURS="${2:-24}"; shift 2;;
      --hours=*) HOURS="${1#--hours=}"; shift;;
      *) [ -z "$NUM" ] && NUM="$1"; shift;; esac; done
    OUT=$(run_ssh "$REMOTE_ENV ~/bin/cam-share auto --hours $HOURS" 240 2>&1)
    RC=$?
    # human lines redacted; ONE structured RESULT line carries the real
    # link to CORE exactly once. v3.7.1 root cause: redacting ALL output
    # made CORE text/copy ".../s/REDACTED" — gf got no working link.
    printf '%s\n' "$OUT" | grep -v '^CAM_SHARE_RESULT' | redact
    RESULT=$(printf '%s\n' "$OUT" | grep '^CAM_SHARE_RESULT' | tail -1)
    LINK=$(printf '%s' "$RESULT" | grep -Eo 'https://[^ ]+/s/[A-Za-z0-9_-]+' | grep -Ev 'https://(127\.|localhost|192\.168\.|10\.|100\.(6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7])\.|172\.(1[6-9]|2[0-9]|3[01])\.|[^ ]*\.(ts\.net|local|lan)/)' | tail -1)
    [ -z "$LINK" ] && LINK=$(printf '%s\n' "$OUT" | grep -Eo 'https://[^ ]+/s/[A-Za-z0-9_-]+' | grep -Ev 'https://(127\.|localhost|192\.168\.|10\.|100\.(6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7])\.|172\.(1[6-9]|2[0-9]|3[01])\.|[^ ]*\.(ts\.net|local|lan)/)' | grep -v '/s/REDACTED' | tail -1)
    PUB=0; printf '%s' "$RESULT" | grep -Eq 'public-verified=(True|true)' && [ -n "$LINK" ] && PUB=1
    ROUTE=$(printf '%s' "$RESULT" | sed -n 's/.*route=\([^ ]*\).*/\1/p'); [ -z "$ROUTE" ] && ROUTE=unknown
    if [ -n "$LINK" ]; then
      echo "CAM_SHARE_RESULT public-verified=$([ "$PUB" = 1 ] && echo True || echo False) route=$ROUTE link=$LINK"
    fi
    if [ -n "$LINK" ] && [ "$PUB" = 1 ]; then
      # CORE (foreground) opens Messages prefilled; Termux-background
      # am duplicate removed — it raced/replaced the CORE intent.
      echo "OK PUBLIC-VERIFIED route=$ROUTE — CORE opens Messages prefilled, tap SEND (not sent until you tap)"
      printf '%s' "$LINK" | termux-clipboard-set 2>/dev/null && echo "link copied to Samsung clipboard LAST (hidden in CORE)"
      exit 0
    fi
    if [ -n "$LINK" ]; then
      echo "NOT SENT — public HTTPS not verified route=$ROUTE, link NOT texted (off-LAN viewer could not open it). Tap Public HTTPS check, then Text link again. Copy/Share fallback in CORE card."
      echo "ISSUES cam-share-remote rc=2 - verde text public-not-verified route=$ROUTE link-not-texted"
      echo "link NOT copied - never text/copy a local link"
      exit 2
    fi
    echo "NOT SENT — no link returned from verde (rc=$RC). Run Public HTTPS check / core repair, then Text link again."
    issues 2 "verde text no-link rc=$RC route=$ROUTE"
    exit 2 ;;
  create|auto)
    HOURS="${2:-24}"; [ "$ACTION" = "auto" ] && HOURS="${2:-24}"
    OUT=$(run_ssh "$REMOTE_ENV ~/bin/cam-share $ACTION --hours $HOURS" 240 2>&1)
    RC=$?
    printf '%s\n' "$OUT" | grep -v '^CAM_SHARE_RESULT' | redact
    RESULT=$(printf '%s\n' "$OUT" | grep '^CAM_SHARE_RESULT' | tail -1)
    LINK=$(printf '%s' "$RESULT" | grep -Eo 'https://[^ ]+/s/[A-Za-z0-9_-]+' | grep -Ev 'https://(127\.|localhost|192\.168\.|10\.|100\.(6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7])\.|172\.(1[6-9]|2[0-9]|3[01])\.|[^ ]*\.(ts\.net|local|lan)/)' | tail -1)
    [ -z "$LINK" ] && LINK=$(printf '%s\n' "$OUT" | grep -Eo 'https://[^ ]+/s/[A-Za-z0-9_-]+' | grep -Ev 'https://(127\.|localhost|192\.168\.|10\.|100\.(6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7])\.|172\.(1[6-9]|2[0-9]|3[01])\.|[^ ]*\.(ts\.net|local|lan)/)' | grep -v '/s/REDACTED' | tail -1)
    PUB=0; printf '%s' "$RESULT" | grep -Eq 'public-verified=(True|true)' && [ -n "$LINK" ] && PUB=1
    ROUTE=$(printf '%s' "$RESULT" | sed -n 's/.*route=\([^ ]*\).*/\1/p'); [ -z "$ROUTE" ] && ROUTE=unknown
    if [ -n "$LINK" ]; then
      echo "CAM_SHARE_RESULT public-verified=$([ "$PUB" = 1 ] && echo True || echo False) route=$ROUTE link=$LINK"
    fi
    # link last: with a link, ISSUES never copies over it
    [ -z "$LINK" ] && issues "$RC" "verde $ACTION rc=$RC route=$ROUTE no-link"
    if [ -n "$LINK" ] && [ "$PUB" = 1 ]; then
      printf '%s' "$LINK" | termux-clipboard-set 2>/dev/null \
        && echo "link copied to Samsung clipboard LAST (hidden in CORE)"
    elif [ -n "$LINK" ]; then
      echo "link NOT copied - public not verified, never text a local link"
    fi
    exit "$RC" ;;
  prewarm|public)
    run_ssh "CAM_SHARE_CAM=http://127.0.0.1:8788 CAM_SHARE_PORT=18888 CAM_SHARE_BUDGET_SEC=150 ~/bin/cam-share $ACTION" 240 2>&1 | redact
    RC=${PIPESTATUS[0]}
    [ "$ACTION" = "public" ] && issues "$RC" "verde public rc=$RC"
    exit "$RC" ;;
  dashboard|status|revoke|log|stop|list)
    run_ssh "$REMOTE_ENV ~/bin/cam-share $ACTION" 2>&1 | redact
    RC=${PIPESTATUS[0]}
    issues "$RC" "verde $ACTION rc=$RC storage+compute=verde dashboard=samsung"
    exit "$RC" ;;
  revoke-device)
    ID="${1:-}"
    run_ssh "$REMOTE_ENV ~/bin/cam-share revoke-device $ID" 2>&1 | redact
    RC=${PIPESTATUS[0]}
    issues "$RC" "verde revoke-device rc=$RC"
    exit "$RC" ;;
  *)
    echo "usage: cam-share-remote auto|create|prewarm|text <number> --hours N|dashboard|status|public|revoke|revoke-device <id>|log|stop"
    exit 2 ;;
esac
