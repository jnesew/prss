package io.github.jnesew.prss.data

import android.content.ContentValues
import android.database.Cursor
import io.github.jnesew.prss.model.Source
import io.github.jnesew.prss.util.Text

internal class SourceRecordCodec {
    private val cryptoStore = CryptoStore()
    fun encrypt(value: String): String = cryptoStore.encrypt(value)

    fun values(source: Source, hash: String): ContentValues =
        ContentValues().apply {
            put("name", if (Text.isBlank(source.name)) "Untitled feed" else source.name)
            put("url_enc", encrypt(source.feedUrl))
            put("url_hash", hash)
            put("site_url_enc", encrypt(source.siteUrl))
            put("auth_type", source.authType)
            put("username_enc", encrypt(source.username))
            put("secret_enc", encrypt(source.secret))
            put("header_name_enc", encrypt(source.headerName))
            put("active", if (source.active) 1 else 0)
            put("keep_offline", if (source.keepOffline) 1 else 0)
            put("show_thumbnails", if (source.showThumbnails) 1 else 0)
            put("mark_read_on_open", if (source.markReadOnOpen) 1 else 0)
            put("retention_days", source.retentionDays)
            put("max_articles", source.maxArticles)
            put("image_policy", source.imagePolicy)
            put("use_global_schedule", if (source.useGlobalSchedule) 1 else 0)
            put("refresh_interval_minutes", source.refreshIntervalMinutes)
            put("network_policy", source.networkPolicy)
            put("etag", source.etag)
            put("last_modified", source.lastModified)
            put("last_sync", source.lastSync)
            put("last_error", source.lastError)
        }

    fun read(cursor: Cursor, includeSecrets: Boolean): Source =
        Source().apply {
            id = cursor.longValue("id")
            name = cursor.stringValue("name")
            feedUrl = cryptoStore.decrypt(cursor.stringValue("url_enc"))
            siteUrl = cryptoStore.decrypt(cursor.stringValue("site_url_enc"))
            authType = cursor.stringValue("auth_type")
            if (includeSecrets) {
                username = cryptoStore.decrypt(cursor.stringValue("username_enc"))
                secret = cryptoStore.decrypt(cursor.stringValue("secret_enc"))
                headerName = cryptoStore.decrypt(cursor.stringValue("header_name_enc"))
            }
            active = cursor.intValue("active") != 0
            keepOffline = cursor.intValue("keep_offline") != 0
            showThumbnails = cursor.intValue("show_thumbnails") != 0
            markReadOnOpen = cursor.intValue("mark_read_on_open") != 0
            retentionDays = cursor.intValue("retention_days")
            maxArticles = cursor.intValue("max_articles")
            imagePolicy = cursor.stringValue("image_policy")
            useGlobalSchedule = cursor.intValue("use_global_schedule") != 0
            refreshIntervalMinutes = cursor.longValue("refresh_interval_minutes")
            networkPolicy = cursor.stringValue("network_policy")
            etag = cursor.stringValue("etag")
            lastModified = cursor.stringValue("last_modified")
            lastSync = cursor.longValue("last_sync")
            lastError = cursor.stringValue("last_error")
            val unreadColumn = cursor.getColumnIndex("unread_count")
            unreadCount = if (unreadColumn >= 0) cursor.getInt(unreadColumn) else 0
        }

}
