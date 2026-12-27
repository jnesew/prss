package io.github.jnesew.prss.util

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class UrlRedactorTest {
    @Test
    fun redactsSensitiveQueryValuesAndPreservesPublicParameters() {
        val url = "https://example.com/rss?token=abcdef1234567890&lang=en"
        val redacted = UrlRedactor.redact(url)
        assertFalse(redacted.contains("abcdef1234567890"))
        assertTrue(redacted.contains("••••"))
        assertTrue(redacted.contains("7890"))
        assertTrue(redacted.contains("lang=en"))
        assertTrue(UrlRedactor.looksSensitive(url))
        assertTrue(UrlRedactor.looksSensitive("https://example.com/rss?access_key=private"))
        assertTrue(UrlRedactor.looksSensitive("https://example.com/rss?password=private"))
    }

    @Test
    fun redactsLongPrivatePathSegments() {
        val redacted = UrlRedactor.redact("https://example.com/feed/abc123def456ghi789")
        assertFalse(redacted.contains("abc123def456ghi789"))
        assertTrue(redacted.contains("i789"))
    }

    @Test
    fun leavesPublicUrlsUnchanged() {
        val url = "https://example.com/news/rss.xml"
        assertEquals(url, UrlRedactor.redact(url))
        assertFalse(UrlRedactor.looksSensitive(url))
    }
}
