# Finance

A personal money manager for Android. It works offline, has no login, and keeps all data on your device.

## Features

- **Accounts** with an opening balance, arranged by dragging them into groups that can be
  collapsed, and your net worth at the top
- **Transactions and transfers**, which can be marked as pending until they clear
- **Three views of each account**: cleared, pending, and a forecast of the next 30 days
- **Scheduled transactions and transfers**, once or repeating, with a badge when payments are due and the
  total expenses of the next 30 days, or up to a year
- **Multiple currencies**, with daily exchange rates and totals in your main currency
- **Search** by text or amount (`>5`, `<100`, `=500`, `~1000`), and filter by type
- **Six reports**, historical or forecast: cashflow, expense and income categories compared, each over time,
  and statistics
- **Export and import** of everything as a single file
- **Light and dark themes**, following the device or chosen in Settings

## Build and run

You need:

- JDK 21
- Android SDK with platform 37.0
- A device or emulator with Android 8.0 (API 26) or later

Open this folder in Android Studio and run the `app` configuration, or use the command line. For that, set
`ANDROID_HOME`, or create `local.properties` with the path to the SDK:

```properties
sdk.dir=C\:\\Users\\you\\AppData\\Local\\Android\\Sdk
```

Then run Gradle through the wrapper (`.\gradlew` in PowerShell):

```bash
./gradlew installDebug          # build and install on a connected device
./gradlew assembleDebug         # only build: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest     # all tests; no device needed
```

### Release build

```bash
./gradlew assembleRelease       # app/build/outputs/apk/release/app-release-unsigned.apk
```

The release APK is minified but **unsigned**, so it can't be installed as it is. To get a signed one, use
**Build → Generate Signed App Bundle or APK** in Android Studio.

Android only updates an app with one signed by the same key. Going from a debug build to a release build means
uninstalling first, which **deletes the app's data**, so export it beforehand.

### Dependencies

Versions are in `gradle/libs.versions.toml`. The Compose BOM is held at `2026.09.00` because later versions
need SDK platform 37.1.

## Your data

- **Settings → Export data** saves everything to a file, which is **not encrypted**.
- **Settings → Import data** replaces everything in the app with a file's contents, after asking.
- Cloud backup is off. Uninstalling the app deletes its data, so export it first.
- Exchange rates come from [Frankfurter](https://frankfurter.dev), which is only told which currencies you use.
  With a single currency nothing is ever sent.

## Technology

Kotlin, Jetpack Compose with Material 3, Room on SQLite, Hilt, Navigation Compose and DataStore.

## Documentation

- [Architecture](docs/architecture.md): layers, database, navigation, and how to change the schema
- [Business logic](docs/business-logic.md): balances, schedules, currencies and reports

## History

This repository used to contain a web app (Rust and React) and a desktop prototype (Tauri). The last commit
with them is `6ff3f2b`. Import still accepts the desktop app's database.
