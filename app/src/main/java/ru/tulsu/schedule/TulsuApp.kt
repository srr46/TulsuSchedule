package ru.tulsu.schedule

import android.app.Application
import ru.tulsu.schedule.ui.ThemeHelper

class TulsuApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val themeMode = ThemeHelper.getSavedTheme(this)
        ThemeHelper.applyTheme(this, themeMode)
    }
}
