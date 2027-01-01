#!/usr/bin/env bash
# Kills the WebView page and then the app itself on an emulator. The app must
# reopen the launcher after the first and name the reason after the second.
set -euo pipefail
app=tr.com.keyboardheroes.tablet
mkdir -p screens
adb root >/dev/null; sleep 3; adb wait-for-device
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global "$s" 0; done
screen() { adb shell 'uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml' || true; }
expect() {
  for _ in $(seq 1 25); do
    if screen | grep -qE "$2"; then adb exec-out screencap -p > "screens/$1.png"; echo "PASS $1"; return; fi
    sleep 2
  done
  adb exec-out screencap -p > "screens/$1-failed.png"; echo "FAIL $1"
  screen | grep -oE 'text="[^"]+"' | head -40 || true
  adb logcat -d | grep -iE 'AndroidRuntime|chromium|keyboardheroes|ActivityManager: (Process|Killing)' | tail -50 || true
  exit 1
}
# Android explains full screen once per device, over the app; the checks need it out of the way.
adb shell settings put secure immersive_mode_confirmations confirmed
adb install -r "$1"
# The emulator's network comes up a little after the system.
for _ in $(seq 1 30); do adb shell ping -c 1 -W 2 keyboardheroes.com.tr 2>&1 | grep -q '^PING' && break; sleep 2; done
adb shell am start -W -n "$app/.MainActivity"
expect launcher 'KEYBOARD HEROES'
# The phone is upright; the app must open sideways from its first screen.
turn=$(screen | grep -oE 'rotation="[0-9]"' | head -1)
echo "$turn"
case "$turn" in 'rotation="1"'|'rotation="3"') ;; *) echo "FAIL the app opened upright"; exit 1;; esac
echo "PASS opens in landscape"
before=$(adb shell pidof "$app" | tr -d '\r')
renderer=$(adb shell ps -A -o PID,NAME | grep -E 'webview.*sandboxed_process' | awk '{print $1}' | head -1 || true)
echo "app $before renderer $renderer"
# Android 8 may run the page inside the app itself; then there is no page to lose alone.
if [ -z "$renderer" ] && [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -lt 28 ]; then
  adb shell ps -A -o PID,NAME | grep -iE 'webview|keyboardheroes' || true
  echo 'SKIP page-lost'; exit 0
fi
test -n "$renderer"
adb shell kill -9 "$renderer"
sleep 4
after=$(adb shell pidof "$app" | tr -d '\r')
test "$before" = "$after" || { echo "FAIL the app process died with its page"; exit 1; }
fresh=$(adb shell ps -A -o PID,NAME | grep -E 'webview.*sandboxed_process' | awk '{print $1}' | head -1)
echo "new renderer $fresh"
test -n "$fresh" && test "$fresh" != "$renderer"
# The new page's title counts too: Android does not always describe the inside of a second
# WebView to uiautomator. The title is there only once the page itself has loaded.
expect page-lost-launcher-back 'KEYBOARD HEROES|text="Keyboard Heroes — Android'
# Only Android 11 and later tell an app why it closed.
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -lt 30 ]; then echo 'SKIP native-crash-explained'; exit 0; fi
# A native crash cannot be caught. The next start explains it once.
adb shell kill -SEGV "$after"
sleep 4
adb shell am start -W -n "$app/.MainActivity"
expect native-crash-explained 'The game closed last time|Oyun geçen sefer kapandı'
