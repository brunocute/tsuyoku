# Tsuyoku: long unattended build

I'm asleep and then at school. There is no deadline. Quality matters more than speed.

## Rules (these override "stop after each phase" in NEXT.md)
- Do not stop between phases and do not wait for questions. Make sensible choices, write them in PROGRESS.md.
- Order: finish Phase 1 of NEXT.md, then Phases 2, 3, 4, 5, 6 (2b is done), then Parts A to E below.
  SKIP Phase 7 (watches) completely.
- After every phase or part: build, run all tests, check it on the emulator, commit. Never push.
- Keep a checklist in PROGRESS.md (done / in progress / blocked) so you can resume exactly where you
  were if the session or usage limit ends.
- If something is blocked, write why, do everything else around it, and move on.
- No sample data in the app. Never claim something works on my phone or on real footage if it wasn't
  tested that way. Old saved data must still load. Never delete user data, force-push, rewrite git
  history, or change anything outside this project. Don't print or commit API keys.
- Phase 2: without real muscle-up footage the counter stays beta. List the footage needed.
- Phase 3: camera exercises stay beta until I confirm them on my phone.
- Phase 4: don't wait for my picks. Choose 3 or 4 exercises a phone camera can judge reliably.

## Part A: notifications
- Water reminders (spread over waking hours, stop once the goal is met), workout reminders from my
  timetable, step goal reached, streak about to break (evening, only if nothing logged), run controls
  while recording, weekly summary.
- Each type has its own switch and time settings in Settings, plus quiet hours (default 22:00-07:30).
- Few and useful: never repeat, never nag after the thing is done. Tapping opens the right screen.
  Useful actions where they fit (+250 ml, Start workout).
- Ask for notification permission in context, handle refusal. Survive reboot. Test timing logic.

## Part B: widgets (at least 8, several sizes)
Beautiful, matching the app (blue gradient, lime, white glass, rounded). Real data only, good empty
states, previews in the widget picker, resizable, readable on light and dark wallpapers.
Update the existing water widget too. Suggested set:
1. Quick add water 1x1   2. Water bottle with level and +250 ml 2x2   3. Steps ring 2x2
4. Streak 2x1   5. Quick start bar (workout, run, water) 4x1   6. Today overview 4x2
7. Weekly workout blocks like the Workout tab 4x2   8. Sun/moon arc with weather 4x2
9. Calories burned 2x2   10. Full dashboard 4x4
Update them when data changes without draining the battery. Check every size on the emulator.

## Part C: UI polish
- Screenshot every screen and state on the emulator (small and large screen, large font) and compare
  with design/*.dc.html. Fix overlap, clipping, spacing, inconsistent type, buttons and empty states.
- Keep the look: bright blue, lime, glass, Space Grotesk, floating nav. Polish it, don't redesign it.

## Part D: tab switching (it feels rigid now)
- MainScreen.kt rebuilds each tab inside AnimatedContent with a fixed 550 ms tween. Keep all four tabs
  alive instead, and drive position from one interruptible spring.
- Let me swipe between tabs with my finger, with velocity, without breaking Home's own swipeable slots.
- The lime nav pill should stretch like liquid toward the new tab and settle with a soft bounce; icons
  and content follow with slight parallax and stagger. Light haptic on change.
- Fast repeated taps must never stutter or queue. Aim for 120 Hz on my phone; measure frame timing
  before and after and write the numbers in PROGRESS.md.

## Part E1: signature animation "Daybreak"
Plays in full the first time each day that my daily goals (planned workout, water, steps) are all met.
A short 1.8 s version (beats 1 to 3) plays after a finished workout set or run.
1. The screen deepens to night indigo. The lit rep blocks lift off the grid one by one.
2. They burst into hundreds of lime particles with soft trails and swirl into a vortex, matched with
   rising haptic ticks.
3. The vortex collapses into one glowing orb with a shockwave ring that bends the background.
4. The orb shoots up the sun arc from Home leaving an orange trail and becomes the sun. The sky floods
   from night to bright blue dawn, with slow light rays and the moon fading away.
5. A liquid wave in the water colour rises from the bottom, reflecting the sun, with only 5-6 small bubbles.
6. A line of light draws the looped T, which tilts into the switch and flips ON, sending a ripple
   through the whole screen.
7. Today's real reps, water, steps, calories and streak roll in like flip-clock digits.
8. The camera zooms through the switch and lands back on Home.
Build with Compose Canvas and AGSL shaders where supported (fallback below Android 13). Pool particles,
no allocations per frame, smooth at 120 Hz. Tap to skip. Respect "remove animations". Haptics synced,
no sound by default. Add a "Preview Daybreak" button in Settings (preview must not change any data).
Record it on the emulator, look at the frames, and refine it several rounds until it looks premium.

## Part E2: fix the entrance
Bug on my phone: the intro jumps abruptly into the app without visibly zooming through the O.
Likely cause to verify in ui/intro/IntroScreen.kt: content() is first composed exactly when the zoom
starts (p >= ZOOM_FROM), so a heavy first frame can eat the time-based 0.9 s zoom. Also progress is
read during composition every frame.
Fix: prepare the content hidden before the zoom, start the zoom only once it has drawn, don't let a
long frame skip the animation, and read progress in the draw/layer phase. Match design/Intro.dc.html:
a continuous zoom into the O that opens onto Setup or the app, with no shrink or jump. Test cold
start for first launch and normal launch, and check recorded frames to prove the zoom is visible.

## Finish
Write MORNING.md in the project root: what was built, what is blocked or beta, a short list of
things to test on my OnePlus Nord 5 (most important first), and how to install the build.
