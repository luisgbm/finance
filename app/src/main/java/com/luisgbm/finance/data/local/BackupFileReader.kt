package com.luisgbm.finance.data.local

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.luisgbm.finance.domain.DEFAULT_CURRENCY
import com.luisgbm.finance.domain.ScheduleCalculator
import com.luisgbm.finance.domain.isKnownCurrency
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.RepeatFrequency
import java.io.File
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** The chosen file can't be imported; [message] says why, in words for the user. */
class InvalidBackupException(override val message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Reads a database file written by this app or by its desktop predecessor. The two differ in details such as
 * which columns may be null, so the rows are read and checked here instead of opening the file with Room.
 *
 * [file] must be a private copy: SQLite may write to it, for instance to recover a write-ahead log.
 */
class BackupFileReader(private val file: File) {
    private val converters = Converters()

    fun read(): DatabaseContents = try {
        // An error handler that does nothing; the default one deletes files it considers corrupt.
        SQLiteDatabase.openDatabase(
            file.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        ) {}.use { it.readContents() }
    } catch (e: SQLiteException) {
        throw InvalidBackupException(NOT_A_BACKUP, e)
    } catch (e: IllegalArgumentException) {
        // A missing column, or an enum value this app doesn't know.
        throw InvalidBackupException(DAMAGED, e)
    } catch (e: DateTimeException) {
        throw InvalidBackupException(DAMAGED, e)
    }

    private fun SQLiteDatabase.readContents(): DatabaseContents {
        if (version > FinanceDatabase.VERSION) {
            throw InvalidBackupException("This file was made by a newer version of the app. Update the app first.")
        }
        val transactions = rows("transactions") {
            TransactionEntity(
                id = long("id"),
                value = long("value"),
                description = textOrNull("description").orEmpty(),
                date = date("date"),
                accountId = long("account"),
                categoryId = long("category"),
                pending = pending(),
                originalValue = added("original_value") { getLong(it) },
                originalCurrency = currency("original_currency"),
                exchangeRate = added("exchange_rate") { getDouble(it) },
            )
        }
        val transfers = rows("transfers") {
            TransferEntity(
                id = long("id"),
                originAccountId = long("origin_account"),
                destinationAccountId = long("destination_account"),
                value = long("value"),
                description = textOrNull("description").orEmpty(),
                date = date("date"),
                pending = pending(),
                destinationValue = added("destination_value") { getLong(it) },
                exchangeRate = added("exchange_rate") { getDouble(it) },
            )
        }
        val sequence = rows("seq_tx_tr") { long("id") }
        val accounts = rows("accounts") {
            AccountEntity(
                id = long("id"),
                name = text("name"),
                groupId = added("group_id") { getLong(it) },
                position = added("position") { getInt(it) } ?: 0,
                openingBalance = added("opening_balance") { getLong(it) } ?: 0,
                currency = currency("currency") ?: DEFAULT_CURRENCY,
            )
        }
        return DatabaseContents(
            currencies = currencies(accounts),
            groups = if (hasTable("account_groups")) {
                rows("account_groups") { AccountGroupEntity(long("id"), text("name"), int("position")) }
            } else {
                emptyList()
            },
            accounts = accounts,
            categories = rows("categories") {
                CategoryEntity(long("id"), categoryType(text("categorytype")), text("name"))
            },
            transactions = transactions,
            transfers = transfers,
            schedules = rows("scheduled_transactions") { schedule() },
            lastLedgerId = (sequence + transactions.map { it.id } + transfers.map { it.id }).maxOrNull() ?: 0,
        )
    }

    /** The file's, or for one from before there were any, what it needs. */
    private fun SQLiteDatabase.currencies(accounts: List<AccountEntity>): List<CurrencyEntity> {
        val saved = if (hasTable("currencies")) {
            rows("currencies") {
                CurrencyEntity(
                    code = requireNotNull(currency("code")),
                    isMain = long("is_main") != 0L,
                    perUsd = added("per_usd") { getDouble(it) },
                    ratesAt = textOrNull("rates_at")?.let { date("rates_at") },
                )
            }
        } else {
            listOf(CurrencyEntity(DEFAULT_CURRENCY, isMain = true, perUsd = null, ratesAt = null))
        }
        require(saved.count { it.isMain } == 1) { "Not exactly one main currency" }
        val missing = accounts.map { it.currency }.distinct() - saved.map { it.code }.toSet()
        return saved + missing.map { CurrencyEntity(it, isMain = false, perUsd = null, ratesAt = null) }
    }

    private fun Cursor.schedule(): ScheduledTransactionEntity {
        val kind = requireNotNull(converters.textToKind(text("kind")))
        val isTransfer = kind == MovementKind.TRANSFER
        val repeat = long("repeat") != 0L
        val created = date("created_date")
        val frequency: RepeatFrequency? =
            if (repeat) requireNotNull(converters.textToFrequency(text("repeat_freq"))) else null
        val interval = if (repeat) int("repeat_interval") else null
        require(interval == null || interval > 0) { "Repeat interval $interval" }
        val infinite = if (repeat) (longOrNull("infinite_repeat") ?: 0L) != 0L else null
        val count = if (repeat) longOrNull("current_repeat_count")?.toInt() ?: 0 else null
        return ScheduledTransactionEntity(
            id = long("id"),
            kind = kind,
            value = long("value"),
            description = textOrNull("description").orEmpty(),
            createdDate = created,
            accountId = if (isTransfer) null else long("account_id"),
            categoryId = if (isTransfer) null else long("category_id"),
            originAccountId = if (isTransfer) long("origin_account_id") else null,
            destinationAccountId = if (isTransfer) long("destination_account_id") else null,
            repeat = repeat,
            repeatFrequency = frequency,
            repeatInterval = interval,
            infiniteRepeat = infinite,
            endAfterRepeats = if (infinite == false) int("end_after_repeats") else null,
            currentRepeatCount = count,
            nextDate = when {
                textOrNull("next_date") != null -> date("next_date")
                frequency != null && interval != null ->
                    ScheduleCalculator.occurrence(created, frequency, interval, count ?: 0)
                else -> created
            },
            originalValue = added("original_value") { getLong(it) },
            originalCurrency = currency("original_currency"),
            destinationValue = added("destination_value") { getLong(it) },
            exchangeRate = added("exchange_rate") { getDouble(it) },
        )
    }

    private fun Cursor.pending(): Boolean = added("pending") { getInt(it) != 0 } ?: false

    /** Reads a column that the desktop app's files and this app's older ones don't have. Null if absent or null. */
    private fun <T> Cursor.added(column: String, read: Cursor.(Int) -> T): T? =
        getColumnIndex(column).takeIf { it >= 0 && !isNull(it) }?.let { read(it) }

    private fun Cursor.currency(column: String): String? =
        added(column) { getString(it) }?.also { require(isKnownCurrency(it)) { "Currency $it" } }

    /** Like the columns read by [added], some tables are missing from other files. */
    private fun SQLiteDatabase.hasTable(name: String): Boolean =
        rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(name))
            .use { it.count > 0 }

    private fun categoryType(text: String): CategoryType = requireNotNull(converters.textToCategoryType(text))

    private fun <T> SQLiteDatabase.rows(table: String, read: Cursor.() -> T): List<T> =
        rawQuery("SELECT * FROM $table", null).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.read()) }
        }

    private fun Cursor.textOrNull(column: String): String? =
        getColumnIndexOrThrow(column).let { if (isNull(it)) null else getString(it) }

    private fun Cursor.longOrNull(column: String): Long? =
        getColumnIndexOrThrow(column).let { if (isNull(it)) null else getLong(it) }

    private fun Cursor.text(column: String): String = requireNotNull(textOrNull(column)) { "$column is null" }

    private fun Cursor.long(column: String): Long = requireNotNull(longOrNull(column)) { "$column is null" }

    private fun Cursor.int(column: String): Int = long(column).toInt()

    /** More lenient than the app's own format, as the desktop app may have stored fractions of a second. */
    private fun Cursor.date(column: String): LocalDateTime =
        LocalDateTime.parse(text(column).replace(' ', 'T'), DateTimeFormatter.ISO_LOCAL_DATE_TIME)

    companion object {
        const val NOT_A_BACKUP = "This file isn't a Finance database."
        const val DAMAGED = "This file contains data that can't be read, so nothing was imported."
    }
}
