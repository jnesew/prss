package io.github.jnesew.prss

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import io.github.jnesew.prss.data.FeedRepository
import io.github.jnesew.prss.data.ReaderPreferences
import io.github.jnesew.prss.data.TimelineScope
import io.github.jnesew.prss.sync.SyncCoordinator
import io.github.jnesew.prss.sync.SyncScheduler
import io.github.jnesew.prss.ui.ListPosition
import io.github.jnesew.prss.ui.RefreshState
import io.github.jnesew.prss.ui.SettingsView
import io.github.jnesew.prss.ui.SourceAdapter
import io.github.jnesew.prss.ui.ThemeInstaller
import io.github.jnesew.prss.ui.ThemePalette
import io.github.jnesew.prss.ui.TimelineView
import io.github.jnesew.prss.ui.Ui
import io.github.jnesew.prss.ui.message
import kotlin.math.ceil

class MainActivity : Activity() {
    private enum class Tab(val title: String) { LATEST("Latest"), FEEDS("Feeds"), SAVED("Saved"), SETTINGS("Settings") }

    private class ScreenState(saved: Bundle?) {
        var tab = Tab.entries.firstOrNull { it.name == saved?.getString("tab") } ?: Tab.LATEST
        var unread = saved?.getBoolean("unread") ?: false
        var includePrivateExport = saved?.getBoolean("private_export") ?: false
        var settingsScroll = saved?.getInt("settings_scroll") ?: 0
        val positions = mutableMapOf<String, ListPosition>().apply {
            for (key in listOf("LATEST", "UNREAD", "FEEDS", "SAVED")) put(key, ListPosition.restore(saved, key))
        }
        val positionKey: String get() = if (tab == Tab.LATEST && unread) "UNREAD" else tab.name

        fun save(out: Bundle) {
            out.putString("tab", tab.name)
            out.putBoolean("unread", unread)
            out.putBoolean("private_export", includePrivateExport)
            out.putInt("settings_scroll", settingsScroll)
            for ((key, position) in positions) out.putLongArray(key, position.save())
        }
    }

    private lateinit var screen: ScreenState
    private lateinit var repository: FeedRepository
    private lateinit var sync: SyncCoordinator
    private lateinit var preferences: ReaderPreferences
    private lateinit var palette: ThemePalette
    private lateinit var header: LinearLayout
    private lateinit var body: FrameLayout
    private lateinit var navigation: LinearLayout
    private var timeline: TimelineView? = null
    private var feedList: ListView? = null
    private var feedAdapter: SourceAdapter? = null
    private var settings: ScrollView? = null
    private var screenVersion = 0
    private var firstResume = true
    private lateinit var refresh: RefreshState

    override fun onCreate(state: Bundle?) {
        ThemeInstaller.app(this)
        super.onCreate(state)
        refresh = lastNonConfigurationInstance as? RefreshState ?: RefreshState()
        screen = ScreenState(state)
        repository = FeedRepository.get(this)
        sync = SyncCoordinator.get(this)
        preferences = ReaderPreferences(this)
        palette = ThemePalette.app(this)
        ThemePalette.applyWindow(this, palette)
        val root = Ui.vertical(this, palette)
        header = Ui.vertical(this, palette)
        body = FrameLayout(this)
        navigation = Ui.horizontal(this)
        root.addView(header)
        root.addView(body, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        root.addView(Ui.divider(this, palette))
        root.addView(navigation, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        Ui.setContentView(this, root)
        showTab()
        SyncScheduler.schedule(this)
        if (state == null && preferences.refreshWhenOpened() &&
            System.currentTimeMillis() - preferences.lastForegroundRefresh() > 5 * 60_000L
        ) {
            repository.submit({ sources.active().isNotEmpty() }) {
                if (alive() && it.getOrDefault(false)) refreshAll()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (screen.tab == Tab.LATEST) showHeader()
        refresh.changed = {
            if (!isFinishing && !isDestroyed) {
                if (screen.tab == Tab.LATEST) showHeader()
                if (!refresh.pending) reloadCurrent()
            }
        }
    }

    override fun onStop() {
        refresh.changed = null
        super.onStop()
    }

    override fun onRetainNonConfigurationInstance(): Any = refresh

    override fun onResume() {
        super.onResume()
        if (firstResume) firstResume = false else reloadCurrent()
    }

    override fun onSaveInstanceState(state: Bundle) {
        rememberPosition()
        screen.save(state)
        super.onSaveInstanceState(state)
    }

    override fun onDestroy() {
        timeline?.close()
        super.onDestroy()
    }

    private fun rememberPosition() {
        timeline?.let { screen.positions[screen.positionKey] = it.position() }
        feedList?.let {
            val index = it.firstVisiblePosition
            val id = feedAdapter?.takeIf { adapter -> index < adapter.count }?.getItemId(index) ?: -1L
            screen.positions["FEEDS"] = ListPosition(id, index, it.getChildAt(0)?.top ?: 0)
        }
        settings?.let { screen.settingsScroll = it.scrollY }
    }

    private fun showTab() {
        screenVersion++
        timeline?.close()
        timeline = null
        feedList = null
        feedAdapter = null
        settings = null
        body.removeAllViews()
        when (screen.tab) {
            Tab.LATEST, Tab.SAVED -> {
                val scope = TimelineScope(unread = screen.tab == Tab.LATEST && screen.unread, saved = screen.tab == Tab.SAVED)
                timeline = TimelineView(this, palette, scope, ::openArticle).also {
                    body.addView(it.view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                    it.reload(screen.positions.getValue(screen.positionKey))
                }
            }
            Tab.FEEDS -> showFeeds()
            Tab.SETTINGS -> {
                val scroll = SettingsView(this, palette, preferences, ::chooseOpml, ::choosePrivateExport) {
                    startActivity(Intent(this, LicensesActivity::class.java))
                }.create()
                settings = scroll
                body.addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                scroll.post { scroll.scrollTo(0, screen.settingsScroll) }
            }
        }
        showHeader()
        showNavigation()
    }

    private fun showHeader() {
        header.removeAllViews()
        val action = when (screen.tab) {
            Tab.LATEST -> if (refresh.pending) "Refreshing…" else "Refresh"
            Tab.FEEDS -> "Add feed"
            else -> ""
        }
        header.addView(Ui.topBar(this, palette, screen.tab.title, false, action) {
            when (screen.tab) {
                Tab.LATEST -> refreshAll()
                Tab.FEEDS -> startActivity(Intent(this, AddFeedActivity::class.java))
                else -> Unit
            }
        })
        when (screen.tab) {
            Tab.LATEST -> {
                if (refresh.message.isNotBlank())
                    header.addView(Ui.text(this, refresh.message, 13, palette.secondaryText).apply {
                        setPadding(Ui.dp(this@MainActivity, 10), 0, Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 4))
                    })
                header.addView(TimelineView.filters(this, palette, screen.unread, { unread ->
                    if (screen.unread != unread) {
                        rememberPosition()
                        screen.unread = unread
                        timeline?.filter(unread, screen.positions.getValue(screen.positionKey))
                        showHeader()
                    }
                }, { timeline?.confirmMarkAll("Mark unread articles from all active feeds as read?") }))
            }
            else -> Unit
        }
    }

    private fun showNavigation() {
        navigation.removeAllViews()
        val items = Tab.entries.map { tab ->
            val selected = screen.tab == tab
            Ui.actionText(this, tab.title, palette).apply {
                isSelected = selected
                textSize = 13f
                setPadding(Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 5),
                    Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 5))
                setTextColor(if (selected) palette.accent else palette.secondaryText)
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setOnClickListener {
                    if (screen.tab != tab) {
                        rememberPosition()
                        screen.tab = tab
                        showTab()
                    }
                }
            }
        }
        fun width(item: TextView): Int =
            maxOf(item.minWidth, ceil(item.paint.measureText(item.text.toString())).toInt() +
                item.paddingLeft + item.paddingRight)
        fun fill(row: LinearLayout, labels: List<TextView>) {
            for (label in labels) row.addView(label, LinearLayout.LayoutParams(width(label), WRAP_CONTENT, 1f))
        }
        val availableWidth = Ui.dp(this, resources.configuration.screenWidthDp)
        if (items.sumOf(::width) <= availableWidth) {
            navigation.orientation = LinearLayout.HORIZONTAL
            fill(navigation, items)
        } else {
            navigation.orientation = LinearLayout.VERTICAL
            for (pair in items.chunked(2)) {
                navigation.addView(Ui.horizontal(this).apply { fill(this, pair) },
                    ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            }
        }
    }

    private fun showFeeds() {
        val adapter = SourceAdapter(this, palette)
        val empty = Ui.text(this, "Loading…", 16, palette.secondaryText).apply {
            gravity = android.view.Gravity.CENTER
        }
        val list = ListView(this).apply {
            this.adapter = adapter
            setOnItemClickListener { _, _, _, id ->
                startActivity(Intent(this@MainActivity, SourceActivity::class.java)
                    .putExtra(SourceActivity.EXTRA_SOURCE_ID, id))
            }
        }
        feedAdapter = adapter
        feedList = list
        body.addView(list, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        body.addView(empty, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        list.emptyView = empty
        reloadFeeds(screen.positions.getValue("FEEDS"))
    }

    private fun reloadCurrent() {
        timeline?.reload()
        if (screen.tab == Tab.FEEDS) {
            rememberPosition()
            reloadFeeds(screen.positions.getValue("FEEDS"))
        }
    }

    private fun reloadFeeds(position: ListPosition) {
        val version = screenVersion
        repository.submit({ sources.active() }) { result ->
            if (!alive() || version != screenVersion) return@submit
            val list = feedList ?: return@submit
            val adapter = feedAdapter ?: return@submit
            val empty = list.emptyView as TextView
            result.onSuccess { feeds ->
                empty.text = "No feeds yet."
                adapter.setSources(feeds)
                val index = feeds.indexOfFirst { it.id == position.id }.takeIf { it >= 0 }
                    ?: position.index.coerceAtMost(feeds.lastIndex)
                if (index >= 0) list.setSelectionFromTop(index, position.top)
            }.onFailure { empty.text = "Could not load feeds" }
        }
    }

    private fun openArticle(id: Long) {
        startActivity(Intent(this, ReaderActivity::class.java).putExtra(ReaderActivity.EXTRA_ARTICLE_ID, id))
    }

    private fun refreshAll() {
        val coordinator = sync
        refresh.run { complete -> coordinator.refreshAll { complete(it.message()) } }
    }

    private fun chooseOpml() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("text/*"), IMPORT_OPML)
    }

    private fun choosePrivateExport() {
        AlertDialog.Builder(this).setTitle("Private feed links")
            .setItems(arrayOf("Exclude private links", "Include private links")) { _, which ->
                screen.includePrivateExport = which == 1
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/x-opml")
                    .putExtra(Intent.EXTRA_TITLE, "prss-subscriptions.opml"), EXPORT_OPML)
            }.setNegativeButton("Cancel", null).show()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val includePrivate = screen.includePrivateExport
        when (requestCode) {
            IMPORT_OPML -> repository.submit({ feeds.import(uri) }) { result ->
                if (!alive()) return@submit
                result.onSuccess { count ->
                    toast("$count feeds imported")
                    rememberPosition()
                    screen.tab = Tab.FEEDS
                    showTab()
                    SyncScheduler.schedule(this)
                    refreshAll()
                }.onFailure { toast("Could not import OPML") }
            }
            EXPORT_OPML -> repository.submit({ feeds.export(uri, includePrivate) }) { result ->
                if (!alive()) return@submit
                result.onSuccess { toast("$it feeds exported") }.onFailure { toast("Could not export OPML") }
            }
        }
    }

    private fun alive() = !isDestroyed && !isFinishing
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    companion object {
        private const val IMPORT_OPML = 4101
        private const val EXPORT_OPML = 4102
    }
}
