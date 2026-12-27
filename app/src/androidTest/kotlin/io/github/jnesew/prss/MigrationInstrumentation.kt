package io.github.jnesew.prss

import android.app.Activity
import android.app.Instrumentation
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import android.widget.ScrollView
import io.github.jnesew.prss.data.AppDatabase
import io.github.jnesew.prss.data.CryptoStore
import io.github.jnesew.prss.data.ReaderPreferences
import io.github.jnesew.prss.data.TimelineScope
import io.github.jnesew.prss.feed.AuthConfig
import io.github.jnesew.prss.feed.FeedDiscovery
import io.github.jnesew.prss.feed.FeedItem
import io.github.jnesew.prss.feed.FeedParser
import io.github.jnesew.prss.feed.FeedTransport
import io.github.jnesew.prss.feed.NetworkClient
import io.github.jnesew.prss.model.ArticleRow
import io.github.jnesew.prss.sync.SyncCoordinator
import io.github.jnesew.prss.ui.AddFeedState
import io.github.jnesew.prss.ui.ReaderMarkup
import io.github.jnesew.prss.ui.ThemePalette
import io.github.jnesew.prss.ui.ThumbnailDecoder
import io.github.jnesew.prss.ui.Ui
import io.github.jnesew.prss.model.Source
import io.github.jnesew.prss.util.Opml
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.pow

/** Platform-only integration checks. Run on an isolated emulator; fixtures use reserved domains. */
class MigrationInstrumentation : Instrumentation() {
    private var seed = false

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        seed = arguments?.getString("seed") == "true"
        start()
    }

    override fun onStart() {
        val completed = mutableListOf<String>()
        val results = Bundle()
        try {
            checkEncryption()
            completed.add("Keystore encrypted roundtrip")
            checkPreferences()
            completed.add("preference format and bounds")
            checkSavedRetention()
            completed.add("saved retention and source removal")
            checkOpml()
            completed.add("OPML private-link and credential boundaries")
            checkPagingAndBulkRead()
            completed.add("paging beyond 500 and scoped bulk read")
            checkRetentionBoundaries()
            completed.add("SQLite age and count boundaries")
            checkOfflineRestoration()
            completed.add("conditional refresh and offline restoration")
            checkThumbnailDecodeAndMarkup()
            completed.add("bounded image decoding and reader markup")
            checkThemeContrast()
            completed.add("theme text and accent contrast")
            checkWizardState()
            completed.add("wizard credentials and detached discovery completion")
            checkPositions()
            completed.add("paged list and reader position across navigation and recreation")
            if (seed) seedUiFixtures()
            results.putString("stream", "PASS: " + completed.joinToString(", ") + "\n")
            finish(Activity.RESULT_OK, results)
        } catch (failure: Throwable) {
            // Report the failing check without exposing feed URLs or encrypted-field contents.
            results.putString(
                "stream",
                "FAIL after ${completed.size} checks: ${failure.javaClass.simpleName}\n",
            )
            finish(Activity.RESULT_CANCELED, results)
        }
    }

    private fun checkEncryption() {
        val crypto = CryptoStore()
        val value = "synthetic migration credential"
        val first = crypto.encrypt(value)
        val second = crypto.encrypt(value)
        check(first != value && second != first)
        check(crypto.decrypt(first) == value && crypto.decrypt(second) == value)
        check(crypto.encrypt("") == "" && crypto.decrypt("") == "")
    }

    private fun checkPreferences() {
        val preferences = ReaderPreferences(targetContext)
        val previousSize = preferences.readerTextSize
        val previousApp = preferences.appTheme
        val previousReader = preferences.readerTheme
        try {
            preferences.readerTextSize = 1
            check(preferences.readerTextSize == 14)
            preferences.readerTextSize = 99
            check(preferences.readerTextSize == 30)
            preferences.appTheme = ReaderPreferences.APP_SYSTEM
            preferences.readerTheme = ReaderPreferences.READER_SEPIA
            val stored = targetContext.getSharedPreferences("prss_preferences", 0)
            check(stored.getString("app_theme", null) == "system")
            check(stored.getString("reader_theme", null) == "sepia")
        } finally {
            preferences.readerTextSize = previousSize
            preferences.appTheme = previousApp
            preferences.readerTheme = previousReader
        }
    }

    private fun checkSavedRetention() {
        val database = AppDatabase.get(targetContext)
        val source =
            Source().apply {
                name = "Migration storage check"
                feedUrl = "https://example.invalid/prss-storage-check"
                authType = AuthConfig.BEARER
                secret = "synthetic migration credential"
                retentionDays = 1
                maxArticles = 1
            }
        val sourceId = database.saveSource(source)
        try {
            check(database.getSource(sourceId)?.secret == source.secret)
            check(database.readableDatabase.version == 1)
            database.readableDatabase
                .rawQuery(
                    "SELECT url_enc, secret_enc FROM sources WHERE id=?",
                    arrayOf(sourceId.toString()),
                )
                .use {
                    check(
                        it.moveToFirst() &&
                            it.getString(0) != source.feedUrl &&
                            it.getString(1) != source.secret
                    )
                }
            val now = System.currentTimeMillis()
            val old = now - 90L * 24 * 60 * 60 * 1000
            fun item(guid: String, published: Long) =
                FeedItem().apply {
                    this.guid = guid
                    title = guid
                    publishedAt = published
                    contentHtml = "<p>Preserved saved content</p>"
                    summaryHtml = "Summary"
                }
            check(
                database.upsertArticles(
                    sourceId,
                    listOf(item("saved", old), item("expired", old), item("recent", now)),
                    true,
                ) == 3
            )
            val rows = database.sourceArticles(sourceId, false, 10).associateBy { it.guid }
            val savedId = rows.getValue("saved").id
            database.setSaved(savedId, true)
            database.setRead(savedId, true)
            database.setRead(rows.getValue("expired").id, true)
            database.cleanupSource(sourceId)
            check(database.getArticle(savedId)?.saved == true)
            check(database.getArticle(rows.getValue("expired").id) == null)
            check(database.sourceArticles(sourceId, false, 10).size == 2)
            database.upsertArticles(
                sourceId,
                listOf(item("saved", old).apply { contentHtml = "replacement" }),
                false,
            )
            database.discardUnsavedOfflineContent(sourceId)
            check(database.getArticle(savedId)?.contentHtml == "<p>Preserved saved content</p>")
            database.removeSourcePreservingSaved(sourceId)
            check(database.getSource(sourceId)?.active == false)
            check(database.getArticle(savedId)?.saved == true)
            check(database.sourceArticles(sourceId, false, 10).size == 1)
            database.setSaved(savedId, false)
            check(database.getSource(sourceId) == null && database.getArticle(savedId) == null)
        } finally {
            database.sourceArticles(sourceId, false, 100).forEach {
                database.setSaved(it.id, false)
            }
            database.removeSourcePreservingSaved(sourceId)
        }
    }

    private fun checkOpml() {
        val database = AppDatabase.get(targetContext)
        val public =
            Source().apply {
                name = "Migration public"
                feedUrl = "https://example.invalid/prss-public-check"
            }
        val private =
            Source().apply {
                name = "Migration private"
                feedUrl = "https://example.invalid/prss-private-check"
                authType = AuthConfig.BASIC
                username = "synthetic user"
                secret = "synthetic migration credential"
            }
        val publicId = database.saveSource(public)
        val privateId = database.saveSource(private)
        val file = File(targetContext.cacheDir, "migration-check.opml")
        try {
            val uri = Uri.fromFile(file)
            Opml.exportFeeds(targetContext, uri, database, false)
            val safe = file.readText()
            check(safe.contains(public.feedUrl) && !safe.contains(private.feedUrl))
            Opml.exportFeeds(targetContext, uri, database, true)
            val all = file.readText()
            check(
                all.contains(private.feedUrl) &&
                    !all.contains(private.secret) &&
                    !all.contains(private.username)
            )
            database.removeSourcePreservingSaved(publicId)
            database.removeSourcePreservingSaved(privateId)
            check(Opml.importFeeds(targetContext, uri, database) >= 2)
            val imported =
                database.listActiveSources().filter {
                    it.feedUrl == public.feedUrl || it.feedUrl == private.feedUrl
                }
            check(
                imported.size == 2 &&
                    imported.all { it.authType == AuthConfig.NONE && it.secret.isEmpty() }
            )
            check(Opml.importFeeds(targetContext, uri, database) == 0)
        } finally {
            database
                .listActiveSources()
                .filter { it.feedUrl == public.feedUrl || it.feedUrl == private.feedUrl }
                .forEach { database.removeSourcePreservingSaved(it.id) }
            file.delete()
        }
    }

    private fun checkPagingAndBulkRead() {
        val database = AppDatabase.get(targetContext)
        val source = fixture(database, "paging", maxArticles = 0)
        val other = fixture(database, "other")
        try {
            val now = System.currentTimeMillis()
            database.upsertArticles(source, (1..620).map { item("article-$it", now - it / 5) }, true)
            database.upsertArticles(other, listOf(item("another-feed", now)), true)
            val scope = TimelineScope(sourceId = source)
            val all = buildList {
                var before: ArticleRow? = null
                while (true) {
                    val page = database.articles.page(scope, before, 80)
                    if (page.isEmpty()) break
                    addAll(page)
                    before = page.last()
                }
            }
            check(all.size == 620 && all.map { it.id }.distinct().size == 620)
            check(all.zipWithNext().all { (a, b) ->
                a.publishedAt > b.publishedAt || a.publishedAt == b.publishedAt && a.id > b.id
            })
            check(all.last().title == "article-620")
            database.setSaved(all.last().id, true)
            check(database.articles.markAllRead(TimelineScope(sourceId = source, unread = true)) == 620)
            check(database.articles.page(scope.copy(unread = true), null, 80).isEmpty())
            check(database.articles.page(TimelineScope(sourceId = other, unread = true), null, 80).size == 1)
            check(database.getArticle(all.last().id)?.saved == true)
            check(database.articles.page(TimelineScope(saved = true), null, 10).any { it.id == all.last().id })
            database.setSaved(all.last().id, false)
        } finally {
            database.removeSourcePreservingSaved(source)
            database.removeSourcePreservingSaved(other)
        }
    }

    private fun checkRetentionBoundaries() {
        val database = AppDatabase.get(targetContext)
        val source = fixture(database, "retention", maxArticles = 0)
        try {
            val now = System.currentTimeMillis()
            database.updateSourceOptions(source, ContentValues().apply { put("retention_days", 1) })
            val cutoff = now - 86_400_000L
            database.upsertArticles(source, listOf(
                item("boundary", cutoff), item("older", cutoff - 1),
                item("unread", cutoff - 2), item("saved", cutoff - 3), item("newest", now),
            ), true)
            val rows = database.articles.page(TimelineScope(sourceId = source), null, 10)
                .associateBy(ArticleRow::title)
            for (name in listOf("boundary", "older", "saved")) database.setRead(rows.getValue(name).id, true)
            val saved = rows.getValue("saved").id
            database.setSaved(saved, true)
            database.cleanupSource(source, now)
            check(database.getArticle(rows.getValue("boundary").id) != null)
            check(database.getArticle(rows.getValue("older").id) == null)
            check(database.getArticle(rows.getValue("unread").id) != null)
            database.updateSourceOptions(source, ContentValues().apply { put("max_articles", 1) })
            database.cleanupSource(source, now)
            check(database.articles.page(TimelineScope(sourceId = source), null, 10).map { it.title } ==
                listOf("newest", "saved"))
            database.setSaved(saved, false)
        } finally {
            database.removeSourcePreservingSaved(source)
        }
    }

    private fun checkOfflineRestoration() {
        val database = AppDatabase.get(targetContext)
        val source = fixture(database, "offline")
        val conditional = AtomicInteger()
        val unconditional = AtomicInteger()
        val inFlight = CountDownLatch(1)
        val release = CountDownLatch(1)
        val oldDone = CountDownLatch(1)
        val duplicateDone = CountDownLatch(1)
        val restoredDone = CountDownLatch(1)
        var duplicate: SyncCoordinator.Result? = null
        var restored: SyncCoordinator.Result? = null
        val coordinator = SyncCoordinator(database, ReaderPreferences(targetContext), { true }, FeedTransport { url, _, etag, _ ->
            NetworkClient.FetchResponse().apply {
                finalUrl = url
                if (etag == "fixture") {
                    conditional.incrementAndGet()
                    inFlight.countDown()
                    check(release.await(10, TimeUnit.SECONDS))
                    status = 304
                } else {
                    unconditional.incrementAndGet()
                    status = 200
                    this.etag = "restored"
                    bytes = """
                        <rss><channel><title>Fixture</title><item><guid>recent</guid><title>recent</title>
                        <content:encoded xmlns:content="http://purl.org/rss/1.0/modules/content/"><![CDATA[<p>Restored</p>]]></content:encoded>
                        </item><item><guid>summary</guid><title>summary</title><description>Summary only</description>
                        </item><item><guid>saved</guid><title>saved</title><description>Changed summary</description>
                        <content:encoded xmlns:content="http://purl.org/rss/1.0/modules/content/"><![CDATA[<p>New body</p>]]></content:encoded>
                        </item></channel></rss>
                    """.trimIndent().toByteArray()
                }
            }
        })
        try {
            val now = System.currentTimeMillis()
            database.upsertArticles(source, listOf(item("recent", now), item("left-feed", now), item("saved", now)), true)
            val rows = database.articles.page(TimelineScope(sourceId = source), null, 10).associateBy(ArticleRow::title)
            val savedId = rows.getValue("saved").id
            database.setSaved(savedId, true)
            database.setOffline(source, false)
            check(database.getArticle(rows.getValue("recent").id)?.contentHtml == "")
            database.updateSourceOptions(source, ContentValues().apply { put("etag", "fixture") })
            coordinator.refresh(source) { oldDone.countDown() }
            check(inFlight.await(10, TimeUnit.SECONDS))
            coordinator.refresh(source) {
                duplicate = it
                duplicateDone.countDown()
            }
            check(duplicateDone.await(10, TimeUnit.SECONDS))
            check(duplicate?.status == SyncCoordinator.Status.ALREADY_RUNNING)
            database.setOffline(source, true)
            check(database.getSource(source)?.etag == "")
            coordinator.refresh(source, restoreOffline = true) {
                restored = it
                restoredDone.countDown()
            }
            release.countDown()
            check(oldDone.await(10, TimeUnit.SECONDS) && restoredDone.await(10, TimeUnit.SECONDS))
            check(conditional.get() == 1 && unconditional.get() == 1)
            check(restored?.status == SyncCoordinator.Status.UPDATED && restored.missingBodies == 1)
            check(database.getArticle(rows.getValue("recent").id)?.contentHtml == "<p>Restored</p>")
            check(database.getArticle(savedId)?.contentHtml == "<p>Fixture body</p>")
            database.setSaved(savedId, false)
        } finally {
            release.countDown()
            database.removeSourcePreservingSaved(source)
        }
    }

    private fun checkThumbnailDecodeAndMarkup() {
        fun image(width: Int, height: Int): ByteArray {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            return ByteArrayOutputStream().use {
                bitmap.eraseColor(Color.BLUE)
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                bitmap.recycle()
                it.toByteArray()
            }
        }
        check(ThumbnailDecoder.decode(image(2048, 512))?.width == 256)
        check(ThumbnailDecoder.decode(image(8300, 1)) == null)
        check(ThumbnailDecoder.decode(byteArrayOf(1, 2, 3)) == null)
        val markup = ReaderMarkup.format(
            """<font color="#ffffff"><b>Bold</b></font> <a href="/safe">Open</a> <a href="intent://unsafe">Blocked</a>""",
            "https://example.invalid/article",
        ) as android.text.Spanned
        check(markup.getSpans(0, markup.length, android.text.style.ForegroundColorSpan::class.java).isEmpty())
        check(markup.getSpans(0, markup.length, android.text.style.StyleSpan::class.java).isNotEmpty())
        check(markup.getSpans(0, markup.length, android.text.style.URLSpan::class.java).single().url ==
            "https://example.invalid/safe")
    }

    private fun checkThemeContrast() {
        fun luminance(color: Int): Double {
            fun linear(channel: Int): Double {
                val srgb = channel / 255.0
                return if (srgb <= 0.04045) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
            }
            return .2126 * linear(Color.red(color)) + .7152 * linear(Color.green(color)) + .0722 * linear(Color.blue(color))
        }
        fun contrast(foreground: Int, background: Int): Double {
            val a = luminance(foreground)
            val b = luminance(background)
            return (maxOf(a, b) + .05) / (minOf(a, b) + .05)
        }
        for (palette in listOf(ThemePalette.light(), ThemePalette.dark(), ThemePalette.sepia())) {
            check(contrast(palette.onAccent, palette.accent) >= 4.5)
            for (background in listOf(palette.background, palette.surface)) {
                for (color in listOf(palette.text, palette.secondaryText, palette.link, palette.danger))
                    check(contrast(color, background) >= 4.5)
            }
        }
    }

    private fun checkWizardState() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val delivered = CountDownLatch(1)
        val events = AtomicInteger()
        val state = AddFeedState(targetContext) { _, auth ->
            check(auth?.secret == "synthetic draft")
            started.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            FeedDiscovery.DiscoveryResult().apply {
                document.title = "Fixture discovered"
            }
        }
        try {
            runOnMainSync {
                val password = Ui.editField(targetContext, ThemePalette.light(), "Token", "fixture",
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
                check(!password.isSaveEnabled && password.transformationMethod is PasswordTransformationMethod)
                state.updateUrl("https://example.invalid/start")
                state.show(AddFeedState.Step.AUTHENTICATION)
                state.draft.current.username = "synthetic user"
                state.draft.current.secret = "synthetic draft"
                state.updateUrl("https://example.invalid/other")
                check(state.draft.current.secret == "synthetic draft")
                state.changed = { events.incrementAndGet() }
                state.discover(state.draft.build())
            }
            check(started.await(5, TimeUnit.SECONDS))
            runOnMainSync {
                check(state.pending && events.get() == 1)
                state.changed = null
            }
            release.countDown()
            for (attempt in 1..50) {
                runOnMainSync { if (state.step == AddFeedState.Step.CONFIRM) delivered.countDown() }
                if (delivered.await(50, TimeUnit.MILLISECONDS)) break
            }
            check(delivered.count == 0L)
            runOnMainSync {
                check(events.get() == 1 && state.name == "Fixture discovered")
                state.updateUrl("https://other.example.invalid/")
                check(state.draft.current.secret.isEmpty() && state.result == null)
            }
        } finally {
            release.countDown()
        }
    }

    private fun checkPositions() {
        val database = AppDatabase.get(targetContext)
        val source = fixture(database, "position", maxArticles = 0)
        val prefs = ReaderPreferences(targetContext)
        val refresh = prefs.refreshWhenOpened()
        prefs.setRefreshWhenOpened(false)
        var main: Activity? = null
        var reader: Activity? = null
        try {
            val now = System.currentTimeMillis()
            val body = (1..35).joinToString("") { "<p>Fixture paragraph $it</p>" }
            database.upsertArticles(source, (1..150).map { index ->
                item("position-$index", now + index).apply { contentHtml = body }
            }, true)
            main = startActivitySync(Intent(targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
            val list = onScreen { findView(main.window.decorView, ListView::class.java)?.takeIf { it.count >= 80 } }
            runOnMainSync { list.setSelectionFromTop(76, 0) }
            onScreen { list.takeIf { it.count >= 150 } }
            runOnMainSync { list.setSelectionFromTop(100, 0) }
            val firstId = onScreen {
                if (list.firstVisiblePosition >= 99 && list.childCount > 0)
                    list.getItemIdAtPosition(list.firstVisiblePosition)
                else null
            }
            val opened = addMonitor(ReaderActivity::class.java.name, null, false)
            runOnMainSync {
                val position = list.firstVisiblePosition
                check(list.performItemClick(list.getChildAt(0), position, firstId))
            }
            val initial = checkNotNull(waitForMonitorWithTimeout(opened, 5000))
            reader = initial
            val reading = onScreen {
                findView(initial.window.decorView, ScrollView::class.java)
                    ?.takeIf { it.height > 0 && it.getChildAt(0).height > it.height * 2 }
            }
            runOnMainSync { reading.scrollTo(0, (reading.getChildAt(0).height - reading.height) / 2) }
            val recreated = addMonitor(ReaderActivity::class.java.name, null, false)
            runOnMainSync { initial.recreate() }
            val replacement = checkNotNull(waitForMonitorWithTimeout(recreated, 5000))
            check(replacement !== initial)
            reader = replacement
            onScreen {
                val scroll = findView(replacement.window.decorView, ScrollView::class.java) ?: return@onScreen null
                val range = scroll.getChildAt(0).height - scroll.height
                (range > 0 && scroll.scrollY.toDouble() / range in 0.43..0.57).takeIf { it }
            }
            runOnMainSync { replacement.finish() }
            onScreen {
                (list.hasWindowFocus() && list.getItemIdAtPosition(list.firstVisiblePosition) == firstId)
                    .takeIf { it }
            }
        } finally {
            runOnMainSync {
                reader?.finish()
                main?.finish()
            }
            database.removeSourcePreservingSaved(source)
            prefs.setRefreshWhenOpened(refresh)
        }
    }

    private fun <T : View> findView(root: View, type: Class<T>): T? {
        if (type.isInstance(root)) return type.cast(root)
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findView(root.getChildAt(index), type)?.let { return it }
            }
        }
        return null
    }

    private fun <T : Any> onScreen(checkView: () -> T?): T {
        for (attempt in 1..100) {
            var result: T? = null
            runOnMainSync { result = checkView() }
            result?.let { return it }
            Thread.sleep(50)
        }
        error("Timed out waiting for the fixture view")
    }

    private fun fixture(database: AppDatabase, name: String, maxArticles: Int = 500): Long =
        database.saveSource(Source().apply {
            this.name = "Fixture $name"
            feedUrl = "https://example.invalid/prss-review-$name"
            this.maxArticles = maxArticles
        })

    private fun item(guid: String, date: Long) = FeedItem().apply {
        this.guid = guid
        title = guid
        publishedAt = date
        contentHtml = "<p>Fixture body</p>"
        summaryHtml = "Fixture summary"
    }

    private fun seedUiFixtures() {
        val preferences = ReaderPreferences(targetContext)
        preferences.setBackgroundRefresh(false)
        preferences.setRefreshWhenOpened(false)
        // Flush preferences before the instrumentation process finishes.
        check(targetContext.getSharedPreferences("prss_preferences", 0).edit().commit())
        val database = AppDatabase.get(targetContext)
        val feed =
            """
            <rss version="2.0"><channel><title>PRSS test feed</title><link>https://example.invalid/</link>
            <item><guid>migration-reader</guid><title>Plain RSS reader check</title><description>&lt;p&gt;Feed-provided body for the migration check.&lt;/p&gt;</description></item>
            <item><guid>migration-saved</guid><title>Saved article check</title><description>&lt;p&gt;Saved feed content.&lt;/p&gt;</description></item>
            </channel></rss>
            """
                .trimIndent()
        val document =
            FeedParser().parse(feed.toByteArray(), "https://example.invalid/prss-ui-check")
        val source =
            Source().apply {
                name = document.title
                feedUrl = document.feedUrl
                siteUrl = document.siteUrl
            }
        val id = database.saveSource(source)
        document.items.first().descriptionForUi()
        database.upsertArticles(id, document.items, true)
        database
            .sourceArticles(id, false, 10)
            .first { it.guid == "migration-saved" }
            .let { database.setSaved(it.id, true) }
    }

    private fun FeedItem.descriptionForUi() {
        summaryHtml = (1..30).joinToString("") { paragraph ->
            "<p><strong>Paragraph $paragraph.</strong> Feed-provided content with " +
                "<em>emphasis</em> and a <a href=\"https://example.invalid/fixture\">safe link</a>.</p>"
        }
        link = "https://example.invalid/reader"
    }
}
