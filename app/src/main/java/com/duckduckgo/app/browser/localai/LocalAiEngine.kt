// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.localai

import androidx.annotation.Keep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Keep
internal object LocalAiNative {
    @Volatile
    private var libraryLoaded: Boolean? = null

    fun ensureLibraryLoaded(): Boolean {
        libraryLoaded?.let { return it }
        val loaded = try {
            System.loadLibrary("dilobra_llama")
            isAvailable()
        } catch (_: LinkageError) {
            false
        }
        libraryLoaded = loaded
        return loaded
    }

    fun safeUnload() {
        if (libraryLoaded == true) {
            try {
                unloadModel()
            } catch (_: LinkageError) {
            }
        }
    }

    fun safeCancel() {
        if (libraryLoaded == true) {
            try {
                cancel()
            } catch (_: LinkageError) {
            }
        }
    }

    external fun isAvailable(): Boolean
    external fun loadModel(path: String, contextSize: Int, threads: Int): Boolean
    external fun unloadModel()
    external fun cancel()
    external fun generateStream(
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        callback: TokenCallback,
    ): Boolean

    @Keep
    interface TokenCallback {
        fun onToken(piece: String)
    }
}

/**
 * Formats LFM2.5 ChatML prompts with live date/time awareness, optional page text,
 * and optional web search snippets, then streams tokens from llama.cpp via JNI.
 */
class LocalAiEngine(private val modelManager: LocalAiModelManager) {

    @Volatile
    private var loadedPath: String? = null

    fun isNativeReady(): Boolean = LocalAiNative.ensureLibraryLoaded()

    fun cancel() {
        LocalAiNative.safeCancel()
    }

    suspend fun streamReply(
        history: List<AiMessage>,
        pageContext: AiPageContext?,
        webSources: List<AiSource>,
        now: ZonedDateTime = ZonedDateTime.now(),
        onToken: (String) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val modelFile: File = modelManager.modelFile
        val hasModel = modelManager.isModelDownloaded()
        val hasNative = LocalAiNative.ensureLibraryLoaded()

        if (!hasNative || !hasModel) {
            onToken(buildFallbackExplanation(hasModel, hasNative, pageContext, webSources, now))
            return@withContext
        }

        if (loadedPath != modelFile.absolutePath) {
            val threads = maxOf(2, minOf(6, Runtime.getRuntime().availableProcessors() - 1))
            val ok = LocalAiNative.loadModel(modelFile.absolutePath, contextSize = 2048, threads = threads)
            if (!ok) {
                onToken("Could not load `${LocalAiSpec.MODEL_FILENAME}` into memory. Try re-downloading the model or freeing RAM.")
                return@withContext
            }
            loadedPath = modelFile.absolutePath
        }

        val prompt = buildChatMlPrompt(history, pageContext, webSources, now)
        val ok = LocalAiNative.generateStream(
            prompt = prompt,
            maxTokens = 640,
            temperature = 0.25f,
            callback = object : LocalAiNative.TokenCallback {
                override fun onToken(piece: String) {
                    onToken(piece)
                }
            },
        )
        if (!ok) {
            onToken("Generation stopped unexpectedly. Please try regenerating.")
        }
    }

    private fun buildFallbackExplanation(
        hasModel: Boolean,
        hasNative: Boolean,
        pageContext: AiPageContext?,
        webSources: List<AiSource>,
        now: ZonedDateTime,
    ): String {
        val dateText = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, h:mm a z", Locale.getDefault()))
        return buildString {
            appendLine("**Local AI runtime status** ($dateText)")
            appendLine()
            if (!hasModel) {
                appendLine("- Model **${LocalAiSpec.MODEL_REPO}** (`${LocalAiSpec.MODEL_FILENAME}`, 219 MB) is not downloaded yet — tap **Download (219 MB)** above.")
            } else {
                appendLine("- Model `${LocalAiSpec.MODEL_FILENAME}` is downloaded and verified on device.")
            }
            if (!hasNative) {
                appendLine("- The native `libdilobra_llama.so` inference library is not bundled in this build yet. Run `app/src/main/cpp/build-llama.sh` with Android NDK to enable offline GGUF token streaming.")
            }
            if (pageContext != null) {
                appendLine()
                appendLine("### Page captured: ${pageContext.title}")
                appendLine(pageContext.text.take(600).trim() + if (pageContext.text.length > 600) "…" else "")
            }
            if (webSources.isNotEmpty()) {
                appendLine()
                appendLine("### Live web results")
                for ((idx, src) in webSources.withIndex()) {
                    appendLine("- **${idx + 1}. ${src.title}** (${src.domain}) — ${src.snippet.take(220)}")
                }
            }
        }.trim()
    }

    companion object {
        fun buildSystemPrompt(
            now: ZonedDateTime,
            pageContext: AiPageContext?,
            webSources: List<AiSource>,
        ): String {
            val formatted = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, h:mm a z", Locale.getDefault()))
            return buildString {
                appendLine("You are Dilobra AI, a helpful private assistant running locally inside Dilobra Browser.")
                appendLine("Current date and time: $formatted.")
                appendLine("Always treat this date as today. Format replies cleanly in Markdown using concise bullet points, **bold** key terms, and Markdown tables when comparing items. Never output raw XML/HTML tags or mention internal tokens.")
                if (pageContext != null && pageContext.text.isNotBlank()) {
                    appendLine()
                    appendLine("Current open webpage:")
                    appendLine("Title: ${pageContext.title}")
                    appendLine("URL: ${pageContext.url}")
                    appendLine("Content:")
                    appendLine(pageContext.text.take(LocalAiSpec.MAX_PAGE_CONTEXT_CHARS))
                }
                if (webSources.isNotEmpty()) {
                    appendLine()
                    appendLine("Fresh web search results fetched on $formatted:")
                    webSources.forEachIndexed { index, src ->
                        appendLine("[${index + 1}] ${src.title} (${src.domain}) — ${src.snippet}")
                    }
                    appendLine("Use these results to answer with up-to-date facts and cite source numbers like [1] when helpful.")
                }
            }.trim()
        }

        fun buildChatMlPrompt(
            history: List<AiMessage>,
            pageContext: AiPageContext?,
            webSources: List<AiSource>,
            now: ZonedDateTime = ZonedDateTime.now(),
        ): String = buildString {
            append("<|startoftext|><|im_start|>system\n")
            append(buildSystemPrompt(now, pageContext, webSources))
            append("<|im_end|>\n")
            for (msg in history.takeLast(8)) {
                append("<|im_start|>")
                append(msg.role.wire)
                append('\n')
                append(msg.content.trim())
                append("<|im_end|>\n")
            }
            append("<|im_start|>assistant\n")
        }
    }
}
