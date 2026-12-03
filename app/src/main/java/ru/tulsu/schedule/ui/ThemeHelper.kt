package ru.tulsu.schedule.ui

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate

object ThemeHelper {

    private const val PREFS_NAME = "tulsu_schedule_prefs"
    private const val KEY_THEME_MODE = "theme_mode"

    fun getSavedTheme(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_THEME_MODE, "dark") ?: "dark"
    }

    fun saveThemeSync(context: Context, themeMode: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_THEME_MODE, themeMode).commit()
    }

    fun toNightMode(themeMode: String): Int {
        return if (themeMode == "light") {
            AppCompatDelegate.MODE_NIGHT_NO
        } else {
            AppCompatDelegate.MODE_NIGHT_YES
        }
    }

    /**
     * Applies theme reliably across stock Android and Xiaomi MIUI / HyperOS.
     * On API 31+, also updates UiModeManager.setApplicationNightMode so MIUI/HyperOS
     * does not force-invert light mode when the system is in dark mode.
     */
    fun applyTheme(context: Context, themeMode: String) {
        val appCompatMode = toNightMode(themeMode)
        AppCompatDelegate.setDefaultNightMode(appCompatMode)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
                uiModeManager?.setApplicationNightMode(
                    if (themeMode == "light") UiModeManager.MODE_NIGHT_NO
                    else UiModeManager.MODE_NIGHT_YES
                )
            } catch (_: Exception) {
                // Fallback to AppCompatDelegate only
            }
        }
    }
}
