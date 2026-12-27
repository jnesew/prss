package io.github.jnesew.prss

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import android.widget.ScrollView
import io.github.jnesew.prss.data.FeedRepository
import io.github.jnesew.prss.ui.ThemeInstaller
import io.github.jnesew.prss.ui.ThemePalette
import io.github.jnesew.prss.ui.Ui

class LicensesActivity : Activity() {
    private lateinit var palette: ThemePalette
    private lateinit var content: LinearLayout
    private var selected = -1
    private var components = emptyList<Notice>()

    private data class Notice(val coordinate: String, val name: String, val license: String, val notice: String)

    override fun onCreate(state: Bundle?) {
        ThemeInstaller.app(this)
        super.onCreate(state)
        selected = state?.getInt("notice", -1) ?: -1
        palette = ThemePalette.app(this)
        ThemePalette.applyWindow(this, palette)
        render()
        FeedRepository.get(this).submit({ asset("components.txt").lineSequence().filter(String::isNotBlank)
            .map { line ->
                val (coordinate, name, license, notice) = line.split('|')
                Notice(coordinate, name, license, notice)
            }.toList() }) { result ->
            if (isDestroyed || isFinishing) return@submit
            result.onSuccess {
                components = it
                render()
            }.onFailure { content.addView(Ui.title(this, "Could not load licenses", palette)) }
        }
    }

    override fun onSaveInstanceState(state: Bundle) {
        state.putInt("notice", selected)
        super.onSaveInstanceState(state)
    }

    private fun render() {
        val component = components.getOrNull(selected)
        val root = Ui.vertical(this, palette)
        root.addView(Ui.topBar(this, palette, component?.name ?: "Open source licenses", true, Runnable {
            if (selected >= 0) {
                selected = -1
                render()
            } else finish()
        }, null, null))
        val panel = Ui.vertical(this, palette).apply {
            setPadding(Ui.dp(this@LicensesActivity, 12), 0, Ui.dp(this@LicensesActivity, 12), Ui.dp(this@LicensesActivity, 20))
        }
        content = panel
        root.addView(ScrollView(this).apply { addView(panel) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        Ui.setContentView(this, root)
        if (component == null) {
            components.forEachIndexed { index, notice ->
                panel.addView(Ui.labelValue(this, notice.name,
                    notice.coordinate.substringAfterLast(':') + " · Apache License 2.0", palette).apply {
                    isFocusable = true
                    setOnClickListener {
                        selected = index
                        render()
                    }
                })
            }
        } else {
            val entry = selected
            FeedRepository.get(this).submit({ asset(component.notice) + "\n\n" + asset(component.license) }) { result ->
                if (isDestroyed || isFinishing || selected != entry || content !== panel) return@submit
                panel.addView(Ui.text(this, result.getOrDefault("Could not load this license"), 15, palette.text)
                    .apply { setTextIsSelectable(true) })
            }
        }
    }

    private fun asset(name: String): String =
        assets.open("licenses/$name").bufferedReader().use { it.readText() }
}
