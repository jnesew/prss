package io.github.jnesew.prss.feed

import io.github.jnesew.prss.util.Text
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import org.xmlpull.v1.XmlPullParserException

class FeedDiscovery(
    private val networkClient: NetworkClient = NetworkClient(),
    private val parser: FeedParser = FeedParser(),
) {

    @Throws(IOException::class)
    fun discover(input: String, auth: AuthConfig?): DiscoveryResult {
        val normalized = NetworkClient.normalizeUrl(input)
        val authorizedOrigin = FeedUrl.origin(normalized)
        val initialAuth = auth?.takeIf { it.type != AuthConfig.NONE && it.validationError() == null }
        val initial = networkClient.get(normalized, initialAuth, "", "")
        tryParse(initial.bytes, initial.finalUrl)?.let {
            return result(
                it,
                initial,
                initialAuth?.takeIf { FeedUrl.origin(initial.finalUrl) == authorizedOrigin },
            )
        }
        val candidates = discoverLinks(initial.bytes, initial.finalUrl)
        candidates.addAll(conventionalCandidates(initial.finalUrl))
        var authenticationFailure: NetworkClient.HttpStatusException? = null
        for (candidate in candidates) {
            try {
                val candidateAuth = initialAuth?.takeIf { FeedUrl.origin(candidate) == authorizedOrigin }
                val response = networkClient.get(candidate, candidateAuth, "", "")
                tryParse(response.bytes, response.finalUrl)?.let {
                    return result(
                        it,
                        response,
                        candidateAuth?.takeIf { FeedUrl.origin(response.finalUrl) == authorizedOrigin },
                    )
                }
            } catch (exception: IOException) {
                if (
                    exception is NetworkClient.HttpStatusException &&
                        exception.status in setOf(401, 403)
                ) {
                    authenticationFailure = exception
                }
            }
        }
        authenticationFailure?.let { throw it }
        throw IOException("No RSS or Atom feed was found")
    }

    private fun tryParse(bytes: ByteArray, url: String): FeedDocument? {
        var sample =
            String(bytes, 0, minOf(bytes.size, 4096), Charsets.UTF_8).trim().lowercase(Locale.ROOT)
        if (sample.startsWith('\uFEFF')) sample = sample.substring(1).trim()
        if (!(sample.contains("<rss") || sample.contains("<feed") || sample.contains("<rdf:rdf")))
            return null
        return try {
            parser.parse(bytes, url)
        } catch (_: IOException) {
            null
        } catch (_: XmlPullParserException) {
            null
        }
    }

    private fun discoverLinks(bytes: ByteArray, baseUrl: String): MutableSet<String> {
        val candidates = linkedSetOf<String>()
        for (tag in LINK_TAG.findAll(bytes.toString(Charsets.UTF_8))) {
            var rel = ""
            var type = ""
            var href = ""
            for (attribute in ATTRIBUTE.findAll(tag.value)) {
                val value = attribute.groupValues[3].trim()
                when (attribute.groupValues[1].lowercase(Locale.ROOT)) {
                    "rel" -> rel = value.lowercase(Locale.ROOT)
                    "type" -> type = value.lowercase(Locale.ROOT)
                    "href" -> href = value
                }
            }
            if (
                rel.contains("alternate") &&
                    listOf("rss", "atom", "xml").any(type::contains) &&
                    !Text.isBlank(href)
            ) {
                candidates.add(resolve(baseUrl, href))
            }
        }
        candidates.remove("")
        return candidates
    }

    private fun conventionalCandidates(baseUrl: String): List<String> =
        try {
            val base = URI(baseUrl)
            val root = URI(base.scheme, null, base.host, base.port, "/", null, null)
            listOf("feed", "rss", "rss.xml", "feed.xml").map { root.resolve(it).toString() }
        } catch (_: URISyntaxException) {
            emptyList()
        }

    private fun result(
        document: FeedDocument,
        response: NetworkClient.FetchResponse,
        auth: AuthConfig?,
    ): DiscoveryResult {
        document.feedUrl = response.finalUrl
        return DiscoveryResult().apply {
            this.document = document
            feedUrl = response.finalUrl
            etag = response.etag
            lastModified = response.lastModified
            this.auth = auth?.copy() ?: AuthConfig()
        }
    }

    private fun resolve(base: String, href: String): String =
        try {
            FeedUrl.resolve(base, href)
        } catch (_: IOException) {
            ""
        }

    class DiscoveryResult {
        var document = FeedDocument()
        var feedUrl = ""
        var etag = ""
        var lastModified = ""
        var auth = AuthConfig()
    }

    companion object {
        private val LINK_TAG = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
        private val ATTRIBUTE =
            Regex(
                "([A-Za-z_:][-A-Za-z0-9_:.]*)\\s*=\\s*(['\"])(.*?)\\2",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            )
    }
}
