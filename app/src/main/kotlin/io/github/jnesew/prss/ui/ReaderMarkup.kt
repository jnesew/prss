package io.github.jnesew.prss.ui

import android.text.Html
import android.text.SpannableStringBuilder
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.URLSpan
import java.net.URI

internal object ReaderMarkup {
    fun format(html: String, base: String): CharSequence {
        val text = SpannableStringBuilder(Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY))
        for (span in text.getSpans(0, text.length, ForegroundColorSpan::class.java)) text.removeSpan(span)
        for (span in text.getSpans(0, text.length, BackgroundColorSpan::class.java)) text.removeSpan(span)
        for (span in text.getSpans(0, text.length, URLSpan::class.java)) {
            val start = text.getSpanStart(span)
            val end = text.getSpanEnd(span)
            val flags = text.getSpanFlags(span)
            text.removeSpan(span)
            webLink(span.url, base)?.let { text.setSpan(URLSpan(it), start, end, flags) }
        }
        for (span in text.getSpans(0, text.length, ImageSpan::class.java).sortedByDescending(text::getSpanStart)) {
            val start = text.getSpanStart(span)
            val end = text.getSpanEnd(span)
            text.removeSpan(span)
            if (start >= 0 && end > start) text.delete(start, end)
        }
        return text
    }

    fun webLink(value: String, base: String = ""): String? {
        if (value.isBlank()) return null
        val uri = runCatching { URI(base).resolve(value.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", true) && !uri.scheme.equals("http", true)) return null
        return uri.takeIf { it.host != null && it.userInfo == null }?.toString()
    }
}
