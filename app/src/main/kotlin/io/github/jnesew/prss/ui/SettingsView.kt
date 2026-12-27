package io.github.jnesew.prss.ui

import android.app.Activity
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.Toast
import io.github.jnesew.prss.data.ReaderPreferences
import io.github.jnesew.prss.sync.SyncScheduler

internal class SettingsView(
    private val activity: Activity,
    private val palette: ThemePalette,
    private val preferences: ReaderPreferences,
    private val importOpml: () -> Unit,
    private val exportOpml: () -> Unit,
    private val openLicenses: () -> Unit,
) {
    fun create(): ScrollView {
        val content =
            Ui.vertical(activity, palette).apply {
                setPadding(
                    Ui.dp(activity, 14),
                    0,
                    Ui.dp(activity, 14),
                    Ui.dp(activity, 24),
                )
            }
        val appThemes =
            listOf(
                ReaderPreferences.APP_SYSTEM,
                ReaderPreferences.APP_LIGHT,
                ReaderPreferences.APP_DARK,
            )
        val readerThemes =
            listOf(
                ReaderPreferences.READER_FOLLOW,
                ReaderPreferences.READER_LIGHT,
                ReaderPreferences.READER_SEPIA,
                ReaderPreferences.READER_DARK,
            )
        content.addView(Ui.sectionLabel(activity, "Appearance", palette))
        content.addView(
            Ui.selectionRow(activity, palette,
                "App theme",
                listOf("System", "Light", "Dark"),
                appThemes.indexOf(preferences.appTheme),
            ) { index ->
                val value = appThemes[index]
                if (value != preferences.appTheme) {
                    preferences.appTheme = value
                    activity.recreate()
                }
            }
        )
        content.addView(Ui.divider(activity, palette))
        content.addView(
            Ui.selectionRow(activity, palette,
                "Reader theme",
                listOf("Match app", "Light", "Sepia", "Dark"),
                readerThemes.indexOf(preferences.readerTheme),
            ) {
                preferences.readerTheme = readerThemes[it]
            }
        )
        content.addView(Ui.sectionLabel(activity, "Sync", palette))
        content.addView(
            Ui.switchRow(activity, palette,
                "Refresh when app opens",
                preferences.refreshWhenOpened(),
                preferences::setRefreshWhenOpened,
            )
        )
        content.addView(Ui.divider(activity, palette))
        content.addView(
            Ui.switchRow(activity, palette, "Background refresh", preferences.backgroundRefresh()) {
                preferences.setBackgroundRefresh(it)
                SyncScheduler.schedule(activity)
            }
        )
        content.addView(Ui.divider(activity, palette))
        val intervals = listOf(15L, 30L, 60L, 180L, 360L)
        content.addView(
            Ui.selectionRow(activity, palette,
                "Refresh interval",
                listOf("15 minutes", "30 minutes", "1 hour", "3 hours", "6 hours"),
                intervals.indexOf(preferences.refreshIntervalMinutes()),
            ) {
                preferences.setRefreshIntervalMinutes(intervals[it])
                SyncScheduler.schedule(activity)
            }
        )
        content.addView(Ui.divider(activity, palette))
        content.addView(
            Ui.selectionRow(activity, palette,
                "Network",
                listOf("Any connection", "Wi-Fi only"),
                if (preferences.networkPolicy() == "wifi") 1 else 0,
            ) {
                preferences.setNetworkPolicy(if (it == 1) "wifi" else "any")
                SyncScheduler.schedule(activity)
            }
        )
        content.addView(
            Ui.text(
                    activity,
                    "Background timing follows system battery limits.",
                    13,
                    palette.secondaryText,
                )
                .apply {
                    setPadding(
                        Ui.dp(activity, 8),
                        Ui.dp(activity, 10),
                        Ui.dp(activity, 8),
                        0,
                    )
                }
        )
        content.addView(Ui.sectionLabel(activity, "Subscriptions", palette))
        val importButton =
            Ui.outlinedButton(activity, "Import OPML", palette).apply {
                setOnClickListener { importOpml() }
            }
        content.addView(
            importButton,
            Ui.margins(
                activity,
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                4,
                0,
                4,
                10,
            ),
        )
        val exportButton =
            Ui.outlinedButton(activity, "Export OPML", palette).apply {
                setOnClickListener { exportOpml() }
            }
        content.addView(
            exportButton,
            Ui.margins(
                activity,
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                4,
                0,
                4,
                10,
            ),
        )
        content.addView(
            Ui.text(activity, "Credentials are never exported.", 13, palette.secondaryText).apply {
                setPadding(
                    Ui.dp(activity, 8),
                    0,
                    Ui.dp(activity, 8),
                    Ui.dp(activity, 12),
                )
            }
        )
        content.addView(Ui.sectionLabel(activity, "Storage", palette))
        val clearCache = Ui.labelValue(activity, "Clear thumbnail cache", "Cached thumbnails for all feeds", palette)
        clearCache.isFocusable = true
        clearCache.setOnClickListener {
            ThumbnailLoader(activity).clear {
                if (!activity.isDestroyed && !activity.isFinishing)
                    Toast.makeText(activity, "Thumbnail cache cleared", Toast.LENGTH_SHORT).show()
            }
        }
        content.addView(clearCache)
        content.addView(Ui.sectionLabel(activity, "About", palette))
        content.addView(Ui.labelValue(activity, "PRSS", "Plain RSS · 0.1.0-dev", palette))

        content.addView(Ui.labelValue(activity, "Open source licenses", null, palette).apply {
            isFocusable = true
            setOnClickListener { openLicenses() }
        })

        return ScrollView(activity).apply {
            isFillViewport = true
            addView(content)
        }
    }
}
