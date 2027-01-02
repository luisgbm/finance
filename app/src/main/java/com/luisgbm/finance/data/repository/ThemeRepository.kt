package com.luisgbm.finance.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.luisgbm.finance.domain.ThemeMode
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Remembers the chosen theme. It belongs to this device: exports leave it out and imports keep it. */
@Singleton
class ThemeRepository @Inject constructor(private val dataStore: DataStore<Preferences>) {
    val theme: Flow<ThemeMode> = dataStore.data
        .catch { e ->
            if (e !is IOException) throw e
            // The app shows nothing until it knows the theme, so it must always get one.
            Log.w("Finance", "Could not read the theme", e)
            emit(emptyPreferences())
        }
        .map { saved -> ThemeMode.entries.find { it.name == saved[KEY] } ?: ThemeMode.SYSTEM }
        .distinctUntilChanged()

    suspend fun set(theme: ThemeMode) {
        dataStore.edit { it[KEY] = theme.name }
    }

    private companion object {
        val KEY = stringPreferencesKey("theme")
    }
}
