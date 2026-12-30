# UI grading

How Ta Shma's interface is judged against Spotify, YouTube Music and Apple Music, and how it gets better.

1. **Photograph.** Every push to a `ui-*` branch builds the app, runs it on a GitHub emulator with real shows,
   and photographs about 45 screens on two devices: the Qin F21 (480x640, keypad) and a normal phone.
   Pictures and layout dumps land on the `ui-shots` branch. Nothing is published.
2. **Measure.** `python3 ui-grading/checks.py <run folder>` finds what can be measured: small touch targets,
   buttons without a spoken name, weak contrast, crashes, and app errors.
3. **Grade.** Four independent graders each get `RUBRIC.md`, the pictures and the code, and never see earlier scores
   or each other:
   - **Look**: a product designer comparing screen by screen with the three rivals
   - **Features**: an auditor who checks every line of the feature table in the code
   - **Hands**: a keypad and accessibility user on the small phone
   - **Breaker**: a tester hunting for bugs, lost data and bad states
4. **Fix** the findings, worst first, then go back to 1. Stop when two rounds in a row gain less than 0.2,
   and nothing serious is open.

Scores for every round are in `scores.json`.
