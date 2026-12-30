package com.luisgbm.finance.ui

import com.luisgbm.finance.domain.dt
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.model.RepeatRule
import com.luisgbm.finance.ui.entry.EntryField
import com.luisgbm.finance.ui.entry.EntryForm
import com.luisgbm.finance.ui.reports.axisStep
import org.junit.Assert.assertEquals
import org.junit.Test

class EntryFormTest {
    private val valid = EntryForm(
        MovementKind.TRANSACTION, dt("2024-01-01T00:00"), value = "10",
        categoryType = CategoryType.EXPENSE, categoryId = 1, accountId = 1,
    )

    @Test
    fun `required fields depend on the kind`() {
        val empty = EntryForm(MovementKind.TRANSACTION, dt("2024-01-01T00:00"))
        assertEquals(
            setOf(EntryField.VALUE, EntryField.TYPE, EntryField.CATEGORY, EntryField.ACCOUNT), empty.validate().keys,
        )
        assertEquals(
            setOf(EntryField.VALUE, EntryField.TO, EntryField.FROM),
            empty.copy(kind = MovementKind.TRANSFER).validate().keys,
        )
    }

    @Test
    fun `transfers need two different accounts`() {
        val form = EntryForm(
            MovementKind.TRANSFER, dt("2024-01-01T00:00"), value = "1", toAccountId = 2, fromAccountId = 2,
        )
        assertEquals("To and From must be different", form.validate()[EntryField.TO])
    }

    @Test
    fun `zero is not a valid value`() {
        assertEquals("Value must be greater than 0", valid.copy(value = "0.00").validate()[EntryField.VALUE])
    }

    @Test
    fun `repeat settings are checked only when used`() {
        assertEquals(emptyMap<EntryField, String>(), valid.copy(interval = "junk").validate())
        assertEquals(
            setOf(EntryField.FREQUENCY, EntryField.INTERVAL, EntryField.END_AFTER),
            valid.copy(repeat = true, interval = "0").validate().keys,
        )
        val infinite = valid.copy(
            repeat = true, frequency = RepeatFrequency.DAYS, interval = "2", infinite = true, endAfter = "junk",
        )
        assertEquals(emptyMap<EntryField, String>(), infinite.validate())
        assertEquals(RepeatRule(RepeatFrequency.DAYS, 2, null), infinite.toRepeatRule())
    }

    @Test
    fun `chart axis uses round steps that cover the largest value`() {
        assertEquals(100L, axisStep(0))
        assertEquals(2_500L, axisStep(10_000))
        assertEquals(5_000L, axisStep(10_001))
        assertEquals(50_000L, axisStep(123_456))
    }
}
