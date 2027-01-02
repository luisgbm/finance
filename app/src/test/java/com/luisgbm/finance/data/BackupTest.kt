package com.luisgbm.finance.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luisgbm.finance.data.local.BackupFileReader
import com.luisgbm.finance.data.local.CurrencyEntity
import com.luisgbm.finance.data.local.FinanceDatabase
import com.luisgbm.finance.data.local.InvalidBackupException
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.data.repository.BackupRepository
import com.luisgbm.finance.data.repository.CategoryRepository
import com.luisgbm.finance.data.repository.CollapsedGroupsRepository
import com.luisgbm.finance.data.repository.CurrencyRepository
import com.luisgbm.finance.data.repository.LedgerRepository
import com.luisgbm.finance.data.repository.ReportOptionsRepository
import com.luisgbm.finance.data.repository.ScheduleRepository
import com.luisgbm.finance.data.repository.SettingsRepository
import com.luisgbm.finance.domain.Money
import com.luisgbm.finance.domain.ThemeMode
import com.luisgbm.finance.domain.dt
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.EntryDraft
import com.luisgbm.finance.domain.model.Movement
import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.model.RepeatRule
import com.luisgbm.finance.domain.report.ReportKind
import com.luisgbm.finance.domain.report.ReportOptions
import java.io.File
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: FinanceDatabase
    private lateinit var options: ReportOptionsRepository
    private lateinit var settings: SettingsRepository
    private lateinit var collapsedGroups: CollapsedGroupsRepository
    private lateinit var backups: BackupRepository
    private lateinit var accounts: AccountRepository
    private lateinit var ledger: LedgerRepository
    private lateinit var schedules: ScheduleRepository
    private lateinit var file: File

    @Before
    fun setUp() {
        file = File(folder.root, "backup.db")
        database = Room.inMemoryDatabaseBuilder(context, FinanceDatabase::class.java)
            .addCallback(FinanceDatabase.INITIAL_DATA).build()
        val dataStore = PreferenceDataStoreFactory.create { File(folder.root, "options.preferences_pb") }
        options = ReportOptionsRepository(dataStore)
        settings = SettingsRepository(dataStore)
        collapsedGroups = CollapsedGroupsRepository(dataStore)
        backups = BackupRepository(context, database, options, collapsedGroups)
        accounts = accountsIn(database)
        ledger = LedgerRepository(database, database.ledgerDao())
        schedules = ScheduleRepository(database, database.scheduledTransactionDao(), ledger)
    }

    @After
    fun tearDown() = database.close()

    private fun currenciesIn(database: FinanceDatabase) =
        CurrencyRepository(database.currencyDao(), FakeRates(), Clock.systemUTC())

    private fun accountsIn(database: FinanceDatabase) = AccountRepository(database.accountDao(), currenciesIn(database))

    private suspend fun contents() = database.backupDao().readAll()

    private suspend fun import() = backups.restore(backups.read(Uri.fromFile(file)))

    private suspend fun seed() {
        val wallet = accounts.create("Carteira ção 💰")
        val bank = accounts.create("Bank", openingBalance = -12_345)
        val group = accounts.createGroup("Banks")
        accounts.arrange(accounts.arrangement.first().move("account $bank", 3))
        check(accounts.accounts.first().single { it.id == bank }.groupId == group)
        val food = CategoryRepository(database.categoryDao()).create("Food", CategoryType.EXPENSE)
        val expense = EntryDraft(1_250, "it's; \"quoted\"", dt("2024-01-31T10:00:00"), Movement.Transaction(wallet, food))
        val transfer = EntryDraft(500, "", dt("2024-02-01T10:00:00"), Movement.Transfer(bank, wallet))
        ledger.create(expense)
        ledger.create(transfer)
        ledger.create(expense.copy(pending = true))
        ledger.create(transfer.copy(pending = true))
        schedules.create(transfer, null)
        val currencies = currenciesIn(database)
        listOf("EUR", "BRL").forEach { currencies.add(it) }
        currencies.setMain("BRL")
        currencies.refreshRates()
        val euros = accounts.create("Euros", currency = "EUR")
        val foreign = expense.copy(movement = Movement.Transaction(wallet, food, Money(900, "BRL")), exchangeRate = 0.17468775)
        val exchanged = transfer.copy(movement = Movement.Transfer(bank, euros, destinationValue = 400), exchangeRate = 0.8)
        listOf(foreign, exchanged).forEach {
            ledger.create(it)
            schedules.create(it, null)
        }
        val id = schedules.create(expense, RepeatRule(RepeatFrequency.MONTHS, 1, endAfter = 3))
        schedules.pay(id, expense)
    }

    private fun sqlite(block: SQLiteDatabase.() -> Unit) =
        SQLiteDatabase.openOrCreateDatabase(file, null).use(block)

    private fun assertRejected(message: String) = runBlocking {
        val before = contents()
        val error = runCatching { import() }.exceptionOrNull()
        assertTrue("$error", error is InvalidBackupException)
        assertEquals(message, error?.message)
        assertEquals("nothing may change", before, contents())
    }

    @Test
    fun `an export restores exactly what was there`() = runBlocking {
        seed()
        val original = contents()
        file.writeText("a longer file that is already there".repeat(10_000))
        backups.export(Uri.fromFile(file))

        accounts.accounts.first().forEach { accounts.delete(it.id) }
        val other = accounts.create("Created later")
        options.update(ReportKind.CASHFLOW) { it.copy(selectedIds = setOf(other)) }
        settings.setTheme(ThemeMode.DARK)
        collapsedGroups.toggle(1)
        assertEquals(setOf(1L), collapsedGroups.collapsed.first())
        import()

        assertEquals(original, contents())
        assertEquals("selections of replaced accounts are forgotten", ReportOptions(), options.options(ReportKind.CASHFLOW).first())
        assertEquals("collapsed groups are forgotten", emptySet<Long>(), collapsedGroups.collapsed.first())
        assertEquals("the theme is kept", ThemeMode.DARK, settings.theme.first())
        val account = original.accounts.first().id
        val newId = ledger.create(
            EntryDraft(1, "", dt("2024-03-01T00:00:00"), Movement.Transaction(account, original.categories.first().id)),
        )
        assertTrue("new ids don't collide", newId > original.lastLedgerId)
        assertTrue("no temporary copies left", context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("backup") })
    }

    @Test
    fun `an empty database can be exported and imported`() = runBlocking {
        backups.export(Uri.fromFile(file))
        seed()
        import()
        assertTrue(contents().accounts.isEmpty())
    }

    /** A database of the discontinued desktop app, from its own schema. */
    private fun createDesktopDatabase() = sqlite {
        File("src/test/resources/desktop-schema.sql").readLines()
            .filterNot { it.trimStart().startsWith("--") }.joinToString("\n")
            .split(";").filter { it.isNotBlank() }.forEach(::execSQL)
        version = 1
        execSQL("INSERT INTO accounts VALUES (3, 'Bank'), (4, 'Cash')")
        execSQL("INSERT INTO categories VALUES (2, 'income', 'Salary')")
        execSQL("INSERT INTO seq_tx_tr VALUES (7), (8)")
        execSQL("INSERT INTO transactions VALUES (7, 1000, 'Pay', '2024-01-05 09:00:00.123', 3, 2)")
        execSQL("INSERT INTO transfers VALUES (8, 3, 4, 300, '', '2024-01-06 09:00:00')")
        execSQL(
            "INSERT INTO scheduled_transactions VALUES (1, 'transaction', 1000, NULL, '2024-01-31 09:00:00', " +
                "3, 2, NULL, NULL, 1, 'months', 1, 1, NULL, 1, NULL)",
        )
    }

    @Test
    fun `imports a database of the desktop app`() = runBlocking {
        createDesktopDatabase()
        import()
        assertEquals(listOf("Bank" to 700L, "Cash" to 300L), accounts.accounts.first().map { it.name to it.balance })
        assertEquals(dt("2024-02-29T09:00:00"), schedules.schedules.first().single().nextDate)
        val id = ledger.create(EntryDraft(1, "", dt("2024-03-01T00:00:00"), Movement.Transaction(3, 2)))
        assertEquals(9, id)
    }

    /** An older version of the database exactly as released, from its exported schema. */
    private fun createOldDatabase(oldVersion: Int) = sqlite {
        val schema = JSONObject(File("schemas/${FinanceDatabase::class.java.name}/$oldVersion.json").readText())
            .getJSONObject("database")
        val tables = schema.getJSONArray("entities")
        for (i in 0 until tables.length()) {
            val table = tables.getJSONObject(i)
            fun create(json: JSONObject) =
                execSQL(json.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName")))
            create(table)
            table.optJSONArray("indices")?.let { for (j in 0 until it.length()) create(it.getJSONObject(j)) }
        }
        val setup = schema.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) execSQL(setup.getString(i))
        version = oldVersion
        execSQL("INSERT INTO accounts (id, name) VALUES (1, 'cash'), (2, 'Bank')")
        execSQL("INSERT INTO categories VALUES (1, 'income', 'Salary')")
        execSQL("INSERT INTO transactions (id, value, description, date, account, category) " +
            "VALUES (1, 1000, 'Pay', '2024-01-05 09:00:00', 2, 1)")
        execSQL("INSERT INTO transfers (id, origin_account, destination_account, value, description, date) " +
            "VALUES (2, 2, 1, 300, '', '2024-01-06 09:00:00')")
    }

    private val oldBalances = listOf("Bank" to 700L, "cash" to 300L)

    @Test
    fun `updating the app keeps the data of every older version`() = runBlocking {
        for (oldVersion in 1 until FinanceDatabase.VERSION) {
            file.delete()
            createOldDatabase(oldVersion)
            val upgraded = FinanceDatabase.open(context, file.path)
            try {
                val repository = accountsIn(upgraded)
                assertEquals(oldBalances, repository.accounts.first().map { it.name to it.balance })
                val contents = upgraded.backupDao().readAll()
                assertEquals(listOf(CurrencyEntity("USD", true, null, null)), contents.currencies)
                assertTrue(contents.accounts.all { it.currency == "USD" })
                assertTrue(contents.transactions.none { it.pending } && contents.transfers.none { it.pending })

                val group = repository.createGroup("Group")
                repository.arrange(repository.arrangement.first().move("account 2", 3))
                repository.deleteGroup(group)
                assertEquals("accounts outlive their group", oldBalances.toSet(), repository.accounts.first().map { it.name to it.balance }.toSet())
            } finally {
                upgraded.close()
            }
        }
    }

    @Test
    fun `imports files exported by every older version`() = runBlocking {
        for (oldVersion in 1 until FinanceDatabase.VERSION) {
            file.delete()
            createOldDatabase(oldVersion)
            import()
            assertEquals(listOf("USD" to true), contents().currencies.map { it.code to it.isMain })
            assertEquals(oldBalances, accounts.accounts.first().map { it.name to it.balance })
        }
    }

    @Test
    fun `unusable files are rejected and change nothing`() {
        runBlocking { seed() }
        file.writeText("not a database")
        assertRejected(BackupFileReader.NOT_A_BACKUP)

        file.writeText("SQLite format 3\u0000 but only at the start".padEnd(5_000, 'x'))
        assertRejected(BackupFileReader.NOT_A_BACKUP)

        file.delete()
        sqlite { execSQL("CREATE TABLE something_else (id INTEGER)") }
        assertRejected(BackupFileReader.NOT_A_BACKUP)
    }

    @Test
    fun `damaged rows are rejected and change nothing`() {
        runBlocking { seed() }
        listOf(
            "UPDATE transactions SET date = 'yesterday'",
            "UPDATE categories SET categorytype = 'gift'",
            "UPDATE scheduled_transactions SET account_id = NULL",
            "UPDATE scheduled_transactions SET repeat_interval = 0",
            "UPDATE transactions SET account = 999",
        ).forEach { damage ->
            file.delete()
            createDesktopDatabase()
            sqlite { execSQL(damage) }
            assertRejected(BackupFileReader.DAMAGED)
        }
    }

    @Test
    fun `currencies in a file are checked`() {
        runBlocking { seed() }
        listOf(
            "UPDATE accounts SET currency = 'nonsense'",
            "UPDATE currencies SET is_main = 0",
            "UPDATE transactions SET original_currency = 'nonsense'",
        ).forEach { damage ->
            file.delete()
            runBlocking { backups.export(Uri.fromFile(file)) }
            sqlite { execSQL(damage) }
            assertRejected(BackupFileReader.DAMAGED)
        }
        // An account's currency that isn't listed is added.
        file.delete()
        runBlocking { backups.export(Uri.fromFile(file)) }
        sqlite { execSQL("DELETE FROM currencies WHERE code = 'EUR'") }
        runBlocking {
            import()
            assertEquals(setOf("USD", "BRL", "EUR"), contents().currencies.map { it.code }.toSet())
        }
    }

    @Test
    fun `files from a newer version are rejected`() {
        createDesktopDatabase()
        sqlite { version = FinanceDatabase.VERSION + 1 }
        assertRejected("This file was made by a newer version of the app. Update the app first.")
    }
}
