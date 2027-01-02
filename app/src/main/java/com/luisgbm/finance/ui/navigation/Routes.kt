package com.luisgbm.finance.ui.navigation

import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.report.ReportKind
import kotlinx.serialization.Serializable

/** Id passed to a form route to create something new instead of editing. */
const val NEW_ID = 0L

@Serializable data object HomeGraph
@Serializable data object ScheduleGraph
@Serializable data object ReportsGraph
@Serializable data object SettingsGraph

@Serializable data object AccountsRoute
@Serializable data class AccountFormRoute(val id: Long = NEW_ID)
@Serializable data class GroupFormRoute(val id: Long = NEW_ID)
@Serializable data class LedgerRoute(val accountId: Long)

/** [accountId] preselects the account of a new entry. [id] is an existing entry of the given [kind]. */
@Serializable data class EntryFormRoute(val accountId: Long, val kind: MovementKind, val id: Long = NEW_ID)

@Serializable data object SchedulesRoute
@Serializable data class ScheduleFormRoute(val id: Long = NEW_ID)
@Serializable data class PayScheduleRoute(val id: Long)

@Serializable data object ReportsRoute
@Serializable data class ReportOptionsRoute(val kind: ReportKind)
@Serializable data class ReportSelectionRoute(val kind: ReportKind)
@Serializable data class ReportResultRoute(val kind: ReportKind)

@Serializable data object SettingsRoute
@Serializable data object CategoriesRoute
@Serializable data object CurrenciesRoute
@Serializable data object AddCurrencyRoute
@Serializable data class CategoryFormRoute(val type: CategoryType, val id: Long = NEW_ID)
