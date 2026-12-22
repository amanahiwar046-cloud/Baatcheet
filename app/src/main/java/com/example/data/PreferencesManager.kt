package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "baatcheet_prefs")

class PreferencesManager(private val context: Context) {

    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val ABOUT_TEXT = stringPreferencesKey("about_text")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val COMPRESSION_PRESET = stringPreferencesKey("compression_preset")
        val STRICT_OFFLINE = booleanPreferencesKey("strict_offline")
        val CONNECTIVITY_MODE = stringPreferencesKey("connectivity_mode")
        val RELAY_SERVER_URL = stringPreferencesKey("relay_server_url")
        val AUTO_CLEAN_CACHE = booleanPreferencesKey("auto_clean_cache")
        val MAX_CACHE_MB = intPreferencesKey("max_cache_mb")
        val AUTO_RETRY_QUEUE = booleanPreferencesKey("auto_retry_queue")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val presetName = prefs[Keys.COMPRESSION_PRESET] ?: CompressionPreset.BALANCED.name
        val themeName = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        val modeName = prefs[Keys.CONNECTIVITY_MODE] ?: ConnectivityMode.AUTO_HYBRID.name
        val existingDeviceId = prefs[Keys.DEVICE_ID] ?: ""
        UserPreferences(
            displayName = prefs[Keys.DISPLAY_NAME] ?: "Aarav Sharma",
            aboutText = prefs[Keys.ABOUT_TEXT] ?: "Available online & offline",
            deviceId = existingDeviceId,
            defaultCompression = runCatching { CompressionPreset.valueOf(presetName) }
                .getOrDefault(CompressionPreset.BALANCED),
            connectivityMode = runCatching { ConnectivityMode.valueOf(modeName) }
                .getOrDefault(ConnectivityMode.AUTO_HYBRID),
            relayServerUrl = prefs[Keys.RELAY_SERVER_URL] ?: "",
            strictOfflineMode = prefs[Keys.STRICT_OFFLINE] ?: false,
            autoCleanCache = prefs[Keys.AUTO_CLEAN_CACHE] ?: true,
            maxCacheLimitMb = prefs[Keys.MAX_CACHE_MB] ?: 250,
            autoRetryQueue = prefs[Keys.AUTO_RETRY_QUEUE] ?: true,
            themeMode = runCatching { ThemeMode.valueOf(themeName) }
                .getOrDefault(ThemeMode.SYSTEM)
        )
    }

    suspend fun ensureDeviceId() {
        context.dataStore.edit { prefs ->
            if (prefs[Keys.DEVICE_ID].isNullOrBlank()) {
                prefs[Keys.DEVICE_ID] = "BC-${UUID.randomUUID().toString().take(8).uppercase()}"
            }
        }
    }

    suspend fun updateProfile(displayName: String, aboutText: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DISPLAY_NAME] = displayName.trim().ifBlank { "Offline User" }
            prefs[Keys.ABOUT_TEXT] = aboutText.trim().ifBlank { "Available offline" }
        }
    }

    suspend fun setDefaultCompression(preset: CompressionPreset) {
        context.dataStore.edit { it[Keys.COMPRESSION_PRESET] = preset.name }
    }

    suspend fun setStrictOfflineMode(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.STRICT_OFFLINE] = enabled
            if (enabled) it[Keys.CONNECTIVITY_MODE] = ConnectivityMode.OFFLINE_P2P_ONLY.name
        }
    }

    suspend fun setConnectivityMode(mode: ConnectivityMode) {
        context.dataStore.edit {
            it[Keys.CONNECTIVITY_MODE] = mode.name
            it[Keys.STRICT_OFFLINE] = (mode == ConnectivityMode.OFFLINE_P2P_ONLY)
        }
    }

    suspend fun setRelayServerUrl(url: String) {
        context.dataStore.edit { it[Keys.RELAY_SERVER_URL] = url.trim() }
    }

    suspend fun setAutoCleanCache(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CLEAN_CACHE] = enabled }
    }

    suspend fun setMaxCacheLimitMb(limitMb: Int) {
        context.dataStore.edit { it[Keys.MAX_CACHE_MB] = limitMb.coerceIn(50, 2000) }
    }

    suspend fun setAutoRetryQueue(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_RETRY_QUEUE] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }
}
