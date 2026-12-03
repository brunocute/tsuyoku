# Tsuyoku redesign v2: build brief

You are updating the Tsuyoku Android app (Kotlin, Jetpack Compose) in this repo.
The first redesign in PROGRESS.md is already built. This brief replaces it with a new design
and adds first-launch setup, favourite workouts, a step tracker and a new Home screen.

Work through the whole brief without stopping to ask. Note any decision you make in PROGRESS.md.

## Mockups
The `.dc.html` files in this folder are 390x844 web mockups. Do not run or embed them. Read their
markup, SVG paths, CSS keyframes and script, and rebuild them natively in Compose.

| File | Screen |
| --- | --- |
| App.dc.html | How it all connects: intro, setup, four tabs, nav, transitions |
| Intro.dc.html | Launch animation |
| Setup.dc.html | First-launch setup |
| Home.dc.html | Home tab |
| Reps.dc.html | Workout tab |
| Steps.dc.html | Steps tab |
| Water.dc.html | Water tab |

Where this file and a mockup disagree, this file wins. Match layout, sizes, colours and motion
closely. Treat 1 mockup px as 1 dp and let flexible areas stretch on taller phones.

## Rules
- First commit this design folder, then read PROGRESS.md, README.md and the code.
- Never show sample data. Every number comes from the device, saved data or the weather API.
  If something is unavailable, show a short honest empty state.
- Do not change camera rep counting, its thresholds, or run tracking logic.
- Existing saved data (workouts, water, runs, trainer, progress) must still load. Add tests for this.
- Keep existing features reachable. Nothing should become orphaned.
- After each stage below: build, run unit tests, commit. Do not push.
- Respect the system "remove animations" setting. Run animations only while visible.
- Touch targets at least 44 dp, content descriptions on icon-only controls.

## Theme (replaces the old one everywhere)
- Background: 170 degree gradient #2A1FC9 (0%), #2F27E0 (45%), #4A45F5 (100%)
- Accent lime #D4FF4F. Ink #12103A (nav, sheets, text on lime). Muted text #D5D6FF
- Glass surfaces: white at 12% fill with a 1 dp white 18% border
- Primary button: lime, ink text, 54 dp tall, 18 dp corners
- Font: Space Grotesk 500/700 (already bundled)
- Corners: cards 20-22 dp, chips 14 dp, nav 24 dp with 18 dp selected pill
- Press: springy scale to 0.94
- Springs in the mockups use cubic-bezier(.3,1.45,.5,1); use a matching Compose spring
- Apply the theme to every other screen too: camera counters, trainer, muscle-up steps, run,
  history, replay, dialogs, permission and empty states, water widget, launcher icon background

## Header and logo
- White rounded square (corner 28%) with the looped T, stroke colour #2F27E0. Paths are in the files.
- Keep the existing hop, full spin and top-line bounce idle animation (6.6 s cycle).
- Only the mark plus the screen title. No dot anywhere in the streak chip.

## Rolling numbers
Every changing number rolls like a digital clock: old digit slides up and out, new one comes in
from below, about 120 ms. Only changed digits move.

## Navigation
- Four tabs: Home, Workout, Steps, Water. Floating ink bar, 20 dp from the sides, 16 dp from the bottom.
- Selected tab is a lime pill with icon and label that grows from weight 1 to 1.9 with a spring.
  Other tabs are icon only.
- Switching tabs: the incoming screen fades in while sliding 70 dp from the side it lives on and
  scaling from 0.96 (fade about 380 ms, movement about 550 ms). The outgoing one does the reverse.
- Each tab keeps its state when you switch away and back.

## Launch intro (Intro.dc.html)
Times are from the start of the animation.
1. 0.1-1.5 s: a white line draws the looped T.
2. 1.45-4.0 s: TSUYOKU draws letter by letter (round O).
3. 4.2-6.1 s: the O stretches into a switch, the knob slides on (track turns lime), then it becomes
   the O again. Neighbouring letters move 12 dp aside and back.
4. 6.1-7.0 s: immediately zoom into the O. Scale the drawing from 1 to 34 around the centre of
   the O with cubic-bezier(.7,0,.25,1). The next screen appears through a circle that starts at
   the O's inner radius and grows to cover the screen, while that screen scales from 0.55 to 1
   around the same point.
There is NO ending where the logo and name shrink side by side. Remove the old one.
First launch goes to Setup, later launches go to Home. No button is needed. Keep the existing
tap-to-skip and the existing rules for when the intro is skipped.

## First-launch setup (Setup.dc.html)
Shown once (also once for people updating from the old version). Two pages that slide sideways.
1. "Pick your top 3": a 2-column grid of Push-ups, Pull-ups, Muscle-ups (beta), Squats, Sit-ups,
   Dips, Lunges, Plank. Each says "Camera counts" or "Log by hand". Selected cards turn lime and
   show their order 1-3. The button reads "Pick N more" and is disabled until exactly 3 are picked.
2. "Count your steps": Health Connect, or This phone. Ask for the permission when they continue.
   If it is denied or unavailable, let them finish anyway; the Steps tab offers to fix it.
   The mockup shows a disabled Apple Health option: leave it out of the Android app.
Save the picks, the step source and a "setup done" flag locally.

## Workout tab (Reps.dc.html)
- Header with a D / W / M segmented control and a white highlight that slides between options.
- Three chips: the user's favourites, with a sliding white highlight.
- Hold a chip (600 ms, with a lime bar filling along its bottom) to open a sheet listing all
  eight workouts. Picking one replaces that slot. Picking one already in another slot swaps them.
  Give a haptic when the sheet opens. A normal tap only selects. Offer an accessibility
  long-click action too.
- Big rolling count and caption, "Counted by camera" or "Logged by hand", lime box with percent
  of daily goal.
- Block chart: one column per period, 12 rounded blocks each (5 dp corners, 4 dp gap, 8 dp between
  columns). Unlit blocks are white at 13% and are ALWAYS visible. Lit blocks are white; the
  selected column is lime. Tap a column to select it.
- Switching workout OR D / W / M:
  1. All lit blocks disappear very fast (about 80 ms, together). Count, percent, sets and best drop to 0.
  2. After about 150 ms the numbers count back up over about 520 ms with ease-out, and blocks light
     from the bottom up, 32 ms per level, 160 ms each. Filling is clearly slower than clearing.
  3. Fast repeated switching must cancel cleanly and never leave stale values.
- Stats card: sets, best set, day streak.
- Button: "Start set" (camera workouts, opens the existing counter) or "Log reps" (hand-logged
  workouts: a dialog with a stepper; Plank is logged in seconds). Never use demo counting.
- Hand-logged workouts are new: extend the data model so they save like other sets and appear in
  history. Do not offer a camera for them.
- Daily goal: use today's trainer plan when it covers the workout, otherwise these editable
  defaults: push-ups 50, pull-ups 15, muscle-ups 5, squats 60, sit-ups 40, dips 30, lunges 40,
  plank 90 s. Tapping the lime percent box edits the goal.
- Keep History reachable (a small "History" button beside the "Hold a workout to change it" hint).
  When Muscle-ups is selected, keep the beta note and a link to the muscle-up steps. The chip
  label is "Muscle β". The old Exercises picker screen is no longer needed.

## Steps tab (Steps.dc.html)
- Source selector: Health Connect or This phone (no Apple Health), with a one-line explanation and
  a clear "Allow" or "Open settings" action when something is missing.
- Health Connect: use the current stable androidx.health.connect:connect-client, request only
  READ_STEPS, follow the current Android docs for setup (including the permission rationale
  screen), read daily totals with aggregation so sources are not double counted, and handle
  "not installed", "needs update" and "denied".
- This phone: TYPE_STEP_COUNTER with the ACTIVITY_RECOGNITION permission. Save baselines, handle
  reboots and midnight, sample periodically in the background (WorkManager) without a permanent
  notification, and say in PROGRESS.md how accurate day boundaries are. Handle phones without the sensor.
- Rolling step count, goal progress bar (default 10,000, editable), D / W / M bar chart whose bars
  grow from the bottom, and estimated km (steps x 0.00075), kcal (steps x 0.04) and active minutes
  (steps / 110). Mark these as estimates. Use real active time instead if the source provides it.
- Replace the mockup's "Count a demo walk" button with "Set step goal".
- Switching D / W / M slides the content in, as in the mockup.

## Home tab (Home.dc.html)
Top to bottom, scrollable above the nav:
1. Header, and a "N day streak" chip from real activity. No dot.
2. Greeting by time of day and "Your next <activity> slot is", with two large time tiles joined by
   a lime arrow. Four swipe/tap dots choose walk, run, push-up, pull-up. A slot starts at the user's
   chosen time for that activity (tap the tiles to set it, saved locally); until set, use the next
   half hour. Lengths: walk 45, run 25, push-ups 10, pull-ups 12 minutes. Times roll when they change.
3. "Plan target" with name, three facts and a striped progress bar with lime fill:
   - walk: steps against the step goal; button "View steps"
   - run: today's distance against 3 km, plus last run time and pace; button "Start run" (run tracker)
   - push-ups / pull-ups: the trainer plan for today, otherwise the daily goal; button "View plan" (trainer)
4. Weather and sky row:
   - Left: live device time (rolling), date, temperature, condition, city, humidity, UV index.
   - Right: 200 dp sun and moon dial. Dashed horizon lines left and right. Left horizon = rising,
     top = highest, right horizon = setting, bottom = far below. Sun has an orange fading trail,
     moon a white one. A body below the horizon is dimmed. Centre shows the next sunrise or sunset.
     Both orbit into place on entry. Position the sun from real sunrise and sunset; place the moon
     from its phase using the formula in the mockup script (it is an approximation).
5. A 48-tick dial with today's overall percent (average of workout, water and step progress, each
   capped at 100; skip what is unavailable), beside three compact cards: first favourite workout,
   Water, Steps. Each opens its tab.
6. Seven-day strip ending today; tap a day to show its score in the dial and cards.
7. Lime "Start next set" button that opens the Workout tab.

Weather: use WeatherAPI.com (its free plan allows commercial use, 100,000 calls a month). Do not
use Open-Meteo. One request to forecast.json with days=2 gives current temperature, humidity, UV,
condition, city name, and sunrise, sunset, moonrise and moonset. Check the current API docs for
field names.
- API key: read WEATHER_API_KEY from local.properties (already gitignored) into BuildConfig. Never
  commit it or print it. Without a key, build normally and show "Weather not set up". Tell me at the
  end how to add my key, and note in the README that a key inside an APK can be extracted.
- Round coordinates to 2 decimals, cache for 30 minutes, work offline from cache, show "-" when
  there is no data, and ask for location only through a clear "Show local weather" action.
- Show a small "Weather by WeatherAPI.com" link.
- Place the moon from moonrise and moonset, falling back to the phase formula when either is missing.
- Update README's privacy section to say rounded location is sent to WeatherAPI.com for weather.

## Water tab (Water.dc.html)
- Percent chip, tall glass bottle with steel cap and the T mark plus TSUYOKU near the top.
- Water is only slightly darker than the background: #231BC4 to #150F86, a back wave #6F6CF7 at 55%
  and a thin surface line #C9C8FF.
- Exactly 6 bubbles on screen, 3-5 dp, rising from the bottom of the water to its surface, each
  taking 4.4-5.5 s whatever the level, so they move slower when the water is low and faster when high.
- Rolling total "of N ml", amount buttons 150 / 250 / 500 / 750, "Log N ml". Count up in steps.
- Keep goal editing, today's entries with delete, and history.

## Stages
1. Theme, header, new nav and tab transitions
2. Intro with the zoom into the O
3. Data model for hand-logged workouts, favourites and goals, with tests
4. First-launch setup
5. Workout tab, including hold to change and the clear-and-fill animation
6. Steps: both sources, tab, tests for the day maths
7. Home, including weather and the sky dial
8. Water, then restyle every remaining screen and the widget

## Finish
Update PROGRESS.md and README.md. Then list exactly what to check on a OnePlus Nord 5 (Android 16),
and say plainly what you could only test on the emulator or not at all.
