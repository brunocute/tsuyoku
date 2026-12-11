# Launching Tsuyoku on Google Play

Written 11 December 2026 for version 2.3. Google changes these rules often: where this file and
Play Console disagree, Play Console is right.

**Plan:** Google Play first, iPhone later. Closed test in early 2027, public launch about
March 2027.

## Before anything else

- [ ] A parent (18+) opens the Play developer account (US$25, one time) and does the identity
  checks. They are the publisher of record.
- [ ] Review India's DPDP rules for under-18s with that adult (and ideally a lawyer). Parental
  consent duties apply from 13 May 2027. The on-phone design collects nothing, but have this
  confirmed rather than assumed.
- [ ] Try every feature on a real phone. Only the push-up counter has been, with older settings.
- [ ] Make a separate email address for the app. It appears on the store listing, and if you put
  it in `local.properties` as `reportEmail=` it is also readable inside the APK.
- [ ] Merge to `main` and check the GitHub repository is public, so the privacy policy opens at
  <https://github.com/brunocute/tsuyoku/blob/main/PRIVACY.md>.

## Signing and building

Make the upload key once, yourself. It will ask for a password; keep the password and a copy of
the file somewhere safe, outside this repository.

```powershell
keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
```

Create `keystore.properties` in the repository root (gitignored, as is `*.jks`):

```
storeFile=upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

Then build, and upload `app/build/outputs/bundle/release/app-release.aab`:

```powershell
.\gradlew bundleRelease
```

Accept Play App Signing when asked, so a lost upload key can be reset. Every upload needs a
higher `versionCode` in `app/build.gradle.kts`.

## Closed test

A new personal account needs **12 testers opted in for 14 days in a row** before it can apply
for production access; review then takes up to about a week.

1. Create a closed testing track and add testers by email address or Google Group.
2. Ask 15 to 20 people, so a few dropping out does not restart the wait.
3. Ask them to open the app several times over the two weeks and tell you what broke.
4. Keep notes of the feedback and what you changed: the production access form asks.

Invite to send:

> I made an Android workout app that counts push-ups with the phone camera. Google needs 12
> people to test it for 2 weeks before I can publish it. Could you install it from this link,
> try it a few times, and tell me anything that breaks or confuses you? Please stay opted in for
> the full 14 days. Your workouts stay on your phone.

## Store listing

**App name** (30 characters at most)

> Tsuyoku: Rep Counter & Coach

**Short description** (80 at most)

> Counts your push-ups with the camera and plans your week. No account needed.

**Full description**

> Prop your phone on the floor, get into position and start. Tsuyoku watches through the camera
> and counts each push-up, and only counts the ones that go deep enough.
>
> • Camera counting for push-ups and pull-ups, with muscle-ups and dead hangs in beta
> • Choose how strict the counting is
> • A coach that builds each week around your goal and your free time
> • Skill steps toward your first pull-up and muscle-up
> • A streak that forgives one rest day a week, personal bests and milestones
> • Walk and run tracking with a map
> • Step count from Health Connect or your phone's sensor
>
> No account, no ads. Your camera pictures, workouts, runs and steps stay on your phone. The
> internet is used only for map tiles, for weather when you ask for it, and for an optional AI
> model you can download.
>
> Tsuyoku is not medical advice. Ask a doctor before starting if you have a health condition or
> injury. For ages 13 and up.

Do not add "#1", "best", prices or comparisons with other apps.

**Screenshots** (phone, 1080×2400 or similar; no mascot, since the audience includes 13+ and
Google may otherwise treat the app as aimed at children):

1. Counting a push-up, with the rep ring and number
2. This week's plan
3. Progress with personal bests and milestones
4. A finished run on the map
5. The Today screen

Take them from a real phone. Also needed: a 512×512 icon and a 1024×500 feature graphic.

## App content forms

**Privacy policy:** the GitHub URL above. The same text is in the app under Settings > Privacy.

**Ads:** none. **App access:** everything works without a login. **Government or financial
features:** none.

**Target audience:** 13–15, 16–17 and 18+. Do not tick any under-13 group. Fill the content
rating questionnaire honestly (no violence, no user-to-user chat).

**Data safety.** Data that never leaves the phone is not "collected", so camera, workouts, steps,
routes, age and body measurements are not declared. The careful answer for what does leave:

| Question | Answer |
| --- | --- |
| Collects or shares data? | Yes |
| Approximate location | Collected, optional, for app functionality. Rounded to about 1 km for weather; map tiles show the area viewed |
| In-app search history | Collected, optional, for app functionality (a place name typed for weather) |
| Shared with others? | No (it is sent only on the user's own action, after the app says where it goes) |
| Encrypted in transit? | Yes |
| Can users ask for deletion? | The developer holds no data |

ML Kit normally sends usage metrics to Google. This app removes the part that uploads them (see
`AndroidManifest.xml`). Before declaring, watch the app's traffic once on a real phone with the
camera in use, and confirm nothing goes to Google.

**Health apps declaration:** category "Activity and fitness". For Health Connect `READ_STEPS`:

> Shows the user their daily step count and progress toward their own step goal, and counts it
> toward their activity streak. Read only, step totals only, kept on the phone and never sent
> anywhere.

**Foreground services** (each needs a short screen recording showing the user starting it):

| Type | Use | Record |
| --- | --- | --- |
| `location` | Tracking a walk or run the user started, with the screen off | Tap Start run, lock the phone, show the notification, finish |
| `dataSync` | Downloading the optional AI model after the user taps Download | Tap Download, leave the app, show the progress notification |

**Precise location declaration** (due by 27 January 2027): "Records the route and distance of a
walk or run the user starts. Approximate location or a one-time location button cannot trace a
route." The app does not ask for background location.

**Full-screen intent:** the app is not a calling or alarm app. It uses it only to show live run
stats over the lock screen, and from Android 14 the user has to allow it in system settings.
Answer the declaration that way. If Google objects, remove the permission: the notification
already shows the stats.

**Physical activity permission:** step counting from the phone sensor, and (only if turned on)
asking whether to start tracking a walk or run.

**AI content:** the optional on-phone model writes short coach messages, and each has a Report
button. Play's AI policy asks for reporting without leaving the app and is aimed at apps built
around a chatbot or generator, which this is not. Report opens your email app, so a reviewer
could still raise it.

## Technical checks for each release

- Target API 36 (required since 31 August 2026).
- 16 KB memory pages: check the App bundle explorer in Play Console after uploading.
- `.\gradlew testDebugUnitTest` passes.

## Telling people

- Short videos (15–40 s): show the payoff in the first two seconds, add subtitles. Ideas: the
  counter ticking up live; strict mode refusing a half push-up; "day 1 of my first pull-up".
- Build in public: one honest post a week about what changed and what broke.
- Put a demo GIF at the top of the README (record it on a real phone).
- Product Hunt on launch day. On Reddit, take part first and share rarely; read each community's
  rules. Skip paid ads for now.
- Show a parent every account and post, and keep your school, home area and routes out of videos.

## Things that would change the answers above

- **Money.** Open-Meteo's free weather service is for non-commercial use (under 10,000 calls a
  day). Donations, a paid version or ads would mean paying for it or removing weather, and would
  change the listing and Data safety.
- **Accounts, sync or analytics** would change Data safety, the privacy policy and the DPDP
  position. Cloud backup was removed in 2.3, so a new phone currently starts empty.
- **Other stores** (F-Droid, Indus Appstore) can come later. F-Droid does not accept ML Kit or
  Play services, so it would need a different pose detector.
