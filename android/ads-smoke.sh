#!/usr/bin/env bash
# Loads and opens one of Google's test ads in the app. Usage: ads-smoke.sh app.apk
set -euo pipefail
app=tr.com.keyboardheroes.tablet
mkdir -p screens
# Android explains full screen once per device, over the app; the checks need it out of the way.
adb shell settings put secure immersive_mode_confirmations confirmed
adb install -r "$1" >/dev/null
for _ in $(seq 1 30); do adb shell ping -c 1 -W 2 keyboardheroes.com.tr 2>&1 | grep -q '^PING' && break; sleep 2; done
adb logcat -c || true
adb shell am force-stop "$app"
adb shell am start -W -n "$app/.MainActivity" >/dev/null
for _ in $(seq 1 40); do
  pid=$(adb shell pidof "$app" | tr -d '\r') || true
  if [ -n "$pid" ]; then
    adb forward tcp:9222 "localabstract:webview_devtools_remote_$pid" >/dev/null 2>&1 || true
    if curl -s -m 5 http://127.0.0.1:9222/json | grep -q 'android-launcher'; then break; fi
  fi
  sleep 2
done
sleep 4
ok=0
node --experimental-websocket "$(dirname "$0")/ads-check.cjs" || ok=1
adb exec-out screencap -p > screens/test-ad.png
[ $ok = 0 ] || adb logcat -d --pid="$(adb shell pidof "$app" | tr -d '\r')" | cut -c1-260 | tail -150 || true
[ $ok = 0 ] || exit 1
adb shell dumpsys activity activities | grep -q 'com.google.android.gms.ads.AdActivity' || { echo 'FAIL the ad did not open'; exit 1; }
echo 'PASS a test ad loads and opens'
adb shell am force-stop "$app"
