package com.luisgbm.finance.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction

/** Everything the user has recorded. */
data class DatabaseContents(
    val currencies: List<CurrencyEntity>,
    val groups: List<AccountGroupEntity>,
    val accounts: List<AccountEntity>,
    val categories: List<CategoryEntity>,
    val transactions: List<TransactionEntity>,
    val transfers: List<TransferEntity>,
    val schedules: List<ScheduledTransactionEntity>,
    /** The highest id handed out so far to a transaction or transfer. */
    val lastLedgerId: Long,
)

@Dao
abstract class BackupDao {
    @Transaction
    open suspend fun readAll() = DatabaseContents(
        currencies(), groups(), accounts(), categories(), transactions(), transfers(), schedules(), lastLedgerId(),
    )

    /** Swaps the whole database for [contents], or changes nothing if any of it is rejected. */
    @Transaction
    open suspend fun replaceAll(contents: DatabaseContents) {
        // Transactions, transfers and schedules cascade.
        deleteAccounts()
        deleteGroups()
        deleteCategories()
        deleteLedgerIds()
        deleteCurrencies()
        insertCurrencies(contents.currencies)
        insertGroups(contents.groups)
        insertAccounts(contents.accounts)
        insertCategories(contents.categories)
        insertTransactions(contents.transactions)
        insertTransfers(contents.transfers)
        insertSchedules(contents.schedules)
        // New ids continue after the highest one present.
        if (contents.lastLedgerId > 0) insertLedgerId(LedgerSequenceEntity(contents.lastLedgerId))
    }

    @Query("SELECT * FROM currencies")
    protected abstract suspend fun currencies(): List<CurrencyEntity>

    @Query("DELETE FROM currencies")
    protected abstract suspend fun deleteCurrencies()

    @Insert
    protected abstract suspend fun insertCurrencies(currencies: List<CurrencyEntity>)

    @Query("SELECT * FROM account_groups")
    protected abstract suspend fun groups(): List<AccountGroupEntity>

    @Query("SELECT * FROM accounts")
    protected abstract suspend fun accounts(): List<AccountEntity>

    @Query("SELECT * FROM categories")
    protected abstract suspend fun categories(): List<CategoryEntity>

    @Query("SELECT * FROM transactions")
    protected abstract suspend fun transactions(): List<TransactionEntity>

    @Query("SELECT * FROM transfers")
    protected abstract suspend fun transfers(): List<TransferEntity>

    @Query("SELECT * FROM scheduled_transactions")
    protected abstract suspend fun schedules(): List<ScheduledTransactionEntity>

    @Query("SELECT COALESCE(MAX(id), 0) FROM seq_tx_tr")
    protected abstract suspend fun lastLedgerId(): Long

    @Query("DELETE FROM accounts")
    protected abstract suspend fun deleteAccounts()

    @Query("DELETE FROM account_groups")
    protected abstract suspend fun deleteGroups()

    @Query("DELETE FROM categories")
    protected abstract suspend fun deleteCategories()

    @Query("DELETE FROM seq_tx_tr")
    protected abstract suspend fun deleteLedgerIds()

    @Insert
    protected abstract suspend fun insertGroups(groups: List<AccountGroupEntity>)

    @Insert
    protected abstract suspend fun insertAccounts(accounts: List<AccountEntity>)

    @Insert
    protected abstract suspend fun insertCategories(categories: List<CategoryEntity>)

    @Insert
    protected abstract suspend fun insertTransactions(transactions: List<TransactionEntity>)

    @Insert
    protected abstract suspend fun insertTransfers(transfers: List<TransferEntity>)

    @Insert
    protected abstract suspend fun insertSchedules(schedules: List<ScheduledTransactionEntity>)

    @Insert
    protected abstract suspend fun insertLedgerId(id: LedgerSequenceEntity)
}
