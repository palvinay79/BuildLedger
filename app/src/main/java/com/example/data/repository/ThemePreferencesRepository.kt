package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.calculator.MeasurementUnit
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "buildledger_settings")

class ThemePreferencesRepository(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_mode")
    private val currencyKey = stringPreferencesKey("preferred_currency")
    private val measurementUnitKey = stringPreferencesKey("preferred_measurement_unit")
    private val localUserIdKey = stringPreferencesKey("active_local_user_id")
    private val initialSetupCompletedUsersKey = stringSetPreferencesKey("initial_setup_completed_users")
    private val lastCloudOwnerUidKey = stringPreferencesKey("last_cloud_owner_uid")
    private val migratedLocalUidsKey = stringSetPreferencesKey("migrated_local_to_cloud_uids")

    val themeMode: Flow<ThemeMode> = context.settingsDataStore.data.map { prefs ->
        when (prefs[themeKey]) {
            ThemeMode.LIGHT.name -> ThemeMode.LIGHT
            ThemeMode.DARK.name -> ThemeMode.DARK
            else -> ThemeMode.SYSTEM
        }
    }

    val preferredCurrency: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[currencyKey]?.takeIf { it.isNotBlank() } ?: "USD"
    }

    val preferredMeasurementUnit: Flow<MeasurementUnit> = context.settingsDataStore.data.map { prefs ->
        MeasurementUnit.fromKey(prefs[measurementUnitKey])
    }

    val activeLocalUserId: Flow<String?> = context.settingsDataStore.data.map { prefs ->
        prefs[localUserIdKey]?.takeIf { it.isNotBlank() }
    }

    val lastCloudOwnerUid: Flow<String?> = context.settingsDataStore.data.map { prefs ->
        prefs[lastCloudOwnerUidKey]?.takeIf { it.isNotBlank() }
    }

    fun isInitialSetupCompleted(userId: String): Flow<Boolean> =
        context.settingsDataStore.data.map { prefs ->
            val completedUsers = prefs[initialSetupCompletedUsersKey] ?: emptySet()
            userId.isNotBlank() && userId in completedUsers
        }

    suspend fun getActiveLocalUserId(): String? = activeLocalUserId.first()

    suspend fun getLastCloudOwnerUid(): String? = lastCloudOwnerUid.first()

    suspend fun isLegacyMigrationCompleted(uid: String): Boolean {
        if (uid.isBlank()) return false
        val migrated = context.settingsDataStore.data.first()[migratedLocalUidsKey] ?: emptySet()
        return uid in migrated
    }

    suspend fun getPreferredCurrency(): String = preferredCurrency.first()

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[themeKey] = mode.name
        }
    }

    suspend fun setPreferredCurrency(currencyCode: String) {
        val clean = currencyCode.trim().uppercase()
        if (clean.isEmpty()) return
        context.settingsDataStore.edit { prefs ->
            prefs[currencyKey] = clean
        }
    }

    suspend fun setPreferredMeasurementUnit(unit: MeasurementUnit) {
        context.settingsDataStore.edit { prefs ->
            prefs[measurementUnitKey] = unit.name
        }
    }

    suspend fun setActiveLocalUserId(userId: String?) {
        context.settingsDataStore.edit { prefs ->
            if (userId.isNullOrBlank()) {
                prefs.remove(localUserIdKey)
            } else {
                prefs[localUserIdKey] = userId
            }
        }
    }

    suspend fun setLastCloudOwnerUid(uid: String?) {
        context.settingsDataStore.edit { prefs ->
            if (uid.isNullOrBlank()) {
                prefs.remove(lastCloudOwnerUidKey)
            } else {
                prefs[lastCloudOwnerUidKey] = uid
            }
        }
    }

    suspend fun markLegacyMigrationCompleted(uid: String) {
        if (uid.isBlank()) return
        context.settingsDataStore.edit { prefs ->
            val current = prefs[migratedLocalUidsKey] ?: emptySet()
            prefs[migratedLocalUidsKey] = current + uid
            prefs[lastCloudOwnerUidKey] = uid
            prefs.remove(localUserIdKey)
        }
    }

    suspend fun markInitialSetupCompleted(userId: String) {
        if (userId.isBlank()) return
        context.settingsDataStore.edit { prefs ->
            val current = prefs[initialSetupCompletedUsersKey] ?: emptySet()
            prefs[initialSetupCompletedUsersKey] = current + userId
        }
    }
}
