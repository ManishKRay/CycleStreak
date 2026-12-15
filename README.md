# CycleStreak

**CycleStreak** is a 100% offline Android bankroll compounding & win-streak tracker built with **Kotlin**, **Jetpack Compose**, **Material Design 3**, and **Room SQLite**.

---

## Features

- **52-Week / 365-Day Compounding Engine**: Tracks steady daily percentage targets, play-balance allocation, and automatic final-day cycle catch-up targets.
- **Split Bust Recovery**: Optional recovery mode (default 7 days, configurable 2–30 days) that evenly divides any busted session's loss across the next N days so recovery stays stress-free.
- **Editable Bankroll, Play % & Target %**: Edit live or starting bankroll, play %, target %, cycle length, total days, and currency symbol anytime directly from Home or Settings.
- **Schedule & Session Dates**: Set a Starting Date to compute scheduled dates for every day and cycle, enable per-session Completion Dates, and track remaining sessions for both the active cycle and full challenge.
- **100% Offline Storage**: Stored locally on-device with Room SQLite — no sign-in or internet connection required.
- **Offline CSV Import / Export & PDF Reports**:
  - Import CycleStreak CSV backups or Google Sheets / Excel tracker CSVs.
  - Export 365-Day Tracker CSV, 52-Week Cycle Plan CSV, and multi-page PDF performance reports with growth charts.
  - Built-in offline **PDF Report Reader** under **Settings** with page navigation, zoom, save, and share.

---

## Tech Stack

- **Language**: Kotlin
- **UI**: Jetpack Compose + Material 3
- **Architecture**: MVVM (`ViewModel` + `StateFlow`) + pure domain `CompoundingEngine`
- **Local Persistence**: Room Database (SQLite)
- **PDF & CSV**: Android native `PdfDocument`, `PdfRenderer`, and Storage Access Framework (zero storage permissions required)

---

## Building the Release APK

```bash
./gradlew :app:assembleRelease
```

The compiled APK will be generated at:
`app/build/outputs/apk/release/`

To run unit tests:

```bash
./gradlew :app:testDebugUnitTest
```

---

## Author

App built by **@ManishKRay** with ❤️

- GitHub: [https://github.com/ManishKRay](https://github.com/ManishKRay)
- Instagram: [https://instagram.com/imanishkray](https://instagram.com/imanishkray)
- Facebook: [https://facebook.com/imanishkray](https://facebook.com/imanishkray)
