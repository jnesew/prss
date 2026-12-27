package io.github.jnesew.prss

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import io.github.jnesew.prss.data.FeedRepository
import io.github.jnesew.prss.data.TimelineScope
import io.github.jnesew.prss.model.SourceSummary
import io.github.jnesew.prss.sync.SyncCoordinator
import io.github.jnesew.prss.ui.ListPosition
import io.github.jnesew.prss.ui.RefreshState
import io.github.jnesew.prss.ui.ThemeInstaller
import io.github.jnesew.prss.ui.ThemePalette
import io.github.jnesew.prss.ui.TimelineView
import io.github.jnesew.prss.ui.Ui
import io.github.jnesew.prss.ui.message

class SourceActivity : Activity() {
    private var sourceId = -1L
    private lateinit var palette: ThemePalette
    private lateinit var header: LinearLayout
    private lateinit var timeline: TimelineView
    private var source: SourceSummary? = null
    private var unread = false
    private var firstResume = true
    private lateinit var refresh: RefreshState
    private var status = ""
    private val positions = mutableMapOf<Boolean, ListPosition>()

    override fun onCreate(state: Bundle?) {
        ThemeInstaller.app(this)
        super.onCreate(state)
        refresh = lastNonConfigurationInstance as? RefreshState ?: RefreshState()
        sourceId = intent.getLongExtra(EXTRA_SOURCE_ID, -1)
        unread = state?.getBoolean("unread") ?: false
        for (value in listOf(false, true)) positions[value] = ListPosition.restore(state, "position_$value")
        palette = ThemePalette.app(this)
        ThemePalette.applyWindow(this, palette)
        header = Ui.vertical(this, palette)
        timeline = TimelineView(this, palette, TimelineScope(sourceId = sourceId, unread = unread)) { id ->
            startActivity(Intent(this, ReaderActivity::class.java).putExtra(ReaderActivity.EXTRA_ARTICLE_ID, id))
        }
        Ui.setContentView(this, Ui.vertical(this, palette).apply {
            addView(header)
            addView(timeline.view, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        })
        showHeader()
        reload(positions.getValue(unread))
    }

    override fun onStart() {
        super.onStart()
        showHeader()
        refresh.changed = {
            if (!isFinishing && !isDestroyed) {
                showHeader()
                if (!refresh.pending) reload()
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
        if (firstResume) firstResume = false else reload()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        positions[unread] = timeline.position()
        outState.putBoolean("unread", unread)
        for ((value, position) in positions) outState.putLongArray("position_$value", position.save())
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        timeline.close()
        super.onDestroy()
    }

    private fun reload(position: ListPosition = timeline.position()) {
        FeedRepository.get(this).submit({ sources.active(sourceId) }) { result ->
            if (isDestroyed || isFinishing) return@submit
            result.onSuccess { loaded ->
                if (loaded == null) {
                    finish()
                } else {
                    source = loaded
                    timeline.configureImages(loaded.showThumbnails, loaded.imagePolicy)
                    timeline.reload(position)
                    showHeader()
                }
            }.onFailure {
                status = "Could not load feed"
                showHeader()
            }
        }
    }

    private fun showHeader() {
        header.removeAllViews()
        header.addView(Ui.topBar(this, palette, source?.name ?: "Feed", true, "", null))
        val actions = Ui.horizontal(this)
        actions.addView(Ui.actionText(this, "Feed settings", palette).apply {
            setOnClickListener {
                startActivity(Intent(this@SourceActivity, SourceSettingsActivity::class.java)
                    .putExtra(SourceSettingsActivity.EXTRA_SOURCE_ID, sourceId))
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(Ui.actionText(this, if (refresh.pending) "Refreshing…" else "Refresh", palette).apply {
            isEnabled = !refresh.pending
            setOnClickListener { refresh() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(actions)
        val message = refresh.message.ifEmpty { status }
        if (message.isNotBlank()) header.addView(Ui.text(this, message, 13, palette.secondaryText))
        header.addView(TimelineView.filters(this, palette, unread, { value ->
            if (value != unread) {
                positions[unread] = timeline.position()
                unread = value
                timeline.filter(unread, positions.getValue(unread))
                showHeader()
            }
        }, { timeline.confirmMarkAll("Mark unread articles in this feed as read?") }))
    }

    private fun refresh() {
        val coordinator = SyncCoordinator.get(this)
        val id = sourceId
        refresh.run { complete -> coordinator.refresh(id) { complete(it.message()) } }
    }

    companion object {
        const val EXTRA_SOURCE_ID = "source_id"
    }
}
