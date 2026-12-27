package io.github.jnesew.prss.data

import android.content.Context
import android.net.Uri
import io.github.jnesew.prss.feed.FeedDiscovery
import io.github.jnesew.prss.model.Source
import io.github.jnesew.prss.util.Opml

internal class FeedOperations(private val context: Context, private val database: AppDatabase) {
    fun add(result: FeedDiscovery.DiscoveryResult, name: String, offline: Boolean, thumbnails: Boolean) {
        val source = Source().apply {
            this.name = name.trim().ifEmpty { result.document.title }
            feedUrl = result.feedUrl
            siteUrl = result.document.siteUrl
            authType = result.auth.type
            username = result.auth.username
            secret = result.auth.secret
            headerName = result.auth.headerName
            keepOffline = offline
            showThumbnails = thumbnails
            etag = result.etag
            lastModified = result.lastModified
            lastSync = System.currentTimeMillis()
        }
        database.saveDiscoveredFeed(source, result.document.items)
    }

    fun import(uri: Uri): Int = Opml.importFeeds(context, uri, database)

    fun export(uri: Uri, includePrivate: Boolean): Int =
        Opml.exportFeeds(context, uri, database, includePrivate)
}
