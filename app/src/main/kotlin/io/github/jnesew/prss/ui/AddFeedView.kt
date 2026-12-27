package io.github.jnesew.prss.ui

import android.app.Activity
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import io.github.jnesew.prss.feed.AuthConfig
import io.github.jnesew.prss.ui.AddFeedState.Step
import io.github.jnesew.prss.util.UrlRedactor

internal class AddFeedView(
    private val activity: Activity,
    private val screen: AddFeedState,
    private val palette: ThemePalette,
    private val goBack: () -> Unit,
    private val importOpml: () -> Unit,
) {
    private var url: EditText? = null
    private var auth: AuthenticationForm? = null
    private var name: EditText? = null
    private var offline: Switch? = null
    private var thumbnails: Switch? = null
    private var scroll: ScrollView? = null

    fun capture() {
        url?.let { screen.updateUrl(it.text.toString().trim()) }
        auth?.capture()
        name?.let { screen.name = it.text.toString() }
        offline?.let { screen.offline = it.isChecked }
        thumbnails?.let { screen.thumbnails = it.isChecked }
        scroll?.let { screen.scroll = it.scrollY }
    }

    fun render() {
        url = null
        auth = null
        name = null
        offline = null
        thumbnails = null
        val title = when (screen.step) {
            Step.URL -> "Add feed"
            Step.AUTHENTICATION -> "Feed access"
            Step.CONFIRM -> "Confirm feed"
        }
        val root = Ui.vertical(activity, palette)
        root.addView(Ui.topBar(activity, palette, title, true, Runnable { goBack() }, null, null))
        val content = Ui.vertical(activity, palette).apply {
            setPadding(Ui.dp(activity, 16), Ui.dp(activity, 8),
                Ui.dp(activity, 16), Ui.dp(activity, 24))
        }
        if (screen.message.isNotBlank()) {
            content.addView(Ui.text(activity, screen.message, 14, palette.danger))
            content.addView(Ui.space(activity, 10))
        }
        when (screen.step) {
            Step.URL -> showUrl(content)
            Step.AUTHENTICATION -> showAuthentication(content)
            Step.CONFIRM -> showConfirmation(content)
        }
        val form = ScrollView(activity).apply {
            isFillViewport = true
            addView(content)
        }
        scroll = form
        root.addView(form, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        Ui.setContentView(activity, root)
        val position = screen.scroll
        form.post { form.scrollTo(0, position) }
    }

    private fun showUrl(content: LinearLayout) {
        content.addView(Ui.text(activity, "Website or RSS/Atom URL", 14, palette.text))
        url = Ui.editField(activity, palette, "URL", screen.url,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI).also { content.addView(it) }
        addButton(content, "Find feed", "Checking…") {
            capture()
            screen.discover(null)
        }
        content.addView(Ui.labelValue(activity, "Authentication", null, palette).apply {
            isFocusable = true
            isEnabled = !screen.pending
            setOnClickListener {
                capture()
                screen.show(Step.AUTHENTICATION)
            }
        })
        content.addView(Ui.actionText(activity, "Import OPML", palette).apply {
            isEnabled = !screen.pending
            setOnClickListener {
                importOpml()
            }
        })
    }

    private fun showAuthentication(content: LinearLayout) {
        val form = AuthenticationForm(activity, palette, screen.draft)
        auth = form
        content.addView(form.view)
        addButton(content, "Test connection", "Checking…") {
            capture()
            form.validated()?.let { screen.discover(it) }
        }
    }

    private fun showConfirmation(content: LinearLayout) {
        val result = screen.result ?: return
        content.addView(Ui.card(activity, palette).apply {
            addView(Ui.title(activity, result.document.title, palette))
            val authenticated = result.auth.type != AuthConfig.NONE || UrlRedactor.looksSensitive(result.feedUrl)
            addView(Ui.text(activity, if (authenticated) "Connected · Authenticated" else "Connected",
                14, palette.accent))
            addView(Ui.text(activity, UrlRedactor.redact(result.feedUrl), 13, palette.secondaryText))
        })
        content.addView(Ui.space(activity, 10))
        name = Ui.editField(activity, palette, "Name", screen.name, InputType.TYPE_CLASS_TEXT).also { content.addView(it) }
        offline = Ui.switchRow(activity, palette, "Keep articles offline", screen.offline) { screen.offline = it }
            .also { content.addView(it) }
        thumbnails = Ui.switchRow(activity, palette, "Show thumbnails", screen.thumbnails) { screen.thumbnails = it }
            .also { content.addView(it) }
        addButton(content, "Add feed", "Saving…") {
            capture()
            screen.save()
        }
    }

    private fun addButton(content: LinearLayout, label: String, busy: String, action: () -> Unit) {
        content.addView(Ui.space(activity, 10))
        content.addView(Ui.primaryButton(activity, if (screen.pending) busy else label, palette).apply {
            isEnabled = !screen.pending
            setOnClickListener { action() }
        })
    }

}
