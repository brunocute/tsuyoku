# Tsuyoku: next build (runs, muscle-ups, strictness, more camera exercises)

## How to work
- First: if there is uncommitted work, finish it, test and commit it. Keep every change made
  since DESIGN.md v2 (for example Home swiping and weather auto refresh). Do not revert them.
- Read PROGRESS.md, README.md and the code. Verify each suspected bug below yourself before
  fixing it, and write a failing test first where the code allows.
- Work in the phases below, in order. After each phase: build, run tests, commit (no push),
  update PROGRESS.md, give me a short phone test list for my OnePlus Nord 5, and STOP until I
  say to continue.
- Never use sample data. Never claim something works on a phone or on real footage unless it
  was tested that way.
- Existing saved data must still load.

## Phase 1: runs and GPS, until it is solid
Suspected problems, found by reading the code:
1. Location only reaches the run screen from RunService, so before a run there is no "you are
   here" dot, and Re-center does nothing (it only moves if snapshot.lastFix exists). While the run
   screen is visible, listen for location itself, always show the dot with an accuracy circle, and
   make Re-center jump to the newest position or say "Waiting for GPS".
2. publish() rebuilds the snapshot every second without the error, so "GPS was turned off"
   disappears at once. Keep errors until resolved, and clear them when GPS comes back.
3. "Now per km" keeps showing the old pace after you stop moving. Show "-" after a few seconds
   without real movement.
4. The first fix within 25 m is trusted immediately, and a bad anchor can cause rejected points
   and then a false jump. Wait for a stable fix before starting distance, and recover from a bad
   anchor without adding the jump.
5. The jitter rule needs movement bigger than the accuracy, so the line updates in big chunks and
   cuts corners. Replace it with proper smoothing (for example a Kalman filter using speed and
   accuracy). Standing still must still add no distance.
6. The map sits inside a scrolling list and is recreated or loses drags. Make it a full-screen map
   with the stats and buttons in a bottom sheet; saved runs open from the sheet.
7. The camera spins with noisy bearings. Smooth the bearing and add a north-up / follow toggle.
8. A run is lost if Android kills the process. Save the run in progress regularly and offer to
   resume or save it. Help the user turn off battery optimisation if updates stop (OnePlus).
Also consider the fused provider (platform FUSED_PROVIDER on Android 12+, or Play Services if
clearly better; explain the choice). Check permissions, screen off, pause/resume and stop from the
notification. Show GPS quality in plain words instead of the kept/filtered counters (keep those in
a debug view). Match the current theme.

Testing: add an "Export raw GPS log" option for each run (stays on the phone until I share it).
Use those logs and emulator GPX routes as replay tests: a straight line, a loop, standing still
for 5 minutes, a tunnel gap, and a bad first fix.

## Phase 2: muscle-up counter
I cannot do muscle-ups, so testing has to work without me doing one.
1. From the code, MuscleUpTracker has no bar lock: arms straight overhead, then straight down by
   your sides, then overhead looks like hang, support, hang. Prove it with a test, then require a
   real bar (reuse BarLock: hands stay fixed while the body moves).
2. Review the whole transition: hands or head hidden by the bar, fast turnover, kipping, front and
   side views, tracking gaps. Require the order hang, pull, transition, support lockout, hang.
3. Add "Test with a video": pick a video from the phone, run the same pose and counter pipeline,
   show the skeleton, count, phase timeline and why reps were rejected, and export the pose trace.
   Turn exported traces into unit test fixtures.
4. Synthetic and recorded tests that must count 0: arm raises, pull-ups only, dips only,
   swinging while hanging, jumping up to support without the rest of a rep, walking past.
5. Tell me exactly what footage to get (someone who can do muscle-ups filming with permission, or
   openly licensed video). Do not download videos you have no right to use.
Keep the beta label until it has passed on several real videos from different people and angles.

## Phase 2b: strictness and settings (mockups: Setup.dc.html, Settings.dc.html, Home.dc.html, App.dc.html)
Use these mockups ONLY for the new things below; the rest of the current app wins.
- Setup gets a middle page "How strict?" (3 pages: top 3, strictness, step source).
- A 44 dp round settings button to the right of the streak chip on Home.
- Settings screen: strictness, step source, step goal, water goal, weather on/off, favourite
  workouts, run setup again. Running setup again must not delete any data.
- People who already finished setup get Standard.
- Strictness applies to every camera counter. Standard must equal today's values exactly.
  Starting points, to be tuned on a phone:

| | Relaxed | Standard | Strict |
| --- | --- | --- | --- |
| Push-up lockout / depth (elbow deg) | 135 / 100 | 140 / 90 | 150 / 85 |
| Pull-up bottom (elbow deg) | 120 | 130 | 145 |
| Pull-up nose vs bar (shoulder widths) | -0.25 | -0.15 | 0.0 |
| Muscle-up lockout (elbow deg) | 135 | 145 | 155 |
| Muscle-up shoulders above bar at top | 0.2 | 0.3 | 0.4 |

  Pull-ups also have a "shoulders near the bar" alternative: 0.55 / 0.45 / 0.35.
- Show the active level on the camera screen and save it with each set. Add tests per level.

## Phase 3: camera counting for squats, sit-ups, dips, lunges and plank
Build and finish ONE exercise at a time, in that order. Each needs: setup hint and best camera
angle, live skeleton, guidance, spoken counts, rejection reasons, all three strictness levels,
unit tests including cheating and idle cases, and video test support. Manual logging stays as a
fallback. Starting points (relaxed / standard / strict), to be tuned:
- Squats (side): stand with knee 160+, bottom knee angle 110 / 100 / 90.
- Sit-ups (side): shoulders back to the floor, then torso raised 55 / 65 / 75 deg, knees bent.
- Dips: hands fixed on the bars, shoulders move; bottom elbow 100 / 90 / 80, then lock out.
- Lunges (side): front knee 110 / 100 / 95, count each leg and show both.
- Plank (side): timer runs only while shoulder-hip-ankle is straighter than 150 / 160 / 168 deg
  with the body near horizontal; pause and say why when form breaks.
Mark each as beta until I confirm it on my phone. Update setup and the workout picker labels.

## Phase 4: more camera exercises
Propose a list first and wait for my picks. Candidates: jumping jacks, high knees, glute bridges,
wall sit, side plank, pike push-ups, hanging leg raises, burpees. For each say how reliable one
phone camera can realistically be. Make adding an exercise a small, consistent change (config,
tracker, tests) and keep the picker usable with a long list.
