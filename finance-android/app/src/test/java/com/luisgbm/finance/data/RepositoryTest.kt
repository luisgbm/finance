package com.luisgbm.finance.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luisgbm.finance.data.local.FinanceDatabase
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.data.repository.CategoryRepository
import com.luisgbm.finance.data.repository.LedgerRepository
import com.luisgbm.finance.data.repository.ReportRepository
import com.luisgbm.finance.data.repository.ReportResult
import com.luisgbm.finance.data.repository.ScheduleRepository
import com.luisgbm.finance.domain.dt
import com.luisgbm.finance.domain.model.Category
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.EntryDraft
import com.luisgbm.finance.domain.model.EntryType
import com.luisgbm.finance.domain.model.Movement
import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.model.RepeatRule
import com.luisgbm.finance.domain.report.ReportKind
import com.luisgbm.finance.domain.report.ReportOptions
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The scenarios of finance-tauri's integration tests, against a real SQLite database. */
@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    private lateinit var database: FinanceDatabase
    private lateinit var accounts: AccountRepository
    private lateinit var categories: CategoryRepository
    private lateinit var ledger: LedgerRepository
    private lateinit var schedules: ScheduleRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), FinanceDatabase::class.java,
        ).build()
        accounts = AccountRepository(database.accountDao())
        categories = CategoryRepository(database.categoryDao())
        ledger = LedgerRepository(database, database.ledgerDao())
        schedules = ScheduleRepository(database, database.scheduledTransactionDao(), ledger)
    }

    @After
    fun tearDown() = database.close()

    private suspend fun balance(id: Long) = accounts.accounts.first().single { it.id == id }.balance

    private fun transaction(value: Long, date: String, account: Long, category: Long) =
        EntryDraft(value, "note", dt(date), Movement.Transaction(account, category))

    private fun transfer(value: Long, date: String, from: Long, to: Long) =
        EntryDraft(value, "move", dt(date), Movement.Transfer(from, to))

    @Test
    fun `balances and ledger combine transactions and transfers`() = runBlocking {
        val checking = accounts.create("Checking")
        val savings = accounts.create("Savings")
        val salary = categories.create("Salary", CategoryType.INCOME)
        val groceries = categories.create("Groceries", CategoryType.EXPENSE)

        ledger.create(transaction(100_000, "2024-01-05T09:00:00", checking, salary))
        ledger.create(transaction(3_000, "2024-01-06T18:30:00", checking, groceries))
        assertEquals(97_000, balance(checking))

        ledger.create(transfer(5_000, "2024-01-07T12:00:00", checking, savings))
        assertEquals(92_000, balance(checking))
        assertEquals(5_000, balance(savings))

        val entries = ledger.entries(checking).first()
        assertEquals(
            "newest first",
            listOf(EntryType.TRANSFER_EXPENSE, EntryType.EXPENSE, EntryType.INCOME),
            entries.map { it.type },
        )
        assertEquals("ids are unique across transactions and transfers", 3, entries.distinctBy { it.id }.size)
        assertEquals("Savings", entries.first().counterpartName)

        val incoming = ledger.entries(savings).first().single()
        assertEquals(EntryType.TRANSFER_INCOME, incoming.type)
        assertEquals("Checking", incoming.counterpartName)
        assertEquals("both legs of the transfer", 4, ledger.allEntries().first().size)
    }

    @Test
    fun `pending entries count only once cleared`() = runBlocking {
        val a = accounts.create("A")
        val b = accounts.create("B")
        val food = categories.create("Food", CategoryType.EXPENSE)
        val expense = transaction(100, "2024-01-01T10:00:00", a, food)
        val move = transfer(500, "2024-01-02T10:00:00", a, b)
        val expenseId = ledger.create(expense.copy(pending = true))
        val moveId = ledger.create(move.copy(pending = true))
        assertEquals(0, balance(a))
        assertEquals(0, balance(b))
        assertTrue(ledger.allEntries().first().all { it.pending })
        assertEquals(true, ledger.getTransaction(expenseId)?.pending)
        assertEquals(true, ledger.getTransfer(moveId)?.pending)

        ledger.update(expenseId, expense)
        ledger.update(moveId, move)
        assertEquals(-600, balance(a))
        assertEquals(500, balance(b))
    }

    @Test
    fun `reports leave pending entries out`() = runBlocking {
        val a = accounts.create("A")
        val food = categories.create("Food", CategoryType.EXPENSE)
        ledger.create(transaction(100, "2024-01-01T10:00:00", a, food))
        ledger.create(transaction(900, "2024-01-02T10:00:00", a, food).copy(pending = true))
        val clock = Clock.fixed(Instant.parse("2024-01-15T12:00:00Z"), ZoneOffset.UTC)
        val reports = ReportRepository(accounts, ledger, schedules, clock)
        val result = reports.build(ReportKind.STATISTICS, ReportOptions()) as ReportResult.Stats
        assertEquals(100, result.statistics.expenses.total)
        assertEquals(0, result.statistics.highestNetWorth)
        assertEquals(-100, result.statistics.lowestNetWorth)
    }

    @Test
    fun `balances start from the opening balance`() = runBlocking {
        val card = accounts.create("Card", openingBalance = -5_000)
        val bank = accounts.create("Bank", openingBalance = 10_000)
        ledger.create(EntryDraft(2_000, "", dt("2024-01-01T10:00:00"), Movement.Transfer(bank, card)))
        assertEquals(-3_000, balance(card))
        assertEquals(8_000, balance(bank))

        accounts.update(card, "Card", openingBalance = 0)
        assertEquals(2_000, balance(card))
        assertEquals(10_000, accounts.arrangement.first().netWorth)
    }

    @Test
    fun `accounts keep the order and groups they are given`() = runBlocking {
        suspend fun layout() = accounts.arrangement.first().sections.map { section ->
            section.group?.name to section.accounts.map { it.name }
        }
        val b = accounts.create("B")
        accounts.create("A")
        val group = accounts.createGroup("Investments")
        accounts.createGroup("Empty")
        assertEquals("in the order created", listOf("B", "A"), accounts.accounts.first().map { it.name })

        accounts.arrange(accounts.arrangement.first().move("group $group", 2).move("account $b", 4))
        assertEquals(listOf(null to listOf("A"), "Empty" to emptyList(), "Investments" to listOf("B")), layout())

        accounts.update(b, "Bonds", openingBalance = 0)
        accounts.renameGroup(group, "Savings")
        accounts.create("New")
        assertEquals(
            listOf(null to listOf("A", "New"), "Empty" to emptyList(), "Savings" to listOf("Bonds")), layout(),
        )

        accounts.deleteGroup(group)
        assertEquals(listOf(null to listOf("A", "Bonds", "New"), "Empty" to emptyList<String>()), layout())
    }

    @Test
    fun `entries can be edited and deleted`() = runBlocking {
        val a = accounts.create("A")
        val b = accounts.create("B")
        val food = categories.create("Food", CategoryType.EXPENSE)
        val id = ledger.create(transaction(100, "2024-01-01T10:00:00", a, food))

        ledger.update(id, transaction(250, "2024-01-02T11:30:00", b, food))
        assertEquals(0, balance(a))
        assertEquals(-250, balance(b))
        assertEquals(dt("2024-01-02T11:30:00"), ledger.getTransaction(id)?.date)

        ledger.deleteTransaction(id)
        assertEquals(0, balance(b))
        assertTrue(runCatching { ledger.update(id, transaction(1, "2024-01-01T00:00:00", a, food)) }.isFailure)
    }

    @Test
    fun `changing a category's type flips its effect on balances`() = runBlocking {
        val a = accounts.create("A")
        val category = categories.create("Misc", CategoryType.EXPENSE)
        ledger.create(transaction(100, "2024-01-01T10:00:00", a, category))
        categories.update(Category(category, CategoryType.INCOME, "Misc"))
        assertEquals(100, balance(a))
    }

    @Test
    fun `deleting an account or category cascades`() = runBlocking {
        val a = accounts.create("A")
        val b = accounts.create("B")
        val food = categories.create("Food", CategoryType.EXPENSE)
        ledger.create(transaction(100, "2024-01-01T10:00:00", a, food))
        ledger.create(transfer(500, "2024-01-01T10:00:00", b, a))
        schedules.create(transfer(500, "2024-01-01T10:00:00", b, a), null)
        schedules.create(transaction(500, "2024-01-01T10:00:00", b, food), null)

        accounts.delete(a)
        assertEquals(0, balance(b))
        assertTrue(ledger.allEntries().first().isEmpty())
        assertEquals(1, schedules.schedules.first().size)

        categories.delete(food)
        assertTrue(schedules.schedules.first().isEmpty())
    }

    @Test
    fun `paying a repeating schedule advances it and then finishes`() = runBlocking {
        val wallet = accounts.create("Wallet")
        val bills = categories.create("Bills", CategoryType.EXPENSE)
        val rent = transaction(1_000, "2024-01-31T00:00:00", wallet, bills)
        val id = schedules.create(rent, RepeatRule(RepeatFrequency.MONTHS, interval = 1, endAfter = 3))

        schedules.pay(id, rent)
        schedules.schedules.first().single().let {
            assertEquals(1, it.currentRepeatCount)
            assertEquals(dt("2024-02-29T00:00:00"), it.nextDate)
        }
        assertEquals(-1_000, balance(wallet))

        schedules.pay(id, rent)
        assertEquals(dt("2024-03-31T00:00:00"), schedules.schedules.first().single().nextDate)
        schedules.pay(id, rent)
        assertTrue("removed after its last occurrence", schedules.schedules.first().isEmpty())
        assertEquals(-3_000, balance(wallet))
    }

    @Test
    fun `paying a one-off transfer moves money and removes it`() = runBlocking {
        val a = accounts.create("A")
        val b = accounts.create("B")
        val id = schedules.create(transfer(4_000, "2024-01-02T00:00:00", a, b), null)
        schedules.pay(id, transfer(4_500, "2024-01-03T00:00:00", a, b))
        assertEquals(-4_500, balance(a))
        assertEquals(4_500, balance(b))
        assertTrue(schedules.schedules.first().isEmpty())
    }

    @Test
    fun `a rejected payment changes nothing`() = runBlocking {
        val wallet = accounts.create("Wallet")
        val other = accounts.create("Other")
        val misc = categories.create("Misc", CategoryType.EXPENSE)
        val draft = transaction(500, "2024-03-01T00:00:00", wallet, misc)
        val id = schedules.create(draft, null)

        val unknownAccount = transaction(500, "2024-03-01T00:00:00", 9_999, misc)
        val wrongKind = transfer(500, "2024-03-01T00:00:00", wallet, other)
        val sameAccount = transfer(500, "2024-03-01T00:00:00", wallet, wallet)
        listOf(unknownAccount, wrongKind, sameAccount).forEach {
            assertTrue(runCatching { schedules.pay(id, it) }.isFailure)
        }
        assertEquals(0, balance(wallet))
        assertEquals(id, schedules.schedules.first().single().id)
        assertNotEquals(0L, id)
    }

    @Test
    fun `data is stored in the same text formats as finance-tauri`() = runBlocking {
        val a = accounts.create("A")
        val food = categories.create("Food", CategoryType.EXPENSE)
        ledger.create(transaction(100, "2024-01-06T18:30:00", a, food))
        val stored = withContext(Dispatchers.IO) {
            database.query("SELECT t.date, c.categorytype FROM transactions t JOIN categories c", null).use {
                it.moveToFirst()
                it.getString(0) to it.getString(1)
            }
        }
        assertEquals("2024-01-06 18:30:00" to "expense", stored)
    }
}
