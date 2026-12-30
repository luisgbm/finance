package com.luisgbm.finance.domain

import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.domain.model.AccountGroup

/** A card on the home screen: a group, or the accounts outside any group if [group] is null. */
data class AccountSection(val group: AccountGroup?, val accounts: List<Account>) {
    val total: Long get() = accounts.sumOf { it.balance }
}

/** One line of the home screen's edit mode. */
sealed interface ArrangementRow {
    val key: String

    data class Header(val section: AccountSection) : ArrangementRow {
        override val key get() = "group ${section.group?.id}"
    }

    data class Item(val account: Account) : ArrangementRow {
        override val key get() = "account ${account.id}"
    }
}

/** How the user has ordered and grouped their accounts. The first section is always the ungrouped one. */
data class AccountArrangement(val sections: List<AccountSection>) {
    val netWorth: Long get() = sections.sumOf { it.total }
    val isEmpty: Boolean get() = sections.all { it.group == null && it.accounts.isEmpty() }

    /** Every header followed by its accounts, or only the headers. */
    fun rows(headersOnly: Boolean = false): List<ArrangementRow> = sections.flatMap { section ->
        listOf(ArrangementRow.Header(section)) +
            if (headersOnly) emptyList() else section.accounts.map(ArrangementRow::Item)
    }

    /**
     * Moves the account or group with the given [key] to [index] in [rows]; for a group, that is among
     * the headers only, and its accounts go with it. Nothing can go above the ungrouped header.
     */
    fun move(key: String, index: Int): AccountArrangement {
        val moved = rows().find { it.key == key } ?: return this
        val rows = rows(headersOnly = moved is ArrangementRow.Header)
        if (rows.first() == moved) return this
        val reordered = (rows - moved).toMutableList().apply { add(index.coerceIn(1, size), moved) }
        if (moved is ArrangementRow.Header) {
            return AccountArrangement(reordered.map { (it as ArrangementRow.Header).section })
        }
        val result = mutableListOf<AccountSection>()
        reordered.forEach { row ->
            when (row) {
                is ArrangementRow.Header -> result += row.section.copy(accounts = emptyList())
                is ArrangementRow.Item -> result[result.lastIndex] =
                    result.last().let { it.copy(accounts = it.accounts + row.account) }
            }
        }
        return AccountArrangement(result)
    }

    companion object {
        /** Both lists are in the user's order. */
        fun of(groups: List<AccountGroup>, accounts: List<Account>): AccountArrangement {
            val ids = groups.map { it.id }.toSet()
            val byGroup = accounts.groupBy { account -> account.groupId?.takeIf { it in ids } }
            return AccountArrangement(
                (listOf(null) + groups).map { AccountSection(it, byGroup[it?.id].orEmpty()) },
            )
        }
    }
}
