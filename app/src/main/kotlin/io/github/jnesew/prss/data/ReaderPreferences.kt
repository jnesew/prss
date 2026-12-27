package io.github.jnesew.prss.data

import android.content.Context

class ReaderPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("prss_preferences", Context.MODE_PRIVATE)

    var appTheme: String
        get() = preferences.getString("app_theme", APP_SYSTEM) ?: APP_SYSTEM
        set(value) {
            preferences.edit().putString("app_theme", value).apply()
        }

    var readerTheme: String
        get() = preferences.getString("reader_theme", READER_SEPIA) ?: READER_SEPIA
        set(value) {
            preferences.edit().putString("reader_theme", value).apply()
        }

    var readerTextSize: Int
        get() = preferences.getInt("reader_text_size", 19)
        set(value) {
            preferences.edit().putInt("reader_text_size", value.coerceIn(14, 30)).apply()
        }

    fun refreshWhenOpened(): Boolean = preferences.getBoolean("refresh_when_opened", true)

    fun setRefreshWhenOpened(enabled: Boolean) {
        preferences.edit().putBoolean("refresh_when_opened", enabled).apply()
    }

    fun backgroundRefresh(): Boolean = preferences.getBoolean("background_refresh", true)

    fun setBackgroundRefresh(enabled: Boolean) {
        preferences.edit().putBoolean("background_refresh", enabled).apply()
    }

    fun refreshIntervalMinutes(): Long = preferences.getLong("refresh_interval_minutes", 60L)

    fun setRefreshIntervalMinutes(minutes: Long) {
        preferences.edit().putLong("refresh_interval_minutes", maxOf(15L, minutes)).apply()
    }

    fun networkPolicy(): String = preferences.getString("network_policy", "any") ?: "any"

    fun setNetworkPolicy(policy: String) {
        preferences.edit().putString("network_policy", policy).apply()
    }

    fun lastForegroundRefresh(): Long = preferences.getLong("last_foreground_refresh", 0L)

    fun setLastForegroundRefresh(time: Long) {
        preferences.edit().putLong("last_foreground_refresh", time).apply()
    }

    companion object {
        const val APP_SYSTEM = "system"
        const val APP_LIGHT = "light"
        const val APP_DARK = "dark"
        const val READER_FOLLOW = "follow"
        const val READER_LIGHT = "light"
        const val READER_SEPIA = "sepia"
        const val READER_DARK = "dark"
    }
}
