package com.alpwarestudio.scalelink.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class LanguageMode { SYSTEM, TURKISH, ENGLISH }

data class UserSettings(
    val automaticSync: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val languageMode: LanguageMode = LanguageMode.SYSTEM,
    val savedScaleAddress: String? = null,
    val savedScaleName: String? = null,
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val automaticSync = booleanPreferencesKey("automatic_sync")
        val themeMode = stringPreferencesKey("theme_mode")
        val languageMode = stringPreferencesKey("language_mode")
        val scaleAddress = stringPreferencesKey("scale_address")
        val scaleName = stringPreferencesKey("scale_name")
        val lastMeasurementFingerprint = stringPreferencesKey("last_measurement_fingerprint")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { p ->
        UserSettings(
            automaticSync = p[Keys.automaticSync] ?: false,
            themeMode = runCatching {
                ThemeMode.valueOf(
                    p[Keys.themeMode] ?: ThemeMode.SYSTEM.name
                )
            }.getOrDefault(ThemeMode.SYSTEM),
            languageMode = runCatching {
                LanguageMode.valueOf(p[Keys.languageMode] ?: LanguageMode.SYSTEM.name)
            }.getOrDefault(LanguageMode.SYSTEM),
            savedScaleAddress = p[Keys.scaleAddress],
            savedScaleName = p[Keys.scaleName],
        )
    }

    suspend fun setAutomaticSync(value: Boolean) =
        context.dataStore.edit { it[Keys.automaticSync] = value }

    suspend fun setThemeMode(value: ThemeMode) =
        context.dataStore.edit { it[Keys.themeMode] = value.name }

    suspend fun setLanguageMode(value: LanguageMode) =
        context.dataStore.edit { it[Keys.languageMode] = value.name }

    suspend fun saveScale(address: String, name: String) =
        context.dataStore.edit { it[Keys.scaleAddress] = address; it[Keys.scaleName] = name }

    suspend fun forgetScale() =
        context.dataStore.edit {
            it.remove(Keys.scaleAddress)
            it.remove(Keys.scaleName)
            it.remove(Keys.lastMeasurementFingerprint)
            it[Keys.automaticSync] = false
        }

    suspend fun isLastMeasurement(fingerprint: String): Boolean =
        context.dataStore.data.map { it[Keys.lastMeasurementFingerprint] == fingerprint }.first()

    suspend fun rememberMeasurement(fingerprint: String) =
        context.dataStore.edit { it[Keys.lastMeasurementFingerprint] = fingerprint }
}
