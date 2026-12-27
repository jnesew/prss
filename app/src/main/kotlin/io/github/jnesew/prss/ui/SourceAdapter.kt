package io.github.jnesew.prss.ui

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import io.github.jnesew.prss.model.SourceSummary
import io.github.jnesew.prss.util.TimeText

class SourceAdapter(private val context: Context, private val palette: ThemePalette) :
    BaseAdapter() {
    private var sources = emptyList<SourceSummary>()

    fun setSources(sources: List<SourceSummary>?) {
        this.sources = sources.orEmpty()
        notifyDataSetChanged()
    }

    override fun getCount(): Int = sources.size

    override fun getItem(position: Int): SourceSummary = sources[position]

    override fun getItemId(position: Int): Long = getItem(position).id

    override fun hasStableIds(): Boolean = true

    override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
        val source = getItem(position)
        val row = recycled as? LinearLayout ?: Ui.vertical(context, palette).apply {
            setPadding(Ui.dp(context, 16), Ui.dp(context, 10), Ui.dp(context, 16), Ui.dp(context, 10))
            setBackgroundColor(palette.surface)
            minimumHeight = Ui.dp(context, 64)
            addView(Ui.text(context, "", 17, palette.text).apply {
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            })
            addView(Ui.text(context, "", 13, palette.secondaryText))
        }
        (row.getChildAt(0) as android.widget.TextView).text = source.name
        val status = row.getChildAt(1) as android.widget.TextView
        status.text = when {
            source.lastError.isNotBlank() -> "${source.unreadCount} unread · Refresh needs attention"
            source.lastSync > 0 -> "${source.unreadCount} unread · Synced " +
                TimeText.relative(source.lastSync, System.currentTimeMillis())
            else -> "${source.unreadCount} unread"
        }
        return row
    }
}
