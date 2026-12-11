# Tsuyoku: fixes after the overnight build

Read PROGRESS.md and MORNING.md first. Do these in order. After each: build, test, check on the
emulator, commit (no push), update PROGRESS.md. No sample data. Old saved data must still load.
Never claim something works on my phone or on real footage unless it was tested that way.

## 1. Camera trackers don't detect the starting position properly
This happens on my phone. Treat it as the most important item.
- Research first, on the web: Google ML Kit / MediaPipe pose classification guidance, published
  rep-counting methods, open-source rep counters (check licences before reusing anything), and how
  popular camera workout apps handle setup, calibration and start position. Write a short summary
  with links in PROGRESS.md, then apply what fits.
- Audit every tracker (push-up, pull-up, muscle-up and all beta exercises). Things to check in
  the code: strict thresholds also gating the START pose (for example Strict needing a fuller
  lockout than ML Kit reports from my camera angle), hard-coded angles, single-frame jitter,
  posture gates, left/right side choice, and joints out of frame.
- Likely improvements: a setup step with a body outline and plain messages saying exactly what is
  wrong; accept the start pose once held steadily for about a second, then a visible and audible
  "Ready"; calibrate to my own start angles with safe limits, so strictness judges rep depth
  without blocking the start; keep the start through brief tracking loss.
- Tests: add failing tests for each cause found. Use "Test with a video" and exported traces. Only
  commit footage whose licence allows it. Include clips that must NOT count. If you need videos or
  traces from my phone, tell me exactly what to record.

## 2. Walking and brisk walking, with the map
- Activity types: Walk, Brisk walk, Run. All three use the full-screen map with GPS route,
  distance, pace, time, calories, pause/resume, lock screen stats, recovery and raw log export.
- Let me choose the type before starting; optionally suggest a change if my speed clearly differs.
  Base the speed or cadence bands for brisk walking on a published source and note it.
- Calories use the matching MET values. Slow walking must still add distance, while standing
  still adds none. Add replay tests for walking and brisk walking.
- Show the type in history, stats, widgets, shortcuts and the walk/run detection prompt.
  Old saved runs stay as runs.

## 3. Lock screen during a run or walk, and the finish animation
While recording (run, walk or brisk walk):
- When the phone is locked and I press the power button, the lock screen shows my live stats and
  NO map: current min/km, average min/km, distance, time and calories, large and readable at a
  glance, with pause/resume and a stop that can't be hit by accident. Nothing else in the app or
  phone is reachable without unlocking.
- Compare with the existing RunningStats screen and notification. It must also work if I pressed
  Home or used another app before locking. Check Android's and OnePlus's current rules for this;
  if a full screen isn't allowed in some case, use the best lock screen notification or live
  update available and tell me exactly what the limit is and any setting I need to turn on.

After I stop:
- The next time I unlock or open the phone and app, show my route and play the finish animation
  once per activity (also if I stopped from the lock screen or notification).
- Full screen, inspired by the energy of Strava's finish moments but our own design, not a copy:
  black background; the route draws itself as a glowing blue-to-green line with a bright head,
  start and finish pulse; distance, time and pace count up; a big motivating line such as
  "That's another one!", varied, and only claiming things that are true (for example "Your
  longest yet!" only when it is). Light haptics.
- It then settles into the summary with the route on the map and a "Replay" button. Tap skips.
- It replaces the short Daybreak burst for runs and walks. If this activity also completes my
  daily goals, play the full Daybreak afterwards.
- Handle very short activities or no GPS route gracefully. Smooth at 120 Hz, respect "remove
  animations", and add a preview in Settings that doesn't change data.

## 4. Daybreak ending (Settings preview and the real full version, so they match)
- Don't zoom out automatically. Stay on the final stats screen.
- 2 seconds after it settles, softly fade in small white text: "Tap to continue".
- Tapping then plays the zoom through the switch back to the screen I came from.
- A tap before the final screen jumps to the final screen instead of closing.
- The short after-set burst stays as it is. With animations off, behave sensibly.

## 5. Timetable with blocks
- Build the timetable from blocks. Each block has one or more activities I pick (any exercise,
  run, walk, brisk walk, water and so on), an optional time and optional targets. Add, edit,
  reorder and delete blocks easily.
- Two modes: Daily and Weekly.
- Weekly: assign blocks to weekdays. Not every day needs anything; empty days are rest days.
- Daily, repeat options: every day; alternate (two block sets, A and B, swapping day by day);
  every 2 days (the same set, with a rest day between). Let me pick the start date and show a
  preview of the next 14 days.
- Rest days must not break the streak, count as a missed workout, send workout reminders or block
  Daybreak. Update Home, reminders, widgets, shortcuts and Daybreak to use the new timetable.
- Migrate my existing timetable without losing anything. Unit test the repeat dates, including
  month and year boundaries and time zone changes.

## 6. Weather: manual location
- Next to the refresh button, add a location icon that lets me search and pick a place by hand
  (use WeatherAPI.com's search), with "Use my current location" to switch back. Remember the
  choice, show the picked place name, and use it everywhere weather and sun/moon appear,
  including widgets (use that place's local time for the sun and moon).

## 7. Icons
- Replace the refresh button with the familiar circular-arrow refresh icon. On tap it spins one
  smooth full turn with an ease out. Show clearly if the refresh fails. Respect "remove animations".
- Replace the settings (sliders) icon on Home with a cog.

## 8. Haptics, optimistic UI and oriented transitions (whole app)
Haptics:
- One small, consistent set used everywhere: light tick (selection, tabs, wheel steps), tap
  (buttons, adding water), success (rep counted, goal met, activity saved), warning (rejected rep,
  destructive confirm). Audit existing haptics so nothing doubles up or buzzes constantly.
- Add an on/off switch in Settings and respect the phone's own haptic settings. Check the feel is
  sensible on the OnePlus and list it for me to test.

Optimistic UI:
- Every action responds on the same frame as the tap: water, logging reps, favourites, timetable
  blocks, settings switches, deleting items. Save in the background.
- Offer Undo for adds and deletes. If saving fails, roll back and say so; never lose data.
- For weather and place search, show the last real data straight away, mark it as updating, then
  swap in the new result. Never invent values.
- Unit test rollback, undo and fast repeated taps.

Oriented transitions:
- Movement shows where things come from and go back to. Home cards grow into their screens
  (shared elements), the cog opens Settings from its corner, a favourite chip expands into the
  camera or log screen, a saved run expands into its map, and sheets rise from the bottom.
- Back reverses the same path, including the Android back gesture with predictive preview.
- Keep tab swiping consistent with tab order. Interruptible, smooth at 120 Hz, and simple fades
  when "remove animations" is on.

## 9. Tilt water
- The water on the Water tab (and the water bottle) reacts to tilting and moving the phone:
  the surface stays level with gravity, sloshes and settles with natural damping. Keep the
  current darker-blue water and only 5-6 small slow bubbles.
- Use the sensor only while visible, smooth out jitter, handle the phone lying flat, and do a
  gentle idle wave with "remove animations" or no sensor.

## 10. Share cards (at least 10 styles)
For runs, walks, workouts, weekly recap and badges, from real data only. Swipe to pick a style,
preview, then share or save. Sizes 9:16, 4:5 and 1:1.
1. Neon route (black, glowing blue-to-green line)  2. Sky (sun or moon as it was at that time)
3. Water (fill shows goal progress)  4. Block tower (lime rep blocks)
5. Switch (looped T flipped ON)  6. Big type poster  7. Receipt
8. Athlete trading card  9. My photo with stats over it  10. Transparent sticker PNG
11. Weekly recap  12. Badge unlocked
Make each one genuinely different and beautiful. Privacy: never put coordinates or a street map
on a card by default, hide the first and last 200 m of the route by default (with a switch),
and strip location data from exported images.

## 11. Ghost race
- Before a run or walk, optionally pick a past one (suggest ones starting nearby). Show a ghost
  dot replaying it on the map from its timestamps, and how far ahead or behind I am in metres
  and seconds, also on the lock screen. Optional light haptic or voice when the lead changes.
- Handle leaving the route, pauses, GPS gaps and the ghost finishing. Test with replay logs.

## 12. Badges
- Real milestones computed from my history (including past activity): first workout, first run,
  distances, rep totals per exercise, streaks that respect rest days, water goal runs, early
  bird, ghost beaten, and a few secret ones. Nothing based on calories burned, weight or
  training without rest. Beta counters only count toward clearly marked badges.
- A badge screen with locked and unlocked states, original medal art in the app's style, an
  unlock animation with haptics (never interrupts a set or run), and share cards.

### Achievements after a run or walk
- When an activity earns badges or personal bests (first or longest distance, fastest 1 km or
  5 km, best week, streak, ghost beaten), celebrate them right after the finish animation (item 3)
  and before the summary; full Daybreak, if due, comes after.
- Animation: the glowing route end bursts into blue and green light, a medal drops in, spins once
  with a light sweep, lands with a heavy haptic, then its name and the true reason appear (for
  example "Fastest 5 km: 27:40, 35 s faster"). Several medals play one by one, then line up.
- Tap to move on, "Skip all", a share button (badge card from item 10), and replay from the badge
  screen. Each unlock plays once. Never play it while a run is still recording.
- Only award from reliable data (no GPS jumps). If an activity is deleted, recalculate badges.
- Smooth at 120 Hz, respect "remove animations", and add a preview that changes no data.

## 13. Live weather sky
- The Home sky follows the real weather and time: clear, clouds, rain, drizzle, thunder (soft,
  no harsh flashing), fog, wind, stars at night and the real moon phase. Use the picked place.
- Keep text readable, smooth at 120 Hz, pause when not visible, easy on battery, static version
  with "remove animations". If weather is unknown, show the plain sky; never guess.
- Add a debug preview to step through every condition.

## 14. Mini games for waiting moments
- Bubble pop while waiting for GPS before a run or walk: pop slow bubbles in the water colour.
  It closes smoothly as soon as GPS locks. Never shown while recording.
- Block stack during rest between sets: lime rep blocks slide, tap to drop, overhang gets cut
  off, build a tower until rest ends. If there is no rest timer, add a simple adjustable one.
  The timer stays clearly visible, and the game ends with a buzz when rest is over.
- Always optional with a skip button and a Settings switch, never blocks starting or logging,
  keeps local high scores, haptics and original art, smooth at 120 Hz, respects "remove
  animations". Test scoring and timing logic.

## 15. Modern camera screen and personal range (mockup: Camera.dc.html)
Personal range, for every camera exercise:
- The first time (and on "Recalibrate"), ask for 3 comfortable reps as deep or high as I can,
  without forcing it. Take the median of my range.
- The counting threshold sits slightly inside my best point so normal reps count (starting values:
  elbow or knee angle exercises: Relaxed +15 deg, Standard +8, Strict +3; equivalent margins for
  height or distance based ones). Replaces the fixed depth numbers once calibrated.
- Safe limits: tiny movements never count. If my range is below the minimum, say so and suggest
  an easier variation. Never lower thresholds automatically during a tiring set.
- Store per exercise, show "calibrated" with the date, allow skipping (use current defaults).
  Show history honestly when a set used a personal range.
- Tests: calibration with noisy frames, one bad rep, too-small range, and each strictness.
Redesigned camera screen:
- Follow Camera.dc.html exactly (current version): full-screen camera with floating glass close,
  title and flip; a blue sheet with rounded top corners at the bottom. While counting, a big
  round ring sits half over the sheet with the count and "OF 12 REPS"; the ring is split into 12
  segments that light lime as I progress (proportional for other targets) and it swells and
  glows at good depth. Under it a spaced status word ("GO DOWN", "GOOD DEPTH", "PAUSED"), then
  one Pause button; paused shows Resume and Finish. Pausing stops counting and timers.
- The "/ 12" is my target: today's timetable reps for this exercise, else the daily goal. Past
  the target the ring stays full and the count keeps going. Timed holds show seconds.
- Setup and calibration keep the main button in the same spot at the bottom. Smooth transitions.
- NO skeleton or framework lines, angles, gauges, depth bars or debug text on the normal screen.
  Keep them only behind a hidden debug switch. Lime corner brackets appear only during setup.
- Flow: setup, calibration (first time), count, set summary. Smooth transitions, haptics, voice
  count unchanged.

## 16. Wall sit: detect the wall
My phone test: lunges, jumping jacks, wall sit, plank, squats and sit-ups work. Don't break them.
Wall sit should only count when I'm really leaning on a wall. The pose model can't see walls, so:
- Main check (side view): knees in range, back upright, and hips and shoulders clearly behind
  the heels (compare with thigh length). That position can't be held without support behind.
  A free squat, or a squat with the torso leaning forward to balance, must not count.
- Learn the wall line during the 1 s start hold (where my back is). If my back moves off that
  line or my feet or the phone move, pause and say why; re-learn it after I settle again.
- Optional supporting check: look for a long vertical edge or flat surface just behind my back
  in the frame. Never require it (plain walls have no edges); drop it if it isn't reliable.
- Start cue: "Put your back on the wall". Pause cue: "Back on the wall". Never say the wall was
  seen if it was only inferred from my pose.
- Strictness keeps working. Tests: real wall sit, free squat hold, leaning forward, sliding too
  high, stepping away, phone slightly tilted, both facing directions.

## 17. "% of daily goal" only for planned activities
- Only show a percent of daily goal for an exercise (or walk or run) that is planned in
  today's timetable, using that block's target (or the usual daily goal if it has none).
- Not planned today, or a rest day: hide the lime percent box completely, no 0% anywhere
  (Workout tab and any other place that shows it), also for reminders and widgets.
- I can still log and count it normally; my streak and history don't change.
- With no timetable set up at all, hide it too and offer a small "Plan it" button.
- The water goal and the Steps tab goal stay (see item 18).
- Test planned, unplanned, rest day, every 2 days, alternate and weekly schedules.

## 18. Steps percent bar follows the picked day
- On the Steps tab the striped percent bar always shows today. Make it follow the selection:
  week view, the picked day's steps against that day's goal; month view, the picked week against
  7 days of goal. Day view (hours of today) stays today's total.
- Use the goal that applied on that day (a timetable steps target if that day had one, else the
  step goal). Save goal changes with a date so old days don't change when I edit the goal.
- The bar and number animate when I switch days. Say which day the percent is for. Test it.

## 19. Hide auto workout detection for now
- The camera "auto detect exercise" mode doesn't work. Remove every way into it (workout
  chooser, shortcuts, widgets, notifications, saved timetable or favourite entries) and any
  text that mentions it. I pick the exercise myself.
- Keep the code and tests so it can come back later; don't delete user data. No crashes from old
  links. Walk and run noticing in Settings stays as it is.

## 20. Timetable: set reps, or skip a day
- When adding or editing a timetable block, every exercise has an easy reps (or seconds)
  control, and walks and runs a distance, with the value visible on the block. Check what
  already exists (BlockItem.target) and make it obvious and editable.
- "Skip today" on a planned block or the whole day, also for a chosen future date, with Undo.
  Only that date is skipped; the repeat pattern doesn't move.
- A skipped day: no percent box, no reminders, shown as skipped in the timetable and widgets,
  and it neither breaks nor adds to the streak. Logging anyway still counts.
- Test with daily, alternate, every 2 days, weekly and rest days.

## 21. Ability check first, then custom thresholds (extends item 15)
- Before counting an exercise with thresholds, learn what I can do: watch 3 comfortable reps (or a
  comfortable hold), or let me tap "I can't do this one" (see Camera.dc.html).
- Offer it after the intro for my chosen and favourite exercises, one at a time, skippable, and
  otherwise the first time I open an exercise. Never make me test everything.
- From the result set my own threshold (item 15 margins), starting target and rest.
- "Can't do": suggest an easier variation (knee or wall push-ups, assisted squat, knee plank,
  dead hang for pull-ups and so on). Only count variations the camera can really judge; others
  are logged by hand and say so. Leave the hard one out of suggested goals and plans.
- Settings: "My abilities" lists each exercise with can / can't yet / not tested and a retest.
- Suggest a retest after a few weeks of progress. Never force reps; say to stop if it hurts.
- Test: normal, can't, skipped, retest, and that old history stays unchanged.

## 22. AI trainer, on the phone (mockup: Trainer.dc.html). Build after items 15 to 21 and 23
- Upgrade the Trainer into a coach in the same style as the new camera screen: a short coach
  message that explains itself, today's plan, "Tired / Normal / Strong", Why this plan, Skip
  today, Start session; then guided sets and rest with live voice and cues.
- It adapts from my ability check (item 21), timetable, real set history and how I feel. Clear
  tested rules with safe limits (small steps up, rest days, never pushes after a bad set).
- No cloud chatbot and no API keys: everything runs on the phone and video is never uploaded.
  Put the message writer behind an interface so a model could be added later. Don't claim it is
  a chatbot or a human coach.
- Struggle detection (beta): reps getting slower, range shrinking, long pauses, repeated failed
  reps, form breaking down, compared with my own first reps. One short cue, then rest, an easier
  variation or end. It cannot detect pain or injury, so never claim that; say stop if it hurts.
- Test with normal, slow-on-purpose and struggling sets, and avoid false alarms.

## 23. Safety warning and age rules
- First launch (and Settings > Safety): a short plain warning I must accept before any workout:
  not medical advice; counters can be wrong (beta ones labelled); stop if you feel pain, dizzy,
  faint, chest pain or very short of breath; ask a doctor first if you have a health condition,
  injury or were recently ill; clear space around you; watch traffic and your surroundings
  outdoors.
- Minimum age 13. Ask age neutrally (don't hint at the limit). Under 13: friendly "you can't
  use Tsuyoku yet", save nothing about them except what is needed to keep the app locked.
  Existing users without an age get asked once.
- Ages 13 to 17: a note to use it with a parent or guardian's OK; burned calories only, no
  calorie or weight targets; no max tests; gentler plan limits and fixed rest days; weather and
  location off until switched on; nothing shared unless they choose; no ads, accounts or
  tracking for anyone.
- A tickbox is not verified parental consent. Add a README note that India's DPDP rules for
  under-18s must be reviewed with an adult before any public release.
- Test ages 12, 13, 17, 18, changing age, and reinstall behaviour.

## 24. Number change animation (mockup: Numbers.dc.html, current version)
- Whenever a big number changes (steps, day or range switches, workout counts, water, run
  stats, percent), animate digit by digit starting at the leftmost place (thousands first):
  the old digit moves down and fades out while the new one comes down from above and fades in,
  overlapping slightly. Stagger about 80 ms per place, each digit about 400 ms.
- Special zero: ONLY when the units digit is 0 inside a larger number (like 6,910), that zero
  slides in horizontally from the leftmost place to the units place while fading in, and
  slides back the same way while fading out (about 500 to 600 ms). A lone 0 just changes like
  any other digit, except in the case below.
- UPDATE (added after the first version, change the code if already built): going from a number
  that has a zero (like 1,110) to a lone 0, the rightmost zero of the old number stays solid and
  slides from its place to the centre, becoming the new 0 (about 500 ms, ease in and out, no
  fade, no second zero). The other digits fall and fade as normal. Going from a lone 0 to a
  number with a zero is the reverse: the 0 slides from the centre to that place (this replaces
  the slide from the leftmost place in that one case).
- Numbers are always centre aligned, old and new each centred for their own length.
- Ease in and out on every movement and fade. Commas fade with the digits. Tabular digits, no
  clipping or jumping. Fast repeated changes: shorten or retarget, never queue. Respect
  "remove animations". Test 0, 10, 430, 6,910 and changing lengths.

## 25. Water wave slider, and units in Settings
(mockups: Water.dc.html, Units.dc.html, Settings.dc.html. AddWater.dc.html is replaced, ignore it.)
- Keep my existing age slider and other existing controls exactly as they are. The wave slider
  is for WATER only.
- Water tab: keep the glass bottle, fill animation and bubbles. Replace the cup size buttons
  with the wave slider under the bottle (50 to 1,000 ml in 50 ml steps, fl oz equivalent) and
  make the button "Add 250 ml", following the slider. Remember the last amount, keep Undo.
- Water goal screen: big centred number and the wave slider. No unit toggle there.
- Wave slider: rounded bars that swell into a wave around my finger, lime up to the value, with
  glow. Drag and tap work; it shakes VERY slightly (about 1.5 dp, short, ease in/out) with a
  light haptic tick per step; none when idle or with "remove animations".
- Units (Metric / Imperial) are chosen in Settings only (and asked in the intro), never on the
  water screens. They apply everywhere: height, weight, distance, pace, water, temperature,
  widgets, notifications, voice, share cards. Store metric, convert only for display and input.
- Accessible (screen reader value and step actions, 48 dp touch, no page swipes while
  dragging). Test conversions, limits, fast drags and switching units repeatedly.

## 26. Sets and breaks (mockup: Camera.dc.html, current version)
- Camera workouts run in sets: the top pill shows "Push-ups · Set 1 of 3". Sets and reps come
  from today's timetable block or trainer plan, else a simple default I can edit before starting
  (sets, reps or seconds, break length).
- Reaching the target ends the set by itself and opens the break screen: countdown ring, what is
  next, Set 1 / Set 2 / Set 3 cards (done ones lime with the real count, next one outlined),
  "+15 seconds" and "Skip break". Voice and haptic at 3, 2, 1, then counting resumes after the
  usual start position check.
- Pause then Finish ends early and keeps the finished reps. The summary shows total reps and
  each set. Save sets in history. Keeps working if the screen turns off or the app is left.
- Timed holds use seconds. Under-18 and trainer rest rules from items 22 and 23 apply.
- Test 1 set, many sets, skip, +15, finishing early and leaving mid-break.

## 27. Optional sign-in (mockup: Settings.dc.html, "Account" section)
- Signing in is always optional. No sign-in wall: every feature works without it. Offer it once
  at the end of first launch with an equally clear "Skip", and keep it in Settings.
- Google first: Android Credential Manager + Firebase Authentication, free Spark plan.
- Apple: do NOT build or show an Apple button yet. Sign in with Apple needs a paid Apple
  Developer Program membership, held by an adult. Keep the sign-in code behind a small provider
  interface so Apple can be added later.
- What signing in does: backs up and restores workouts, water, steps goals, timetable, badges and
  settings to Cloud Firestore. Never upload camera frames or video. Run routes and location stay
  on the phone unless a separate "back up routes" switch is turned on (off by default).
- Offline first: local data stays the main copy; sync when online. On first sign-in merge, never
  silently overwrite either side.
- Settings: "Sign out" (keeps data on the phone) and "Delete account" (confirm, then delete the
  cloud data and the account; ask whether to keep the phone's copy).
- Age rules from item 23 apply: under 13 never sees sign-in; 13 to 17 see the parent OK note
  first. Update the privacy text to say what is stored.
- Firestore security rules: each user can read and write only their own data. Never commit
  secrets. List the exact Firebase console steps I have to do (including the SHA-1), and keep
  the app building and working before I have done them.

## 28. Number blur: only on slider-driven numbers, and gradual
- Remove the blur from RollingNumber by default. Times, timers, clocks, counts, steps and any
  value going up never blur or dim. A change arriving mid-change just retargets with a quicker
  roll (or swaps cleanly), always sharp.
- Keep blur only for numbers controlled by a slider (water amount, water goal, and any other
  slider-driven number), only while the slider is being dragged or tapped.
- Make it gradual: blur strength follows how fast the value is changing, ramps up smoothly
  (no snap to full blur), stays subtle (about 4 dp at most) and eases back to sharp over about
  200 ms after the finger slows or lifts. Slow drags stay sharp. Off with "remove animations".

## 29. Character: Tsuyo, a tiny mark-like creature (mockup: Mascot.dc.html, current)
- Build only when my prompt says so. No blob, red panda, "Line" mark or detailed version.
- Very simple, flat vectors copied from the mockup: a lime rounded square body, two pointed
  ears with royal blue tips, two dark eyes, a loop tail from the logo's t, and four short legs
  (two front, two back, the far leg of each pair darker). Three-quarter view: it faces toward
  the rep ring (right), eyes shifted that way, tail behind on the left. No mouth, cheeks or
  stripes. Keep it small (about 64 dp wide in app).
- Four moods, changed only by the eyes: Ready (dots), Focused (flat lines), Cheering (happy
  arcs), Resting (closed). Short soft crossfade.
- Slow breathing and an occasional blink only. One fixed spot during a workout, left of the
  rep ring on the top edge of the blue sheet. Never covers anything. At most one on screen.
- Settings switch to turn it off. Still with "remove animations". Never guilt-trips.

## 30. Quiz: REMOVED. No quiz and no Learn tab
- Do not build it. If any of it is already built, remove it. Ignore Learn.dc.html and
  design/LESSONS.md.

## 31. Goals tab (mockup: Goals.dc.html), a fifth tab
- Helps me reach my goals. Per exercise: "I can do now" (good form reps or seconds, never a
  test to failure) and "My goal", editable. Progress bar, a "Next step" card with a short
  reason and Start workout (opens the camera with those sets), and short "Need help?" answers
  (too hard, can do more, something hurts: stop, and tell an adult or see a doctor).
- Reuse the ability check ranges and the trainer rules (item 22) so there is one plan, not two.
- It learns on the phone from results: finishing every set, or using +2, raises the next
  target a little (about 10% at most); stopping early lowers it to what I managed. Show why.
  Under 18 limits from items 22 and 23 still apply.
- Privacy: everything it saves (abilities, goals, set results used for coaching, coach notes)
  stays on the phone. Never include it in Google/Firestore backup, logs, analytics or any
  network request. Android auto backup stays off. Remove any of it that backup already
  uploads (and delete it from the cloud copy), then tell me exactly what backup still sends.
- Add "Delete my goal data" in Settings, and the "Stays on your phone" chip only if it's true.

## 32. Change reps during a set (mockup: Camera.dc.html, current version)
- Buttons beside Pause: "I'm done" (ends the set now, logs the real count, starts the break)
  and "+2 reps" (raises this set's target). Ring and "OF n REPS" follow the target.
- After "I'm done", the next sets use the number managed (at least 1). For timed holds use
  +10 seconds. Teen caps still apply to +2. Large touch targets; also offer it by voice cue
  text on screen, not only colour.
- Keep my ring as it is in the code now: one segment per rep or second of the set, equal gaps,
  at most 40 segments (longer sets light in proportion). +2 and +10 add to the ring smoothly.

## Finish
Update MORNING.md with what changed and a short Nord 5 test list.

## Later: auto workout detection (only when I ask)
Bring back item 19's camera auto detect once it is accurate on real videos.

## Later: easter eggs (not now, only build when I ask)
1. Bottle fish: shake the Water tab and a tiny fish moves in.
2. Moon rabbit: long-press the moon to see the rabbit from Japanese folklore.
3. Kanji stamp: the 100th push-up slams down the kanji for "strong".
4. Overdrive: tap the T logo 7 times for a neon theme.
5. Time scrubber: drag the sun along its arc to move the sky through a day.
6. Lucky 777: a 7.77 km run sets off confetti.
7. Golden cap: hit the water goal 7 days straight and the bottle gets a gold lid.
8. Secret block game: swipe up, up, down, down on Home to play block stack.
9. Retro card: a hidden pixel-art share card.

## Later: sharing feedback (not now)
- Only if I ask: optionally send feedback to improve the app, and only after I approve each
  send and can read exactly what it contains. Off by default. Never goal or body data
  without that approval.
