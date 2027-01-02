package com.luisgbm.finance

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.repository.SettingsRepository
import com.luisgbm.finance.domain.ThemeMode
import com.luisgbm.finance.ui.navigation.FinanceApp
import com.luisgbm.finance.ui.theme.FinanceTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class MainViewModel @Inject constructor(settings: SettingsRepository) : ViewModel() {
    /** Null until loaded. */
    val theme: StateFlow<ThemeMode?> = settings.theme.stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(statusBarStyle = STATUS_BAR)
        super.onCreate(savedInstanceState)
        setContent {
            val theme by viewModel.theme.collectAsStateWithLifecycle()
            // Nothing is drawn until the theme is known, or the wrong one could flash by.
            val dark = theme?.isDark(isSystemInDarkTheme()) ?: return@setContent
            LaunchedEffect(dark) {
                // By default the navigation buttons follow the system's theme instead of the app's.
                enableEdgeToEdge(STATUS_BAR, SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark })
            }
            FinanceTheme(dark) { FinanceApp() }
        }
    }

    private companion object {
        /** The app bar is dark in both themes, so status bar icons are always light. */
        val STATUS_BAR = SystemBarStyle.dark(Color.TRANSPARENT)

        // What enableEdgeToEdge uses by default.
        val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
