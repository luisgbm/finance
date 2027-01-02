package com.luisgbm.finance.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luisgbm.finance.data.local.DatabaseContents
import com.luisgbm.finance.domain.ThemeMode
import com.luisgbm.finance.domain.UpcomingPeriod
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.MessageDialog
import com.luisgbm.finance.ui.components.NavigationRow
import com.luisgbm.finance.ui.components.ScreenList

/** [onImported] must leave every open screen, as they may refer to data that no longer exists. */
@Composable
fun SettingsScreen(
    onCategories: () -> Unit,
    onCurrencies: () -> Unit,
    onImported: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Generic type: with a more specific one, some file managers change the file's extension.
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> uri?.let(viewModel::export) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::openImport)
    }

    val theme by viewModel.theme.collectAsStateWithLifecycle()
    var choosingTheme by rememberSaveable { mutableStateOf(false) }
    if (choosingTheme) {
        ChoiceDialog(
            "Theme", ThemeMode.entries, theme, ThemeMode::label,
            onSelect = {
                choosingTheme = false
                viewModel.setTheme(it)
            },
            onDismiss = { choosingTheme = false },
        )
    }

    val upcomingPeriod by viewModel.upcomingPeriod.collectAsStateWithLifecycle()
    var choosingPeriod by rememberSaveable { mutableStateOf(false) }
    if (choosingPeriod) {
        ChoiceDialog(
            "Upcoming expenses", UpcomingPeriod.entries, upcomingPeriod, UpcomingPeriod::label,
            onSelect = {
                choosingPeriod = false
                viewModel.setUpcomingPeriod(it)
            },
            onDismiss = { choosingPeriod = false },
        )
    }

    FinanceScaffold(title = "Settings") { padding ->
        ScreenList(padding) {
            item { NavigationRow("Categories", onCategories, icon = Icons.Filled.ImportExport) }
            item { NavigationRow("Currencies", onCurrencies, icon = Icons.Filled.CurrencyExchange) }
            item {
                NavigationRow(
                    "Theme",
                    onClick = { choosingTheme = true },
                    subtitle = theme?.label.orEmpty(),
                    icon = Icons.Filled.DarkMode,
                )
            }
            item {
                NavigationRow(
                    "Upcoming expenses",
                    onClick = { choosingPeriod = true },
                    subtitle = upcomingPeriod?.let { "Next ${it.label}, in the Scheduled transactions header" }.orEmpty(),
                    icon = Icons.Filled.Event,
                )
            }
            item {
                NavigationRow(
                    "Export data",
                    onClick = { exportLauncher.launch(viewModel.suggestedFileName()) },
                    subtitle = "Save everything to a file. It is not encrypted.",
                    icon = Icons.Filled.FileUpload,
                )
            }
            item {
                NavigationRow(
                    "Import data",
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    subtitle = "Replace everything with the data in a file",
                    icon = Icons.Filled.FileDownload,
                )
            }
            if (state == BackupState.Working) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        }
    }

    BackupResult(state, onImported, onConfirmImport = viewModel::confirmImport, onDismiss = viewModel::reset)
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup()) {
                options.forEach { option ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(option == selected, role = Role.RadioButton) { onSelect(option) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(label(option), Modifier.padding(start = 16.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun BackupResult(
    state: BackupState,
    onImported: () -> Unit,
    onConfirmImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val currentOnImported by rememberUpdatedState(onImported)
    LaunchedEffect(state) {
        val message = when (state) {
            BackupState.Exported -> "Data exported"
            BackupState.Imported -> "Data imported"
            else -> return@LaunchedEffect
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        onDismiss()
        if (state == BackupState.Imported) currentOnImported()
    }
    when (state) {
        is BackupState.ConfirmImport -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Replace all data?") },
            text = {
                Text(
                    "The file contains ${state.contents.summary()}.\n\n" +
                        "Everything currently in the app will be deleted and replaced. This can't be undone.",
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmImport) { Text("Replace", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
        is BackupState.Failed -> MessageDialog(state.message, onDismiss)
        else -> Unit
    }
}

private fun DatabaseContents.summary(): String {
    fun count(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
    return listOf(
        count(accounts.size, "account", "accounts"),
        count(categories.size, "category", "categories"),
        count(transactions.size, "transaction", "transactions"),
        count(transfers.size, "transfer", "transfers"),
    ).joinToString() + " and " + count(schedules.size, "scheduled transaction", "scheduled transactions")
}
