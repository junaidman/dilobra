package com.duckduckgo.app.browser.translate

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.net.toUri
import androidx.core.view.isVisible
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ViewDilobraTranslationBinding
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.common.utils.DispatcherProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.Locale
import java.util.UUID
import com.duckduckgo.mobile.android.R as CommonR

internal class PageTranslator(
    parent: ViewGroup,
    private val scope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val current: () -> WebView?,
    private val visible: () -> Boolean,
) {
    private val context = parent.context
    private val prefs = context.getSharedPreferences("dilobra_browser", Context.MODE_PRIVATE)
    private val ui = ViewDilobraTranslationBinding.inflate(LayoutInflater.from(context), parent, true)
    private var task: Job? = null
    private var timeout: Job? = null
    private var visited: String? = null
    private var session: String? = null
    private var source = ""
    private var target = ""
    private var available = emptySet<String>()
    private var translated = false
    private var partial = false

    init {
        ui.gear.setOnClickListener {
            if (ui.options.isVisible) ui.options.isVisible = false else languages(source.isBlank())
        }
        ui.status.setOnClickListener { languages(source.isBlank()) }
        ui.closeTranslation.setOnClickListener {
            if (translated) hide() else undo()
        }
    }

    fun reset() {
        task?.cancel()
        timeout?.cancel()
        visited = null
        source = ""
        target = ""
        session = null
        translated = false
        partial = false
        hide()
    }

    private fun hide() {
        ui.options.isVisible = false
        ui.root.isVisible = false
    }

    fun back(): Boolean {
        if (!ui.root.isVisible) return false
        when {
            ui.options.isVisible -> ui.options.isVisible = false
            translated -> hide()
            else -> undo()
        }
        return true
    }

    fun checkPage(manual: Boolean = false) {
        val page = current() ?: return
        val url = page.url ?: return
        if (url.toUri().scheme !in listOf("https", "http")) return
        if (!manual && (!prefs.getBoolean("auto", true) || !visible())) return
        if (visited == url) {
            if (!manual) return
            if (translated) {
                done()
                return
            }
            if (task?.isActive == true && session != null) {
                ui.root.isVisible = true
                return
            }
            task?.cancel()
        } else {
            reset()
        }
        visited = url
        task = scope.launch {
            try {
                if (!manual) delay(450)
                var sample = JSONArray(page.evaluate(SAMPLE))
                for (attempt in 1..6) {
                    if (manual || (page.progress >= 100 && sample.optInt(1) >= 30)) break
                    delay(500)
                    if (current() !== page || url != page.url) return@launch
                    sample = JSONArray(page.evaluate(SAMPLE))
                }
                if (current() !== page || url != page.url || (!manual && (!visible() || sample.optInt(1) < 30))) {
                    visited = null
                    return@launch
                }
                val raw = sample.optString(0).trim()
                val packs = withContext(dispatchers.io()) { OfflinePacks(context) }
                available = packs.languages
                target = prefs.getString("target", null)?.takeIf { it in available }
                    ?: normalize(Locale.getDefault().toLanguageTag()).ifBlank { "en" }
                source = normalize(raw)
                if (source.isBlank() || source == target) {
                    val detector = withContext(dispatchers.io()) { packs.script("detect.js") }
                    val detected = normalize(JSONArray(page.evaluate(detector)).optString(0))
                    if (detected.isNotEmpty()) source = detected
                }
                if (!manual && (source.isBlank() || source == target)) return@launch
                if (source.isBlank() || source == target) {
                    banner(R.string.dilobraSameLanguage, R.string.dilobraClose) { hide() }
                    languages(source.isBlank())
                } else {
                    begin(false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (manual) banner(R.string.dilobraTranslationError, R.string.dilobraClose) { hide() }
            }
        }
    }

    private fun normalize(value: String): String {
        val tag = value.lowercase(Locale.ROOT).replace('_', '-')
        val code = when (val base = tag.substringBefore('-')) {
            "zh" -> if (tag.contains("hant") || tag.endsWith("-tw") || tag.endsWith("-hk")) "zh-Hant" else "zh-Hans"
            "iw" -> "he"
            "in" -> "id"
            "no" -> "nb"
            "fil" -> "tl"
            else -> base
        }
        return code.takeIf { it in available }.orEmpty()
    }

    private fun name(tag: String, locale: Locale = Locale.getDefault()): String {
        val language = Locale.forLanguageTag(tag)
        return if (tag.startsWith("zh-")) language.getDisplayName(locale) else language.getDisplayLanguage(locale)
    }

    private fun languages(original: Boolean) {
        timeout?.cancel()
        val density = context.resources.displayMetrics.density
        val pad = (12 * density).toInt()
        val choices = ui.choices
        choices.removeAllViews()
        if (!original) {
            choices.addView(DaxTextView(context).apply {
                setText(R.string.dilobraChangeSource)
                setTextColor(context.getColorFromAttr(CommonR.attr.daxColorAccentBlue))
                setPadding(pad, pad, pad, pad)
                setOnClickListener { languages(true) }
            })
        }
        choices.addView(DaxTextView(context).apply {
            setText(if (original) R.string.dilobraPageLanguage else R.string.dilobraTranslateTo)
            setPadding(pad, pad, pad, 0)
            textSize = 14f
        })
        val order = listOf("en", "hi", "ur", "zh-Hans") + available.sortedBy { name(it) }
        order.distinct().filter { it in available }.forEach { tag ->
            val display = name(tag)
            val native = name(tag, Locale.forLanguageTag(tag))
            choices.addView(DaxTextView(context).apply {
                text = if (display.equals(native, true)) display else "$display\n$native"
                textSize = 17f
                setLineSpacing(4 * density, 1f)
                setPadding(pad, pad, pad, pad)
                minimumHeight = pad * 4
                setBackgroundResource(CommonR.drawable.selectable_item_rounded_corner_background)
                if (tag == (if (original) source else target)) {
                    setTextColor(context.getColorFromAttr(CommonR.attr.daxColorAccentBlue))
                }
                setOnClickListener {
                    undo()
                    if (original) {
                        source = tag
                        banner(R.string.dilobraSameLanguage, R.string.dilobraClose) { hide() }
                        languages(false)
                        return@setOnClickListener
                    } else {
                        target = tag
                        prefs.edit().putString("target", tag).apply()
                    }
                    begin(false)
                }
            })
        }
        ui.options.layoutParams = ui.options.layoutParams.apply {
            height = minOf((360 * density).toInt(), (context.resources.displayMetrics.heightPixels * 0.43f).toInt())
        }
        ui.root.isVisible = true
        ui.options.isVisible = true
        ui.options.scrollTo(0, 0)
    }

    private fun banner(heading: Int, button: Int, size: Long = 0, action: () -> Unit) {
        timeout?.cancel()
        ui.options.isVisible = false
        ui.root.isVisible = true
        ui.heading.setText(heading)
        ui.languages.text = if (source.isBlank()) context.getString(R.string.dilobraPageLanguage)
        else context.getString(R.string.dilobraFromTo, name(source), name(target))
        ui.command.text = if (size == 0L) context.getString(button) else context.getString(button, (size + 999_999) / 1_000_000)
        ui.command.setOnClickListener { action() }
        ui.gear.isEnabled = heading != R.string.dilobraDownloading
        ui.status.isEnabled = ui.gear.isEnabled
    }

    private fun done() {
        val label = if (partial) R.string.dilobraTranslatedPart else R.string.dilobraTranslated
        banner(label, R.string.dilobraUndo) { undo() }
        timeout = scope.launch {
            delay(9_000)
            hide()
        }
    }

    private fun undo() {
        task?.cancel()
        timeout?.cancel()
        session?.let { key -> current()?.evaluateJavascript("window['$key']?.undo()", null) }
        session = null
        translated = false
        hide()
    }

    private fun begin(approved: Boolean) {
        val page = current() ?: return
        val url = visited ?: return
        if (page.url != url) return
        val from = source
        val to = target
        if (from == to) {
            banner(R.string.dilobraSameLanguage, R.string.dilobraClose) { hide() }
            return
        }
        task = scope.launch {
            var downloading = false
            var engine: BergamotEngine? = null
            try {
                val packs = withContext(dispatchers.io()) { OfflinePacks(context) }
                val size = withContext(dispatchers.io()) { packs.prepare(from, to) }
                if (size > 0 && !approved) {
                    banner(R.string.dilobraDownloadPack, R.string.dilobraDownloadSize, size) { begin(true) }
                    return@launch
                }
                if (size > 0) {
                    downloading = true
                    banner(R.string.dilobraDownloading, android.R.string.cancel) { undo() }
                    withContext(dispatchers.io()) { packs.download() }
                    downloading = false
                }
                check(page === current() && page.url == url)
                banner(R.string.dilobraTranslating, android.R.string.cancel) { undo() }
                val (document, program) = withContext(dispatchers.io()) { packs.script("document.js") to packs.script("engine.js") }
                val key = "dilobra_" + UUID.randomUUID().toString().replace("-", "")
                session = key
                val info = JSONArray(page.evaluate("$document('$key')"))
                val count = info.getInt(0)
                partial = info.getBoolean(1)
                if (count == 0) {
                    banner(R.string.dilobraNoText, R.string.dilobraClose) { undo() }
                    return@launch
                }
                val worker = BergamotEngine(context, packs)
                engine = worker
                worker.start(program)
                var cursor = 0
                while (cursor < count) {
                    check(page === current() && page.url == url)
                    val lines = JSONArray(page.evaluate("window['$key'].next()"))
                    check(lines.length() in 1..32 && lines.toString().length <= 540_000)
                    val output = worker.translate(lines)
                    check(page === current() && page.url == url)
                    cursor += lines.length()
                    check(page.evaluate("window['$key'].apply($output)").toInt() == cursor)
                    ui.languages.text = context.getString(R.string.dilobraFromTo, name(from), name(to)) + " · " + (100 * cursor / count) + "%"
                }
                translated = true
                done()
            } catch (error: Exception) {
                if (error is CancellationException && error !is TimeoutCancellationException) throw error
                session?.let { key -> page.evaluateJavascript("window['$key']?.undo()", null) }
                session = null
                val label = if (downloading) R.string.dilobraPackError else R.string.dilobraTranslationError
                banner(label, R.string.dilobraRetryTranslation) { begin(false) }
            } finally {
                engine?.close()
            }
        }
    }

    private companion object {
        const val SAMPLE = "[String(document.documentElement.lang || '').slice(0,16), (document.body?.innerText || '').trim().length]"
    }
}
