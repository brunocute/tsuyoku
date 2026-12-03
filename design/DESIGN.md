# Tsuyoku UI redesign

Redesign every screen of the app to match the mockups in this folder.
`Intro.dc.html`, `Reps.dc.html` and `Water.dc.html` are web mockups (390x844). Do not run or embed them.
Read their markup, SVG paths and CSS keyframes, and rebuild them natively in Jetpack Compose.
Where this file and a mockup disagree, this file wins. All numbers in the mockups are sample data.

## Rules
- Commit the current state first (there may be uncommitted changes).
- Read PROGRESS.md and the code before editing.
- UI only. Do not change rep counting, tracking, storage or other logic.
- Use real app data. Never hardcode mockup numbers. Do not invent features (for example steps); hide stats the app does not have.
- Build and run tests after each stage and commit each stage. Do not push.

## Theme
- Background #2457E6, ink cards #0E1220, deep blue (nav, sheets) #1A3FAE
- Unselected bars #86A6F7, unselected pills #5276DC, toggle track #1C2236, muted text #AAB3CC, white text
- Primary button: white with #1A3FAE text (on ink cards or deep blue)
- Font: Space Grotesk 500/700, bundled in the app
- Corners, squarish: bars 9dp, buttons 14dp, cards and sheets 20dp, nav 18dp with 12dp selected pill, segmented toggle 12dp/9dp
- Press feedback: springy scale to 0.93

## Logo
- Mark: white rounded square (corner = 28% of size), blue looped T. In a 200x200 box, translated (-1, 8), stroke 18, round caps and joins:
  `M40 60H140C168 60 168 24 138 24C108 24 96 52 96 86V124C96 164 134 172 162 138`
- In screen headers show only the mark, with NO text next to it.
- Header idle animation (see Reps.dc.html keyframes hop, spin, lid): crouch, jump with a full 360 spin, squash on landing, top line bounces. About 2s of motion, then rest until the 6.6s cycle repeats.

## Launch intro (Intro.dc.html)
- A white line draws the looped T, then TSUYOKU letter by letter (use PathMeasure; letter paths are in the file; the O is a true circle).
- The O stretches into a switch, the knob slides on, and it turns back into the O. Neighbouring letters move aside so nothing overlaps.
- The T shrinks to the left and the name to the right, they line up side by side, and the white square appears behind the T.
- Play once on cold start, compressed to about 5s, tap to skip, then fade into home. Respect the system "remove animations" setting.

## Numbers
All changing counts (reps, water, timers, distance) roll like a digital clock: the old digit slides up and out while the new one slides in from below (about 120ms). Only changed digits move. When water is added, count up in steps.

## Reps / home (Reps.dc.html)
Top: daily goal and percent completed. Tall squarish bars, selected bar white, tappable. Ink card: D / W / M toggle, logo mark, large rolling count, label, stats row, Start set button. Bottom nav in deep blue.

## Water (Water.dc.html)
- Keep the glass bottle, steel cap and branding at the top of the bottle (T mark and TSUYOKU).
- CHANGE the water colour from the mockup: it must be just a slightly darker blue than the background, roughly #1D49C2 at the surface to #173A9C at the bottom. No pale or white-looking water. Keep a thin light surface line so it reads against the background.
- Gentle two-layer waves.
- Fizzing bubbles: 30 to 40 small bubbles rising from the bottom all the way to the surface, varied size, speed (1.5 to 4s) and slight sideways wobble, fading out at the surface. Add a short extra burst when water is logged. Clip to the bottle. Animate only while the screen is visible.
- Below: amount so far and percent of goal. Deep blue sheet with rising pill bars to pick the amount and a Log water button.

## Everything else, same design language
- Push-up, pull-up and muscle-up screens: camera stays full screen, ink card at the bottom with a huge rolling rep count, set info and squarish buttons. Keep the pose overlay and guidance readable. Keep any beta labels.
- Exercise picker / trainer: squarish ink cards on blue, logo mark in the header.
- Run tracker: map on top, ink card with rolling distance, time and pace, white Start/Stop button, blue route line.
- History: same tall bar chart with D / W / M.
- Set video, settings, dialogs, permission and empty states: same colours, font and corners.

## Finish
Update PROGRESS.md, then list exactly what to check on the phone (OnePlus Nord 5).
