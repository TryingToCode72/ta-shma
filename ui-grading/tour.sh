# Screens photographed for each device. Sourced by capture.sh. PART=a or b does half of them, so two
# emulators can share the work.
M=app.kosherpods
seed
if [ "${PART:-}" = c ]; then source "$(dirname "$0")/background.sh"; fi
if [ "${PART:-a}" = a ]; then
sh_ "run-as $M sh -c 'cp shared_prefs/kosherpods.xml /data/data/$M/keep.xml'"      # followed shows, put back after the first-run shot
sh_ am force-stop $M; sh_ "run-as $M sh -c 'sed -i /mine/,/set.$/d shared_prefs/kosherpods.xml; rm -f shared_prefs/kosherpods_library.xml.bak'"
home 7; shot 01-first-run
sh_ am force-stop $M; sh_ "run-as $M sh -c 'cp keep.xml shared_prefs/kosherpods.xml'"
play 0 10; shot 10-player
swipe_up; shot 11-player-below
play 0 3; key KEYCODE_2; sleep 2; shot 12-player-speed
sh_ dumpsys window | grep -E "mCurrentFocus|mFocusedApp|mFocusedWindow" > "$OUT/$DEV-focus.txt"; key KEYCODE_BACK; sleep 1; sh_ dumpsys window | grep -E "mCurrentFocus|mFocusedWindow" >> "$OUT/$DEV-focus.txt"
key KEYCODE_7; sleep 2; shot 13-player-sleep; key KEYCODE_BACK
key KEYCODE_MENU; sleep 2; shot 14-player-menu; key KEYCODE_BACK
sh_ input keyevent --duration 1500 KEYCODE_3 || true; sleep 1; shot 15-player-held-3
home 8; shot 02-home
swipe_up; shot 03-home-scrolled; swipe_up; swipe_up; shot 04-home-end
home 3; key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN; sleep 1; shot 05-home-keypad-focus
key KEYCODE_2; sleep 5; shot 20-browse
swipe_up; shot 21-browse-scrolled
key KEYCODE_STAR; typ chanuka; sleep 2; shot 22-search
key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN; shot 23-search-focus
open_ ShowListActivity "" "topic=halacha" 6; shot 24-topic
open_ ShowListActivity "" "topic=hebrew" 6; shot 25-topic-hebrew
open_ ShowListActivity "" "topic=all;pick=true;find=true" 5; typ rabbi; sleep 1; shot 26-first-run-search
home 2; swipe_up; key KEYCODE_3; sleep 4; shot 30-library
swipe_up; shot 31-library-scrolled
home 2; key KEYCODE_3; sleep 2; tap_text "Show as grid" 3; shot 32-library-grid; tap_text "Show as list" 1
open_ ShowListActivity "" "topic=mine;find=true" 4; shot 33-library-search
open_ EpisodeListActivity "" "mode=started" 4; shot 34-unfinished
fi
if [ "${PART:-b}" = b ]; then
play 0 6
open_ EpisodesActivity "Behind the Bima" "" 9; shot 40-show
swipe_up; shot 41-show-scrolled
open_ EpisodesActivity "18Forty" "" 8; shot 42-show-noart
key KEYCODE_MENU; sleep 2; shot 43-show-menu; key KEYCODE_BACK
key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN; sleep 1; shot 44-show-keypad-focus
if [ "$DEV" = atom ]; then sh_ input swipe 90 330 90 330 1200; else sh_ input keyevent --longpress KEYCODE_DPAD_CENTER; fi; sleep 2; shot 45-episode-menu; tap_text "Episode details" 5 || { swipe_up; tap_text "Episode details" 5; }; shot 46-episode
swipe_up; shot 47-episode-notes
# what the keypad ring does: up a scrolled page, on a page just opened, and after OK in Continue listening
open_ EpisodesActivity "Behind the Bima" "" 8; key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN; sleep 1; shot 57-show-chips-focus; key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_UP KEYCODE_DPAD_UP KEYCODE_DPAD_UP; sleep 1; shot 48-show-back-up
key KEYCODE_MENU; key KEYCODE_BACK; tap_text "Search this show" 2; typ rabbi; sleep 1; shot 49-show-search
open_ PlaylistsActivity "" "" 4; shot 54-playlists; tap_text "Erev Shabbos"; shot 55-playlist; key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_MENU; sleep 2; shot 59-playlist-menu; key KEYCODE_BACK
open_ StatsActivity "" "" 4; shot 56-stats
open_ QueueActivity "" "" 5; shot 50-queue; tap_text "More options" 2; shot 58-queue-menu; key KEYCODE_BACK
open_ EpisodeListActivity "" "mode=downloads" 5; shot 51-downloads
open_ EpisodeListActivity "" "mode=new" 5; shot 52-new-episodes
open_ EpisodeListActivity "" "mode=history" 5; shot 53-history
open_ SettingsActivity "" "" 4; shot 60-settings
swipe_up; shot 61-settings-scrolled
open_ PinActivity "" "" 3; shot 62-pin
open_ AddShowActivity "" "" 3; typ shiur; key KEYCODE_ENTER; sleep 5; shot 63-add-show
sh_ cmd statusbar expand-notifications; sleep 2; shot 70-notification; sh_ cmd statusbar collapse
home 5; key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_RIGHT KEYCODE_DPAD_CENTER; sleep 7; shot 06-home-after-ok
sh_ settings put system font_scale 1.3; home 6; shot 80-bigtext-home
open_ EpisodesActivity "Behind the Bima" "" 7; shot 81-bigtext-show
play 0 6; shot 82-bigtext-player
sh_ settings put system font_scale 1.8; home 6; shot 83-hugetext-home
open_ EpisodesActivity "Behind the Bima" "" 7; shot 84-hugetext-show
play 0 6; shot 85-hugetext-player
sh_ settings put system font_scale 1.0
airplane enable disable; sleep 2
open_ EpisodesActivity "Halacha Headlines" "" 5; shot 90-offline-saved
open_ EpisodesActivity "10 Minute Sicha" "" 6; shot 91-offline-unsaved
home 5; shot 92-offline-home
airplane disable enable; sleep 4
fi
