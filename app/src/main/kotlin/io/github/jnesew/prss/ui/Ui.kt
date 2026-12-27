package io.github.jnesew.prss.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import android.widget.Switch
import io.github.jnesew.prss.util.Text
import java.util.Locale
import kotlin.math.roundToInt

object Ui {
    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()

    fun vertical(context: Context, palette: ThemePalette) =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.background)
        }

    fun horizontal(context: Context) =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

    fun setContentView(activity: Activity, content: View) {
        val left = content.paddingLeft
        val top = content.paddingTop
        val right = content.paddingRight
        val bottom = content.paddingBottom
        content.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val intrusions = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
                )
                view.setPadding(left + intrusions.left, top + intrusions.top, right + intrusions.right,
                    bottom + intrusions.bottom)
            } else {
                view.setPadding(left + insets.systemWindowInsetLeft, top + insets.systemWindowInsetTop,
                    right + insets.systemWindowInsetRight, bottom + insets.systemWindowInsetBottom)
            }
            insets
        }
        activity.setContentView(content)
        content.requestApplyInsets()
    }

    fun text(context: Context, value: String?, sp: Int, color: Int): TextView =
        text(context, value, sp.toFloat(), color)

    fun text(context: Context, value: String?, sp: Float, color: Int) =
        TextView(context).apply {
            text = value
            textSize = sp
            setTextColor(color)
            setLineSpacing(0f, 1.12f)
        }

    fun title(context: Context, value: String, palette: ThemePalette) =
        text(context, value, 22, palette.text).apply {
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 2
        }

    fun topBar(
        activity: Activity,
        palette: ThemePalette,
        title: String,
        back: Boolean,
        action: String?,
        onAction: Runnable?,
    ): LinearLayout =
        topBar(activity, palette, title, back, Runnable { activity.finish() }, action, onAction)

    fun topBar(
        activity: Activity,
        palette: ThemePalette,
        title: String,
        back: Boolean,
        onBack: Runnable,
        action: String?,
        onAction: Runnable?,
    ): LinearLayout {
        val bar =
            horizontal(activity).apply {
                setPadding(dp(activity, 12), dp(activity, 6), dp(activity, 10), dp(activity, 6))
                minimumHeight = dp(activity, 58)
                setBackgroundColor(palette.background)
            }
        if (back) {
            val backView =
                actionText(activity, "‹", palette).apply {
                    textSize = 36f
                    contentDescription = "Back"
                    setOnClickListener { onBack.run() }
                }
            bar.addView(backView, LinearLayout.LayoutParams(dp(activity, 48), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val heading = title(activity, title, palette).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(heading, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (!Text.isBlank(action)) {
            val actionView =
                actionText(activity, action.orEmpty(), palette).apply {
                    setOnClickListener { onAction?.run() }
                }
            bar.addView(
                actionView,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }
        return bar
    }

    fun actionText(context: Context, label: String, palette: ThemePalette) =
        text(context, label, 15, palette.accent).apply {
            gravity = Gravity.CENTER
            setPadding(dp(context, 10), 0, dp(context, 10), 0)
            minWidth = dp(context, 48)
            minHeight = dp(context, 48)
            isClickable = true
            isFocusable = true
        }

    fun primaryButton(context: Context, label: String, palette: ThemePalette) =
        text(context, label, 16, palette.onAccent).apply {
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            minHeight = dp(context, 52)
            setPadding(dp(context, 18), dp(context, 12), dp(context, 18), dp(context, 12))
            background = rounded(palette.accent, 10, context)
            isClickable = true
            isFocusable = true
        }

    fun outlinedButton(context: Context, label: String, palette: ThemePalette) =
        text(context, label, 16, palette.accent).apply {
            gravity = Gravity.CENTER
            minHeight = dp(context, 50)
            setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10))
            background =
                rounded(palette.surface, 10, context).apply {
                    setStroke(dp(context, 1), palette.accent)
                }
            isClickable = true
            isFocusable = true
        }

    fun rounded(color: Int, radiusDp: Int, context: Context) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(context, radiusDp).toFloat()
        }

    fun divider(context: Context, palette: ThemePalette) =
        View(context).apply {
            setBackgroundColor(palette.divider)
            layoutParams =
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    maxOf(1, dp(context, 1)),
                )
        }

    fun sectionLabel(context: Context, label: String, palette: ThemePalette) =
        text(context, label.uppercase(Locale.getDefault()), 12, palette.secondaryText).apply {
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
            setPadding(dp(context, 18), dp(context, 22), dp(context, 18), dp(context, 8))
        }

    fun card(context: Context, palette: ThemePalette) =
        vertical(context, palette).apply {
            background = rounded(palette.surface, 12, context)
            setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14))
        }

    fun labelValue(context: Context, label: String, value: String?, palette: ThemePalette) =
        vertical(context, palette).apply {
            setBackgroundColor(Color.TRANSPARENT)
            minimumHeight = dp(context, 48)
            setPadding(dp(context, 16), dp(context, 13), dp(context, 16), dp(context, 13))
            addView(text(context, label, 16, palette.text))
            if (!Text.isBlank(value))
                addView(
                    text(context, value, 14, palette.secondaryText)
                )
        }

    fun editField(context: Context, palette: ThemePalette, label: String, value: String, type: Int) =
        EditText(context).apply {
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            hint = label
            setHintTextColor(palette.secondaryText)
            setTextColor(palette.text)
            setText(value)
            textSize = 16f
            setSingleLine()
            inputType = type
            if (type and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_PASSWORD)
                transformationMethod = PasswordTransformationMethod.getInstance()
            minHeight = dp(context, 56)
            setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10))
            background = rounded(palette.surface, 8, context)
        }

    fun selectionRow(
        context: Context,
        palette: ThemePalette,
        label: String,
        options: List<String>,
        selection: Int,
        selected: (Int) -> Unit,
    ): LinearLayout {
        var current = selection.coerceIn(options.indices)
        return labelValue(context, label, options[current], palette).apply {
            minimumHeight = dp(context, 48)
            isFocusable = true
            setBackgroundColor(palette.surface)
            setOnClickListener {
                AlertDialog.Builder(context)
                    .setTitle(label)
                    .setSingleChoiceItems(options.toTypedArray(), current) { dialog, index ->
                        current = index
                        (getChildAt(1) as TextView).text = options[index]
                        dialog.dismiss()
                        selected(index)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
    }

    fun switchRow(
        context: Context,
        palette: ThemePalette,
        label: String,
        checked: Boolean,
        changed: (Boolean) -> Unit,
    ) = Switch(context).apply {
        text = label
        textSize = 16f
        setTextColor(palette.text)
        isChecked = checked
        minHeight = dp(context, 56)
        minWidth = dp(context, 48)
        switchPadding = dp(context, 12)
        setPadding(dp(context, 16), dp(context, 8), dp(context, 14), dp(context, 8))
        setBackgroundColor(palette.surface)
        setOnCheckedChangeListener { _, value -> changed(value) }
    }

    fun space(context: Context, heightDp: Int) =
        Space(context).apply { layoutParams = LinearLayout.LayoutParams(1, dp(context, heightDp)) }

    fun margins(
        context: Context,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) =
        LinearLayout.LayoutParams(width, height).apply {
            setMargins(dp(context, left), dp(context, top), dp(context, right), dp(context, bottom))
        }
}
