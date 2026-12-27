package io.github.jnesew.prss.model

data class ArticleRow(
    val id: Long,
    val sourceName: String,
    val title: String,
    val publishedAt: Long,
    val imageUrl: String,
    var read: Boolean,
    var saved: Boolean,
)
