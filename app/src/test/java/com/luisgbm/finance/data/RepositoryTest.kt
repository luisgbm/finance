package com.luisgbm.finance.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luisgbm.finance.data.local.FinanceDatabase
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.data.repository.CategoryRepository
import com.luisgbm.finance.data.repository.CurrencyRepository
import com.luisgbm.finance.data.repository.LedgerRepository
import com.luisgbm.finance.data.repository.MissingRatesException
import com.luisgbm.finance.data.repository.ReportRepository
import com.luisgbm.finance.data.repository.ReportResult
import com.luisgbm.finance.data.repository.ScheduleRepository
import com.luisgbm.finance.domain.AccountLedger
import com.luisgbm.finance.domain.CurrencyPair
import com.luisgbm.finance.domain.LedgerView
import com.luisgbm.finance.domain.Money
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
import java.io.IOException
import java.time.Clock
import java.time.Duration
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

/** The repositories against a real SQLite database. */
@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    private lateinit var database: FinanceDatabase
    private lateinit var rates: FakeRates
    private lateinit var currencies: CurrencyRepository
    private var clock = Clock.fixed(Instant.parse("2024-01-15T12:00:00Z"), ZoneOffset.UTC)
    private lateinit var accounts: AccountRepository
    private lateinit var categories: CategoryRepository
    private lateinit var ledger: LedgerRepository
    private lateinit var schedules: ScheduleRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), FinanceDatabase::class.java,
        ).addCallback(FinanceDatabase.INITIAL_DATA).build()
        rates = FakeRates()
        currencies = CurrencyRepository(database.currencyDao(), rates, clock)
        accounts = AccountRepository(database.accountDao(), currencies)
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

    private fun reports() = ReportRepository(accounts, ledger, schedules, currencies, clock)

    private suspend fun statistics(options: ReportOptions) =
        reports().build(ReportKind.STATISTICS, options).result as ReportResult.Stats

    @Test
    fun `entries can be in another currency than their account`() = runBlocking {
        val wise = accounts.create("Wise", openingBalance = 10_000)
        val brazil = accounts.create("Brazil", currency = "BRL")
        val food = categories.create("Food", CategoryType.EXPENSE)
        val lunch = EntryDraft(
            175, "", dt("2024-01-01T10:00:00"), Movement.Transaction(wise, food, Money(1_000, "BRL")), exchangeRate = 0.175,
        )
        val id = ledger.create(lunch)
        ledger.create(
            EntryDraft(2_000, "", dt("2024-01-02T10:00:00"), Movement.Transfer(wise, brazil, 9_900), exchangeRate = 4.95),
        )
        assertEquals(10_000L - 175 - 2_000, balance(wise))
        assertEquals(9_900, balance(brazil))

        val (sent, paid) = ledger.entries(wise).first()
        assertEquals(Money(1_000, "BRL"), paid.other)
        assertEquals(Money(9_900, "BRL"), sent.other)
        val received = ledger.entries(brazil).first().single()
        assertEquals(listOf(9_900L, "BRL", Money(2_000, "USD")), listOf(received.value, received.currency, received.other))
        assertEquals(0.175, ledger.getTransaction(id)?.exchangeRate)

        ledger.update(id, lunch.copy(movement = Movement.Transaction(wise, food), exchangeRate = null))
        assertEquals(null, ledger.entries(wise).first().last().other)
    }

    @Test
    fun `an exchanged transfer can be scheduled, forecast and paid`() = runBlocking {
        val wise = accounts.create("Wise", openingBalance = 10_000)
        val brazil = accounts.create("Brazil", currency = "BRL")
        val move = EntryDraft(1_000, "", dt("2024-01-20T10:00:00"), Movement.Transfer(wise, brazil, 5_100), exchangeRate = 5.1)
        val id = schedules.create(move, null)
        val account = accounts.accounts.first().single { it.id == brazil }
        val ledgerView = AccountLedger.of(
            account, emptyList(), schedules.schedules.first(), LedgerView.FORECAST, dt("2024-01-15T12:00:00"),
        )
        assertEquals(5_100, ledgerView.total)
        assertEquals(Money(1_000, "USD"), ledgerView.forecast.single().other)
        schedules.pay(id, move)
        assertEquals(5_100, balance(brazil))
        assertEquals(9_000, balance(wise))
    }

    @Test
    fun `rates are fetched once a day and kept while offline`() = runBlocking {
        val usd = accounts.create("Dollars", openingBalance = 1_000)
        currencies.refreshRates()
        assertEquals("one currency needs no rates", emptyList<String>(), rates.requests)

        currencies.add("BRL")
        accounts.create("Reais", openingBalance = 1_000, currency = "BRL")
        assertEquals("not known yet", null, accounts.arrangement.first().netWorth)
        currencies.refreshRates()
        currencies.refreshRates()
        assertEquals(listOf("USD>BRL"), rates.requests)
        assertEquals(Money(1_200, "USD"), accounts.arrangement.first().netWorth)

        currencies.setMain("BRL")
        assertEquals(Money(6_000, "BRL"), accounts.arrangement.first().netWorth)

        rates.offline = true
        val tomorrow = CurrencyRepository(database.currencyDao(), rates, Clock.offset(clock, Duration.ofDays(1)))
        assertTrue(runCatching { tomorrow.refreshRates() }.exceptionOrNull() is IOException)
        assertEquals(Money(6_000, "BRL"), accounts.arrangement.first().netWorth)

        // A currency the service doesn't have must not be asked for over and over.
        rates.offline = false
        currencies.add("XOF")
        currencies.refreshRates()
        val count = rates.requests.size
        currencies.refreshRates()
        assertEquals(count, rates.requests.size)

        assertEquals("the main one stays", false, currencies.remove("BRL"))
        assertEquals("an account uses it", false, currencies.remove("USD"))
        accounts.delete(usd)
        assertEquals(true, currencies.remove("USD"))
    }

    @Test
    fun `small rates are worked out from the opposite one, which is more exact`() = runBlocking {
        rates.perUsd = mapOf("USD" to 1.0, "BRL" to 5.683)
        assertEquals(1 / 5.683, currencies.todaysRate(CurrencyPair("BRL", "USD")), 0.0)
        assertEquals(5.683, currencies.todaysRate(CurrencyPair("USD", "BRL")), 0.0)
    }

    @Test
    fun `reports convert to one currency`() = runBlocking {
        currencies.add("BRL")
        val dollars = accounts.create("Dollars", openingBalance = 1_000)
        val reais = accounts.create("Reais", currency = "BRL")
        val food = categories.create("Food", CategoryType.EXPENSE)
        ledger.create(transaction(100, "2024-01-01T10:00:00", dollars, food))
        ledger.create(transaction(500, "2024-01-02T10:00:00", reais, food))
        ledger.create(EntryDraft(200, "", dt("2024-01-03T10:00:00"), Movement.Transfer(dollars, reais, 1_000), exchangeRate = 5.0))
        schedules.create(EntryDraft(200, "", dt("2024-01-20T10:00:00"), Movement.Transfer(dollars, reais, 1_000), exchangeRate = 5.0), null)
        schedules.create(transaction(500, "2024-01-21T10:00:00", reais, food), null)

        assertTrue(runCatching { statistics(ReportOptions()) }.exceptionOrNull() is MissingRatesException)
        val onlyReais = reports().build(ReportKind.STATISTICS, ReportOptions(selectedIds = setOf(reais)))
        assertEquals("BRL" to false, onlyReais.currency to onlyReais.isConverted)
        // The scheduled transfer comes from dollars, but what arrives is in reais.
        val reaisForecast = statistics(ReportOptions(forecast = true, selectedIds = setOf(reais))).statistics
        assertEquals(500, reaisForecast.lowestNetWorth)
        assertEquals(1_500, reaisForecast.highestNetWorth)

        currencies.refreshRates()
        val report = reports().build(ReportKind.STATISTICS, ReportOptions())
        assertEquals("USD" to true, report.currency to report.isConverted)
        val stats = (report.result as ReportResult.Stats).statistics
        assertEquals(200, stats.expenses.total)
        assertEquals(800, stats.currentNetWorth)
        assertEquals(1_000, stats.highestNetWorth)
        assertEquals("a transfer is no loss", 800, stats.lowestNetWorth)

        val forecast = statistics(ReportOptions(forecast = true)).statistics
        assertEquals(100, forecast.expenses.total)
        assertEquals(700, forecast.lowestNetWorth)
        assertEquals(800, forecast.highestNetWorth)
    }

    @Test
    fun `reports leave pending entries out`() = runBlocking {
        val a = accounts.create("A")
        val food = categories.create("Food", CategoryType.EXPENSE)
        ledger.create(transaction(100, "2024-01-01T10:00:00", a, food))
        ledger.create(transaction(900, "2024-01-02T10:00:00", a, food).copy(pending = true))
        val result = statistics(ReportOptions())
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

        accounts.update(card, "Card", openingBalance = 0, currency = "USD")
        assertEquals(2_000, balance(card))
        assertEquals(Money(10_000, "USD"), accounts.arrangement.first().netWorth)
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

        accounts.update(b, "Bonds", openingBalance = 0, currency = "USD")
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
    fun `editing a repeating schedule keeps its payments unless its dates change`() = runBlocking {
        val a = accounts.create("A")
        val rent = categories.create("Rent", CategoryType.EXPENSE)
        val draft = transaction(100, "2024-01-31T10:00:00", a, rent)
        val rule = RepeatRule(RepeatFrequency.MONTHS, 1, endAfter = 12)
        val id = schedules.create(draft, rule)
        repeat(2) { schedules.pay(id, draft) }
        suspend fun progress() = schedules.schedules.first().single().let { it.currentRepeatCount to it.nextDate }
        val paid = 2 to dt("2024-03-31T10:00:00")

        schedules.update(id, draft.copy(value = 200, description = "New"), rule.copy(endAfter = 3))
        assertEquals(paid, progress())
        assertEquals(200, schedules.schedules.first().single().value)
        assertTrue(runCatching { schedules.update(id, draft, rule.copy(endAfter = 2)) }.isFailure)
        schedules.update(id, draft, rule.copy(endAfter = null))
        assertEquals(paid, progress())

        schedules.update(id, draft, rule.copy(interval = 2))
        assertEquals(0 to draft.date, progress())
        schedules.pay(id, draft)
        schedules.update(id, draft.copy(date = dt("2024-05-01T10:00:00")), rule.copy(interval = 2))
        assertEquals(0 to dt("2024-05-01T10:00:00"), progress())

        schedules.pay(id, draft)
        schedules.update(id, draft.copy(date = dt("2024-05-01T10:00:00")), null)
        assertEquals("only the next one is left", null to dt("2024-07-01T10:00:00"), progress())
    }

    @Test
    fun `skipping moves a schedule on without recording anything`() = runBlocking {
        val a = accounts.create("A")
        val rent = categories.create("Rent", CategoryType.EXPENSE)
        val first = dt("2024-01-31T10:00:00")
        val id = schedules.create(
            transaction(100, "2024-01-31T10:00:00", a, rent), RepeatRule(RepeatFrequency.MONTHS, 1, endAfter = 2),
        )
        assertEquals(false, schedules.schedules.first().single().isLast)
        repeat(2) { schedules.skip(id, first) }
        val next = schedules.schedules.first().single()
        assertEquals("only once per occurrence", 1 to dt("2024-02-29T10:00:00"), next.currentRepeatCount to next.nextDate)
        assertEquals(true, next.isLast)
        schedules.skip(id, next.nextDate)
        assertEquals(0, schedules.schedules.first().size)
        assertEquals(0, ledger.allEntries().first().size)
        assertEquals(0, balance(a))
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
    fun `data is stored in the same text formats as the desktop app`() = runBlocking {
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
