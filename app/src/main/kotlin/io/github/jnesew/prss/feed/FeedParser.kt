package io.github.jnesew.prss.feed

import io.github.jnesew.prss.util.Text
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory

class FeedParser {
    @Throws(XmlPullParserException::class, IOException::class)
    fun parse(bytes: ByteArray, feedUrl: String): FeedDocument {
        val parser =
            XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), null)
        val document = FeedDocument().apply { this.feedUrl = feedUrl }
        var item: FeedItem? = null
        var atom = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val name = lower(parser.name)
                if (parser.depth == 1) {
                    if (name !in setOf("rss", "feed", "rdf")) throw IOException("Expected an RSS or Atom feed")
                    atom = name == "feed"
                }
                if (name == "item" || name == "entry") {
                    item = FeedItem()
                } else {
                    val currentItem = item
                    if (currentItem != null) readItemField(parser, currentItem, name, atom, feedUrl)
                    else readDocumentField(parser, document, name, atom, feedUrl)
                }
            } else if (event == XmlPullParser.END_TAG) {
                val name = lower(parser.name)
                val currentItem = item
                if ((name == "item" || name == "entry") && currentItem != null) {
                    normalizeItem(currentItem, feedUrl)
                    if (!Text.isBlank(currentItem.title) || !Text.isBlank(currentItem.link))
                        document.items.add(currentItem)
                    item = null
                }
            }
            event = parser.next()
        }
        if (Text.isBlank(document.title)) document.title = hostName(feedUrl)
        return document
    }

    private fun readDocumentField(
        parser: XmlPullParser,
        document: FeedDocument,
        name: String,
        atom: Boolean,
        baseUrl: String,
    ) {
        when {
            name == "title" && Text.isBlank(document.title) ->
                document.title = readContent(parser).trim()
            name == "link" -> {
                val href = attribute(parser, "href")
                val rel = lower(attribute(parser, "rel"))
                if (atom && !Text.isBlank(href) && (Text.isBlank(rel) || rel == "alternate")) {
                    document.siteUrl = resolve(baseUrl, href)
                } else if (!atom && Text.isBlank(document.siteUrl)) {
                    document.siteUrl = resolve(baseUrl, readContent(parser).trim())
                }
            }
            (name == "icon" || name == "logo") && Text.isBlank(document.iconUrl) ->
                document.iconUrl = resolve(baseUrl, readContent(parser).trim())
        }
    }

    private fun readItemField(
        parser: XmlPullParser,
        item: FeedItem,
        name: String,
        atom: Boolean,
        baseUrl: String,
    ) {
        val mediaUrl = attribute(parser, "url")
        val mediaType = lower(attribute(parser, "type"))
        val medium = lower(attribute(parser, "medium"))
        if (
            (name == "content" || name == "thumbnail") &&
                !Text.isBlank(mediaUrl) &&
                (name == "thumbnail" || medium == "image" || isImageType(mediaType))
        ) {
            item.imageUrl = resolve(baseUrl, mediaUrl)
            return
        }
        when (name) {
            "title" -> item.title = readContent(parser).trim()
            "guid",
            "id" -> item.guid = readContent(parser).trim()
            "link" -> {
                val href = attribute(parser, "href")
                val rel = lower(attribute(parser, "rel"))
                if (atom && !Text.isBlank(href)) {
                    if (Text.isBlank(rel) || rel == "alternate") item.link = resolve(baseUrl, href)
                    else if (rel == "enclosure" && isImageType(attribute(parser, "type")))
                        item.imageUrl = resolve(baseUrl, href)
                } else if (!atom) item.link = resolve(baseUrl, readContent(parser).trim())
            }
            "author",
            "creator" -> item.author = readContent(parser).trim()
            "pubdate",
            "published",
            "updated",
            "date" -> {
                val parsed = parseDate(readContent(parser).trim())
                if (parsed > 0 && item.publishedAt == 0L) item.publishedAt = parsed
            }
            "description",
            "summary" -> item.summaryHtml = readMarkup(parser, atom, baseUrl)
            "encoded",
            "content" -> item.contentHtml = readMarkup(parser, atom, baseUrl)
            "thumbnail" ->
                attribute(parser, "url").takeUnless(Text::isBlank)?.let {
                    item.imageUrl = resolve(baseUrl, it)
                }
            "enclosure" -> {
                val url = attribute(parser, "url")
                if (!Text.isBlank(url) && isImageType(attribute(parser, "type")))
                    item.imageUrl = resolve(baseUrl, url)
            }
            else ->
                if (!Text.isBlank(mediaUrl) && (medium == "image" || isImageType(mediaType)))
                    item.imageUrl = resolve(baseUrl, mediaUrl)
        }
    }

    private fun readMarkup(parser: XmlPullParser, atom: Boolean, feedUrl: String): String {
        val type = lower(attribute(parser, "type"))
        if (type != "xhtml" && type != "application/xhtml+xml") {
            val content = readContent(parser)
            return if (atom && type in setOf("", "text", "text/plain")) escape(content) else content
        }
        val depth = parser.depth
        val base = parser.getAttributeValue(XML_NAMESPACE, "base")?.let { safeLink(feedUrl, it) } ?: feedUrl
        val bases = mutableListOf(base)
        val tags = mutableListOf<String?>()
        val output = StringBuilder()
        while (true) {
            when (parser.next()) {
                XmlPullParser.END_DOCUMENT -> break
                XmlPullParser.TEXT -> output.append(escape(parser.text.orEmpty()))
                XmlPullParser.START_TAG -> {
                    val parent = bases.last()
                    val linkBase = parser.getAttributeValue(XML_NAMESPACE, "base")
                        ?.let { safeLink(parent, it) } ?: parent
                    bases.add(linkBase)
                    val tag = lower(parser.name).takeIf { parser.namespace == XHTML_NAMESPACE && it in XHTML_TAGS }
                    tags.add(tag)
                    if (tag != null) {
                        output.append('<').append(tag)
                        val attribute = when (tag) {
                            "a" -> "href"
                            "img" -> "src"
                            else -> null
                        }
                        if (attribute != null) safeLink(linkBase, attribute(parser, attribute))?.let {
                            output.append(' ').append(attribute).append("=\"").append(escape(it)).append('"')
                        }
                        output.append('>')
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.depth == depth) break
                    val tag = tags.removeAt(tags.lastIndex)
                    bases.removeAt(bases.lastIndex)
                    if (tag != null && tag !in setOf("br", "img"))
                        output.append("</").append(tag).append('>')
                }
            }
        }
        return output.toString().trim()
    }

    private fun safeLink(base: String, value: String): String? {
        if (value.isBlank()) return null
        val uri = runCatching { URI(base).resolve(value.trim()) }.getOrNull() ?: return null
        return uri.takeIf {
            lower(it.scheme) in setOf("http", "https") && it.host != null && it.userInfo == null
        }?.toString()
    }

    private fun escape(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun readContent(parser: XmlPullParser): String {
        val startDepth = parser.depth
        val output = StringBuilder()
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (
                event == XmlPullParser.TEXT ||
                    event == XmlPullParser.CDSECT ||
                    event == XmlPullParser.ENTITY_REF
            ) {
                output.append(parser.text)
            } else if (event == XmlPullParser.START_TAG && isBlock(parser.name)) {
                if (output.isNotEmpty()) output.append('\n')
            } else if (event == XmlPullParser.END_TAG) {
                if (parser.depth == startDepth) break
                if (isBlock(parser.name)) output.append('\n')
            }
        }
        return output.toString().trim()
    }

    private fun isBlock(tag: String?): Boolean =
        lower(tag) in setOf("p", "div", "br", "li", "section")

    private fun normalizeItem(item: FeedItem, baseUrl: String) {
        item.link = resolve(baseUrl, item.link)
        if (Text.isBlank(item.guid)) item.guid = item.link
        if (Text.isBlank(item.imageUrl)) {
            IMAGE.find(item.contentHtml + "\n" + item.summaryHtml)?.let {
                item.imageUrl = resolve(baseUrl, it.groupValues[1].replace("&amp;", "&"))
            }
        }
    }

    private fun attribute(parser: XmlPullParser, name: String): String {
        parser.getAttributeValue(null, name)?.let {
            return it
        }
        for (index in 0 until parser.attributeCount) {
            if (name.equals(parser.getAttributeName(index), true))
                return parser.getAttributeValue(index).orEmpty()
        }
        return ""
    }

    private fun isImageType(type: String?): Boolean = lower(type).startsWith("image/")

    private fun resolve(base: String, candidate: String): String {
        if (Text.isBlank(candidate)) return ""
        return safeLink(base, candidate).orEmpty()
    }

    private fun hostName(url: String): String =
        try {
            URI(url).host?.replaceFirst(Regex("^www\\."), "") ?: "Untitled feed"
        } catch (_: URISyntaxException) {
            "Untitled feed"
        }

    private fun lower(value: String?): String = value.orEmpty().lowercase(Locale.ROOT)

    companion object {
        private const val XML_NAMESPACE = "http://www.w3.org/XML/1998/namespace"
        private const val XHTML_NAMESPACE = "http://www.w3.org/1999/xhtml"
        private val XHTML_TAGS = setOf("div", "p", "br", "h1", "h2", "h3", "h4", "h5", "h6",
            "strong", "b", "em", "i", "u", "s", "del", "ul", "ol", "li", "blockquote",
            "a", "img", "sup", "sub", "tt", "code")
        private val IMAGE =
            Regex("<img\\b[^>]*\\bsrc\\s*=\\s*['\"]([^'\"]+)['\"]", RegexOption.IGNORE_CASE)

        fun parseDate(value: String?): Long {
            if (Text.isBlank(value)) return 0L
            val cleaned = value.orEmpty().trim()
            try {
                return ZonedDateTime.parse(cleaned, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant()
                    .toEpochMilli()
            } catch (_: DateTimeParseException) {}
            try {
                return OffsetDateTime.parse(cleaned, DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                    .toInstant()
                    .toEpochMilli()
            } catch (_: DateTimeParseException) {}
            try {
                return Instant.parse(cleaned).toEpochMilli()
            } catch (_: DateTimeParseException) {}
            for (formatter in
                listOf(
                    DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm:ss Z", Locale.US),
                    DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss z", Locale.US),
                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z", Locale.US),
                )) {
                try {
                    return ZonedDateTime.parse(cleaned, formatter).toInstant().toEpochMilli()
                } catch (_: DateTimeParseException) {}
            }
            return 0L
        }
    }
}
