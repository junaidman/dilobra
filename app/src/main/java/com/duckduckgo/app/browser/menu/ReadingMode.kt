package com.duckduckgo.app.browser.menu

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import com.duckduckgo.app.browser.R
import com.duckduckgo.common.ui.view.text.DaxTextView
import org.json.JSONException
import org.json.JSONObject
import com.duckduckgo.browser.ui.R as MenuR

internal object ReadingMode {
    fun show(context: Context, result: String?): Dialog? {
        if (result.isNullOrBlank() || result.length > 1_200_000) return null
        val article = try {
            JSONObject(result)
        } catch (_: JSONException) {
            return null
        }
        val title = (article.opt("title") as? String)?.take(350).orEmpty()
        val body = (article.opt("body") as? String)?.take(190_000)?.takeIf { it.isNotBlank() } ?: return null
        val padding = (22 * context.resources.displayMetrics.density).toInt()
        val articleText = DaxTextView(context).apply {
            setTextIsSelectable(true)
            textSize = 19f
            setLineSpacing(0f, 1.34f)
            typeface = Typeface.SERIF
            text = body
            setPadding(0, padding, 0, padding * 2)
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, 0)
            if (title.isNotBlank()) addView(DaxTextView(context).apply {
                textSize = 25f
                setTypeface(Typeface.SERIF, Typeface.BOLD)
                text = title
            })
            addView(articleText, LinearLayout.LayoutParams(-1, -2))
        }
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(column, ViewGroup.LayoutParams(-1, -2))
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle(MenuR.string.dilobraMenuReader)
            .setView(scroll)
            .setPositiveButton(R.string.readerClose, null)
            .setNeutralButton("A−", null)
            .setNegativeButton("A+", null)
            .show()
        dialog.window?.apply {
            setGravity(Gravity.CENTER)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        var size = 19
        fun zoom(button: Int, change: Int, description: Int) {
            dialog.getButton(button).apply {
                contentDescription = context.getString(description)
                setOnClickListener {
                    size = (size + change).coerceIn(15, 33)
                    articleText.textSize = size.toFloat()
                }
            }
        }
        zoom(AlertDialog.BUTTON_NEUTRAL, -2, R.string.readerSmaller)
        zoom(AlertDialog.BUTTON_NEGATIVE, 2, R.string.readerLarger)
        return dialog
    }
}
