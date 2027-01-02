package com.luisgbm.finance.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeUp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luisgbm.finance.MainActivity
import com.luisgbm.finance.data.FakeRates
import com.luisgbm.finance.data.local.FinanceDatabase
import com.luisgbm.finance.data.remote.ExchangeRates
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.data.repository.CategoryRepository
import com.luisgbm.finance.data.repository.LedgerRepository
import com.luisgbm.finance.data.repository.ScheduleRepository
import com.luisgbm.finance.di.NetworkModule
import com.luisgbm.finance.di.StorageModule
import com.luisgbm.finance.domain.AccountArrangement
import com.luisgbm.finance.domain.Money
import com.luisgbm.finance.domain.dt
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.EntryDraft
import com.luisgbm.finance.domain.model.Movement
import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.model.RepeatRule
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [StorageModule::class, NetworkModule::class])
object TestStorageModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): FinanceDatabase =
        Room.inMemoryDatabaseBuilder(context, FinanceDatabase::class.java)
            .addCallback(FinanceDatabase.INITIAL_DATA).build()

    @Provides
    @Singleton
    fun fakeRates() = FakeRates()

    @Provides
    fun exchangeRates(fake: FakeRates): ExchangeRates = fake

    @Provides
    @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { File(context.cacheDir, "${UUID.randomUUID()}.preferences_pb") }

    @Provides
    fun clock(): Clock = Clock.fixed(Instant.parse("2024-06-15T12:00:00Z"), ZoneOffset.UTC)
}

/** Drives the whole app, from the screens down to SQLite. Screenshots go to build/screenshots. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class FinanceAppTest {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var accounts: AccountRepository
    @Inject lateinit var categories: CategoryRepository
    @Inject lateinit var ledger: LedgerRepository
    @Inject lateinit var schedules: ScheduleRepository
    @Inject lateinit var rates: FakeRates

    @Before
    fun setUp() = hilt.inject()

    private fun waitFor(text: String, substring: Boolean = false, icon: Boolean = false) = try {
        val matcher = if (icon) hasContentDescription(text) else hasText(text, substring)
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: ComposeTimeoutException) {
        throw AssertionError("'$text' did not appear on:\n${compose.onAllNodes(isRoot()).printToString(maxDepth = 50)}", e)
    }

    private fun tap(text: String) {
        waitFor(text)
        compose.onAllNodesWithText(text).onLast().performClick()
    }

    private fun tapIcon(description: String) = compose.onNodeWithContentDescription(description).performClick()

    private fun type(label: String, text: String) =
        compose.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextInput(text)

    private fun choose(field: String, option: String) {
        compose.onNodeWithText(field).performScrollTo().performClick()
        tap(option)
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val file = File("build/screenshots/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun seed() = runBlocking {
        val checking = accounts.create("Checking")
        val savings = accounts.create("Savings")
        val card = accounts.create("Credit Card")
        val salary = categories.create("Salary", CategoryType.INCOME)
        val expenses = listOf("Rent", "Groceries", "Transport", "Dining", "Health", "Clothes", "Gifts", "Pets", "Books")
            .associateWith { categories.create(it, CategoryType.EXPENSE) }
        suspend fun add(value: Long, date: String, account: Long, category: Long, note: String = "") =
            ledger.create(EntryDraft(value, note, dt(date), Movement.Transaction(account, category)))
        for (month in 1..6) {
            add(420_000, "2024-0$month-05T09:00:00", checking, salary, "Salary")
            add(150_000, "2024-0$month-06T09:00:00", checking, expenses.getValue("Rent"))
            expenses.values.drop(1).forEachIndexed { i, id ->
                add(48_000L / (i + 1) + month * 1_100, "2024-0$month-1${i % 5}T18:30:00", card, id)
            }
            ledger.create(
                EntryDraft(80_000, "Monthly saving", dt("2024-0$month-07T10:00:00"), Movement.Transfer(checking, savings)),
            )
        }
        schedules.create(
            EntryDraft(150_000, "Rent", dt("2024-06-06T09:00:00"), Movement.Transaction(checking, expenses.getValue("Rent"))),
            RepeatRule(RepeatFrequency.MONTHS, 1, endAfter = 12),
        )
        schedules.create(
            EntryDraft(420_000, "Salary", dt("2024-07-05T09:00:00"), Movement.Transaction(checking, salary)),
            RepeatRule(RepeatFrequency.MONTHS, 1, endAfter = null),
        )
        schedules.create(EntryDraft(80_000, "", dt("2024-06-15T18:00:00"), Movement.Transfer(checking, savings)), null)
    }

    @Test
    fun `starting from nothing, records an expense`() {
        waitFor("No accounts yet. Tap + to add your first one.")
        tapIcon("Add")
        tap("New account")
        tapIcon("Save")
        compose.onNodeWithText("Account name is required").assertIsDisplayed()
        type("Account Name", "Wallet")
        tapIcon("Save")
        waitFor("Wallet")

        tap("Settings")
        tap("Categories")
        tapIcon("New category")
        type("Category Name", "Food")
        tapIcon("Save")
        waitFor("Food")

        tap("Home")
        tap("Wallet")
        tapIcon("New transaction")
        waitFor("Value")
        tapIcon("Save")
        waitFor("Value is required")
        type("Value", "12,50")
        choose("Type", "Expense")
        choose("Category", "Food")
        screenshot("transaction-form")
        tapIcon("Save")
        waitFor("-$12.50")
        compose.onNodeWithText("Category: Food (Expense)", substring = true).assertExists()

        tap("$12.50")
        waitFor("Edit Transaction")
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        tap("Delete permanently")
        waitFor("No cleared transactions yet. Tap + to add one.")
    }

    @Test
    fun `content stays clear of the system bars`() {
        waitFor("No accounts yet. Tap + to add your first one.")
        // Landscape-like: status bar on top, navigation buttons on the left.
        val bars = Insets.of(150, 120, 0, 0)
        compose.runOnUiThread {
            val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.systemBars(), bars).build()
            ViewCompat.dispatchApplyWindowInsets(compose.activity.window.decorView, insets)
        }
        val title = compose.onNodeWithText("Net worth").fetchSemanticsNode().boundsInRoot
        assertTrue("title top is ${title.top}", title.top >= bars.top)
        assertTrue("title left is ${title.left}", title.left >= bars.left)
        val content = compose.onNodeWithText("No accounts yet", substring = true).fetchSemanticsNode().boundsInRoot
        assertTrue("content left is ${content.left}", content.left >= bars.left)
    }

    @Test
    fun `paying a due schedule records it and moves it on`() {
        seed()
        waitFor("Checking")
        screenshot("accounts")
        tap("Schedule")
        waitFor("Due")
        // Overdue and July rent.
        waitFor("$3,000.00")
        compose.onNodeWithText("Next 30 days").assertIsDisplayed()
        compose.onNodeWithText("Jun 6, 2024").assertIsDisplayed()
        screenshot("schedules")
        compose.onNodeWithText("Payment: 1 of 12", substring = true).assertExists()
        compose.onAllNodesWithText("$1,500.00").onFirst().performClick()
        waitFor("Pay Scheduled Transaction")
        tapIcon("Save")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Payment: 2 of 12", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        tap("Home")
        tap("Checking")
        waitFor("$800.00")
        compose.onAllNodesWithText("Transfer to: Savings", substring = true).onFirst().assertExists()
        screenshot("ledger")
    }

    @Test
    fun `a repeating transfer can be scheduled`() {
        seed()
        tap("Schedule")
        waitFor("Due")
        tapIcon("New scheduled transaction")
        tap("Transfer")
        waitFor("To")
        type("Value", "25")
        choose("To", "Savings")
        choose("From", "Credit Card")
        compose.onNodeWithText("Repeat").performScrollTo().performClick()
        choose("Frequency", "Weeks")
        type("Interval", "2")
        compose.onNodeWithText("Infinite Repeat").performScrollTo().performClick()
        screenshot("schedule-form")
        tapIcon("Save")
        waitFor("Scheduled transactions")
        waitFor("$25.00")
        compose.onNodeWithText("From: Credit Card", substring = true).assertExists()
    }

    @Test
    fun `cashflow and statistics reports`() {
        seed()
        tap("Reports")
        waitFor("Cashflow")
        screenshot("reports")
        tap("Cashflow")
        waitFor("All accounts")
        tap("All accounts")
        tap("Deselect all")
        tapIcon("Back")
        waitFor("No accounts selected")
        tapIcon("Show report")
        waitFor("Please select at least one account for this report.")
        tap("OK")
        tap("No accounts selected")
        tap("Checking")
        tapIcon("Back")
        waitFor("1 of 3 accounts")
        screenshot("report-options")
        tapIcon("Show report")
        waitFor("Historical · Months · Last 6 months")
        waitFor("$4,200.00")
        tapIcon("Jun 2024\nIncomes: $4,200.00 · Expenses: $1,500.00")
        screenshot("cashflow")

        tapIcon("Back")
        waitFor("Breakdown")
        choose("Breakdown", "Weeks")
        waitFor("Weeks")
        tapIcon("Show report")
        waitFor("Historical · Weeks · Last 6 months")
        waitFor("01/01/2024")
        compose.onNodeWithContentDescription("10/06/2024", substring = true).assertIsDisplayed()
        screenshot("cashflow-weeks")

        tapIcon("Back")
        waitFor("1 of 3 accounts")
        tapIcon("Back")
        tap("Statistics")
        waitFor("All accounts")
        tap("Forecast")
        waitFor("Next 3 months")
        tapIcon("Show report")
        waitFor("Forecast · Next 3 months")
        waitFor("Net worth")
        screenshot("statistics")
    }

    @Test
    fun `category reports`() {
        seed()
        tap("Reports")
        tap("Compare Expense Categories")
        waitFor("All categories")
        tapIcon("Show report")
        waitFor("Rent")
        waitFor("$9,000.00")
        screenshot("pie")
        tapIcon("Back")
        waitFor("Chart type")
        choose("Chart type", "Bar")
        waitFor("Bar")
        tapIcon("Show report")
        waitFor("$9,000.00")
        screenshot("bars")
    }

    private fun y(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.center.y

    /** Drags by the handle until the row is just past the middle of [target]. */
    private fun drag(name: String, target: String) {
        val handle = compose.onNodeWithTag("drag $name", useUnmergedTree = true)
        val distance = y(target) - handle.fetchSemanticsNode().boundsInRoot.center.y
        handle.performTouchInput { down(center) }
        repeat(20) {
            handle.performTouchInput { moveBy(Offset(0f, distance * 1.1f / 20)) }
            compose.waitForIdle()
        }
        screenshot("dragging-${name.lowercase()}")
        handle.performTouchInput { up() }
        compose.waitForIdle()
    }

    /** Picks a row up and puts it back, moving only enough to start a drag. */
    private fun nudge(name: String) {
        compose.onNodeWithTag("drag $name", useUnmergedTree = true).performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(0f, 10f)) }
            up()
        }
        compose.waitForIdle()
    }

    private fun layout() = runBlocking {
        accounts.arrangement.first().sections.map { it.group?.name to it.accounts.map { account -> account.name } }
    }

    @Test
    fun `an account can start with a balance`() {
        waitFor("Net worth")
        tapIcon("Add")
        tap("New account")
        type("Account Name", "Card")
        type("Opening Balance", "12x")
        tapIcon("Save")
        compose.onNodeWithText("Enter a valid amount").assertIsDisplayed()
        val field = compose.onNode(hasText("Opening Balance") and hasSetTextAction())
        field.performTextReplacement("")
        tapIcon("Change sign")
        field.performTextInput("250")
        tapIcon("Change sign")
        field.performTextInput(",7")
        tapIcon("Change sign")
        field.performTextInput("5")
        waitFor("-250,75")
        screenshot("account-form")
        tapIcon("Save")
        waitFor("Card")
        assertEquals(-25_075L, runBlocking { accounts.accounts.first().single().balance })

        tapIcon("Edit accounts and groups")
        tapIcon("Edit Card")
        waitFor("-250.75")
        tapIcon("Change sign")
        tapIcon("Save")
        waitFor("No group")
        assertEquals(25_075L, runBlocking { accounts.accounts.first().single().balance })
    }

    private fun search(text: String) {
        val field = compose.onNode(hasSetTextAction())
        // Not a click: Robolectric can't show the magnifier that touching a text field prepares.
        field.requestFocus()
        field.performTextReplacement(text)
        compose.waitForIdle()
    }

    private fun assertGone(text: String) {
        compose.waitForIdle()
        compose.onNodeWithText(text).assertDoesNotExist()
    }

    @Test
    fun `schedules can be searched and filtered by type`() {
        seed()
        tap("Schedule")
        waitFor("$1,500.00")
        screenshot("schedules-search")
        compose.onNode(hasSetTextAction()).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithText("You can also search by amount", substring = true).assertIsDisplayed()
        assertGone("$1,500.00")
        screenshot("search-help")

        search("salary")
        waitFor("$4,200.00")
        assertGone("$1,500.00")
        search("<1000")
        waitFor("$800.00")
        assertGone("$4,200.00")
        search("nothing like this")
        waitFor("No matches.")
        tap("Cancel")
        waitFor("$1,500.00")
        assertGone("Cancel")

        tapIcon("Filter by type")
        waitFor("Transfers")
        screenshot("search-types")
        tap("Expenses")
        waitFor("$1,500.00")
        assertGone("$4,200.00")
        assertGone("$800.00")
        search("rent")
        screenshot("search-results")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitFor("Search")
        assertGone("$4,200.00")
        compose.onNodeWithText("Expenses").assertIsDisplayed()
    }

    @Test
    fun `an account can be searched in each view`() {
        seed()
        tap("Checking")
        waitFor("This Month")
        search("savings")
        assertGone("$4,200.00")
        compose.onAllNodesWithText("$800.00").onFirst().assertIsDisplayed()
        compose.onNodeWithText("$11,400.00").assertIsDisplayed()
        screenshot("ledger-search")
        search("=4200")
        assertGone("$800.00")
        tap("Forecast")
        compose.waitForIdle()
        compose.onNode(hasText("Forecast") and isHeading()).assertIsDisplayed()
        compose.onNode(hasText("Pending") and isHeading()).assertDoesNotExist()
        search("=1.23")
        waitFor("No matches in the Forecast view.")
    }

    @Test
    fun `accounts can be grouped and reordered by dragging`() {
        seed()
        waitFor("Net worth")
        waitFor("$6,524.58")
        for (group in listOf("Investments", "Cards")) {
            tapIcon("Add")
            tap("New group")
            type("Group Name", group)
            tapIcon("Save")
            waitFor(group)
        }
        compose.onAllNodesWithText("No accounts in this group", substring = true).onFirst().assertIsDisplayed()

        tapIcon("Edit accounts and groups")
        waitFor("No group")
        drag("Credit Card", "Cards")
        assertEquals(listOf(null to listOf("Checking", "Savings"), "Investments" to emptyList(), "Cards" to listOf("Credit Card")), layout())
        drag("Savings", "Investments")
        val beforeNudge = layout()
        nudge("Investments")
        nudge("Cards")
        assertEquals("picking a group up must not move it", beforeNudge, layout())
        drag("Cards", "Investments")
        assertEquals(listOf(null to listOf("Checking"), "Cards" to listOf("Credit Card"), "Investments" to listOf("Savings")), layout())
        drag("Savings", "Checking")
        assertEquals(listOf(null to listOf("Savings", "Checking"), "Cards" to listOf("Credit Card"), "Investments" to emptyList()), layout())
        screenshot("arrange")

        tapIcon("Edit Investments")
        compose.onNode(hasText("Group Name") and hasSetTextAction()).performTextReplacement("Long term")
        tapIcon("Save")
        waitFor("Long term")
        tapIcon("Edit Cards")
        compose.onNodeWithText("Delete").performClick()
        tap("Delete permanently")
        waitFor("No group")
        drag("Checking", "Long term")
        tapIcon("Finish editing")
        waitFor("Net worth")
        compose.onNodeWithTag("drag Checking", useUnmergedTree = true).assertDoesNotExist()
        assertEquals(listOf(null to listOf("Savings", "Credit Card"), "Long term" to listOf("Checking")), layout())
        screenshot("groups")
    }

    @Test
    fun `an account shows cleared, pending and forecast entries`() {
        seed()
        tap("Checking")
        waitFor("This Month")
        waitFor("$11,400.00")
        compose.onNodeWithText("Cleared").assertIsSelected()
        screenshot("ledger-cleared")

        // Flag the newest entry, the transfer to Savings, as pending.
        compose.onAllNodesWithText("$800.00").onFirst().performClick()
        waitFor("Edit Transfer")
        compose.onNodeWithText("Pending", substring = true).performScrollTo().performClick()
        screenshot("pending-switch")
        tapIcon("Save")
        waitFor("$12,200.00")

        tap("Pending")
        waitFor("$11,400.00")
        compose.onNode(hasText("Pending") and isHeading()).assertIsDisplayed()
        screenshot("ledger-pending")

        // Overdue and July rent, July salary and the transfer due today.
        tap("Forecast")
        waitFor("$11,800.00")
        compose.onNode(hasText("Forecast") and isHeading()).assertIsDisplayed()
        screenshot("ledger-forecast")

        // The other account's side of the pending transfer.
        tapIcon("Back")
        tap("Savings")
        waitFor("$4,000.00")
    }

    private fun fieldText(label: String) =
        compose.onNode(hasText(label) and hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun replace(label: String, text: String) =
        compose.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextReplacement(text)

    private fun waitForField(label: String, text: String) = compose.waitUntil(10_000) {
        compose.onAllNodes(hasText(label) and hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() && fieldText(label) == text
    }

    @Test
    fun `amounts can be in other currencies`() {
        runBlocking { categories.create("Food", CategoryType.EXPENSE) }
        tap("Settings")
        tap("Currencies")
        waitFor("USD (US Dollar)")
        tapIcon("Add currency")
        type("Search", "brazil")
        screenshot("currency-add")
        tap("BRL (Brazilian Real)")
        waitFor("Main currency")
        waitFor("BRL (Brazilian Real)")
        screenshot("currencies")

        tap("Home")
        for ((name, currency) in listOf("Wise" to "USD (US Dollar)", "Nubank" to "BRL (Brazilian Real)")) {
            tapIcon("Add")
            tap("New account")
            type("Account Name", name)
            tapIcon("Save")
            compose.onNodeWithText("Currency is required").assertIsDisplayed()
            choose("Currency", currency)
            type("Opening Balance", "100")
            screenshot("account-currency")
            tapIcon("Save")
            waitFor(name)
        }
        waitFor("R$100.00")
        waitFor("$120.00")

        // An expense in the other currency, with a slow answer about the rate.
        tap("Wise")
        tapIcon("New transaction")
        waitFor("Value")
        type("Value", "10")
        choose("Type", "Expense")
        choose("Category", "Food")
        assertGone("Exchange rate")
        val gate = CompletableDeferred<Unit>()
        rates.gate = gate
        tapIcon("Currency: USD")
        waitFor("To manage currencies, go to Settings.")
        screenshot("currency-picker")
        tap("BRL (Brazilian Real)")
        waitFor("Getting today's exchange rate…")
        gate.complete(Unit)
        waitForField("Exchange rate", "0.2")
        assertGone("Getting today's exchange rate…")
        assertEquals("2.00", fieldText("Value (USD)"))
        screenshot("exchange")
        replace("Exchange rate", "0.3")
        assertEquals("3.00", fieldText("Value (USD)"))
        replace("Value (USD)", "2.50")
        assertEquals("0.25", fieldText("Exchange rate"))
        tapIcon("Get today's exchange rate")
        waitForField("Value (USD)", "2.00")
        replace("Value (USD)", "2.50")
        tapIcon("Save")
        waitFor("$97.50")
        compose.onNodeWithText("Original value: R$10.00", substring = true).assertExists()
        screenshot("ledger-currency")
        tap("$2.50")
        waitForField("Exchange rate", "0.25")
        assertEquals("a saved rate is kept", "2.50", fieldText("Value (USD)"))
        tapIcon("Back")

        // A transfer while offline.
        rates.offline = true
        tapIcon("New transaction")
        tap("Transfer")
        type("Value", "20")
        assertGone("Exchange rate")
        choose("To", "Nubank")
        waitFor("Today's exchange rate could not be found", substring = true)
        screenshot("exchange-failed")
        tap("OK")
        tapIcon("Save")
        waitFor("Enter a valid exchange rate")
        type("Value (BRL)", "99")
        assertEquals("4.95", fieldText("Exchange rate"))
        screenshot("exchange-transfer")
        tapIcon("Save")
        waitFor("$77.50")
        compose.onNodeWithText("Received: R$99.00", substring = true).assertExists()
        tapIcon("Back")
        tap("Nubank")
        waitFor("R$199.00")
        compose.onNodeWithText("Sent: $20.00", substring = true).assertExists()
        tapIcon("Back")
        waitFor("Net worth")
        screenshot("accounts-currencies")

        tap("Reports")
        tap("Compare Expense Categories")
        waitFor("All categories")
        tapIcon("Show report")
        waitFor("at the latest exchange rates", substring = true)

        tap("Settings")
        tapIcon("Options for BRL")
        tap("Remove")
        waitFor("BRL can't be removed because an account uses it.")
        tap("OK")
        tapIcon("Options for BRL")
        tap("Make main currency")
        waitFor("Options for USD", icon = true)
        tap("Home")
        waitFor("R$586.50")
    }

    @Test
    fun `paying a schedule uses today's rate`() {
        runBlocking {
            val wallet = accounts.create("Wallet")
            val fun_ = categories.create("Streaming", CategoryType.EXPENSE)
            schedules.create(
                EntryDraft(300, "", dt("2024-06-01T10:00:00"), Movement.Transaction(wallet, fun_, Money(1_000, "BRL")), exchangeRate = 0.3),
                null,
            )
        }
        tap("Schedule")
        waitFor("Original value: R$10.00", substring = true)
        compose.onNodeWithText("Original value: R$10.00", substring = true).performClick()
        waitForField("Value (USD)", "2.00")
        rates.offline = true
        tapIcon("Get today's exchange rate")
        waitFor("Today's exchange rate could not be found", substring = true)
        tap("OK")
        assertEquals("the last rate is kept", "0.2", fieldText("Exchange rate"))
        tapIcon("Save")
        waitFor("Nothing scheduled. Tap + to plan a transaction or transfer.")
        tap("Home")
        waitFor("-$2.00")
    }

    /** Answers the system file picker that is currently open. */
    private fun pickFile(file: File) {
        compose.waitForIdle()
        val activity = shadowOf(compose.activity)
        val picker = activity.nextStartedActivityForResult
        compose.runOnUiThread {
            activity.receiveResult(picker.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
        }
    }

    private fun waitForToast(text: String) = compose.waitUntil(10_000) {
        compose.waitForIdle()
        ShadowToast.getTextOfLatestToast() == text
    }

    @Test
    fun `data can be exported and imported from settings`() {
        seed()
        val file = File.createTempFile("export", ".db")
        // Leave an entry open for editing on the Home tab.
        tap("Checking")
        waitFor("$800.00")
        compose.onAllNodesWithText("$800.00").onFirst().performClick()
        waitFor("Edit Transfer")

        tap("Settings")
        waitFor("Export data")
        screenshot("settings")
        tap("Export data")
        pickFile(file)
        waitForToast("Data exported")

        runBlocking { accounts.create("Added after the export") }
        tap("Import data")
        pickFile(file)
        waitFor("Replace all data?")
        compose.onNodeWithText("3 accounts, 10 categories, 60 transactions, 6 transfers", substring = true)
            .assertIsDisplayed()
        screenshot("import-confirmation")
        tap("Cancel")
        tap("Import data")
        pickFile(file)
        tap("Replace")

        // Back on the accounts list, not on the entry that was being edited.
        waitFor("Net worth")
        waitFor("Savings")
        waitForToast("Data imported")
        compose.onNodeWithText("Added after the export").assertDoesNotExist()

        tap("Settings")
        file.writeText("holiday photo")
        tap("Import data")
        pickFile(file)
        waitFor("This file isn't a Finance database.")
        file.delete()
    }

    @Test
    fun `the search bar scrolls away with the entries`() {
        seed()
        tap("Checking")
        waitFor("This Month")
        val field = compose.onNode(hasSetTextAction())
        field.assertIsDisplayed()
        val list = compose.onNode(hasScrollToIndexAction())
        search("salary")
        list.performTouchInput { swipeUp() }
        compose.onNode(hasText("Search") and hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("Cleared").assertIsDisplayed()
        screenshot("ledger-scrolled")

        // Another view starts at the top again, and going back ends the search before leaving.
        tap("Forecast")
        compose.waitForIdle()
        field.assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitFor("Search")
        waitFor("Forecast")

        list.performTouchInput { swipeUp() }
        compose.waitForIdle()
        field.assertDoesNotExist()
        compose.onNodeWithText("Cleared").assertIsDisplayed()

        tap("Schedule")
        waitFor("Due")
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
    }

    @Test
    fun `tapping twice opens a screen only once`() {
        seed()
        tap("Schedule")
        waitFor("Due")
        // Both taps arrive before the screen could be redrawn, as on a busy device.
        val card = compose.onNode(hasClickAction() and hasAnyDescendant(hasText("$1,500.00"))).fetchSemanticsNode()
        compose.runOnUiThread { repeat(2) { card.config[SemanticsActions.OnClick].action?.invoke() } }
        waitFor("Pay Scheduled Transaction")
        tapIcon("Save")
        // A second form would offer to pay the same occurrence again.
        waitFor("Scheduled transactions")
        compose.waitForIdle()
        compose.onNodeWithText("Pay Scheduled Transaction").assertDoesNotExist()
        compose.onNodeWithText("Payment: 2 of 12", substring = true).assertExists()
    }

    @Test
    fun `correcting a schedule keeps its payments`() {
        seed()
        tap("Schedule")
        waitFor("Due")
        compose.onAllNodesWithText("$1,500.00").onFirst().performClick()
        waitFor("Pay Scheduled Transaction")
        tapIcon("Save")
        waitFor("Payment: 2 of 12", substring = true)
        compose.onAllNodes(hasContentDescription("More options")).onLast().performClick()
        tap("Edit")
        waitFor("Edit Scheduled Transaction")
        val warning = "the payments already made"
        replace("Interval", "3")
        compose.onNodeWithText(warning, substring = true).assertExists()
        screenshot("schedule-starts-over")
        replace("Interval", "1")
        compose.onNodeWithText(warning, substring = true).assertDoesNotExist()
        replace("Description", "Corrected")
        tapIcon("Save")
        waitFor("Description: Corrected", substring = true)
        compose.onNodeWithText("Payment: 2 of 12", substring = true).assertExists()
    }

    @Test
    fun `an occurrence can be skipped from the menu`() {
        seed()
        tap("Schedule")
        waitFor("Due")
        compose.onAllNodes(hasContentDescription("More options")).onFirst().performClick()
        waitFor("Skip")
        screenshot("schedule-menu")
        tap("Skip")
        waitFor("Payment: 2 of 12", substring = true)
        assertGone("Due")

        // The transfer happens only once, and is now the first in the list.
        compose.onAllNodes(hasContentDescription("More options")).onFirst().performClick()
        tap("Skip")
        waitFor("Skip and remove?")
        screenshot("schedule-skip-last")
        tap("Cancel")
        compose.onNodeWithText("$800.00").assertExists()
        compose.onAllNodes(hasContentDescription("More options")).onFirst().performClick()
        tap("Skip")
        tap("Remove")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("$800.00").fetchSemanticsNodes().isEmpty() }
        assertEquals("nothing was recorded", 72, runBlocking { ledger.allEntries().first().size })
    }

    @Test
    fun `tapping a group's header collapses and expands it`() {
        seed()
        runBlocking {
            accounts.createGroup("Bank")
            val sections = accounts.arrangement.first().sections
            val (moved, left) = sections[0].accounts.partition { it.name != "Credit Card" }
            accounts.arrange(AccountArrangement(listOf(sections[0].copy(accounts = left), sections[1].copy(accounts = moved))))
        }
        fun waitUntilGone(text: String) =
            compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
        waitFor("Bank")
        waitFor("Savings")
        screenshot("group-expanded")
        tap("Bank")
        waitUntilGone("Savings")
        compose.onNodeWithText("Credit Card").assertIsDisplayed()
        screenshot("group-collapsed")

        compose.activityRule.scenario.recreate()
        waitFor("Bank")
        waitUntilGone("Savings")
        tap("Bank")
        waitFor("Savings")
        tap("Savings")
        waitFor("This Month")
    }

    @Test
    fun `deleting the last account ends editing`() {
        runBlocking { accounts.create("Old") }
        waitFor("Old")
        tapIcon("Edit accounts and groups")
        tapIcon("Edit Old")
        compose.onNodeWithText("Delete").performClick()
        tap("Delete permanently")
        waitFor("No accounts yet. Tap + to add your first one.")
        tapIcon("Add")
        tap("New account")
        type("Account Name", "New")
        tapIcon("Save")
        waitFor("New")
        compose.onNodeWithContentDescription("Finish editing").assertDoesNotExist()
    }

    @Test
    fun `accessibility services can open the date picker`() {
        seed()
        tap("Checking")
        tapIcon("New transaction")
        waitFor("Date/Time")
        compose.onNodeWithText("Date/Time").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor("Next")
    }

    /** Of the bottom left corner of the list, which is nothing but background. */
    private fun backgroundIsDark(): Boolean {
        compose.waitForIdle()
        val image = compose.onNode(hasScrollToIndexAction()).captureToImage().asAndroidBitmap()
        return android.graphics.Color.luminance(image.getPixel(4, image.height - 4)) < 0.5
    }

    @Test
    fun `the period in the schedule title can be chosen in settings`() {
        seed()
        tap("Schedule")
        waitFor("Next 30 days")
        tap("Settings")
        tap("Upcoming expenses")
        waitFor("180 days")
        screenshot("upcoming-period")
        tap("90 days")
        waitFor("Next 90 days", substring = true)
        screenshot("settings-period")
        tap("Schedule")
        waitFor("Next 90 days")
        // Rent in June, which is overdue, July, August and September.
        waitFor("$6,000.00")
        screenshot("schedules-90")
    }

    @Test
    fun `the theme can be chosen in settings`() {
        tap("Settings")
        waitFor("System settings")
        assertEquals("the device's theme is light", false, backgroundIsDark())
        tap("Theme")
        waitFor("Dark")
        compose.onNode(hasText("System settings") and isSelectable()).assertIsSelected()
        screenshot("theme")
        tap("Dark")
        waitFor("Dark")
        assertGone("System settings")
        assertEquals(true, backgroundIsDark())
        screenshot("dark-settings")
        compose.activityRule.scenario.recreate()
        waitFor("Dark")
        assertEquals(true, backgroundIsDark())
        tap("Theme")
        tap("Light")
        waitFor("Light")
        assertGone("Dark")
        assertEquals(false, backgroundIsDark())
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    fun `dark theme`() {
        seed()
        waitFor("Checking")
        screenshot("dark-accounts")
        tap("Checking")
        waitFor("This Month")
        screenshot("dark-ledger")
        tap("Schedule")
        waitFor("Due")
        screenshot("dark-schedules")
        tap("Reports")
        tap("Expense Category Over Time")
        waitFor("All categories")
        tapIcon("Show report")
        waitFor("Historical · Months · Last 6 months")
        screenshot("dark-over-time")
    }
}
