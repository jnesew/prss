package io.github.jnesew.prss.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.jnesew.prss.feed.FeedItem
import io.github.jnesew.prss.model.Article
import io.github.jnesew.prss.model.Source

class AppDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {
    internal val sources = SourceStore(this)
    internal val articles = ArticleStore(this)

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(database: SQLiteDatabase) {
        super.onConfigure(database)
        database.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(database: SQLiteDatabase) {
        database.execSQL(
            "CREATE TABLE sources (id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,url_enc TEXT NOT NULL,url_hash TEXT NOT NULL UNIQUE,site_url_enc TEXT NOT NULL DEFAULT '',auth_type TEXT NOT NULL DEFAULT 'none',username_enc TEXT NOT NULL DEFAULT '',secret_enc TEXT NOT NULL DEFAULT '',header_name_enc TEXT NOT NULL DEFAULT '',active INTEGER NOT NULL DEFAULT 1,keep_offline INTEGER NOT NULL DEFAULT 1,show_thumbnails INTEGER NOT NULL DEFAULT 1,mark_read_on_open INTEGER NOT NULL DEFAULT 1,retention_days INTEGER NOT NULL DEFAULT 30,max_articles INTEGER NOT NULL DEFAULT 500,image_policy TEXT NOT NULL DEFAULT 'wifi',use_global_schedule INTEGER NOT NULL DEFAULT 1,refresh_interval_minutes INTEGER NOT NULL DEFAULT 60,network_policy TEXT NOT NULL DEFAULT 'any',etag TEXT NOT NULL DEFAULT '',last_modified TEXT NOT NULL DEFAULT '',last_sync INTEGER NOT NULL DEFAULT 0,last_error TEXT NOT NULL DEFAULT '',created_at INTEGER NOT NULL)"
        )
        database.execSQL(
            "CREATE TABLE articles (id INTEGER PRIMARY KEY AUTOINCREMENT,source_id INTEGER NOT NULL REFERENCES sources(id) ON DELETE CASCADE,guid TEXT NOT NULL,title TEXT NOT NULL DEFAULT '',link TEXT NOT NULL DEFAULT '',author TEXT NOT NULL DEFAULT '',published_at INTEGER NOT NULL DEFAULT 0,summary_html TEXT NOT NULL DEFAULT '',content_html TEXT NOT NULL DEFAULT '',image_url TEXT NOT NULL DEFAULT '',is_read INTEGER NOT NULL DEFAULT 0,is_saved INTEGER NOT NULL DEFAULT 0,fetched_at INTEGER NOT NULL,UNIQUE(source_id, guid))"
        )
        database.execSQL("CREATE INDEX article_published_idx ON articles(published_at DESC)")
        database.execSQL(
            "CREATE INDEX article_source_idx ON articles(source_id, published_at DESC)"
        )
        database.execSQL("CREATE INDEX article_saved_idx ON articles(is_saved, published_at DESC)")
    }

    override fun onUpgrade(database: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("Unsupported database upgrade from $oldVersion")
    }

    @Synchronized
    internal fun saveDiscoveredFeed(source: Source, items: List<FeedItem>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val id = saveSource(source)
            upsertArticles(id, items, source.keepOffline)
            cleanupSource(id)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    internal fun setOffline(sourceId: Long, enabled: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            updateSourceOptions(sourceId, ContentValues().apply {
                put("keep_offline", if (enabled) 1 else 0)
                if (enabled) {
                    put("etag", "")
                    put("last_modified", "")
                    put("last_sync", 0L)
                }
            })
            if (!enabled) discardUnsavedOfflineContent(sourceId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    internal fun storeSync(
        source: Source, items: List<FeedItem>?, title: String, site: String,
        etag: String, modified: String,
    ): Int? {
        val current = getSource(source.id) ?: return null
        if (!sameSyncSettings(current, source)) return null
        val db = writableDatabase
        db.beginTransaction()
        try {
            val inserted = items?.let { upsertArticles(source.id, it, current.keepOffline) } ?: 0
            if (items != null && current.name == "Untitled feed" && title.isNotBlank()) {
                sources.updateDiscoveredIdentity(source.id, title, site)
            }
            sources.updateSyncState(source.id, etag, modified, System.currentTimeMillis(), "")
            cleanupSource(source.id)
            db.setTransactionSuccessful()
            return inserted
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    internal fun storeSyncFailure(snapshot: Source, reason: String) {
        val current = getSource(snapshot.id) ?: return
        if (sameSyncSettings(current, snapshot)) updateSourceOptions(snapshot.id, ContentValues().apply {
            put("last_error", reason)
        })
    }

    private fun sameSyncSettings(current: Source, snapshot: Source): Boolean =
        current.active && current.feedUrl == snapshot.feedUrl && current.keepOffline == snapshot.keepOffline &&
            current.lastSync == snapshot.lastSync && current.etag == snapshot.etag &&
            current.lastModified == snapshot.lastModified && current.authType == snapshot.authType &&
            current.secret == snapshot.secret && current.username == snapshot.username &&
            current.headerName == snapshot.headerName

    @Synchronized
    fun setSaved(articleId: Long, saved: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val sourceId = articles.sourceId(articleId)
            articles.setSaved(articleId, saved)
            if (!saved && sourceId != null && !sources.isSourceActive(sourceId) &&
                articles.countSavedForSource(sourceId) == 0
            ) db.delete("sources", "id=?", arrayOf(sourceId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun removeSourcePreservingSaved(sourceId: Long) {
        val database = writableDatabase
        database.beginTransaction()
        try {
            database.delete("articles", "source_id=? AND is_saved=0", arrayOf(sourceId.toString()))
            if (articles.countSavedForSource(sourceId) > 0) {
                database.update(
                    "sources",
                    ContentValues().apply { put("active", 0) },
                    "id=?",
                    arrayOf(sourceId.toString()),
                )
            } else database.delete("sources", "id=?", arrayOf(sourceId.toString()))
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    @Synchronized
    fun saveSource(source: Source): Long = sources.saveSource(source)

    @Synchronized
    fun getSource(sourceId: Long, includeSecrets: Boolean = true): Source? =
        sources.getSource(sourceId, includeSecrets)

    fun hasSourceUrl(feedUrl: String): Boolean = sources.hasSourceUrl(feedUrl)
    fun listActiveSources(includeSecrets: Boolean = true): List<Source> = sources.listActiveSources(includeSecrets)

    @Synchronized
    internal fun updateSourceOptions(sourceId: Long, values: ContentValues) =
        sources.updateSourceOptions(sourceId, values)

    @Synchronized
    internal fun updateRetention(sourceId: Long, values: ContentValues) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            sources.updateSourceOptions(sourceId, values)
            cleanupSource(sourceId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    internal fun updateAuthentication(sourceId: Long, auth: io.github.jnesew.prss.feed.AuthConfig) =
        sources.updateAuthentication(sourceId, auth)

    @Synchronized
    fun upsertArticles(sourceId: Long, items: List<FeedItem>, keepFullContent: Boolean): Int =
        articles.upsertArticles(sourceId, items, keepFullContent)

    @Synchronized
    fun discardUnsavedOfflineContent(sourceId: Long) = articles.discardUnsavedOfflineContent(sourceId)

    fun getArticle(articleId: Long): Article? = articles.getArticle(articleId)

    fun sourceArticles(sourceId: Long, unreadOnly: Boolean, limit: Int): List<Article> =
        articles.sourceArticles(sourceId, unreadOnly, limit)

    @Synchronized
    fun setRead(articleId: Long, read: Boolean) = articles.setRead(articleId, read)

    @Synchronized
    fun cleanupSource(sourceId: Long, now: Long = System.currentTimeMillis()) {
        val (days, limit) = sources.retention(sourceId) ?: return
        articles.cleanupSource(sourceId, days, limit, now)
    }

    companion object {
        private const val DATABASE_NAME = "prss.db"
        private const val DATABASE_VERSION = 1
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance
                ?: synchronized(this) {
                    instance ?: AppDatabase(context.applicationContext).also { instance = it }
                }
    }
}
