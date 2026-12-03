# Tsuyoku 強く

Become stronger. An Android workout trainer, currently in early development.

## Planned
- [x] Camera-based push-up counter (on-device) and workout log
- [x] Pull-up counter, water tracker and widget
- [x] GPS run tracker (with a 3D map)
- [x] Trainer with plans and progressions
- [x] Muscle-up progressions and video review (muscle-up counter is beta)

All of these are built, but **only the push-up counter has been tried on a real phone**
(OnePlus Nord 5), and even its latest tuning hasn't been re-tested there yet. Everything else
has only been checked with unit tests and on the Android emulator. See
[PROGRESS.md](PROGRESS.md) for exactly what was tested and how to test each feature.

| Feature | Status |
| --- | --- |
| Push-up counter (side view) | Tested on a phone (earlier thresholds); retuned from that test |
| Pull-up counter (front view) | Unit-tested, emulator only. Not tried on a bar |
| Muscle-up counter | **Beta.** Unit-tested, emulator only |
| Muscle-up progression checklist | Emulator only |
| Workout history, saved sets | Emulator only |
| Set recording and replay | Emulator only; depends on the phone's camera |
| Water tracker | Emulator only |
| Water home screen widget | Not tested on a phone |
| Run tracker (GPS, foreground service) | Emulator with simulated GPS only. Not run outdoors |
| 3D map (MapLibre + OpenFreeMap) | Emulator only |
| Trainer | Unit-tested, emulator only |

## Privacy
Camera frames, workouts, recordings, runs and water data stay on the phone, in app-private
storage, with no account, backend, ads or analytics. The app has the INTERNET permission
**only so map tiles can be downloaded** from OpenFreeMap for the run map. ML Kit's usage-log
upload backend is removed from the manifest, so pose detection doesn't send anything either.

## Tech
Kotlin, Jetpack Compose, CameraX, ML Kit Pose Detection, MapLibre Native (OpenFreeMap tiles),
kotlinx.serialization (local JSON storage), Navigation Compose.

## Build and run
Requires JDK 17 and the Android SDK (platform 35).

```sh
./gradlew testDebugUnitTest   # unit tests: counters, run maths, trainer, storage
./gradlew installDebug        # install on a connected device
```

### Push-up counter
Prop the phone on the floor 1.5–2.5 m to your side so your whole body is in frame, side-on.
Straighten your arms to start. A rep counts only when the smoothed elbow angle goes from
≥ 140° down to ≤ 90° and back to ≥ 140°. Thresholds live in `PushUpConfig`.

### Map attribution
Map data © OpenStreetMap contributors, tiles © OpenMapTiles, hosted by OpenFreeMap.
