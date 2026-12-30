package com.luisgbm.finance.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.runtime.Composable
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.NavigationRow
import com.luisgbm.finance.ui.components.ScreenList

@Composable
fun SettingsScreen(onCategories: () -> Unit) {
    FinanceScaffold(title = "Settings") { padding ->
        ScreenList(padding) {
            item { NavigationRow("Categories", onCategories, icon = Icons.Filled.ImportExport) }
        }
    }
}
