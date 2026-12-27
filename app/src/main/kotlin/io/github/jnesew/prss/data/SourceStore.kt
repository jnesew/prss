package io.github.jnesew.prss.data

import android.content.ContentValues
import io.github.jnesew.prss.feed.AuthConfig
import io.github.jnesew.prss.model.Source
import io.github.jnesew.prss.model.SourceSummary

internal class SourceStore(private val database: AppDatabase) {
    private val codec = SourceRecordCodec()
    private val readableDatabase get() = database.readableDatabase
    private val writableDatabase get() = database.writableDatabase

    fun saveSource(source: Source): Long {
        val database = writableDatabase
        val hash = sha256(source.feedUrl)
        if (source.id <= 0) {
            database
                .query("sources", arrayOf("id"), "url_hash=?", arrayOf(hash), null, null, null)
                .use {
                    if (it.moveToFirst()) source.id = it.getLong(0)
                }
        }
        val values = codec.values(source, hash)
        if (source.id > 0) {
            database.update("sources", values, "id=?", arrayOf(source.id.toString()))
            return source.id
        }
        values.put("created_at", System.currentTimeMillis())
        source.id = database.insertOrThrow("sources", null, values)
        return source.id
    }

    fun getSource(sourceId: Long, includeSecrets: Boolean = true): Source? {
        val sql =
            "SELECT s.*, (SELECT COUNT(*) FROM articles a " +
                "WHERE a.source_id=s.id AND a.is_read=0) AS unread_count FROM sources s WHERE s.id=?"
        return readableDatabase.rawQuery(sql, arrayOf(sourceId.toString())).use {
            if (it.moveToFirst()) codec.read(it, includeSecrets) else null
        }
    }

    fun hasSourceUrl(feedUrl: String): Boolean =
        readableDatabase
            .query(
                "sources",
                arrayOf("id"),
                "url_hash=?",
                arrayOf(sha256(feedUrl)),
                null,
                null,
                null,
                "1",
            )
            .use { it.moveToFirst() }

fun listActiveSources(includeSecrets: Boolean = true): List<Source> = listSources(includeSecrets)

fun listAllSources(): List<Source> = listSources(false)

    private fun listSources(includeSecrets: Boolean): List<Source> {
        val sql =
            "SELECT s.*, (SELECT COUNT(*) FROM articles a " +
                "WHERE a.source_id=s.id AND a.is_read=0) AS unread_count FROM sources s " +
                "WHERE s.active=1 ORDER BY s.name COLLATE NOCASE"
        return readableDatabase.rawQuery(sql, null).use { cursor ->
            buildList { while (cursor.moveToNext()) add(codec.read(cursor, includeSecrets)) }
        }
    }

    fun updateSyncState(
        sourceId: Long,
        etag: String?,
        lastModified: String?,
        syncedAt: Long,
        error: String?,
    ) {
        val values =
            ContentValues().apply {
                put("etag", etag.orEmpty())
                put("last_modified", lastModified.orEmpty())
                put("last_sync", syncedAt)
                put("last_error", error.orEmpty())
            }
        writableDatabase.update("sources", values, "id=?", arrayOf(sourceId.toString()))
    }

    internal fun updateSourceOptions(sourceId: Long, values: ContentValues) {
        writableDatabase.update("sources", values, "id=? AND active=1", arrayOf(sourceId.toString()))
    }

    internal fun updateAuthentication(sourceId: Long, auth: AuthConfig) {
        updateSourceOptions(sourceId, ContentValues().apply {
            put("auth_type", auth.type)
            put("username_enc", codec.encrypt(auth.username))
            put("secret_enc", codec.encrypt(auth.secret))
            put("header_name_enc", codec.encrypt(auth.headerName))
            put("etag", "")
            put("last_modified", "")
            put("last_sync", 0L)
        })
    }

    fun shouldMarkReadOnOpen(id: Long): Boolean =
        readableDatabase.query("sources", arrayOf("mark_read_on_open"),
            "id=?", arrayOf(id.toString()), null, null, null).use {
            !it.moveToFirst() || it.getInt(0) != 0
        }

    fun retention(sourceId: Long): Pair<Int, Int>? =
        readableDatabase.query("sources", arrayOf("retention_days", "max_articles"),
            "id=?", arrayOf(sourceId.toString()), null, null, null).use {
            if (it.moveToFirst()) it.getInt(0) to it.getInt(1) else null
        }

    fun updateDiscoveredIdentity(id: Long, title: String, site: String) {
        updateSourceOptions(id, ContentValues().apply {
            put("name", title)
            put("site_url_enc", codec.encrypt(site))
        })
    }

    fun active(): List<SourceSummary> = query(null)
    fun active(id: Long): SourceSummary? = query(id).singleOrNull()

    private fun query(id: Long?): List<SourceSummary> {
        val filter = if (id == null) "" else " AND s.id=?"
        val sql = "SELECT s.id,s.name,s.last_sync,s.last_error,s.show_thumbnails,s.image_policy," +
            "s.mark_read_on_open,s.use_global_schedule,s.refresh_interval_minutes,s.network_policy," +
            "(SELECT COUNT(*) FROM articles a WHERE a.source_id=s.id AND a.is_read=0) " +
            "FROM sources s WHERE s.active=1$filter ORDER BY s.name COLLATE NOCASE,s.id"
        return database.readableDatabase.rawQuery(sql, id?.let { arrayOf(it.toString()) }).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(SourceSummary(cursor.getLong(0), cursor.getString(1), cursor.getInt(10),
                        cursor.getLong(2), cursor.getString(3), cursor.getInt(4) != 0, cursor.getString(5),
                        cursor.getInt(6) != 0, cursor.getInt(7) != 0, cursor.getLong(8), cursor.getString(9)))
                }
            }
        }
    }
    fun isSourceActive(sourceId: Long): Boolean =
        readableDatabase
            .query(
                "sources",
                arrayOf("active"),
                "id=?",
                arrayOf(sourceId.toString()),
                null,
                null,
                null,
            )
            .use { it.moveToFirst() && it.getInt(0) != 0 }

}
