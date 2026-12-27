package io.github.jnesew.prss.feed

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class FeedDiscoveryTest {
    @Test
    fun authenticationStaysWithTheInputOriginAcrossDiscoveryAndRedirects() {
        val local = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val other = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val localUrl = "http://127.0.0.1:${local.address.port}"
        val otherUrl = "http://127.0.0.1:${other.address.port}"
        val localHeader = AtomicReference<String?>()
        val otherHeader = AtomicReference<String?>()
        val header = AtomicReference("Authorization")
        val feed = "<rss><channel><title>Fixture</title></channel></rss>"
        val linkedPage = """<link rel="alternate" type="application/rss+xml" href="/feed">"""
        fun serve(server: HttpServer, path: String, content: String, seen: AtomicReference<String?>) {
            server.createContext(path) { exchange ->
                seen.set(exchange.requestHeaders.getFirst(header.get()))
                val bytes = content.toByteArray()
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
        }
        fun redirect(server: HttpServer, path: String, destination: String) {
            server.createContext(path) { exchange ->
                exchange.responseHeaders.set("Location", destination)
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
        }
        serve(local, "/page", linkedPage, localHeader)
        serve(local, "/feed", feed, localHeader)
        serve(other, "/page", linkedPage, otherHeader)
        serve(other, "/feed", feed, otherHeader)
        redirect(local, "/cross", "$otherUrl/page")
        redirect(local, "/out", "$otherUrl/feed")
        redirect(local, "/chain", "$otherUrl/return")
        redirect(other, "/return", "$localUrl/feed")
        local.start()
        other.start()
        try {
            for ((type, expected) in listOf(
                AuthConfig.BASIC to "Basic Zml4dHVyZTpzeW50aGV0aWM=",
                AuthConfig.BEARER to "Bearer synthetic",
                AuthConfig.CUSTOM to "synthetic",
            )) {
                val auth = AuthConfig().apply {
                    this.type = type
                    username = "fixture"
                    secret = "synthetic"
                    headerName = "X-Fixture"
                }
                header.set(if (type == AuthConfig.CUSTOM) auth.headerName else "Authorization")
                for (path in listOf("feed", "page", "chain")) {
                    localHeader.set(null)
                    val result = FeedDiscovery().discover("$localUrl/$path", auth)
                    assertEquals(expected, localHeader.get())
                    assertEquals(type, result.auth.type)
                    assertEquals(auth.secret, result.auth.secret)
                }
                for (path in listOf("cross", "out")) {
                    otherHeader.set("unset")
                    val result = FeedDiscovery().discover("$localUrl/$path", auth)
                    assertNull(otherHeader.get())
                    assertEquals(AuthConfig.NONE, result.auth.type)
                    assertEquals("", result.auth.secret)
                }
            }
        } finally {
            local.stop(0)
            other.stop(0)
        }
    }

    @Test
    fun crossOriginCredentialsAndConditionalHeadersAreDiscarded() {
        val destination = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val origin = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val authorization = AtomicReference<String?>()
        val etag = AtomicReference<String?>()
        val feed =
            ("<rss><channel><title>Redirected feed</title>" +
                    "<item><guid>one</guid><title>Story</title></item></channel></rss>")
                .toByteArray()
        destination.createContext("/rss") { exchange ->
            authorization.set(exchange.requestHeaders.getFirst("Authorization"))
            etag.set(exchange.requestHeaders.getFirst("If-None-Match"))
            exchange.sendResponseHeaders(200, feed.size.toLong())
            exchange.responseBody.write(feed)
            exchange.close()
        }
        origin.createContext("/feed") { exchange ->
            exchange.responseHeaders.add(
                "Location",
                "http://127.0.0.1:${destination.address.port}/rss",
            )
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        destination.start()
        origin.start()
        try {
            val auth =
                AuthConfig().apply {
                    type = AuthConfig.BASIC
                    username = "reader"
                    secret = "secret"
                }
            val input = "http://127.0.0.1:${origin.address.port}/feed"
            assertEquals(200, NetworkClient().get(input, auth, "\"private-etag\"", "").status)
            assertNull(authorization.get(), "Credentials crossed origins")
            assertNull(etag.get(), "Conditional request metadata crossed origins")
            val result = FeedDiscovery().discover(input, auth)
            assertEquals("Redirected feed", result.document.title)
            assertNull(authorization.get(), "Credentials crossed origins during discovery")
            assertEquals(
                AuthConfig.NONE,
                result.auth.type,
                "Cross-origin credentials must not be persisted",
            )
        } finally {
            origin.stop(0)
            destination.stop(0)
        }
    }

    @Test
    fun protectedDiscoveredFeedSurfacesAuthentication() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val page =
            "<html><head><link rel=\"alternate\" type=\"application/rss+xml\" href=\"/private\"></head></html>"
                .toByteArray()
        server.createContext("/") { exchange ->
            exchange.sendResponseHeaders(200, page.size.toLong())
            exchange.responseBody.write(page)
            exchange.close()
        }
        server.createContext("/private") { exchange ->
            exchange.sendResponseHeaders(401, -1)
            exchange.close()
        }
        server.start()
        try {
            val failure =
                assertThrows(NetworkClient.HttpStatusException::class.java) {
                    FeedDiscovery()
                        .discover("http://127.0.0.1:${server.address.port}/", AuthConfig())
                }
            assertEquals(401, failure.status)
        } finally {
            server.stop(0)
        }
    }
}
