# CycleStreak

**CycleStreak** is a 100% offline Android bankroll compounding & win-streak tracker built with **Kotlin**, **Jetpack Compose**, **Material Design 3**, and **Room SQLite** — supporting **Android 7.0 (API 24) through Android 16 (API 36+)** with instant dark launch and zero cloud/sign-in requirements.

---

## What's New (v1.2)

- **Schedule Auto Backups (Daily / Weekly Timer)**: New Settings card to schedule automatic offline backups (**Daily** or **Weekly** with weekday selector), pick a custom time + quick presets, choose format (**CSV + PDF**, **PDF Only**, or **CSV Only**), or run **Backup Now** anytime. Default path is **`MyFolder/AppBackups/CycleStreak/`** and is changeable via Android's folder picker with zero storage permissions (plus reboot-safe scheduling).
- **PDF Export with Dates, Mood, Tags & Notes + PDF Import**: Multi-page PDF reports now include each session's **Date** (with same-day session counters like `1/3`), projected **Finish Date**, and wrapped **Mood / Strategy Tags / Notes** sub-rows. Every exported PDF embeds an ISO-32000 backup so you can re-import either a **CSV** or **CycleStreak PDF** directly from Home or Settings.
- **Total Balance & Play + Target Breakdown**: Live **Total Balance** badge beside `Day X · CX - DX`, plus clear **`Play + Target = Session Total`** and **`Total Balance (After Win)`** readouts on Home, 365 Tracker, edit preview dialogs, and the Home Screen widget.
- **Session Journal, Tilt Guardrail & Daily Reminders**: Log mood, strategy tags, and notes with a **Journal** filter; stay disciplined with a configurable daily bust cooldown warning; and protect active streaks with offline daily **Streak Saver** notifications.
- **Non-Replacing Versioned Releases & Safer Updates**: GitHub Actions publishes every build under its own versioned tag (`CycleStreak-v1.2.<run>.apk`, strictly increasing `versionCode`), keeps all older releases intact, uses consistent signing (Secrets → `debug.keystore.base64` / `debug.keystore` → `actions/cache@v5`), and verifies every APK with `apksigner` and `aapt2`.

---

## Features

- **52-Week / 365-Day Compounding Engine**: Tracks steady daily percentage targets, play-balance allocation, live win streaks, and automatic final-day cycle catch-up targets.
- **Split Bust Recovery**: Optional recovery mode (default 7 days, configurable 2–30 days) that evenly divides any busted session's loss across the next N days so recovery stays calm and stress-free.
- **Editable Bankroll, Play % & Target %**: Tap directly on your Bankroll, Play %, or Target % on Home (or edit in Settings) using a unified dark floating dialog with quick presets and live plan impact previews.
- **Smart Schedule & Multi-Session Same-Day Dates**:
  - Set a Starting Date to compute scheduled dates for every session and cycle.
  - Record custom Completion Dates per session and play multiple sessions in a single day (`#1/3`, `#2/3`, `#3/3`) — automatically showing today's completed count and pulling upcoming session dates and your projected finish date forward.
- **Session Journal (Notes, Mood & Strategy Tags)**:
  - Log your **Mood** (`Calm`, `Focused`, `Confident`, `Tired`, `Rushed`, `Tilted`), **Strategy & Execution Tags** (`Disciplined`, `A+ Setup`, `Steady Plan`, `Recovery`, `Overplayed`, `Chased Loss`, `FOMO`, `High Volatility`), and optional notes per session.
  - Review journaled sessions quickly with the **Journal** filter chip in the 365 Tracker, with full round-trip support in CSV exports/imports.
- **Tilt Guardrail (Daily Bust Cooldown)**:
  - Set a configurable daily bust limit (`1–4 Busts/day`, default `2`) in Settings.
  - Displays a cooldown warning banner on Home and prompts a **Take a Break / Log Anyway** confirmation dialog before logging another session once the daily bust limit is reached.
- **Daily Reminder & Streak Saver Alerts**:
  - 100% offline daily notifications at your chosen time (with custom time picker & quick presets), automatic reboot rescheduling, and a **Send Test Alert** button.
  - Automatically skips reminders if you already logged a session today, and highlights active win streaks with priority **Streak Saver** alerts.
- **Android Home Screen Widget**:
  - Resizable dark-themed widget showing your live bankroll, net profit %, win streak, sessions remaining, today's completed count, and next Play/Target — updating automatically whenever you log sessions or edit your plan.
- **Direct Built-In PDF Reader & Offline CSV / PDF Import & Export**:
  - Import CycleStreak **CSV** or **PDF report** backups (restoring plan settings, dates, mood, tags, and notes), or Google Sheets / Excel tracker CSVs.
  - Export 365-Day Tracker CSV, 52-Week Cycle Plan CSV, and multi-page PDF performance reports featuring **session dates**, same-day counters, **mood**, **strategy tags**, **notes**, growth charts, and an embedded ISO-32000 backup for one-tap re-import.
  - Tap **Export PDF** on Home or **Read PDF** in Settings to open the built-in offline **PDF Report Reader** directly with page navigation, zoom, save, and share.
- **Schedule Auto Backups (Daily / Weekly Timer)**:
  - Set an automatic **Daily** or **Weekly** (with weekday selector) backup timer in Settings — default location is **`MyFolder/AppBackups/CycleStreak/`** and changeable anytime using Android's folder picker (zero storage permissions).
  - Choose **CSV + PDF**, **PDF Only**, or **CSV Only** format, run **Backup Now**, and rely on reboot-safe offline scheduling.
- **Fast Launch & Future-Proof Compatibility**:
  - Dark-themed zero-flash launch (`values-v31` SplashScreen + pre-31 window background), WAL-mode Room SQLite, background Flow calculation, Predictive Back, Edge-to-Edge, adaptive Navigation Rail for tablets/foldables, and zero storage permissions (Storage Access Framework).

---

## Tech Stack

- **Language**: Kotlin
- **UI**: Jetpack Compose + Material Design 3
- **Architecture**: MVVM (`ViewModel` + `StateFlow`) + pure domain `CompoundingEngine`
- **Local Persistence**: Room Database (SQLite WAL mode, safe versioned migrations)
- **Home Screen Widget**: Native `AppWidgetProvider` + `RemoteViews` (API 24–36+)
- **Offline Alerts**: `AlarmManager` (`setAndAllowWhileIdle`) + `NotificationCompat` + `BOOT_COMPLETED` rescheduler
- **PDF & CSV**: Android native `PdfDocument`, `PdfRenderer`, and Storage Access Framework

---

## Building & Releasing the APK

### Build Locally

```bash
./gradlew :app:assembleRelease
```

The compiled APK is generated at:
`app/build/outputs/apk/release/`

### Run Unit Tests

```bash
./gradlew :app:testDebugUnitTest
```

### Automated GitHub Release APK

This repository includes `.github/workflows/build-release-apk.yml` (using Node 24 actions and JDK 21):

- **Every push to `main` / `master`** (or manual run from the **Actions** tab) automatically builds a **new versioned APK** (`CycleStreak-v1.2.<run>.apk` with strictly increasing `versionCode`), verifies APK signatures & manifest with `apksigner` / `aapt2`, uploads it as an artifact, and publishes a **separate GitHub Release** — keeping all previous releases intact and downloadable.
- **In-Place Updates**: The workflow checks signing keys in order — (1) `KEYSTORE_BASE64` / `STORE_PASSWORD` / `KEY_PASSWORD` GitHub Secrets, (2) `debug.keystore.base64` or `debug.keystore` in the repo root, or (3) a reusable signing key cached via `actions/cache@v5` — so new APKs build cleanly and update over existing installations without package conflicts or data loss.
- **Pushing a version tag** (e.g. `git tag v1.2.0 && git push origin v1.2.0`) publishes a tagged **GitHub Release** with `CycleStreak-v1.2.0.apk` attached.

---

## Author

App built by **@ManishKRay** with ❤️

- GitHub: [https://github.com/ManishKRay](https://github.com/ManishKRay)
- Instagram: [https://instagram.com/imanishkray](https://instagram.com/imanishkray)
- Facebook: [https://facebook.com/imanishkray](https://facebook.com/imanishkray)
