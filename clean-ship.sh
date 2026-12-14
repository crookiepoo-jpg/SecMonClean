#!/data/data/com.termux/files/usr/bin/bash
# SecMonClean ship: commit, push, watch build, download APK.
set -e
cd ~/downloads/secmon-clean
git add -A
git diff --cached --quiet || git commit -qm "ship $(cat version.txt 2>/dev/null || echo update)"
git push
sleep 8
RUN=$(gh run list --repo crookiepoo-jpg/SecMonClean --limit 1 --json databaseId -q '.[0].databaseId')
echo "watching run $RUN"
gh run watch $RUN --repo crookiepoo-jpg/SecMonClean --exit-status
rm -rf ~/downloads/clean-apk
gh run download $RUN --repo crookiepoo-jpg/SecMonClean -D ~/downloads/clean-apk
find ~/downloads/clean-apk -name 'app-debug.apk'
echo "BUILD PASSED - install the APK above (uninstall old SecMon first if signature mismatch)"
