package com.luisgbm.finance.ui.transactions

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.data.repository.LedgerRepository
import com.luisgbm.finance.data.repository.ScheduleRepository
import com.luisgbm.finance.domain.AccountLedger
import com.luisgbm.finance.domain.EntryFilter
import com.luisgbm.finance.domain.FORECAST_DAYS
import com.luisgbm.finance.domain.LedgerView
import com.luisgbm.finance.domain.TimeTicker
import com.luisgbm.finance.domain.formatMoney
import com.luisgbm.finance.domain.model.EntryType
import com.luisgbm.finance.domain.model.LedgerEntry
import com.luisgbm.finance.ui.components.EmptyMessage
import com.luisgbm.finance.ui.components.EntrySearchBar
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.LabeledLines
import com.luisgbm.finance.ui.components.ScreenList
import com.luisgbm.finance.ui.components.ScrollToTopOnChange
import com.luisgbm.finance.ui.components.SearchBackHandler
import com.luisgbm.finance.ui.components.SearchHelp
import com.luisgbm.finance.ui.components.SectionTitle
import com.luisgbm.finance.ui.components.display
import com.luisgbm.finance.ui.navigation.LedgerRoute
import com.luisgbm.finance.ui.theme.LocalFinanceColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class LedgerViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    accounts: AccountRepository,
    ledger: LedgerRepository,
    schedules: ScheduleRepository,
    ticker: TimeTicker,
) : ViewModel() {
    val accountId = savedStateHandle.toRoute<LedgerRoute>().accountId

    val view: StateFlow<LedgerView> = savedStateHandle.getStateFlow(VIEW, LedgerView.CLEARED)

    val filter: StateFlow<EntryFilter> = savedStateHandle.getStateFlow(FILTER, EntryFilter())

    private val everything = combine(
        accounts.accounts, ledger.entries(accountId), schedules.schedules, view, ticker.now,
    ) { all, entries, schedules, view, now ->
        all.find { it.id == accountId }?.let { AccountLedger.of(it, entries, schedules, view, now) }
    }

    /** Null until loaded. */
    val ledger: StateFlow<AccountLedger?> = combine(everything, filter) { ledger, filter ->
        ledger?.narrow(filter)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun show(view: LedgerView) {
        savedStateHandle[VIEW] = view
    }

    fun setFilter(filter: EntryFilter) {
        savedStateHandle[FILTER] = filter
    }

    private companion object {
        const val VIEW = "view"
        const val FILTER = "filter"
    }
}

@Composable
fun LedgerScreen(
    onBack: () -> Unit,
    onAdd: (accountId: Long) -> Unit,
    onEdit: (accountId: Long, entry: LedgerEntry) -> Unit,
    viewModel: LedgerViewModel = hiltViewModel(),
) {
    val ledger by viewModel.ledger.collectAsStateWithLifecycle()
    val view by viewModel.view.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    var searchFocused by remember { mutableStateOf(false) }
    SearchBackHandler(filter, searchFocused, viewModel::setFilter)
    FinanceScaffold(
        title = ledger?.account?.name.orEmpty(),
        onBack = onBack,
        actions = {
            ledger?.let {
                Surface(shape = CircleShape) {
                    Text(
                        formatMoney(it.total, it.account.currency),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            IconButton(onClick = { onAdd(viewModel.accountId) }) {
                Icon(Icons.Filled.Add, contentDescription = "New transaction")
            }
        },
        belowTitle = { LedgerViewSelector(view, viewModel::show) },
    ) { padding ->
        val current = ledger ?: return@FinanceScaffold
        val listState = rememberLazyListState()
        ScrollToTopOnChange(listState, current.view to current.filter)
        ScreenList(padding, state = listState) {
            item(key = "search") {
                EntrySearchBar(filter, viewModel::setFilter, onFocusChange = { searchFocused = it })
            }
            if (searchFocused && filter.query.isBlank()) {
                item(key = "help") { SearchHelp() }
            } else {
                sections(current, onEdit = { onEdit(viewModel.accountId, it) })
            }
        }
    }
}

/** Unless searching, the selected view shows its own section even when empty; the others only if they have entries. */
private fun LazyListScope.sections(ledger: AccountLedger, onEdit: (LedgerEntry) -> Unit) {
    val filtered = ledger.filter.isActive
    if (filtered && ledger.isEmpty) {
        item { EmptyMessage("No matches in the ${ledger.view.label} view.") }
        return
    }
    if (ledger.forecast.isNotEmpty() || (ledger.view == LedgerView.FORECAST && !filtered)) {
        item(key = "forecast") { SectionTitle("Forecast") }
        if (ledger.forecast.isEmpty()) {
            item { EmptyMessage("Nothing scheduled for the next $FORECAST_DAYS days.") }
        }
        // A repeating schedule can appear several times.
        items(ledger.forecast, key = { "forecast ${it.id} ${it.date}" }) { EntryCard(it, onClick = null) }
    }
    if (ledger.pending.isNotEmpty() || (ledger.view == LedgerView.PENDING && !filtered)) {
        item(key = "pending") { SectionTitle("Pending") }
        if (ledger.pending.isEmpty()) item { EmptyMessage("No pending transactions.") }
        items(ledger.pending, key = { it.id }) { EntryCard(it, onClick = { onEdit(it) }) }
    }
    if (ledger.view == LedgerView.CLEARED && ledger.cleared.isEmpty()) {
        item { EmptyMessage("No cleared transactions yet. Tap + to add one.") }
    }
    ledger.cleared.forEach { (month, entries) ->
        item(key = month.toString()) {
            SectionTitle(if (month == ledger.currentMonth) "This Month" else MONTH_FORMAT.format(month))
        }
        items(entries, key = { it.id }) { EntryCard(it, onClick = { onEdit(it) }) }
    }
}

private val MONTH_FORMAT = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

/** Filled up to the selected view, because each one includes those before it. */
@Composable
private fun LedgerViewSelector(selected: LedgerView, onSelect: (LedgerView) -> Unit) {
    val colors = LocalFinanceColors.current
    val filled by animateFloatAsState((selected.ordinal + 1f) / LedgerView.entries.size, label = "filled")
    Box(
        Modifier
            .fillMaxWidth()
            .background(colors.appBar)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .widthIn(max = 600.dp)
                .height(IntrinsicSize.Min)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.3f)),
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(filled).background(colors.onAppBar, CircleShape))
            Row(Modifier.selectableGroup()) {
                LedgerView.entries.forEach { view ->
                    Text(
                        view.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (view <= selected) colors.appBar else colors.onAppBar,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier
                            .weight(1f)
                            .selectable(view == selected, role = Role.RadioButton) { onSelect(view) }
                            .padding(vertical = 12.dp),
                    )
                }
            }
        }
    }
}

/** Without [onClick] the entry is only a forecast, and its amount is in italics. */
@Composable
private fun EntryCard(entry: LedgerEntry, onClick: (() -> Unit)?) {
    if (onClick == null) {
        OutlinedCard(Modifier.fillMaxWidth()) { EntryContent(entry, isForecast = true) }
    } else {
        OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) { EntryContent(entry, isForecast = false) }
    }
}

@Composable
private fun EntryContent(entry: LedgerEntry, isForecast: Boolean) {
    val colors = LocalFinanceColors.current
    ListItem(
        headlineContent = {
            Text(
                formatMoney(entry.value, entry.currency),
                style = MaterialTheme.typography.titleLarge,
                color = colors.amount(entry.type.sign.toLong()),
                fontStyle = if (isForecast) FontStyle.Italic else null,
            )
        },
        supportingContent = {
            LabeledLines(
                buildList {
                    if (entry.description.isNotEmpty()) add("Description" to entry.description)
                    add(
                        when (entry.type) {
                            EntryType.EXPENSE -> "Category" to "${entry.categoryName} (Expense)"
                            EntryType.INCOME -> "Category" to "${entry.categoryName} (Income)"
                            EntryType.TRANSFER_EXPENSE -> "Transfer to" to entry.counterpartName.orEmpty()
                            EntryType.TRANSFER_INCOME -> "Transfer from" to entry.counterpartName.orEmpty()
                        },
                    )
                    entry.other?.let {
                        val label = when (entry.type) {
                            EntryType.EXPENSE, EntryType.INCOME -> "Original value"
                            EntryType.TRANSFER_EXPENSE -> "Received"
                            EntryType.TRANSFER_INCOME -> "Sent"
                        }
                        add(label to formatMoney(it))
                    }
                    add("Date" to entry.date.display())
                },
            )
        },
        trailingContent = if (isForecast) null else ({ Icon(Icons.Filled.Edit, contentDescription = "Edit") }),
    )
}
