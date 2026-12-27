package io.github.jnesew.prss.ui

import android.content.Context
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import io.github.jnesew.prss.feed.AuthConfig

internal class AuthenticationDraft(
    initial: AuthConfig = AuthConfig(),
    val canRemove: Boolean = false,
) {
    private val saved = if (canRemove) initial.copy() else AuthConfig()
    private val values = mutableMapOf(initial.type to initial.copy().apply {
        if (canRemove) secret = ""
    })
    var type = initial.type
    val current: AuthConfig get() = values.getOrPut(type) { AuthConfig().apply { type = this@AuthenticationDraft.type } }
    val hasSavedSecret: Boolean get() = canRemove && type == saved.type && saved.secret.isNotEmpty()

    fun build(): AuthConfig {
        if (type == AuthConfig.NONE) return AuthConfig()
        return current.copy().apply {
            if (secret.isEmpty() && hasSavedSecret) secret = saved.secret
        }
    }

    companion object {
        fun label(type: String): String = when (type) {
            AuthConfig.BASIC -> "Username & password"
            AuthConfig.BEARER -> "Bearer token"
            AuthConfig.CUSTOM -> "Custom header"
            else -> "None"
        }
    }
}

internal class AuthenticationForm(
    private val context: Context,
    private val palette: ThemePalette,
    private val draft: AuthenticationDraft,
) {
    private val fields = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    val view = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var username: EditText? = null
    private var header: EditText? = null
    private var secret: EditText? = null

    init {
        val options = buildList {
            if (draft.canRemove) add(AuthConfig.NONE)
            addAll(listOf(AuthConfig.BASIC, AuthConfig.BEARER, AuthConfig.CUSTOM))
        }
        view.addView(Ui.selectionRow(context, palette, "Method", options.map(AuthenticationDraft::label),
            options.indexOf(draft.type)) { index ->
            capture()
            draft.type = options[index]
            renderFields()
        })
        view.addView(fields)
        renderFields()
    }

    fun capture() {
        username?.let { draft.current.username = it.text.toString() }
        header?.let { draft.current.headerName = it.text.toString().trim() }
        secret?.let { draft.current.secret = it.text.toString() }
    }

    fun validated(): AuthConfig? {
        capture()
        val candidate = draft.build()
        val error = candidate.validationError() ?: return candidate
        (username?.takeIf { ':' in candidate.username }
            ?: header?.takeIf { candidate.headerName.isBlank() || !candidate.headerName.matches(Regex("[A-Za-z0-9-]{1,64}")) }
            ?: secret)?.apply {
            this.error = error
            requestFocus()
        }
        return null
    }

    private fun renderFields() {
        fields.removeAllViews()
        val value = draft.current
        username = if (draft.type == AuthConfig.BASIC)
            field("Username", value.username, false) else null
        header = if (draft.type == AuthConfig.CUSTOM)
            field("Header name", value.headerName, false) else null
        val secretLabel = when (draft.type) {
            AuthConfig.BASIC -> "Password"
            AuthConfig.CUSTOM -> "Header value"
            else -> "Bearer token"
        }
        secret = if (draft.type == AuthConfig.NONE) null else field(secretLabel, value.secret, true)
        listOfNotNull(username, header, secret).forEach { fields.addView(it) }
        if (draft.hasSavedSecret) fields.addView(Ui.text(context, "Leave blank to keep the saved value.",
            13, palette.secondaryText).apply {
            setPadding(Ui.dp(context, 14), 0, Ui.dp(context, 14), Ui.dp(context, 8))
        })
    }

    private fun field(label: String, value: String, hidden: Boolean) =
        Ui.editField(context, palette, label, value, InputType.TYPE_CLASS_TEXT or
            if (hidden) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        )
}
