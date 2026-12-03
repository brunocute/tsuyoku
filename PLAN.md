# Tsuyoku build plan

I'm away for about an hour. Don't stop to ask questions: make sensible choices and note them in PROGRESS.md.

## Rules
- Read the README and existing code first. Don't break the push-up counter.
- Work in the order below. After each stage run `./gradlew testDebugUnitTest assembleDebug`, fix failures, then commit locally. Do NOT push.
- If one stage blocks you for more than about 10 minutes, keep the app building, note the problem and move on.
- No login, backend, ads, analytics, paid services or API keys. Camera processing stays on-device.
- Never commit secrets, keystores or local.properties. Don't touch anything outside this project.

## Stages
1. **App shell:** home screen, navigation, local storage and workout history. Push-up sessions get saved.
2. **Pull-up counter:** front view. A rep is arms extended, then head above the hands, then arms extended again. Reuse the counting logic and add unit tests.
3. **Water tracker:** daily goal, quick-add buttons, history and a home screen widget.
4. **Run tracker:** location permission handling, foreground service, time, distance, pace, pause/resume, GPS jitter filtering, saved runs, tests for the maths.
5. **3D map:** MapLibre Native for Android with the OpenFreeMap style `https://tiles.openfreemap.org/styles/liberty`. Tilted camera, 3D buildings, live route line, follow my location, keep attribution visible. This needs the INTERNET permission.
6. **Muscle-ups:** progression checklist, plus an automatic counter clearly labelled beta (hang below the bar, shoulders above the hands with arms extended, back to hang).
7. **Set recording:** record and replay sets, saved only on the phone. If the camera can't record and track at once, handle that gracefully.
8. **Trainer:** simple rule-based plans, progressions and rest days.
9. **Animations and polish:** screen transitions, rep count pop, progress rings, one consistent theme.

## When finishing
- Update the README honestly. Say which features are untested on a real phone, and replace the "no internet permission" line: camera and workout data stay on the phone, but map tiles are downloaded.
- Write PROGRESS.md: what works, what doesn't, and how to test each feature on my phone.
