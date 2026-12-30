package com.luisgbm.finance.data.local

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
)
@TypeConverters(Converters::class)
abstract class FinanceDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun scheduledTransactionDao(): ScheduledTransactionDao
    abstract fun backupDao(): BackupDao

    companion object {
        const val VERSION = 1
    }
}
