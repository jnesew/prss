package io.github.jnesew.prss.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.WindowInsetsController
import io.github.jnesew.prss.data.ReaderPreferences

class ThemePalette
private constructor(
    val background: Int,
    val surface: Int,
    val text: Int,
    val secondaryText: Int,
    val accent: Int,
    val onAccent: Int,
    val divider: Int,
    val danger: Int,
    val dark: Boolean,
) {
    val link: Int get() = accent

    companion object {
        fun app(context: Context): ThemePalette {
            val setting = ReaderPreferences(context).appTheme
            val systemDark =
                context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                    Configuration.UI_MODE_NIGHT_YES
            return if (
                setting == ReaderPreferences.APP_DARK ||
                    setting == ReaderPreferences.APP_SYSTEM && systemDark
            )
                dark()
            else light()
        }

        fun reader(context: Context): ThemePalette =
            when (ReaderPreferences(context).readerTheme) {
                ReaderPreferences.READER_LIGHT -> light()
                ReaderPreferences.READER_DARK -> dark()
                ReaderPreferences.READER_FOLLOW -> app(context)
                else -> sepia()
            }

        fun light() =
            ThemePalette(
                Color.rgb(247, 248, 250),
                Color.WHITE,
                Color.rgb(22, 26, 32),
                Color.rgb(91, 99, 112),
                Color.rgb(21, 91, 203),
                Color.WHITE,
                Color.rgb(224, 228, 234),
                Color.rgb(190, 34, 34),
                false,
            )

        fun dark() =
            ThemePalette(
                Color.rgb(15, 17, 20),
                Color.rgb(23, 26, 30),
                Color.rgb(239, 241, 244),
                Color.rgb(167, 174, 184),
                Color.rgb(105, 160, 255),
                Color.rgb(15, 17, 20),
                Color.rgb(49, 54, 61),
                Color.rgb(255, 116, 116),
                true,
            )

        fun sepia() =
            ThemePalette(
                Color.rgb(244, 236, 216),
                Color.rgb(248, 241, 224),
                Color.rgb(61, 49, 38),
                Color.rgb(108, 88, 68),
                Color.rgb(138, 90, 48),
                Color.WHITE,
                Color.rgb(218, 204, 177),
                Color.rgb(164, 54, 43),
                false,
            )

        fun applyWindow(activity: Activity, palette: ThemePalette) {
            val window = activity.window
            window.statusBarColor = palette.background
            // Android 8.0 cannot draw dark navigation icons on a light system bar.
            window.navigationBarColor =
                if (Build.VERSION.SDK_INT < 27 && !palette.dark) Color.BLACK else palette.background
            if (Build.VERSION.SDK_INT >= 30) {
                val mask =
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                window.decorView.windowInsetsController?.setSystemBarsAppearance(
                    if (palette.dark) 0 else mask,
                    mask,
                )
            } else {
                var flags = if (palette.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                if (!palette.dark && Build.VERSION.SDK_INT >= 27)
                    flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                window.decorView.systemUiVisibility = flags
            }
        }
    }
}
