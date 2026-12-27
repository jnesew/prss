package io.github.jnesew.prss.feed

import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

internal object FeedUrl {
    private val webScheme = Regex("(?i)^https?://.*")
    private val loopbackHosts = setOf("localhost", "127.0.0.1", "::1")

    data class Origin(val scheme: String, val host: String, val port: Int)

    fun normalize(input: String?): String {
        val candidate = input?.trim().orEmpty()
        if (candidate.isEmpty()) throw IOException("Enter a website or RSS/Atom URL")
        return parse(if (webScheme.matches(candidate)) candidate else "https://$candidate")
            .toString()
    }

    fun resolve(base: String, destination: String): String =
        try {
            parse(URI(base).resolve(destination).toString()).toString()
        } catch (_: IllegalArgumentException) {
            throw IOException("Invalid redirect or feed link")
        }

    fun origin(url: String): Origin {
        val uri = parse(url)
        val scheme = uri.scheme.lowercase(Locale.ROOT)
        return Origin(
            scheme,
            uri.host.lowercase(Locale.ROOT),
            if (uri.port >= 0) uri.port else if (scheme == "https") 443 else 80,
        )
    }

    private fun parse(url: String): URI {
        val uri = try {
            URI(url)
        } catch (_: URISyntaxException) {
            throw IOException("Use a valid website or RSS/Atom URL")
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        val host = uri.host?.lowercase(Locale.ROOT)
        if (scheme !in setOf("http", "https") || host == null || uri.userInfo != null ||
            uri.port > 65535 || uri.port == 0
        ) {
            throw IOException("Use a valid HTTPS feed or website URL")
        }
        if (scheme == "http" && host !in loopbackHosts)
            throw IOException("Use an HTTPS feed or website URL")
        return uri
    }
}
