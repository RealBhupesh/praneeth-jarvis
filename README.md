# <img src="docs/screenshots/launcher.png" width="48" height="48" alt="" align="center"> VISIONJAR

**Your routine. Your responsibilities. Your time.**

VISIONJAR is a native, offline-first Android planner. Set up the week once, check what’s happening now, and move unfinished work into real openings. Only mandatory activities count toward your routine score.

| Home | Reschedule | Plan my day |
| --- | --- | --- |
| ![Home with a circular routine gauge, current activity, water and personal time](docs/screenshots/03-home.png) | ![Free time around existing plans and protected personal time](docs/screenshots/06-postpone-slots.png) | ![Preview of three tasks scheduled with gaps](docs/screenshots/22-plan-tasks.png) |

## Try it

1. Choose [starter routines](docs/screenshots/02-onboarding-routines.png) or **Explore with sample data** during [onboarding](docs/screenshots/01-onboarding.png). Templates are editable. You can remove the demo in **Settings** and keep your own items.
2. Use **Schedule → Routines** to assign weekdays and repeat intervals. Choose a date on the daily timeline and tap the routine summary to mark a holiday or change which routines run that day. Dated routine edits keep earlier records intact.
3. Open **Tasks → Plan my day** to preview up to three tasks. Pick a date, adjust the time of day or the 10-minute gap, and confirm the preview. Unplaced work stays where it is.
4. Tap the time of an open item on [Home](docs/screenshots/04-home-timeline.png) or Schedule to reschedule it. Tap the title for details. You can also use the clock beside a task or open an activity and choose [**Postpone**](docs/screenshots/05-activity-sheet.png).
5. Try a [quick delay](docs/screenshots/26-timed-activity.png), tap the availability bar to choose a start in 15-minute steps, or choose an exact time. A move affects one occurrence. **Undo** restores the previous plan if the items are unchanged and their old times still fit.

| Schedule | Tasks | Insights |
| --- | --- | --- |
| ![Timeline with a week strip and completed routine activities](docs/screenshots/07-schedule-day.png) | ![Task views with priority and checklist progress](docs/screenshots/12-tasks.png) | ![Weekly routine completion, streaks and hydration](docs/screenshots/15-insights.png) |

[Browse the Android screenshots](docs/screenshots/), including the [startup screen](docs/screenshots/00-startup.png), [MY TIME](docs/screenshots/16-my-time.png), [water](docs/screenshots/23-water.png), the [routine editor](docs/screenshots/11-routine-editor.png), and [JARVIS](docs/screenshots/17-assistant-proposal.png).

## How time suggestions work

- **Find time** checks your VISIONJAR schedule, timed tasks, overnight plans and reserved MY TIME. Skipped activities release their time. Suggestions normally fall between 6 AM and 11 PM. Mandatory activities called Wake up, Sleep or Bedtime can narrow those hours.
- **Plan my day** considers priority, duration and available gaps. When a long task cannot fit, it looks for shorter work farther down the list. The preview rounds up to a quarter hour unless starting sooner fits more or higher-priority work. Once you choose tasks yourself, the preview uses your selection. A future date includes flexible tasks due on that date. Already scheduled future and in-progress tasks keep their places. When a day is full you can preview another date before making a change.
- [**Suggest free times**](docs/screenshots/24-editor-times.png) works inside a task or timed activity draft. Manual overlaps require a separate confirmation. The rescheduling screen [blocks new overlaps](docs/screenshots/25-quick-delay.png) and verifies availability again before saving.
- **MY TIME** is optional. Reserve a break, keep a list of ideas, or log something spontaneous. Water, leisure and personal tasks are tracked separately from routine completion.

## Repeating tasks

In [**Tasks → Upcoming**](docs/screenshots/27-upcoming-moves.png), a moved occurrence shows its original date alongside the next regular occurrence. Tap either title to edit just that occurrence. Switch on **Edit the whole series** to change the rule. Deleting the whole series removes unfinished occurrences, including moved ones, and keeps completed tasks in history.

## Ask JARVIS

Tap the waveform on Home. The built-in text assistant works on the device without an account or API key. Try these requests.

- “Plan my day on Monday.”
- “Find 45 minutes tomorrow afternoon.”
- “Add dentist on Friday at 2 PM for 45 minutes.”
- “Remind me in 20 minutes to call Sam for 10 minutes.”
- “Postpone gym by 30 minutes.”
- “Move gym from Monday to Wednesday at 7 PM.”
- “Move my unfinished tasks to tomorrow.”
- “How much water have I consumed?”
- “Show my weekly routine consistency.”

Use today, tomorrow, a weekday, a month and day, or an ISO date such as `2027-02-04`. A plain weekday includes today. “Next Friday” means the next Friday after today. For a repeating activity, name the starting day and destination to move one occurrence. Check the proposed date and time before confirming.

Moving unfinished tasks to tomorrow clears their scheduled times and custom reminders. Use **Plan my day** to assign new times. Optional speech recognition and spoken replies depend on Android’s voice services, which may use a network connection.

## Reminders and backups

- **Settings → Notifications** controls routine, task, deadline and water reminders. Allow notification permission on Android 13 or later. Use the notification actions to snooze, reschedule or log water. WorkManager delivery can be delayed by Android battery management.
- [**Settings → Backup & restore**](docs/screenshots/19-settings.png) exports a local JSON file. Store it somewhere private. Restoring replaces existing records after validation and confirmation. Back up before changing signing keys or removing the app.

## Build and install

Use JDK 17 or 21, Android SDK Platform 36, Build Tools 35.0.0 and Android SDK Platform Tools. Set `ANDROID_HOME` to the SDK directory or configure the SDK in Android Studio. The app runs on Android 8.0 (API 26) or later.

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

To install an update, sign it with the same key as the installed build. The repository contains no private signing keys.

## Verify

```bash
./gradlew testDebugUnitTest lintDebug assembleDebugAndroidTest
./gradlew connectedDebugAndroidTest
```

The JVM suite covers recurrence, overnight and daylight-saving changes, free slots, batch planning, reminders, backup validation and assistant commands. Android tests exercise the real activity, Compose controls, Room transactions, undo and schema migration. The instrumentation runner uses a separate database and settings file. The system notification test posts and removes three test reminders. It skips devices where notifications are disabled. Enable notification permission for VISIONJAR to include this check on Android 13 or later.

To capture the fixture screens and launcher artwork on one connected emulator, run the following from the project root.

```bash
./gradlew installDebug installDebugAndroidTest
adb shell am instrument -w -e screenshots true \
  -e class app.visionjar.ScreenJourneyTest,app.visionjar.LauncherTest \
  app.visionjar.test/app.visionjar.VisionTestRunner
mkdir -p docs/screenshots
adb exec-out run-as app.visionjar tar cf - -C cache/screens . | tar xf - -C docs/screenshots
adb exec-out run-as app.visionjar cat cache/launcher/icon.png > docs/screenshots/launcher.png
adb exec-out run-as app.visionjar cat cache/launcher/startup.png > docs/screenshots/00-startup.png
```

## Implementation

Kotlin, Jetpack Compose, Material 3, MVVM, Room, DataStore and WorkManager. [Planner](app/src/main/java/app/visionjar/model/Planner.kt) builds daily activities from routine versions and individual overrides. [Availability](app/src/main/java/app/visionjar/model/Availability.kt) finds openings and [DayPlan](app/src/main/java/app/visionjar/model/DayPlan.kt) fits small task groups. [Moves](app/src/main/java/app/visionjar/data/Moves.kt) verifies and applies changes inside a Room transaction.

The bundled Rajdhani typeface uses the [SIL Open Font License](app/src/main/assets/Rajdhani-OFL.txt).
