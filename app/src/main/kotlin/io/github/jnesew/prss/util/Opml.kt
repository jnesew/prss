package io.github.jnesew.prss.util

import android.content.Context
import android.net.Uri
import android.util.Xml
import io.github.jnesew.prss.data.AppDatabase
import io.github.jnesew.prss.feed.AuthConfig
import io.github.jnesew.prss.model.Source
import org.xmlpull.v1.XmlPullParser

object Opml {
    @Throws(Exception::class)
    fun importFeeds(context: Context, uri: Uri, database: AppDatabase): Int {
        var imported = 0
        val input =
            context.contentResolver.openInputStream(uri) ?: error("Unable to open OPML file")
        input.use {
            val parser = Xml.newPullParser()
            parser.setInput(it, null)
            while (true) {
                val event = parser.next()
                if (event == XmlPullParser.END_DOCUMENT) break
                if (event != XmlPullParser.START_TAG || !parser.name.equals("outline", true))
                    continue
                val feedUrl = attribute(parser, "xmlUrl")
                if (Text.isBlank(feedUrl) || database.hasSourceUrl(feedUrl)) continue
                val source =
                    Source().apply {
                        name =
                            listOf(
                                    attribute(parser, "title"),
                                    attribute(parser, "text"),
                                    "Imported feed",
                                )
                                .first { value -> !Text.isBlank(value) }
                        this.feedUrl = feedUrl
                        siteUrl = attribute(parser, "htmlUrl")
                        authType = AuthConfig.NONE
                    }
                database.saveSource(source)
                imported++
            }
        }
        return imported
    }

    @Throws(Exception::class)
    fun exportFeeds(
        context: Context,
        uri: Uri,
        database: AppDatabase,
        includePrivateLinks: Boolean,
    ): Int {
        val sources = database.listActiveSources(includeSecrets = false)
        var exported = 0
        val output =
            context.contentResolver.openOutputStream(uri, "wt")
                ?: error("Unable to create OPML file")
        output.use {
            val serializer = Xml.newSerializer()
            serializer.setOutput(it, "UTF-8")
            serializer.startDocument("UTF-8", true)
            serializer.startTag(null, "opml").attribute(null, "version", "2.0")
            serializer.startTag(null, "head").startTag(null, "title").text("PRSS subscriptions")
            serializer.endTag(null, "title").endTag(null, "head")
            serializer.startTag(null, "body")
            for (source in sources) {
                val privateFeed =
                    source.authType != AuthConfig.NONE ||
                        UrlRedactor.looksSensitive(source.feedUrl) ||
                        UrlRedactor.looksSensitive(source.siteUrl)
                if (privateFeed && !includePrivateLinks) continue
                serializer.startTag(null, "outline")
                serializer
                    .attribute(null, "text", source.name)
                    .attribute(null, "title", source.name)
                serializer.attribute(null, "type", "rss").attribute(null, "xmlUrl", source.feedUrl)
                if (!Text.isBlank(source.siteUrl))
                    serializer.attribute(null, "htmlUrl", source.siteUrl)
                serializer.endTag(null, "outline")
                exported++
            }
            serializer.endTag(null, "body").endTag(null, "opml")
            serializer.endDocument()
            serializer.flush()
        }
        return exported
    }

    private fun attribute(parser: XmlPullParser, name: String): String {
        for (index in 0 until parser.attributeCount) {
            if (name.equals(parser.getAttributeName(index), true))
                return parser.getAttributeValue(index).orEmpty()
        }
        return ""
    }
}
