package com.luisgbm.finance.ui.reports

import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.InsertChart
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.outlined.InsertChart
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.luisgbm.finance.domain.report.ReportKind
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.NavigationRow
import com.luisgbm.finance.ui.components.ScreenList

@Composable
fun ReportsScreen(onOpen: (ReportKind) -> Unit) {
    FinanceScaffold(title = "Reports") { padding ->
        ScreenList(padding) {
            items(ReportKind.entries) { kind ->
                NavigationRow(kind.title, onClick = { onOpen(kind) }, icon = kind.icon)
            }
        }
    }
}

private val ReportKind.icon: ImageVector
    get() = when (this) {
        ReportKind.CASHFLOW -> Icons.AutoMirrored.Filled.ShowChart
        ReportKind.COMPARE_EXPENSES -> Icons.Filled.PieChart
        ReportKind.COMPARE_INCOME -> Icons.Outlined.PieChart
        ReportKind.EXPENSE_OVER_TIME -> Icons.Filled.InsertChart
        ReportKind.INCOME_OVER_TIME -> Icons.Outlined.InsertChart
        ReportKind.STATISTICS -> Icons.Filled.Assessment
    }
