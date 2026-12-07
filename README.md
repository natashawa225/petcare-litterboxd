# Litterboxd

Litterboxd is an Android app for everyday cat care. One owner can keep several cats. For each cat the app records a short daily health check-in, care tasks with reminders, a feeding schedule, weight and a photo diary. It reads the check-ins back as patterns, such as "drinking more than usual this week", with the possible reasons and a link to a published vet source. Everything is stored on the phone. There is no account, no login and no server.

Litterboxd does not diagnose. Alerts and tips are general guidance and always point the owner to a vet.

## Tech stack

| | |
|---|---|
| Language | Java 17 |
| UI | XML layouts, 21 Activities, Material Components (`BottomSheetDialog`, `MaterialButton`, `TextInputLayout`) |
| Storage | SQLite via `SQLiteOpenHelper` (schema v7, foreign keys with `ON DELETE CASCADE`), `SharedPreferences` for settings, app-private files for photos |
| Threads | A small `AppExecutors` class (one disk thread, main-thread handler). No coroutines or RxJava |
| Reminders | `AlarmManager` alarms (exact when the permission allows, inexact otherwise) and notifications, rescheduled after a restart, time change or app update |
| Images | Glide 4.16 (the only third-party runtime library) |
| Network | `HttpURLConnection` to the AMap (Gaode) Web Service API for the nearby-vets search. All other features work offline |
| Build | Gradle (Kotlin DSL), Android Gradle Plugin 8.1, compile/target SDK 33, min SDK 26 |
| Tests | JUnit 4 unit tests and AndroidX instrumented tests |

## Prerequisites

- Android Studio or the command-line Android SDK with platform 33
- JDK 17
- An emulator or device on Android 8.0 (API 26) or later. The nearby-vets search needs internet access and a location in mainland China

## Setup

1. Clone the repository and open the project folder in Android Studio, or use the Gradle wrapper from a terminal.
2. **AMap key (only for the nearby-vets search).** The build reads `AMAP_KEY` from the first place it finds it, in this order:
   1. a Gradle property, `-PAMAP_KEY=...`
   2. `local.properties` (not committed)
   3. `amap.properties` in the project root

   To use your own key, add this line to `local.properties`:

   ```properties
   AMAP_KEY=your-amap-web-service-key
   ```

   Without a key the rest of the app still works; the vet search then shows its error state.
3. Build and install:

   ```bash
   ./gradlew installDebug
   ```

## Running the app for the first time

1. **Welcome**, then **Get started**.
2. **Step 1:** enter your name. It is shown on Home ("Hi, …!").
3. **Step 2:** add a cat. Name is required. Weight must be between 0.5 and 15 kg. Age can be a birthday or an approximate age in years and months.
4. **Step 3:** feeding schedule. Choose 1 to 6 meals a day and a time and portion for each. Each meal becomes a care task with a reminder.
5. Allow notifications when asked (Android 13+) if you want reminders.

## Sample data

**Profile → Load sample cats** adds three demo cats with about a month of history, so alerts, the recap and the diary have something to show:

| Cat | Scenario |
|---|---|
| **Biscuit** | Drinking more and more litter visits over the last week, low energy, gradual weight loss. Opens on Health alerts |
| **Pip** | A healthy, settled cat. Logs are normal, so no alerts |
| **Mochi** | Straining in the litter box today, an urgent pattern |

Sample history is dated back from the day you press the button, because alerts and the recap look back from today. If you open the app on a later day, pressing **Load sample cats** again offers to **refresh** the sample cats. This replaces only the sample cats, never your own.

Sample cats are tracked by the ids recorded when they were added. If one of your own cats already has a sample name, such as "Mochi", it is left alone and that sample is skipped.

## Features

- **Home:** greeting, cat switcher, today's check-in summary, health alert count, today's care tasks with tick-off, and a personalised "Reading Corner" based on recent logs. Tap one or both cats in the header to "pet" them.
- **Daily check-in:** appetite, water, litter, energy and mood, with an "All normal" shortcut. Some follow-up questions appear only when recent logs call for them, for example "Is Biscuit also peeing more than usual?". The question tree lives in `res/raw/checkin_tree.json`.
- **Health log calendar:** month view of logged days. Tap a past day to see or update it; future days can't be logged.
- **Health alerts:** rules from `res/raw/health_rules.json` compare the last few days with the cat's own earlier logs. Each alert lists possible reasons and a cited source, and can be dismissed. An urgent pattern recommends contacting a vet.
- **Nearby vets:** one tap uses your location once (not saved) to find three clinics via AMap, sorted by distance and with phone numbers and directions.
- **Health recap (cat profile):** 7-day and 30-day views showing days logged, streak, and how often each area was normal compared with the period before. Tap a row for its signal history.
- **Weight:** add a weigh-in with an optional note and date, see the chart and the change over 4 weeks (with a vet-sourced note when the loss is significant), and delete entries.
- **Feeding schedule:** meals per day with times and portions. If the number of meals is unusual for the cat's age, a soft note appears; it never blocks saving. **Feeding schedule tips** opens short, sourced guidance (VCA, Cornell, Hill's, PetSafe).
- **Care tasks:** daily, monthly or one-off tasks with optional reminders, plus ones generated from the feeding schedule. Tick off, edit or delete.
- **Diary:** memories and milestones with photo, caption, date and tags, a photo album, and filters.
- **Profile:** owner name and avatar, manage cats (add, edit, delete), notification toggle and sample data.

## Project structure

```
app/src/main/java/com/litterboxd/app/
├── checkin/     Check-in decision tree, sessions, follow-up triggers
├── data/        SQLite helper, DAOs, models, AppPrefs, sample data, file storage
├── health/      Health rules, alerts, recap, weight trend, article lookup
├── location/    AMap vet search and directions, location helper
├── reminders/   Alarm scheduling, notification receivers, boot receiver
├── ui/          Activities by area: auth, onboarding, home, checkin, health,
│                profile, tasks, diary, nav, splash
└── util/        Age, dates, validation, feeding guidance, form errors, executors
app/src/main/res/raw/   checkin_tree.json, health_rules.json, cat_care_articles.json,
                        sample photos and the pet-the-cat videos
```

## Testing

```bash
./gradlew testDebugUnitTest          # unit tests (JVM)
./gradlew connectedDebugAndroidTest  # instrumented tests (needs a running emulator/device)
./gradlew lintDebug
```

Latest results (7 December 2026, Pixel 6 emulator, API 33):

- Unit tests: **173 passed, 0 failed**, in 22 classes.
- Instrumented tests: **21 passed, 0 failed**.
- Lint: **0 errors**, 33 warnings.

The instrumented tests run against the app's own database on the device. They load the sample cats, refresh them, and add and remove a throwaway cat. Run them on a test emulator, not on a phone with real data.

A step-by-step manual checklist is in [`MANUAL_TEST_CHECKLIST.md`](MANUAL_TEST_CHECKLIST.md).

## Privacy

- All data stays on the device in the app's private storage. There are no accounts and no analytics.
- Location is requested only when you tap **Find nearby vets**. It is sent once to AMap for that search and not stored.
- Android backup is enabled (`allowBackup="true"`), so the app's data may be included in the user's own device backup.

## Known limitations

- The nearby-vets search uses AMap and returns results only in mainland China.
- There are no vaccination or medication records.
- Data is not synced between devices, and there is no export.
- Health alerts are pattern hints from the owner's own logs, not a diagnosis.
