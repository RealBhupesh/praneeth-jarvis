# VISIONJAR

**Your Routine. Your Responsibilities. Your Time.** Inspired by JARVIS. Designed for real life.

A native, offline-first Android personal command centre: create routines once, let JARVIS prepare every day's checklist, track consistency, manage tasks and water, and enjoy free time without pressure.

| Home | Timeline | Postpone | Routines | Insights | JARVIS |
|---|---|---|---|---|---|
| ![](docs/screenshots/03-home.png) | ![](docs/screenshots/07-schedule-day.png) | ![](docs/screenshots/06-postpone-slots.png) | ![](docs/screenshots/10-routines.png) | ![](docs/screenshots/15-insights.png) | ![](docs/screenshots/17-assistant-proposal.png) |

## Features

- **Dashboard**: greeting, live clock, completion ring, now / next, remaining activities, water, MY TIME, today's timeline and pending tasks.
- **Routines**: unlimited routines (templates: Office Day, Work From Home, Weekend, Rest Day, Custom). Daily, weekday, custom-day and every-N-weeks recurrence. Pause, delete, and "apply changes from" a date. Routines are versioned, so history never changes.
- **Daily tracking**: complete, skip or postpone each activity. Postponing suggests free slots and never overloads the day. Completion counts mandatory activities only.
- **Exceptions**: holidays, swapping routines for one day, and per-day edits that leave the routine untouched.
- **MY TIME**: reserved free time, ideas, optional logging. It never affects your score.
- **Tasks**: priority, deadline, time, reminder, subtasks/checklist, categories (plus custom ones), daily/weekly/monthly repeat, and linking to a routine. Views: Today, Upcoming, Pending, Overdue, Completed.
- **Water**: target, quick-add, custom amount, 14-day history. Resets at local midnight.
- **Calendar**: day timeline with overlap detection, plus week and month views.
- **JARVIS assistant**: offline natural-language commands with optional voice input and spoken replies. It always asks for confirmation before changing anything.
- **Notifications** (WorkManager): activity, task, deadline and water reminders with snooze. They survive reboot, time-zone changes and DST changes.
- **Insights**: daily, weekly and monthly completion, streaks, per-routine consistency, often-skipped/postponed items, water and MY TIME.
- **Settings**: backup to and restore from a JSON file (validated before anything is replaced). Sample data can be loaded and removed.

## Build

Requirements: JDK 17+ and the Android SDK (platform 36).

```bash
echo "sdk.dir=$ANDROID_HOME" > local.properties
```

```bash
./gradlew assembleDebug
```

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```

Or open the project in Android Studio and press Run.

## Tests

```bash
./gradlew testDebugUnitTest
```

This runs the planner, recurrence, alert, backup, assistant and template tests. It also runs `AppJourneyTest`, a Robolectric end-to-end run of the real app: onboarding, every tab, postponing, the assistant, settings and sample removal. Screenshots are saved to `app/build/screens/`. The instrumented database test in `androidTest` runs on a device with `./gradlew connectedDebugAndroidTest`.

## Architecture

Kotlin · Jetpack Compose · Material 3 · MVVM · Room · DataStore · WorkManager. Daily activities are *projected* from versioned routines plus stored overrides (`model/Planner.kt`). No midnight job is needed, and editing a routine never rewrites past records.
