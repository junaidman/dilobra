// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.localai

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView

sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Paragraph(val text: String) : MdBlock()
    data class BulletList(val items: List<String>) : MdBlock()
    data class OrderedList(val items: List<Pair<String, String>>) : MdBlock()
    data class CodeBlock(val language: String, val code: String) : MdBlock()
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock()
}

/**
 * Parses and renders clean Markdown (headings, bullets, numbered lists, code blocks, tables,
 * bold/italic/inline code/links) into native Android views with zero raw syntax leakage.
 */
object LocalAiMarkdown {

    private val tableSepRegex = Regex("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)+\\|?$")
    private val orderedRegex = Regex("^(\\d+)\\.\\s+(.*)$")
    private val bulletRegex = Regex("^[-*•]\\s+(.*)$")
    private val headingRegex = Regex("^(#{1,4})\\s+(.*)$")

    fun parseBlocks(raw: String): List<MdBlock> {
        val cleaned = raw
            .replace("\r\n", "\n")
            .replace("<|im_end|>", "")
            .replace("<|startoftext|>", "")
        val lines = cleaned.split('\n')
        val blocks = mutableListOf<MdBlock>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                i++
                continue
            }
            // Fenced code block
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++
                blocks.add(MdBlock.CodeBlock(lang, codeLines.joinToString("\n")))
                continue
            }
            // Markdown table
            if (trimmed.contains('|') && i + 1 < lines.size && tableSepRegex.matches(lines[i + 1].trim())) {
                val headers = splitTableRow(trimmed)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().contains('|') && lines[i].trim().isNotEmpty()) {
                    rows.add(splitTableRow(lines[i].trim()))
                    i++
                }
                blocks.add(MdBlock.Table(headers, rows))
                continue
            }
            // Heading
            headingRegex.matchEntire(trimmed)?.let { m ->
                blocks.add(MdBlock.Heading(m.groupValues[1].length, m.groupValues[2].trim()))
                i++
                continue
            }
            // Bullet list
            if (bulletRegex.matches(trimmed)) {
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val m = bulletRegex.matchEntire(lines[i].trim()) ?: break
                    items.add(m.groupValues[1].trim())
                    i++
                }
                blocks.add(MdBlock.BulletList(items))
                continue
            }
            // Ordered list
            if (orderedRegex.matches(trimmed)) {
                val items = mutableListOf<Pair<String, String>>()
                while (i < lines.size) {
                    val m = orderedRegex.matchEntire(lines[i].trim()) ?: break
                    items.add(m.groupValues[1] to m.groupValues[2].trim())
                    i++
                }
                blocks.add(MdBlock.OrderedList(items))
                continue
            }
            // Paragraph (consume contiguous plain lines)
            val para = mutableListOf<String>()
            while (i < lines.size) {
                val t = lines[i].trim()
                if (t.isEmpty() || t.startsWith("```") || headingRegex.matches(t) ||
                    bulletRegex.matches(t) || orderedRegex.matches(t) ||
                    (t.contains('|') && i + 1 < lines.size && tableSepRegex.matches(lines[i + 1].trim()))
                ) {
                    break
                }
                para.add(t)
                i++
            }
            blocks.add(MdBlock.Paragraph(para.joinToString(" ")))
        }
        return blocks
    }

    private fun splitTableRow(row: String): List<String> {
        var r = row.trim()
        if (r.startsWith('|')) r = r.substring(1)
        if (r.endsWith('|')) r = r.substring(0, r.length - 1)
        return r.split('|').map { it.trim() }
    }

    fun toPlainText(markdown: String): String =
        parseBlocks(markdown).joinToString("\n\n") { block ->
            when (block) {
                is MdBlock.Heading -> block.text
                is MdBlock.Paragraph -> stripInlineMarkers(block.text)
                is MdBlock.BulletList -> block.items.joinToString("\n") { "• ${stripInlineMarkers(it)}" }
                is MdBlock.OrderedList -> block.items.joinToString("\n") { "${it.first}. ${stripInlineMarkers(it.second)}" }
                is MdBlock.CodeBlock -> block.code
                is MdBlock.Table -> (listOf(block.headers) + block.rows)
                    .joinToString("\n") { row -> row.joinToString(" | ") { stripInlineMarkers(it) } }
            }
        }

    fun stripInlineMarkers(text: String): String = text
        .replace(Regex("\\[([^]]+)]\\((https?://[^)]+)\\)"), "$1")
        .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
        .replace(Regex("(?<!\\*)\\*([^*]+)\\*(?!\\*)"), "$1")
        .replace(Regex("`([^`]+)`"), "$1")

    fun renderInto(
        container: LinearLayout,
        markdown: String,
        primaryTextColor: Int,
        secondaryTextColor: Int,
        surfaceColor: Int,
        borderColor: Int,
        linkColor: Int,
        onOpenUrl: ((String) -> Unit)? = null,
    ) {
        val ctx = container.context
        container.removeAllViews()
        val blocks = parseBlocks(markdown)
        for ((idx, block) in blocks.withIndex()) {
            val topMargin = if (idx == 0) 0 else dp(ctx, 8)
            when (block) {
                is MdBlock.Heading -> {
                    val tv = TextView(ctx).apply {
                        text = buildInlineSpannable(block.text, surfaceColor, linkColor, onOpenUrl)
                        setTextColor(primaryTextColor)
                        setTypeface(typeface, Typeface.BOLD)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (block.level <= 2) 17f else 15.5f)
                        setLineSpacing(dp(ctx, 2).toFloat(), 1.15f)
                    }
                    container.addView(tv, lpMatchWrap(topMargin))
                }
                is MdBlock.Paragraph -> {
                    val tv = TextView(ctx).apply {
                        text = buildInlineSpannable(block.text, surfaceColor, linkColor, onOpenUrl)
                        setTextColor(primaryTextColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                        setLineSpacing(dp(ctx, 3).toFloat(), 1.25f)
                        movementMethod = LinkMovementMethod.getInstance()
                        setTextIsSelectable(true)
                    }
                    container.addView(tv, lpMatchWrap(topMargin))
                }
                is MdBlock.BulletList -> {
                    val listLayout = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                    for (item in block.items) {
                        val row = LinearLayout(ctx).apply {
                            orientation = LinearLayout.HORIZONTAL
                            setPadding(dp(ctx, 4), dp(ctx, 2), 0, dp(ctx, 2))
                        }
                        val dot = TextView(ctx).apply {
                            text = "•"
                            setTextColor(secondaryTextColor)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                            setPadding(0, 0, dp(ctx, 8), 0)
                        }
                        val body = TextView(ctx).apply {
                            text = buildInlineSpannable(item, surfaceColor, linkColor, onOpenUrl)
                            setTextColor(primaryTextColor)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                            setLineSpacing(dp(ctx, 2).toFloat(), 1.22f)
                            movementMethod = LinkMovementMethod.getInstance()
                            setTextIsSelectable(true)
                        }
                        row.addView(dot)
                        row.addView(body, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        listLayout.addView(row)
                    }
                    container.addView(listLayout, lpMatchWrap(topMargin))
                }
                is MdBlock.OrderedList -> {
                    val listLayout = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                    for ((num, item) in block.items) {
                        val row = LinearLayout(ctx).apply {
                            orientation = LinearLayout.HORIZONTAL
                            setPadding(dp(ctx, 4), dp(ctx, 2), 0, dp(ctx, 2))
                        }
                        val marker = TextView(ctx).apply {
                            text = "$num."
                            setTextColor(secondaryTextColor)
                            setTypeface(typeface, Typeface.BOLD)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                            setPadding(0, 0, dp(ctx, 8), 0)
                        }
                        val body = TextView(ctx).apply {
                            text = buildInlineSpannable(item, surfaceColor, linkColor, onOpenUrl)
                            setTextColor(primaryTextColor)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                            setLineSpacing(dp(ctx, 2).toFloat(), 1.22f)
                            movementMethod = LinkMovementMethod.getInstance()
                            setTextIsSelectable(true)
                        }
                        row.addView(marker)
                        row.addView(body, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        listLayout.addView(row)
                    }
                    container.addView(listLayout, lpMatchWrap(topMargin))
                }
                is MdBlock.CodeBlock -> {
                    val bg = GradientDrawable().apply {
                        setColor(surfaceColor)
                        cornerRadius = dp(ctx, 12).toFloat()
                        setStroke(dp(ctx, 1), borderColor)
                    }
                    val scroll = HorizontalScrollView(ctx).apply {
                        background = bg
                        isHorizontalScrollBarEnabled = false
                    }
                    val codeView = TextView(ctx).apply {
                        text = block.code
                        typeface = Typeface.MONOSPACE
                        setTextColor(primaryTextColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10))
                        setTextIsSelectable(true)
                    }
                    scroll.addView(codeView)
                    container.addView(scroll, lpMatchWrap(topMargin))
                }
                is MdBlock.Table -> {
                    val bg = GradientDrawable().apply {
                        setColor(Color.TRANSPARENT)
                        cornerRadius = dp(ctx, 10).toFloat()
                        setStroke(dp(ctx, 1), borderColor)
                    }
                    val scroll = HorizontalScrollView(ctx).apply {
                        background = bg
                        isHorizontalScrollBarEnabled = false
                    }
                    val table = TableLayout(ctx)
                    val headerRow = TableRow(ctx).apply { setBackgroundColor(surfaceColor) }
                    for (h in block.headers) {
                        headerRow.addView(
                            TextView(ctx).apply {
                                text = buildInlineSpannable(h, surfaceColor, linkColor, onOpenUrl)
                                setTypeface(typeface, Typeface.BOLD)
                                setTextColor(primaryTextColor)
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                                setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8))
                            },
                        )
                    }
                    table.addView(headerRow)
                    for (r in block.rows) {
                        val tr = TableRow(ctx)
                        val cols = maxOf(block.headers.size, r.size)
                        for (c in 0 until cols) {
                            tr.addView(
                                TextView(ctx).apply {
                                    text = buildInlineSpannable(r.getOrElse(c) { "" }, surfaceColor, linkColor, onOpenUrl)
                                    setTextColor(primaryTextColor)
                                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                                    setPadding(dp(ctx, 12), dp(ctx, 7), dp(ctx, 12), dp(ctx, 7))
                                    movementMethod = LinkMovementMethod.getInstance()
                                },
                            )
                        }
                        table.addView(tr)
                    }
                    scroll.addView(table)
                    container.addView(scroll, lpMatchWrap(topMargin))
                }
            }
        }
    }

    private fun buildInlineSpannable(
        raw: String,
        codeBgColor: Int,
        linkColor: Int,
        onOpenUrl: ((String) -> Unit)?,
    ): SpannableStringBuilder {
        val out = SpannableStringBuilder()
        var i = 0
        while (i < raw.length) {
            // Markdown link [label](https://...)
            if (raw[i] == '[') {
                val closeBracket = raw.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < raw.length && raw[closeBracket + 1] == '(') {
                    val closeParen = raw.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = raw.substring(i + 1, closeBracket)
                        val url = raw.substring(closeBracket + 2, closeParen)
                        if (url.startsWith("https://") || url.startsWith("http://")) {
                            val start = out.length
                            out.append(label)
                            out.setSpan(
                                object : ClickableSpan() {
                                    override fun onClick(widget: View) {
                                        if (onOpenUrl != null) {
                                            onOpenUrl(url)
                                        } else {
                                            runCatching {
                                                widget.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            }
                                        }
                                    }
                                    override fun updateDrawState(ds: android.text.TextPaint) {
                                        ds.color = linkColor
                                        ds.isUnderlineText = true
                                    }
                                },
                                start,
                                out.length,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                            )
                            i = closeParen + 1
                            continue
                        }
                    }
                }
            }
            // Bold **text**
            if (raw.startsWith("**", i)) {
                val end = raw.indexOf("**", i + 2)
                if (end > i + 2) {
                    val start = out.length
                    out.append(raw.substring(i + 2, end))
                    out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i = end + 2
                    continue
                } else {
                    i += 2
                    continue
                }
            }
            // Inline code `text`
            if (raw[i] == '`') {
                val end = raw.indexOf('`', i + 1)
                if (end > i + 1) {
                    val start = out.length
                    out.append(raw.substring(i + 1, end))
                    out.setSpan(TypefaceSpan("monospace"), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    out.setSpan(BackgroundColorSpan(codeBgColor), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i = end + 1
                    continue
                } else {
                    i++
                    continue
                }
            }
            // Italic *text*
            if (raw[i] == '*') {
                val end = raw.indexOf('*', i + 1)
                if (end > i + 1) {
                    val start = out.length
                    out.append(raw.substring(i + 1, end))
                    out.setSpan(StyleSpan(Typeface.ITALIC), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i = end + 1
                    continue
                } else {
                    i++
                    continue
                }
            }
            out.append(raw[i])
            i++
        }
        return out
    }

    private fun lpMatchWrap(topMargin: Int) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            this.topMargin = topMargin
        }

    private fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics).toInt()
}
