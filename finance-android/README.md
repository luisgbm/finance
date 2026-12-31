# Finance — Android app

A native Android version of [`finance-tauri`](../finance-tauri): accounts, categories, transactions,
transfers, scheduled transactions and six reports. It is **single-user and works offline**. There is
no login and no server of its own. The only thing it uses the internet for is looking up exchange rates.

| Concern | Choice |
|---|---|
| UI | Kotlin, Jetpack Compose, Material 3 (light and dark) |
| Architecture | MVVM: one `ViewModel` per screen exposing `StateFlow` |
| Database | Room on SQLite |
| Dependency injection | Hilt |
| Navigation | Navigation Compose with type-safe routes |
| Report options | DataStore |
| Exchange rates | [Frankfurter](https://frankfurter.dev) API v2 |

## Build and run

You need JDK 21 and an Android SDK with platform 37.0. Open this folder in Android Studio, or set
`sdk.dir` in `local.properties` (or `ANDROID_HOME`) and use the command line:

```bash
./gradlew installDebug          # build and install on a connected device or emulator
./gradlew testDebugUnitTest     # all tests; no device needed
./gradlew assembleRelease       # minified APK, unsigned
```

Runs on Android 8.0 (API 26) and later.

The Compose BOM is held at `2026.09.00` because later versions need SDK platform 37.1.

## Structure

```
app/src/main/java/com/luisgbm/finance/
├── domain/       models, money, repeat dates and report calculations (plain Kotlin)
├── data/
│   ├── local/       Room entities, DAOs and database
│   ├── remote/      exchange rate service
│   └── repository/  what the ViewModels use
├── di/           Hilt modules
└── ui/           a package per feature, each screen next to its ViewModel
```

Data flows one way: Room `Flow` → repository → `ViewModel` `StateFlow` → Compose.

- Money is stored as **integer cents**, and balances are computed, never stored.
- Transactions and transfers share one id sequence, so an id is unique across both.
- Home shows net worth, the sum of all balances, and accounts arranged in groups. The pencil opens an
  edit mode for dragging accounts and groups; the order also applies wherever accounts are listed.
- An account can have an opening balance. It counts towards balances and net worth, but isn't an entry, so
  it never shows up as income or an expense in reports.
- Every account has a currency, chosen from those added in **Settings → Currencies**. A transaction can be in
  another one: `value` is always in the account's currency, and `original_value`, `original_currency` and
  `exchange_rate` keep what was entered. A transfer between currencies also stores `destination_value`.
- The entry form fetches today's rate when currencies differ. The rate can be edited, or worked out from the
  final value; without a connection either can be typed in. Paying a schedule fetches the rate again.
- Net worth, groups and reports that mix currencies are converted to the **main currency** at the latest rates,
  which are fetched once a day and kept for offline use. Reports use those for past entries too.
- The service rounds small rates, so a rate below 1 is worked out from the opposite one.
- An account can be viewed as **Cleared**, **Pending** or **Forecast**, each adding to the one before:
  pending entries, then unpaid scheduled ones up to 30 days ahead (including overdue ones). Balances
  elsewhere and reports count cleared entries only.
- Accounts and schedules can be searched by text or amount (`>5`, `<100`, `=500`, `~1000`) and filtered by
  type. The account's balance shown above its list doesn't change with a search.
- Paying a schedule records the entry and moves the schedule on in a single database transaction.
- Tables, columns and text formats that finance-tauri also has match its own.
- Room exports its schema to `app/schemas`. Changing an entity needs a version bump and a migration.

## Differences from finance-tauri

- A transfer in an account's list names the account the money **went to**. finance-tauri shows the
  account you are already looking at.
- Forecasts work out each repeat from the schedule's first date, as paying does. A schedule on the
  31st therefore returns to the 31st after February instead of staying on the 29th.
- Transactions and transfers can be pending, and accounts have a forecast.
- An account's entries and the scheduled transactions can be searched and filtered.
- Accounts can be grouped and put in any order, and can have an opening balance.
- Accounts, transactions and transfers can be in different currencies.
- Deleting asks for confirmation.
- Selecting all accounts or categories in a report also covers ones created later.
- Amounts accept `,` or `.` as the decimal separator.
- After paying a schedule you return to the schedule list.
- The bar version of the category comparison is horizontal, and the pie groups everything after the
  seventh category under one "Other" color.

As in finance-tauri, editing a repeating schedule **restarts its payment count**.

## Export and import

**Settings → Export data** saves everything to a single SQLite file, wherever you choose. The file is
**not encrypted**. **Settings → Import data** checks a file, shows what it contains and, once you
confirm, replaces everything in the app. If anything in the file is unusable, nothing is changed.

Import also accepts finance-tauri's database, `%APPDATA%\com.luisgbm.finance\finance.db`. Close the
desktop app before copying it: while it runs, recent changes may still be in a separate file.

Accounts from a file made before there were currencies are in US dollars, which is how the apps show them. That
can be changed on each account.

Import reads a file's rows itself (`BackupFileReader`), so a new schema version must teach it to read
files from the older ones.

## Privacy

Looking up exchange rates sends `api.frankfurter.dev` the codes of the currencies involved, and no amounts or
other data. With a single currency nothing is ever sent.

Cloud backup is turned off so financial data stays on the device. Android's direct device-to-device
transfer still works (Android 12 and later). Uninstalling the app deletes its data, so export it first.

## Tests

Tests run on the JVM with Robolectric. They cover the calculations, the repositories against real
SQLite, and whole flows through the UI. The UI tests save screenshots to `app/build/screenshots`.
