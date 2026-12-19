#!/data/data/com.termux/files/usr/bin/bash
# Download the exact CORE version in the repo — never a stale APK.
# Download-only per Cody 2026-12-15: he installs the Update manually
# because the auto-opened installer hangs. This script never opens it.
# Tries the v<version> GitHub release first, then the successful build
# run for the current HEAD commit. Refuses to install anything else.
export GH_PAGER=cat
REPO="${CORE_REPO:-$HOME/downloads/secmon-clean}"
OUTDIR="${CORE_OUTDIR:-/sdcard/Download}"
cd "$REPO" || { echo "No repo at $REPO"; exit 1; }
VER="${1:-$(cat version.txt 2>/dev/null)}"
[ -n "$VER" ] || { echo "No version (version.txt missing)"; exit 1; }
WORK="$HOME/downloads/core-apk-v$VER"
rm -rf "$WORK"; mkdir -p "$WORK"
echo "CORE v$VER — fetching exact build..."

SRC=""
if gh release download "v$VER" -p '*.apk' -p 'SHA256SUMS.txt' -D "$WORK" --clobber 2>/dev/null; then
  SRC="GitHub release v$VER"
else
  HEAD_SHA=$(git rev-parse HEAD 2>/dev/null)
  ID=$(gh run list --workflow=build.yml --commit "$HEAD_SHA" --status success \
        --limit 1 --json databaseId -q '.[0].databaseId' 2>/dev/null)
  if [ -n "$ID" ] && gh run download "$ID" -n secmon-release -D "$WORK" 2>/dev/null; then
    SRC="successful build run $ID (HEAD $HEAD_SHA)"
  fi
fi
[ -n "$SRC" ] || { echo "v$VER build not finished/passed yet — nothing installed (no stale APK). Re-run after BUILD PASSED."; exit 1; }
echo "Source: $SRC"

APK=$(find "$WORK" -name 'app-release.apk' | head -1)
[ -n "$APK" ] || { echo "No signed app-release.apk in download:"; find "$WORK" -type f; exit 1; }

SUMS=$(find "$WORK" -name 'SHA256SUMS.txt' | head -1)
if [ -n "$SUMS" ]; then
  WANT=$(grep 'app-release.apk' "$SUMS" | awk '{print $1}' | head -1)
  GOT=$(sha256sum "$APK" | awk '{print $1}')
  [ -n "$WANT" ] && [ "$WANT" != "$GOT" ] && { echo "SHA256 mismatch — not installing."; exit 1; }
  [ -n "$WANT" ] && echo "SHA256 verified ✓"
fi

DEST="$OUTDIR/CORE-v$VER.apk"
mkdir -p "$OUTDIR" && cp -f "$APK" "$DEST" || { echo "Copy to $DEST failed"; exit 1; }
ls -lh "$DEST"
echo ""
echo "========================================"
echo "  CORE v$VER APK DOWNLOADED ✓"
echo "  Opening Download at exact APK file..."
echo "  Tap CORE-v$VER.apk → Update"
am start -a android.intent.action.VIEW -d "content://com.android.externalstorage.documents/document/primary%3ADownload%2FCORE-v$VER.apk" -t "application/vnd.android.package-archive" >/dev/null 2>&1 || am start -a android.intent.action.VIEW -d "file:///sdcard/Download" >/dev/null 2>&1 || termux-open "$OUTDIR" >/dev/null 2>&1 || true
echo "========================================"
