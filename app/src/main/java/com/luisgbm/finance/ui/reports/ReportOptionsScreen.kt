package com.luisgbm.finance.ui.reports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.data.repository.CategoryRepository
import com.luisgbm.finance.data.repository.ReportOptionsRepository
import com.luisgbm.finance.domain.report.Breakdown
import com.luisgbm.finance.domain.report.ChartType
import com.luisgbm.finance.domain.report.Period
import com.luisgbm.finance.domain.report.PeriodSelection
import com.luisgbm.finance.domain.report.ReportKind
import com.luisgbm.finance.domain.report.ReportOptions
import com.luisgbm.finance.ui.components.DateField
import com.luisgbm.finance.ui.components.DropdownField
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.FormColumn
import com.luisgbm.finance.ui.components.MessageDialog
import com.luisgbm.finance.ui.components.NavigationRow
import com.luisgbm.finance.ui.components.ScreenList
import com.luisgbm.finance.ui.components.TabSpec
import com.luisgbm.finance.ui.navigation.ReportOptionsRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An account or category the report can be limited to. */
data class SelectableItem(val id: Long, val name: String)

data class ReportOptionsUiState(
    val options: ReportOptions,
    val items: List<SelectableItem>,
    /** "account" or "category", with its plural. */
    val noun: Pair<String, String>,
) {
    val selected: List<SelectableItem>
        get() = options.selectedIds?.let { ids -> items.filter { it.id in ids } } ?: items

    val selectionSummary: String
        get() = when (selected.size) {
            items.size -> "All ${noun.second}"
            0 -> "No ${noun.second} selected"
            else -> "${selected.size} of ${items.size} ${noun.second}"
        }

    /** Why the report can't be shown yet, or null if it can. */
    val problem: String?
        get() {
            val period = options.period
            return when {
                selected.isEmpty() -> "Please select at least one ${noun.first} for this report."
                period.period != Period.CUSTOM -> null
                period.startDate == null || period.endDate == null ->
                    "Please select both a start and an end date for the custom period."
                period.startDate!! > period.endDate!! -> "The start date must be on or before the end date."
                else -> null
            }
        }
}

/** Backs both the options screen and the account/category selection screen of a report. */
@HiltViewModel
class ReportOptionsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: ReportOptionsRepository,
    accounts: AccountRepository,
    categories: CategoryRepository,
    private val clock: Clock,
) : ViewModel() {
    // Both routes that use this ViewModel carry the same single argument.
    val kind: ReportKind = savedStateHandle.toRoute<ReportOptionsRoute>().kind

    private val items: Flow<List<SelectableItem>> = if (kind.categoryType == null) {
        accounts.accounts.map { all -> all.map { SelectableItem(it.id, it.name) } }
    } else {
        categories.categories.map { all ->
            all.filter { it.type == kind.categoryType }.map { SelectableItem(it.id, it.name) }
        }
    }

    /** Null until loaded. */
    val state: StateFlow<ReportOptionsUiState?> =
        combine(repository.options(kind), items) { options, items ->
            val noun = if (kind.categoryType == null) "account" to "accounts" else "category" to "categories"
            ReportOptionsUiState(options, items, noun)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Historical reports look back from today and forecasts look forward. */
    fun isDateSelectable(date: LocalDate, forecast: Boolean): Boolean {
        val today = LocalDate.now(clock)
        return if (forecast) date >= today else date <= today
    }

    fun update(transform: (ReportOptions) -> ReportOptions) {
        // Leaving the screen right after a change must not lose it.
        viewModelScope.launch { withContext(NonCancellable) { repository.update(kind, transform) } }
    }

    fun toggle(id: Long) {
        val all = state.value?.items.orEmpty().map { it.id }.toSet()
        update { options ->
            val current = options.selectedIds?.intersect(all) ?: all
            val next = if (id in current) current - id else current + id
            options.copy(selectedIds = next.takeIf { it != all })
        }
    }

    fun selectAll() = update { it.copy(selectedIds = null) }

    fun selectNone() = update { it.copy(selectedIds = emptySet()) }
}

@Composable
fun ReportOptionsScreen(
    onBack: () -> Unit,
    onSelectItems: () -> Unit,
    onShow: () -> Unit,
    viewModel: ReportOptionsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    message?.let { MessageDialog(it, onDismiss = { message = null }) }

    val kind = viewModel.kind
    val current = state
    FinanceScaffold(
        title = kind.title,
        onBack = onBack,
        actions = {
            IconButton(
                onClick = {
                    val problem = current?.problem
                    if (problem != null) message = problem else onShow()
                },
                enabled = current != null,
            ) { Icon(Icons.Filled.Done, contentDescription = "Show report") }
        },
        tabs = listOf(TabSpec("Historical"), TabSpec("Forecast")),
        selectedTab = if (current?.options?.forecast == true) 1 else 0,
        onSelectTab = { index -> viewModel.update { it.copy(forecast = index == 1) } },
    ) { padding ->
        if (current == null) return@FinanceScaffold
        val options = current.options
        FormColumn(padding) {
            NavigationRow(
                title = current.noun.second.replaceFirstChar(Char::uppercase),
                subtitle = current.selectionSummary,
                onClick = onSelectItems,
            )
            if (kind.hasChartType) {
                DropdownField(
                    "Chart type", ChartType.entries, options.chartType, ChartType::label,
                    onSelect = { type -> viewModel.update { it.copy(chartType = type) } },
                )
            }
            if (kind.hasBreakdown) {
                DropdownField(
                    "Breakdown", Breakdown.entries, options.breakdown, Breakdown::label,
                    onSelect = { breakdown -> viewModel.update { it.copy(breakdown = breakdown) } },
                )
            }
            DropdownField(
                "Period",
                options = if (options.forecast) Period.forecast else Period.historical,
                selected = options.period.period,
                optionLabel = Period::label,
                onSelect = { period -> viewModel.updatePeriod { it.copy(period = period) } },
            )
            if (options.period.period == Period.CUSTOM) {
                CustomPeriodFields(
                    options.period,
                    isSelectable = { viewModel.isDateSelectable(it, options.forecast) },
                    onChange = viewModel::updatePeriod,
                )
            }
        }
    }
}

private fun ReportOptionsViewModel.updatePeriod(transform: (PeriodSelection) -> PeriodSelection) =
    update { it.withPeriod(transform(it.period)) }

@Composable
private fun CustomPeriodFields(
    period: PeriodSelection,
    isSelectable: (LocalDate) -> Boolean,
    onChange: ((PeriodSelection) -> PeriodSelection) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        DateField(
            "Start date", period.startDate,
            onChange = { date -> onChange { it.copy(customStart = date.toString()) } },
            modifier = Modifier.weight(1f),
            isSelectable = isSelectable,
        )
        DateField(
            "End date", period.endDate,
            onChange = { date -> onChange { it.copy(customEnd = date.toString()) } },
            modifier = Modifier.weight(1f),
            isSelectable = isSelectable,
        )
    }
}

@Composable
fun ReportSelectionScreen(onBack: () -> Unit, viewModel: ReportOptionsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val current = state
    FinanceScaffold(
        title = "Select ${current?.noun?.second.orEmpty().replaceFirstChar(Char::uppercase)}",
        onBack = onBack,
    ) { padding ->
        if (current == null) return@FinanceScaffold
        val selectedIds = current.selected.map { it.id }.toSet()
        ScreenList(padding, spacing = 0.dp) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = viewModel::selectAll, Modifier.weight(1f)) { Text("Select all") }
                    OutlinedButton(onClick = viewModel::selectNone, Modifier.weight(1f)) { Text("Deselect all") }
                }
            }
            items(current.items, key = { it.id }) { item ->
                val checked = item.id in selectedIds
                ListItem(
                    headlineContent = { Text(item.name) },
                    leadingContent = { Checkbox(checked, onCheckedChange = null) },
                    // Not on a card.
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                        viewModel.toggle(item.id)
                    },
                )
            }
        }
    }
}
