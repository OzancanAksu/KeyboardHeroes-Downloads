#!/usr/bin/env bash
# Opens the app on a phone with a camera hole, a tablet and an unfolded foldable, all on one
# emulator, and checks turning, resizing and the edges. Usage: layout-smoke.sh app.apk
set -euo pipefail
app=tr.com.keyboardheroes.tablet
here=$(dirname "$0")
mkdir -p screens
adb root >/dev/null; sleep 3; adb wait-for-device
hole=com.android.internal.display.cutout.emulation.tall
# The emulated phone itself must have no hole (pixel_3a), or it would stay on the tablet.
finish() {
  adb shell cmd overlay disable "$hole" || true
  adb shell wm size reset; adb shell wm density reset
  adb shell settings put system user_rotation 0; adb shell settings put system accelerometer_rotation 1
}
trap finish EXIT
shot() { adb exec-out screencap -p > "screens/$1.png"; }
turn() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"; sleep 4; }
# The orientation the display really shows: 1 upright, 2 sideways.
shown() {
  adb shell dumpsys window displays | tr -d '\r' | grep -oE 'cur=[0-9]+x[0-9]+' | head -1 \
    | awk -F'[=x]' '{ print ($2 > $3) ? 2 : 1 }'
}
must_show() { local is; is=$(shown); [ "$is" = "$1" ] || { shot "$2-failed"; echo "FAIL $2: orientation $is, expected $1"; exit 1; }; echo "PASS $2"; }
start() {
  adb shell am force-stop "$app"
  adb shell am start -W -n "$app/.MainActivity" >/dev/null
  for _ in $(seq 1 40); do
    pid=$(adb shell pidof "$app" | tr -d '\r') || true
    if [ -n "$pid" ]; then
      adb forward tcp:9222 "localabstract:webview_devtools_remote_$pid" >/dev/null 2>&1 || true
      # The title appears with the page itself, not while it is still on its way.
      if curl -s -m 5 http://127.0.0.1:9222/json | grep -q 'android-launcher'; then sleep 4; return; fi
    fi
    sleep 2
  done
  shot start-failed; echo 'FAIL the launcher did not open'; exit 1
}
check() { node --experimental-websocket "$here/layout-check.cjs" "$1" "$2" "$api"; shot "$3"; }

# Android explains full screen once per device, over the app; the checks need it out of the way.
adb shell settings put secure immersive_mode_confirmations confirmed
adb install -r "$1" >/dev/null
for _ in $(seq 1 30); do adb shell ping -c 1 -W 2 keyboardheroes.com.tr 2>&1 | grep -q '^PING' && break; sleep 2; done

api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
# Android 8 knows no camera holes at all.
phone=phone
if [ "$api" -lt 28 ]; then phone=phone-no-hole; else adb shell cmd overlay enable "$hole"; sleep 5; fi
start
must_show 2 'phone plays sideways'
check menu $phone phone-menu
check combat $phone phone-combat
check menu $phone phone-menu-again
if [ $phone = phone ]; then adb shell cmd overlay disable "$hole"; sleep 5; fi

adb shell wm size 1600x2560; adb shell wm density 320; sleep 3
turn 0; start
must_show 1 'tablet stays upright'
check menu tablet tablet-upright
before=$(adb shell pidof "$app" | tr -d '\r')
turn 1
must_show 2 'tablet turns'
check menu tablet tablet-sideways
check combat tablet tablet-combat
[ "$before" = "$(adb shell pidof "$app" | tr -d '\r')" ] || { echo 'FAIL turning restarted the app'; exit 1; }

# Folding: the same open app moves from the narrow outer display to the wide inner one.
adb shell wm size 1080x2424; adb shell wm density 420; turn 0; start
must_show 2 'folded plays sideways'
adb shell wm size 1840x2208; sleep 5; turn 0
must_show 1 'unfolded turns freely'
check menu tablet unfolded
adb shell wm size 1080x2424; sleep 5
must_show 2 'folded again plays sideways'
