package com.flowread.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.flowread.app.domain.AppSettings
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "flowread_settings",
)

class SettingsRepository(private val context: Context) {

    val settings: Flow<AppSettings> = context.settingsDataStore.data
        .catch { throwable ->
            if (throwable is IOException) {
                emit(emptyPreferences())
            } else {
                throw throwable
            }
        }
        .map { preferences ->
            AppSettings(
                autoMic = preferences[KEY_AUTO_MIC] ?: true,
                speechRate = preferences[KEY_SPEECH_RATE] ?: 0.95f,
                remoteAdmin = preferences[KEY_REMOTE_ADMIN] ?: false,
                remoteKey = preferences[KEY_REMOTE_KEY].orEmpty(),
            )
        }

    suspend fun setAutoMic(enabled: Boolean) {
        context.settingsDataStore.edit { it[KEY_AUTO_MIC] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.settingsDataStore.edit {
            it[KEY_SPEECH_RATE] = rate.coerceIn(0.6f, 1.4f)
        }
    }

    suspend fun setRemoteAdmin(enabled: Boolean) {
        context.settingsDataStore.edit { preferences ->
            preferences[KEY_REMOTE_ADMIN] = enabled
            if (enabled && preferences[KEY_REMOTE_KEY].isNullOrBlank()) {
                preferences[KEY_REMOTE_KEY] = newAccessKey()
            }
        }
    }

    /** Returns the existing access key, creating one when needed. */
    suspend fun ensureRemoteKey(): String {
        var key = ""
        context.settingsDataStore.edit { preferences ->
            val existing = preferences[KEY_REMOTE_KEY]
            if (existing.isNullOrBlank()) {
                key = newAccessKey()
                preferences[KEY_REMOTE_KEY] = key
            } else {
                key = existing
            }
        }
        return key
    }

    private fun newAccessKey(): String =
        UUID.randomUUID().toString().replace("-", "").take(10)

    private companion object {
        val KEY_AUTO_MIC = booleanPreferencesKey("auto_mic")
        val KEY_SPEECH_RATE = floatPreferencesKey("speech_rate")
        val KEY_REMOTE_ADMIN = booleanPreferencesKey("remote_admin")
        val KEY_REMOTE_KEY = stringPreferencesKey("remote_key")
    }
}
