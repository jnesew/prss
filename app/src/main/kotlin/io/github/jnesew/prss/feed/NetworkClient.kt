package io.github.jnesew.prss.feed

import io.github.jnesew.prss.util.Text
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.zip.GZIPInputStream

fun interface FeedTransport {
    fun get(rawUrl: String, auth: AuthConfig?, etag: String?, lastModified: String?): NetworkClient.FetchResponse
}

class NetworkClient : FeedTransport {
    @Throws(IOException::class)
    override fun get(
        rawUrl: String,
        auth: AuthConfig?,
        etag: String?,
        lastModified: String?,
    ): FetchResponse = request(rawUrl, auth, etag, lastModified, FEED_ACCEPT, MAX_BYTES)

    internal fun getImage(url: String, maxBytes: Int): ByteArray =
        request(url, null, null, null, "image/*", maxBytes).bytes

    private fun request(
        rawUrl: String,
        auth: AuthConfig?,
        etag: String?,
        lastModified: String?,
        accept: String,
        maxBytes: Int,
    ): FetchResponse {
        var current = normalizeUrl(rawUrl)
        val originalOrigin = FeedUrl.origin(current)
        repeat(MAX_REDIRECTS + 1) {
            val connection = URL(current).openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.setRequestProperty("User-Agent", "PRSS/0.1.0-dev (Android; Plain RSS)")
                connection.setRequestProperty("Accept", accept)
                connection.setRequestProperty("Accept-Encoding", "gzip")
                if (FeedUrl.origin(current) == originalOrigin) {
                    if (!Text.isBlank(etag)) connection.setRequestProperty("If-None-Match", etag)
                    if (!Text.isBlank(lastModified))
                        connection.setRequestProperty("If-Modified-Since", lastModified)
                    applyAuthentication(connection, auth)
                }
                val status = connection.responseCode
                if (status in REDIRECT_STATUSES) {
                    val location = connection.getHeaderField("Location")
                    if (Text.isBlank(location)) throw IOException("Redirect had no destination")
                    current = FeedUrl.resolve(current, location.orEmpty())
                    return@repeat
                }
                val response =
                    FetchResponse().apply {
                        this.status = status
                        finalUrl = current
                        contentType = connection.contentType.orEmpty()
                        this.etag = connection.getHeaderField("ETag").orEmpty()
                        this.lastModified = connection.getHeaderField("Last-Modified").orEmpty()
                    }
                if (status == HttpURLConnection.HTTP_NOT_MODIFIED) return response
                if (status !in 200..299) throw HttpStatusException(status, current)
                if (connection.contentLengthLong > maxBytes) throw IOException("Response exceeds the size limit")
                val input = connection.inputStream
                val decoded =
                    if (connection.contentEncoding.equals("gzip", ignoreCase = true)) {
                        try {
                            GZIPInputStream(input)
                        } catch (exception: IOException) {
                            input.close()
                            throw exception
                        }
                    } else input
                response.bytes = decoded.use { readLimited(it, maxBytes) }
                return response
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    private fun applyAuthentication(connection: HttpURLConnection, auth: AuthConfig?) {
        if (auth == null || auth.validationError() != null) return
        when (auth.type) {
            AuthConfig.BASIC -> {
                val credentials = "${auth.username}:${auth.secret}".toByteArray(Charsets.UTF_8)
                connection.setRequestProperty(
                    "Authorization",
                    "Basic " + Base64.getEncoder().encodeToString(credentials),
                )
            }
            AuthConfig.BEARER ->
                connection.setRequestProperty("Authorization", "Bearer " + auth.secret)
            AuthConfig.CUSTOM ->
                connection.setRequestProperty(auth.headerName.trim(), auth.secret)
        }
    }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) throw IOException("Response exceeds the size limit")
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    class FetchResponse {
        var status = 0
        var finalUrl = ""
        var contentType = ""
        var etag = ""
        var lastModified = ""
        var bytes = byteArrayOf()
    }

    class HttpStatusException(val status: Int, val url: String) :
        IOException(
            if (status == 401 || status == 403) "Authentication required"
            else "Feed request failed (HTTP $status)"
        )

    companion object {
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 25_000
        private const val FEED_ACCEPT =
            "application/rss+xml, application/atom+xml, application/xml, text/xml, text/html;q=0.7, */*;q=0.3"
        private const val MAX_BYTES = 10 * 1024 * 1024
        private const val MAX_REDIRECTS = 5
        private val REDIRECT_STATUSES = setOf(301, 302, 303, 307, 308)

        @Throws(IOException::class)
        fun normalizeUrl(rawUrl: String?): String = FeedUrl.normalize(rawUrl)
    }
}
