package com.luisgbm.finance.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.AutoMigrationSpec
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.luisgbm.finance.domain.DEFAULT_CURRENCY

@Database(
    entities = [
        CurrencyEntity::class,
        AccountGroupEntity::class,
        AccountEntity::class,
        CategoryEntity::class,
        LedgerSequenceEntity::class,
        TransactionEntity::class,
        TransferEntity::class,
        ScheduledTransactionEntity::class,
    ],
    version = FinanceDatabase.VERSION,
    // 2 added `pending` to transactions and transfers, 4 added `opening_balance` to accounts, 5 added currencies.
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5, spec = FinanceDatabase.AddMainCurrency::class),
    ],
)
@TypeConverters(Converters::class)
abstract class FinanceDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun currencyDao(): CurrencyDao
    abstract fun categoryDao(): CategoryDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun scheduledTransactionDao(): ScheduledTransactionDao
    abstract fun backupDao(): BackupDao

    /** Amounts were always shown in dollars, so that is what existing accounts are in. */
    class AddMainCurrency : AutoMigrationSpec {
        override fun onPostMigrate(db: SupportSQLiteDatabase) = insertMainCurrency(db)
    }

    companion object {
        const val VERSION = 5

        /**
         * Adds account groups and an order for accounts. Written by hand because Room's own version
         * would rebuild the accounts table, which everything else refers to.
         */
        private val GROUPS = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE account_groups (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, position INTEGER NOT NULL)",
                )
                db.execSQL(
                    "ALTER TABLE accounts ADD COLUMN group_id INTEGER " +
                        "REFERENCES account_groups(id) ON UPDATE NO ACTION ON DELETE SET NULL",
                )
                db.execSQL("ALTER TABLE accounts ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX index_accounts_group_id ON accounts (group_id)")
            }
        }

        private fun insertMainCurrency(db: SupportSQLiteDatabase) =
            db.execSQL("INSERT INTO currencies (code, is_main) VALUES ('$DEFAULT_CURRENCY', 1)")

        /** Gives a new database what it can't be without: a main currency. */
        val INITIAL_DATA = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) = insertMainCurrency(db)
        }

        /** Opens the database file [name], creating or upgrading it as needed. */
        fun open(context: Context, name: String): FinanceDatabase =
            Room.databaseBuilder(context, FinanceDatabase::class.java, name)
                .addMigrations(GROUPS).addCallback(INITIAL_DATA).build()
    }
}
