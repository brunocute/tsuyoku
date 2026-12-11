# Tsuyoku 強く

Become stronger. An Android workout trainer, currently in early development.

## Planned
- [x] Camera-based push-up counter (on-device) and workout log
- [x] Pull-up counter, dead hang timer (beta) and widgets
- [x] GPS run tracker (with a 3D map)
- [x] Coach: reads your goal on the phone, plans each week around your free time, skill ladders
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
| Dead hang (camera timed, beta; hand timer) | Unit-tested, emulator only. Not tried on a bar |
| Coach (goal reading, week plans, ladders, feedback) | Unit-tested with the TRAINER.md mock people; emulator only |
| Streak with a weekly rest-day freeze, milestones | Unit-tested, emulator only |
| First counted set at the end of setup | Emulator only |
| Run tracker (GPS, foreground service) | Emulator with simulated GPS only. Not run outdoors |
| 3D map (MapLibre + OpenFreeMap) | Emulator only |
| Trainer | Unit-tested (including mock people: beginner, strong, tired, struggling, back after a break, under 18), emulator only |
| Local AI coach (LiteRT-LM, Gemma 4 E2B / Qwen3 0.6B) | Unit-tested; not run on a phone. Built-in messages when the phone can't run a model |
| Tsuyo (101 small acts, design/TSUYO.md) and easter eggs (design/EGGS.md) | Unit-tested, emulator only |

## Privacy

Everything stays on the phone: no account, no server, no backend, no ads, no analytics. Camera
frames, workouts, recordings, runs and step data are kept in app-private storage, and cloud
backup is off (`android:allowBackup="false"`), so a lost or replaced phone loses them. ML Kit's
usage-log upload backend is removed from the manifest, so pose detection sends nothing either.
The INTERNET permission is used only for:

- **Map tiles** from OpenFreeMap for the run map.
- **Weather** from Open-Meteo on Today, only after you tap "Show local weather" or pick a place.
  Your location is rounded to 2 decimal places (about 1 km) before it is sent, and the forecast
  is cached on the phone for 30 minutes.
- **An optional AI model** from Hugging Face, only when you tap Download.

Steps are read from Health Connect (step totals only, nothing is written) or this phone's step
sensor, and never leave the phone. The full policy is [PRIVACY.md](PRIVACY.md), also in the app
under Settings > Privacy.

**Before any public release:** India's DPDP rules for under-18s must be reviewed with an adult
(and ideally a lawyer). The app asks for age (minimum 13) and shows 13 to 17 year olds a note to
use it with a parent or guardian's OK, but a tickbox or note is not verified parental consent.

## Secrets

The source needs **no API keys**. Two optional, gitignored files hold the things that must not
be committed:

- `keystore.properties`: `storeFile`, `storePassword`, `keyAlias`, `keyPassword` for signing
  release builds with your upload key.
- `local.properties`: `reportEmail=` for the address bug reports are sent to. It is compiled into
  the APK, so use an address you are happy to make public.

Publishing on Google Play is covered in [docs/PLAY_LAUNCH.md](docs/PLAY_LAUNCH.md).

## Licence

Tsuyoku's own code is free software under the **GNU General Public License v3.0** (see
[LICENSE](LICENSE)). Copyright (C) 2026 Arya Kakani.

The app is **not** entirely open source: it also uses some proprietary libraries and services
(Google ML Kit pose detection and Google Play services). A draft section 7 additional permission for linking with them is in
[LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md). Every library and its licence is listed in
[THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) (also in the app under Settings > Licences).
The optional AI models (Gemma 4 E2B, Qwen3 0.6B) are Apache-2.0 and downloaded separately.

The **Tsuyoku name, the Tsuyo character and the app logo are not covered** by the GPL or the
additional permission; please don't use them for your own versions.

See [OWNERSHIP_AUDIT.md](OWNERSHIP_AUDIT.md) for what was checked.

## Tech
Kotlin, Jetpack Compose, CameraX, ML Kit Pose Detection, MapLibre Native (OpenFreeMap tiles),
kotlinx.serialization (local JSON storage), Navigation Compose, WorkManager, LiteRT-LM (optional
on-phone AI model, downloaded only when you ask).

Debug builds have a debug menu at the bottom of Settings' Tsuyo section: every Tsuyo act, the
gold lap, each easter egg, the badge show and the trainer on mock people. It is
not in release builds, and nothing it shows is saved.

## Build and run
Requires JDK 17 and the Android SDK (compiles against and targets platform 36; Gradle fetches
it on first build if it is missing).

```sh
./gradlew testDebugUnitTest   # unit tests: counters, run maths, trainer, storage
./gradlew installDebug        # install on a connected device
./gradlew bundleRelease       # the .aab for Google Play
```

### Push-up counter
Prop the phone on the floor 1.5–2.5 m to your side so your whole body is in frame, side-on.
Straighten your arms to start. A rep counts only when the smoothed elbow angle goes from
≥ 140° down to ≤ 90° and back to ≥ 140°. Thresholds live in `PushUpConfig`.

### Map attribution
Map data © OpenStreetMap contributors, tiles © OpenMapTiles, hosted by OpenFreeMap.
