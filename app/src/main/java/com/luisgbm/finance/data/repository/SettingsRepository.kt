package com.luisgbm.finance.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.luisgbm.finance.domain.ThemeMode
import com.luisgbm.finance.domain.UpcomingPeriod
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** What is chosen in Settings. It belongs to this device: exports leave it out and imports keep it. */
@Singleton
class SettingsRepository @Inject constructor(private val dataStore: DataStore<Preferences>) {
    private val saved: Flow<Preferences> = dataStore.data.catch { e ->
        if (e !is IOException) throw e
        // Screens wait for their settings, so they must always get an answer.
        Log.w("Finance", "Could not read the settings", e)
        emit(emptyPreferences())
    }

    val theme: Flow<ThemeMode> = saved
        .map { saved -> ThemeMode.entries.find { it.name == saved[THEME] } ?: ThemeMode.SYSTEM }
        .distinctUntilChanged()

    val upcomingPeriod: Flow<UpcomingPeriod> = saved
        .map { saved -> UpcomingPeriod.entries.find { it.name == saved[UPCOMING_PERIOD] } ?: UpcomingPeriod.DAYS_30 }
        .distinctUntilChanged()

    suspend fun setTheme(theme: ThemeMode) {
        dataStore.edit { it[THEME] = theme.name }
    }

    suspend fun setUpcomingPeriod(period: UpcomingPeriod) {
        dataStore.edit { it[UPCOMING_PERIOD] = period.name }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val UPCOMING_PERIOD = stringPreferencesKey("upcoming_period")
    }
}
