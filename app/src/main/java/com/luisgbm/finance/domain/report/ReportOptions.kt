package com.luisgbm.finance.domain.report

import androidx.annotation.Keep
import com.luisgbm.finance.domain.model.CategoryType
import java.time.LocalDate
import kotlinx.serialization.Serializable

@Keep
enum class ReportKind(
    val title: String,
    /** The category type this report covers, or null for reports that are filtered by account. */
    val categoryType: CategoryType? = null,
    val hasBreakdown: Boolean = false,
    val hasChartType: Boolean = false,
) {
    CASHFLOW("Cashflow", hasBreakdown = true),
    COMPARE_EXPENSES("Compare Expense Categories", CategoryType.EXPENSE, hasChartType = true),
    COMPARE_INCOME("Compare Income Categories", CategoryType.INCOME, hasChartType = true),
    EXPENSE_OVER_TIME("Expense Category Over Time", CategoryType.EXPENSE, hasBreakdown = true),
    INCOME_OVER_TIME("Income Category Over Time", CategoryType.INCOME, hasBreakdown = true),
    STATISTICS("Statistics"),
}

enum class Breakdown(val label: String) {
    DAYS("Days"), WEEKS("Weeks"), MONTHS("Months"), QUARTERS("Quarters"), YEARS("Years"),
}

enum class ChartType(val label: String) { PIE("Pie"), BAR("Bar") }

enum class Period(val label: String) {
    THIS_MONTH("This month"),
    LAST_MONTH("Last month"),
    LAST_3_MONTHS("Last 3 months"),
    LAST_6_MONTHS("Last 6 months"),
    LAST_12_MONTHS("Last 12 months"),
    NEXT_MONTH("Next month"),
    NEXT_3_MONTHS("Next 3 months"),
    NEXT_6_MONTHS("Next 6 months"),
    NEXT_12_MONTHS("Next 12 months"),
    THIS_YEAR("This year"),
    LAST_YEAR("Last year"),
    ALL_TIME("All time"),
    CUSTOM("Custom period");

    companion object {
        val historical = listOf(
            THIS_MONTH, LAST_MONTH, LAST_3_MONTHS, LAST_6_MONTHS, LAST_12_MONTHS,
            THIS_YEAR, LAST_YEAR, ALL_TIME, CUSTOM,
        )
        val forecast = listOf(
            THIS_MONTH, NEXT_MONTH, NEXT_3_MONTHS, NEXT_6_MONTHS, NEXT_12_MONTHS, THIS_YEAR, CUSTOM,
        )
    }
}

/** A period plus the bounds used when it is [Period.CUSTOM]. Dates are ISO strings so they persist as-is. */
@Serializable
data class PeriodSelection(
    val period: Period,
    val customStart: String? = null,
    val customEnd: String? = null,
) {
    val startDate: LocalDate? get() = customStart?.let(LocalDate::parse)
    val endDate: LocalDate? get() = customEnd?.let(LocalDate::parse)
}

/** The choices made on a report's options screen; kept per report and across app restarts. */
@Serializable
data class ReportOptions(
    val forecast: Boolean = false,
    /** Selected account or category ids; null means all, including ones created later. */
    val selectedIds: Set<Long>? = null,
    val breakdown: Breakdown = Breakdown.MONTHS,
    val chartType: ChartType = ChartType.PIE,
    val historicalPeriod: PeriodSelection = PeriodSelection(Period.LAST_6_MONTHS),
    val forecastPeriod: PeriodSelection = PeriodSelection(Period.NEXT_3_MONTHS),
) {
    val period: PeriodSelection get() = if (forecast) forecastPeriod else historicalPeriod

    fun withPeriod(selection: PeriodSelection): ReportOptions =
        if (forecast) copy(forecastPeriod = selection) else copy(historicalPeriod = selection)
}
