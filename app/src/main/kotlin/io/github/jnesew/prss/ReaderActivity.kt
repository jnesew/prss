package io.github.jnesew.prss

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Toast
import io.github.jnesew.prss.data.FeedRepository
import io.github.jnesew.prss.data.ReaderPreferences
import io.github.jnesew.prss.model.Article
import io.github.jnesew.prss.ui.ReaderMarkup
import io.github.jnesew.prss.ui.ThemeInstaller
import io.github.jnesew.prss.ui.ThemePalette
import io.github.jnesew.prss.ui.Ui
import io.github.jnesew.prss.util.Text
import io.github.jnesew.prss.util.TimeText
import java.util.Locale

class ReaderActivity : Activity() {
    private val repository by lazy { FeedRepository.get(this) }
    private var scrollFraction = 0f
    private lateinit var preferences: ReaderPreferences
    private lateinit var article: Article
    private lateinit var palette: ThemePalette

    override fun onCreate(state: Bundle?) {
        ThemeInstaller.reader(this)
        super.onCreate(state)
        preferences = ReaderPreferences(this)
        palette = ThemePalette.reader(this)
        ThemePalette.applyWindow(this, palette)
        scrollFraction = state?.getFloat("reader_position") ?: 0f
        val id = intent.getLongExtra(EXTRA_ARTICLE_ID, -1)
        repository.submit({
            database.getArticle(id)?.also {
                if (!it.read && sources.shouldMarkReadOnOpen(it.sourceId)) {
                    database.setRead(id, true)
                    it.read = true
                }
            }
        }) { result ->
            if (isDestroyed || isFinishing) return@submit
            val loaded = result.getOrNull()
            if (loaded == null) {
                if (result.isFailure)
                    Toast.makeText(this, "Could not load article", Toast.LENGTH_SHORT).show()
                finish()
            } else {
                article = loaded
                render()
            }
        }
    }

    override fun onSaveInstanceState(state: Bundle) {
        state.putFloat("reader_position", scrollFraction)
        super.onSaveInstanceState(state)
    }

    private fun render() {
        val root = Ui.vertical(this, palette)
        root.addView(readerToolbar())
        val progress =
            ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000
                progressTintList = ColorStateList.valueOf(palette.accent)
                progressBackgroundTintList = ColorStateList.valueOf(palette.divider)
            }
        root.addView(
            progress,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)),
        )
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val articleView =
            Ui.vertical(this, palette).apply {
                setPadding(
                    Ui.dp(this@ReaderActivity, 22),
                    Ui.dp(this@ReaderActivity, 24),
                    Ui.dp(this@ReaderActivity, 22),
                    Ui.dp(this@ReaderActivity, 36),
                )
            }
        articleView.addView(
            Ui.text(this, article.sourceName.uppercase(Locale.getDefault()), 13, palette.accent)
                .apply { setTypeface(Typeface.DEFAULT, Typeface.BOLD) }
        )
        articleView.addView(
            Ui.text(this, article.title, 30, palette.text).apply {
                setTypeface(Typeface.SERIF, Typeface.BOLD)
                setLineSpacing(0f, 1.08f)
                setPadding(0, Ui.dp(this@ReaderActivity, 10), 0, Ui.dp(this@ReaderActivity, 12))
            }
        )
        val byline =
            if (Text.isBlank(article.author)) TimeText.date(article.publishedAt)
            else article.author + "\n" + TimeText.date(article.publishedAt)
        articleView.addView(
            Ui.text(this, byline, 14, palette.secondaryText).apply {
                setPadding(0, 0, 0, Ui.dp(this@ReaderActivity, 20))
            }
        )
        articleView.addView(Ui.divider(this, palette))
        articleView.addView(Ui.space(this, 18))
        val html =
            if (Text.isBlank(article.contentHtml)) article.summaryHtml else article.contentHtml
        val body =
            Ui.text(this, "", preferences.readerTextSize, palette.text).apply {
                setTypeface(Typeface.SERIF, Typeface.NORMAL)
                setLineSpacing(Ui.dp(this@ReaderActivity, 4).toFloat(), 1.25f)
                text = ReaderMarkup.format(html, article.link)
                setLinkTextColor(palette.link)
                movementMethod = LinkMovementMethod.getInstance()
            }
        articleView.addView(body)
        if (ReaderMarkup.webLink(article.link) != null) {
            val original =
                Ui.outlinedButton(this, "Open original", palette).apply {
                    setOnClickListener { openOriginal() }
                }
            articleView.addView(
                original,
                Ui.margins(
                    this,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    0,
                    28,
                    0,
                    0,
                ),
            )
        }
        scroll.addView(articleView)
        val restore = scrollFraction
        scroll.post {
            scroll.scrollTo(0, (maxOf(0, articleView.height - scroll.height) * restore).toInt())
        }
        scroll.setOnScrollChangeListener { _, _, y, _, _ ->
            val range = maxOf(1, articleView.height - scroll.height)
            scrollFraction = (y.toFloat() / range).coerceIn(0f, 1f)
            progress.progress = (scrollFraction * 1000).toInt()
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        Ui.setContentView(this, root)
    }

    private fun readerToolbar(): LinearLayout {
        val bar =
            Ui.horizontal(this).apply {
                setPadding(
                    Ui.dp(this@ReaderActivity, 8),
                    Ui.dp(this@ReaderActivity, 4),
                    Ui.dp(this@ReaderActivity, 8),
                    Ui.dp(this@ReaderActivity, 4),
                )
                minimumHeight = Ui.dp(this@ReaderActivity, 56)
                setBackgroundColor(palette.background)
            }
        val back =
            Ui.actionText(this, "‹", palette).apply {
                textSize = 36f
                contentDescription = "Back"
                setOnClickListener { finish() }
            }
        bar.addView(back, LinearLayout.LayoutParams(Ui.dp(this, 48), ViewGroup.LayoutParams.WRAP_CONTENT))
        bar.addView(
            Ui.text(this, "", 1, palette.text),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        val savedAction =
            Ui.actionText(this, if (article.saved) "★" else "☆", palette).apply {
                textSize = 24f
                contentDescription = if (article.saved) "Unsave article" else "Save article"
            }
        savedAction.setOnClickListener {
            article.saved = !article.saved
            val saved = article.saved
            repository.submit({ database.setSaved(article.id, saved) }) { result ->
                if (!isDestroyed && !isFinishing && result.isFailure)
                    Toast.makeText(this, "Could not update saved article", Toast.LENGTH_SHORT).show()
            }
            savedAction.text = if (article.saved) "★" else "☆"
            savedAction.contentDescription = if (article.saved) "Unsave article" else "Save article"
        }
        bar.addView(savedAction, LinearLayout.LayoutParams(Ui.dp(this, 48), ViewGroup.LayoutParams.WRAP_CONTENT))
        val appearance =
            Ui.actionText(this, "Aa", palette).apply {
                textSize = 18f
                contentDescription = "Reading appearance"
                setOnClickListener { showAppearance() }
            }
        bar.addView(appearance, LinearLayout.LayoutParams(Ui.dp(this, 60), ViewGroup.LayoutParams.WRAP_CONTENT))
        return bar
    }

    private fun showAppearance() {
        val panel =
            Ui.vertical(this, palette).apply {
                setPadding(
                    Ui.dp(this@ReaderActivity, 22),
                    Ui.dp(this@ReaderActivity, 8),
                    Ui.dp(this@ReaderActivity, 22),
                    0,
                )
            }
        val themes = RadioGroup(this)
        val labels = listOf("Match app", "Light", "Sepia", "Dark")
        val values =
            listOf(
                ReaderPreferences.READER_FOLLOW,
                ReaderPreferences.READER_LIGHT,
                ReaderPreferences.READER_SEPIA,
                ReaderPreferences.READER_DARK,
            )
        val choices = mutableMapOf<Int, String>()
        var selectedId = View.NO_ID
        labels.forEachIndexed { index, label ->
            val option =
                RadioButton(this).apply {
                    id = View.generateViewId()
                    text = label
                    textSize = 16f
                    minHeight = Ui.dp(this@ReaderActivity, 48)
                    setTextColor(palette.text)
                }
            choices[option.id] = values[index]
            if (values[index] == preferences.readerTheme) selectedId = option.id
            themes.addView(
                option,
                RadioGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }
        themes.check(selectedId)
        panel.addView(themes)
        val sizeLabel = Ui.text(this, "Text size · ${preferences.readerTextSize}", 15, palette.text)
        panel.addView(sizeLabel)
        val size =
            SeekBar(this).apply {
                max = 16
                progress = preferences.readerTextSize - 14
            }
        size.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    sizeLabel.text = "Text size · ${14 + progress}"
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {}

                override fun onStopTrackingTouch(seekBar: SeekBar) {}
            }
        )
        panel.addView(size)
        val dialog =
            AlertDialog.Builder(this)
                .setTitle("Reading appearance")
                .setView(ScrollView(this).apply { addView(panel) })
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Apply", null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                choices[themes.checkedRadioButtonId]?.let { preferences.readerTheme = it }
                preferences.readerTextSize = 14 + size.progress
                dialog.dismiss()
                recreate()
            }
        }
        dialog.show()
    }

    private fun openOriginal() {
        try {
            val link = ReaderMarkup.webLink(article.link) ?: return
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        } catch (_: RuntimeException) {
            Toast.makeText(this, "No browser can open this link", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val EXTRA_ARTICLE_ID = "article_id"
    }
}
