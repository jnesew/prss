package io.github.jnesew.prss

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import io.github.jnesew.prss.ui.AddFeedState
import io.github.jnesew.prss.ui.AddFeedState.Step
import io.github.jnesew.prss.ui.AddFeedView
import io.github.jnesew.prss.ui.ThemeInstaller
import io.github.jnesew.prss.ui.ThemePalette

class AddFeedActivity : Activity() {
    private lateinit var screen: AddFeedState
    private lateinit var wizard: AddFeedView
    private var back: OnBackInvokedCallback? = null
    private var backRegistered = false

    override fun onCreate(state: Bundle?) {
        ThemeInstaller.app(this)
        super.onCreate(state)
        screen = lastNonConfigurationInstance as? AddFeedState ?: AddFeedState(this)
        val palette = ThemePalette.app(this)
        ThemePalette.applyWindow(this, palette)
        wizard = AddFeedView(this, screen, palette, {
            if (screen.step == Step.URL) finish() else backToUrl()
        }, ::chooseOpml)
        if (Build.VERSION.SDK_INT >= 33) back = OnBackInvokedCallback { backToUrl() }
    }

    override fun onStart() {
        super.onStart()
        screen.changed = ::render
        render()
    }

    override fun onStop() {
        wizard.capture()
        screen.changed = null
        super.onStop()
    }

    override fun onRetainNonConfigurationInstance(): Any = screen

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 33 && backRegistered)
            back?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        super.onDestroy()
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (Build.VERSION.SDK_INT < 33 && keyCode == KeyEvent.KEYCODE_BACK && screen.step != Step.URL) {
            backToUrl()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun backToUrl() {
        // A discovery can be abandoned. A feed save already submitted will complete once.
        if (screen.step == Step.CONFIRM && screen.pending) return
        wizard.capture()
        screen.show(Step.URL)
    }

    private fun render() {
        if (isFinishing || isDestroyed) return
        if (screen.done) {
            Toast.makeText(this, screen.message, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val backToStep = screen.step != Step.URL
        if (Build.VERSION.SDK_INT >= 33 && backRegistered != backToStep) back?.let {
            if (backToStep) onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, it
            ) else onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it)
            backRegistered = backToStep
        }
        wizard.render()
    }

    private fun chooseOpml() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("text/*"), IMPORT_OPML)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == IMPORT_OPML && resultCode == RESULT_OK)
            data?.data?.let { screen.import(it) }
    }

    companion object {
        private const val IMPORT_OPML = 5101
    }
}
