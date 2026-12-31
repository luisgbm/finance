package com.luisgbm.finance.ui.navigation

import android.util.Log
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.luisgbm.finance.data.repository.CurrencyRepository
import com.luisgbm.finance.data.repository.ScheduleRepository
import com.luisgbm.finance.domain.TimeTicker
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.ui.accounts.AccountFormScreen
import com.luisgbm.finance.ui.accounts.AccountsScreen
import com.luisgbm.finance.ui.accounts.GroupFormScreen
import com.luisgbm.finance.ui.categories.CategoriesScreen
import com.luisgbm.finance.ui.categories.CategoryFormScreen
import com.luisgbm.finance.ui.currencies.AddCurrencyScreen
import com.luisgbm.finance.ui.currencies.CurrenciesScreen
import com.luisgbm.finance.ui.reports.ReportOptionsScreen
import com.luisgbm.finance.ui.reports.ReportResultScreen
import com.luisgbm.finance.ui.reports.ReportSelectionScreen
import com.luisgbm.finance.ui.reports.ReportsScreen
import com.luisgbm.finance.ui.schedules.PayScheduleScreen
import com.luisgbm.finance.ui.schedules.ScheduleFormScreen
import com.luisgbm.finance.ui.schedules.SchedulesScreen
import com.luisgbm.finance.ui.settings.SettingsScreen
import com.luisgbm.finance.ui.transactions.LedgerScreen
import com.luisgbm.finance.ui.transactions.TransactionFormScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class FinanceAppViewModel @Inject constructor(
    schedules: ScheduleRepository,
    private val currencies: CurrencyRepository,
    private val ticker: TimeTicker,
) : ViewModel() {
    /** How many scheduled transactions are waiting to be paid. */
    val dueCount: StateFlow<Int> =
        combine(schedules.schedules, ticker.now) { all, now -> all.count { it.nextDate <= now } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /**
     * Runs until cancelled. Checks every minute, and whenever a currency is added, so that it retries after
     * having been offline; the rates are only fetched once a day.
     */
    suspend fun keepRatesFresh() = combine(currencies.currencies, ticker.now) { _, _ -> }.collect {
        try {
            currencies.refreshRates()
        } catch (e: IOException) {
            Log.w("Finance", "Could not refresh exchange rates", e)
        }
    }
}

private enum class TopLevel(val label: String, val icon: ImageVector, val graph: Any, val start: Any) {
    HOME("Home", Icons.Filled.Home, HomeGraph, AccountsRoute),
    SCHEDULE("Schedule", Icons.Filled.Event, ScheduleGraph, SchedulesRoute),
    REPORTS("Reports", Icons.Filled.Assessment, ReportsGraph, ReportsRoute),
    SETTINGS("Settings", Icons.Filled.Settings, SettingsGraph, SettingsRoute),
}

@Composable
fun FinanceApp(viewModel: FinanceAppViewModel = hiltViewModel()) {
    val dueCount by viewModel.dueCount.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.keepRatesFresh() } }
    // Importing replaces all data, so navigation starts over: screens still open in any tab could
    // otherwise show or save an entry whose id now belongs to a different one.
    var imports by rememberSaveable { mutableIntStateOf(0) }
    key(imports) { FinanceNavigation(dueCount, onImported = { imports++ }) }
}

@Composable
private fun FinanceNavigation(dueCount: Int, onImported: () -> Unit) {
    val navController = rememberNavController()
    Scaffold(bottomBar = { BottomBar(navController, dueCount) }) { padding ->
        // Only the bottom is handled here: each screen keeps itself clear of the top and sides.
        val bottom = PaddingValues(bottom = padding.calculateBottomPadding())
        NavHost(
            navController,
            startDestination = HomeGraph,
            modifier = Modifier.padding(bottom).consumeWindowInsets(bottom),
        ) {
            homeGraph(navController)
            scheduleGraph(navController)
            reportsGraph(navController)
            settingsGraph(navController, onImported)
        }
    }
}

@Composable
private fun BottomBar(navController: NavController, dueCount: Int) {
    val entry by navController.currentBackStackEntryAsState()
    NavigationBar {
        TopLevel.entries.forEach { item ->
            val selected = entry?.destination?.hierarchy?.any { it.hasRoute(item.graph::class) } == true
            NavigationBarItem(
                selected = selected,
                onClick = {
                    if (selected) {
                        navController.popBackStack(item.start, inclusive = false)
                    } else {
                        navController.navigate(item.graph) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                icon = {
                    BadgedBox(
                        badge = { if (item == TopLevel.SCHEDULE && dueCount > 0) Badge { Text("$dueCount") } },
                    ) { Icon(item.icon, contentDescription = null) }
                },
                label = { Text(item.label) },
            )
        }
    }
}

/** Goes back only if [from] is still showing, so a double tap can't close two screens. */
private fun NavController.back(from: NavBackStackEntry) {
    if (currentBackStackEntry == from) popBackStack()
}

private fun NavGraphBuilder.homeGraph(nav: NavController) = navigation<HomeGraph>(AccountsRoute) {
    composable<AccountsRoute> {
        AccountsScreen(
            onOpen = { nav.navigate(LedgerRoute(it)) },
            onAddAccount = { nav.navigate(AccountFormRoute()) },
            onAddGroup = { nav.navigate(GroupFormRoute()) },
            onEditAccount = { nav.navigate(AccountFormRoute(it)) },
            onEditGroup = { nav.navigate(GroupFormRoute(it)) },
        )
    }
    composable<GroupFormRoute> { GroupFormScreen(onBack = { nav.back(it) }) }
    composable<AccountFormRoute> { AccountFormScreen(onBack = { nav.back(it) }) }
    composable<LedgerRoute> {
        LedgerScreen(
            onBack = { nav.back(it) },
            onAdd = { accountId -> nav.navigate(EntryFormRoute(accountId, MovementKind.TRANSACTION)) },
            onEdit = { accountId, entry ->
                val kind = if (entry.type.isTransfer) MovementKind.TRANSFER else MovementKind.TRANSACTION
                nav.navigate(EntryFormRoute(accountId, kind, entry.id))
            },
        )
    }
    composable<EntryFormRoute> { TransactionFormScreen(onBack = { nav.back(it) }) }
}

private fun NavGraphBuilder.scheduleGraph(nav: NavController) = navigation<ScheduleGraph>(SchedulesRoute) {
    composable<SchedulesRoute> {
        SchedulesScreen(
            onAdd = { nav.navigate(ScheduleFormRoute()) },
            onEdit = { nav.navigate(ScheduleFormRoute(it)) },
            onPay = { nav.navigate(PayScheduleRoute(it)) },
        )
    }
    composable<ScheduleFormRoute> { ScheduleFormScreen(onBack = { nav.back(it) }) }
    composable<PayScheduleRoute> { PayScheduleScreen(onBack = { nav.back(it) }) }
}

private fun NavGraphBuilder.reportsGraph(nav: NavController) = navigation<ReportsGraph>(ReportsRoute) {
    composable<ReportsRoute> { ReportsScreen(onOpen = { nav.navigate(ReportOptionsRoute(it)) }) }
    composable<ReportOptionsRoute> {
        val kind = it.toRoute<ReportOptionsRoute>().kind
        ReportOptionsScreen(
            onBack = { nav.back(it) },
            onSelectItems = { nav.navigate(ReportSelectionRoute(kind)) },
            onShow = { nav.navigate(ReportResultRoute(kind)) },
        )
    }
    composable<ReportSelectionRoute> { ReportSelectionScreen(onBack = { nav.back(it) }) }
    composable<ReportResultRoute> { ReportResultScreen(onBack = { nav.back(it) }) }
}

private fun NavGraphBuilder.settingsGraph(
    nav: NavController,
    onImported: () -> Unit,
) = navigation<SettingsGraph>(SettingsRoute) {
    composable<SettingsRoute> {
        SettingsScreen(
            onCategories = { nav.navigate(CategoriesRoute) },
            onCurrencies = { nav.navigate(CurrenciesRoute) },
            onImported = onImported,
        )
    }
    composable<CurrenciesRoute> {
        CurrenciesScreen(onBack = { nav.back(it) }, onAdd = { nav.navigate(AddCurrencyRoute) })
    }
    composable<AddCurrencyRoute> { AddCurrencyScreen(onBack = { nav.back(it) }) }
    composable<CategoriesRoute> {
        CategoriesScreen(
            onBack = { nav.back(it) },
            onAdd = { type -> nav.navigate(CategoryFormRoute(type)) },
            onEdit = { category -> nav.navigate(CategoryFormRoute(category.type, category.id)) },
        )
    }
    composable<CategoryFormRoute> { CategoryFormScreen(onBack = { nav.back(it) }) }
}
