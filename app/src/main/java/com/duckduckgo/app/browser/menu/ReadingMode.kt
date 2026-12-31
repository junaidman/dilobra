package com.duckduckgo.app.browser.menu

import android.content.Context
import android.graphics.Typeface
import android.widget.LinearLayout
import com.duckduckgo.app.browser.R
import com.duckduckgo.common.ui.view.text.DaxTextView
import org.json.JSONException
import org.json.JSONObject
import com.duckduckgo.browser.ui.R as MenuR

internal object ReadingMode {
    fun show(context: Context, pages: BrowserPages, result: String?): Boolean {
        if (result.isNullOrBlank() || result.length > 1_200_000) return false
        val article = try {
            JSONObject(result)
        } catch (_: JSONException) {
            return false
        }
        val title = (article.opt("title") as? String)?.take(350).orEmpty()
        val body = (article.opt("body") as? String)?.take(190_000)?.takeIf { it.isNotBlank() } ?: return false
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
        val prefs = context.getSharedPreferences("dilobra_home", Context.MODE_PRIVATE)
        var size = prefs.getInt("reader_size", 19).coerceIn(15, 33)
        articleText.textSize = size.toFloat()
        fun zoom(label: String, change: Int, description: Int) = pages.action(label) {
            size = (size + change).coerceIn(15, 33)
            prefs.edit().putInt("reader_size", size).apply()
            articleText.textSize = size.toFloat()
        }.apply { contentDescription = context.getString(description) }
        pages.show(
            MenuR.string.dilobraMenuReader, column,
            zoom("A−", -2, R.string.readerSmaller), zoom("A+", 2, R.string.readerLarger),
        )
        return true
    }
}
