package io.github.jnesew.prss.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Toast
import io.github.jnesew.prss.data.FeedRepository
import io.github.jnesew.prss.data.TimelineScope
import io.github.jnesew.prss.model.ArticleRow

internal data class ListPosition(val id: Long = -1, val index: Int = 0, val top: Int = 0) {
    fun save(): LongArray = longArrayOf(id, index.toLong(), top.toLong())

    companion object {
        fun restore(bundle: Bundle?, key: String): ListPosition =
            bundle?.getLongArray(key)?.let { ListPosition(it[0], it[1].toInt(), it[2].toInt()) } ?: ListPosition()
    }
}

internal class TimelineView(
    private val activity: Activity,
    private val palette: ThemePalette,
    private var scope: TimelineScope,
    private val openArticle: (Long) -> Unit,
) {
    private val repository = FeedRepository.get(activity)
    private val rows = mutableListOf<ArticleRow>()
    private var generation = 0
    private var loading = false
    private var more = true
    private var closed = false
    private val adapter = ArticleAdapter(activity, palette, scope.sourceId == null,
        setSaved = { article -> mutate { database.setSaved(article.id, !article.saved) } },
        setRead = { article -> mutate { database.setRead(article.id, !article.read) } })
    private val list = ListView(activity).apply {
        setBackgroundColor(palette.surface)
        dividerHeight = maxOf(1, Ui.dp(activity, 1))
        divider = android.graphics.drawable.ColorDrawable(palette.divider)
        adapter = this@TimelineView.adapter
        setOnItemClickListener { _, _, _, id -> openArticle(id) }
        setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, state: Int) = Unit
            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                if (visible > 0 && first + visible >= total - 8 && total > 0) loadNext()
            }
        })
    }
    private val status = Ui.text(activity, "Loading…", 16, palette.secondaryText).apply {
        gravity = Gravity.CENTER
        setPadding(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), 0)
    }
    val view = FrameLayout(activity).apply {
        addView(list, FrameLayout.LayoutParams(-1, -1))
        addView(status, FrameLayout.LayoutParams(-1, -1))
    }

    fun position(): ListPosition {
        val index = list.firstVisiblePosition
        return ListPosition(rows.getOrNull(index)?.id ?: -1, index, list.getChildAt(0)?.top ?: 0)
    }

    fun close() {
        closed = true
    }

    fun configureImages(show: Boolean, policy: String) {
        if (adapter.thumbnails == show && adapter.imagePolicy == policy) return
        adapter.thumbnails = show
        adapter.imagePolicy = policy
        adapter.notifyDataSetChanged()
    }

    fun filter(unread: Boolean, restore: ListPosition = ListPosition()) {
        scope = scope.copy(unread = unread)
        reload(restore)
    }

    fun reload(restore: ListPosition = position()) {
        val request = ++generation
        val queried = scope
        loading = true
        val limit = maxOf(PAGE_SIZE, restore.index + PAGE_SIZE)
        repository.submit({ timelines.page(queried, null, limit) }) { result ->
            if (!canRender(request)) return@submit
            result.onSuccess { page ->
                more = page.size == limit
                rows.clear()
                rows.addAll(page)
                adapter.setArticles(rows)
                val index = rows.indexOfFirst { it.id == restore.id }.takeIf { it >= 0 }
                    ?: restore.index.coerceAtMost(rows.lastIndex)
                if (index >= 0) list.setSelectionFromTop(index, restore.top)
                updateStatus()
            }.onFailure {
                showError("Could not load articles")
            }
            loading = false
        }
    }

    private fun loadNext() {
        if (closed || loading || !more) return
        val request = generation
        val queried = scope
        val before = rows.lastOrNull() ?: return
        loading = true
        repository.submit({ timelines.page(queried, before, PAGE_SIZE) }) { result ->
            if (!canRender(request)) return@submit
            result.onSuccess { page ->
                more = page.size == PAGE_SIZE
                val existingIds = rows.mapTo(HashSet()) { it.id }
                val additions = page.filter { existingIds.add(it.id) }
                if (additions.isNotEmpty()) {
                    rows.addAll(additions)
                    adapter.notifyDataSetChanged()
                }
            }.onFailure { showError("Could not load older articles") }
            loading = false
        }
    }

    fun confirmMarkAll(label: String) {
        AlertDialog.Builder(activity)
            .setTitle("Mark all read?")
            .setMessage(label)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Mark all read") { _, _ ->
                val target = scope
                mutate { timelines.markAllRead(target) }
            }.show()
    }

    private fun mutate(action: FeedRepository.Access.() -> Unit) {
        repository.submit(action) { result ->
            if (closed || activity.isDestroyed || activity.isFinishing) return@submit
            result.onSuccess { reload() }.onFailure { showError("Could not update articles") }
        }
    }

    private fun updateStatus() {
        status.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        status.text = when {
            scope.saved -> "Saved articles appear here."
            scope.unread -> "No unread articles."
            else -> "No articles yet."
        }
    }

    private fun showError(message: String) {
        if (rows.isEmpty()) {
            status.visibility = View.VISIBLE
            status.text = message
        } else Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }

    private fun canRender(request: Int) =
        !closed && !activity.isDestroyed && !activity.isFinishing && request == generation

    companion object {
        private const val PAGE_SIZE = 80

        fun filters(
            activity: Activity,
            palette: ThemePalette,
            unread: Boolean,
            change: (Boolean) -> Unit,
            markAll: () -> Unit,
        ): View = Ui.vertical(activity, palette).apply {
            val row = Ui.horizontal(activity)
            for ((value, title) in listOf(false to "All", true to "Unread")) {
                row.addView(Ui.actionText(activity, title, palette).apply {
                    val selected = value == unread
                    isSelected = selected
                    setTextColor(if (selected) palette.onAccent else palette.text)
                    background = Ui.rounded(if (selected) palette.accent else palette.surface, 8, activity)
                    setOnClickListener { change(value) }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(Ui.dp(activity, 5), Ui.dp(activity, 3), Ui.dp(activity, 5), Ui.dp(activity, 3))
                })
            }
            row.addView(Ui.actionText(activity, "Mark all read", palette).apply {
                setOnClickListener { markAll() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.5f))
            addView(row)
        }
    }
}
