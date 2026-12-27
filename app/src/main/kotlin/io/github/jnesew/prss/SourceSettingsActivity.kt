package io.github.jnesew.prss

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import io.github.jnesew.prss.data.FeedRepository
import io.github.jnesew.prss.feed.AuthConfig
import io.github.jnesew.prss.model.Source
import io.github.jnesew.prss.sync.SyncCoordinator
import io.github.jnesew.prss.sync.SyncScheduler
import io.github.jnesew.prss.ui.AuthenticationDraft
import io.github.jnesew.prss.ui.AuthenticationForm
import io.github.jnesew.prss.ui.RefreshState
import io.github.jnesew.prss.ui.ThemeInstaller
import io.github.jnesew.prss.ui.ThemePalette
import io.github.jnesew.prss.ui.Ui
import io.github.jnesew.prss.ui.message
import io.github.jnesew.prss.util.TimeText
import io.github.jnesew.prss.util.UrlRedactor

class SourceSettingsActivity : Activity() {
    private val repository by lazy { FeedRepository.get(this) }
    private var sourceId = -1L
    private lateinit var palette: ThemePalette
    private var scroll: ScrollView? = null
    private var scrollY = 0
    private var form: AuthenticationForm? = null
    private var draft: AuthenticationDraft? = null
    private lateinit var refresh: RefreshState
    private data class Retained(val draft: AuthenticationDraft?, val refresh: RefreshState)

    override fun onCreate(state: Bundle?) {
        ThemeInstaller.app(this)
        super.onCreate(state)
        sourceId = intent.getLongExtra(EXTRA_SOURCE_ID, -1)
        palette = ThemePalette.app(this)
        ThemePalette.applyWindow(this, palette)
        scrollY = state?.getInt("scroll") ?: 0
        val retained = lastNonConfigurationInstance as? Retained
        draft = retained?.draft
        refresh = retained?.refresh ?: RefreshState()
        load()
    }

    override fun onStart() {
        super.onStart()
        refresh.changed = { if (alive()) load() }
    }

    override fun onStop() {
        refresh.changed = null
        super.onStop()
    }

    override fun onSaveInstanceState(state: Bundle) {
        state.putInt("scroll", scroll?.scrollY ?: scrollY)
        super.onSaveInstanceState(state)
    }

    override fun onRetainNonConfigurationInstance(): Any? {
        form?.capture()
        return Retained(draft, refresh)
    }

    private fun load() {
        repository.submit({ database.getSource(sourceId, includeSecrets = false) }) { result ->
            if (!alive()) return@submit
            result.onSuccess { source ->
                if (source == null || !source.active) finish() else {
                    render(source)
                    if (draft != null && form == null) showAuthentication()
                }
            }.onFailure { toast("Could not load feed settings") }
        }
    }

    private fun render(source: Source) {
        val offset = scroll?.scrollY ?: scrollY
        val root = Ui.vertical(this, palette)
        root.addView(Ui.topBar(this, palette, "Feed settings", true, "", null))
        val content = Ui.vertical(this, palette)
        content.addView(Ui.labelValue(this, source.name, "${source.unreadCount} unread", palette))
        content.addView(Ui.labelValue(this, "Feed URL", UrlRedactor.redact(source.feedUrl), palette))
        content.addView(Ui.labelValue(this, "Authentication", AuthenticationDraft.label(source.authType), palette).apply {
            isFocusable = true
            setOnClickListener { loadAuthentication() }
        })
        content.addView(Ui.switchRow(this, palette, "Show thumbnails", source.showThumbnails) {
            option { put("show_thumbnails", it) }
        })
        content.addView(Ui.switchRow(this, palette, "Mark read when opened", source.markReadOnOpen) {
            option { put("mark_read_on_open", it) }
        })
        content.addView(Ui.sectionLabel(this, "Storage", palette))
        content.addView(Ui.switchRow(this, palette, "Keep articles offline", source.keepOffline) { enabled ->
            val id = sourceId
            val state = refresh
            val coordinator = SyncCoordinator.get(this)
            repository.submit({ database.setOffline(id, enabled) }) { result ->
                if (enabled && result.isSuccess) {
                    state.run(replace = true) { complete ->
                        coordinator.refresh(id, restoreOffline = true) { complete(it.message()) }
                    }
                } else if (alive() && result.isFailure) {
                    toast("Could not update offline storage")
                    load()
                }
            }
        })
        val imagePolicies = listOf("never", "wifi", "any")
        content.addView(Ui.selectionRow(this, palette, "Download thumbnails",
            listOf("Never", "Wi-Fi only", "Any connection"), imagePolicies.indexOf(source.imagePolicy)) {
            option { put("image_policy", imagePolicies[it]) }
        })
        val days = listOf(7, 30, 90, 0)
        content.addView(Ui.selectionRow(this, palette, "Keep read articles",
            listOf("7 days", "30 days", "90 days", "No age limit"), days.indexOf(source.retentionDays)) {
            option(cleanup = true) { put("retention_days", days[it]) }
        })
        val counts = listOf(200, 500, 1000, 0)
        content.addView(Ui.selectionRow(this, palette, "Maximum stored",
            listOf("200 articles", "500 articles", "1,000 articles", "Unlimited"), counts.indexOf(source.maxArticles)) {
            option(cleanup = true) { put("max_articles", counts[it]) }
        })
        content.addView(Ui.labelValue(this, "Saved articles are always kept.", null, palette))
        content.addView(Ui.sectionLabel(this, "Refresh", palette))
        val syncStatus = refresh.message.ifEmpty { when {
            source.lastError.startsWith("HTTP ") -> {
                val code = source.lastError.substringAfter("HTTP ").toIntOrNull()
                if (code in setOf(401, 403)) "Check feed authentication"
                else if (code != null) "Last refresh failed (HTTP $code)" else "Last refresh failed"
            }
            source.lastError == SyncCoordinator.Status.INVALID_FEED.name -> "Feed format could not be read"
            source.lastError == SyncCoordinator.Status.WAITING_FOR_NETWORK.name -> "Waiting for an allowed network"
            source.lastError.isNotBlank() -> "Last refresh failed. Try again."
            source.lastSync > 0 -> "Synced " + TimeText.relative(source.lastSync, System.currentTimeMillis())
            else -> "Refresh pending"
        } }
        content.addView(Ui.labelValue(this, "Status", syncStatus, palette))
        content.addView(Ui.actionText(this, if (refresh.pending) "Refreshing…" else "Refresh now", palette).apply {
            isEnabled = !refresh.pending
            setOnClickListener { refresh() }
        })
        content.addView(Ui.switchRow(this, palette, "Use global schedule", source.useGlobalSchedule) {
            option(reload = true) { put("use_global_schedule", it) }
        })
        if (!source.useGlobalSchedule) {
            val intervals = listOf(15L, 30L, 60L, 180L, 360L)
            content.addView(Ui.selectionRow(this, palette, "Refresh interval",
                listOf("15 minutes", "30 minutes", "1 hour", "3 hours", "6 hours"),
                intervals.indexOf(source.refreshIntervalMinutes)) {
                option { put("refresh_interval_minutes", intervals[it]) }
            })
            content.addView(Ui.selectionRow(this, palette, "Network",
                listOf("Any connection", "Wi-Fi only"), if (source.networkPolicy == "wifi") 1 else 0) {
                option { put("network_policy", if (it == 1) "wifi" else "any") }
            })
        }
        content.addView(Ui.sectionLabel(this, "Remove", palette))
        content.addView(Ui.actionText(this, "Remove feed", palette).apply {
            setTextColor(palette.danger)
            setOnClickListener { confirmRemoval() }
        })
        val view = ScrollView(this).apply { addView(content) }
        scroll = view
        root.addView(view, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        Ui.setContentView(this, root)
        view.post { view.scrollTo(0, offset) }
    }

    private fun refresh() {
        val coordinator = SyncCoordinator.get(this)
        val id = sourceId
        refresh.run { complete -> coordinator.refresh(id) { complete(it.message()) } }
    }

    private fun option(cleanup: Boolean = false, reload: Boolean = false, change: ContentValues.() -> Unit) {
        val values = ContentValues().apply(change)
        repository.submit({
            if (cleanup) database.updateRetention(sourceId, values)
            else database.updateSourceOptions(sourceId, values)
        }) { result ->
            if (!alive()) return@submit
            result.onSuccess {
                SyncScheduler.schedule(this)
                if (reload) load()
            }.onFailure {
                toast("Could not save feed settings")
                load()
            }
        }
    }

    private fun loadAuthentication() {
        if (form != null) return
        repository.submit({
            database.getSource(sourceId)?.let { source ->
                AuthConfig().apply {
                    type = source.authType
                    username = source.username
                    secret = source.secret
                    headerName = source.headerName
                }
            }
        }) { result ->
            if (!alive() || form != null) return@submit
            val auth = result.getOrNull()
            if (auth == null) toast("Could not load authentication") else {
                draft = AuthenticationDraft(auth, canRemove = true)
                showAuthentication()
            }
        }
    }

    private fun showAuthentication() {
        val editor = AuthenticationForm(this, palette, draft ?: return)
        form = editor
        val dialog = AlertDialog.Builder(this)
            .setTitle("Authentication")
            .setView(ScrollView(this).apply { addView(editor.view) })
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()
        dialog.setOnDismissListener {
            editor.capture()
            form = null
            if (!isChangingConfigurations) draft = null
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val auth = editor.validated() ?: return@setOnClickListener
                dialog.dismiss()
                repository.submit({ database.updateAuthentication(sourceId, auth) }) { result ->
                    if (!alive()) return@submit
                    result.onFailure { toast("Could not save authentication") }
                    load()
                }
            }
        }
        dialog.show()
    }

    private fun confirmRemoval() {
        AlertDialog.Builder(this).setTitle("Remove feed?")
            .setMessage("Saved articles will be kept.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove") { _, _ ->
                repository.submit({
                    database.removeSourcePreservingSaved(sourceId)
                }) { result ->
                    if (!alive()) return@submit
                    result.onSuccess {
                        SyncScheduler.schedule(this)
                        toast("Feed removed")
                        finish()
                    }.onFailure { toast("Could not remove feed") }
                }
            }.show()
    }

    private fun alive() = !isDestroyed && !isFinishing
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    companion object {
        const val EXTRA_SOURCE_ID = "source_id"
    }
}
