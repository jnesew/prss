package io.github.jnesew.prss.feed

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.Base64
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class NetworkClientTest {
    private lateinit var server: HttpServer
    private lateinit var root: String
    private val feed = "<rss><channel><title>Test</title></channel></rss>".toByteArray()
    private val basic =
        AuthConfig().apply {
            type = AuthConfig.BASIC
            username = "reader"
            secret = "secret"
        }

    @BeforeEach
    fun startServer() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val expectedBasic =
            "Basic " + Base64.getEncoder().encodeToString("reader:secret".toByteArray())
        server.createContext("/feed") { exchange ->
            when {
                exchange.requestHeaders.getFirst("Authorization") != expectedBasic ->
                    exchange.sendResponseHeaders(401, -1)
                exchange.requestHeaders.getFirst("If-None-Match") == "\"v1\"" ->
                    exchange.sendResponseHeaders(304, -1)
                else -> {
                    exchange.responseHeaders.add("Content-Type", "application/rss+xml")
                    exchange.responseHeaders.add("ETag", "\"v1\"")
                    exchange.sendResponseHeaders(200, feed.size.toLong())
                    exchange.responseBody.write(feed)
                }
            }
            exchange.close()
        }
        server.createContext("/redirect") { exchange ->
            exchange.responseHeaders.add("Location", "/feed")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/custom") { exchange ->
            if (exchange.requestHeaders.getFirst("X-Feed-Key") != "abc-123") {
                exchange.sendResponseHeaders(403, -1)
            } else {
                exchange.sendResponseHeaders(200, feed.size.toLong())
                exchange.responseBody.write(feed)
            }
            exchange.close()
        }
        server.createContext("/unsafe-redirect") { exchange ->
            exchange.responseHeaders.add("Location", "http://example.com/rss")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.start()
        root = "http://127.0.0.1:${server.address.port}"
    }

    @AfterEach fun stopServer() = server.stop(0)

    @Test
    fun followsSameOriginRedirectWithBasicAuthentication() {
        val response = NetworkClient().get("$root/redirect", basic, "", "")
        assertEquals(200, response.status)
        assertTrue(response.bytes.toString(Charsets.UTF_8).contains("<rss>"))
        assertEquals("\"v1\"", response.etag)
    }

    @Test
    fun conditionalRequestReturnsNotModifiedWithoutBody() {
        val response = NetworkClient().get("$root/feed", basic, "\"v1\"", "")
        assertEquals(304, response.status)
        assertEquals(0, response.bytes.size)
    }

    @Test
    fun sendsCustomAuthenticationHeader() {
        val custom =
            AuthConfig().apply {
                type = AuthConfig.CUSTOM
                headerName = "X-Feed-Key"
                secret = "abc-123"
            }
        assertEquals(200, NetworkClient().get("$root/custom", custom, "", "").status)
    }

    @Test
    fun surfacesAuthenticationFailure() {
        val failure =
            assertThrows(NetworkClient.HttpStatusException::class.java) {
                NetworkClient().get("$root/feed", AuthConfig(), "", "")
            }
        assertEquals(401, failure.status)
    }

    @Test
    fun rejectsNonLoopbackCleartextUrls() {
        assertThrows(java.io.IOException::class.java) {
            NetworkClient.normalizeUrl("http://example.com/rss")
        }
    }

    @Test
    fun rejectsRedirectsToNonLoopbackCleartextUrlsBeforeRequestingThem() {
        val failure =
            assertThrows(java.io.IOException::class.java) {
                NetworkClient().get("$root/unsafe-redirect", basic, "", "")
            }
        assertEquals("Use an HTTPS feed or website URL", failure.message)
    }
    @Test
    fun imageTransportLimitsChunkedResponsesAndSendsNoFeedCredentials() {
        server.createContext("/image") { exchange ->
            check(exchange.requestHeaders.getFirst("Authorization") == null)
            check(exchange.requestHeaders.getFirst("If-None-Match") == null)
            exchange.sendResponseHeaders(200, 0)
            exchange.responseBody.use { it.write(ByteArray(4096)) }
        }
        val client = NetworkClient()
        assertEquals(4096, client.getImage("$root/image", 4096).size)
        assertThrows(java.io.IOException::class.java) { client.getImage("$root/image", 4095) }
        assertThrows(java.io.IOException::class.java) { client.getImage("$root/unsafe-redirect", 4096) }
    }
}
