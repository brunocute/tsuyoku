# Tsuyoku coach: build spec (5 Dec)

Overrides older trainer docs where they conflict. Reuse existing trainer code where it fits.
Screens: design/v3/Setup, Coach, Session, Ladder, Feedback (.dc.html). Sample numbers are fake.

## 1. Principle
The user types a goal in their own words and the local AI turns it into goals the app supports.
Plain code rules then decide schedule, exercises, sets, reps and progression. The AI also rewords
the "why" lines and answers questions about the plan. It never sets numbers or invents
exercises. Without a model, keyword matching reads the goal and everything else still works.

## 2. Setup (one question per screen, skippable, editable later)
Goal first: a free text box ("What do you want to do?") with example chips. See section 2b. Then equipment
(pull-up bar, band, dip bars or sturdy surfaces, floor only). Busy blocks with exact days and
times. Sleep time. Preferred time of day. Session length 10 / 20 / 30 min. Pain or doctor limits.

## 2b. Typed goal, read by AI
AI input: the text plus the list of supported goal ids (pull_up, push_up, dip, muscle_up, run,
core, squat, general), with optional target number and target date. Output: strict JSON only;
validate it, and on any failure use keyword matching. Show "Coach understood: ..." and let the
user edit before anything is built. Handle Hindi/English mixed typing and typos.
Unclear: ask one short follow-up. Unsupported (sport skills etc.): say so and offer the closest.
Weight, diet or body-shape goals: no targets; offer strength and running. Unrealistic numbers or
dates: keep the goal, say the date is not guaranteed, never speed up progression to meet it.
Pain or injury words: route to the safety rules. The text stays on the phone.
Coach screen: "Edit setup" reopens this; rebuilding never replaces the plan without approval.

## 3. Starting level (no max testing)
Short checks, camera counted where possible, each ending with "stop with about 2 left":
push-up variant and reps, squats, plank hold, dead hang (only with a bar), one pull-up yes/no.
"I can't do this" is always a normal button. Skipped checks start at step 1 of that ladder.

## 4. Week planner
- Never inside a busy block; 30 min buffer around it; nothing within 1 h of sleep time.
- Strength 2 to 3 days a week; the same muscles never on back-to-back days.
- Walks or runs on other days. At least 1 full rest day.
- Start at 1 to 2 sets for new movements; build up to at most 4 sets, reps mostly 8 to 15
  (skill steps like negatives use fewer).
- Missed session: move once to the next free slot, never stack two sessions or add extra volume.
- "Exam week" switch: 10 min sessions, hold progress.
- Show the week for approval. Never overwrite the user's timetable without asking.

## 5. Session
Warm-up (5 min), 3 to 5 exercises, optional cool-down. Each shows sets x reps or seconds, rest,
a one-line why, and "camera counted", "camera timed" or "manual". Effort target: leave about
2 reps. Buttons: Start session, Make it easier (one ladder step or one set down), Short on time
(keep the first 2 moves), swap exercise. Respect equipment at all times.

## 6. Ladders (pass = hit the target with clean form on 2 different days)
- Pull-up: dead hang 3x20 s; scapular pulls 3x8; assisted (band, or feet on a stable support)
  3x8; slow negatives 3x4 at about 4 s; first pull-up; sets 3x5.
- Push-up: wall 3x15; incline on a sturdy surface 3x12; knee 3x12; full 3x8; 3x15;
  diamond or decline 3x8.
- Dip: support hold feet down 3x20 s; bent-knee bench dips 3x12; support hold on bars 3x20 s;
  negatives 3x4; first dip; 3x5.
- Muscle-up: locked until 8 pull-ups and 8 dips; chest-to-bar pulls 3x4; low-bar transition 3x5;
  band muscle-up 3x3; negatives 3x2 with someone around; first muscle-up.
- Squat: sit to chair; bodyweight; pause squat; split squat; assisted single leg.
- Core: knee plank; plank 30 s; 60 s; hollow hold.
- Run: walk/run intervals (1 min run, 2 min walk, x6), longer runs and shorter walks, 20 min
  continuous, 5 km. Weekly running time rises gently (app rule: about 10% at most).
No bar: show the pull-up ladder as locked with the reason. Never suggest doors or furniture
that can tip as a bar.

## 7. Adapting after each session
Too easy: +1 rep a set (or +3 s). Just right: +1 rep on one exercise. Really hard: same reps,
one set less, more rest. Below target 2 sessions running: one step down, said kindly.
At most one new ladder step per ladder per week. 2+ weeks away: restart one step down at low volume.
Low-confidence camera counts never trigger a level up on their own.

## 8. Safety
Pain: stop that exercise, pause it for at least a week, tell a parent or adult, see a doctor if
sharp, swollen or lasting. Doctor limit ticked at setup: no plan until the user says they've
been cleared, and say why. No max-rep or max-weight tests, no weight or calorie targets, no
punishment or guilt for missed days. Teen limits stay on.

## 9. Local AI
Input: the finished plan as JSON. Output: short wording only. Validate: if it changes a number,
names an exercise not in the plan, or runs long, use the built-in template instead.

## 10. Tests (mock people; each needs automated assertions)
1 zero pull-ups with bar; 2 zero pull-ups no bar; 3 can't do a knee push-up; 4 already does
10 pull-ups; 5 school + tuition with one free evening; 6 no free time (offer 10 min, don't force);
7 missed 3 weeks; 8 reports pain mid-plan; 9 exam week; 10 runner only;
11 typed goals: typos, mixed languages, nonsense, weight goal, "50 pull-ups by Friday", pain words.
Assert: no session inside blocks, rest days exist, no back-to-back same muscles, equipment
respected, numbers within limits, one-step-per-week, saved timetable untouched until accepted.


## Update 6 Dec: no rules fallback for the AI
The coach needs the on-phone AI. If the AI fails, show "AI failed" with Fix and Retry, never a
rules-made answer. If a phone has no working model, the coach is hidden. This replaces earlier
"works without a model" and keyword-matching fallback lines. Safety limits and number validation
still apply to whatever the AI proposes: out-of-range output is rejected as a failure.
