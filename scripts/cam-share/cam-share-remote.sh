#!/usr/bin/env bash
# cam-share-remote: storage+compute on VERDE, control dashboard Samsung.
# Verde runs serve/watchdog/sessions/shares/consent analytics + Funnel
# attempt; Samsung only queues control, clipboard, and SMS intent.
# Token/link never printed (redacted); link goes clipboard/Messages only.
set -u
VERDE_HOST="${CAM_SHARE_VERDE_HOST:-verde}"
# alias verde (ssh config user/port) preferred; tailnet IP fallback
if ! ssh -o ConnectTimeout=4 -o BatchMode=yes -o StrictHostKeyChecking=accept-new "$VERDE_HOST" true 2>/dev/null; then
  VERDE_HOST="100.86.112.88"
fi
SSH_OPTS="-o ConnectTimeout=6 -o ServerAliveInterval=5 -o ServerAliveCountMax=3 -o BatchMode=yes -o StrictHostKeyChecking=accept-new -p 8022"
SCP_OPTS="-o ConnectTimeout=6 -o ServerAliveInterval=5 -o ServerAliveCountMax=3 -o BatchMode=yes -o StrictHostKeyChecking=accept-new -P 8022"
PAYLOAD="$HOME/downloads/secmon-clean/scripts/cam-share/cam-share"
ACTION="${1:-dashboard}"; shift || true

redact() { sed -E 's#/s/[A-Za-z0-9_-]{8,}#/s/REDACTED#g'; }
issues() {
  local rc="$1"; shift
  { echo "ISSUES cam-share-remote rc=$rc"; for l in "$@"; do echo "- $l"; done; } \
    | redact | termux-clipboard-set 2>/dev/null \
    && echo "[ISSUES copied to clipboard — paste to Bodhi]" \
    || true
}

if [ ! -f "$PAYLOAD" ]; then
  echo "FAIL payload missing $PAYLOAD — unzip CORE zip into ~/downloads/secmon-clean first"
  issues 2 "payload missing"; exit 2
fi
# v3.6.9 fast path: ONE ssh hash-check; payload push skipped when
# verde already runs this exact payload. The old 6-ssh-round-trip push
# on EVERY tap (dashboard/status included) made buttons look dead.
LOCAL_HASH=$(sha256sum "$PAYLOAD" 2>/dev/null | awk '{print $1}')
# shellcheck disable=SC2086
REMOTE_STATE=$(ssh $SSH_OPTS "$VERDE_HOST" 'mkdir -p ~/bin ~/.cam-share && chmod 700 ~/.cam-share; sha256sum ~/bin/cam-share 2>/dev/null | awk "{print \$1}"; test -f ~/.cam-share/shares.json && echo store || echo nostore' 2>/dev/null)
REMOTE_HASH=$(printf '%s\n' "$REMOTE_STATE" | sed -n '1p')
REMOTE_STORE=$(printf '%s\n' "$REMOTE_STATE" | sed -n '2p')
if [ -n "$LOCAL_HASH" ] && [ "$LOCAL_HASH" = "$REMOTE_HASH" ]; then
  echo "[1/3] cam-share payload current on verde (hash match, push skipped)"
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
REMOTE_ENV="CAM_SHARE_CAM=http://127.0.0.1:8788 CAM_SHARE_PORT=18888"
case "$ACTION" in
  text)
    NUM=""; HOURS=24
    while [ $# -gt 0 ]; do case "$1" in
      --hours) HOURS="${2:-24}"; shift 2;;
      --hours=*) HOURS="${1#--hours=}"; shift;;
      *) [ -z "$NUM" ] && NUM="$1"; shift;; esac; done
    OUT=$(ssh $SSH_OPTS "$VERDE_HOST" "$REMOTE_ENV ~/bin/cam-share auto --hours $HOURS" 2>&1)
    RC=$?
    echo "$OUT" | redact
    LINK=$(printf '%s\n' "$OUT" | grep -Eo 'https?://[^ ]+/s/[A-Za-z0-9_-]+' | tail -1)
    PUB=0; printf '%s' "$OUT" | grep -q 'public-verified=True' && PUB=1
    if [ -n "$LINK" ] && [ "$PUB" = 1 ]; then
      if [ -n "$NUM" ]; then
        BODY="Verde cam (just the camera): $LINK"
        am start -a android.intent.action.SENDTO -d "smsto:$NUM" --es sms_body "$BODY" >/dev/null 2>&1 \
          && echo "OK PUBLIC-VERIFIED Messages opened prefilled — tap send" \
          || echo "WARN Messages intent failed — link on clipboard"
      fi
      printf '%s' "$LINK" | termux-clipboard-set 2>/dev/null && echo "link copied to Samsung clipboard LAST (hidden in CORE)"
      exit 0
    fi
    echo "FAIL public HTTPS not verified — link NOT texted (off-LAN viewer could not open it); run Public HTTPS check / Funnel setup, retry"
    issues 2 "verde text public-not-verified link-not-texted"
    exit 2 ;;
  create|auto)
    HOURS="${2:-24}"; [ "$ACTION" = "auto" ] && HOURS="${2:-24}"
    OUT=$(ssh $SSH_OPTS "$VERDE_HOST" "$REMOTE_ENV ~/bin/cam-share $ACTION --hours $HOURS" 2>&1)
    RC=$?
    echo "$OUT" | redact
    LINK=$(printf '%s\n' "$OUT" | grep -Eo 'https?://[^ ]+/s/[A-Za-z0-9_-]+' | tail -1)
    issues "$RC" "verde $ACTION rc=$RC link-hidden"
    [ -n "$LINK" ] && printf '%s' "$LINK" | termux-clipboard-set 2>/dev/null \
      && echo "link copied to Samsung clipboard (hidden in CORE)"
    exit "$RC" ;;
  dashboard|status|public|revoke|log|stop|list)
    ssh $SSH_OPTS "$VERDE_HOST" "$REMOTE_ENV ~/bin/cam-share $ACTION" 2>&1 | redact
    RC=${PIPESTATUS[0]}
    issues "$RC" "verde $ACTION rc=$RC storage+compute=verde dashboard=samsung"
    exit "$RC" ;;
  revoke-device)
    ID="${1:-}"
    ssh $SSH_OPTS "$VERDE_HOST" "$REMOTE_ENV ~/bin/cam-share revoke-device $ID" 2>&1 | redact
    RC=${PIPESTATUS[0]}
    issues "$RC" "verde revoke-device rc=$RC"
    exit "$RC" ;;
  *)
    echo "usage: cam-share-remote auto|create|text <number> --hours N|dashboard|status|public|revoke|revoke-device <id>|log|stop"
    exit 2 ;;
esac
