# Business logic

The rules behind what the app shows and records. Each section names the code that implements it. For how the
code is organized, see [architecture.md](architecture.md).

## Terms

| Term | Meaning |
|---|---|
| Account | Where money is: a bank account, a wallet, a credit card. Has one currency |
| Category | A label of type **Expense** or **Income** |
| Transaction | An amount in one account and one category |
| Transfer | An amount moved between two different accounts. Has no category |
| Entry | A recorded transaction, or one end of a transfer as seen from an account |
| Schedule | A planned transaction or transfer, once or repeating |
| Cleared / pending | Whether an entry counts towards balances |
| Main currency | The one that totals across currencies are shown in |

## Money

`domain/Money.kt`

- Amounts are whole cents, never floating point. Exchange rates are the only decimals stored.
- Input accepts `.` or `,` as the decimal separator, but no thousands separators. It is rounded half up to cents.
- The largest amount is 9,999,999,999.99.
- Entry amounts must be greater than zero. The category type or transfer direction decides the sign.
  Only an opening balance may be negative.

## Balances

`AccountDao.observeAll`

```
balance = opening balance + income − expenses − transfers out + transfers in
```

- Pending entries and schedules don't count.
- A cleared entry counts **whatever its date**, even in the future.
- The opening balance isn't an entry, so reports never show it as income or an expense.
- Changing a category's type changes the sign of everything already recorded in it.

### Groups and net worth

`domain/AccountArrangement.kt`

- An account is in one group or none. Ungrouped accounts always come first.
- Deleting a group keeps its accounts.
- A group's total is in its accounts' currency if they share one, otherwise in the main currency.
- Net worth is the sum of all balances, always in the main currency.
- If a rate is missing, the total shows as "—" instead of a partial sum.

### Account views

`domain/AccountLedger.kt`

Each view adds to the one before. The total changes with the view but not with a search.

| View | Includes |
|---|---|
| Cleared | Cleared entries, grouped by month |
| Pending | Also pending entries |
| Forecast | Also unpaid scheduled occurrences up to the end of the 30th day from today, including overdue ones |

## Deleting

Deletion can't be undone, and the app asks for confirmation.

| Deleting | Also deletes |
|---|---|
| Account | Its transactions and schedules, and every transfer to or from it |
| Category | Its transactions and schedules, which changes balances |
| Group | Nothing |

Deleting an account removes its transfers altogether, so the balance of the account at the other end changes too.

## Schedules

`domain/ScheduleCalculator.kt`, `data/repository/ScheduleRepository.kt`

A schedule happens once, or repeats every N days, weeks, months or years, either forever or for a total number
of times.

- **Dates are measured from the first one**, not from the previous one. A monthly schedule starting on
  31 January falls on the last day of February and returns to 31 March.
- It is **due** when its next date and time have passed. The Schedule tab shows how many are due.
- Nothing is recorded automatically. The user has to pay or skip each occurrence.
- The Schedule tab's title shows the scheduled **expenses of the next 30 days**, overdue ones included. Settings can
  change that to 60, 90 or 180 days or 1 year; the Forecast view of accounts stays at 30 days. Income and
  transfers don't count, and a search doesn't change it. It is in the currency of those schedules if they share
  one, otherwise in the main currency.

**Paying** opens a form filled in from the schedule, where anything except the kind (transaction or transfer)
can be changed. Saving does two things in one database transaction:

1. Records the entry.
2. Moves the schedule to its next date, or deletes it if that was the last occurrence.

Changes made while paying apply to that entry only. An occurrence can be paid before it is due, and can be
recorded as pending.

**Skipping** moves the schedule on in the same way but records nothing. A skipped occurrence counts towards the
total number of times. Skipping the last one removes the schedule, so the app asks first.

**Editing** a repeating schedule keeps the payments already made and skipped. The date in the form is that of its first
occurrence.

- Changing that date, the frequency or the interval starts it over, with a payment count of zero. The form warns
  about this.
- The total number of times has to be more than what is already paid or skipped.
- Turning repetition off leaves only the next occurrence.

## Currencies

`domain/Currencies.kt`, `data/repository/CurrencyRepository.kt`, `ui/entry/EntryForm.kt`

- There is always exactly one main currency. A new installation starts with US dollars.
- A currency can't be removed while it is the main one or an account uses it.
- Changing an account's currency **doesn't convert** its amounts; the numbers stay the same.

### Entries in two currencies

| | `value` | Other amount |
|---|---|---|
| Transaction in another currency | In the account's currency | `original_value` and `original_currency`: what was entered |
| Transfer between currencies | Leaves the origin, in its currency | `destination_value`: arrives, in the destination's currency |

Both also store `exchange_rate`, from the first currency to the second. What is recorded never changes when
rates do.

In the form:

- Today's rate is looked up when the two currencies change. Without a connection it can be typed in.
- Entering a rate works out the final value. Entering the final value works out the rate.
- Opening a saved entry keeps its rate. Paying a schedule looks up today's.
- Results are rounded half up to what exists in the currency, so yen have no decimals.

The service rounds small rates to few digits. A rate below 1 is therefore calculated as 1 divided by the
opposite rate.

### Totals

- Totals use the **latest known** rates, even for past entries, and not the rates recorded with entries.
- Rates are stored per US dollar, and other pairs are converted through it.
- They are refreshed once a day when there are two or more currencies, and kept for offline use.

## Search

`domain/EntryFilter.kt`

Works the same for an account's entries and for schedules, along with a filter for expenses, income or transfers.

- **Text** is looked for in descriptions, categories and accounts, ignoring case and accents. In an account's
  own list, only the account at the other end of a transfer is searched.
- **Amounts** can be compared: `>5`, `<100`, `=500`, or `~1000` for anything within 10%.
- For entries in two currencies, either amount can match.

## Reports

`domain/report/`, `data/repository/ReportRepository.kt`

| Report | Filtered by | Shows |
|---|---|---|
| Cashflow | Account | Income and expenses per period |
| Compare Expense / Income Categories | Category | Total per category, as a pie or bar chart |
| Expense / Income Category Over Time | Category | Combined total of the chosen categories per period |
| Statistics | Account | Averages, top 5 categories, net worth, counts |

Rules for all of them:

- **Historical** reports use cleared entries. **Forecasts** use only unpaid scheduled occurrences, so pending
  entries are in neither.
- **Overdue** occurrences, however old, count as happening today in forecasts, because they are still to be paid.
- Transfers are neither income nor expenses. They only matter in Statistics.
- Choosing all accounts or categories also covers ones created later.
- Each report remembers its options.
- Amounts are in the currency of the accounts involved if they share one, otherwise in the main currency.
  Category reports consider every account. If a needed rate is missing, the report isn't shown.

### Periods

- "Last 3 months" and "Next 3 months" both include the current month, so they have three monthly columns.
- Historical periods end today, except "Last month" and "Last year", which are whole, and custom ones.
- Forecast periods start today at the earliest and end with a whole month, unless they are custom.
- Weeks start on Monday.
- Periods without entries show as zero.

### Statistics

- **Averages** divide the total by the number of days in the period. Months and years are average lengths
  (a year is 365.25 days).
- **Current net worth** is the balance of the chosen accounts.
- **Highest and lowest net worth**, historical: worked back from current balances by replaying every entry of
  the chosen accounts. Entries with the same date and time apply together, so a transfer between two chosen
  accounts doesn't look like a dip.
- **Highest and lowest net worth**, forecast: starts from the current balance and applies scheduled occurrences,
  overdue ones first and all at once. For a period that starts later, such as "Next month", what is scheduled
  before it only sets the net worth it starts from.
- **Transfers** between two chosen accounts count once.

## Export and import

`data/repository/BackupRepository.kt`, `data/local/BackupFileReader.kt`

- An export is a complete SQLite database, without the saved report options, collapsed groups and settings. It is **not encrypted**.
- Import **replaces everything**. It shows what the file contains and asks first.
- It is all or nothing: if any row is unusable, nothing changes.
- Files from older versions are accepted, and those from newer versions are refused.
- Accounts in files from before currencies existed are taken to be in US dollars.
- It also accepts databases of the discontinued desktop app, found at
  `%APPDATA%\com.luisgbm.finance\finance.db` on Windows. Close that app before copying the file, or recent
  changes may be missing.
