package io.github.jnesew.prss.model

class Article {
    var id: Long = 0L
    var sourceId: Long = 0L
    var sourceName: String = ""
    var guid: String = ""
    var title: String = ""
    var link: String = ""
    var author: String = ""
    var publishedAt: Long = 0L
    var summaryHtml: String = ""
    var contentHtml: String = ""
    var imageUrl: String = ""
    var read: Boolean = false
    var saved: Boolean = false
    var fetchedAt: Long = 0L
}
