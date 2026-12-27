package io.github.jnesew.prss.ui

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import io.github.jnesew.prss.data.FeedRepository
import io.github.jnesew.prss.feed.AuthConfig
import io.github.jnesew.prss.feed.FeedDiscovery
import io.github.jnesew.prss.feed.FeedUrl
import io.github.jnesew.prss.feed.NetworkClient
import io.github.jnesew.prss.sync.SyncCoordinator
import io.github.jnesew.prss.sync.SyncScheduler
import java.util.concurrent.Executors

internal class AddFeedState(
    context: Context,
    private val discoverFeed: (String, AuthConfig?) -> FeedDiscovery.DiscoveryResult = FeedDiscovery()::discover,
) {
    enum class Step { URL, AUTHENTICATION, CONFIRM }
    private val app = context.applicationContext
    private val repository = FeedRepository.get(app)
    private var generation = 0
    var step = Step.URL
        private set
    var url = ""
        private set
    var draft = AuthenticationDraft(AuthConfig().apply { type = AuthConfig.BASIC })
        private set
    var result: FeedDiscovery.DiscoveryResult? = null
        private set
    var name = ""
    var offline = true
    var thumbnails = true
    var scroll = 0
    var pending = false
        private set
    var message = ""
        private set
    var done = false
        private set
    var changed: (() -> Unit)? = null

    fun updateUrl(value: String) {
        if (value == url) return
        val previous = runCatching { FeedUrl.origin(FeedUrl.normalize(url)) }.getOrNull()
        val next = runCatching { FeedUrl.origin(FeedUrl.normalize(value)) }.getOrNull()
        if (previous == null || previous != next) {
            draft = AuthenticationDraft(AuthConfig().apply { type = AuthConfig.BASIC })
            result = null
        }
        url = value
    }

    fun show(target: Step) {
        generation++
        pending = false
        message = ""
        scroll = 0
        step = target
        changed?.invoke()
    }

    fun discover(auth: AuthConfig?) {
        if (pending) return
        val input = url
        val request = ++generation
        if (input.isBlank()) {
            message = "Enter a website or RSS/Atom URL"
            changed?.invoke()
            return
        }
        pending = true
        message = ""
        changed?.invoke()
        executor.execute {
            val found = runCatching { discoverFeed(input, auth) }
            main.post {
                if (request != generation) return@post
                pending = false
                found.onSuccess {
                    result = it
                    name = it.document.title
                    offline = true
                    thumbnails = true
                    show(Step.CONFIRM)
                }.onFailure {
                    if (it is NetworkClient.HttpStatusException && it.status in setOf(401, 403)) {
                        step = Step.AUTHENTICATION
                        scroll = 0
                        message = "Feed access required. Check the credentials and retry."
                    } else {
                        message = when (it) {
                            is NetworkClient.HttpStatusException -> "Feed request failed (HTTP ${it.status})"
                            else -> "Could not find a feed. Check the HTTPS address and try again."
                        }
                    }
                    changed?.invoke()
                }
            }
        }
    }

    fun save() {
        val found = result ?: return
        val label = name
        val storeOffline = offline
        val showImages = thumbnails
        runOperation("Could not save feed", "Feed added") {
            feeds.add(found, label, storeOffline, showImages)
            SyncScheduler.schedule(app)
        }
    }

    fun import(uri: Uri) {
        runOperation("Could not import OPML", "Feeds imported") {
            feeds.import(uri)
            SyncScheduler.schedule(app)
            SyncCoordinator.get(app).refreshAll()
        }
    }

    private fun runOperation(
        failure: String,
        success: String,
        operation: FeedRepository.Access.() -> Unit,
    ) {
        if (pending) return
        pending = true
        message = ""
        changed?.invoke()
        repository.submit(operation) { completed ->
            pending = false
            done = completed.isSuccess
            message = if (done) success else failure
            changed?.invoke()
        }
    }

    companion object {
        private val executor = Executors.newFixedThreadPool(2)
        private val main = Handler(Looper.getMainLooper())
    }
}
