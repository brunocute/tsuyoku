# Next round (6 Dec). Overrides older docs where they conflict

## 1. Notifications: clear, playful, never start anything
- Tone like a friendly coach: short, warm, a little funny, never guilt, never shaming a missed
  day. Tsuyo can "speak". Write our own lines (do not copy Duolingo's wording, mascot or art).
  Examples: "Your sneakers called. Walk? 10 min is plenty." / "Push day is ready. Camera's warmed up."
- A notification NEVER starts a run or walk. Detecting movement only asks: "Looks like you're
  walking. Start a walk?" with buttons Start / Not now / Not today. Tapping opens the app on a
  confirm screen; nothing records until the user presses Start.
- Run vs walk preference: ask once in setup and in Settings (Run / Walk / Either / Neither).
  Use it for suggestions and for which button the notification offers. "Neither" = no outdoor nudges.
- Controls: quiet hours, max per day (default 2), per-type switches (workout, outdoor, streak),
  snooze, auto-quiet after 3 ignored in a row. Never nudge during a busy block from the timetable.
- Every notification says what it is and what a tap does. No vague "Time to move!".
- Review ActivityDetection.kt and Reminders.kt: remove any path that auto-starts a session.

## 2. Fix "AI not working"
- Find the real cause, do not guess. Add a plain "AI status" screen in Settings: model installed?
  file size/checksum OK? loaded? last error text? last run time and duration? thermal state?
- Test on the phone via the debug menu: load model, run one tiny prompt, show success or the error.
- Common causes to check: download incomplete, wrong file, not enough RAM, load on main thread,
  timeout too short, output parse failure, model removed by storage cleanup, device too hot.
- No rules fallback. If the AI fails, say so plainly ("AI failed: <short reason>") with a Fix button and
  a Retry button, never hang, never fake an answer from rules. Fix = a permanent repair, not a
  workaround: re-download or re-verify the model, free memory, reload it; if it still fails, show
  the exact cause. Fix the bug at its root so it stops happening.
- Phones that cannot get a working model (no storage, too little RAM, download blocked, user
  declined): the coach is simply not available there. Hide the coach and AI analysis, and show
  one clear line in Settings: "Coach needs the on-phone AI. This phone doesn't have it."
  Everything else in the app works without it.

## 3. AI across workouts, ONLY after the camera screen
- No AI running during live counting (heat, battery, lag). Live counting stays plain pose code.
- After a set or session ends and the user leaves the camera screen, AI analyses the saved pose
  trace. Skip it if the phone is hot (PowerManager thermal status moderate or worse), battery
  is low or battery saver is on, or another heavy task is running. Run at low priority, cap the
  time, allow cancel. Charging plus cool phone can be a "deeper analysis" option.
- While it works, show it: "Tsuyo is looking at your set..." with a small progress state, and
  never block the user.
- Then show what it figured out, in plain words and facts from the trace:
  "Saw 11 reps. Last 3 were shallower. Your legs were out of view for part of the set.
  Looks like your phone was too close." Mark anything uncertain as uncertain.
- Auto-set from that, as editable suggestions the user can accept in one tap:
  camera position tip for next time (distance, side, angle, bar in view), range-of-motion
  setting, next set's target reps, and the rest time. User can edit or ignore all of it.
- AI only words and proposes. Rules validate every number (within TRAINER.md limits) and the
  last word stays with the user. Never change history or counted reps silently.
- Everything stays on the phone. Log each AI result with its source (rules or AI).

## 4. User choice for AI
Settings, AI: Off / On-phone AI after sets (default when a model is installed) /
Ask me each time (button "Analyse this set"). Plus: pick the model (Gemma / small Qwen / built-in
rules), "only while charging", "only when cool", delete model, download size shown first.
With AI Off the coach and AI analysis are off, and the rest of the app works normally.

## 5. Auto rest time (plain formula, works with AI off; this is not an AI fallback)
Rest is set automatically from the set just done, and the user can override:
- Base by exercise: easy bodyweight 45 s, push/pull 60 to 75 s, legs 60 to 90 s, holds 45 to 60 s.
- Add for effort: +10 s per rep above 12, +15 s if the set ended near failure (rep speed dropped,
  reps below target) or the user tagged it "really hard"; subtract 10 s if it felt easy.
- Clamp 30 to 120 s (up to 150 s for pull-ups/dips at max effort). Round to 5 s.
- Show "Rest 75 s (auto)" with a one-tap +15 / -15. Remember overrides per exercise.
- AI on only adds a suggestion on top; the rule value is the fallback.

## 6. Later (record only, do NOT build yet)
Maps for routes, seeing other people's runs, posts, following. This needs accounts, a backend,
moderation, location privacy (hide start/end, no exact home), and under-18 protections, and it
conflicts with "data never leaves the phone" unless fully opt-in. Design and plan it first.

## Tests
Mock people for: AI off, AI on but phone hot, model missing (coach hidden), model corrupt (shows
"AI failed" and Fix), AI timeout, parse failure (shows "AI failed", no rules answer), user ignoring suggestions, notifications with each run/walk preference, a notification
never starting a recording, auto rest across exercises and efforts.

## 7. Optional usage data (opt-in, asked clearly)
Ask once, in plain words, never pre-ticked, with a visible "No thanks": "Share anonymous usage to
help set break times, rep targets and sets?" Say exactly what is sent (exercise, reps, rest taken,
whether rest/targets were edited, device class; NOT camera, video, location, name or account) and
that it is optional. Default is off, nothing leaves the phone before a yes. Settings: switch,
"See what would be sent", "Delete what I sent". Ask again only if the user changes the setting.
Under-18 users: off, and no prompt without a parent's OK. Until a backend exists, build the
consent, the switch and a local log only, and send nothing. No analytics SDKs.

## 8. Voice commands (on the phone, no network)
- Use the offline speech recogniser. Listen only while the user has turned it on, only on the
  rest and between-set screens (not while counting reps), with a clear mic indicator, and stop
  when leaving the screen. Mic permission is asked with a one-line reason.
- Commands, English and Hindi-English mixed: "add 10 seconds" / "10 seconds less" for rest;
  "add 5 seconds" / "5 less" for holds; "one more rep" / "five more reps" / "five less" for
  targets; "skip rest", "start". Also "plus/minus ten", "ten more".
- Fixed steps: rest +/-10 s (and 5 s), holds +/-5 s, reps +/-5 (and +/-1 for "one"). Clamp to the
  limits in TRAINER.md; if refused, say why out loud.
- Confirm by voice and on screen ("Rest 85 seconds"), and show an undo. If not understood, say so
  once; never guess a number. Respect the mute switch (show text only).
- Voice must never start a run, walk or workout, delete anything, or change saved history.

## 9. Spoken reason when a timed hold pauses
- Plank, dead hang, wall sit and other timed exercises: when the timer pauses because form broke
  or the body left the frame, the voice says why, short and kind, and says the clock is paused:
  "Paused. Your hips dropped." / "Paused. I can't see your legs." / "Paused. Hands off the bar."
  / "Paused. Move back a little." Then "Resumed" when form returns. Also show the reason as text.
- The reason comes from the pose code that already pauses the timer (live counting stays plain
  code, no AI). Repeat a reason at most once every few seconds and not for tiny flickers (needs
  about half a second of bad form). Honour mute. Log the pauses and reasons for the post-set
  summary and the after-camera AI.
- Tests: each reason fires correctly, no chatter on flicker, mute respected, timer total excludes
  paused time.
