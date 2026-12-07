package com.example.data.local

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppSettings
import com.example.data.model.DeviceType
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import kotlin.random.Random

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "landrop_prefs")

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_ALIAS = stringPreferencesKey("device_alias")
        val DEVICE_TYPE = stringPreferencesKey("device_type")
        val SERVER_PORT = intPreferencesKey("server_port")
        val USE_TLS = booleanPreferencesKey("use_tls")
        val AUTO_ACCEPT_ALL = booleanPreferencesKey("auto_accept_all")
        val AUTO_ACCEPT_TRUSTED = booleanPreferencesKey("auto_accept_trusted")
        val SECURITY_PIN = stringPreferencesKey("security_pin")
        val SAVE_FOLDER_URI = stringPreferencesKey("save_folder_uri")
        val SAVE_FOLDER_LABEL = stringPreferencesKey("save_folder_label")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val WEB_SHARE_ENABLED = booleanPreferencesKey("web_share_enabled")
        val WEB_SHARE_ALLOW_UPLOAD = booleanPreferencesKey("web_share_allow_upload")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            deviceId = prefs[Keys.DEVICE_ID].orEmpty(),
            deviceAlias = prefs[Keys.DEVICE_ALIAS] ?: generateFriendlyAlias(),
            deviceType = DeviceType.fromWire(prefs[Keys.DEVICE_TYPE]),
            serverPort = (prefs[Keys.SERVER_PORT] ?: DEFAULT_PORT).coerceIn(1024, 65535),
            useTls = prefs[Keys.USE_TLS] ?: false,
            autoAcceptAll = prefs[Keys.AUTO_ACCEPT_ALL] ?: false,
            autoAcceptTrusted = prefs[Keys.AUTO_ACCEPT_TRUSTED] ?: true,
            securityPin = prefs[Keys.SECURITY_PIN].orEmpty(),
            saveFolderUri = prefs[Keys.SAVE_FOLDER_URI].orEmpty(),
            saveFolderLabel = prefs[Keys.SAVE_FOLDER_LABEL] ?: DEFAULT_SAVE_FOLDER_LABEL,
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
            }.getOrDefault(ThemeMode.SYSTEM),
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            webShareEnabled = prefs[Keys.WEB_SHARE_ENABLED] ?: false,
            webShareAllowUpload = prefs[Keys.WEB_SHARE_ALLOW_UPLOAD] ?: true
        )
    }

    suspend fun ensureInitialized(): AppSettings {
        val current = context.dataStore.data.first()
        if (current[Keys.DEVICE_ID].isNullOrBlank() || current[Keys.DEVICE_ALIAS].isNullOrBlank()) {
            val isTablet = context.resources.configuration.smallestScreenWidthDp >= 600
            context.dataStore.edit { prefs ->
                if (prefs[Keys.DEVICE_ID].isNullOrBlank()) {
                    prefs[Keys.DEVICE_ID] = UUID.randomUUID().toString()
                }
                if (prefs[Keys.DEVICE_ALIAS].isNullOrBlank()) {
                    prefs[Keys.DEVICE_ALIAS] = generateFriendlyAlias()
                }
                if (prefs[Keys.DEVICE_TYPE].isNullOrBlank()) {
                    prefs[Keys.DEVICE_TYPE] = if (isTablet) DeviceType.TABLET.name else DeviceType.PHONE.name
                }
            }
        }
        return settingsFlow.first()
    }

    suspend fun setDeviceAlias(alias: String) {
        val cleaned = alias.trim().take(40)
        if (cleaned.isNotEmpty()) {
            context.dataStore.edit { it[Keys.DEVICE_ALIAS] = cleaned }
        }
    }

    suspend fun randomizeAlias(): String {
        val fresh = generateFriendlyAlias()
        context.dataStore.edit { it[Keys.DEVICE_ALIAS] = fresh }
        return fresh
    }

    suspend fun setDeviceType(type: DeviceType) {
        context.dataStore.edit { it[Keys.DEVICE_TYPE] = type.name }
    }

    suspend fun setServerPort(port: Int) {
        context.dataStore.edit { it[Keys.SERVER_PORT] = port.coerceIn(1024, 65535) }
    }

    suspend fun setUseTls(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_TLS] = enabled }
    }

    suspend fun setAutoAcceptAll(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_ACCEPT_ALL] = enabled }
    }

    suspend fun setAutoAcceptTrusted(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_ACCEPT_TRUSTED] = enabled }
    }

    suspend fun setSecurityPin(pin: String) {
        val digitsOnly = pin.filter { it.isDigit() }.take(6)
        context.dataStore.edit { it[Keys.SECURITY_PIN] = digitsOnly }
    }

    suspend fun setSaveFolder(uri: String, label: String) {
        context.dataStore.edit {
            it[Keys.SAVE_FOLDER_URI] = uri
            it[Keys.SAVE_FOLDER_LABEL] = label.ifBlank { DEFAULT_SAVE_FOLDER_LABEL }
        }
    }

    suspend fun resetSaveFolder() {
        context.dataStore.edit {
            it[Keys.SAVE_FOLDER_URI] = ""
            it[Keys.SAVE_FOLDER_LABEL] = DEFAULT_SAVE_FOLDER_LABEL
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setWebShareEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WEB_SHARE_ENABLED] = enabled }
    }

    suspend fun setWebShareAllowUpload(allow: Boolean) {
        context.dataStore.edit { it[Keys.WEB_SHARE_ALLOW_UPLOAD] = allow }
    }

    companion object {
        const val DEFAULT_PORT = 53317
        const val DEFAULT_SAVE_FOLDER_LABEL = "Download/LanDrop"

        private val ANIMALS = listOf(
            "Elang", "Garuda", "Harimau", "Rajawali", "Lumba",
            "Kancil", "Cendrawasih", "Komodo", "Hiu", "Rubah",
            "Falcon", "Merpati", "Naga", "Kijang", "Panther"
        )
        private val COLORS = listOf(
            "Biru", "Cyan", "Emas", "Perak", "Zamrud",
            "Surya", "Kilat", "Samudra", "Koral", "Langit",
            "Arktik", "Safir", "Indigo", "Nova"
        )

        fun shortDeviceModel(): String {
            val brand = Build.BRAND.orEmpty().replaceFirstChar { it.uppercase() }
            val model = Build.MODEL.orEmpty().trim()
            return when {
                model.isBlank() -> "Android"
                model.startsWith(brand, ignoreCase = true) -> model.take(18)
                else -> "$brand $model".take(18)
            }
        }

        fun generateFriendlyAlias(): String {
            val prefix = shortDeviceModel()
            val animal = ANIMALS[Random.nextInt(ANIMALS.size)]
            val color = COLORS[Random.nextInt(COLORS.size)]
            return "$prefix - $animal $color"
        }
    }
}
