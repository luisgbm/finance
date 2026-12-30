package com.luisgbm.finance.domain

import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.EntryType
import com.luisgbm.finance.domain.model.LedgerEntry
import com.luisgbm.finance.domain.model.RepeatFrequency
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountLedgerTest {
    private val now = dt("2024-06-15T12:00")
    private val account = Account(1, "Card", balance = 1_000)
    private var nextId = 1L

    private fun entry(date: String, value: Long, type: EntryType = EntryType.EXPENSE, pending: Boolean = false) =
        LedgerEntry(nextId++, value, "", dt(date), type, 1, "C", 1, "Card", null, pending)

    private val entries = listOf(
        entry("2024-07-01T00:00", 1),
        entry("2024-06-14T00:00", 200, pending = true),
        entry("2024-06-13T00:00", 50, EntryType.TRANSFER_INCOME, pending = true),
        entry("2024-06-02T00:00", 2),
        entry("2024-05-02T00:00", 3),
    )
    private val schedules = listOf(
        schedule("2024-06-20T00:00", 10, frequency = RepeatFrequency.WEEKS),
        schedule("2024-07-15T23:59", 500, CategoryType.INCOME),
        schedule("2024-07-16T00:00", 7_777),
        schedule("2024-06-10T00:00", 30),
        schedule("2024-06-21T00:00", 100, transferTo = 2),
        schedule("2024-06-22T00:00", 40, account = 2, transferTo = 1),
        schedule("2024-06-20T00:00", 9_999, account = 3),
    )

    private fun show(view: LedgerView) = AccountLedger.of(account, entries, schedules, view, now)

    @Test
    fun `cleared leaves pending entries out and groups the rest by month`() {
        val ledger = show(LedgerView.CLEARED)
        assertEquals(1_000, ledger.total)
        assertEquals(emptyList<LedgerEntry>(), ledger.pending + ledger.forecast)
        assertEquals(
            listOf("2024-07" to 1L, "2024-06" to 2L, "2024-05" to 3L),
            ledger.cleared.map { (month, entries) -> month.toString() to entries.single().value },
        )
    }

    @Test
    fun `pending adds the pending entries to the list and the total`() {
        val ledger = show(LedgerView.PENDING)
        assertEquals(1_000L - 200 + 50, ledger.total)
        assertEquals(listOf(200L, 50L), ledger.pending.map { it.value })
        assertEquals(emptyList<LedgerEntry>(), ledger.forecast)
        assertEquals(3, ledger.cleared.size)
    }

    @Test
    fun `forecast adds this account's schedules for the next 30 days on top of pending`() {
        val ledger = show(LedgerView.FORECAST)
        assertEquals(
            listOf(
                "2024-07-15T23:59" to 500L,
                "2024-07-11T00:00" to -10L,
                "2024-07-04T00:00" to -10L,
                "2024-06-27T00:00" to -10L,
                "2024-06-22T00:00" to 40L,
                "2024-06-21T00:00" to -100L,
                "2024-06-20T00:00" to -10L,
                "2024-06-10T00:00" to -30L,
            ),
            ledger.forecast.map { it.date.toString() to it.value * it.type.sign },
        )
        assertEquals(850L + 500 - 40 + 40 - 100 - 30, ledger.total)
    }
}
