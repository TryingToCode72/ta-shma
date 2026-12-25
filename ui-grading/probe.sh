O=shots; P=app.kosherpods
s() { adb shell "$@"; }
s settings put secure immersive_mode_confirmations confirmed
[ "$POLICY" = immersive ] && s settings put global policy_control 'immersive.navigation=*'
s wm size 240x432; s wm density 120; s settings put secure show_ime_with_hard_keyboard 0; sleep 3
adb install -r -g android/app/build/outputs/apk/debug/app-debug.apk
s am start -W -n $P/.DemoActivity --es cmd seed; for i in $(seq 120); do adb logcat -d -s TaShmaDemo:* | grep -q "done seed" && break; sleep 1; done
snap() { adb exec-out screencap -p > $O/$1.png; s dumpsys window windows > $O/$1-window.txt; s dumpsys input > $O/$1-input.txt; }
s am start -W --activity-clear-task -n $P/.DemoActivity --es cmd open --es screen EpisodesActivity --es show "'18Forty Podcast'"; sleep 9
adb logcat -c
for n in $(seq 1 16); do
  s input keyevent KEYCODE_MENU; sleep 3
  s dumpsys window windows | grep -m1 mCurrentFocus | sed "s/^/$n open  /" >> $O/loop.txt
  s input keyevent KEYCODE_BACK; sleep 1.2
  s dumpsys window windows | grep -m1 mCurrentFocus | sed "s/^/$n back  /" >> $O/loop.txt
done
adb logcat -d | grep -E "Sheet without focus|no window focus" > $O/log.txt
adb exec-out screencap -p > $O/end.png
