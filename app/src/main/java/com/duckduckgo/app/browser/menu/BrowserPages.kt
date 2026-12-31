package com.duckduckgo.app.browser.menu

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.updatePadding
import com.duckduckgo.app.browser.R
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.mobile.android.R as CommonR

/** Keeps the article and form drafts in the current tab, outside intents and saved state. */
internal class BrowserPages(private val host: ViewGroup, private val onOpen: (Boolean) -> Unit = {}) {
    private val context = host.context
    private val stack = mutableListOf<View>()
    private val accessibility = mutableMapOf<View, Int>()
    val open get() = stack.isNotEmpty()
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    fun text(label: CharSequence, size: Int = 16, accent: Boolean = false) = DaxTextView(context).apply {
        text = label
        textSize = size.toFloat()
        if (accent) setTextColor(context.getColorFromAttr(CommonR.attr.daxColorAccentBlue))
    }

    fun action(label: CharSequence, click: () -> Unit) = text(label, 16, true).apply {
        setPadding(dp(16), 0, dp(16), 0)
        minimumHeight = dp(48)
        gravity = Gravity.CENTER
        setBackgroundResource(CommonR.drawable.selectable_item_rounded_corner_background)
        setOnClickListener { click() }
    }

    fun column() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(32))
    }

    fun show(title: Int, content: View, vararg actions: View, scroll: Boolean = true) {
        if (!open) onOpen(true)
        if (!open) host.children.forEach {
            accessibility[it] = it.importantForAccessibility
            it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        stack.lastOrNull()?.visibility = View.GONE
        val heading = context.getString(title)
        val bar = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setBackgroundColor(context.getColorFromAttr(CommonR.attr.daxColorSurface))
            addView(ImageView(context).apply {
                setImageResource(CommonR.drawable.ic_arrow_left_24)
                setColorFilter(context.getColorFromAttr(CommonR.attr.daxColorPrimaryIcon))
                setPadding(dp(12), dp(12), dp(12), dp(12))
                contentDescription = context.getString(R.string.dilobraPageBack)
                setBackgroundResource(CommonR.drawable.selectable_item_rounded_corner_background)
                setOnClickListener { back() }
            }, dp(48), dp(48))
            addView(text(heading, 19).apply {
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(dp(4), dp(8), dp(4), dp(8))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            actions.forEach { addView(it) }
        }
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            elevation = dp(36).toFloat()
            isClickable = true
            isFocusableInTouchMode = true
            setBackgroundColor(context.getColorFromAttr(CommonR.attr.daxColorBackground))
            addView(bar, -1, -2)
            val body = if (!scroll) content else ScrollView(context).apply {
                isFillViewport = true
                addView(content, -1, -2)
            }
            addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
            ViewCompat.setAccessibilityPaneTitle(this, heading)
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                val status = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
                val offset = IntArray(2)
                host.getLocationInWindow(offset)
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
                val bottom = host.rootView.height - offset[1] - host.height
                view.updatePadding(
                    left = bars.left,
                    top = (status - offset[1]).coerceAtLeast(0),
                    right = bars.right,
                    bottom = (bars.bottom - bottom).coerceIn(0, bars.bottom),
                )
                insets
            }
        }
        stack.add(page)
        host.addView(page, -1, -1)
        page.requestFocus()
        ViewCompat.requestApplyInsets(page)
    }

    fun back(): Boolean {
        val page = stack.removeLastOrNull() ?: return false
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(page.windowToken, 0)
        host.removeView(page)
        stack.lastOrNull()?.visibility = View.VISIBLE
        if (!open) {
            accessibility.forEach { (view, state) -> view.importantForAccessibility = state }
            accessibility.clear()
            onOpen(false)
        }
        return true
    }

    fun close() {
        while (open) back()
    }
}
