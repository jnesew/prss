package io.github.jnesew.prss.feed

class FeedDocument {
    var title: String = ""
    var siteUrl: String = ""
    var iconUrl: String = ""
    var feedUrl: String = ""
    val items: MutableList<FeedItem> = mutableListOf()
}
