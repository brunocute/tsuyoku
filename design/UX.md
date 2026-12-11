# UX fixes (5 Dec). Overrides older docs where they conflict

## A. Fixes (build first)
1. Workout tab: the camera button often doesn't show or is misplaced. Find the real cause. It must
   always show, in the same place, for every camera exercise: small and large screens, large
   font, after switching exercises and tabs, and after rotation.
2. Workout tab: "Hold a workout to ch..." is cut off, and long-press hides switching. Add a
   visible Change button (long-press may stay as a shortcut).
3. Goals: the top card is sliced under the sticky header. Fix padding and add a soft fade.
4. Bottom nav must never cover content. Fix insets on every screen.
5. Camera screen: slimmer bottom sheet (aim under 25% of the height, collapsible); landscape
   for floor exercises without losing the set; only one framing guide, no skeleton lines.
6. Camera screen: flip camera gets a camera-flip icon and label. "Depth" becomes
   "Range of motion". Accent colour only for Start/Go; sets/reps/break Edit is secondary.
   No game button.
7. Once locked in frame: huge high-contrast rep count readable from 8 feet, plus voice cues and
   counts with a mute switch.
8. Say clearly which exercises the camera counts (a camera label on them), including sit-ups
   and plank. Never claim a feature that isn't there.
9. Remove water tracking completely (tab, bottle, add-water, units, goals, widgets, reminders,
   streaks, Daybreak, badges, share cards, trainer, eggs). Keep old saved data and loading safe.
10. No games at all. Remove Tsuyo Flight, block stack, bubble pop, the secret block game and
    every other mini game, plus their buttons, rewards and text. Waiting spots and rest stay plain.
11. Share card for camera-counted sets and GPS runs. Say "Camera counted", not "verified".
    Mark edited or estimated reps. No location by default.
12. Add Dead hang as an exercise everywhere workouts are picked, logged and planned. It is a
    timed hold: the camera times it while hands are on the bar, arms straight and feet off the
    ground (bar, arms and shoulders in view), with a manual timer as fallback. Show best hold.
    It is step 1 of the pull-up progression in section B. Label it honestly if manual only.

## B. AI trainer, done properly
Full spec: design/TRAINER.md (overrides this summary).
- Builds a timetable around my blocks (school, tuition, busy times I enter) and free days, with
  rest days. I can accept, edit or regenerate it. Never overwrites my timetable without asking.
- Each day says exactly what to do: exercise, sets, reps or seconds, rest, and why.
- If I can't do an exercise, give a progression toward 1 rep. Pull-up example: dead hang,
  scapular pulls, assisted or band pulls, slow negatives, then 1 pull-up. Only suggest what my
  equipment allows (ask about a bar). Progressions for push-ups, dips and muscle-ups too.
- Adapts from real results, missed days and "tired". Teen limits, warm-up, no max testing to
  failure, stop if something hurts.
- Code rules decide numbers and progressions; the local AI only words them. Works without a model.
- Test with many mock people, including zero pull-ups, no bar, and very busy weeks.
## C. Redesign (mockups in design/v3/). Approved: build it
- Mockups: Today, Train, Progress, Start, Camera, Landscape, Coach,
  Setup, Session, Ladder, Feedback (.dc.html: read the
  markup for layout, sizes and colours; sample numbers are fake). They override older looks.
- Strava-style layout: icon tabs (Today, Train, Progress), flat dark sections (#141517) split by
  black gaps, stat rows with thin dividers, pill buttons, activity cards with route maps, a
  record screen with Change / big round Start / Coach. Our own icons, name and art only: never
  use Strava's logo, icons, assets or name.
- Black #000000, lime #D4FF4F the only accent, Inter font (bundle it, OFL).
- Today, top to bottom: plan + Start; Start run / walk; steps, streak, week; the SAME sun/moon
  weather dial as the current Home (same trails and motion, scaled to about 80%) with temp,
  sky, city, humidity, UV; then recent activities. No big time, no date.
- Train: one flow for strength and runs. Camera preview or map above, Start always in the same
  place (camera icon when the camera counts). Change opens the activity list with
  "Camera counted" / "GPS" labels.
- Progress: Overview and Activities tabs, weekly stats and 12-week graph, goals, bests, badges,
  share card. Nothing clipped under the header.
- Camera: one frame guide, a mostly visible preview, a short solid black box at the bottom.
  A small round segmented rep ring (one segment per rep) sits half over the preview and half in
  the box, holding set number, count, target and rest. Done and Pause sit either side of it.
  'Sets, range' (edit sets and Range of motion) and +2 reps pills just above. Mute and Flip.
  Landscape: narrow black box on the right, the ring half in, half out, right next to Pause.
  No game. This replaces the slim bottom sheet in section A5.
- Onboarding: rep test or run straight away; week setup later.
- Keep all existing features and saved data reachable; if something has no place in the
  mockups (settings, timetable, trainer, Tsuyo), put it behind Settings, Coach or the closest
  tab and tell me where.
