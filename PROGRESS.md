# Progress

## 2.3: launch readiness (branch launch-2.3)
- [x] Fully local: Google sign-in, cloud backup, Firebase and their libraries removed.
- [x] No API keys: weather and place search moved to Open-Meteo (free for non-commercial use).
  Current location is used only after "Show local weather".
- [x] Play requirements: target API 36, background location and battery-exemption permissions
  removed, privacy policy (PRIVACY.md, also in Settings), upload signing from the gitignored
  keystore.properties.
- [x] Setup ends with a first counted set; the camera shows the counting strictness; a streak
  forgives one missed day a week; Progress shows first-time milestones.
- [x] docs/PLAY_LAUNCH.md: listing text, form answers, closed test, release steps.
- Checked on the emulator: setup to the push-up camera, local weather, Progress, Privacy.
  **Not checked on a real phone.**
- Known gaps: no way to move data to a new phone; no demo GIF (needs real footage).
- To test on a phone: fresh install, finish setup, count the first set; tap "Show local weather";
  start a run and lock the screen.

## 2.0: the v3 redesign (design/UX.md, TRAINER.md, design/v3)
- [x] A: camera screen from the v3 mockups (segmented rep ring over a short black box, portrait
  and landscape); water and every game removed (old saves still load); honest share cards
  ("Camera counted", edited reps marked, no "verified", no route by default); Dead hang (camera
  timed beta, feet checked only when in frame, hand timer fallback); track labels everywhere.
- [x] B: coach rules from TRAINER.md, the 11 mock people written first (MockCoachPeopleTest).
  Goal typed in your words, read by the local AI with strict JSON checks, keyword fallback
  (English, Hinglish, Devanagari). Rules decide every number; AI wording is checked
  (CoachWords) and the template shows if it changes anything.
- [x] C: black + lime, Inter. Tabs Today / Train / Progress with the v3 nav. Today: plan
  (coach session, else timetable, else setup), Start run / walk, steps / streak / week dots,
  the same weather dial (80%), recent activity cards. Train: one Start, Change, Coach.
  Progress: Overview (week, 12-week bars, goals, bests, badges, links) and Activities.
  Coach screens: setup (7 steps incl. starting checks), week (Use this week, no-time offer,
  doctor / pain block, exam week), session (moves open the camera with their sets, easier,
  short on time, swap, feedback), skill ladders.
- Where things moved: Steps, Goals and Workout details (daily goals, chart, favourites) are
  screens opened from Today (Steps) and Progress; History, Badges, Calories, Muscle-up steps
  and Timetable are rows on Progress; Settings is the top-right button on every tab.
- Checked on the emulator (Pixel 8): Today, Train, Progress, coach setup with a Hinglish goal,
  week, session. Camera portrait / landscape / small screen with font 1.3 checked earlier in
  this release. Not re-checked after the redesign: every older screen at large font.
- Not verifiable here: camera counting and dead hang timing on a real bar, the local AI's JSON
  on a phone (the emulator has no model, so the keyword reader was what ran).
- Known gaps: Tsuyo is not on the camera overlay (the v3 mockup has none); scapular pulls,
  incline and knee push-ups are "Manual" (no counter for them yet).


## Tonight (design/TONIGHT.md), resume from the first item not done
- [x] 1. Item 32: change reps during a set. Beside Pause: "I'm done" (ends the set, logs the
  real count, starts the break; next sets use the number managed, at least 1) and "+2 reps"
  ("+10 sec" for holds; teen caps 15 reps / 45 s from the trainer, then the button shows "Max").
  The ring keeps one segment per rep (max 40) and the segment count animates, so new segments grow
  in smoothly. Text, not only colour: "TARGET 19" shows in the status line for 1.6 s and the voice
  says "Two more" / "Set done"; buttons have screen-reader labels. Set cards keep each set's own
  target. Checked on the emulator (debug "skip to counting" chip): buttons, +2 to 19 with the
  ring and TARGET text, I'm done to the break. SetAdjustTest. Weaknesses found and fixed: done
  cards showed the new target (0/1 instead of 0/19); "1 reps". Left: three buttons may be tight
  with very large fonts (checked in item 21).
- [x] 2. Item 28: RollingNumber never blurs or dims. A change mid-roll retargets with a quicker
  roll (half the time); changes under 90 ms apart mid-roll swap cleanly, always sharp.
  `Modifier.dragBlur(value, dragging)` (ui/components/DragBlur.kt) is used only on the water
  amount ("Add 250 ml") and the water goal number, only while the wave slider is touched. Strength
  follows the smoothed rate of value steps: sharp up to 6 steps/s, full at 24/s, max 4 dp, ramps in
  over 120 ms, eases back to sharp over 200 ms after 90 ms without a new value or on lift; off with
  "remove animations". WaveSlider reports touch via a non-consuming pointer watcher (a first try
  with onPress broke dragging; caught on the emulator and fixed). Checked on the emulator: blur
  visible mid-drag on "Add 650 ml", sharp at rest. DragBlurTest.
- [x] 3. Item 29: Tsuyo (ui/components/Tsuyo.kt), drawn on a Canvas from Mascot.dc.html's own
  paths and units (viewBox -22 0 168 108, mirrored to face right): lime rounded-square body, ears
  with royal blue tips, loop-t tail behind on the left, four legs with the far ones darker
  (#a9d62b), eyes shifted toward the ring. No mouth, cheeks or stripes. Moods by eyes only (Ready
  dots, Focused lines, Cheering arcs, Resting closed) with a 220 ms crossfade. Breathing (1.2%,
  4 s, about the feet) and a blink every 5 s on Ready eyes; still with "remove animations".
  64 dp wide, standing on the sheet's top edge left of the ring while counting (shrinks to fit
  narrow screens, hidden if under 40 dp so it never covers anything), beside the title on the
  break and summary screens. Ready before reps, Focused while counting, Cheering for 2.2 s after a
  set and on the summary, Resting in breaks and before starting late at night (22:00-05:00).
  Settings > Feel > Tsuyo switch. Checked on the emulator (shape, colours, position on the sheet
  edge). TsuyoTest. Weakness fixed: first placement floated a nav-bar height above the sheet.
- [x] 4. Item 31: Goals tab, the fifth tab (target icon), from Goals.dc.html. Per exercise
  "N now · goal M" with a progress bar; tap to edit "I can do now" and "My goal" on wheels with
  the good-form note; Add a goal (camera exercises; "not yet" ones marked); NEXT STEP card
  ("3 sets of 6 push-ups", the reason, Start workout opens the camera with those sets); "Need
  help?" with the three answers (something hurts: stop, tell an adult or see a doctor).
  One plan: trainer/GoalCoach.kt is used by both the Goals tab and Coach.day (goal exercises
  come first in the trainer). It learns from each finished camera workout (GoalResult): every
  set hit, or +2 used, raises the next target by at most about 10% (at least 1 rep / 5 s);
  stopping early lowers it to what you managed; 0-rep sets are ignored; "I can do now" rises
  only from full sets. Teen caps apply; it never plans past the goal. Why is always shown.
  Privacy: data/GoalData.kt keeps goals and results in goals.json, not in backupStores.
  account/BackupPrivacy.kt strips abilities, ranges, abilityAsked (settings.json) and the old
  trainer numbers (progress.json) from every cloud upload, and keeps the phone's own copy when
  restoring. The first backup after updating rewrites each cloud file without them. The lock
  chip shows only if GoalPrivacy.staysOnPhone() passes (auto backup off, goals.json not
  backed up, abilities stripped). Settings: "Delete my goal data", with a confirmation (goals,
  results, abilities, ranges, trainer numbers; workout history stays).
  Also fixed: wheel labels shrink to fit instead of clipping ("10,000" steps in Settings).
  Tests: GoalCoachTest (9), BackupPrivacyTest (2), WheelLabelTest. Emulator: added a goal,
  edited it on the wheels, Next step 3x6, Start workout opened the camera at 0/6, +2 and
  "I'm done" fed a result back, delete cleared it, Workout label fits with 5 tabs.
  Self-review: (1) "3 sets of 1 push-ups" grammar, fixed; (2) a 0-rep set read "stopped at 0"
  and dropped the plan to 1, fixed (ignored); (3) returning from a goal workout lands on Home,
  not Goals (MainScreen keeps its own tab; left as is, Back from a tab goes Home everywhere);
  (4) "I can do now" can't learn from timed holds that end by time (they finish at target, so
  they do count as full sets: fine); (5) the backup strip can't be verified end to end until
  Firebase is set up tomorrow: built, unit tested, not verified against Firestore.
- [x] 5. Local AI only. Removed Gemini Nano: the com.google.mlkit:genai-prompt dependency, the
  -Xskip-metadata-version-check flag (it was only for that library; the build passes without
  it), AiEngine.NANO, nanoStatus/downloadNano, the Nano rows in Settings and the Nano check in
  the trainer's AI offer. CoachWriter is unchanged; AiCoach now runs only Gemma on the phone
  (MediaPipe LLM Inference: Play asset pack, a dropped model.task, or an imported file).
  The release dependency tree has no genai/AICore artifact left (only mediapipe tasks-genai).
  THIRD_PARTY_LICENSES.md (repo root, and the same file in assets, a test keeps them equal):
  every release runtime library at its exact version, grouped by the licence read from its
  own published POM in the Gradle cache (tools/lic.py, tools/genlic.py regenerate it from
  `gradlew :app:dependencies --configuration releaseRuntimeClasspath`). Map, Gemma and font
  terms were read from openfreemap.org, openstreetmap.org/copyright, gemma.ai/resources/terms
  (the old ai.google.dev links now redirect there) and the Space Grotesk repo's OFL.txt.
  Settings > Licences opens an in-app screen with the whole file plus the font's OFL text.
  Fixes found while checking: the Gemma notice and links now use gemma.ai/resources/terms (the
  pack's NOTICE.txt too); the finish animation's map had attribution switched off, which the
  OpenStreetMap licence doesn't allow, so it now shows "© OpenMapTiles © OpenStreetMap
  contributors"; the new route needed adding to Features.visibleRoutes (the button did nothing
  at first). Emulator: Licences opens and scrolls, the AI section shows Gemma only, the finish
  preview shows the credit. Tests: LicencesTest (3).
  Self-review: (1) the in-app list is a snapshot: adding a library needs the two scripts run
  again (the test catches the copies drifting, not a missing library); (2) Google SDK terms are
  linked, not reproduced in full (they're terms of service, not texts that must ship);
  (3) MapLibre's own attribution button on the live map was already on; (4) the Gemma terms ask
  distributors to pass on the use restrictions: the Settings notice links them and the NOTICE
  file ships in the pack; (5) WeatherAPI's credit was already on Home.
- [x] 6. Item 8: oriented transitions and predictive back (haptics, optimistic saves and Undo
  were already done). ui/components/SharedMotion.kt + AppNav: the NavHost sits in a
  SharedTransitionLayout; a screen grows out of the element tapped (shared bounds, a
  no-overshoot spring) and shrinks back into it on Back: the cog into Settings, Home's
  timetable card into Timetable, the Calories card into Calories, Workout's Start set (the
  selected favourite) into the camera, Goals' Start workout into the camera. SharedOrigin
  records which element opened the screen, so only that one is matched (a tagged card on a
  hidden pager tab never pulls a screen in from off screen; other ways in still slide).
  android:enableOnBackInvokedCallback="true": the Back gesture now shows the predictive
  preview and scrubs the same transition (Navigation 2.8). Dialogs (TsuDialog) rise from below
  on a spring and sink back before their action runs; a dialog its action keeps open comes
  back. "Remove animations": every screen change and dialog is a short fade, nothing grows.
  Tab swiping already follows tab order. Also: Home now starts from the cached forecast for
  the chosen place instead of "-°C" when it comes back (it showed during Back), then refreshes.
  Emulator: frames caught Settings scaling out of the cog, the camera growing out of Start set,
  and a held edge swipe shrinking Settings toward the cog with Home's real weather behind.
  Self-review: (1) "a saved run expands into its map" is inside the map screen (one screen,
  list to map), left for item 14 (map polish); (2) 120 Hz smoothness can't be judged on the
  emulator: Nord 5 test; (3) the camera preview scales inside the growing box, which looks
  right on the emulator's virtual camera, not verified on a real camera; (4) Home's trainer
  and run entry points aren't cards any more (only reachable from other screens), so they have
  nothing to grow from; (5) adb screenshots are ~300 ms apart, so the first frames of each
  transition weren't seen: built, partly verified.
- [x] 7. Item 9: tilt water. water/WaterTilt.kt: the gravity sensor (fused TYPE_GRAVITY, else
  the accelerometer low-passed) sets the slope the surface rests at so it stays level with
  gravity (up to about 42 degrees, held there past it and upside down); lying flat it fades to
  level instead of jittering. Linear acceleration (sideways) pushes the existing slosh spring,
  so moving the phone leaves the water behind, then it sloshes and settles with the same
  damping. Readings are smoothed (low-pass). Sensors register only while the Water tab is on
  screen (new LocalTabVisible from the pager), the bottle is the one shown and the app is
  resumed; the frame loop stops off screen too (it used to run on every tab). "Remove
  animations" or no sensor: a slow, gentle idle wave (no slosh, tilt or bubbles with reduce
  motion). Same darker-blue water and six small slow bubbles; each bubble now stops under the
  surface where it is when the surface leans.
  Emulator (virtual sensors): rolled 20 degrees each way the surface leans the right way and
  settles; 34 degrees with bubbles under it; animator scale 0 gives a level, slow wave.
  Tests: WaterTiltTest (5: upright, both rolls equal tan(angle), flat with noise, the limit at
  every angle, smoothing).
  Self-review: (1) the shake slosh can't be driven from the emulator's sensor panel: built, not
  verified; (2) the feel (how far it lags, how long it rings) needs the Nord 5; (3) past 42
  degrees the water stops following (the bottle shape would need real fluid maths); (4) the
  first frames after opening the tab start level and ease to the lean (smoothing), which reads
  as settling, fine; (5) battery: SENSOR_DELAY_GAME only while visible.
- [x] 8. Item 12: badges. data/Badges.kt works every badge out of the history (no stored
  counters, so they can never drift): firsts (set, camera set, run, walk, brisk walk, goal glass),
  rep totals per exercise in bronze/silver/gold, plank and wall-sit hold totals, total km, 5 km /
  10 km / half runs, streaks of 3/7/30 days (timetable rest days don't break them), water-goal
  streaks, early bird, and secret ones (exactly 100 in a day, both weekend days, New Year's Day,
  7.77 km). Beta camera counters only count toward their own beta badges. Each earned badge keeps
  its true day and reason. Walk/run personal bests (longest, fastest 1 km and 5 km within one
  unbroken stretch, best week, longest streak) skip GPS jumps and anything above 8 m/s overall.
  Medal art is original (ui/badges/BadgeMedal.kt): royal ribbon, bronze/silver/gold rim, a lime
  glyph per kind (the T logo for reps); locked ones are frosted with a lock, secrets show "?".
  The celebration (BadgeCelebration.kt): a blue/green burst, the medal drops in spinning, lands with
  a squash, a haptic and a light sweep, then the title and reason; tap for the next, "1 of N", Skip
  all, then a centred line-up of what's new; reduce motion only fades. When: walks/runs right after
  their finish animation and before the summary; sets and water once you're off the camera, not
  in a walk or run, nothing else playing and no Undo notice showing (BadgeHost.kt). A full
  Daybreak waits for it. Undo a set and its badge is forgotten, so earning it again celebrates
  again. First launch files badges from older history quietly with "N badges from your history,
  Open". Badges screen (Workout tab "Badges" chip, Settings): "N of M", progress bars, tap for
  the big medal, reason, date and Replay (a preview, changes nothing). Settings: Open badges and
  Preview. badges.json stays on the phone (not backed up; badges come from history). Tests:
  BadgesTest (9), BadgeTimingTest (3). Checked on the emulator: water goal → after Daybreak →
  Goal glass; a hand-logged set → First set + Early bird, line-up; 90 more → waits for the Undo
  notice → 100 push-ups + secret Exactly 100; Undo straight away → nothing plays; Badges screen,
  detail, Replay leaves badges.json unchanged. Built, not verified: the walk/run path (needs a GPS
  recording); the burst comes from the centre, not the route's end. The share button comes with
  item 10. ghost_beaten waits for item 11, the gold-lap secret for 16b.
- [x] 9. Item 10: share cards (share/). Ten styles, every one from real data only
  (ShareCards.kt builds the card; a style leaves out what's missing, never invents it): Neon route
  (black, glowing blue-to-green route; the looped T or the medal when there's no route), Sky (the
  sun or moon where it really was: Solar.kt works out the sun's height, sunrise and sunset and the
  moon's phase on the phone, at the route's start or the weather place), Water (the bottle fills
  to goal progress: a workout's reps against the day's goal, a run against the timetable distance
  or your longest, a week's active days), Block tower (lime blocks, the scale written under it),
  Switch (the lime switch flipped ON, the looped T on the knob), Big type poster, Receipt (sets or
  days as lines, a barcode from the time), Athlete trading card (lifetime reps, distance and best
  streak as its ratings), My photo (Android's photo picker, no permission; the photo is only drawn
  into the image) and a transparent sticker PNG. Sizes 9:16, 4:5 and 1:1; swipe to pick, preview,
  Share (system sheet) or Save (Pictures/Tsuyoku; on Android 8-9 the app's own Pictures folder).
  Preview and export use the same drawing (CardPainter), so what you see is what's shared. Entry
  points: a walk or run's detail (Share beside Replay finish), History (a share icon on each set
  for that exercise's day, "Share this week" for Monday to Sunday of the picked bar), a badge's
  detail and the badge celebration (Share beside Done; personal bests share their run). Tests:
  ShareCardsTest (9), SolarTest (5, against published sunrise and sunset for London and Delhi, a
  polar night, full and new moons). Checked on the emulator: workout, week and badge cards in all
  ten styles at all three sizes (saved and pulled off the emulator; a contact sheet per size),
  the photo picker, the share sheet, transparency (corner pixel 0,0,0,0). Fixed after review: a
  workout route with an underscore in the type, a preview cache that could leave the page on
  screen blank, the big number shrinking to "1...", outlines drawn as fill, the barcode leaving
  the paper, overlaps at 4:5 and 1:1 (layouts now stack from the bottom), repeated titles.
  Built, not verified: the walk/run card (no walk or run on the emulator, and fake data is only
  allowed in the debug menu, item 20). On the emulator the sky shows the weather place's sun
  (California) against the emulator's own clock; on a phone the two agree.
- [x] Rep ring breaks (asked for on 5 Dec): back to soft round-ended pills like Camera.dc.html.
  The drawn gap leaves room for both round caps plus a visible 4.5 degree break (12 reps: about
  the design's 13 degrees), the same look at 17 or 25 reps; flat ends only past about 30
  segments. Checked by drawing the same maths for 5, 12, 17 and 25 reps; built, not verified on
  the emulator's camera screen (its camera never finds a person, so the ring isn't reached).
- [ ] 10. Item 11: ghost race
- [ ] 11. Item 13: live weather sky
- [ ] 12. Item 14: mini games
- [ ] 13. Polish Daybreak and finish animation
- [ ] 14. Polish the map
- [ ] 15. Polish every other animation
- [x] 16. Tsuyo: 101 acts (design/TSUYO.md) in TsuyoActs.kt: tap, hold, drag, many taps, idle, greetings by time, weather, streak, goals and special dates; poses, ears, tail, 11 eye styles, 25 effects. On Home beside the sky dial. During a set he still only breathes and blinks. 16b: the gold lap (1 in 1000 taps; tail becomes the T logo, switch flips on with a haptic, gold Tsuyo laps the screen, tap to skip, a still card with remove animations), secret badge "Gold lap". TsuyoActsTest checks 100+ unique acts, poses start and end at rest, and the odds over 1M taps. Emulator: debug picker plays acts, gold lap plays and is readable.
- [x] 17. Trainer: MockPeopleTest runs Coach.day over weeks for a beginner, strong, tired, struggling, back after 3 months, missed 2 weeks, under 18 (cap and rest), teen with old big numbers, and goal workouts. Two real faults found and fixed: (a) time off was ignored, so someone back after months got more than last time; now 2+ weeks off eases in at 80%, 4+ weeks at 60% (Change.BACK_AFTER_BREAK, "Welcome back"), also in the Goals tab; (b) a 0-rep set was dropped from history, so 8, 8, 0 read as every set hit; now it counts as a hard set.
- [x] 18. Easter eggs (design/EGGS.md): kanji stamp on the 100th push-up of the day, 777 confetti, moon rabbit (long-press the moon), fish in the bottle (shake), gold cap, overdrive (7 logo taps), retro share card, credits (5 taps on the version), 11:11 wish, swipe code for Block stack, sun scrub on the dial. Only the debug triggers were checked on the emulator.
- [x] 19. WaitingGames (Tsuyo Flight, Block stack, Close) under AI download/checking and while the coach writes. Never waits on the AI and the AI never waits on it.
- [x] 20. DebugMenu.kt under Settings > Tsuyo, only in debug builds: every act, gold lap, each egg, badge show, Flight tap/rep (slider for depth), Block stack, waiting games, trainer on MOCK people (MockPeople.kt, never saved). Weather states and Daybreak/finish previews were already there.
- [x] 21. Small screen (720x1280) with 1.3x font on the emulator: Home, Workout, Water, Goals, Settings, camera setup. Fixed: the selected tab label ("Workout") was cut off (the label now grows at most 1.15x; screen readers get the full name); the camera's blue sheet was a fixed 254 dp, so taller text spilled over its top edge (it now grows to fit, animated). Old data: no saved format changed (only a new badge id); SavedDataCompatTest passes. README updated. Setup asks age once; About you has larger height and weight wheels. Tsuyo now has calm idle moments during workouts too (movement and eyes only, in place, every 25–45 s, none with remove animations). Not checked: a large tablet-size screen.
- Kept the uncommitted applicationId change (com.brunocute.tsuyoku, 1.6.5) and committed it.

## Fixes after the overnight build (design/FIXES.md)
Resume from the first item that isn't done.

- [x] 1. Camera trackers: start position
- [x] 2. Walk, brisk walk and run with the map
- [x] 3. Lock screen during a run or walk, and the finish animation
- [x] 4. Daybreak ending: "Tap to continue"
- [x] 5. Timetable with blocks
- [x] 6. Weather: manual location
- [x] 7. Icons: refresh and cog
- [x] MORNING.md
- [~] 8. Feel: haptics + optimistic saves + Undo done; oriented transitions NOT done yet

### Round 3 (FIXES.md 15-26), order 16-19, 20, 15, 26, 21, 24, 25, 23, 22
- [x] 16. Wall sit needs the wall: hips at least 0.55 and shoulders 0.4 thigh lengths behind the
  heel with an upright back (can't be held without support), so free squats and forward-leaning
  holds don't time. The wall line (hip, shoulder, ankle) is learned on the 1 s start hold; moving
  0.3 thigh lengths off it (back, feet or phone) pauses with "Back on the wall" and needs a new
  hold. Cues: "Put your back on the wall" / "Back on the wall"; the wall is never claimed as seen.
  No edge detection (plain walls have none, so it wasn't worth the risk). Tests: real, free squat
  upright/forward, leaning, too high, stepping away, tilt +-6 deg, both directions. Other trackers
  untouched. Not tested on the phone.
- [x] 17. Percent of daily goal only when planned: `Timetable.plans(type, day)` (exercise items,
  run / brisk-walk items for Running / Brisk walk). Workout tab hides the lime box otherwise
  ("Plan it" button when there's no timetable); Home's mini card shows just the count with no bar
  and leaves the workout out of the day's score; widgets show "12" instead of "12/40". Reminders
  were already block-only. Water and Steps goals unchanged. Tests: every day, alternate, every 2
  days, weekly, none.
- [x] 18. Steps bar follows the pick: W = picked day vs that day's goal, M = picked week vs its 7
  days of goals, D = today. A line under the bar says which ("of the goal on Tuesday"). Goal edits
  are stored by date (`stepGoalSince`; the first edit pins the old goal to earlier days), and a
  timetable steps target wins on its day. Home's steps card and score use the same per-day goal.
  The bar springs between values (number animation comes with item 24). Tests: StepGoalsTest.
- [x] 19. Camera auto-detect hidden: the Workout tab link is gone; the old `counter/AUTO` route
  now opens the Workout tab. No shortcut, widget, notification, timetable or favourite pointed at
  it. Detector code and tests kept; walk/run noticing unchanged.
- [x] 20. Timetable reps and skips: each block card lists its activities with − value + right on
  the card (reps/seconds for exercises, km for walks/runs, ml, steps); new activities start with a
  sensible target. `Timetable.skips` (epoch day to block ids or the whole day): "Skip today" on
  Home's block card, "Skipped today. Undo" card on Home, and "Skip a day" in the timetable (today
  to 8 weeks ahead, whole day or one block), all with Undo. A skipped day is a day off
  (`DayKind.SKIPPED`): no percent box, no reminders, "Skip" in the 14-day preview, "Skipped
  today" on the streak widget, streak neither breaks nor grows; logging still counts. Pattern
  never moves. Tests: every day, alternate, every 2 days, weekly, rest day, future date, streak.
- [x] 15. New camera screen (`CameraWorkout.kt`, per Camera.dc.html): full camera view, glass
  close/title/flip, blue sheet with 48 dp corners, lime corner brackets while setting up, 224 dp
  ring with 12 segments half over the sheet, count and "OF N REPS/SECONDS", swell and lime glow
  at good depth, spaced cue word, Pause, then Resume + Finish. Long-press the title for the
  hidden debug switch (skeleton, gauges, Mute, model, video test, Recalibrate, old screen with
  Record). Personal range: the first time you open push-ups, squats, lunges, dips, sit-ups or
  glute bridges it asks for 3 comfortable reps ("Show me your range"); the median deepest point
  plus a margin (Relaxed 15°, Standard 8°, Strict 3°) becomes your threshold, never easier than a
  safe limit. Too small a range suggests an easier version. "I can't do this one" marks it as
  can't yet. History says "your range" on sets counted with it. Tests: noisy frames, jitter, one
  bad rep, too-small range, each strictness, old settings load.
- [x] 26. Sets and breaks (same screen): "Push-ups · Set 1 of 3"; reps per set come from today's
  timetable target (else your goal) split into 3, editable before starting (sets, reps, break).
  Reaching the target saves the set and opens the break: countdown ring, "Next: set 2 of 3", set
  cards, +15 seconds, Skip break, voice and tick at 3-2-1. Break time is wall-clock, so it keeps
  going if you leave the app. Then the summary: total and per-set counts. Under-18s get longer
  breaks. Tests: plan split, teen rest. Trainer-plan sets come with item 22.
  **Not tested on the phone yet** (only built; the emulator has no person to film).
- [x] 21. Ability check: Home offers a range check for your favourites, one at a time ("Show the
  camera your push-ups": Start / Not now). Otherwise it runs the first time you open an exercise;
  skipping it (there or on Home) means it never asks again by itself. "I can't do this one" shows
  "No problem" with TRY THIS FIRST and an easier version, logged by hand. Settings > My
  abilities lists each exercise as can (with your range) / can't yet / not tested, with Test or
  Retest (history stays as it is). After 4 weeks and 10 sets, the setup sheet suggests a retest.
  Tests: offer order, normal, can't, skipped, retest timing, old history loads. Trainer plans
  will leave can't-yet exercises out (item 22). **Not tested on the phone yet.**
- [x] 24. Number changes (`RollingNumber`, used for steps, counts, water, run stats, percent,
  times): digit by digit from the leftmost place, 80 ms apart, 400 ms each; the old digit moves
  down and fades out while the new one comes down from above and fades in. A units 0 inside a
  larger number (6,910) slides sideways from the leftmost place in 550 ms; a lone 0 changes like
  any digit. Centred, tabular digits, no clipping; unchanged places stay still when the length
  is the same. A change during a change starts from the newer number, quicker, never queued.
  Counts no longer tick up in steps first. Off with "remove animations". Tests: 0, 10, 430,
  6,910, changing lengths, stagger. **Not checked on screen yet.**
  - UPDATE done: between a lone 0 and a number with a zero (1,110 to 0, or 0 to 6,910), the
    number's rightmost zero and the lone 0 are one solid digit that slides between its place and
    the centre in 500 ms (ease in and out, no fade, no second zero); the other digits fall and
    fade as normal. This replaces the slide from the leftmost place in that case. Test added.
- [x] 25. Water wave slider and units. Water tab: bottle, fill and bubbles kept; the cup buttons
  are now the wave slider (33 rounded bars that swell around your finger, lime up to the value
  with a glow, 50 to 1,000 ml in 50 ml steps; tap or drag; a tick and a ~1.5 dp shake per step,
  none when idle or with "remove animations"); the button follows it ("Add 250 ml"); the last
  amount is remembered; Undo kept. Water goal: big centred number and the wave slider (500 to
  5,000 ml). Settings > Units and the intro's About you page: Metric / Imperial (never on the
  water screens). Stored metric, shown converted: water (fl oz), distance and pace (mi), height
  (ft/in wheel) and weight (lb wheel), temperature (°F), widgets, reminders, finish lines and
  the run notification. Age slider untouched. Screen reader gets the value and can step it;
  drags never swipe the bottle pager. Tests: conversions both ways, switching repeatedly,
  limits and snapping, old settings load. **Not checked on screen yet.**
- [x] 23. Safety and age. Before anything else: "How old are you?" (neutral wheel starting at
  25, no hint of a limit; existing users without an age are asked once), then "Before you
  start" (not medical advice, counters can be wrong and beta ones are labelled, stop if pain,
  dizzy, faint, chest pain or very short of breath, ask a doctor first, clear space, watch
  traffic) with "I understand". Also in Settings > Safety. Under 13: "You can't use Tsuyoku yet";
  the profile is cleared and settings are reset to just the lock (also if the age is changed to
  under 13 in Settings). 13 to 17: parent or guardian note, calories burned only (as before),
  weather off until switched on, longer breaks between sets. No ads, accounts or tracking exist
  for anyone. README notes that India's DPDP rules for under-18s must be reviewed with an adult
  before release. Tests: 12, 13, 17, 18, order of first screens, changing age, reinstall, old
  files. Checked on the emulator: age and safety screens show and continue. Gentler plan
  limits and fixed rest days for teens come with the trainer (item 22).
- [x] 22. Trainer as an on-phone coach (`trainer/Coach.kt`, `CoachScreen.kt`, Trainer.dc.html):
  a short message that explains itself (with a breathing lime orb), TODAY · N MIN with your
  favourites as sets × reps (can't-yet exercises left out), Tired / Normal / Strong, Why this
  plan?, Skip today (with Undo), Start session (then "Next: Squats" until all are ticked off).
  Rules: one rep or 5 s up only when every set was hit last time, at most 10%; never up after a
  hard set (last set under 70% of the first); Tired is 70%; timetable rest days stay rest days;
  under-18s capped at 15 reps / 45 s and never three training days in a row. Start opens the new
  camera screen with that plan's sets. Struggle cues (beta, coached sessions only): reps slower
  or shallower than your own first three (two in a row), a long pause, or 3 failed reps give one
  short spoken cue and Rest now / Easier / End; it says it can't detect pain. Messages come from
  a `CoachWriter` interface (rules now; a model could go behind it later). No cloud, no keys, no
  video upload; it never claims to be a person. The old weekly plan is still linked at the
  bottom. Tests: step-up rules, hard set, tired, teen caps and rest, can't-yet left out, real
  history; normal, slow-on-purpose, slowing, shrinking range, pause, failed reps.
  **Not tested on the phone yet.** Version 1.4.
- [x] 22b. AI-written coach messages, on the phone (version 1.5). Gemini Nano through ML Kit's
  Prompt API where the phone supports it (Settings > AI coach can start its free download);
  otherwise a Gemma .task file you import there (e.g. Gemma 3 1B from Hugging Face, ~0.5 GB),
  run with MediaPipe LLM Inference; otherwise the built-in messages. No API key, no cost,
  nothing leaves the phone. The rules still choose every number: the model only gets the plan
  and the reasons and rewords them (today's message and "Why this plan?"). Replies with a number
  not in the plan, over 320 characters, or claiming to be a person are dropped for the rule
  message. A note says which model wrote it. Switch: Settings > AI coach > AI-written messages.
  Struggle cues stay rule-based (they must be instant). Kotlin is compiled with
  `-Xskip-metadata-version-check` because ML Kit GenAI is built with Kotlin 2.2. MediaPipe's LLM
  API is in maintenance mode (Google suggests LiteRT-LM next). Tests: prompt facts, keeping a
  good reply, dropping invented numbers, person claims and long replies.
  **Not tested on the phone yet** (no model on the emulator).
- [x] 22c. Gemma through Google Play (version 1.51). New `gemma_pack` module: an on-demand Play
  Asset Delivery pack, so the store download stays small and Play hosts the ~530 MB model for
  free. Phones without Gemini Nano get "Download the AI coach" in Settings > AI coach and once on
  the Trainer ("No thanks" hides it): progress, Wi-Fi wait, mobile-data confirmation, Remove.
  The model file isn't in git (GitHub's 100 MB limit): put it at
  `gemma_pack/src/main/assets/gemma/model.task` before `bundleRelease` (see gemma_pack/README.md).
  USB/APK installs have no pack, so debug builds keep an import button. Gemma licence notice
  with links in Settings, NOTICE.txt in the pack. "Report" under each AI message (Play's
  AI-generated content policy) hides it and emails it to `reportEmail` from gradle.properties,
  or opens the share sheet if that's blank. Checked: the bundle builds with the pack in it.
  **Not tested through Play yet** (needs an internal testing upload).
- [x] Fixes after phone test (1.52): the first set right after a first range check is 5 reps
  (the trainer's plan still wins). Tab lag on first open: debug builds run Compose slowly, so
  there's now a `fast` build type (release settings, debug-signed, `./gradlew :app:assembleFast`)
  for USB testing, plus `androidx.profileinstaller` so the Compose libraries' baseline profiles are
  compiled on USB installs too. The Gemma import button shows whenever the install has no Play
  pack (any USB build), not only in debug builds.
- [x] 1.53: Gemma auto-detect: a `model.task` in the app's own folder
  (Android/data/com.tsuyoku/files/) is found and used by itself, no picker. The import button
  shows on any non-Play install (checked by installer). Camera auto-detect stays hidden (code kept).

### 8. Feel (part 1)
- One haptic set (`ui/components/Haptics.kt`): tick, tap, success, warning, heavy, with a rate
  limit so nothing doubles or buzzes constantly. Settings > Feel > Haptics switch; the phone's own
  touch-vibration setting still applies. No buzz on counted/rejected reps (the phone is on the
  floor and would shake the camera).
- Saves are optimistic: `JsonStore` shows a change at once and writes after; a failed write rolls
  back only that change and shows "Couldn't save ... It was undone".
- Undo bar for logging water, hand-logged sets, and deleting water, sets and walks/runs (their
  recording/raw log is only deleted after the Undo window).
- Tests: OptimisticStoreTest (instant, rollback, 40 fast taps, undo/restore, haptic gate). One
  run failed then passed on rerun: watch for flakiness. Not checked on the emulator.
- To do: oriented/shared-element transitions and predictive back.

### 1. Start position (camera trackers)
**Research (summary).** Nothing was copied from any project; only common ideas are used.
- Google's [ML Kit pose classification guide](https://developers.google.com/ml-kit/vision/pose-detection/classifying-poses)
  and [MediaPipe pose classification](https://chuoling.github.io/mediapipe/solutions/pose_classification.html):
  count reps from per-pose class scores, smooth them over time (EMA) and use separate enter and exit
  thresholds (hysteresis). Their classifier needs about 100 labelled samples per pose class. We
  don't have that from your phone, so the counters keep joint-angle rules with the same
  smoothing, hysteresis and debouncing ideas.
- Camera workout apps: [Form Coach](https://apps.apple.com/app/id6770110788) shows a framing box
  and an "I can see you" meter, turns its framing dots green when you're in frame, and starts
  the set when you hold still. [RepSquad](https://apps.apple.com/us/app/-/id6756504196) asks for
  a side view and counts down before starting. [Reptivity](https://apps.apple.com/us/app/reptivity/id6443751070)
  starts after a delay. A [home fitness guide](https://pressbooks.cuny.edu/homefitness/chapter/camera-based-fitness-workouts/)
  says to keep your head and feet in frame through the whole movement and not to stand in front of
  a bright window.
- Open-source counters, e.g. [FormCheck](https://github.com/ctsc/FormCheck) (a state machine with
  hysteresis) and others on GitHub. Several have no licence stated, so no code was reused from any
  of them. The ideas used here (hysteresis, smoothing, hold to start) are standard practice.

**Audit: causes found, each with a test that failed on the old code (exercise/StartPoseTest,
StrictnessTest):**
1. **Strictness also gated the start.** Strict push-ups needed 150° just to start, pull-ups a 145°
   hang, muscle-ups 155°, dips 160°. From a phone on the floor, a real lockout reads lower (your
   phone's earlier log showed 145-165°), so Strict could never start.
2. **Start accepted after 2 frames.** There was no steadiness check, and after 1.5-2 s of tracking
   loss the start was forgotten.
3. **Push-up position check used only shoulder→hip.** With the hips hidden or cut off by the
   picture edge (common close to the phone), the start was never accepted.
4. **Leg/arm side picked per frame by likelihood** (squats, sit-ups, bridges, wall sit, dips,
   plank). ML Kit guesses the hidden far limb and often scores it as high, so the angle flipped to
   the ghost limb.
5. **Timers paused on one bad frame** (plank, wall sit) and said "Timer paused".
6. **Vague framing messages** ("Turn side-on…") that didn't say which part was out of frame.
7. **High knees counted a lift from a single frame**, so one landmark glitch could count.

**What changed (all camera exercises):**
- **Hold to start.** The start position must be held steadily for about 1 s. Short glitches
  (up to 0.3 s) don't restart the hold, but moving through the pose does. Then a big "Ready"
  shows on screen, a chime plays and "Ready" is spoken (all silent when muted).
- **Calibrated to you, within safe limits.** The start pose is judged by a lenient floor (push-ups
  130°, pull-up hang 115° and a shoulder gap clear of the top, muscle-up hang 130°, dips 135°,
  standing knee 150°, sit-up torso 35°, bridge hips 142°). The angle you held becomes your own
  "back at the start" mark, lowered from the level's threshold to just under your start (Relaxed
  15°, Standard 10°, Strict 6° below), never below that floor. With a full lockout the level's
  threshold applies unchanged. Strictness still judges depth, height and the lockout between
  reps relative to your start.
- **Kept through tracking loss.** After a short loss the rep in progress is still dropped
  (1.5-2 s, as before), but your start is remembered for 5 s, so you carry on without another
  hold.
- **Setup step on the camera screen:** an outline of the start pose for that exercise (push-up,
  plank, lying, hanging, dip support, wall sit, side or front standing) in a dashed frame that
  fills with lime as you hold. The status line says exactly what's wrong, for example "Your
  feet are out of frame. Move the phone back or tilt it down". Joints on the very edge of the
  picture count as cut off. The guide fades away once counting starts.
- **Push-ups:** if the hips are hidden, the shoulder→knee or shoulder→ankle line decides
  push-up position instead.
- **Sides:** the limb facing the camera (nearer by ML Kit's depth) is kept. It only switches when
  the other side has been clearly nearer for 8 frames, or when the current side disappears.
- **Timers** (plank, wall sit) start after the 1 s hold, and that second is counted. They only
  say "Timer paused" after 0.4 s of broken form.
- **High knees:** a lift needs 2 frames, and counting starts after standing still for 1 s.
- **Auto-detect** skips the hold, since the camera has already watched you exercise for 1.5 s,
  and keeps the early reps. If you pick an exercise by hand, the hold applies.
- The debug panel shows "your top" (the calibrated angle).
- Tests: 203 unit tests pass. Existing tests now hold the start for over a second. New
  must-not-count cases: reps started without ever pausing at the top count 0, and a 6 s absence
  needs a new hold. The strictness tests now check the return-to-top threshold after a full start,
  plus the new "camera reads less than a textbook lockout" cases.

**Not tested on your phone or on real footage.** I have no licensed footage, so none was added.
To check these fixes, please record and send:
1. **Push-ups at Strict**, phone on the floor 2 m to your side, landscape. Hold the top for 2 s,
   then do 5 reps. Make a second clip with the phone closer (about 1.2 m) so your hips are at the
   edge of the picture.
2. **Pull-ups at Strict**, phone 2-3 m in front of the bar, angled up. Hang still for 2 s, then
   do 5 reps.
3. **Clips that must count 0:** walking past the phone, and push-ups started with no pause at
   the top.
Run each through "Test with a video" and use "Export pose trace". Name the files
`push_up__count5__strict_floor.csv` and so on, and put them in `app/src/test/resources/posetraces/`.
They then run as tests automatically.

### 2. Walk, brisk walk and run

All three use the same full-screen map, GPS pipeline, pause/resume, dimmed stats screen over
the lock screen, recovery after Android closes the app and raw log export. The kind only picks
the calorie rows and the words.

- **Choosing:** Walk / Brisk walk / Run chips above Start on the map sheet; the last choice is
  remembered (`AppSettings.lastActivityKind`). Routes `walk`, `briskwalk`, `running` open the map
  with that kind (`run` opens it with the last kind); `walkstart`, `briskwalkstart`, `runstart`
  also start recording. The suggestion card needs 3 min of moving, so it was only checked by
  unit tests, not on screen.
- **Suggestion:** after 3 min of moving, if the median moving speed of the last 3 min clearly
  fits another kind, a card offers "Switch to brisk walk / Keep walk" (map sheet and stats
  screen). Never switched without asking; a declined kind isn't offered again in that recording.
- **Bands (source):** 2024 Adult Compendium of Physical Activities (Herrmann et al., J Sport
  Health Sci 2024; pacompendium.com/walking): 17200 walking 3.5-3.9 mph "brisk" 4.8 MET, 17220
  4.0-4.4 mph "very brisk" 5.5, 17230 4.5-4.9 mph 7.0. CADENCE-Adults (Tudor-Locke et al., IJBNPA
  2019, doi:10.1186/s12966-019-0769-6): 100 steps/min is the moderate-intensity threshold brisk
  walking meets. The phone measures speed, so the bands are: brisk from 3.5 mph (1.56 m/s), back
  to walk below 3.0 mph (gap so it doesn't flip-flop), run from ~5 mph (2.24 m/s), run back to
  walking below 4 mph. All in `data/ActivityKind.kt`.
- **Calories:** a walk or brisk walk always uses the walking rows (adult rows extended with
  17220 and 17230; youth walking table tops out at 3.5 mph so faster walks use its top row); a
  run keeps the speed-based split (walking rows below 4 mph, running rows above). Steps a walk
  replaces use the walking cadence.
- **Shown in:** saved list ("Saved walks and runs", "1.20 km brisk walk in ..."), detail
  title, live label ("Brisk walking"), notification title ("Walking" / "Walk paused"), Home
  plan card ("last walk 25:00"), weekly summary ("km walked and run"), widgets (the Run button
  is now the last-picked kind and opens it), a new "Start walk" shortcut (trimmed to the
  launcher's limit, steps drops off first), detection prompt ("Track it as a walk?", opens the
  map with Walk started).
- **Old data:** `kind` defaults to RUN on `SavedRun`, `RunCheckpoint` and settings, so old runs
  and interrupted runs stay runs (tested in SavedDataCompatTest).
- **GPS fixes found by the new walk replays** (`walk_slow_500m` 0.8 m/s, `walk_1km` 1.3 m/s,
  `brisk_walk_1km` 1.7 m/s, each ending with a minute standing):
  - Standing after a brisk walk added ~12 m: right after a real stop the 20 s window still
    showed travel, so the Doppler 0 was taken for the emulator's stuck zero and the filter
    coasted. A zero is now only doubted if no moving Doppler reading came for a whole window,
    and a believed stop also stops the filter's velocity.
  - The slow walk read 555 m for 500 m: sideways position wobble added path length. While
    moving with Doppler on consecutive fixes, distance is now the Doppler speed over the
    interval; the path is still used for the first step after standing, gaps and no-Doppler.
  - Now: slow walk within 5%, standing adds < 3 m, all older replays unchanged.
- Not tested outdoors or on the phone yet (synthetic replays and the emulator only).

### 3. Lock screen and the finish animation

**Lock screen.** Android rules checked:
- An app can't open a screen from the background (Home, another app), except through a
  notification's full-screen intent. `setShowWhenLocked` alone only works if the app was in front.
- Full-screen intents: granted by default up to Android 13. From Android 14, Google Play revokes
  them for apps that aren't calling or alarm apps, and anyone can turn them off in Settings > Apps >
  Special app access > Full screen intents ([AOSP: full-screen intent limits](https://source.android.com/docs/core/permissions/fsi-limits)).
  A sideloaded install may keep the default; the app checks `canUseFullScreenIntent()` at runtime.
- OnePlus: OxygenOS 16 (Android 16) shows third-party Live Updates in Live Alerts once "Show Live
  Updates on Live Alerts" is turned on for the app ([Android Authority](https://www.androidauthority.com/oxygenos-16-features-3607625/)).

What it does:
- `LockStatsActivity` is a stats-only screen over the lock screen: current min/km (largest),
  average min/km, distance, time, calories; Pause/Resume; **hold to stop** (1.5 s fill, letting go
  cancels). No map, no navigation. Back asks to unlock. It closes itself on unlock.
- `RunService` watches screen-on while recording. If the phone wakes on the lock screen, it posts a
  full-screen intent (high-importance, silent channel "Walk and run lock screen") that opens it. That
  works after Home or another app too. It's posted on screen-on, not screen-off, so it never wakes
  the screen itself.
- The in-app running screen no longer shows over the lock screen (it exposed Show map and the app).
- Without the permission: the public ongoing notification stays the lock-screen view (stats in
  text, Pause/Resume). Settings > "Lock screen during walks and runs" says which one you get and
  links to the system setting.
- The notification's "Stop and save" now opens the app (`runstop`), so on the lock screen it needs
  an unlock and can't be hit by accident. The app then stops, saves and plays the finish.
- Android 16 Live Update: the ongoing notification asks to be promoted (`android.requestPromotedOngoing`,
  short text = distance). Not tested: it needs Android 16, and targetSdk is 35, which may stop it
  being promoted.
- Emulator: the full-screen intent was first suppressed. SystemUI logged "suppressive group alert
  behavior", because NotificationCompat's `setSilent()` silences through a group-alert trick. Removed
  (the channel itself has no sound). **Not re-checked after that fix.** The emulator kept crashing
  (see below), so the big lock-screen view is unverified on any device. Please check on the Nord 5.

**Finish animation** (`ui/finish/FinishShow.kt`):
- On black, the route draws as a glowing line, blue to green along its length, with a bright head.
  Start and finish pulse. Distance, time and pace count up (pace counts down to the real one). One
  true line fades in (`FinishLines`: first of a kind, longest, fastest pace with 2+ earlier 1 km
  efforts, week/today totals, minutes moving). Light haptic ticks.
- Then it settles into the summary: the map with the route and a "Replay finish" button. Tap skips.
- Plays once per activity (`AppSettings.finishShownFor`), the next time the app is open after the
  stop. That includes a stop from the lock screen (the app opens behind it, so it plays on unlock)
  or from the notification. Activities older than 12 h don't play.
- Replaces the short Daybreak burst for walks and runs. A full Daybreak asked for while it plays
  waits and plays afterwards.
- No route (indoors, very short): a pulsing point instead of the line.
- Frame clock: like Daybreak, `withFrameNanos` with the step capped at 50 ms; drawing reads the
  clock in the draw phase. "Remove animations": the finished picture, still, for 3.5 s (tap
  continues).
- Settings > "Preview finish" uses the latest walk or run, or a made-up route if there are none
  (never saved). It changes nothing.
- Checked on the emulator: it played on open for an earlier 11 s brisk walk (no-route version) and
  settled into the summary with Replay. **The route-drawing version wasn't seen on screen**; the
  emulator crashed before a recording with a route finished. Smoothness at 120 Hz is untested (the
  emulator renders at 60).

**Emulator problem (not the app, as far as I can tell):** today the emulator process dies whenever
the Home screen draws (fresh launch with the intro, or after setup). There's no exception in the
app's logcat; the emulator's host renderer reported "A device attached to the system is not
functioning". Screens opened by route (map, camera, finish) worked. In guest-GPU mode it survives
Home, but screenshots are black and the lock screen can't be dismissed. Worth a look on the phone
that Home and the Daybreak/nav-pill shaders run fine (they did on earlier days).

### 4. Daybreak ending
- The full Daybreak no longer zooms out by itself. It stops on the final stats ("Today so far").
  2 s after it settles, a small white "Tap to continue" fades in at the bottom (700 ms).
- A tap there plays the zoom back to the screen you were on. A tap earlier jumps straight to the
  final stats, and the hint follows 2 s later. Back still closes it at once.
- The short burst after a set is unchanged (still closes itself).
- "Remove animations": the final stats show, the hint appears without a fade, and a tap closes it
  with no zoom.
- One code path for the Settings preview and the real one. Screen readers hear "... Tap to
  continue" in its description.
- Checked on the emulator with Settings > Preview Daybreak: an early tap jumped to the final stats,
  the hint appeared after about 2 s, and a tap zoomed back to Settings. Reduce-motion wasn't tried
  on the emulator.

### 5. Timetable with blocks
- **Model** (`data/Timetable.kt`): a block holds one or more activities (any exercise, walk, brisk
  walk, run, water, steps), an optional start time and length, and an optional target per
  activity: reps or seconds, km, ml or steps. With no target it uses the usual daily goal; a walk,
  brisk walk or run with no target counts as done once you've done one.
- **Daily** mode repeats: every day; alternate (each block in set A or B, A on the start date, then
  B, then A); every 2 days (all blocks, then a rest day). The start date is picked with −/Today/+.
- **Weekly** mode: each block has its weekdays. A day with no blocks is a rest day. An empty
  timetable has no rest days, so nothing changes until you build one.
- Repeat dates count whole calendar days from the start date (epoch days, not milliseconds), so
  month and year ends, leap days, daylight saving and time zone moves can't shift them. Each day
  follows the phone's local date. Before the start the pattern carries on backwards, so past
  streak days see the same pattern.
- **Rest days**: the streak skips them (an empty rest day neither breaks nor adds; activity on one
  still counts). Home leaves the workout out of that day's score and shows "Rest day" with the
  next training day. No workout or streak reminder. Daybreak doesn't need the workout part that day.
- **Daybreak on training days** (your answer, 4 Dec): the workout part means every one of today's
  blocks done (`TimetableProgress.allBlocksDone`), plus water and steps as before. With no
  timetable it's still the first favourite's goal. Tested in `TimetableTest`; not seen on screen.
- **Editor**: Settings > Timetable > Edit (and "Set up"/"Timetable" on Home) opens a screen with
  Daily/Weekly, repeat, start date, the blocks (↑/↓ to reorder, Edit, weekday chips or A/B), Add
  block, and the next 14 days (A/B, the number of blocks, or Rest). The block editor adds and
  removes activities, sets targets, time (or "Any time"), length and Delete. Changes save at once.
- **Home**: swipes between today's blocks (timed first, by time). It shows the next unfinished one,
  each activity's progress from real data, and "Start <activity>", which opens the counter, the
  map with that kind, the log dialog, Water or Steps. Tap a time to change it. No blocks: "Set your
  timetable." Rest day: "Rest day today. Next: ...".
- **Reminders**: one per timed block at its time, unless every activity in it is done
  (`block-<id>-<date>`, so never twice). Start opens its first unfinished activity.
- **Widgets**: the streak follows rest days; the streak widget says "Rest day" or "Next: <block>".
  Exercise goals use a block target when there is one.
- **Shortcuts**: today's next block is the first long-press shortcut, opening its first activity.
  None on rest days. Republished when the timetable changes and each time the app opens.
- **Migration**: older settings have no `timetable`. Then `AppSettings.plan` turns the old daily
  times into one Daily, every-day block per activity, with the same times and lengths and ids
  `slot-<ACTIVITY>`. The old `slotMinutes` stay in the file untouched. The first edit saves the
  new timetable. Setup's timetable page still sets four times (saved as those blocks). If you've
  built your own timetable, setup keeps it and says so.
- Tests (`data/TimetableTest`, `notify/ReminderPlannerTest`): every repeat across month/year ends
  and leap years, before the start, a time zone change (same instant in London and Tokyo), DST in
  three zones over 9 months, weekly rest days, the empty timetable, migration and old JSON, streaks
  over rest days and missed training days, progress and targets, block reminders, no streak
  reminder on a rest day.
- Checked on the emulator: the migrated four blocks; Every 2 days and Alternate in the 14-day
  preview; A/B chips; adding a target and Water to a block; Home showing the next block with
  "Start run"; and, with a weekly test timetable pushed to the emulator only, Home's rest-day card
  and "Rest day" on the workout card. Two fixes came from this: picking a repeat now sets the start
  date to today (it had counted from 1970 while showing "today"), and "No target" no longer
  overflows. The emulator then crashed twice more while drawing Home (same renderer problem as in
  item 3), so the Settings summary row, the widgets and the shortcut weren't seen on screen.

### 6. Weather: manual location
- A pin button next to Refresh on Home opens "Weather location": "Use my current location", and a
  search box. After 3+ letters and a short pause it asks WeatherAPI.com's search
  (`search.json`, the same key) and lists matches (name, region, country). Tap one to pick it.
  Only the typed text is sent. If the search fails it says so; with no matches, "No places found".
- The pick is saved (`AppSettings.weatherPlace`; absent in older files = current location). The
  forecast is then asked for that place's coordinates, with no location permission needed. Under
  the temperature Home shows the place name and "Picked place" or "Current location".
- Sun and moon: forecasts now keep the place's time zone (`tz_id`). The dial compares the place's
  sunrise/moonrise with the time there, and says "Sunset, local" when the place's clock differs
  from the phone's. Older caches without a zone use the phone's.
- A forecast cached for another place is never shown (not even offline), so after switching you
  never see the old town's weather under the new name.
- Widgets: the sky widget uses the cached forecast for the current choice only, with sun times in
  the place's local time, and shows the place name after the condition.
- Going back to current location asks for location permission if it was never given.
- Tests (`data/WeatherPlaceTest`): search parsing (bad bodies give nothing), the place's local
  time for the dial across the date line (Kyoto), and older settings/caches loading. I checked the
  live response shape once with the app's key: search for "Kyoto" (name/region/country/lat/lon)
  and a forecast for Kyoto's coordinates (`tz_id` Asia/Tokyo).
- **Not seen on screen:** the emulator crashed each time Home was drawn after this change (same
  renderer problem), so the pin button and the picker dialog are unverified visually. Please
  check on the Nord 5.

### 7. Icons: refresh and cog
- Refresh on Home is now a round button with a circular arrow (`RefreshButton`, `IconPaths.REFRESH`).
  Each tap turns it one full turn in 750 ms with a strong ease-out (cubic-bezier .16,1,.3,1). A
  tap mid-turn starts a fresh turn from where it is. With "Remove animations" it doesn't turn.
- A failed refresh is clear: the arrow and its ring turn soft coral, and a line appears, "Couldn't
  refresh. Showing the weather from 14:05." (or "Couldn't refresh." with nothing saved), read out
  by screen readers. The next good load clears it. It counts as failed when a tap brings back
  only the saved forecast, an error, or no location.
- Home's settings button is a cog (`IconPaths.COG`, drawn for this app: eight teeth and a hub).
- The three new icons (cog, refresh, pin) were rendered from their path data and look right. On
  the emulator, Home crashed the emulator before it finished drawing (same renderer problem), so
  the turn and the failed state are unverified on screen. Please check on the Nord 5.

## Overnight checklist (design/OVERNIGHT.md)
Resume from the first item that isn't done.

- [x] Phase 1: runs, GPS and calories
- [x] Phase 2: muscle-up counter (bar lock, video testing, zero-count tests)
- [x] Phase 3: camera counting for squats, sit-ups, dips, lunges, plank (one at a time)
- [x] Phase 4: 3-4 more camera exercises
- [x] Phase 5: app shortcuts
- [x] Phase 6: auto-detect (walk/run prompt, camera exercise detection)
- [x] Part A: notifications
- [x] Part B: widgets
- [x] Part C: UI polish (+ wheel pickers for age, height, weight)
- [x] Part D: tab switching
- [x] Part E1: Daybreak animation
- [x] Part E2: intro zoom fix (done before E1 because it's a visible bug on every launch)
- [x] MORNING.md
- Phase 7 (watches): skipped, as asked.

## Part E1: Daybreak
- New `ui/daybreak/Daybreak.kt`, drawn above every screen by `DaybreakHost` in AppNav.
- Full version (about 8.6 s) plays the first time each day the planned workout, water and step
  goals are all met (checked on Home, which is always composed in the tab pager, so it fires on
  whichever tab you meet the last goal). Steps count only once loaded; with no working step
  source they're left out. The day is remembered in settings (`daybreakDay`, absent in older
  files so they still load).
- Short version (1.8 s, beats 1-3) plays when a set with reps or a run has just been saved.
- Beats as specified: night sky with stars and moon, rep blocks (from this week's real reps)
  lift one by one, burst into 420 pooled lime particles with trails that swirl into a vortex
  with rising haptic ticks, collapse into an orb with a shockwave ring that bends the sky, the
  orb dashes along the horizon and climbs the sun arc leaving an orange trail and becomes the
  sun, sky floods to dawn with slow rays while the moon fades, water rises with a sun glint and
  six bubbles, a line of light draws the looped T, which tilts into the switch and flips on with
  a ripple, then today's real reps, water, steps, calories and streak roll in on flip-clock
  tiles, and the camera dives through the switch back to the app.
- Android 13+: the sky, stars, sun glow, rays and both ring distortions are one AGSL shader.
  Older versions draw gradients, stars, rays and rings with Canvas (no distortion).
- No allocations per frame: particle positions are analytic in time (no per-frame state), the
  wave path is reused, digits and labels are measured once. The timeline caps each frame's step
  at 50 ms like the intro, so a slow frame slows it rather than skipping a beat.
- Tap anywhere or press back to skip (220 ms fade). With "Remove animations" on, the short one
  is skipped and the full one shows its final frame (switch on, stats) for 4 s, tap to close.
  Haptics on, no sound.
- Settings > Daybreak > "Preview Daybreak" plays the full version with today's numbers and
  writes nothing (the heading says "Today so far" instead of "All goals met today").
- Emulator: recorded with screencap bursts and refined twice (removed grey glow blobs behind
  blocks, shortened and dimmed particle trails that washed out to white, toned down the sun
  glow and rays, moved the sun lower on the arc and the switch higher so they don't overlap,
  added a heading over the stats). Tap to skip checked. Smoothness at 120 Hz and haptic feel
  are not measured: the emulator runs well below that. Test on the phone.

## Part E2: intro zoom fix
- Cause: the app underneath was only composed when the zoom began, so its first (slow) frame
  landed in the middle of the zoom and the time-based timeline jumped past it. On a cold start the
  zoom was often never seen.
- Now the app content is composed and drawn (hidden inside a tiny circle) from the very first intro
  frame. The zoom waits until that content has actually drawn once before it starts.
- The timeline runs on frame callbacks with a cap on how much time one frame may advance (250 ms
  while the logo draws, 50 ms during the zoom). A long frame now slows the zoom slightly instead
  of skipping it.
- Progress is read only in the draw and layer phases (Canvas draw lambda, graphicsLayer and
  drawWithContent), so the 60/120 frames per second of the intro don't recompose anything.
- A full-screen tap layer sits above everything during the intro: tap to skip, and taps can't fall
  through to the app underneath.
- Tested on the emulator with cold starts (force-stop, then launch, with a screencap burst):
  normal launch shows the word growing with Home visible inside the O, then Home revealed
  through the circle; first launch (setup not done) opens onto "Pick your top 3". Not tested on
  the phone yet.

## Part D: tab switching
- The four tabs now live side by side in a HorizontalPager with all of them kept composed (no
  rebuild on a switch, state kept). Swipe between them with your finger and its velocity; taps on
  the nav drive the same interruptible spring (damping 0.82, medium-low stiffness), so fast
  repeated taps redirect the motion instead of queueing. Back from another tab springs home.
- Home's slot swipe and the water bottle pager still work: their own horizontal drags are
  handled first, so swiping the slot changes the activity, not the tab (checked on the emulator).
- The lime nav pill is liquid: its leading edge rushes to the new tab on a stiff spring and the
  trailing edge follows on a softer, bouncier one, so it stretches across and settles with a
  bounce. Tab widths, labels and icon colours follow the pager position continuously, a beat
  behind the pill. Pages ease with slight parallax, scale and fade. A light haptic tick marks
  each settled change. With "remove animations" on, switches are instant.
- **Frame timing** (emulator, Pixel 8 image, 12 rapid tab taps, `dumpsys gfxinfo`; the emulator
  renders far slower than a phone, so compare before vs after, not absolute numbers):
  before (AnimatedContent, 550 ms tween): 269 frames, 8.2% janky, 50th/90th/95th percentile
  23/40/65 ms. After (four runs): 1.6% to 7.7% janky, 26/30-34/32-48 ms. The 120 Hz target can only
  be measured on the Nord 5 (Settings > Developer options > Profile HWUI rendering, or the same
  gfxinfo command); not done.
- Fixed while testing: the first parallax version shifted neighbouring tabs into view at the edge.

## Part C: UI polish
- **Wheel pickers** (your request): one WheelPicker component, a horizontal drum you drag. The
  centre value is large and sharp; neighbours shrink, fade, blur (Android 12+) and turn away like a
  wheel bent away from you. It flings with momentum, snaps to each value, uses tabular digits so
  spacing never jumps, and clicks with a sound and a haptic tick as each value passes the centre.
  Tap a value to pick it. TalkBack reads it and can adjust it. With animations off: no blur or
  tilt. Used for age, height and weight (About you, in setup and Settings), the step and water
  goals in Settings, and the Workout tab's daily-goal and log-amount dialogs. A field that isn't
  set says "Not set: drag or tap to choose" and saves nothing until you do.
- Checked at 1.3x font on all four tabs and on a small 360x640 dp screen at 1.3x font. Fixed:
  "Log by hand" clipped at large text (now sizes to its text), the Workout hint row overlapping
  History and + on narrow screens (now one row where the hint shortens first), quiet hours
  "to" floating oddly (From and Until rows), the 2x1 streak widget clipping its number.
- **Calories consistency:** the Steps tab showed a generic 0.04 kcal per step that ignored your
  details. It now uses the same estimate as the Calories screen, and says "add details" instead
  of a number when details are missing (test added).
- On a very short screen (360x640 dp) with large text the Workout chart has no room and is
  left out rather than squeezed; the Nord 5 is much taller.

## Part B: widgets
Ten widgets built with Jetpack Glance 1.1.1, on the app's indigo gradient card (opaque, so they
read on light and dark wallpapers) with lime buttons and white glass. All resizable, real data
only, with empty states (steps not set up, no sets this week, add details for calories, weather
off or not loaded yet). Picker previews are static layouts with the look and labels only, no
made-up numbers.
1. Quick water 1x1 (tap = +250 ml). 2. Water bottle 2x2 with level and +250 ml: this is the
original water widget, same class name, so ones already placed keep working with the new look.
3. Steps ring 2x2. 4. Streak 2x1. 5. Quick start 4x1 (first favourite, run, +250 ml).
6. Today 4x2 (favourite reps, water, steps, calories). 7. Week 4x2 (blocks like the Workout tab).
8. Sun and weather 4x2 (from the forecast Home already loaded; it never requests weather itself).
9. Calories 2x2 with a breakdown. 10. Dashboard 4x4 (ring, bottle, numbers and quick start).
Graphics (bottle, ring, blocks, sun arc) are small bitmaps drawn on demand. Battery: widgets
redraw only when their data changes (water, workouts, runs, settings, profile; debounced),
after each background step sample, after a weather load, and every 30 minutes as a fallback.
Settings has "Home screen widgets" with an Add button per widget where the launcher supports
pinning. Glance can't use Space Grotesk, so widget text is the system font in bold.
Checked on the emulator at every target size through a debug-only widget gallery
(app/src/debug, hosts each widget; needs `adb shell appwidget grantbind --package com.tsuyoku`),
because that emulator's launcher couldn't be driven to place widgets. Not checked on the Nord 5's
launcher.

## Part A: notifications
Settings → Reminders, every type off until you turn it on; the first switch you turn on asks
for notification permission (refusal keeps it off and shows a button to the app's notification
settings). Quiet hours default 22:00-07:30, adjustable; nothing posts inside them.
- **Water:** between your hours (default 09:00-21:00), only when more than a glass behind an even
  pace to the goal, at most once per 2 hours, never once the goal is met. "+250 ml" logs a glass
  from the notification (checked on the emulator: the glass was saved and the reminder cleared).
- **Workouts:** at each timetable slot (within 15 minutes after it), only if that activity isn't
  done today. "Start" opens the push-up or pull-up counter, the run screen, or Steps for walks.
- **Step goal reached:** once a day. **Streak:** in the evening (default 20:00) only if you
  have a streak and nothing is logged today. **Weekly summary:** on your chosen day and time.
- **Run controls** while recording stay as they were (the run notification, Phase 1).
How: a pure ReminderPlanner decides (unit-tested for every rule, quiet hours across midnight,
never posting a key twice) and a WorkManager check runs every 15 minutes while any reminder is
on, plus once right away when you turn one on or open the app. WorkManager work survives reboots;
a boot receiver also re-registers walk/run detection. Android may delay the 15-minute check in
deep sleep, so a slot reminder can arrive late; it's dropped after its 15-minute window rather
than nagging late. Checked on the emulator: the water reminder posts and its action works.

## Phase 6: auto-detect (beta)
**Walks and runs** (Settings → Walks and runs, off by default): Android's Activity Recognition
Transition API (Play Services location 21.3.0, added only for this; runs still use the platform
GPS). Only walking and running are requested, so vehicles and cycling are ignored. A prompt
("Looks like you're running. Track it?") goes out after 1 minute of running or 5 of walking
(short walks ignored), at most once per 30 minutes, and never while a run is recorded or an
interrupted one is waiting. Tapping it opens the run screen and starts recording.
"Record runs automatically" is a separate opt-in: Android only lets an app start location
tracking from the background with location "Allow all the time" (ACCESS_BACKGROUND_LOCATION,
asked only when you turn this on) and battery optimisation off; without both it falls back to the
prompt, and Settings says why. The decision logic is unit-tested (WalkRunDetector); the
Activity Recognition events themselves can't be produced on the emulator, so **detection is
untested on a real phone**.
**Camera exercise detection** ("Not sure? Let the camera work out the exercise" under Start set
on the Workout tab): a heuristic ExerciseDetector looks at 3 s of pose (orientation, which joints
move and how much, hands fixed on a bar, foot spread, knee height) and names one of the camera
exercises, or nothing. Nothing is counted until the same answer holds for 1.5 s; the buffered
frames then go through that exercise's counter so the first reps aren't lost. The name shows on
the camera screen with "Change" (one tap to pick another; picking by hand stays available).
Tested on synthetic movement: squats, push-ups, pull-ups and jumping jacks are recognised;
standing, walking in place and an empty frame give nothing and count nothing. Not tried on
real footage; "Test with a video" is the way to check it.

## Phase 5: app shortcuts
Long-press the launcher icon: "Start <first favourite>" (camera workouts open the counter,
hand-logged ones open the Workout tab's log dialog), "Start run" (opens the run screen, doesn't
start), "Log water" (Water tab), "Steps" (Steps tab). Round lime icons with ink glyphs. Published
as dynamic shortcuts and republished when the favourites change. They use the same route extra
as widgets and notifications, so the intro is skipped, setup shows first if unfinished, and a run
or camera set in progress is never ended (screens open on top). Checked on the emulator: all four
are published and the log route opens the right dialog. The launcher's long-press menu itself
wasn't opened there.

## Phase 4: more camera exercises (all beta)
Chosen without waiting, as asked, for how reliably one phone camera can judge them:
- **Jumping jacks** (front): high. Hands overhead and feet apart vs arms down and feet together
  are big, unambiguous joint positions. Arms-only jacks are rejected ("jump your feet wider").
- **Glute bridges** (side, lying): high. Hip angle swings from ~130° to ~170°; needs lying with
  knees bent. Hip lift 158/165/172° by strictness.
- **Wall sit** (side, timer): high. Knee 70-105° (115/105/97 by strictness) with an upright back;
  pauses and says why (slide lower, too low, back off the wall).
- **High knees** (front or side): medium-high. Each knee lift to hip height counts (relaxed 0.35,
  standard 0.15 thigh lengths below the hip, strict above it); marching doesn't count. Found and
  fixed while testing: from the front a lifted thigh looks shorter, so the yardstick is the
  standing thigh length.
Not chosen: burpees (fast, many hidden phases: low), hanging leg raises (needs the bar view and
hips often hidden: medium), pike push-ups (hard to tell from push-ups from one angle: medium),
side plank (fine, but close to plank; easy to add next).
Adding an exercise is a config with forLevel, a tracker, one trackerFor line, an ExerciseType
entry and its tests (bodyweight/MoreTrackers.kt shows the pattern). Calories: jacks and high
knees use 02020 vigorous calisthenics (7.5); wall sit uses light calisthenics; under 18 these use
the Youth push-up row (no jumping-jack row in the tables read), noted as rougher.
The workout pickers (Workout sheet, setup, Settings) now scroll, so the 16-item list stays usable.

## Phase 3: camera counting for squats, sit-ups, dips, lunges and plank (all beta)
All five are camera-counted now, marked "(beta)" in setup and the pickers, with a beta note on
the camera screen. Logging by hand stays: the Workout tab shows "Log by hand" next to "Start
set" for every camera workout. Each has a setup hint with the best angle, the live skeleton
highlight and gauge, guidance, spoken counts, rejection reasons, all three strictness levels,
"Test with a video", and unit tests for counting, cheating and idle cases
(bodyweight/BodyweightTrackersTest). They share BodySignals and a TwoPositionTracker base.
Built in the order asked, each finished with its tests before the next.
- **Squats** (side): stand with knee 160°+, bottom knee 110/100/90°. Torso must be upright, so
  knee bends while lying don't count. Half squats say how deep you got.
- **Sit-ups** (side): shoulders back within 25° of the floor, then torso raised 55/65/75°, knees
  bent to 130° or less. Crunches and straight-leg sit-ups are rejected with the reason.
- **Dips**: lock out (145/150/160°), lower to 100/90/80° elbow with the hands fixed on the bars
  and the shoulders dropping at least 0.35 upper-arm lengths. Bending the arms without dipping
  (hands moving) doesn't count.
- **Lunges** (side): both knees 160°+ standing, then front knee 110/100/95° with the back knee
  bent and the feet split at least 0.8 thigh lengths; left and right are counted separately and
  shown. A squat with the feet together doesn't count.
- **Plank** (side): the timer runs only while shoulder-hip-ankle is 150/160/168°+, the body is
  within 30° of level and the shoulders are over the elbows/hands (lying flat doesn't count). It
  pauses and says why (hips sagging, hips too high, not level, not on your arms), and speaks
  every 10 seconds. Saved as seconds.
Checked on the emulator: the squat counter opens with its hint, strictness chip and beta note
(the emulator camera can't show a person). Not tried with a real person or real footage.

## Phase 2: muscle-up counter (still beta)
- **Bug proved:** standing and raising the arms straight up, then straight down, counted 3
  muscle-ups in 4 tries with the old tracker (MuscleUpTrackerTest.armRaisesWhileStandingNeverCount).
- **Rebuilt tracker:** uses the pull-up BarLock (hang still with hands above the shoulders; the
  bar is where the hands stay). A rep must go hang (straight arms) → pull → transition (shoulders
  at the bar) → support lockout (shoulders above the bar, straight arms) → hang. Hands moving off
  the bar drops the rep. Joints hidden by the bar for up to 1.5 s keep the rep alive. Works from
  the front or the side (one arm visible; body scale falls back to upper-arm length).
  Rejections say why: no lockout on top, pull higher and turn over, hands left the bar, too fast.
- **Zero-count tests (synthetic):** arm raises, pull-ups only, dips only, swinging while
  hanging, jumping to support then dropping off, walking past. Counting tests: front view, side
  view with one arm, joints hidden mid-turnover, each strictness level.
- **"Test with a video"** (camera screen, every camera exercise): pick a video, it runs the same
  ML Kit pose model and counter at 15 frames per second, then shows the count, each frame with its
  skeleton (scrub slider), a phase timeline with counted and rejected ticks, what happened when,
  and "Export pose trace". Checked on the emulator with a screen recording (no person, counted 0;
  about 30 s to analyse 5 s there). Not tried with real exercise footage.
- **Traces as fixtures:** PoseTrace format and a test that replays every
  `src/test/resources/posetraces/<exercise>__count<N>__*.csv` through the matching counter.
- **Footage needed to drop the beta label** (filmed with permission, or openly licensed, e.g.
  CC BY on Wikimedia Commons; nothing was downloaded): at least 3 different people, each filming
  5+ strict muscle-ups and 5+ kipping ones, from the front and from the side (phone 3 m away,
  bar and whole upper body in frame, 1080p, steady). Plus failures that must count 0 from the
  same setups: pull-ups that don't turn over, chicken-wing attempts, jumping to support,
  negatives only. Run each through "Test with a video", export the trace, name it
  `muscle_up__count<N>__<note>.csv` and add it to the test fixtures.

## Phase 1: runs, GPS and calories (design/NEXT.md)
Checked on the Pixel 8 emulator with GPX routes; **not yet run outdoors on the Nord 5**.

**Bugs, each confirmed with a failing test first (RunBugsTest):** chunky line (16 points in
120 s of walking), bad first fix adding a false 150 m jump (747 m for 600 m), current pace
stuck after stopping (5'33" after 20 s still). Not unit-testable as written and fixed by
reading the code: no location before a run (the screen now listens itself), GPS-off error
wiped every second (now kept until GPS returns, checked on the emulator), map inside a
scrolling list (now full screen), camera spinning on noisy bearings (smoothed), run lost on
process death (checkpoint every 5 s; checked by reinstalling mid-run on the emulator).

**GPS pipeline (run/GpsSmoother.kt):** waits for 3 agreeing fixes before counting; Kalman
filter (constant velocity, per-axis, weighted by accuracy, Doppler velocity when the phone gives
speed + speed accuracy); innovation gate rejects jumps, 4 agreeing outliers re-anchor without
adding distance; distance only while moving (Doppler speed, or filter speed plus 20 s net
travel). Found on the emulator: it sends a stuck speed of 0.00 while moving, which first made
every run 0 m; Doppler is now ignored when it contradicts clear travel (test added).

**Replay tests (GpsReplayTest)** with fixtures in the exported log format
(tools/make_gps_fixtures.py, correlated ~4 m noise): straight 1 km within 3%, two 80 m laps
within 4%, standing 5 min adds < 3 m, tunnel (60 s gap) within 4% with no re-anchor, bad first
fix within 4% starting at the real start, restore from checkpoint. Without Doppler speed the
filter can only use position: standing 5 min then adds up to ~60 m and the loop reads +7%.
The debug view (tap the GPS chip) shows "GPS speed: yes/no" so this can be checked outdoors.

**Location provider choice:** recording uses GPS_PROVIDER (1 Hz raw GNSS with Doppler speed,
speed accuracy and bearing; no Play Services). The fused provider can blend in Wi-Fi/cell fixes,
hold or snap positions when still and doesn't always pass speed accuracy, which makes distance
harder to trust. The run screen uses the platform fused provider (Android 12+) only for the
quick "you are here" dot before a run.

**Run screen:** full-screen map, stats/controls/notices/saved runs in a bottom sheet; dot with
accuracy circle; Re-center jumps to the newest fix or shows "Waiting for GPS"; Follow / North up
toggle with smoothed heading. While running, a dimmed map-free stats screen saves battery (Show
map brings it back); it shows over the lock screen, and Back while locked asks to unlock. The
notification is public, so distance, time, current and average pace and calories show on the lock
screen, with Pause/Resume and Stop. GPS quality in plain words; counters in the debug view.
Interrupted runs: Resume / Save it / Discard (confirm). Battery help: opens Android's "allow
background use" prompt when updates stall, after a restore, or as a tip before a run.
Raw GPS log per run in private storage; "Export raw GPS log" shares it (FileProvider).
Not checked: the real lock screen (the emulator has no lock), notification actions with the
screen off, screen-off recording on OnePlus, sticky restart after a real kill.

**Calories (data/Calories.kt, Profile.kt):** profile (age, height, weight, sex) on the phone
only, asked in setup (skippable page 4 of 5), in Settings, and once on Home for existing users.
Resting energy Mifflin-St Jeor (18+) or Schofield weight-only (under 18); MET values from the
2024 Adult Compendium pages (running/walking/conditioning) and METy from the Youth Compendium
manuscript table (both read from the sources, codes noted in the code). Active kcal =
(MET - 1) x resting kcal/min x minutes. Runs use time per GPS speed bucket (moving only), logged
runs/brisk walks use self-paced values, strength uses set time (or ~3 s/rep), rougher. Steps a run
or logged walk/run would produce are subtracted from the day's steps first. Climb is not used:
phone GPS altitude is too noisy to trust. Shown as "about N kcal": live on the run screen, in
the run summary and saved runs, on Home, and a Calories screen with D/W/M and a breakdown.
No targets for anyone; under 18 says so. Missing details ask for them instead of a number.

All 9 stages of PLAN.md are built, each committed locally (not pushed). Every stage passed
`./gradlew testDebugUnitTest assembleDebug` (71 unit tests at the end).

## Summary

**Works (verified):**
- Unit tests cover all the counting logic (push-up, pull-up, muscle-up, generic cycle counter),
  GPS maths and filtering, water stats, trainer rules and the JSON store.
- On the Android emulator (Pixel 8, API 35), every screen opens without crashing. Checked there:
  water quick-add persists; a simulated-GPS run accumulates distance and saves; the 3D map
  shows buildings, the route and attribution; a recording saves and replays while counting
  continues; the trainer plan renders.
- The push-up counter ran on your Nord 5 before this session. Its thresholds were retuned from
  that test's log (see Stage 0), but **the retuned version hasn't been tried on the phone**.

**Not verified / known gaps:**
- Nothing except the push-up counter has run on a real phone. Pull-up and muscle-up counting
  were never tried on a real bar. The emulator camera can't show a person.
- The run tracker hasn't been used outdoors. A run in progress is lost if Android kills the app.
- The water widget hasn't been placed on a real launcher (the provider registers correctly).
- Recording + counting together depends on the camera hardware; the fallback paths
  (record-only, frames-stopped warning) haven't been triggered on a real device.
- The muscle-up counter is beta: the fast transition is partly hidden by the bar.
- APK is large (~155 MB debug) because of bundled ML Kit models (fast + accurate) and MapLibre native libraries
  for every CPU type.

## How to test each feature on your phone
Install with `./gradlew installDebug` (phone on USB, debugging on). Allow camera, location
and notifications when asked.

1. **Push-ups:** Home → Push-ups. Phone on the floor 1.5–2.5 m to your side, landscape is best.
   Do 5 full reps, 2 half reps. Expect 5 spoken counts; half reps show "Not counted". Tap
   **New set** → History shows the set. The debug panel shows the angles if it misses reps.
2. **Pull-ups:** Home → Pull-ups. Phone 2–3 m in front of the bar, tilted up so hands and head
   are in frame. Reps count when your nose clears your wrists and you return to straight arms.
3. **Muscle-ups:** Home → Muscle-ups. Tick checklist items (they persist). "Open automatic
   counter (beta)" counts hang → lock out on top → hang.
4. **Recording:** On any counter tap **● Record**, do a set, tap **■ Stop rec**. The set
   appears in History with "● video"; tap ▶ to replay. If your phone can't record and count
   at once, you'll see a red-banner message saying counting is paused.
5. **History:** Home → History. Best sets per exercise; delete removes the set (and its video).
6. **Water:** Home → Water. Tap +250 etc., change the goal, delete an entry. **Widget:**
   long-press your home screen → Widgets → Tsuyoku Water → place it; tap **+250 ml** and
   check the app shows the same total.
7. **Run:** Home → Run → Start run (allow precise location + notifications). Go outside, walk
   or run a few minutes. Check the notification (pause/stop work from it), lock the screen and
   confirm time keeps going. Stop & save → the run appears under Saved runs. Standing still
   should add ~0 km; the GPS line shows how many fixes were filtered.
8. **3D map:** On the Run screen with mobile data or Wi-Fi: the map tilts, shows 3D buildings in
   cities, draws the route and follows you. Pan the map → **Re-center** brings follow back.
9. **Trainer:** Home → Trainer. Enter your maxes and days per week → Start plan. Today shows sets
   × reps (or a rest day). **Count** opens the matching counter; **Mark workout done** ticks the
   week strip. A counted set better than your entered max raises future targets automatically.

## Debugging on the phone
`adb logcat -s ExerciseTrace` prints one line per camera frame (angles, phase, count, fps):
send me that output if counting is off.

## Phase 2b: strictness and settings (design/NEXT.md)
Done before Phase 1 at your request. Checked on the Pixel 8 emulator (API 35); **not yet on the
Nord 5**, and no counting at any level has been tried with a real camera.

- **Strictness** (Relaxed / Standard / Strict) applies to the push-up, pull-up and muscle-up
  counters with the NEXT.md table: push-up lockout/depth 135/100, 140/90, 150/85; pull-up bottom
  elbow 120/130/145, nose vs bar -0.25/-0.15/0.0, shoulders-near-bar 0.55/0.45/0.35; muscle-up
  lockout 135/145/155 and shoulders over the bar 0.2/0.3/0.4. Only these thresholds change;
  smoothing, timing and bar lock are shared.
- **Standard is today's behaviour exactly:** `forLevel(STANDARD)` returns the unchanged default
  config (tested for equality), and settings saved before this (no `strictness`) load as Standard.
- **Saved with each set:** `WorkoutSession.strictness` (null for hand-logged and older sets).
  History shows it ("strict counting"). The camera screen shows the level as a chip (white for
  Standard, lime otherwise). A set uses the level that was set when the camera screen opened.
- **Setup** has a "How strict?" page between picking workouts and the step source, so it is 4
  pages with your timetable page kept last.
- **Home** has a round 44 dp settings button to the right of the streak chip.
- **Settings screen:** strictness, steps from, step goal (±500, 1,000-40,000), water goal (±250,
  500-6,000 ml), the timetable (set, adjust by 15 minutes, or clear each slot), weather on/off,
  favourite workouts (tap one to replace it) and "Run setup again". Picking a step source asks for
  its permission like setup does.
- **Weather off** stops all weather requests and location prompts; Home says "Weather is off".
  Older installs default to on. The old `weatherEnabled` field stays as the "asked for location
  once" flag.
- **Run setup again** only sets `setupDone = false`; setup reopens with your current picks,
  strictness, step source and times. Nothing is deleted (tested).
- Tests: 10 strictness tests (exact thresholds, Standard equals the old defaults, only thresholds
  differ, and synthetic reps that count at one level but not the next, for all three counters),
  plus compatibility tests for old settings and sets, and set saving with strictness.
- Also fixed: the Settings route needed adding to the route allowlist (`Features.kt`); Home now
  shows the loading state instead of the old "allow location" text while weather loads after
  you grant location; setup card titles no longer run into their rank badge.

## Redesign v2 (design/DESIGN.md v2)
Replaces the first redesign. Built in eight stages, each built, unit-tested and committed
locally (not pushed). Checked on the Pixel 8 emulator (API 35); **not yet checked on the Nord 5**.

1. **Theme and nav:** 170° indigo gradient, lime accent, ink nav and sheets, glass cards; header
   is the animated mark plus the title; floating four-tab nav (Home, Workout, Steps, Water) whose
   lime pill grows on a spring; tab switches slide 70 dp, scale from 0.96 and keep each tab's state.
2. **Intro:** real 9 s timeline; after the O-switch the drawing zooms 34× into the O and the next
   screen grows out of it. The old side-by-side ending is gone.
3. **Data:** five hand-logged workouts (squats, sit-ups, dips, lunges, plank in seconds),
   `byHand` sets, settings.json for setup, favourites, goals, step source, slot times and the
   weather opt-in. Older files load unchanged (tests).
4. **Setup:** pick your top 3, then the step source; shown once (also after updating).
5. **Workout tab:** favourite chips (hold 600 ms to swap), block chart with clear-and-fill,
   percent of goal (tap to edit), hand logging, History and muscle-up steps links.
6. **Steps tab:** Health Connect or the phone's step sensor, step goal, estimates.
7. **Home tab:** streak, next activity slot, plan target, WeatherAPI.com weather with a sun and
   moon dial, today's score dial, seven-day strip.
8. **Water tab** (six bubbles, 150-750 ml) and glass restyle of the remaining screens and widget.

**Decisions:**
- **Toolchain:** Health Connect 1.1.0 (current stable) requires compileSdk 36, so the Android
  Gradle plugin moved 8.7.3 → 8.10.1 and compileSdk 35 → 36. targetSdk stays 35, so runtime
  behaviour is unchanged. Guava 31.1-android is declared explicitly because Health Connect pulls
  it in at runtime and otherwise hides CameraX's ListenableFuture at compile time.
- **Rolling digits** keep the high-to-low trailing you asked for, at about 130 ms per digit and
  35 ms between places (the brief says about 120 ms).
- **Home score** averages the first favourite workout, water and steps (each capped at 100%,
  skipping steps when no source works). The workout card shows the first favourite.
- **Plan target names** ("Daily walk", "3 km run", "Push-ups goal") are labels; every number in
  them is real.
- **Water** follows the brief's "exactly six bubbles", which replaces the first redesign's 36
  bubbles and log burst. Goal, today's drinks and history open from the percent chip.
- **Trainer and Run** now open from Home's plan target (View plan / Start run); History opens
  from the Workout tab; muscle-up steps from the Workout tab when Muscle β is selected.
- **Counter screen** keeps an ink card over the camera for legibility; everything else is glass.

**Changes after the first v2 phone test (your requests, overriding the brief where noted):**
- **Timetable in setup:** a third setup page sets walk, run, push-up and pull-up times, or
  *Later*. Until a time is set, Home says "Set your timetable." and its tiles show the current time.
- **Home plan target swipes** left/right to the next activity (with the slot above it).
- **Weather:** no "Show local weather" button (the brief asked for location only through it).
  Home asks for approximate location once, refreshes every hour while open, and has a Refresh
  button.
- **Rolling digits:** replaces the trailing digits above. All places now roll together, the new
  digit gliding up right behind the old one, with soft edges. Units take 170 ms, each higher
  place 110 ms longer (tens 280, hundreds 390, thousands 500). The water total rolls straight to
  the new value instead of counting up in steps.
- **Water pours:** logging lifts the cap, a stream falls from above, and the level rises once it
  lands. The surface sloshes on a damped spring (a tilt plus a bob) and settles in about two
  seconds.
- **1 L bottles:** each bottle holds 1000 ml; more fills the next one. Swipe between bottles
  (dots below); logging jumps to the bottle being filled.
- **Workout plus button:** a small + under the chips (right corner) opens every workout to view
  and log without replacing a favourite. Tapping a chip goes back to it. Holding a chip still
  replaces it.
- **Running and brisk walk** are new hand-logged workouts, counted in minutes (default goal 30).

**Step tracking accuracy ("This phone"):** the step sensor is a running total since boot. The
app samples it every 15 minutes with WorkManager (Android may stretch this in Doze, often to an
hour or more overnight), every 30 s while the Steps or Home tab is on screen, and when it opens.
Each difference is spread evenly across the time since the previous sample and split at local
hour boundaries, so steps taken just before midnight land on the right day only as precisely as
the gap between samples allows: usually within 15 minutes, worse after long idle periods. A gap
over 12 hours puts its steps in the last 12 hours. Reboots are detected (lower reading or a new
boot time) and counted from zero. Steps from before the app's first sample can't be recovered.
Health Connect has none of these limits: its totals come from Health Connect's own aggregation.

**Only tested on the emulator / not at all:**
- Health Connect with real step data (the emulator has none); the permission flow and denial path
  were checked.
- The phone step sensor and background sampling (the emulator has no step sensor).
- Weather was checked on the emulator with your key and a simulated London location; the real
  location path on the phone is untested.
- Camera counting is unchanged and still only tested on the phone in earlier rounds.

## UI redesign (design/DESIGN.md)
Every screen now follows `design/DESIGN.md` and its three mockups, rebuilt natively in Compose
(no web views). UI only: counting, tracking and storage logic are unchanged, and every number
on screen comes from your saved data. Built and unit-tested after each stage (all tests pass),
each stage committed locally, not pushed. Checked on the Pixel 8 emulator; **not yet checked on
your Nord 5**.

1. **Theme and logo:** blue #2457E6 with ink cards and deep-blue nav, Space Grotesk bundled
   (OFL licence in `assets/licenses`), squarish corners, springy 0.93 press. Looped-T logo mark
   with the hop / spin / lid idle animation; new launcher icon (plus a themed monochrome icon).
2. **Reps home:** tall D / W / M bars of saved reps (tap a bar), ink card with rolling count,
   sets, best set, day streak and Start set, deep-blue bottom nav (Reps, Water, History). An
   Exercises screen picks which exercise Reps shows and opens Trainer, Run and muscle-up steps.
3. **Water:** glass bottle drawn from the mockup's paths, water only slightly darker than the
   background, two-layer waves, 36 fizzing bubbles plus a burst when you log water, rising
   100–800 ml pills and Log water. Goal, today's drinks and the last 14 days are in a dialog.
4. **Exercise screens:** full-screen camera with an ink card (huge rolling count, set number,
   best set, depth bar, guidance, squarish buttons). Trainer and muscle-up steps as ink cards.
5. **Run, History, set video, permission and empty states:** same language. History uses the
   same tall bar chart for all exercises and lists the sets in the picked bar.
6. **Launch intro:** the logo draws itself, the O becomes a switch, everything settles into
   the side-by-side logo; about 5 s, tap to skip, then it fades into Reps.

Rolling numbers move from the highest place to the lowest, each trailing the one before
(260 ms soft ease-out with a light fade); water counts up in steps.

**Decisions:**
- Daily goal and percent on Reps come from the trainer's plan for today and are hidden when
  there's no plan (the app has no other daily rep goal).
- All features are visible again (they were hidden to focus on push-ups); the water widget is
  back on.
- The intro is skipped after rotation, when a widget or notification opens a specific screen,
  and when the phone's "Remove animations" setting is on.
- No settings screen exists, so none was designed; dialogs and the permission screen follow the
  design.
- Rep haptics stay off (the phone lies on the floor); taps, saves and deletes buzz.

# Stage log

Decisions made without asking are marked **Decision**.

## Stage 0: push-up counter tuning (from the on-phone test set)
- Up threshold 155° → 140°: on the Nord 5 a locked-out arm read 145–165°, and slightly soft
  elbows at the top should still count.
- The body-position check is now debounced (`PostureGate`): torso landmarks glitched at the
  bottom of reps, which threw away the deepest frames and rejected real reps as "too shallow".
- Analysis resolution raised to up to 1280×960 to help when standing further from the phone.
- The model button reads "Model: Accurate/Fast" (the old label looked like an action).

## Stage 1: app shell
- Home screen with feature cards and a today summary (push-ups/pull-ups today, streak).
- Navigation Compose; history screen grouped by day with best sets and delete.
- Push-up sets are saved when you tap **New set** or leave the screen (only sets with reps).
- **Decision:** storage is small JSON files in app-private storage (`files/data/*.json`) via
  kotlinx.serialization, written atomically. Room would have needed KSP and migrations for
  what is a few hundred records; the JSON store is unit-tested and easy to inspect.
- **Decision:** minSdk raised 24 → 26 (Android 8.0) for `java.nio.file` atomic moves and
  mandatory notification channels. Your Nord 5 is on Android 16, so no impact.

## Stage 2: pull-up counter
- Front view. A rep is arms extended (mean elbow angle ≥ 145°) → head above the hands (nose
  above the wrist line by 5% of shoulder width) → arms extended again. Both positions also
  require hands above shoulders, so standing in front of the phone can't count.
- Reuse: the camera screen, ML Kit analyzer, speech, overlay and set saving are now shared
  (`exercise/`), each exercise is an `ExerciseTracker`. Pull-ups (and later muscle-ups) use a
  generic debounced `CycleCounter` (start → target → start) with "incomplete rep" feedback.
  The push-up counter is unchanged, just wrapped as `PushUpTracker`; its tests still pass.
- Unit tests: `CycleCounterTest`, `PullUpTrackerTest` (synthetic front-view poses).
- **Not tested on a real bar.** ML Kit's pose model is trained mostly on upright people, so
  hanging should be fine; the nose may be hidden by the bar at the top for some grips.

## Stage 3: water tracker
- Daily goal (500–6000 ml, ±250 steps), quick-add buttons (150/250/330/500 ml), today's log
  with delete, 14-day bar history, goal streak, animated progress ring.
- Home screen widget "Tsuyoku Water": today's total, progress bar and a one-tap **+250 ml**
  button; tapping the widget opens the water screen. The widget writes to the same local store;
  the app refreshes widgets whenever the log changes, and the system refreshes every 30 min
  so the total resets after midnight.
- **Decision:** classic `AppWidgetProvider` + RemoteViews instead of Glance, to avoid another
  dependency for a single small widget.
- Smoke-tested on the emulator (screen, quick add, persistence). **Widget not tested on a phone:**
  add it via long-press on the home screen → Widgets → Tsuyoku.

## Stage 4: run tracker
- Foreground service (`RunService`, type `location`) using the platform GPS provider at 1 Hz.
  Notification shows time · km · avg pace with Pause/Resume and Stop actions.
- Time excludes pauses; distance comes only from filtered fixes; a pause starts a new route
  segment so the line doesn't jump across where you walked.
- GPS jitter filter: ignore fixes worse than ±25 m, implied speed > 12 m/s (jumps), out-of-order
  fixes, and moves smaller than the fix's own accuracy (standing-still wobble).
  A unit test caught that my first "half the accuracy" threshold added 714 m while standing
  still; it now requires moving more than the full accuracy.
- Permission handling: precise location (explains and links to Settings if only approximate
  was granted), notifications on Android 13+, a prompt when location is off, and an error if
  GPS is switched off mid-run.
- Saved runs list with delete. Unit tests: haversine, pace formatting, filter, pause maths.
- **Decision:** `LocationManager` instead of Play Services' fused provider: no extra
  dependency, works offline. Trade-off: slower first fix indoors.
- Emulator end-to-end: mock fixes 3.5 m apart → 0.13 km, run saved on Stop.
- **Known limitation:** if Android kills the app process mid-run, that run is lost (it isn't
  checkpointed to disk). **Not tested outdoors on a phone.**

## Stage 5: 3D map
- MapLibre Native Android **11.13.5** with the OpenFreeMap Liberty style. The style's own
  `building-3d` fill-extrusion layer gives 3D buildings from zoom 14; the camera is tilted 60°
  and heads along your latest movement. Live route as a line layer, current fix as a dot.
- Follows your location until you pan; **Re-center** resumes following.
- Attribution: always-visible text "© OpenFreeMap © OpenMapTiles © OpenStreetMap contributors"
  plus MapLibre's logo and (i) button.
- **INTERNET permission added, for map tiles only.** To keep camera features offline, the
  manifest removes the upload backend that ML Kit's logging library registers; logcat confirms
  "Transport backend 'cct' is not registered", and pose detection still runs (29 fps on the
  emulator).
- **Decision:** MapLibre 11.x rather than the newer 13.x major, since I couldn't test API changes
  on your phone; upgrading later is a version bump plus any renamed APIs.
- Also fixed: notification and widget links now reach an already-open app (`singleTop` +
  `onNewIntent`).
- Emulator-tested with mock GPS around Westminster (screenshot showed 3D buildings and route).
  **Not tested on a phone outdoors.**

## Stage 6: muscle-ups
- Progression checklist (10 steps: strict pull-ups → dips → chest-to-bar → explosive pulls →
  false grip → negatives → jumping → banded → first → 3 clean) with tips, persisted, progress ring.
- Automatic counter, labelled **BETA** on screen: hang with straight arms and hands above the
  shoulders → shoulders above the hands with straight arms (support on top) → hang again.
  Works from front or side. Reuses `CycleCounter`; "not counted: lock out on top" feedback.
- Unit tests with synthetic poses: full reps count; pull-up without turnover and bent-arm tops
  don't. **Not tested on a real bar**; expect misses during the fast transition.

## Stage 7: set recording
- **● Record** on every camera counter. Video only (no audio, so no microphone permission),
  720p, saved to app-private storage (`files/recordings/`). Not in the gallery, not backed up
  (`allowBackup=false`), never uploaded.
- Stopping a recording ends the set: it's saved to history with the video attached (even with
  0 reps). History shows "● video" and a play button; the replay screen loops the clip.
  Deleting the set deletes the file.
- Graceful handling: CameraX first binds preview + analysis + video. If the phone can't do all
  three, it records with preview + video only and says "counting is paused". If it binds but
  analysis frames stop arriving, a warning appears after 3 s. Recording errors are reported,
  and empty files are deleted.
- Emulator: recording and counting ran together (29 fps analysis), file saved and replayed.
  **Not tested on your phone**; the 3-stream combination depends on the camera hardware.

## Stage 8: trainer
- Setup: push-up max, pull-up max, 2–5 training days per week. Plan rules (all in
  `TrainerPlan`, unit-tested):
  - training days spread through the week (3/week = Mon/Wed/Fri), others are rest days with
    mobility; weekend rest days suggest an optional easy run;
  - alternating push focus (5 push sets / 3 pull sets) and pull focus (the reverse);
  - reps = 50% → 55% → 60% of max over three weeks, then a 40% deload week, repeating;
  - **progression is automatic**: max = larger of what you entered and your best camera-counted
    set in the last 28 days;
  - pull-up max 0 → negatives only; 1–3 → low-rep sets plus negatives; 8+ → one pull day a week
    practises your next unchecked muscle-up progression step.
- Today card with **Count** buttons that open the camera counters, mark done/undo, week strip,
  weekly progress ring. Days before the plan started are shown as neutral, not missed.

## Stage 9: animations and polish
- Screen transitions: slide + fade forward and back (NavHost-wide).
- Rep count "pop": each new rep scales the number up and springs it back with a green flash.
- Progress rings (spring-animated): water today on the home summary, water screen, muscle-up
  progression, trainer week.
- One theme everywhere: `TsuyokuTheme` (vermilion accent on warm near-black), shared card and
  scaffold styles, dark window background (no white flash at launch).
- Launcher icon: adaptive icon (three rising bars on vermilion) with a monochrome layer for
  themed icons.

## Fixes after the first phone test (2026-12-03)
- **Pull-ups counted arm-waving.** The counter now has to see you hanging first: hands above
  the shoulders and held still for 0.4 s locks in the bar height (`BarLock`). Reps are measured
  as the body moving against that fixed bar. If the hands move more than ~0.45 shoulder-widths
  from it, the lock drops and any rep in progress is thrown away. Unit tests cover fast and slow
  arm-waving (0 reps) and jittery wrists on a real hang (still counts).
- **Pull-ups are more lenient.** Elbows only need to open to 130° (was 145°). Your chin only
  needs to reach the bar: the nose can be up to 0.15 shoulder-widths below the hands (it used
  to need to be above them). If the bar hides your head, shoulders reaching the bar also count
  as the top. Landmark confidence lowered from 0.5 to 0.4, and the tracking-gap allowance raised to 2 s.
- **Run screen didn't ask for location.** It used to ask only when you tapped Start, and if
  Android had blocked the dialog after an earlier denial, nothing happened at all. It now asks
  as soon as the screen opens. It shows an **Allow** card until access is granted, or a
  **Settings** card if Android blocks the dialog. It re-checks when you come back from
  Settings, and opens location settings instead of starting a run while location is off.
  Once access is granted, the map jumps to your last known position.
- **Still not tested on the phone.**

## 1.5.4 – 1.6.1 (Dec 4)
- Finish animation: the route draws over a real dark map (OpenFreeMap dark), centred and zoomed to fit the route. Offline it's the plain black drawing.
- No beta label on squats, sit-ups, plank, jumping jacks, wall sit, high knees (ExerciseType.CONFIRMED).
- Workout tab: switching workouts goes straight from the old number to the new one (no 1→6→9→0→14).
- Item 27, optional Google sign-in (1.6): Credential Manager + Firebase Auth, Firestore backup under users/{uid}/files (chunked), first-sign-in choice (combine / keep phone / use account; JsonMerge joins records by id), Back up routes switch (off by default, turning it off removes routes from the cloud), Sign out, Delete account (keep or clear the phone's copy), one-time offer after setup with Skip, teen parent note. firestore.rules added. Without Firebase keys in local.properties the app builds and says sign-in isn't set up.
- Camera ring: one evenly sized segment per rep (up to 40), centre shows 5/10. Set cards on the break and summary show only 5/10, the same size.
- Glute bridges: start accepted up to 155° (feet further away), a rep counts after a 25° lift from your own start (20 relaxed, 32 strict) even below the fixed top; the knee check is skipped when ankles aren't visible.
- Home: the first day shows "1 day streak".
- 1.6.2: Sets dialog uses the drag wheels (sets, reps or seconds, break length, break after every N sets).
- 1.6.3: Workout summary shows the time taken and how it compares with your last workout of that exercise (reps or seconds, time per rep, best ever), from the sets saved on the phone (WorkoutHistory).
- 1.6.4: Developer AI test menu (Settings, debug/USB builds); the coach always says if a message is AI (which model) or built-in; slider on the summary to pick which past workout to compare with; number animations about a third faster, and a change arriving mid-change blurs into focus instead of overlapping; setup crossfade 300 ms.

## Item 11: ghost race (done)
- Pick "Race a ghost" before starting (past walks and runs, ones starting near you first) or "Race this walk's ghost" from a saved one.
- The ghost replays that activity on its own timestamps, using active time only, so pauses take none. Both sides are measured by route-line length. The finish line is 2.5% (at most 30 m) before the ghost's end.
- Live: a banner on the stats and map screens, the lock screen and the notification ("119 m (2:44) ahead of the ghost", "off its route"). The map shows the ghost's dashed route and a faint dot.
- A lead change buzzes or speaks (Settings › Feel › Ghost races: Off / Buzz / Voice). Nothing in the first 20 s; there's hysteresis on the lead and on being off the route.
- Saved with the result (ghostOf, ghostResultS). Survives Android closing the app (checkpoint). New badge: Ghostbuster.
- Verified on the emulator with geo fixes that carry speed: picker, live banner, map ghost, result, badge. 10 GhostTest cases with replayed fixtures.
- Built, not verified: the buzz and the voice (can't feel or hear them on the emulator), and the lock-screen line.

## Item 13: live weather sky (done)
- Home's sun and moon dial now shows the real weather for the picked place (or your location), using WeatherAPI's condition code, with the words as a fallback: clear, some cloud, cloudy, fog, drizzle, rain, thunder (a slow soft glow, no flashing), snow, and wind streaks from 29 km/h. Stars on clear nights. The moon is drawn at its real phase.
- Unknown weather draws the plain sky. Nothing is guessed.
- Frames run only while Home is resumed and something moves (a clear calm day draws none). "Remove animations" shows a still frame. The weather sits under the middle disc, so the text stays readable.
- Debug builds: Settings › "Preview the weather sky" steps through every condition, wind, night and moon phases, changing no data.
- Verified on the emulator: the preview in every condition, and the real Home dial with London's mist. WeatherSkyTest has 5 tests.

## Item 14: mini games (done)
- Bubble pop: slow bubbles in the water colours rise behind a dark panel over the map while GPS finds you before a walk or run. Tap one to pop it (a burst ring and a tick). It fades away the moment a fix arrives and never shows while recording.
- Block stack: during a break between sets, "Stack blocks while you rest" swaps the big timer for a small one at the top plus the game. Lime blocks slide; tap to drop; the overhang is cut off and falls; near-perfect drops snap on, and every third perfect in a row grows the block back. A miss starts the tower again and keeps your best. It speeds up as the tower grows and ends with the break. The existing break timer was already adjustable (Sets and breaks wheels, +15 seconds, Skip).
- Debug builds: Settings has Bubble pop and Block stack previews.
- Fixed while checking: the game loop was stepping a stale copy of the bubble game, and frame clocks no longer depend on a dialog's lifecycle (the sky clock too).
- Verified on the emulator in the previews: bubbles rise and pop; blocks cut, miss and reset. MiniGamesTest has 6 tests.
- Built, not verified: the bubble panel on the real run screen (the emulator always has a location fix) and the block stack inside a real break (the emulator camera never sees a person).

## New list, Part 1: camera (done, parts built not verified)
Checklist: 1a done · 1b built, not verified on screen · 1c done (logic), dialog built not verified · 1d done (logic), dialog built not verified · 1e done, live chip built not verified · 1f done · 1g done · 1h done.
- **1a Fast jumping jacks.** Real causes found with a frame-rate probe: (1) hands and feet had to be "open" in the *same* frames, but the hands peak ~80-110 ms before the feet; (2) the 400 ms minimum rep time is measured only while out of the closed stance, about half a jack, so every jack faster than ~0.7 s was silently dropped (0 of 10 counted at 0.45 s per jack even at 30 fps); (3) two-frame confirmation at 12-15 fps. Fix: the open position is latched (hands and feet must each reach open since leaving closed), one-frame confirmation for jacks (both signals are median-filtered and smoothed), 200 ms minimum, and jumping jacks and high knees use the fast pose model (more frames a second). Blurred hands fall back to the elbows (scaled), feet out of frame fall back to the knees; no legs in view never counts. FastJacksTest: 10/10 at 2 a second at 12 fps, 12/12 at 15 and 30 fps, blur, knees; jitter, fast arm waving, leg bouncing and arms-only all 0. (2.2 jacks a second at 12 fps still counts 8 of 10: that's the camera's sampling limit.)
- **1b Framing.** While counting, if parts needed for an accurate count are missing for 1 s: "Count may be off: your feet are out of frame. Move the phone back or tilt it down" (coral strip under the top bar). Counting continues from visible joints only.
- **1c After-set check.** The set's pose points (no images, up to ~10 min) are re-analysed with the same start/depth angles, one-frame confirmation, a 2.5 s gap allowance and a lone-spike filter (a median erased the one deep frame of a fast rep, the very rep it looks for). Candidates already counted live are dropped. Pull-ups: hands must stay on a still bar and never drop below the shoulders, and the knees mustn't drive it. Offered at the break or summary as "Possible missed reps" with Add / No per rep, Skip, and it closes itself after 2 minutes. Computation also stops at 2 minutes.
- **1d Fix count.** "Last set N · Fix count" on the break and summary: −1/+1, up to 5 either way. WorkoutSession gained `estimated`, `edited`, `customDepth` (old files load: defaults). `verifiedReps` (minus added/estimated) is what badges, best set and "Your best ever" use.
- **1e Rep depth.** Settings › Rep depth: the default level (Relaxed / Normal / Strict; "Standard" renamed Normal) plus one row per camera exercise opening an editor: level chips, Custom sliders inside safe limits (target at least 25° from the start), Reset to Normal, an animated figure bending between the angles (still with "remove animations"), and what the camera can't check. The same editor opens from the camera's setup sheet ("Depth: Normal · Change", added on request). Jumping jacks and high knees have levels only (not angles). During a set a small corner chip shows a figure at your live angle with the target (Settings switch). Bests and comparisons only use sets with the same depth key.
- **1f Squat range check.** Reps faster than 1.5 s aren't taken ("A bit slower"); 2 minutes max from getting in position, then "Out of time" with Redo / Skip; "Redo my range check" on the setup sheet. The threshold stays the existing margin inside your reference (8° at Normal).
- **1g Chairs.** A chair can't be seen, so: hips ≥ 0.6 thigh behind the heel with an upright back (≥ 72°) for 0.4 s (unbalanceable without support), or a still stop at the bottom over 8 s, cancels the rep with a reason. Slow 3 s squats with a 4 s swaying pause still count. What can't be detected is listed in the squat depth editor.
- **1h Pull-ups.** Lenient counts a small clear pull (shoulders up ≥ 0.35 and elbows bent ≥ 30° from your own hang) and requires returning near your hang after one. Shrugs (straight arms) count 0; knees bending/straightening > 45° within the rep (window reaching 0.7 s before leaving the hang) = legs drove it, 0. Bar lock unchanged (waving 0).
- Tests: CameraPart1Test (16) and FastJacksTest (8). Three old squat test bodies had upright shins + upright back + hips a thigh behind the heels, i.e. exactly a chair sit; they now lean the shin forward like a real squat, same asserted counts. StrictnessTest's "only thresholds differ" mask includes the new Lenient smallPull rule.
- Emulator: depth editor (levels, custom sliders, figure bending to 79°), camera "Depth · Change", jacks levels-only note. Built, not verified (emulator camera sees no person): live angle chip, framing strip, missed-rep dialog, fix-count dialog, chair and pull-up rules on real bodies.
- Weaknesses: (1) a set with no break before the next has its check replaced by the next set's; (2) chair and jump thresholds are from geometry, not real footage; (3) knee-spread ×1.5 for jacks is an estimate; (4) the classic Record screen doesn't offer the check or Fix count; (5) the live chip uses each tracker's smoothed main angle, which for sit-ups/bridges is that tracker's own measure.

## New list, Part 2: Tsuyo Flight (done, rep mode built not verified)
- [x] Bubble pop mini game removed (water tab bubbles untouched). Tsuyo Flight replaces it on the run screen while GPS locks; it fades out when GPS locks.
- [x] Original game: the real Tsuyo character, lime and brand-gradient pillars, no borrowed name, art or sound. Fixed 1/240 s physics steps, so 60 Hz and 120 Hz play the same (tested).
- [x] Rep mode: "Play Tsuyo Flight with your reps" on the camera setup sheet for angle exercises. Your rep angle sets his height inside your own range (personal range if set, else the depth target); past your range is clamped, so going deeper earns nothing. The climb speed is capped, so rushing never scores more (tested). Wide gaps (0.40) and gentle spacing; a bump costs that gate only.
- [x] Stop always visible ("Stop flying" while waiting, Stop button in game). Teens: 3 min / 15 reps, adults 5 min / 40 reps, then it ends itself. Practice mode saves no set, so nothing counts toward bests or badges.
- [x] Haptics on pass/bump/crash, local high score per mode, trail off with "remove animations".
- Tests: TsuyoFlightTest (10). All 391 tests pass. Emulator: setup link, waiting text and tap game checked. Rep mode with a real body is not checked (the emulator camera sees no person).

## New list, Part 3: local AI (built; real-model run blocked)
- [x] Removed MediaPipe LLM Inference, the gemma_pack Play asset pack and Gemma 3 (Gemini Nano was already gone). The old Gemma 3 file on a phone isn't deleted automatically; Settings offers "Remove the old file". Your local gemma_pack/model.task on this PC is left in place (now gitignored).
- [x] LiteRT-LM 0.19.1 (Apache-2.0). Not 0.20.x: it ships Java 25 classes that AGP 8.10 can't dex. Kotlin went from 2.0.21 to 2.3.21 to read the library; that also brings Compose runtime 1.9.0 in through dependencies (check the UI on the phone).
- [x] Tiers chosen by code (DeviceCheck): ≥8 GB phones on Android 12+ get Gemma 4 E2B (2.6 GB), 4–6 GB phones Qwen3 0.6B int4 with thinking off (347 MB), 32-bit, low-RAM or <4 GB phones the built-in messages. The reasons are shown on screen. Not enough space drops to Qwen or blocks the download with a message.
- [x] Downloads: size shown and confirmed first, Wi-Fi only unless allowed, WorkManager with a progress notification, Pause/Resume (HTTP Range), Cancel, SHA-256 check before use, Remove, Use this one (switch).
- [x] Fallback: a crash while loading or writing (checked against Android's exit reason, so swiping the app away doesn't count), a failed load, or two slow replies (>15 s, 25 s cap) sets that model aside; GPU failure falls back to CPU. "Try again" undoes it.
- [x] The model never runs while a camera screen is open, and its memory is freed there.
- [x] Sources verified: litert-community on Hugging Face (Apache-2.0, not gated); sizes and SHA-256 sums come from the HF API, and the files I downloaded matched them.
- [x] Auto find (temporary, AiAutoFind.kt, one line to remove): searches the app's folders, or a file you pick, matches by size and checksum and checks compatibility; otherwise it gives the suggestion. Shows searching, found, not found, failed and no space, with Retry and Cancel.
- [x] 50 mock prompts: LocalAiTest checks the prompts carry only the code's numbers and the filter drops invented numbers, persona claims and long replies. All 403 tests pass.
- [ ] BLOCKER: the real-model run (tools/ai-check, both models over the same 50 prompts) needs Java 21; this PC has only JDK 17. Install JDK 21, then run tools/ai-check (see its README). The models were downloaded to the session scratchpad and verified.
- Emulator: AI settings show the suggestion, reasons and download buttons. The download, the model running and Auto find were not tested on the emulator or a phone.

## New list, Part 4: GPL-3.0 (done)
- [x] LICENSE (official GPL-3.0 text from gnu.org), copyright Arya Kakani. LICENSE-EXCEPTION.md drafts a section 7 linking permission for the proprietary Google libraries and lists what it can't cover.
- [x] OWNERSHIP_AUDIT.md: authors, code, fonts, icons, models, data, full history scan (clean). WeatherAPI key in APKs noted.
- [x] README, THIRD_PARTY_LICENSES.md and the Licences screen say our code is GPL-3.0, some parts are proprietary, and the name and logo aren't covered. Apache/all-rights-reserved/flavour plans cancelled (none were committed). History not rewritten.

## Paused to save usage (2026-12-05)
Not done: the Part 3 real-model run (needs JDK 21), and TONIGHT items 13–21.
