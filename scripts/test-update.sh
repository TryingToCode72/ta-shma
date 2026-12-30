#!/usr/bin/env bash
# Runs on the GitHub emulator (update-test.yml): updates a real, signed copy of the app over the air, from a
# local copy of the releases page. Usage: test-update.sh <folder with old.apk and releases/N> <outdir>
set -u
IN=$1; OUT=$2; PKG=app.kosherpods; FAIL=0
HERE=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$OUT" "$IN/www/releases/latest/download" "$IN/www/releases/download"
(cd "$IN/www" && exec python3 -m http.server 8000 >"$OUT/server.log" 2>&1) &
SERVER=$!
trap 'kill $SERVER' EXIT

ver() { adb shell dumpsys package $PKG | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -1; }
born() { adb shell dumpsys package $PKG | grep -m1 firstInstallTime; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml "$OUT/$1.xml" >/dev/null 2>&1; }
tap() { # tap the first thing that says one of these, waiting for it
  for _ in $(seq 1 12); do
    adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1
    for t in "$@"; do xy=$(python3 "$HERE/../ui-grading/find.py" /tmp/u.xml "$t") && { adb shell input tap $xy; return 0; }; done
    sleep 1
  done; echo "no '$*' on the screen"; return 1; }
publish() { # publish <n>: make it the latest release
  mkdir -p "$IN/www/releases/download/build-$1"
  cp "$IN/$1/TaShma.apk" "$IN/www/releases/download/build-$1/"; cp "$IN/$1/update.json" "$IN/www/releases/latest/download/"; }
is() { if [ "$2" = "$3" ]; then echo "PASS $1"; else echo "FAIL $1: wanted '$3', got '$2'"; FAIL=1; fi | tee -a "$OUT/result.txt"; [ "$2" = "$3" ] || FAIL=1; }
wait_ver() { for _ in $(seq 1 30); do [ "$(ver)" = "$1" ] && return; sleep 1; done; }
launch() { adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep "${1:-6}"; }

# Android 12 and later let the app update itself without asking again; older ones ask every time
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
confirm() { [ "$SDK" -ge 31 ] || { sleep 4; tap "Install"; }; }

adb root >/dev/null; adb wait-for-device; sleep 3
adb shell wm size 480x640; adb shell wm density 240; sleep 3
adb install -g "$IN/old.apk" || exit 1
BORN=$(born)

echo "--- nothing published yet: no offer"
launch 10; shot 1-no-release; is "no release, no offer" "$(grep -c 'Update to' "$OUT/1-no-release.xml")" 0
adb shell am force-stop $PKG; adb shell rm -f /data/data/$PKG/shared_prefs/kosherpods_update.xml

echo "--- first update: Android asks to allow it"
publish 1; launch 10; shot 2-offer
is "offer shown" "$(grep -c 'Update to' "$OUT/2-offer.xml")" 1
tap "Update"; sleep 6; shot 3-android-asks
tap "Settings"; sleep 3; shot 4-allow
tap "Allow from this source"; sleep 2; shot 5-allowed
if [ "$SDK" -ge 31 ]; then tap "Update"; else adb shell input keyevent KEYCODE_BACK; sleep 3; shot 6-confirm; tap "Install"; fi
wait_ver 200; sleep 4; is "first update installed" "$(ver)" 200
is "data kept" "$(born)" "$BORN"
adb shell cmd statusbar expand-notifications; sleep 3; shot 7-updated; adb shell cmd statusbar collapse
is "says it was updated" "$(grep -c 'was updated' "$OUT/7-updated.xml")" 1

echo "--- a release signed with another key must be refused"
publish 3; adb shell rm -f /data/data/$PKG/shared_prefs/kosherpods_update.xml; adb shell am force-stop $PKG; launch 10; tap "Update"; confirm; sleep 10; shot 8-wrong-key
is "wrong key refused" "$(ver)" 200

echo "--- a damaged download must be refused"
publish 2; echo x >> "$IN/www/releases/download/build-2/TaShma.apk"
adb shell am force-stop $PKG; adb shell rm -f /data/data/$PKG/shared_prefs/kosherpods_update.xml; launch 10; tap "Update"; sleep 6; shot 9-damaged
is "damaged refused" "$(ver)" 200

echo "--- second update: one press"
publish 2; adb shell am force-stop $PKG; launch 6; tap "Update"; confirm; wait_ver 300; is "second update installed" "$(ver)" 300
adb shell am force-stop $PKG; launch 6; adb shell am start -n $PKG/.SettingsActivity; sleep 3
for _ in 1 2 3 4 5 6; do adb shell input swipe 240 480 240 180 400; sleep 1; shot 10-settings; grep -q "app update" "$OUT/10-settings.xml" && break; done
tap "Check for app update"; sleep 3; shot 11-newest
adb logcat -d -b crash > "$OUT/crash.txt"; is "no crashes" "$(grep -c $PKG "$OUT/crash.txt")" 0
exit $FAIL
