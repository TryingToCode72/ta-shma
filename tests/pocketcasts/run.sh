#!/usr/bin/env bash
# On the GitHub emulator: imports each file as if shared from Pocket Casts, checks what was saved, takes pictures.
# Usage: run.sh <apk> <files made by make.py> <outdir>
set -u
APK=$1; IN=$2; OUT=$3; HERE=$(dirname "$0"); M=app.kosherpods; FAIL=0
mkdir -p "$OUT"
shot() { sleep 1.5; adb exec-out screencap -p > "$OUT/$1.png"; echo "shot $1"; }
dump() { adb shell rm -f /sdcard/u.xml; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1; }
await() { for _ in $(seq 1 "$2"); do dump; grep -q "$1" /tmp/u.xml && return 0; sleep 2; done; echo "FAIL never saw '$1'"; cp /tmp/u.xml "$OUT/timeout.xml"; shot "timeout-$RANDOM"; FAIL=1; return 1; }
tap() { dump; adb shell input tap $(python3 "$HERE/../../ui-grading/find.py" /tmp/u.xml "$1"); }
fresh() {
  adb uninstall $M >/dev/null 2>&1; adb install -r -g "$APK" >/dev/null || exit 1
  adb shell run-as $M mkdir -p files/demo
  for f in android.zip ios.zip shows.opml junk.zip evil.zip; do adb push -q "$IN/$f" /data/local/tmp/ >/dev/null; adb shell chmod 644 /data/local/tmp/$f; adb shell run-as $M cp /data/local/tmp/$f files/demo/$f; done; }
share() { adb shell am start -W -n $M/.ImportActivity --activity-clear-task -a android.intent.action.SEND -t application/zip --eu android.intent.extra.STREAM content://$M.demo/$1 >/dev/null; }
check() { # check <label> <expect>
  adb shell am force-stop $M; rm -rf /tmp/prefs; mkdir -p /tmp/prefs
  for f in kosherpods kosherpods_progress kosherpods_library; do adb exec-out run-as $M cat shared_prefs/$f.xml > /tmp/prefs/$f.xml 2>/dev/null; grep -q "<map" /tmp/prefs/$f.xml || rm -f /tmp/prefs/$f.xml; done
  echo "== $1"; python3 "$HERE/check.py" "$IN/$2" /tmp/prefs || FAIL=1; }

adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural >/dev/null 2>&1
size() { adb shell wm size "$1"; adb shell wm density "$2"; sleep 3; }

size 480x640 240
fresh
adb shell am start -W -n $M/.ImportActivity >/dev/null; sleep 3; shot f21-1-start
adb shell input keyevent KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN; shot f21-1-start-button
share android.zip
if await "Ready to bring over" 60; then
  shot f21-2-preview; adb shell input keyevent KEYCODE_6; shot f21-2-preview-below
  adb shell input keyevent --longpress KEYCODE_4; tap "Import" ; shot f21-3-working
  await "All done" 120; shot f21-4-done; adb shell input keyevent KEYCODE_6; shot f21-4-done-below; check android expect.json
  share android.zip; await "Ready to bring over" 60; adb shell input keyevent KEYCODE_DPAD_CENTER; await "All done" 120; check "same file again, with the keypad" expect.json
fi
size 720x1560 280
fresh; share ios.zip
if await "Ready to bring over" 60; then shot phone-2-preview; tap Import; await "All done" 120; shot phone-4-done; check iphone expect.json; fi
adb shell am start -W -n $M/.MainActivity >/dev/null; sleep 12; shot phone-5-home
fresh; share shows.opml
if await "Ready to bring over" 60; then shot phone-6-opml; tap Import; await "All done" 60; check opml expect-opml.json; fi
share junk.zip; await "isn't a file from Pocket Casts\|isn&apos;t a file from Pocket Casts" 30 && shot phone-7-junk
share evil.zip; await "isn't a file from Pocket Casts\|isn&apos;t a file from Pocket Casts" 15 && echo "ok   endless view refused"
# stopped by Android in the middle of an import
adb shell am force-stop $M; adb shell "run-as $M sh -c \"sed -i 's#<map>#<map><int name=\\\"importLeft\\\" value=\\\"3\\\" />#' shared_prefs/kosherpods_library.xml; grep -c importLeft shared_prefs/kosherpods_library.xml\""
adb shell am start -W -n $M/.MainActivity >/dev/null; await "was cut off" 4 && shot phone-8-cut-off
adb shell am start -W -n $M/.ImportActivity >/dev/null; await "was cut off" 5 && shot phone-9-cut-off
share android.zip; await "Ready to bring over" 60; tap Import
for _ in $(seq 1 40); do adb exec-out run-as $M cat shared_prefs/kosherpods_progress.xml 2>/dev/null | grep -q 'p:' && break; sleep 0.2; done
adb shell am force-stop $M; echo "stopped midway, unfinished mark: $(adb exec-out run-as $M cat shared_prefs/kosherpods_library.xml | grep -c importLeft)"
share android.zip; await "Ready to bring over" 60; tap Import; await "All done" 120; check "after being stopped midway" expect.json
grep -q importLeft /tmp/prefs/kosherpods_library.xml && { echo "FAIL still marked as unfinished"; FAIL=1; }
adb logcat -d -b crash > "$OUT/crash.txt"; [ -s "$OUT/crash.txt" ] && { echo "FAIL crashes"; cat "$OUT/crash.txt"; FAIL=1; }
[ $FAIL = 0 ] && echo "ALL PASSED" || echo "SOMETHING FAILED"
exit $FAIL
