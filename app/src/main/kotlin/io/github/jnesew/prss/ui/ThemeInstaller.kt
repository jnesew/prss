package io.github.jnesew.prss.ui

import android.app.Activity
import io.github.jnesew.prss.R

object ThemeInstaller {
    fun app(activity: Activity) = install(activity, ThemePalette.app(activity))
    fun reader(activity: Activity) = install(activity, ThemePalette.reader(activity))

    private fun install(activity: Activity, palette: ThemePalette) {
        activity.setTheme(if (palette.dark) R.style.Theme_PRSS_Dark else R.style.Theme_PRSS)
    }
}
