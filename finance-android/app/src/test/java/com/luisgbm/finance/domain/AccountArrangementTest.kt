package com.luisgbm.finance.domain

import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.domain.model.AccountGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountArrangementTest {
    private fun account(id: Long, group: Long? = null) = Account(id, "a$id", balance = id * 100, groupId = group)

    /** Rows: 0 no group, 1 a1, 2 a2, 3 g1, 4 a3, 5 a4, 6 g2. */
    private val start = AccountArrangement.of(
        listOf(AccountGroup(1, "g1"), AccountGroup(2, "g2")),
        listOf(account(1), account(3, 1), account(2), account(4, 1)),
    )

    private fun AccountArrangement.text() = sections.joinToString(" | ") { section ->
        (listOf(section.group?.name ?: "-") + section.accounts.map { it.name }).joinToString(" ")
    }

    @Test
    fun `accounts are listed under their groups with totals`() {
        assertEquals("- a1 a2 | g1 a3 a4 | g2", start.text())
        assertEquals(listOf(300L, 700L, 0L), start.sections.map { it.total(start.rates)?.cents })
        assertEquals(Money(1_000, "USD"), start.netWorth)
    }

    @Test
    fun `accounts move within and between groups`() {
        assertEquals("- a2 a1 | g1 a3 a4 | g2", start.move("account 1", 2).text())
        assertEquals("- a2 | g1 a1 a3 a4 | g2", start.move("account 1", 3).text())
        assertEquals("- a1 a2 | g1 a4 | g2 a3", start.move("account 3", 6).text())
        assertEquals("- a4 a1 a2 | g1 a3 | g2", start.move("account 4", 1).text())
    }

    @Test
    fun `groups move with their accounts`() {
        assertEquals("- a1 a2 | g2 | g1 a3 a4", start.move("group 1", 2).text())
        assertEquals("- a1 a2 | g2 | g1 a3 a4", start.move("group 2", 1).text())
    }

    @Test
    fun `nothing moves above the ungrouped section or past the end`() {
        assertEquals(start, start.move("account 1", 0))
        assertEquals(start, start.move("group 1", 0))
        assertEquals(start, start.move("group 2", 99))
        assertEquals(start, start.move("group null", 3))
        assertEquals(start, start.move("account 99", 3))
    }

    @Test
    fun `an unknown group counts as none`() {
        val arrangement = AccountArrangement.of(emptyList(), listOf(account(1, group = 9)))
        assertEquals("- a1", arrangement.text())
        assertTrue(AccountArrangement.of(emptyList(), emptyList()).isEmpty)
    }
}
