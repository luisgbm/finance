package com.luisgbm.finance.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        LedgerSequenceEntity::class,
        TransactionEntity::class,
        TransferEntity::class,
        ScheduledTransactionEntity::class,
    ],
    version = FinanceDatabase.VERSION,
    // 2 added `pending` to transactions and transfers.
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@TypeConverters(Converters::class)
abstract class FinanceDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun scheduledTransactionDao(): ScheduledTransactionDao
    abstract fun backupDao(): BackupDao

    companion object {
        const val VERSION = 2
    }
}
