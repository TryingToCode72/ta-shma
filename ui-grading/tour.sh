# Screens photographed for each device. Sourced by capture.sh.
home 6; shot 00-first-run
seed
play 0 10; shot 05-player
key KEYCODE_BACK; sleep 1
home 8; shot 01-home
key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN; shot 02-home-focus
home 3; key KEYCODE_DPAD_RIGHT; sleep 5; shot 03-browse
open_ EpisodesActivity "Meaningful People" "" 9; shot 04-show
swipe_up; shot 04b-show-scrolled
open_ QueueActivity; shot 06-queue
open_ DownloadsActivity; shot 07-downloads
open_ PlaybackSettingsActivity; shot 08-settings
home 3; key KEYCODE_STAR; typ daf; shot 09-search
