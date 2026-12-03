# Tsuyoku 強く

Become stronger. An Android workout trainer, currently in early development.

## Planned
- [ ] Camera-based push-up counter (on-device) and workout log
- [ ] Pull-up counter, water tracker and widget
- [ ] GPS run tracker
- [ ] Trainer with plans and progressions
- [ ] Muscle-up progressions and video review

## Tech
Kotlin, Jetpack Compose, CameraX, ML Kit Pose Detection

## Build and run
Requires JDK 17 and the Android SDK (platform 35).

```sh
./gradlew testDebugUnitTest   # rep-counting logic tests
./gradlew installDebug        # install on a connected device
```

### Push-up counter
Prop the phone on the floor 1.5–2.5 m to your side so your whole body is in frame, side-on.
Lock out your arms to start. A rep counts only when the smoothed elbow angle goes from
≥ 155° down to ≤ 90° and back to ≥ 155°. Thresholds live in `PushUpConfig`.
All processing is on-device; the app has no internet permission.
