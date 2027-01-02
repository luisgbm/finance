package com.luisgbm.finance.ui.settings

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.local.DatabaseContents
import com.luisgbm.finance.data.local.InvalidBackupException
import com.luisgbm.finance.data.repository.BackupRepository
import com.luisgbm.finance.data.repository.SettingsRepository
import com.luisgbm.finance.domain.ThemeMode
import com.luisgbm.finance.domain.UpcomingPeriod
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface BackupState {
    data object Idle : BackupState
    data object Working : BackupState
    data object Exported : BackupState

    /** The file is fine; the user has yet to agree to replace their data with it. */
    data class ConfirmImport(val contents: DatabaseContents) : BackupState
    data object Imported : BackupState
    data class Failed(val message: String) : BackupState
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val backups: BackupRepository,
    private val settings: SettingsRepository,
    private val clock: Clock,
) : ViewModel() {
    private val _state = MutableStateFlow<BackupState>(BackupState.Idle)
    val state: StateFlow<BackupState> = _state.asStateFlow()

    /** Null until loaded. */
    val theme: StateFlow<ThemeMode?> = settings.theme.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null until loaded. */
    val upcomingPeriod: StateFlow<UpcomingPeriod?> =
        settings.upcomingPeriod.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setTheme(theme: ThemeMode) = change { setTheme(theme) }

    fun setUpcomingPeriod(period: UpcomingPeriod) = change { setUpcomingPeriod(period) }

    private fun change(action: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch {
            try {
                settings.action()
            } catch (e: IOException) {
                Log.e("Finance", "Could not save a setting", e)
            }
        }
    }

    fun suggestedFileName(): String = "finance-${LocalDate.now(clock)}.db"

    fun export(target: Uri) = run("The export failed. The file may be incomplete, so please try again.") {
        backups.export(target)
        BackupState.Exported
    }

    fun openImport(source: Uri) = run("The file could not be read.") {
        BackupState.ConfirmImport(backups.read(source))
    }

    fun confirmImport() {
        val contents = (_state.value as? BackupState.ConfirmImport)?.contents ?: return
        run("The import failed. Your data was not changed.") {
            backups.restore(contents)
            BackupState.Imported
        }
    }

    /** Dismisses a dialog or marks a result as shown. */
    fun reset() {
        _state.value = BackupState.Idle
    }

    private fun run(failure: String, action: suspend () -> BackupState) {
        if (_state.value == BackupState.Working) return
        _state.value = BackupState.Working
        viewModelScope.launch {
            _state.value = try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidBackupException) {
                BackupState.Failed(e.message)
            } catch (e: Exception) {
                Log.e("Finance", failure, e)
                BackupState.Failed(failure)
            }
        }
    }
}
