package com.luisgbm.finance.ui.schedules

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.repository.ScheduleRepository
import com.luisgbm.finance.domain.TimeTicker
import com.luisgbm.finance.domain.formatMoney
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.ScheduledTransaction
import com.luisgbm.finance.ui.components.EmptyMessage
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.LabeledLines
import com.luisgbm.finance.ui.components.ScreenList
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

@HiltViewModel
class SchedulesViewModel @Inject constructor(repository: ScheduleRepository, ticker: TimeTicker) : ViewModel() {
    /** Grouped by due day, soonest first. Null until loaded. */
    val groups: StateFlow<List<ScheduleGroup>?> =
        combine(repository.schedules, ticker.now) { schedules, now ->
            schedules.groupBy { it.nextDate.toLocalDate() }.map { (date, group) ->
                ScheduleGroup(date, date == now.toLocalDate(), group.map { ScheduleItem(it, it.nextDate <= now) })
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun SchedulesScreen(
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onPay: (Long) -> Unit,
    viewModel: SchedulesViewModel = hiltViewModel(),
) {
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    FinanceScaffold(
        title = "Scheduled Transactions",
        actions = {
            IconButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = "New scheduled transaction")
            }
        },
    ) { padding ->
        ScreenList(padding) {
            if (groups?.isEmpty() == true) {
                item { EmptyMessage("Nothing scheduled. Tap + to plan a transaction or transfer.") }
            }
            groups.orEmpty().forEach { group ->
                item(key = group.date.toString()) {
                    Text(
                        if (group.isToday) "Today" else group.date.display(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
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
                    formatMoney(schedule.value),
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
