package io.github.jnesew.prss.data

import android.content.ContentValues
import android.database.Cursor
import io.github.jnesew.prss.feed.FeedItem
import io.github.jnesew.prss.model.Article
import io.github.jnesew.prss.model.ArticleRow
import io.github.jnesew.prss.util.RetentionPolicy
import io.github.jnesew.prss.util.Text

internal class ArticleStore(private val database: AppDatabase) {
    private val readableDatabase get() = database.readableDatabase
    private val writableDatabase get() = database.writableDatabase

    fun page(scope: TimelineScope, before: ArticleRow?, limit: Int): List<ArticleRow> {
        val args = mutableListOf<String>()
        val filter = scope.filter(args)
        val cursorFilter = if (before == null) "" else {
            args.add(before.publishedAt.toString())
            args.add(before.publishedAt.toString())
            args.add(before.id.toString())
            " AND (a.published_at < ? OR (a.published_at = ? AND a.id < ?))"
        }
        args.add(limit.toString())
        val image = if (scope.sourceId == null) "''" else "a.image_url"
        val sql = "SELECT a.id, s.name, a.title, a.published_at, $image, a.is_read, a.is_saved " +
            "FROM articles a JOIN sources s ON s.id=a.source_id WHERE $filter$cursorFilter " +
            "ORDER BY a.published_at DESC,a.id DESC LIMIT ?"
        return database.readableDatabase.rawQuery(sql, args.toTypedArray()).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(ArticleRow(cursor.getLong(0), cursor.getString(1), cursor.getString(2),
                        cursor.getLong(3), cursor.getString(4), cursor.getInt(5) != 0, cursor.getInt(6) != 0))
                }
            }
        }
    }

    fun markAllRead(scope: TimelineScope): Int {
        val args = mutableListOf<String>()
        val filter = scope.filter(args)
        return database.writableDatabase.update(
            "articles", ContentValues().apply { put("is_read", 1) },
            "id IN (SELECT a.id FROM articles a JOIN sources s ON s.id=a.source_id WHERE $filter AND a.is_read=0)",
            args.toTypedArray(),
        )
    }

    fun upsertArticles(sourceId: Long, items: List<FeedItem>, keepFullContent: Boolean): Int {
        val database = writableDatabase
        var inserted = 0
        val fetchedAt = System.currentTimeMillis()
        database.beginTransaction()
        try {
            for (item in items) {
                val guid = guid(item)
                var existingId: Long? = null
                var existingSaved = false
                var existingPublishedAt = fetchedAt
                var hasSummary = false
                var hasBody = false
                database
                    .query(
                        "articles",
                        arrayOf("id", "is_saved", "published_at", "summary_html <> ''", "content_html <> ''"),
                        "source_id=? AND guid=?",
                        arrayOf(sourceId.toString(), guid),
                        null,
                        null,
                        null,
                    )
                    .use { cursor ->
                        if (cursor.moveToFirst()) {
                            existingId = cursor.getLong(0)
                            existingSaved = cursor.getInt(1) != 0
                            existingPublishedAt = cursor.getLong(2)
                            hasSummary = cursor.getInt(3) != 0
                            hasBody = cursor.getInt(4) != 0
                        }
                    }
                val values =
                    ContentValues().apply {
                        put("source_id", sourceId)
                        put("guid", guid)
                        put("title", item.title)
                        put("link", item.link)
                        put("author", item.author)
                        put(
                            "published_at",
                            if (existingId != null) existingPublishedAt
                            else if (item.publishedAt > 0) item.publishedAt else fetchedAt,
                        )
                        if (!existingSaved || !hasSummary) put("summary_html", item.summaryHtml)
                        if (!existingSaved || keepFullContent && !hasBody)
                            put("content_html", if (keepFullContent) item.contentHtml else "")
                        put("image_url", item.imageUrl)
                        put("fetched_at", fetchedAt)
                    }
                val id = existingId
                if (id == null) {
                    values.put("is_read", 0)
                    values.put("is_saved", 0)
                    database.insertOrThrow("articles", null, values)
                    inserted++
                } else database.update("articles", values, "id=?", arrayOf(id.toString()))
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
        return inserted
    }

    private fun guid(item: FeedItem): String =
        if (Text.isBlank(item.guid)) sha256(item.link + "\n" + item.title + "\n" + item.publishedAt)
        else item.guid

    fun missingOfflineBodies(sourceId: Long, supplied: List<FeedItem>): Int {
        val available = supplied.mapTo(HashSet(), ::guid)
        return readableDatabase.rawQuery(
            "SELECT guid FROM articles WHERE source_id=? AND is_saved=0 AND content_html=''",
            arrayOf(sourceId.toString()),
        ).use { cursor ->
            var missing = 0
            while (cursor.moveToNext()) if (cursor.getString(0) !in available) missing++
            missing
        }
    }

    fun discardUnsavedOfflineContent(sourceId: Long) {
        writableDatabase.update(
            "articles",
            ContentValues().apply { put("content_html", "") },
            "source_id=? AND is_saved=0",
            arrayOf(sourceId.toString()),
        )
    }

    fun sourceArticles(sourceId: Long, unreadOnly: Boolean, limit: Int): List<Article> =
        queryArticles(
            articleSelect() +
                " WHERE a.source_id=? " +
                (if (unreadOnly) "AND a.is_read=0 " else "") +
                "ORDER BY a.published_at DESC,a.id DESC LIMIT ?",
            arrayOf(sourceId.toString(), limit.toString()),
        )

    fun getArticle(articleId: Long): Article? =
        queryArticles(articleSelect() + " WHERE a.id=?", arrayOf(articleId.toString()))
            .firstOrNull()

    fun setRead(articleId: Long, read: Boolean) {
        writableDatabase.update(
            "articles",
            ContentValues().apply { put("is_read", if (read) 1 else 0) },
            "id=?",
            arrayOf(articleId.toString()),
        )
    }

    fun sourceId(articleId: Long): Long? =
        readableDatabase.query("articles", arrayOf("source_id"), "id=?",
            arrayOf(articleId.toString()), null, null, null).use {
            if (it.moveToFirst()) it.getLong(0) else null
        }

    fun setSaved(articleId: Long, saved: Boolean) {
        writableDatabase.update(
            "articles", ContentValues().apply { put("is_saved", saved) },
            "id=?", arrayOf(articleId.toString()),
        )
    }

    fun countSavedForSource(sourceId: Long): Int =
        readableDatabase
            .rawQuery(
                "SELECT COUNT(*) FROM articles WHERE source_id=? AND is_saved=1",
                arrayOf(sourceId.toString()),
            )
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }

    private fun queryArticles(sql: String, arguments: Array<String>?): List<Article> =
        readableDatabase.rawQuery(sql, arguments).use { cursor ->
            buildList { while (cursor.moveToNext()) add(articleFromCursor(cursor)) }
        }

    private fun articleSelect() =
        "SELECT a.*, s.name AS source_name FROM articles a JOIN sources s ON s.id=a.source_id"

    private fun articleFromCursor(cursor: Cursor): Article =
        Article().apply {
            id = cursor.longValue("id")
            sourceId = cursor.longValue("source_id")
            sourceName = cursor.stringValue("source_name")
            guid = cursor.stringValue("guid")
            title = cursor.stringValue("title")
            link = cursor.stringValue("link")
            author = cursor.stringValue("author")
            publishedAt = cursor.longValue("published_at")
            summaryHtml = cursor.stringValue("summary_html")
            contentHtml = cursor.stringValue("content_html")
            imageUrl = cursor.stringValue("image_url")
            read = cursor.intValue("is_read") != 0
            saved = cursor.intValue("is_saved") != 0
            fetchedAt = cursor.longValue("fetched_at")
        }

    fun cleanupSource(sourceId: Long, days: Int, limit: Int, now: Long) {
        val database = writableDatabase
        val cutoff = RetentionPolicy.cutoff(now, days)
        if (cutoff != null) {
            database.delete(
                "articles",
                "source_id=? AND is_saved=0 AND is_read=1 AND published_at>0 AND published_at<?",
                arrayOf(sourceId.toString(), cutoff.toString()),
            )
        }
        if (limit > 0) {
            database.execSQL(
                "DELETE FROM articles WHERE source_id=? AND is_saved=0 " +
                    "AND id NOT IN (SELECT id FROM articles WHERE source_id=? AND is_saved=0 ORDER BY published_at DESC,id DESC LIMIT ?)",
                arrayOf<Any>(sourceId, sourceId, limit),
            )
        }
    }

}

internal data class TimelineScope(
    val sourceId: Long? = null,
    val unread: Boolean = false,
    val saved: Boolean = false,
) {
    fun filter(args: MutableList<String>): String {
        val base = when {
            saved -> "a.is_saved=1"
            sourceId != null -> {
                args.add(sourceId.toString())
                "s.active=1 AND a.source_id=?"
            }
            else -> "s.active=1"
        }
        return if (unread) "$base AND a.is_read=0" else base
    }
}
