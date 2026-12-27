package io.github.jnesew.prss.feed

class AuthConfig {
    var type: String = NONE
    var username: String = ""
    var secret: String = ""
    var headerName: String = ""

    fun copy() =
        AuthConfig().also {
            it.type = type
            it.username = username
            it.secret = secret
            it.headerName = headerName
        }

    fun validationError(): String? = when {
        type == NONE -> null
        type !in setOf(BASIC, BEARER, CUSTOM) -> "Choose an authentication method"
        type == BASIC && ':' in username -> "Enter a valid username"
        type == CUSTOM && !headerName.trim().matches(HEADER_NAME) -> "Enter a valid header name"
        type == BASIC && username.isEmpty() && secret.isEmpty() -> "Enter a username or password"
        type != BASIC && secret.isBlank() -> "Enter a password, token, or header value"
        type != BASIC && secret.any { it == '\r' || it == '\n' } -> "Enter a single-line value"
        else -> null
    }

    companion object {
        private val HEADER_NAME = Regex("[A-Za-z0-9-]{1,64}")

        const val NONE = "none"
        const val BASIC = "basic"
        const val BEARER = "bearer"
        const val CUSTOM = "custom"
    }
}
