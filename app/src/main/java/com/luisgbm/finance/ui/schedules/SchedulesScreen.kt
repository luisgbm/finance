package com.luisgbm.finance.ui.schedules

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.repository.CurrencyRepository
import com.luisgbm.finance.data.repository.ScheduleRepository
import com.luisgbm.finance.data.repository.SettingsRepository
import com.luisgbm.finance.domain.EntryFilter
import com.luisgbm.finance.domain.Money
import com.luisgbm.finance.domain.ScheduleCalculator
import com.luisgbm.finance.domain.TimeTicker
import com.luisgbm.finance.domain.UpcomingPeriod
import com.luisgbm.finance.domain.formatMoney
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.ScheduledTransaction
import com.luisgbm.finance.ui.components.AmountLabel
import com.luisgbm.finance.ui.components.EmptyMessage
import com.luisgbm.finance.ui.components.EntrySearchBar
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.LabeledLines
import com.luisgbm.finance.ui.components.ScreenList
import com.luisgbm.finance.ui.components.ScrollToTopOnChange
import com.luisgbm.finance.ui.components.SearchBackHandler
import com.luisgbm.finance.ui.components.SearchHelp
import com.luisgbm.finance.ui.components.SectionTitle
import com.luisgbm.finance.ui.components.UNKNOWN_AMOUNT
import com.luisgbm.finance.ui.components.displayAsHeading
import com.luisgbm.finance.ui.theme.LocalFinanceColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ScheduleItem(val schedule: ScheduledTransaction, val isDue: Boolean)
data class ScheduleGroup(val date: LocalDate, val isToday: Boolean, val items: List<ScheduleItem>)

data class ScheduleList(
    /** The schedules matching [filter], grouped by due day, soonest first. */
    val groups: List<ScheduleGroup>,
    val filter: EntryFilter,
    val period: UpcomingPeriod,
    /** All expenses of [period], matching or not. Null if an exchange rate is missing. */
    val upcomingExpenses: Money?,
)

@HiltViewModel
class SchedulesViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val repository: ScheduleRepository,
    currencies: CurrencyRepository,
    settings: SettingsRepository,
    ticker: TimeTicker,
) : ViewModel() {
    val filter: StateFlow<EntryFilter> = savedStateHandle.getStateFlow(FILTER, EntryFilter())

    /** Null until loaded. */
    val list: StateFlow<ScheduleList?> =
        combine(
            repository.schedules, ticker.now, filter, currencies.rates, settings.upcomingPeriod,
        ) { schedules, now, filter, rates, period ->
            val groups = schedules.filter(filter::matches).groupBy { it.nextDate.toLocalDate() }.map { (date, group) ->
                ScheduleGroup(date, date == now.toLocalDate(), group.map { ScheduleItem(it, it.nextDate <= now) })
            }
            ScheduleList(groups, filter, period, ScheduleCalculator.expenseForecast(schedules, rates, now, period))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setFilter(filter: EntryFilter) {
        savedStateHandle[FILTER] = filter
    }

    fun skip(schedule: ScheduledTransaction) {
        viewModelScope.launch {
            try {
                repository.skip(schedule.id, schedule.nextDate)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Finance", "Could not skip schedule ${schedule.id}", e)
            }
        }
    }

    private companion object {
        const val FILTER = "filter"
    }
}

@Composable
fun SchedulesScreen(
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onPay: (Long) -> Unit,
    viewModel: SchedulesViewModel = hiltViewModel(),
) {
    val list by viewModel.list.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    var searchFocused by remember { mutableStateOf(false) }
    SearchBackHandler(filter, searchFocused, viewModel::setFilter)
    FinanceScaffold(
        title = "Scheduled transactions",
        subtitle = {
            // Empty instead of missing until loaded, so that the title doesn't move.
            Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Text(list?.let { "Next ${it.period.label}" }.orEmpty(), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(8.dp))
                AmountLabel(
                    list?.let { it.upcomingExpenses?.let(::formatMoney) ?: UNKNOWN_AMOUNT }.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    padding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        },
        actions = {
            IconButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = "New scheduled transaction")
            }
        },
    ) { padding ->
        val current = list ?: return@FinanceScaffold
        val listState = rememberLazyListState()
        ScrollToTopOnChange(listState, current.filter)
        ScreenList(padding, state = listState) {
            item(key = "search") {
                EntrySearchBar(filter, viewModel::setFilter, onFocusChange = { searchFocused = it })
            }
            if (searchFocused && filter.query.isBlank()) {
                item(key = "help") { SearchHelp() }
            } else {
                schedules(current, onEdit, onPay, viewModel::skip)
            }
        }
    }
}

private fun LazyListScope.schedules(
    list: ScheduleList,
    onEdit: (Long) -> Unit,
    onPay: (Long) -> Unit,
    onSkip: (ScheduledTransaction) -> Unit,
) {
    if (list.groups.isEmpty()) {
        item {
            EmptyMessage(
                if (list.filter.isActive) {
                    "No matches."
                } else {
                    "Nothing scheduled. Tap + to plan a transaction or transfer."
                },
            )
        }
    }
    list.groups.forEach { group ->
        item(key = group.date.toString()) { SectionTitle(if (group.isToday) "Today" else group.date.displayAsHeading()) }
        items(group.items, key = { it.schedule.id }) { item ->
            ScheduleCard(
                item,
                onEdit = { onEdit(item.schedule.id) },
                onPay = { onPay(item.schedule.id) },
                onSkip = { onSkip(item.schedule) },
            )
        }
    }
}

@Composable
private fun ScheduleCard(item: ScheduleItem, onEdit: () -> Unit, onPay: () -> Unit, onSkip: () -> Unit) {
    val schedule = item.schedule
    val colors = LocalFinanceColors.current
    OutlinedCard(onClick = onPay, modifier = Modifier.fillMaxWidth()) {
        ListItem(
            overlineContent = if (item.isDue) {
                { Badge { Text("Due") } }
            } else {
                null
            },
            headlineContent = {
                Text(
                    formatMoney(schedule.value, schedule.currency),
                    style = MaterialTheme.typography.titleLarge,
                    color = when (schedule.categoryType) {
                        CategoryType.EXPENSE -> colors.expenseText
                        CategoryType.INCOME -> colors.incomeText
                        null -> Color.Unspecified
                    },
                )
            },
            supportingContent = { LabeledLines(schedule.details()) },
            trailingContent = { ScheduleMenu(schedule.isLast, onEdit, onPay, onSkip) },
        )
    }
}

private fun ScheduledTransaction.details(): List<Pair<String, String>> = buildList {
    if (description.isNotEmpty()) add("Description" to description)
    when (kind) {
        MovementKind.TRANSACTION -> {
            add("Account" to accountName.orEmpty())
            add("Category" to "$categoryName (${categoryType?.label})")
        }
        MovementKind.TRANSFER -> {
            add("To" to destinationAccountName.orEmpty())
            add("From" to originAccountName.orEmpty())
        }
    }
    other?.let { add((if (kind == MovementKind.TRANSFER) "Received" else "Original value") to formatMoney(it)) }
    if (repeat) {
        val total = if (infiniteRepeat == true) "(infinite)" else endAfterRepeats.toString()
        add("Payment" to "${(currentRepeatCount ?: 0) + 1} of $total")
    }
}

@Composable
private fun ScheduleMenu(isLast: Boolean, onEdit: () -> Unit, onPay: () -> Unit, onSkip: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var confirmingSkip by rememberSaveable { mutableStateOf(false) }
    if (confirmingSkip) {
        AlertDialog(
            onDismissRequest = { confirmingSkip = false },
            title = { Text("Skip and remove?") },
            text = { Text("Nothing is left of this schedule after skipping, so it will be removed. This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingSkip = false
                        onSkip()
                    },
                ) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmingSkip = false }) { Text("Cancel") } },
        )
    }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More options") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Edit") },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                onClick = {
                    open = false
                    onEdit()
                },
            )
            DropdownMenuItem(
                text = { Text("Pay") },
                leadingIcon = { Icon(Icons.Filled.AttachMoney, contentDescription = null) },
                onClick = {
                    open = false
                    onPay()
                },
            )
            DropdownMenuItem(
                text = { Text("Skip") },
                leadingIcon = { Icon(Icons.Filled.SkipNext, contentDescription = null) },
                onClick = {
                    open = false
                    if (isLast) confirmingSkip = true else onSkip()
                },
            )
        }
    }
}
