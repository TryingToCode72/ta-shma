#!/usr/bin/env bash
# Runs on the GitHub emulator. Installs the debug app, fills it with real shows, and photographs
# every screen on three devices: the Qin F21 (480x640 keypad), a normal phone and the Unihertz Atom (240x432, touch only).
# Usage: capture.sh <apk> <outdir> <tour file>
set -u
APK=$1; OUT=$2; TOUR=$3
PKG=app.kosherpods
mkdir -p "$OUT"

sh_() { adb shell "$@"; }
waitlog() { # wait for the DemoActivity to say it finished
  for _ in $(seq 1 "${2:-60}"); do adb logcat -d -s TaShmaDemo:* | grep -q "done $1" && return 0; sleep 1; done
  echo "::warning::timeout waiting for $1"; }
demo() { adb logcat -b main -c; sh_ am start -W --activity-clear-task -n $PKG/.DemoActivity "$@" >/dev/null; }
seed() { demo --es cmd seed; waitlog seed 150; adb logcat -d -s TaShmaDemo:*; }
play() { demo --es cmd play --ei n "${1:-0}"; waitlog play 60; sleep "${2:-8}"; }
open_() { # open_ Screen [show title] [k=v;k=v]
  local a=(--es cmd open --es screen "$1")
  [ -n "${2:-}" ] && a+=(--es show "'$2'")
  [ -n "${3:-}" ] && a+=(--es extra "'$3'")
  demo "${a[@]}"; waitlog open 40; sleep "${4:-5}"; }
home() { sh_ am start -W -n $PKG/.MainActivity --activity-clear-task >/dev/null; sleep "${1:-4}"; }
key() { for k in "$@"; do sh_ input keyevent "$k"; sleep 0.4; done; }
typ() { sh_ input text "$1"; sleep 1.5; }
swipe_up() { local w=${SIZE%x*} h=${SIZE#*x}; sh_ input swipe $((w/2)) $((h*7/10)) $((w/2)) $((h*2/10)) 500; sleep 2.5; }
tap_text() { # tap the first view whose text or description contains $1
  sh_ uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1
  local xy; xy=$(python3 "$(dirname "$0")/find.py" /tmp/u.xml "$1") || { echo "::warning::no view '$1' on $DEV"; return 1; }
  sh_ input tap $xy; sleep "${2:-2}"; }
shot() {
  adb exec-out screencap -p > "$OUT/$DEV-$1.png"
  sh_ rm -f /sdcard/u.xml; sh_ uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml "$OUT/$DEV-$1.xml" >/dev/null 2>&1
  echo "shot $DEV-$1"; }

sh_ cmd overlay enable com.android.internal.systemui.navbar.gestural >/dev/null 2>&1   # the F21 has no on-screen buttons
[ "$(sh_ getprop ro.build.version.sdk | tr -d '\r')" -lt 29 ] && sh_ settings put secure immersive_mode_confirmations confirmed && sh_ settings put global policy_control 'immersive.navigation=*'
sh_ settings put global sysui_demo_allowed 1
airplane() { # enable or disable
  if [ "$(sh_ getprop ro.build.version.sdk | tr -d '\r')" -ge 30 ]; then sh_ cmd connectivity airplane-mode "$1"; else sh_ svc wifi "$2"; sh_ svc data "$2"; fi; }
clean_bar() { # tidy status bar, as in store screenshots
  sh_ am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0930 >/dev/null
  sh_ am broadcast -a com.android.systemui.demo -e command notifications -e visible false >/dev/null
  sh_ am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false >/dev/null; }
sh_ settings put secure show_ime_with_hard_keyboard 0
adb logcat -G 4M

for D in ${DEVICE:-f21:480x640:240 phone:720x1560:280}; do
  IFS=: read -r DEV SIZE DENS <<< "$D"
  sh_ wm size "$SIZE"; sh_ wm density "$DENS"; sleep 3
  clean_bar
  adb uninstall $PKG >/dev/null 2>&1
  adb install -r -g "$APK" >/dev/null || exit 1
  source "$TOUR"
  adb logcat -d -b crash > "$OUT/$DEV${PART:+-$PART}-crash.txt"
  adb logcat -d | grep -E "ANR in|FATAL|StrictMode|Choreographer.*Skipped" | tail -40 > "$OUT/$DEV${PART:+-$PART}-warnings.txt"
  sh_ dumpsys gfxinfo $PKG | sed -n '1,30p' > "$OUT/$DEV${PART:+-$PART}-gfx.txt"
  adb logcat -b crash -c
done
