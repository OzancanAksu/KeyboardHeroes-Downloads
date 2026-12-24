#!/usr/bin/env bash
# Starts the Play version on a connected device or emulator and checks the
# launcher, the Back button and the offline screen. Usage: play-smoke.sh app.apk
set -euo pipefail
app=tr.com.keyboardheroes.tablet
mkdir -p screens
screen() { adb exec-out uiautomator dump /dev/tty 2>/dev/null || true; }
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
  adb logcat -d -t 200 '*:E' || true
  exit 1
}
adb install -r "$1"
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
