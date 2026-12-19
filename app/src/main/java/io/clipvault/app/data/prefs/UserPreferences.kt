package io.clipvault.app.data.prefs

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

private val Context.userPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clipvault_prefs"
)

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
    AMOLED("纯黑 AMOLED")
}

enum class AccentPreset(val label: String, val seedArgb: Long) {
    INDIGO("深空靛蓝", 0xFF3F51B5),
    TEAL("青碧薄荷", 0xFF00897B),
    AMBER("暖珀鎏金", 0xFFE65100),
    ROSE("绯樱玫瑰", 0xFFC2185B),
    SLATE("极简岩灰", 0xFF455A64)
}

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val accentPreset: AccentPreset = AccentPreset.INDIGO,
    val vaultAutoLockSeconds: Int = 60,
    val secureScreenOnVault: Boolean = true,
    val sensitiveAutoClearSeconds: Int = 45,
    val persistentNotification: Boolean = false,
    val floatingBubble: Boolean = false,
    val adbLogcatWatcher: Boolean = false,
    val accessibilityAutoCapture: Boolean = false,
    val compactCards: Boolean = false,
    val autoCaptureOnAppOpen: Boolean = true,
    val lastSeenClipboardHash: String = ""
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val VAULT_AUTO_LOCK_SECONDS = intPreferencesKey("vault_auto_lock_seconds")
        val SECURE_SCREEN_ON_VAULT = booleanPreferencesKey("secure_screen_on_vault")
        val SENSITIVE_AUTO_CLEAR_SECONDS = intPreferencesKey("sensitive_auto_clear_seconds")
        val PERSISTENT_NOTIFICATION = booleanPreferencesKey("persistent_notification")
        val FLOATING_BUBBLE = booleanPreferencesKey("floating_bubble")
        val ADB_LOGCAT_WATCHER = booleanPreferencesKey("adb_logcat_watcher")
        val ACCESSIBILITY_AUTO_CAPTURE = booleanPreferencesKey("accessibility_auto_capture")
        val COMPACT_CARDS = booleanPreferencesKey("compact_cards")
        val AUTO_CAPTURE_ON_APP_OPEN = booleanPreferencesKey("auto_capture_on_app_open")
        val LAST_SEEN_CLIPBOARD_HASH = stringPreferencesKey("last_seen_clipboard_hash")
    }

    val settingsFlow: Flow<UserSettings> = context.userPrefsDataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { raw ->
                ThemeMode.entries.firstOrNull { it.name == raw }
            } ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            accentPreset = prefs[Keys.ACCENT_PRESET]?.let { raw ->
                AccentPreset.entries.firstOrNull { it.name == raw }
            } ?: AccentPreset.INDIGO,
            vaultAutoLockSeconds = prefs[Keys.VAULT_AUTO_LOCK_SECONDS] ?: 60,
            secureScreenOnVault = prefs[Keys.SECURE_SCREEN_ON_VAULT] ?: true,
            sensitiveAutoClearSeconds = prefs[Keys.SENSITIVE_AUTO_CLEAR_SECONDS] ?: 45,
            persistentNotification = prefs[Keys.PERSISTENT_NOTIFICATION] ?: false,
            floatingBubble = prefs[Keys.FLOATING_BUBBLE] ?: false,
            adbLogcatWatcher = prefs[Keys.ADB_LOGCAT_WATCHER] ?: false,
            accessibilityAutoCapture = prefs[Keys.ACCESSIBILITY_AUTO_CAPTURE] ?: false,
            compactCards = prefs[Keys.COMPACT_CARDS] ?: false,
            autoCaptureOnAppOpen = prefs[Keys.AUTO_CAPTURE_ON_APP_OPEN] ?: true,
            lastSeenClipboardHash = prefs[Keys.LAST_SEEN_CLIPBOARD_HASH] ?: ""
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.userPrefsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.userPrefsDataStore.edit { it[Keys.ACCENT_PRESET] = preset.name }
    }

    suspend fun setVaultAutoLockSeconds(seconds: Int) {
        context.userPrefsDataStore.edit { it[Keys.VAULT_AUTO_LOCK_SECONDS] = seconds }
    }

    suspend fun setSecureScreenOnVault(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.SECURE_SCREEN_ON_VAULT] = enabled }
    }

    suspend fun setSensitiveAutoClearSeconds(seconds: Int) {
        context.userPrefsDataStore.edit { it[Keys.SENSITIVE_AUTO_CLEAR_SECONDS] = seconds }
    }

    suspend fun setPersistentNotification(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.PERSISTENT_NOTIFICATION] = enabled }
    }

    suspend fun setFloatingBubble(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.FLOATING_BUBBLE] = enabled }
    }

    suspend fun setAdbLogcatWatcher(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.ADB_LOGCAT_WATCHER] = enabled }
    }

    suspend fun setAccessibilityAutoCapture(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.ACCESSIBILITY_AUTO_CAPTURE] = enabled }
    }

    suspend fun setCompactCards(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.COMPACT_CARDS] = enabled }
    }

    suspend fun setAutoCaptureOnAppOpen(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.AUTO_CAPTURE_ON_APP_OPEN] = enabled }
    }

    suspend fun setLastSeenClipboardHash(hash: String) {
        context.userPrefsDataStore.edit { it[Keys.LAST_SEEN_CLIPBOARD_HASH] = hash }
    }
}
