package com.luisgbm.finance.ui.schedules

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.repository.ScheduleRepository
import com.luisgbm.finance.domain.EntryFilter
import com.luisgbm.finance.domain.TimeTicker
import com.luisgbm.finance.domain.formatMoney
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.ScheduledTransaction
import com.luisgbm.finance.ui.components.EmptyMessage
import com.luisgbm.finance.ui.components.EntrySearchBar
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.LabeledLines
import com.luisgbm.finance.ui.components.ScreenList
import com.luisgbm.finance.ui.components.SearchHelp
import com.luisgbm.finance.ui.components.SectionTitle
import com.luisgbm.finance.ui.components.display
import com.luisgbm.finance.ui.theme.LocalFinanceColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class ScheduleItem(val schedule: ScheduledTransaction, val isDue: Boolean)
data class ScheduleGroup(val date: LocalDate, val isToday: Boolean, val items: List<ScheduleItem>)

/** The schedules matching [filter], grouped by due day, soonest first. */
data class ScheduleList(val groups: List<ScheduleGroup>, val filter: EntryFilter)

@HiltViewModel
class SchedulesViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    repository: ScheduleRepository,
    ticker: TimeTicker,
) : ViewModel() {
    val filter: StateFlow<EntryFilter> = savedStateHandle.getStateFlow(FILTER, EntryFilter())

    /** Null until loaded. */
    val list: StateFlow<ScheduleList?> =
        combine(repository.schedules, ticker.now, filter) { schedules, now, filter ->
            val groups = schedules.filter(filter::matches).groupBy { it.nextDate.toLocalDate() }.map { (date, group) ->
                ScheduleGroup(date, date == now.toLocalDate(), group.map { ScheduleItem(it, it.nextDate <= now) })
            }
            ScheduleList(groups, filter)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setFilter(filter: EntryFilter) {
        savedStateHandle[FILTER] = filter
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
    FinanceScaffold(
        title = "Scheduled Transactions",
        actions = {
            IconButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = "New scheduled transaction")
            }
        },
        belowTitle = { EntrySearchBar(filter, viewModel::setFilter, onFocusChange = { searchFocused = it }) },
    ) { padding ->
        val current = list ?: return@FinanceScaffold
        if (searchFocused && filter.query.isBlank()) {
            SearchHelp(Modifier.padding(padding))
            return@FinanceScaffold
        }
        // Start each search at the top; otherwise what it adds could appear out of sight, above.
        key(current.filter) {
            ScreenList(padding) {
                if (current.groups.isEmpty()) {
                    item {
                        EmptyMessage(
                            if (current.filter.isActive) {
                                "No matches."
                            } else {
                                "Nothing scheduled. Tap + to plan a transaction or transfer."
                            },
                        )
                    }
                }
                current.groups.forEach { group ->
                    item(key = group.date.toString()) {
                        SectionTitle(if (group.isToday) "Today" else group.date.display())
                    }
                    items(group.items, key = { it.schedule.id }) { item ->
                        ScheduleCard(
                            item,
                            onEdit = { onEdit(item.schedule.id) },
                            onPay = { onPay(item.schedule.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleCard(item: ScheduleItem, onEdit: () -> Unit, onPay: () -> Unit) {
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
            trailingContent = { ScheduleMenu(onEdit, onPay) },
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
private fun ScheduleMenu(onEdit: () -> Unit, onPay: () -> Unit) {
    var open by remember { mutableStateOf(false) }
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
        }
    }
}
