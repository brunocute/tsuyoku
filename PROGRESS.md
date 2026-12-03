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
