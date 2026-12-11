# Tsuyoku privacy policy

Last updated 11 December 2026.

**Short version: your workout data stays on your phone.** Tsuyoku has no accounts, no ads, no
analytics and no server of its own. The developer never receives your data.

## What stays on your phone
All of this is kept in the app's private storage and is never uploaded:
- **Camera.** Frames are read on the phone to count reps and then thrown away. A set is saved as
  video only if you press Record, and the video stays in the app.
- **Microphone.** Used only for voice commands, only if you turn them on, with Android's
  on-device speech recogniser. No audio is saved.
- **Workouts, goals, coach plans, timetable, badges and settings.**
- **Walks and runs**, including GPS routes.
- **Steps**, read from Health Connect (step totals only; nothing is written to it) or from this
  phone's step sensor.
- **Age, height, weight and sex**, if you give them, for calorie estimates and age limits.
- **Optional usage log.** Off unless you say yes, and even then it is only a file on this phone.
  Nothing sends it anywhere.

## When something leaves your phone
The app uses the internet only for these:

| When | What is sent | To |
| --- | --- | --- |
| You tap "Show local weather" or pick a place | Your location rounded to about 1 km, or the place name you type | [Open-Meteo](https://open-meteo.com/en/terms) |
| You open a map for a walk or run | Which map tiles are needed, which shows roughly the area you are looking at | [OpenFreeMap](https://openfreemap.org/) |
| A walk or run is saved | The same map tiles for the area it covered, to lay your route onto roads and paths | [OpenFreeMap](https://openfreemap.org/) |
| You tap Download for the on-phone AI | An ordinary file download; none of your data | [Hugging Face](https://huggingface.co/privacy) |

Like any website, these services see your phone's IP address when it connects.

Anything else leaves only when you share it yourself: a share card, an exported GPS log, or a
report about an AI message sent through your own email or share app.

## Permissions
- **Camera:** counting reps.
- **Location:** tracking walks and runs, and local weather. Walk and run tracking keeps going with
  the screen off only while a run you started is recording.
- **Physical activity:** counting steps with this phone's sensor, and (if you turn it on) asking
  whether to start tracking when you seem to be walking or running.
- **Microphone:** voice commands, if turned on.
- **Notifications:** reminders you turn on, and the run in progress.

Each can be refused or withdrawn in Android settings; the rest of the app keeps working.

## Keeping and deleting
Your data stays until you delete it. Android's cloud backup is turned off for this app. You can
delete single sets and runs in the app, goal data in Settings, or everything by clearing the app's
storage or uninstalling it.

## Age
Tsuyoku is for people aged 13 and over. If you are under 18, use it with a parent or guardian's
OK. Under 18, weather is off until you switch it on and there are no calorie or weight targets.
Because nothing is collected by the developer, there is no profile of you anywhere but your phone.

## Health
Tsuyoku is not medical advice. Ask a doctor before starting if you have a health condition or an
injury.

## Changes and contact
Changes are published at <https://github.com/brunocute/tsuyoku/blob/main/PRIVACY.md> with a new
date. Questions: [open an issue](https://github.com/brunocute/tsuyoku/issues) or use the contact
email on the app's store listing.
