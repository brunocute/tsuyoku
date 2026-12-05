# Good morning

Everything in design/OVERNIGHT.md is done except Phase 7 (watches), which you asked me to skip.
Each phase and part was built, tested (all unit tests pass), checked on the Pixel 8 emulator and
committed on `main`. Nothing was pushed. Details for each part are in PROGRESS.md.

**Nothing has been tested on your Nord 5 yet.** Everything below was checked only on the
emulator, which has no real camera subject, no GPS movement and no 120 Hz screen.

## Update: TONIGHT items 16–21 (5 Dec, later)

**Done (committed, not pushed, not installed on the phone):** Tsuyo's 101 acts and the 1-in-1000 gold lap with its secret badge; trainer tests with mock people, which found and fixed two real faults (no easing in after a break; a 0-rep set read as success); all the easter eggs; mini games while the AI works; the debug menu (debug builds only). The About you step no longer repeats age, and its height and weight boxes are larger. 424 tests pass.

**Also done after that:** small screen with large font checked; fixed the cut-off tab label and the camera sheet text spilling over its edge. Old saved data still loads (tests; no saved format changed). Tsuyo has calm idle moments during workouts too, as you asked.

**Not done:** items 13–15 (Daybreak, finish, map and animation polish) and a tablet-size screen check. The emulator hung, then crashed twice, and its app data was reset.

**Nord 5 tests for this update:**
1. Setup: age once, then About you shows only the larger height and weight wheels.
2. Home: tap Tsuyo by the sky dial a few times, hold him, drag and let go. Calm, never in the way.
3. Trainer after 2+ weeks off: plan is under last time and says "Welcome back".
4. Shake on the Water tab (fish), 7 taps on the logo (overdrive; 7 again turns it off).
5. AI download screen: the games show and Close works.
7. Workout, Steps, Water, Goals tabs: Tsuyo sits on a corner of the tab bar, sometimes hops to the other corner when you switch tabs, and a tap shows a tip about today (tap the tip to close). He shouldn't cover any button.
8. Camera setup: no stick figure, just a big "Get in the box".
6. During a set, wait a minute: Tsuyo does a small idle move in place and never covers the ring.

## Update: new list, Parts 1–4 (5 Dec)

**Done (committed, not pushed, not installed on the phone):**
- Part 1 camera (c9ab169): fast jacks, framing warnings, after-set missed-rep check, fix count ±1–5 (edited reps earn no badges or bests), rep depth per exercise with the animated figure and live angle, squat calibration, chair check, pull-up rules.
- Part 2 Tsuyo Flight (63d506d): replaces bubble pop while GPS locks; rep mode from the camera setup sheet (nothing saved).
- Part 3 local AI (c872e45): LiteRT-LM with Gemma 4 E2B or Qwen3 0.6B picked by phone, downloads that ask first (Wi-Fi, resume, checksum, Remove, Switch), fallback, never during camera, temporary Auto find.
- Part 4 GPL-3.0 (89a7126): LICENSE, draft section 7 permission (LICENSE-EXCEPTION.md), OWNERSHIP_AUDIT.md, README and licences updated.

**Audit, key findings:** no keys, signing files, google-services.json or model files anywhere in git history. Your email appears only as commit author info. The WeatherAPI key is compiled into every APK and can be extracted, so keep it a free, limited key. ML Kit, Play services, Firebase, Play Core and Play Integrity are proprietary; that's why the section 7 draft exists. Have it checked before you rely on it.

**Not done:**
- The real-model run over 50 prompts: it needs Java 21 on this PC (only 17 is installed). See tools/ai-check/README.md.
- TONIGHT items 13–21 (Daybreak polish, map polish and road snapping, animation polish, Tsuyo variations and the gold lap badge, trainer mock people, easter eggs, games during AI download, debug menu, screens/old data/README) were paused to save usage.
- Google sign-in and Firebase setup: skipped as asked.
- Kotlin went from 2.0 to 2.3 and Compose from 1.7 to 1.9 (pulled in by the AI library), so look for UI oddities.

**Nord 5 tests for this update (most important first):**
1. Install, open every tab: anything look off after the Compose upgrade?
2. Jumping jacks fast, then slow: counts right, no counts from arm waving alone.
3. Step out of frame partly: framing warning shows and says how to fix.
4. Finish a set: missed-rep dialog (accept / reject / skip); Fix count +/-; a best isn't beaten by edited reps.
5. Settings > Rep depth: levels, custom sliders, figure, Reset; "Depth · Change" on the camera sheet.
6. Squats: the first-3-reps calibration; sit on a chair (should not count); slow paused squats (should count).
7. Pull-ups: small clear pull on Relaxed counts; jumping or kipping doesn't.
8. Run screen before GPS: Tsuyo Flight, closes when GPS locks. Camera: "Play Tsuyo Flight with your reps", Stop works.
9. Settings > AI coach: the suggestion should be Gemma 4 E2B on the Nord 5. Download Qwen first (347 MB): progress, Pause/Resume, then Trainer messages say "AI-written by Qwen3". Then try Gemma (2.6 GB) and Switch.
10. Turn Wi-Fi off mid-download: it waits, and "Use mobile data" works.
11. Settings > Licences: shows the GPL note at the top.


## Update: fixes from design/FIXES.md (4 Dec)

All seven items are done. Each one is committed on `main` (not pushed), with all 225 unit tests
passing. Details, sources and what was or wasn't checked are in PROGRESS.md under "Fixes after
the overnight build". **None of this has been tested on the Nord 5 yet.** The emulator also crashed
whenever Home drew today (an emulator renderer problem, no app exception), so several Home
changes were never seen on screen.

| Commit | What changed |
|---|---|
| 670e5be | 1. Camera start position: hold still to start ("Ready"), a calibrated start within safe limits that survives tracking loss, a setup outline, plain framing messages, side lock, hip fallback |
| 18e091d | 2. Walk, brisk walk and run: pick the kind before starting; a speed-based suggestion to switch; walking calorie rows; the kind everywhere (history, notification, widgets, shortcuts, detection prompt); GPS fixes for stops and slow walks |
| 35ee3d1 | 3. Lock screen stats-only view during a walk/run (hold to stop; stopping from the notification needs an unlock) and the finish animation (glowing route, count-up, one true line, settles into the summary with Replay) |
| b4dea7f | 4. Daybreak stays on the final stats; "Tap to continue" fades in after 2 s; a tap zooms back; an early tap jumps to the end |
| 6fb1fce | 5. Timetable with blocks: Daily (every day, alternate A/B, every 2 days, with a start date) or Weekly (rest days), targets, 14-day preview; rest days keep the streak and skip reminders; your old times were migrated |
| 39ca14a | 6. Weather location: pin next to refresh, place search, "Use my current location"; sun and moon in the place's local time; the sky widget follows |
| cd654a2 | 7. Circular-arrow refresh that turns once and shows a failed refresh; cog for Settings |
| follow-up | Daybreak on a training day waits for every one of today's blocks (plus water and steps), not the favourite's goal |

### Test these on the Nord 5 first
1. **Home opens and scrolls smoothly** (the emulator couldn't draw it today). Check the cog, the
   pin, and the refresh arrow turning once. Then turn on aeroplane mode, tap refresh, and look
   for the coral "Couldn't refresh" line.
2. **Timetable**: Settings > Timetable > Edit. Your four old times should be there as daily blocks.
   Try Every 2 days and Weekly, and check the 14-day preview, Home's rest-day card (the streak
   should stay) and the block shown on Home with "Start ...".
3. **Weather location**: tap the pin, search a far-away city, pick it. Check the name, temperature
   and sunrise/sunset there ("Sunset, local"), and the sky widget. Then "Use my current location".
4. **Lock screen during a walk**: start a walk, lock, wake the screen. You should see the big
   stats view (not the app). Try hold to stop. If only the notification shows, check Settings >
   "Lock screen during walks and runs" and Android's "Full screen intents" setting. On OxygenOS 16
   also try "Show Live Updates on Live Alerts" for Tsuyoku.
5. **Finish animation** after a real outdoor walk/run with a route (only the no-route version was
   seen). Check that it's smooth at 120 Hz and settles into the summary with Replay.
6. **Daybreak**: Settings > Preview Daybreak. It should wait on the final stats, show "Tap to
   continue", then zoom back on a tap. On a training day, the real one should only play once
   every block on Home says "Done today" and water and steps are met.
7. **Camera start position**: one set each of push-ups and pull-ups. It should say "Ready" after
   you hold the start, and count from there.
8. **Walk vs run**: a brisk walk recorded as Walk should offer "Brisk walk?" after about 3 minutes.

## What was built (overnight)

| Commit | What |
| --- | --- |
| Phase 1 | Runs: smoother GPS line (Kalman filter), no false jump from a bad first fix, pace drops to 0 when you stop, full-screen run map, run recovery after the app is killed, calories for runs |
| Phase 2 | Muscle-up counter: locks onto the bar, counts only in the right phase order, tests that bad reps count 0, "Test with a video" for every camera exercise, pose trace export |
| Phase 3 | Camera counting for squats, sit-ups, dips, lunges and plank, with "Log by hand" as a fallback |
| Phase 4 | Jumping jacks, glute bridges, wall sit and high knees (I picked these four); scrollable workout pickers |
| Phase 5 | Launcher shortcuts (long-press the icon): first favourite, run, water, steps |
| Phase 6 | "Looks like you're running" prompt (off until you turn it on), and the camera guessing which exercise you're doing |
| Part A | Reminders for water, workout, step goal and streak, plus a weekly summary, with quiet hours. All off until you turn them on |
| Part B | Ten home-screen widgets: water bottle, steps ring, streak, quick start, today, week blocks, sky, calories, dashboard and more |
| Part C | Wheel pickers for age, height and weight (drag, momentum, snapping, blur, a click per value), plus fixes for large text and small screens |
| Part D | Tabs in a swipeable pager with a springy, interruptible switch and a liquid lime pill in the nav |
| Part E2 | Intro fix: the zoom through the O always plays now. Before, the app's first frame landed mid-zoom and the zoom got skipped. |
| Part E1 | "Daybreak", the celebration. The full version plays the first time each day all goals are met; a short 1.8 s burst plays after each set or run. Settings > Daybreak > Preview shows it without changing anything |

## Beta or not finished

- **Muscle-ups (beta).** To drop the label I need footage. At least 3 people, each doing 5+
  strict and 5+ kipping muscle-ups, filmed from the front and the side. The phone should be
  about 3 m away, with the bar and the whole upper body in frame, at 1080p. Also failures that
  must count 0: pull-ups that don't turn over, chicken wings, jumping to support, negatives.
  Run each clip through "Test with a video" and export the trace. The full list is in
  PROGRESS.md, Phase 2.
- **All camera exercises except push-ups and pull-ups are beta.** That means squats, sit-ups,
  dips, lunges, plank, jumping jacks, glute bridges, wall sit and high knees. Their tests use
  made-up poses, not real people.
- **Camera exercise guessing (Phase 6) is beta.**
- **Daybreak needs checking on the phone.** I couldn't check smoothness at 120 Hz or how the
  haptics feel.
  - If no step source is working, the steps goal is left out when deciding that all goals are
    met.
  - The fancy sky (the shader) only runs on Android 13 and up. Older phones get a simpler
    version.
- **Tab switching frame times** were measured on the emulator only. Janky frames dropped from
  8.2% to between 1.6% and 7.7%. The phone at 120 Hz hasn't been measured.
- **Nothing is blocked.**

## Test on the Nord 5 (most important first)

1. **Install and open it cold.** Force-stop the app, then open it. You should see the T and the
   word draw, then a smooth zoom through the O into Home, with no jump. Tapping during the
   intro skips it.
2. **Old data.** Check that your existing workouts, water, runs and settings are all still there
   after updating.
3. **A run outdoors** (10 minutes or more):
   - Is the line smooth, with no spike at the start?
   - Does the pace drop when you stop?
   - Are the screen dimming and the lock-screen stats right?
   - Is the distance close to what you expect?
4. **Push-ups and pull-ups** on the camera, at your usual strictness. Do the counts match?
5. **Daybreak:**
   - Settings > Daybreak > Preview Daybreak. Check that it's smooth, the haptics feel right,
     tapping skips it, and the numbers are right.
   - Then finish a set. The short burst should play.
   - On a day you meet all your goals, it should play once.
6. **Tabs:** swipe between them and tap the nav quickly. Is it smooth? Does the pill follow your
   finger?
7. **Wheel pickers** in Settings > About you: drag them, fling them. Check the click and the tick
   on each value.
8. **Widgets:** add a few (Settings > Home screen widgets) and check they update. Use +250 ml on
   the water widget.
9. **Reminders:** turn one on and check it arrives, and that quiet hours hold it back.
10. **Beta camera exercises:** try a couple. If one miscounts, use "Test with a video" and send
    me the exported trace.
11. **Shortcuts:** long-press the app icon. Check each shortcut opens the right place.
12. **Running prompt:** Settings > Walks and runs, turn it on, then go for a jog. Does the
    prompt arrive?

## How to install

With the phone plugged in and USB debugging on, from the project folder:

```powershell
$env:JAVA_TOOL_OPTIONS='-Djdk.net.unixdomain.tmpdir=C:\tmp\uds'; .\gradlew.bat :app:assembleDebug
```

```powershell
adb -s b30572a install -r app\build\outputs\apk\debug\app-debug.apk
```

`install -r` keeps your data. If adb lists a different serial, use that one (`adb devices`).
