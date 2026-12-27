package io.github.jnesew.prss.model

class Source {
    var id: Long = 0L
    var name: String = ""
    var feedUrl: String = ""
    var siteUrl: String = ""
    var authType: String = "none"
    var username: String = ""
    var secret: String = ""
    var headerName: String = ""
    var active: Boolean = true
    var keepOffline: Boolean = true
    var showThumbnails: Boolean = true
    var markReadOnOpen: Boolean = true
    var retentionDays: Int = 30
    var maxArticles: Int = 500
    var imagePolicy: String = "wifi"
    var useGlobalSchedule: Boolean = true
    var refreshIntervalMinutes: Long = 60L
    var networkPolicy: String = "any"
    var etag: String = ""
    var lastModified: String = ""
    var lastSync: Long = 0L
    var lastError: String = ""
    var unreadCount: Int = 0
}
