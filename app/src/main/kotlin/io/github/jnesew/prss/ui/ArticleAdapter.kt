package io.github.jnesew.prss.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import io.github.jnesew.prss.model.ArticleRow
import io.github.jnesew.prss.util.TimeText

internal class ArticleAdapter(
    private val context: Context,
    private val palette: ThemePalette,
    private val showSource: Boolean,
    private val setSaved: (ArticleRow) -> Unit,
    private val setRead: (ArticleRow) -> Unit,
) : BaseAdapter() {
    private val thumbnailLoader = ThumbnailLoader(context)
    private var articles = emptyList<ArticleRow>()
    var thumbnails = false
    var imagePolicy = "never"

    fun setArticles(articles: List<ArticleRow>) {
        this.articles = articles
        notifyDataSetChanged()
    }

    override fun getCount(): Int = articles.size
    override fun getItem(position: Int): ArticleRow = articles[position]
    override fun getItemId(position: Int): Long = getItem(position).id
    override fun hasStableIds(): Boolean = true

    override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
        val row = recycled as? Row ?: Row()
        row.bind(getItem(position))
        return row
    }

    private inner class Row : LinearLayout(context) {
        private val heading = Ui.text(context, "", 16, palette.text)
        private val metadata = Ui.text(context, "", 12, palette.secondaryText)
        private val image = ImageView(context)
        private val menu = Ui.actionText(context, "⋮", palette)
        private lateinit var article: ArticleRow

        init {
            orientation = HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(context, 60)
            setPadding(Ui.dp(context, 14), Ui.dp(context, 5), Ui.dp(context, 4), Ui.dp(context, 5))
            setBackgroundColor(palette.surface)
            heading.maxLines = 2
            heading.ellipsize = TextUtils.TruncateAt.END
            metadata.maxLines = 1
            metadata.ellipsize = TextUtils.TruncateAt.END
            addView(Ui.vertical(context, palette).apply {
                setBackgroundColor(Color.TRANSPARENT)
                addView(heading)
                addView(metadata)
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            image.scaleType = ImageView.ScaleType.CENTER_CROP
            image.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(image, LayoutParams(Ui.dp(context, 64), Ui.dp(context, 48)).apply {
                marginStart = Ui.dp(context, 8)
            })
            menu.contentDescription = "Article actions"
            menu.textSize = 22f
            menu.isFocusable = false
            menu.setOnClickListener { showActions(menu) }
            addView(menu, LayoutParams(Ui.dp(context, 48), LayoutParams.WRAP_CONTENT))
        }

        fun bind(item: ArticleRow) {
            article = item
            heading.text = item.title.ifBlank { "Untitled article" }
            heading.setTypeface(Typeface.DEFAULT, if (item.read) Typeface.NORMAL else Typeface.BOLD)
            val date = TimeText.relative(item.publishedAt, System.currentTimeMillis())
            metadata.text = listOfNotNull(
                if (item.read) null else "●",
                if (item.saved) "★" else null,
                if (showSource) item.sourceName else null,
                date,
            ).joinToString(" · ")
            metadata.contentDescription = listOfNotNull(
                if (item.read) null else "Unread",
                if (item.saved) "Saved" else null,
                if (showSource) item.sourceName else null,
                date,
            ).joinToString(", ")
            val showImage = thumbnails && item.imageUrl.isNotBlank()
            image.visibility = if (showImage) View.VISIBLE else View.GONE
            thumbnailLoader.load(if (showImage) item.imageUrl else "", image, imagePolicy)
        }

        private fun showActions(anchor: TextView) {
            val selected = article
            PopupMenu(context, anchor).apply {
                menu.add(0, 1, 0, if (selected.saved) "Unsave article" else "Save article")
                menu.add(0, 2, 1, if (selected.read) "Mark unread" else "Mark read")
                setOnMenuItemClickListener {
                    if (it.itemId == 1) setSaved(selected) else setRead(selected)
                    true
                }
                show()
            }
        }
    }
}
