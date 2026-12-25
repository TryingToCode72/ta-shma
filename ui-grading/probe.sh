O=shots; P=app.kosherpods
s() { adb shell "$@"; }
s wm size 720x1560; s wm density 280; sleep 2
adb install -r -g android/app/build/outputs/apk/debug/app-debug.apk
s am start -W -n $P/.DemoActivity --es cmd seed; for i in $(seq 120); do adb logcat -d -s TaShmaDemo:* | grep -q "done seed" && break; sleep 1; done
s am start -W -n $P/.DemoActivity --es cmd play --ei n 0; sleep 12
s input keyevent KEYCODE_HOME; sleep 1; s cmd statusbar expand-settings; sleep 3; adb exec-out screencap -p > $O/1-playing.png
s cmd statusbar collapse; s input keyevent KEYCODE_MEDIA_STOP; sleep 3; s am kill $P; sleep 2
s cmd statusbar expand-settings; sleep 3; adb exec-out screencap -p > $O/2-card.png
s uiautomator dump /sdcard/u.xml; adb pull -q /sdcard/u.xml $O/card.xml; s dumpsys media_session > $O/session.txt
XY=$(python3 - <<'Y'
import re
x=open('shots/card.xml').read()
for d in ('Play','Resume'):
    m=re.search(r'content-desc="%s[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'%d,x)
    if m: a=list(map(int,m.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
Y
)
echo "play button at $XY" > $O/tap.txt; [ -n "$XY" ] && s input tap $XY; sleep 10; adb exec-out screencap -p > $O/3-resumed.png; s dumpsys media_session > $O/session2.txt
s dumpsys activity services $P > $O/services.txt
adb logcat -d | grep -iE "ResumeMedia|MediaResume|BrowseService|MediaBrowserS|AndroidRuntime|kosherpods.*(denied|refus)|ForegroundService" | tail -80 > $O/log.txt
