package com.luisgbm.finance.ui

import com.luisgbm.finance.domain.CurrencyPair
import com.luisgbm.finance.domain.Money
import com.luisgbm.finance.domain.dt
import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.EntryDraft
import com.luisgbm.finance.domain.model.Movement
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.model.RepeatRule
import com.luisgbm.finance.domain.model.Transaction
import com.luisgbm.finance.domain.schedule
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

    private val accounts = listOf(
        Account(1, "Wise", 0, currency = "USD"), Account(2, "Brazil", 0, currency = "BRL"), Account(3, "Euro", 0, currency = "EUR"),
    )
    private val foreign = valid.copy(currency = "BRL").updatedFor(accounts)

    @Test
    fun `a schedule with payments can't end before them`() {
        val form = EntryForm.of(schedule("2024-01-01T00:00", frequency = RepeatFrequency.MONTHS, total = 12, paid = 5))
        assertEquals(emptyMap<EntryField, String>(), form.validate())
        assertEquals(false, form.copy(description = "New", endAfter = "6").startsOver)
        assertEquals("Must be more than the 5 already paid or skipped", form.copy(endAfter = "5").validate()[EntryField.END_AFTER])
        val changed = form.copy(interval = "2", endAfter = "5")
        assertEquals(true, changed.startsOver)
        assertEquals(emptyMap<EntryField, String>(), changed.validate())
    }

    @Test
    fun `an exchange needs a rate or a final value`() {
        assertEquals(CurrencyPair("BRL", "USD"), foreign.exchange)
        assertEquals(setOf(EntryField.RATE, EntryField.CONVERTED), foreign.validate().keys)
        val withRate = foreign.withRate("0,17468775")
        assertEquals("1.75", withRate.converted)
        assertEquals("3.49", withRate.withValue("20").converted)
        assertEquals(setOf(EntryField.CONVERTED), withRate.withValue("0.01").validate().keys)

        val draft = withRate.toDraft()
        assertEquals(175, draft.value)
        assertEquals(Movement.Transaction(1, 1, Money(1_000, "BRL")), draft.movement)
        assertEquals(0.17468775, draft.exchangeRate)
    }

    @Test
    fun `a final value sets the rate until the rate is edited`() {
        val given = foreign.withRate("0.2").withConverted("1,80")
        assertEquals("0.18", given.rate)
        assertEquals("the final value stays", "1,80" to "0.09", given.withValue("20").let { it.converted to it.rate })
        assertEquals("0.6", given.withConverted("6").rate)
        assertEquals("5.00", given.withRate("0.5").converted)
        assertEquals("order doesn't matter", "0.25", foreign.withValue("").withConverted("2").withValue("8").rate)
    }

    @Test
    fun `the rate is cleared when the currencies change`() {
        val done = foreign.withRate("0.2")
        assertEquals(done, done.copy(description = "x").updatedFor(accounts).copy(description = ""))
        val euro = done.copy(accountId = 3).updatedFor(accounts)
        assertEquals(CurrencyPair("BRL", "EUR") to "", euro.exchange to euro.rate)
        assertEquals(null, done.copy(currency = null).updatedFor(accounts).exchange)
        val transfer = done.copy(kind = MovementKind.TRANSFER, fromAccountId = 1, toAccountId = 2).updatedFor(accounts)
        assertEquals(CurrencyPair("USD", "BRL"), transfer.exchange)
        assertEquals(Movement.Transfer(1, 2, 5_000), transfer.withRate("5").toDraft().movement)
    }

    @Test
    fun `saved entries open as they were saved`() {
        val saved = Transaction(
            1, 180, "", dt("2024-01-01T00:00"), 1, 1, CategoryType.EXPENSE, false, 1_000, "BRL", 0.18,
        )
        val form = EntryForm.of(saved).openedFor(accounts)
        assertEquals(listOf("10.00", "0.18", "1.80"), listOf(form.value, form.rate, form.converted))
        // The account has since been changed to the currency of the transaction.
        val changed = EntryForm.of(saved.copy(accountId = 2)).openedFor(accounts)
        assertEquals(EntryDraft(180, "", saved.date, Movement.Transaction(2, 1)), changed.toDraft())
    }

    @Test
    fun `chart axis uses round steps that cover the largest value`() {
        assertEquals(100L, axisStep(0))
        assertEquals(2_500L, axisStep(10_000))
        assertEquals(5_000L, axisStep(10_001))
        assertEquals(50_000L, axisStep(123_456))
    }
}
