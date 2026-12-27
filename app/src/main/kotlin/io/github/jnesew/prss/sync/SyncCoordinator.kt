package io.github.jnesew.prss.sync

import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.jnesew.prss.data.AppDatabase
import io.github.jnesew.prss.data.ReaderPreferences
import io.github.jnesew.prss.feed.AuthConfig
import io.github.jnesew.prss.feed.FeedParser
import io.github.jnesew.prss.feed.FeedTransport
import io.github.jnesew.prss.feed.FeedUrl
import io.github.jnesew.prss.feed.NetworkClient
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import org.xmlpull.v1.XmlPullParserException

internal class SyncCoordinator(
    private val database: AppDatabase,
    private val preferences: ReaderPreferences,
    private val networkAllowed: (String) -> Boolean,
    private val transport: FeedTransport = NetworkClient(),
    private val parser: FeedParser = FeedParser(),
) {
    enum class Status { UPDATED, ALREADY_RUNNING, NO_FEED, WAITING_FOR_NETWORK, SETTINGS_CHANGED, AUTH, HTTP, INVALID_FEED, FAILED }
    data class Result(val status: Status, val inserted: Int = 0, val http: Int? = null, val missingBodies: Int = 0)
    data class Summary(val results: List<Result>) {
        val succeeded: Boolean get() = results.all {
            it.status in setOf(Status.UPDATED, Status.ALREADY_RUNNING, Status.NO_FEED, Status.SETTINGS_CHANGED)
        }
    }

    private val sources = database.sources
    private val worker = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())
    private val running = ConcurrentHashMap<Long, CompletableFuture<Result>>()

    fun refreshAll(complete: ((Summary) -> Unit)? = null) {
        worker.execute {
            val ids = try {
                sources.active().map { it.id }
            } catch (_: RuntimeException) {
                complete?.let { main.post { it(Summary(listOf(Result(Status.FAILED)))) } }
                return@execute
            }
            if (ids.isEmpty()) {
                complete?.let { main.post { it(Summary(emptyList())) } }
                return@execute
            }
            val remaining = AtomicInteger(ids.size)
            val results = mutableListOf<Result>()
            for (id in ids) worker.execute {
                val result = safeRefresh(id)
                synchronized(results) { results.add(result) }
                if (remaining.decrementAndGet() == 0) {
                    preferences.setLastForegroundRefresh(System.currentTimeMillis())
                    complete?.let { main.post { it(Summary(results.toList())) } }
                }
            }
        }
    }

    fun refresh(id: Long, restoreOffline: Boolean = false, complete: (Result) -> Unit) {
        worker.execute {
            val result = safeRefresh(id, restoreOffline) {
                // Enabling offline storage must run after any older conditional request.
                refresh(id, restoreOffline, complete)
            }
            if (result != null) main.post { complete(result) }
        }
    }

    fun refreshDue(): Summary {
        val now = System.currentTimeMillis()
        return Summary(sources.active().mapNotNull { source ->
            val interval = if (source.useGlobalSchedule) preferences.refreshIntervalMinutes()
                else source.refreshIntervalMinutes
            if (source.lastSync > 0 && now - source.lastSync < interval * 60_000L) null
            else safeRefresh(source.id)
        })
    }

    private fun safeRefresh(id: Long): Result =
        checkNotNull(safeRefresh(id, false) {})

    private fun safeRefresh(id: Long, restoreOffline: Boolean, retry: () -> Unit): Result? {
        val attempt = CompletableFuture<Result>()
        val existing = running.putIfAbsent(id, attempt)
        if (existing != null) {
            if (!restoreOffline) return Result(Status.ALREADY_RUNNING)
            existing.thenRun(retry)
            return null
        }
        val result = try {
            fetch(id, restoreOffline)
        } catch (_: RuntimeException) {
            Result(Status.FAILED)
        }
        running.remove(id, attempt)
        attempt.complete(result)
        return result
    }

    private fun fetch(id: Long, restoreOffline: Boolean): Result {
        val source = database.getSource(id)?.takeIf { it.active } ?: return Result(Status.NO_FEED)
        val policy = if (source.useGlobalSchedule) preferences.networkPolicy() else source.networkPolicy
        if (restoreOffline && !source.keepOffline) return Result(Status.SETTINGS_CHANGED)
        if (!networkAllowed(policy)) {
            database.storeSyncFailure(source, Status.WAITING_FOR_NETWORK.name)
            return Result(Status.WAITING_FOR_NETWORK)
        }
        val auth = AuthConfig().apply {
            type = source.authType
            username = source.username
            secret = source.secret
            headerName = source.headerName
        }
        val etag = if (restoreOffline) "" else source.etag
        val modified = if (restoreOffline) "" else source.lastModified
        val failure = try {
            val response = transport.get(source.feedUrl, auth, etag, modified)
            val sameOrigin = FeedUrl.origin(source.feedUrl) == FeedUrl.origin(response.finalUrl)
            val unchanged = response.status == 304
            if (unchanged && (!sameOrigin || etag.isBlank() && modified.isBlank()))
                throw IOException("Unexpected conditional response")
            val document = if (unchanged) null else parser.parse(response.bytes, response.finalUrl)
            val inserted = database.storeSync(
                source, document?.items, document?.title.orEmpty(), document?.siteUrl.orEmpty(),
                if (!sameOrigin) "" else if (unchanged) etag else response.etag,
                if (!sameOrigin) "" else if (unchanged) modified else response.lastModified,
            ) ?: return Result(Status.SETTINGS_CHANGED)
            return Result(
                Status.UPDATED, inserted,
                missingBodies = if (restoreOffline && document != null) database.articles.missingOfflineBodies(id, document.items) else 0,
            )
        } catch (error: NetworkClient.HttpStatusException) {
            Result(if (error.status in setOf(401, 403)) Status.AUTH else Status.HTTP, http = error.status)
        } catch (_: XmlPullParserException) {
            Result(Status.INVALID_FEED)
        } catch (_: IOException) {
            Result(Status.FAILED)
        }
        database.storeSyncFailure(source, if (failure.http == null) failure.status.name else "HTTP ${failure.http}")
        return failure
    }

    companion object {
        @Volatile private var instance: SyncCoordinator? = null
        fun get(context: Context): SyncCoordinator = instance ?: synchronized(this) {
            val app = context.applicationContext
            instance ?: SyncCoordinator(AppDatabase.get(app), ReaderPreferences(app), NetworkPolicy(app)::allows)
                .also { instance = it }
        }
    }
}
