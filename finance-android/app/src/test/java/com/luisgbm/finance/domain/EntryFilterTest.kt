package com.luisgbm.finance.domain

import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.EntryType
import com.luisgbm.finance.domain.model.LedgerEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryFilterTest {
    private fun entry(
        value: Long, description: String, type: EntryType, category: String? = null, other: String? = null,
        pending: Boolean = false,
    ) = LedgerEntry(value, value, description, dt("2024-06-01T00:00"), type, null, category, 1, "Wallet", other, pending)

    private val entries = listOf(
        entry(500, "Pão", EntryType.EXPENSE, category = "Alimentação"),
        entry(90_000, "June", EntryType.INCOME, category = "Salary"),
        entry(100_000, "", EntryType.TRANSFER_EXPENSE, other = "Savings"),
        entry(110_001, "Gift", EntryType.TRANSFER_INCOME, other = "Bank"),
    )

    private fun find(query: String, type: TypeFilter = TypeFilter.ALL) =
        entries.filter(EntryFilter(query, type)::matches).map { it.value }

    @Test
    fun `text is found in descriptions, categories and the other account`() {
        assertEquals(listOf(500L), find(" pao "))
        assertEquals(listOf(500L), find("ALIMENTACAO"))
        assertEquals(listOf(90_000L), find("salá"))
        assertEquals(listOf(100_000L), find("saving"))
        assertEquals("the account being viewed", emptyList<Long>(), find("wallet"))
    }

    @Test
    fun `amounts can be compared`() {
        assertEquals(listOf(90_000L, 100_000L, 110_001L), find("> 5"))
        assertEquals(listOf(500L), find("<900"))
        assertEquals(listOf(500L), find("= 5,00"))
        assertEquals("within 10%", listOf(90_000L, 100_000L), find("~ 1000"))
        assertEquals("not finished typing", 4, find(">").size)
        assertEquals("not an amount", emptyList<Long>(), find(">x"))
    }

    @Test
    fun `types narrow the search further`() {
        assertEquals(listOf(500L), find("", TypeFilter.EXPENSES))
        assertEquals(listOf(90_000L), find("", TypeFilter.INCOME))
        assertEquals(listOf(100_000L, 110_001L), find("", TypeFilter.TRANSFERS))
        assertEquals(listOf(110_001L), find("gift", TypeFilter.TRANSFERS))
        assertEquals(emptyList<Long>(), find("gift", TypeFilter.INCOME))
        assertFalse(EntryFilter(" ").isActive)
        assertTrue(EntryFilter(type = TypeFilter.INCOME).isActive)
    }

    @Test
    fun `schedules are filtered by the same rules`() {
        val income = schedule("2024-06-20T00:00", 10, CategoryType.INCOME)
        val transfer = schedule("2024-06-20T00:00", 100, transferTo = 2)
        assertEquals(listOf(income), listOf(income, transfer).filter(EntryFilter(type = TypeFilter.INCOME)::matches))
        assertEquals(listOf(transfer), listOf(income, transfer).filter(EntryFilter(type = TypeFilter.TRANSFERS)::matches))
        assertEquals(listOf(transfer), listOf(income, transfer).filter(EntryFilter("=1")::matches))
    }

    @Test
    fun `narrowing an account's list keeps its total`() {
        val all = entries + entry(7, "Gift", EntryType.EXPENSE, pending = true)
        val ledger = AccountLedger.of(
            Account(1, "Wallet", balance = 1_000), all, emptyList(), LedgerView.PENDING, dt("2024-06-15T12:00"),
        )
        val narrowed = ledger.narrow(EntryFilter("gift"))
        assertEquals(ledger.total, narrowed.total)
        assertEquals(listOf(7L), narrowed.pending.map { it.value })
        assertEquals(listOf(110_001L), narrowed.cleared.values.flatten().map { it.value })
        assertTrue(ledger.narrow(EntryFilter("nothing")).isEmpty)
    }
}
