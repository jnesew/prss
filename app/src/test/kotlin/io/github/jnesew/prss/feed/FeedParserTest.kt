package io.github.jnesew.prss.feed

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class FeedParserTest {
    @Test
    fun parsesRssFullContent() {
        val xml =
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0"
                 xmlns:content="http://purl.org/rss/1.0/modules/content/"
                 xmlns:media="http://search.yahoo.com/mrss/">
              <channel>
                <title>Full News</title>
                <link>https://example.com/news</link>
                <item>
                  <guid>story-1</guid>
                  <title>A complete article</title>
                  <link>https://example.com/news/story-1</link>
                  <author>Reporter</author>
                  <pubDate>Tue, 18 Aug 2026 10:00:00 +0000</pubDate>
                  <description><![CDATA[Short summary]]></description>
                  <content:encoded><![CDATA[<p>First full paragraph.</p><p>Second paragraph.</p>]]></content:encoded>
                  <media:thumbnail url="https://example.com/image.jpg" />
                </item>
              </channel>
            </rss>
            """
                .trimIndent()
        val document =
            FeedParser().parse(xml.toByteArray(Charsets.UTF_8), "https://example.com/rss.xml")
        assertEquals("Full News", document.title)
        assertEquals(1, document.items.size)
        val item = document.items.single()
        assertEquals("story-1", item.guid)
        assertTrue(item.contentHtml.contains("First full paragraph"))
        assertEquals("https://example.com/image.jpg", item.imageUrl)
        assertTrue(item.publishedAt > 0)
    }

    @Test
    fun parsesAtomContentWithoutDuplicatingTheSummary() {
        val xml =
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Atom Desk</title>
              <link rel="alternate" href="https://example.org/" />
              <entry>
                <id>tag:example.org,2026:2</id>
                <title>Atom article</title>
                <link href="/articles/2" />
                <author><name>Desk Reporter</name></author>
                <updated>2026-08-18T12:30:00Z</updated>
                <content type="html">&lt;p&gt;Complete Atom body.&lt;/p&gt;</content>
              </entry>
            </feed>
            """
                .trimIndent()
        val document =
            FeedParser().parse(xml.toByteArray(Charsets.UTF_8), "https://example.org/feed.atom")
        assertEquals("Atom Desk", document.title)
        assertEquals(1, document.items.size)
        val item = document.items.single()
        assertEquals("https://example.org/articles/2", item.link)
        assertTrue(item.author.contains("Desk Reporter"))
        assertTrue(item.contentHtml.contains("Complete Atom body"))
        assertTrue(item.summaryHtml.isEmpty(), "Full content must not be duplicated as a summary")
    }
    @Test
    fun preservesAtomXhtmlEmphasisAndSafeLinks() {
        val xml = """
            <feed xmlns="http://www.w3.org/2005/Atom"><title>Atom</title><entry>
              <id>short</id><title>Briefing</title>
              <content type="xhtml" xml:base="https://example.org/news/">
                <div xmlns="http://www.w3.org/1999/xhtml">
                  <p>Less &amp; more <strong>bold <em>and emphasized</em></strong>.</p>
                  <a href="brief?a=1&amp;b=2" style="color:white">Link</a>
                  <a href="javascript:void(0)">Unsafe link text</a>
                  <img src="thumbnail.png" />
                </div>
              </content>
            </entry></feed>
        """.trimIndent()
        val item = FeedParser().parse(xml.toByteArray(), "https://example.org/feed").items.single()
        assertTrue(item.contentHtml.contains("<p>Less &amp; more <strong>bold <em>and emphasized</em></strong>.</p>"))
        assertTrue(item.contentHtml.contains("""href="https://example.org/news/brief?a=1&amp;b=2""""))
        assertTrue(item.contentHtml.contains("Unsafe link text"))
        assertFalse(item.contentHtml.contains("javascript:"))
        assertFalse(item.contentHtml.contains("style="))
        assertEquals("https://example.org/news/thumbnail.png", item.imageUrl)
    }

    @Test
    fun preservesShortRssHtmlWithoutTreatingItAsPlainText() {
        val xml = """
            <rss><channel><title>RSS</title><item><title>Short note</title>
            <description><![CDATA[<p>See <a href="https://example.org/">this</a> <em>today</em>.</p>]]></description>
            </item></channel></rss>
        """.trimIndent()
        val item = FeedParser().parse(xml.toByteArray(), "https://example.org/feed").items.single()
        assertEquals("""<p>See <a href="https://example.org/">this</a> <em>today</em>.</p>""", item.summaryHtml)
        assertTrue(item.contentHtml.isEmpty())
    }
}
