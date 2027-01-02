package com.luisgbm.finance.domain

import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.EntryType
import com.luisgbm.finance.domain.model.LedgerEntry
import com.luisgbm.finance.domain.model.ScheduledTransaction
import java.io.Serializable
import java.text.Normalizer
import kotlin.math.abs

enum class TypeFilter(val label: String) {
    EXPENSES("Expenses"),
    INCOME("Income"),
    TRANSFERS("Transfers"),
    ALL("All"),
}

/**
 * Narrows a list of entries or schedules down. The [query] is looked for in descriptions, categories
 * and accounts, ignoring case and accents, or compares amounts: `>5`, `<100`, `=500`, or `~1000` for
 * anything within 10%. An exchanged amount matches in either currency.
 */
data class EntryFilter(val query: String = "", val type: TypeFilter = TypeFilter.ALL) : Serializable {
    val isActive: Boolean get() = query.isNotBlank() || type != TypeFilter.ALL

    /** Leaves out the entry's own account, which is the same for the whole list. */
    fun matches(entry: LedgerEntry): Boolean {
        val entryType = when (entry.type) {
            EntryType.EXPENSE -> TypeFilter.EXPENSES
            EntryType.INCOME -> TypeFilter.INCOME
            EntryType.TRANSFER_EXPENSE, EntryType.TRANSFER_INCOME -> TypeFilter.TRANSFERS
        }
        return matches(entryType, listOfNotNull(entry.value, entry.other?.cents), listOf(entry.description, entry.categoryName, entry.counterpartName))
    }

    fun matches(schedule: ScheduledTransaction): Boolean {
        val scheduleType = when (schedule.categoryType) {
            CategoryType.EXPENSE -> TypeFilter.EXPENSES
            CategoryType.INCOME -> TypeFilter.INCOME
            null -> TypeFilter.TRANSFERS
        }
        return matches(
            scheduleType,
            listOfNotNull(schedule.value, schedule.other?.cents),
            listOf(
                schedule.description, schedule.categoryName, schedule.accountName,
                schedule.originAccountName, schedule.destinationAccountName,
            ),
        )
    }

    private fun matches(entryType: TypeFilter, values: List<Long>, texts: List<String?>): Boolean {
        if (type != TypeFilter.ALL && type != entryType) return false
        val text = query.trim()
        if (text.isEmpty()) return true
        if (text.first() in "><=~") {
            val rest = text.drop(1)
            // Only the sign has been typed so far.
            if (rest.isBlank()) return true
            val amount = parseMoney(rest)
            if (amount != null) {
                return values.any { value ->
                    when (text.first()) {
                        '>' -> value > amount
                        '<' -> value < amount
                        '=' -> value == amount
                        else -> abs(value - amount) * 10 <= amount
                    }
                }
            }
        }
        val wanted = text.simplified()
        return texts.any { it != null && wanted in it.simplified() }
    }
}

private val ACCENTS = Regex("\\p{Mn}+")

private fun String.simplified() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()
