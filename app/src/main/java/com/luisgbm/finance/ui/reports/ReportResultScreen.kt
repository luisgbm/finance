package com.luisgbm.finance.ui.reports

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.luisgbm.finance.data.repository.MissingRatesException
import com.luisgbm.finance.data.repository.Report
import com.luisgbm.finance.data.repository.ReportOptionsRepository
import com.luisgbm.finance.data.repository.ReportRepository
import com.luisgbm.finance.data.repository.ReportResult
import com.luisgbm.finance.domain.formatMoney
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.report.Averages
import com.luisgbm.finance.domain.report.CategoryTotal
import com.luisgbm.finance.domain.report.ChartType
import com.luisgbm.finance.domain.report.Period
import com.luisgbm.finance.domain.report.ReportKind
import com.luisgbm.finance.domain.report.ReportOptions
import com.luisgbm.finance.domain.report.Statistics
import com.luisgbm.finance.ui.components.CardSpacing
import com.luisgbm.finance.ui.components.EmptyMessage
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.ScreenList
import com.luisgbm.finance.ui.components.display
import com.luisgbm.finance.ui.navigation.ReportResultRoute
import com.luisgbm.finance.ui.theme.LocalFinanceColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

sealed interface ReportResultUiState {
    data object Loading : ReportResultUiState
    data class Failed(val message: String) : ReportResultUiState
    data class Ready(val report: Report, val subtitle: String, val forecast: Boolean) : ReportResultUiState
}

@HiltViewModel
class ReportResultViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    options: ReportOptionsRepository,
    reports: ReportRepository,
) : ViewModel() {
    val kind = savedStateHandle.toRoute<ReportResultRoute>().kind

    /** Rebuilt whenever the screen is shown again, so it reflects changes made elsewhere in the app. */
    val state: StateFlow<ReportResultUiState> = flow {
        emit(
            try {
                val chosen = options.options(kind).first()
                ReportResultUiState.Ready(reports.build(kind, chosen), chosen.describe(kind), chosen.forecast)
            } catch (e: CancellationException) {
                throw e
            } catch (_: MissingRatesException) {
                ReportResultUiState.Failed(
                    "This report covers several currencies, and their exchange rates have not been looked up yet. " +
                        "Connect to the internet and try again.",
                )
            } catch (e: Exception) {
                Log.e("Finance", "Could not build report $kind", e)
                ReportResultUiState.Failed("An error occurred while building the report, please try again.")
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), ReportResultUiState.Loading)
}

private fun ReportOptions.describe(kind: ReportKind): String = buildList {
    add(if (forecast) "Forecast" else "Historical")
    if (kind.hasBreakdown) add(breakdown.label)
    val custom = if (period.period == Period.CUSTOM) {
        " (${period.startDate?.display()} – ${period.endDate?.display()})"
    } else {
        ""
    }
    add(period.period.label + custom)
}.joinToString(" · ")

@Composable
fun ReportResultScreen(onBack: () -> Unit, viewModel: ReportResultViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FinanceScaffold(title = viewModel.kind.title, onBack = onBack) { padding ->
        when (val current = state) {
            ReportResultUiState.Loading -> Unit
            is ReportResultUiState.Failed -> ScreenList(padding) {
                item { EmptyMessage(current.message) }
            }
            is ReportResultUiState.Ready -> ReportContent(current, viewModel.kind.categoryType, padding)
        }
    }
}

@Composable
private fun ReportContent(
    state: ReportResultUiState.Ready,
    type: CategoryType?,
    padding: PaddingValues,
) {
    val colors = LocalFinanceColors.current
    val currency = state.report.currency
    val typeColor = if (type == CategoryType.INCOME) colors.incomeMark else colors.expenseMark
    val typeLabel = if (type == CategoryType.INCOME) "Incomes" else "Expenses"
    // Closer together than cards, as most of it is the rows of a table.
    ScreenList(padding, spacing = 12.dp) {
        item {
            Text(
                state.subtitle + if (state.report.isConverted) {
                    "\nIn $currency, at the latest exchange rates"
                } else {
                    ""
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (val result = state.report.result) {
            is ReportResult.Cashflow -> columnReport(
                groups = result.buckets.map { ChartGroup(it.label, listOf(it.income, it.expense)) },
                series = listOf(
                    ChartSeries("Incomes", colors.incomeMark),
                    ChartSeries("Expenses", colors.expenseMark),
                ),
                currency = currency,
                startAtEnd = !state.forecast,
                emptyMessage = "No transactions found for the selected options.",
            )
            is ReportResult.OverTime -> columnReport(
                groups = result.buckets.map { ChartGroup(it.label, listOf(it.value)) },
                series = listOf(ChartSeries(typeLabel, typeColor)),
                currency = currency,
                startAtEnd = !state.forecast,
                emptyMessage = "No ${typeLabel.lowercase()} found for the selected options.",
            )
            is ReportResult.Categories -> when {
                result.totals.isEmpty() ->
                    item { EmptyMessage("No ${typeLabel.lowercase()} found for the selected options.") }
                result.chartType == ChartType.PIE -> item { CategoryPieChart(result.totals, currency) }
                else -> item { CategoryBarChart(result.totals, currency, typeColor) }
            }
            is ReportResult.Stats -> item { StatisticsCards(result.statistics, currency) }
        }
    }
}

/** A column chart followed by the same data as a table. */
private fun LazyListScope.columnReport(
    groups: List<ChartGroup>,
    series: List<ChartSeries>,
    currency: String,
    startAtEnd: Boolean,
    emptyMessage: String,
) {
    if (groups.isEmpty()) {
        item { EmptyMessage(emptyMessage) }
        return
    }
    item { ColumnChart(groups, series, currency, startAtEnd) }
    item { TableRow(listOf("") + series.map { it.name }, header = true) }
    items(groups) { group -> TableRow(listOf(group.label) + group.values.map { formatMoney(it, currency) }) }
}

@Composable
private fun TableRow(cells: List<String>, header: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        cells.forEachIndexed { index, cell ->
            Text(
                cell,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (header) FontWeight.SemiBold else null,
                textAlign = if (index == 0) TextAlign.Start else TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatisticsCards(statistics: Statistics, currency: String) {
    val colors = LocalFinanceColors.current
    Column(verticalArrangement = Arrangement.spacedBy(CardSpacing)) {
        AveragesCard("Expenses", statistics.expenses, colors.expenseText, currency)
        AveragesCard("Incomes", statistics.incomes, colors.incomeText, currency)
        TopCategoriesCard("Top 5 Expense categories", statistics.topExpenseCategories, colors.expenseText, currency)
        TopCategoriesCard("Top 5 Income categories", statistics.topIncomeCategories, colors.incomeText, currency)
        SectionCard("Net worth") {
            NetWorthRow("Current", statistics.currentNetWorth, currency)
            NetWorthRow("Highest", statistics.highestNetWorth, currency)
            NetWorthRow("Lowest", statistics.lowestNetWorth, currency)
        }
        SectionCard("Transactions") {
            StatRow("Expenses", statistics.expenseCount.toString())
            StatRow("Incomes", statistics.incomeCount.toString())
            StatRow("Transfers", statistics.transferCount.toString())
        }
        SectionCard("Period") {
            StatRow("Start date", statistics.periodStart.display())
            StatRow("End date", statistics.periodEnd.display())
        }
    }
}

@Composable
private fun AveragesCard(title: String, averages: Averages, color: Color, currency: String) {
    SectionCard(title) {
        StatRow("Daily average", formatMoney(averages.daily, currency), color)
        StatRow("Monthly average", formatMoney(averages.monthly, currency), color)
        StatRow("Yearly average", formatMoney(averages.yearly, currency), color)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        StatRow("Total for period", formatMoney(averages.total, currency), color)
    }
}

@Composable
private fun TopCategoriesCard(title: String, categories: List<CategoryTotal>, color: Color, currency: String) {
    SectionCard(title) {
        if (categories.isEmpty()) {
            Text("No data for this period.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        categories.forEach { StatRow(it.name, formatMoney(it.value, currency), color) }
    }
}

@Composable
private fun NetWorthRow(label: String, value: Long, currency: String) =
    StatRow(label, formatMoney(value, currency), LocalFinanceColors.current.amount(value))

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}

@Composable
private fun StatRow(label: String, value: String, color: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, color = color, fontWeight = FontWeight.Medium)
    }
}
