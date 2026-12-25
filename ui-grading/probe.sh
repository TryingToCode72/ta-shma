O=shots; P=app.kosherpods
s() { adb shell "$@"; }
s settings put secure immersive_mode_confirmations confirmed
[ "$POLICY" = immersive ] && s settings put global policy_control 'immersive.navigation=*'
s wm size 240x432; s wm density 120; s settings put secure show_ime_with_hard_keyboard 0; sleep 3
adb install -r -g android/app/build/outputs/apk/debug/app-debug.apk
s am start -W -n $P/.DemoActivity --es cmd seed; for i in $(seq 120); do adb logcat -d -s TaShmaDemo:* | grep -q "done seed" && break; sleep 1; done
snap() { adb exec-out screencap -p > $O/$1.png; s dumpsys window windows > $O/$1-window.txt; s dumpsys input > $O/$1-input.txt; }
s am start -W --activity-clear-task -n $P/.DemoActivity --es cmd open --es screen EpisodesActivity --es show "'18Forty Podcast'"; sleep 9
s input keyevent KEYCODE_MENU; sleep 3; snap 1-menu
s dumpsys gfxinfo $P | sed -n 1,30p > $O/gfx1.txt; sleep 5; s dumpsys gfxinfo $P | sed -n 1,30p > $O/gfx2.txt
PID=$(s pidof $P | tr -d '\r'); s run-as $P kill -3 $PID; sleep 1; s "cat /data/anr/* 2>/dev/null" | head -80 > $O/trace.txt
s input keyevent KEYCODE_DPAD_DOWN; sleep 1; snap 2-down
s input keyevent KEYCODE_BACK; sleep 2; snap 3-back
adb logcat -d | tail -400 > $O/log.txt
# the same with another app's dialog, to tell the app from the emulator
s am force-stop $P; s am start -W -a android.settings.DATE_SETTINGS; sleep 3
s am start -W -a android.settings.SOUND_SETTINGS; sleep 3; s input keyevent KEYCODE_DPAD_DOWN; sleep 1; snap 4-settings
