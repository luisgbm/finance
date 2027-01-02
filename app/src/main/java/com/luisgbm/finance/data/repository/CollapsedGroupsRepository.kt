package com.luisgbm.finance.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Remembers which account groups are collapsed on the home screen, by id. */
@Singleton
class CollapsedGroupsRepository @Inject constructor(private val dataStore: DataStore<Preferences>) {
    val collapsed: Flow<Set<Long>> = dataStore.data
        .catch { e ->
            if (e !is IOException) throw e
            // The home screen waits for this, so it must always get an answer.
            Log.w("Finance", "Could not read the collapsed groups", e)
            emit(emptyPreferences())
        }
        .map { it.read() }
        .distinctUntilChanged()

    suspend fun toggle(groupId: Long) {
        dataStore.edit { saved ->
            val ids = saved.read()
            saved[KEY] = (if (groupId in ids) ids - groupId else ids + groupId).map { it.toString() }.toSet()
        }
    }

    suspend fun clear() {
        dataStore.edit { it.remove(KEY) }
    }

    private fun Preferences.read(): Set<Long> = this[KEY].orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    private companion object {
        val KEY = stringSetPreferencesKey("collapsed_groups")
    }
}
