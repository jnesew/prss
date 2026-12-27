package io.github.jnesew.prss.util

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

object UrlRedactor {
    fun redact(raw: String?): String {
        if (Text.isBlank(raw)) return ""
        val value = raw.orEmpty()
        return try {
            val uri = URI(value)
            buildString {
                uri.scheme?.let { append(it).append("://") }
                uri.host?.let { append(it) }
                if (uri.port >= 0) append(':').append(uri.port)
                uri.rawPath?.let { path ->
                    append(
                        path.split('/').joinToString("/") {
                            if (looksLikeSecretSegment(it)) obscure(it) else it
                        }
                    )
                }
                uri.rawQuery
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { query ->
                        append('?')
                            .append(
                                query.split('&').joinToString("&") { pair ->
                                    val equals = pair.indexOf('=')
                                    if (equals < 0) pair
                                    else {
                                        val key = pair.substring(0, equals)
                                        val entry = pair.substring(equals + 1)
                                        key +
                                            "=" +
                                            if (isSecretKey(key.lowercase(Locale.ROOT)))
                                                obscure(entry)
                                            else entry
                                    }
                                }
                            )
                    }
            }
        } catch (_: URISyntaxException) {
            if (value.length <= 48) value else value.take(40) + "…"
        }
    }

    fun looksSensitive(raw: String?): Boolean {
        if (raw == null) return false
        return try {
            val uri = URI(raw)
            uri.userInfo != null ||
                uri.rawQuery?.split('&')?.any {
                    isSecretKey(it.substringBefore('=').lowercase(Locale.ROOT))
                } == true ||
                uri.path?.split('/')?.any(::looksLikeSecretSegment) == true
        } catch (_: URISyntaxException) {
            false
        }
    }

    private fun looksLikeSecretSegment(segment: String): Boolean =
        segment.length >= 16 &&
            ((segment.any(Char::isLetter) && segment.any(Char::isDigit)) || segment.length >= 28)

    private fun isSecretKey(key: String): Boolean =
        listOf("token", "key", "secret", "auth", "signature", "password").any(key::contains) ||
            key == "code"

    private fun obscure(value: String): String =
        "••••" + if (value.length <= 4) "" else value.takeLast(4)
}
