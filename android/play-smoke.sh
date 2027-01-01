#!/usr/bin/env bash
# Starts the Play version on a connected device or emulator and checks the
# launcher, the Back button and the offline screen. Usage: play-smoke.sh app.apk
set -euo pipefail
app=tr.com.keyboardheroes.tablet
mkdir -p screens
screen() { adb shell 'uiautomator dump /sdcard/kh-ui.xml >/dev/null 2>/sdcard/kh-ui.err && cat /sdcard/kh-ui.xml' || true; }
# Address and title of the page inside the app, from the debug build's WebView.
page() {
  local pid
  pid=$(adb shell pidof "$app" | tr -d '\r') || return 0
  adb forward tcp:9222 "localabstract:webview_devtools_remote_$pid" >/dev/null 2>&1 || return 0
  curl -s -m 5 http://127.0.0.1:9222/json | grep -E '"(title|url)"' || true
}
# expect NAME PATTERN: waits until the visible text matches.
expect() {
  for _ in $(seq 1 30); do
    if screen | grep -qE "$2"; then
      adb exec-out screencap -p > "screens/$1.png"
      echo "PASS $1"
      return
    fi
    sleep 2
  done
  adb exec-out screencap -p > "screens/$1-failed.png"
  echo "FAIL $1: expected $2, visible text:"
  screen | grep -oE '(text|content-desc)="[^"]+"' || true
  adb shell cat /sdcard/kh-ui.err || true
  echo "page:"; page
  adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true
  adb shell ping -c 2 -W 3 keyboardheroes.com.tr || true
  adb logcat -d | grep -iE 'chromium|cr_|AndroidRuntime|keyboardheroes' | tail -60 || true
  exit 1
}
# uiautomator waits for a still screen, so spinners and transitions are off.
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb shell settings put global "$scale" 0
done
# Android explains full screen once per device, over the app; the checks need it out of the way.
adb shell settings put secure immersive_mode_confirmations confirmed
adb install -r "$1"
# The emulator's network comes up a little after the system.
for _ in $(seq 1 30); do adb shell ping -c 1 -W 2 keyboardheroes.com.tr 2>&1 | grep -q '^PING' && break; sleep 2; done
adb shell am start -W -n "$app/.MainActivity"
expect launcher 'KEYBOARD HEROES'
adb shell input keyevent BACK
expect back-asks-before-closing 'Close the app\?'
adb shell am force-stop "$app"
adb shell cmd connectivity airplane-mode enable
sleep 5
adb shell am start -W -n "$app/.MainActivity"
expect offline 'No connection'
adb shell cmd connectivity airplane-mode disable
sleep 10
# Retry returns to the launcher once the connection is back.
bounds=$(screen | grep -oE 'resource-id="[^"]*status_retry"[^>]*bounds="[^"]+"' | grep -oE '[0-9]+' | tail -4 | xargs)
read -r left top right bottom <<< "$bounds"
adb shell input tap $(((left + right) / 2)) $(((top + bottom) / 2))
expect retry-recovers 'KEYBOARD HEROES'
# Google sign-in: the bridge exists, and the browser's answer reaches the open page.
page >/dev/null
ask() { node --experimental-websocket "$(dirname "$0")/google-check.cjs" "$1"; }
ask 'typeof KeyboardHeroesAndroid.googleSignIn==="function"&&(window.khGoogle={receive:a=>window.answer=a},true)'
ask 'KeyboardHeroesAndroid.hasRewards()===true&&KeyboardHeroesAndroid.hasStore()===true'
back() { adb shell "am start -W -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d 'tr.com.keyboardheroes.tablet:/google?$1'"; }
back 'code=test-1.x'
ask 'window.answer?.code==="test-1.x"'
back 'code=%27%2Balert(1)'
ask 'window.answer?.error==="failed"'
echo 'PASS google-answer'
