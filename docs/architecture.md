# Architecture

Finance is a single-module, single-activity Android app. All data lives in a SQLite database on the
device. The only network call looks up exchange rates.

For what the app calculates and why, see [business-logic.md](business-logic.md).

## Layers

```
app/src/main/java/com/luisgbm/finance/
├── FinanceApplication.kt, MainActivity.kt   entry points
├── domain/              models and calculations
│   ├── model/             accounts, entries, schedules, drafts
│   └── report/            report options, date ranges, aggregations
├── data/
│   ├── local/             Room entities, DAOs, database, migrations, backup file reader
│   ├── remote/            exchange rate service
│   └── repository/        the only part of data/ that the UI normally uses
├── di/                  Hilt modules
└── ui/                  a package per feature, each screen next to its ViewModel
    ├── navigation/        routes, tabs, app-wide ViewModel
    ├── components/        shared fields, layout, search bar, form submission
    └── theme/             light and dark colors, including income, expense and chart colors
```

- **`domain`** holds the rules. It has no database, network or Compose code, so its tests are fast and
  need no setup. Its only Android dependency is the `@Keep` annotation.
- **`data`** stores and fetches. Entities and DAOs stay inside it; repositories expose domain models.
  The exception is `DatabaseContents`, the contents of a backup file, which the Settings screen holds
  while the user confirms an import.
- **`ui`** has one `ViewModel` per screen. ViewModels take repositories, never DAOs.

## Data flow

```
Room Flow ──> repository ──> ViewModel (StateFlow) ──> Compose screen
    ^                                                        │
    └──────── repository suspend function <── ViewModel <────┘ user action
```

Screens never update their own copy of stored data. They write to the database, and Room's `Flow`s emit
the new state to every screen that shows it.

Reports are the exception: `ReportRepository.build` takes a snapshot each time the result screen is shown.

`TimeTicker` emits the current time every minute. Combining it with the data keeps due badges, forecasts
and the "Today" heading right while the app stays open.

## Domain

| File | Responsibility |
|---|---|
| `model/Models.kt` | Domain models. `Movement` is what an entry moves (transaction or transfer); `EntryDraft` is an entry about to be saved, scheduled or paid |
| `Money.kt` | Parsing and formatting amounts |
| `Currencies.kt` | Supported currencies, conversion, totals across currencies, rate parsing |
| `AccountArrangement.kt` | Groups, account order, net worth |
| `AccountLedger.kt` | The Cleared, Pending and Forecast views of an account |
| `EntryFilter.kt` | Search and type filter |
| `ThemeMode.kt` | Dark, light or system theme |
| `UpcomingPeriod.kt` | How far ahead the Schedule tab's title looks |
| `ScheduleCalculator.kt` | Dates of repeating schedules, and the total of upcoming expenses |
| `report/DateRanges.kt` | Turns periods into date ranges and ranges into chart buckets |
| `report/ReportCalculator.kt` | Aggregations behind every report |
| `report/ReportOptions.kt` | Report kinds and their options |

## Data

### Repositories

| Repository | Responsibility |
|---|---|
| `AccountRepository` | Accounts with computed balances, groups, order |
| `CategoryRepository` | Categories |
| `CurrencyRepository` | The user's currencies, today's rate, daily refresh of stored rates |
| `LedgerRepository` | Recorded transactions and transfers |
| `ScheduleRepository` | Schedules, and paying or skipping them |
| `ReportRepository` | Loads what a report needs, converts it to one currency and runs the calculation |
| `ReportOptionsRepository` | Each report's last options, as JSON in DataStore |
| `SettingsRepository` | The chosen theme and period of upcoming expenses, in the same DataStore |
| `CollapsedGroupsRepository` | Which groups are collapsed on the home screen, in the same DataStore |
| `BackupRepository` | Export and import |

### Database

The file is `finance.db`, currently at schema version 5.

| Table | Contents | When its parent is deleted |
|---|---|---|
| `currencies` | Currencies the user added, one of them main, with their last known rate per US dollar | |
| `account_groups` | Name and position | |
| `accounts` | Name, currency, opening balance, position, `group_id` | Group: `group_id` becomes null |
| `categories` | Name and type (`categorytype`) | |
| `transactions` | Value, description, date, account, category, pending, original amount and rate | Account or category: deleted |
| `transfers` | Value, description, date, both accounts, pending, `destination_value` and rate | Either account: deleted |
| `scheduled_transactions` | A planned transaction or transfer (`kind`), repeat settings, progress, next date | Account or category: deleted |
| `seq_tx_tr` | Source of ids for both `transactions` and `transfers` | |

Conventions:

- **Money** is `INTEGER` cents.
- **Dates** are local `yyyy-MM-dd HH:mm:ss` text, which also sorts chronologically. There is no time zone.
- **Enums** are lower snake_case text, such as `transfer` or `months`.
- **Balances are never stored.** `AccountDao.observeAll` computes them.
- **Ids are shared** by transactions and transfers, so lists that mix them can use the id as a key.

`LedgerDao.observeEntries` is the central query. It combines transactions with both ends of every transfer,
so a transfer appears once per account it touches.

Operations that must not half-finish run in one database transaction: creating an entry, paying a schedule,
reordering accounts and importing.

### Changing the schema

1. Change the entity and raise `FinanceDatabase.VERSION`.
2. Add an `AutoMigration`, or a manual `Migration` if Room would rebuild a table that others refer to
   (see `GROUPS`, from version 2 to 3).
3. Build. Room writes the new schema to `app/schemas`, which must be committed.
4. Teach `BackupFileReader` to read files that lack the new columns or tables, and add any new table to
   `BackupDao` and `DatabaseContents`.

`BackupTest` upgrades and imports a database of every older version, using the schemas in `app/schemas`.

### Export and import

**Export** writes the data to a fresh SQLite file through Room, then copies that file to the place the user
chose. Copying the live database could miss recent changes, which SQLite keeps in a separate log.

**Import** has two steps:

1. `BackupRepository.read` copies the file to the cache and `BackupFileReader` reads and checks every row.
   It doesn't open the file with Room, because older files and those of the former desktop app differ in
   which columns exist and may be null.
2. After the user confirms, `BackupDao.replaceAll` swaps the contents in one transaction. If a constraint
   fails, nothing changes.

Import then clears the saved report options and collapsed groups, which refer to ids that were replaced, and restarts navigation
so that no open screen can save over an unrelated entry. The theme and the
period of upcoming expenses are kept.

`app/src/test/resources/desktop-schema.sql` is the desktop app's schema, kept to test that its files
can still be imported.

### Exchange rates

`ExchangeRates` is the interface and `FrankfurterRates` calls `https://api.frankfurter.dev/v2/rates` with a
10 second timeout. There are two uses:

- **Entry forms** ask for today's rate when two currencies are involved. The rate is saved with the entry.
- **Totals** use the rates stored in `currencies`. `FinanceAppViewModel.keepRatesFresh` runs while the app is
  visible and refreshes them once a day, trying again every minute after a failure.

## UI

### Navigation

There are four tabs, each with its own back stack that is kept when switching. Routes are serializable
classes in `Routes.kt`.

| Tab | Screens |
|---|---|
| Home | Accounts, account form, group form, an account's entries, entry form |
| Schedule | Schedules, schedule form, pay form |
| Reports | Report list, options, account or category selection, result |
| Settings | Categories, category form, currencies, add currency, theme, upcoming expenses, export, import |

### Forms

- `SubmitViewModel` is the base of forms. It runs one write at a time and reports
  `IDLE`, `WORKING`, `FAILED` or `DONE`. `SubmitEffects` closes the screen or shows the error.
- `EntryForm` holds the raw text of the entry form, with its validation, exchange calculations and conversion to
  an `EntryDraft`. It is a plain class that can be tested without a screen.
- `EntryFormViewModel` wraps it. Its subclasses for entries, schedules and payments only say what to load and
  what saving does, and all three share `EntryFormScreen`.

Search text, filters and the chosen account view are in `SavedStateHandle`, so they survive the process being
killed.

### Charts

Charts are drawn with Compose in `ui/reports/Charts.kt`, without a library.

## Dependency injection

| Module | Provides |
|---|---|
| `StorageModule` | Database, DataStore and `Clock` |
| `NetworkModule` | `ExchangeRates` |
| `DaoModule` | DAOs |

Anything that needs the current time takes the injected `Clock`, so tests can fix it. UI tests replace
`StorageModule` and `NetworkModule` with an in-memory database, a fixed clock and fake rates.

## Tests

All tests are in `app/src/test` and run on the JVM; those that need Android use Robolectric.

| Tests | Cover |
|---|---|
| `domain/` | Calculations, parsing, filters and dates |
| `data/RepositoryTest` | Repositories against real SQLite |
| `data/BackupTest` | Export, import, migrations and damaged files |
| `ui/EntryFormTest` | Form validation and exchange calculations |
| `ui/FinanceAppTest` | Whole flows through the UI; saves screenshots to `app/build/screenshots` |

## Privacy

- The exchange rate service receives currency codes and nothing else. With a single currency nothing is sent.
- Cloud backup is off. Android's direct transfer to a new device works on Android 12 and later
  (`data_extraction_rules.xml`).
- Exported files are not encrypted.
