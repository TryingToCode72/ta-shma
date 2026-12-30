# Rubric

Score each criterion 0-10 in half points, comparing with what Spotify, YouTube Music and Apple Music ship today.

| Score | Meaning |
|---|---|
| 10 | As good as the best of the three. You would not know a big team didn't make it. |
| 8 | Clearly in the same class, with small flaws a designer would notice |
| 6 | Solid independent app, but visibly below the three |
| 4 | Works, looks or feels home-made |
| 2 | Hard to use or broken in places |

Rules
- Every score needs evidence: name the picture (`phone-02-home`) or the code line. No evidence, no points above 5.
- Start from 6 and move only for reasons you can point at. Do not reward effort or intentions.
- Judge the small phone (`f21-*`) and the normal phone (`phone-*`) separately where they differ; the lower one counts.
- Not faults: video, music catalogue, lyrics, social features, ads, AI, and algorithmic feeds. This app plays only
  podcasts from an approved list, on purpose, and has no account or server. Also not faults: what an episode's own
  artwork or title contains, and the emulator's status bar.
- A finding is only useful if someone could act on it: what is wrong, where, and what right looks like.

## Look (weight 30)
L1 Hierarchy and layout: the eye lands on the right thing; spacing is consistent; nothing crowded or stranded
L2 Type: sizes, weights, truncation, Hebrew and English together
L3 Colour and artwork: colour taken from artwork, contrast, missing-artwork covers, one accent used with restraint
L4 Components: cards, rows, chips, buttons, sheets and icons belong to one family and match the platform
L5 Signature screens: Home, show page and player next to the rivals' own

## Features (weight 25)
Score the table: 2 = as good as rivals, 1 = present but weaker, 0 = missing. F = 10 x points / maximum.
Home shortcuts; continue listening; new-episode feed; suggestions; browse by topic; search shows; search episodes;
recent searches; follow; library sort; library grid/list; saved episodes; downloads (state, delete, auto, Wi-Fi only);
history; queue (add, play next, reorder, clear, undo); mini player with progress; now-playing screen with artwork colour;
seek and chapters; speed; sleep timer; silence trimming and volume boost; episode notes; show page filters, sort and
search in show; mark played; share; lock-screen and notification controls with artwork; new-episode alerts;
listening stats; resume after restart; offline use; settings; onboarding

## Hands (weight 25)
H1 Keypad: everything reachable with arrows, OK, Back and number keys; focus always visible and never lost
H2 Small screen: main actions visible without scrolling at 480x640; nothing clipped or overlapping
H3 Touch and one-hand use: target sizes, gestures, reach
H4 Accessibility: spoken names, contrast, large text
H5 Speed of common jobs: count the presses to resume, find a show, queue an episode, set a sleep timer

## Sturdiness (weight 20)
S1 Correctness: does each control do what it says, in the code as well as the picture
S2 States: loading, empty, error, offline, first run
S3 Data safety: queue, progress, follows and PIN survive restarts, upgrades from 4.2 and odd input
S4 Smoothness: work on the main thread, needless redraws, memory with 1,500 shows and long feeds
S5 The promise: only allowed shows can ever be seen or played outside the PIN-guarded Add screen

Overall = weighted mean of the four groups.
