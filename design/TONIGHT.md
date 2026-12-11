# Tonight: long unattended build, no deadline

I'm asleep. Work through this list in order. Item numbers refer to design/FIXES.md.

## Rules
- Don't wait for questions. Make sensible choices and note them in PROGRESS.md.
- Skip Google sign-in, Firebase and anything needing the Firebase console. That's tomorrow.
  Don't change item 27 code except where item 31 needs goal data kept out of backup.
- First check the uncommitted changes (applicationId, version). Finish or keep them sensibly,
  don't throw them away. In MORNING.md tell me what the applicationId change means for the
  data in the app already on my phone, and what Firebase needs from me tomorrow.
- After every item: build, run all tests, check on the emulator if it works, commit. Never push.
- Keep a checklist in PROGRESS.md (done / in progress / blocked) so you can resume after a
  usage limit. Blocked: write why and move on.
- No sample data outside tests and the debug menu. Never claim something works on my phone. Never delete user data, rewrite git
  history, print or commit keys, or change anything outside this project.

## Time and usage limits
- There is no shortage of time. 10:20 is not a stop time: keep going past it for as long as
  usage allows. My usage resets at 05:20 and 10:20 (India time).
- After a reset, first finish whatever was cut off (read PROGRESS.md, git log and git status),
  then continue. Don't restart finished work.

## Strict: no lazy work
- No stubs, placeholders, TODOs, "coming soon" or half-wired buttons. Build every bullet of
  every item, not a smaller version.
- Before ticking an item: re-read its bullets one by one, write in PROGRESS.md how each was
  met and how you checked it, build, run all tests, and look at screenshots on the emulator.
- Then criticise your own work, list at least five weaknesses, and fix the real ones.
- "Done" only if you verified it. Otherwise write "built, not verified" and why.
- Don't end the session or ask whether to continue. If one thing is blocked, do the rest.
- When the whole list is done, start another pass: screen by screen, improve animation, look,
  speed and bugs, then pass again. Don't add features I didn't ask for during these passes.
- Never weaken or delete tests to get a pass.

## Order
1. Item 32: change reps during a set.
2. Item 28: blur only on slider-driven numbers.
3. Item 29: tiny Tsuyo, exactly like design/Mascot.dc.html.
4. Item 31: Goals tab. No quiz, no Learn tab (item 30).
5. Local AI for every age: Gemma on the phone, or built-in messages. Take out the Gemini Nano
   (ML Kit GenAI) path and dependency: its terms need 18+ and forbid apps likely to be used by
   under-18s, so an age check isn't enough. Keep the CoachWriter interface so it can return if
   that becomes allowed. Add THIRD_PARTY_LICENSES.md and an in-app Licences screen. Check each
   licence from its real source; list anything you couldn't check.
6. Item 8: the unfinished oriented transitions and predictive back.
7. Item 9: tilt water.
8. Item 12: badges and achievement animations.
9. Item 10: share cards.
10. Item 11: ghost race.
11. Item 13: live weather sky.
12. Item 14: mini games.

## After 1-12, in this order
13. Polish Daybreak and the finish animation until they look their best.
14. Polish the map (running and walking screens, route drawing, camera moves, recenter).
15. Polish every other animation and transition. Smooth at 120 Hz, interruptible, respects
    "remove animations". Calm and uncluttered beats busy.
16. Tsuyo: at least 100 distinct variations and interactions (tap, hold, drag reactions, idle
    moments, time of day, weather, streaks, goals, seasonal looks). Same tiny shape and colours.
    List them all in design/TSUYO.md. During a set it still stays in its one spot with only
    breathing and blinking. Never guilt-trips, never blocks anything.
16b. One very rare interaction: each tap on Tsuyo outside a workout has a 0.1% chance
    (1 in 1000). Make it spectacular and original: his loop tail unrolls into the T logo, the
    switch flips ON and a gold Tsuyo takes one lap of the screen. Skippable, haptic, calm with
    "remove animations", and leaves a secret badge. Test the odds; the debug menu can force it.
17. Trainer (item 22): improve it and test it hard with many mock people and workout histories
    (beginner, strong, tired, returning after a break, under 18, missed weeks). Fix what the
    tests expose.
18. Easter eggs: all nine under "Later: easter eggs" in FIXES.md (building them is approved
    now), plus more niche ones of your own. List them in design/EGGS.md.
19. Mini games for while the AI downloads or writes: small, skippable, never delay the AI.
20. Debug menu, last (debug builds only, absent from release): trigger every animation, badge,
    easter egg, Tsuyo variation, weather state and mini game, and run the trainer on mock people.
21. Check every screen on small and large emulator screens and large font. Fix clipping, jank
    and crashes. Check old saved data still loads. Update README.md.

Mock data is allowed only in tests and the debug menu, clearly labelled, and never written into
real records, badges or backup. "Later: sharing feedback" and auto workout detection stay off.

## Finish (after each full pass, and if you have to stop early)
Update MORNING.md: what's done, what isn't, and a short Nord 5 test list.
