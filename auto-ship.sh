#!/data/data/com.termux/files/usr/bin/bash
# Auto-ship newest secmon-clean zip in ~/downloads: unzip, commit, push, watch, download APK, log output.
set -o pipefail
ZIP=$(ls -t ~/downloads/secmon-clean-v*.zip 2>/dev/null | head -1)
[ -n "$ZIP" ] || { echo "no secmon-clean zip in ~/downloads"; exit 1; }
echo "shipping $ZIP" | tee ~/downloads/ship-output.txt
cd ~/downloads/secmon-clean && unzip -qo "$ZIP" && cp -f clean-ship.sh ~/ 2>/dev/null
bash ~/clean-ship.sh 2>&1 | tee -a ~/downloads/ship-output.txt
APK=$(find ~/downloads/clean-apk -name 'app-debug.apk' | head -1)
[ -n "$APK" ] && echo "APK $APK" | tee -a ~/downloads/ship-output.txt && termux-open "$APK"
