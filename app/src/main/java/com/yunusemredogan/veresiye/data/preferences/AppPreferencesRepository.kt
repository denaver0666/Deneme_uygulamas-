package com.yunusemredogan.veresiye.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

data class AppSettings(
    val appLockEnabled: Boolean = false,
    val dueNotificationsEnabled: Boolean = false,
    val lastBackupAtMillis: Long? = null,
    val businessName: String = "",
)

interface AppSettingsStore {
    val settingsFlow: Flow<AppSettings>
    suspend fun getCurrentSettings(): AppSettings
    suspend fun setAppLockEnabled(enabled: Boolean)
    suspend fun setDueNotificationsEnabled(enabled: Boolean)
    suspend fun setLastBackupAtMillis(timestampMillis: Long)
    suspend fun setBusinessName(businessName: String)
}

private val Context.veresiyeSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "veresiye_settings",
)

/**
 * Room veritabanı şemasını değiştirmeden kilit, bildirim, son yedek tarihi ve isteğe bağlı
 * işletme adı tercihlerini cihaz içi DataStore Preferences deposunda saklar.
 * Yedek şifresi hiçbir zaman saklanmaz.
 */
class AppPreferencesRepository(
    private val context: Context,
) : AppSettingsStore {

    private val dataStore: DataStore<Preferences>
        get() = context.applicationContext.veresiyeSettingsDataStore

    override val settingsFlow: Flow<AppSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            AppSettings(
                appLockEnabled = prefs[KEY_APP_LOCK_ENABLED] ?: false,
                dueNotificationsEnabled = prefs[KEY_DUE_NOTIFICATIONS_ENABLED] ?: false,
                lastBackupAtMillis = prefs[KEY_LAST_BACKUP_AT_MILLIS],
                businessName = prefs[KEY_BUSINESS_NAME].orEmpty(),
            )
        }

    override suspend fun getCurrentSettings(): AppSettings {
        return settingsFlow.first()
    }

    override suspend fun setAppLockEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_APP_LOCK_ENABLED] = enabled
        }
    }

    override suspend fun setDueNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DUE_NOTIFICATIONS_ENABLED] = enabled
        }
    }

    override suspend fun setLastBackupAtMillis(timestampMillis: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_BACKUP_AT_MILLIS] = timestampMillis
        }
    }

    override suspend fun setBusinessName(businessName: String) {
        val clean = businessName.trim().take(MAX_BUSINESS_NAME_LENGTH)
        dataStore.edit { prefs ->
            if (clean.isEmpty()) {
                prefs.remove(KEY_BUSINESS_NAME)
            } else {
                prefs[KEY_BUSINESS_NAME] = clean
            }
        }
    }

    companion object {
        const val MAX_BUSINESS_NAME_LENGTH = 100
        private val KEY_APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        private val KEY_DUE_NOTIFICATIONS_ENABLED = booleanPreferencesKey("due_notifications_enabled")
        private val KEY_LAST_BACKUP_AT_MILLIS = longPreferencesKey("last_backup_at_millis")
        private val KEY_BUSINESS_NAME = stringPreferencesKey("business_name")
    }
}
