# Progress

Work log for PLAN.md. Decisions made without asking are marked **Decision**.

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
