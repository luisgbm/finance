package com.luisgbm.finance.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.luisgbm.finance.domain.report.ReportKind
import com.luisgbm.finance.domain.report.ReportOptions
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** Remembers each report's options across app restarts. */
@Singleton
class ReportOptionsRepository @Inject constructor(private val dataStore: DataStore<Preferences>) {
    private val json = Json { ignoreUnknownKeys = true }

    fun options(kind: ReportKind): Flow<ReportOptions> =
        dataStore.data.map { it.read(kind) }.distinctUntilChanged()

    suspend fun update(kind: ReportKind, transform: (ReportOptions) -> ReportOptions) {
        dataStore.edit { it[key(kind)] = json.encodeToString(transform(it.read(kind))) }
    }

    suspend fun clear() {
        dataStore.edit { saved -> ReportKind.entries.forEach { saved.remove(key(it)) } }
    }

    private fun Preferences.read(kind: ReportKind): ReportOptions {
        val saved = this[key(kind)] ?: return ReportOptions()
        return try {
            json.decodeFromString(saved)
        } catch (e: IllegalArgumentException) {
            // These are only preferences: after an incompatible app update, start again from the defaults.
            Log.w("ReportOptions", "Discarding unreadable options for $kind", e)
            ReportOptions()
        }
    }

    private fun key(kind: ReportKind) = stringPreferencesKey("report_${kind.name}")
}
