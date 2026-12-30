# Playing with the screen off, battery saving, the phone ending the app, and a long pause. Sourced by tour.sh for PART=c.
# Results: <device>-background.txt
B="$OUT/$DEV-background.txt"; : > "$B"
say() { echo "$*" | tee -a "$B"; }
place() { sh_ "run-as $M sh -c 'cat shared_prefs/kosherpods_place.xml 2>/dev/null || cat shared_prefs/*place*.xml'" | grep -o 'name="ms" value="[0-9]*' | grep -o '[0-9]*$' | tail -1; }
moves() { # moves <name> <seconds>: does the place move on by at least two thirds of that time?
  local a b; a=$(place); sleep "$2"; b=$(place); a=${a:-0}; b=${b:-0}
  if [ $((b - a)) -ge $(($2 * 660)) ]; then say "PASS $1: $((b - a)) ms in $2 s"; else say "FAIL $1: $((b - a)) ms in $2 s"; fi; }
alive() { sh_ pidof $M | tr -d '\r'; }
service() { sh_ dumpsys activity services $M | grep -c "ServiceRecord.*PlayerService"; }

for i in 1 2 3; do sh_ am force-stop $M; sleep 2; say "cold start $(sh_ am start -W -n $M/.MainActivity | grep TotalTime | tr -d '\r')"; sleep 4; done
play 0 12
say "memory while playing: $(sh_ dumpsys meminfo $M | grep -m1 -E '^ *TOTAL' | tr -s ' ' | tr -d '\r')"
sh_ dumpsys battery unplug
key KEYCODE_HOME; moves "another app in front" 24
key KEYCODE_SLEEP; sleep 2; moves "screen off" 24
sh_ dumpsys deviceidle force-idle >/dev/null; say "doze: $(sh_ dumpsys deviceidle get deep | tr -d '\r')"; moves "deep sleep" 45
sh_ dumpsys deviceidle unforce >/dev/null; sh_ settings put global low_power 1; sleep 3; moves "battery saver" 24
sh_ settings put global low_power 0; key KEYCODE_WAKEUP; sh_ wm dismiss-keyguard; sleep 2

# the phone ends the app in the middle of an episode
sh_ "run-as $M kill -9 $(alive)"; sleep 4; say "ended by the phone, alive: [$(alive)]"
home 7; shot c1-cut-short; tap_text "Allow" 4; shot c2-android-asks
key KEYCODE_BACK; open_ SettingsActivity "" "" 4; shot c3-settings
sh_ dumpsys deviceidle whitelist +$M >/dev/null; open_ SettingsActivity "" "" 4; shot c4-settings-allowed; sh_ dumpsys deviceidle whitelist -$M >/dev/null

# limited in the battery settings
sh_ cmd appops set $M RUN_ANY_IN_BACKGROUND ignore
play 0 12; key KEYCODE_HOME; moves "limited by the listener (expected to stop)" 24; say "alive: [$(alive)] service: $(service)"
sh_ "run-as $M sh -c 'rm -f shared_prefs/kosherpods_awake.xml.bak; cat shared_prefs/kosherpods_awake.xml'" >> "$B"
sh_ am start -n $M/.MainActivity >/dev/null; sleep 6; shot c5-limited; open_ SettingsActivity "" "" 4; shot c6-settings-limited
sh_ cmd appops set $M RUN_ANY_IN_BACKGROUND allow

# a pause of more than ten minutes with the screen off, then Play on the headset
play 0 14; key KEYCODE_HOME; key KEYCODE_SLEEP; key KEYCODE_MEDIA_PAUSE; sleep 8; say "paused at $(place), service: $(service)"
for i in 1 2 3 4 5 6 7 8 9 10 11 12 13; do sleep 57; done
say "after 12 minutes, alive: [$(alive)] service: $(service)"
key KEYCODE_MEDIA_PLAY; sleep 14; moves "Play on the headset after a long pause" 20; say "service: $(service)"
key KEYCODE_WAKEUP; sh_ wm dismiss-keyguard; sh_ cmd statusbar expand-notifications; sleep 2; shot c7-notification; sh_ cmd statusbar collapse
sh_ dumpsys battery reset
