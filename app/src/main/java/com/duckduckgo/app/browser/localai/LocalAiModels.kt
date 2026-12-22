// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.localai

import java.util.UUID

object LocalAiSpec {
    const val MODEL_REPO = "LiquidAI/LFM2.5-350M-GGUF"
    const val MODEL_FILENAME = "LFM2.5-350M-Q4_K_M.gguf"
    const val MODEL_URL = "https://huggingface.co/LiquidAI/LFM2.5-350M-GGUF/resolve/main/LFM2.5-350M-Q4_K_M.gguf"
    const val MODEL_SIZE_BYTES = 229_312_224L
    const val MODEL_SHA256 = "7e6f72643caafc9a68256686638c4d7916f2cec76d1df478d4c3ddcd95a6aed4"
    const val MAX_PAGE_CONTEXT_CHARS = 8_000
    const val MAX_HISTORY_CONVERSATIONS = 50
    const val MAX_MESSAGES_PER_CONVERSATION = 100
}

data class AiSource(
    val title: String,
    val url: String,
    val domain: String,
    val snippet: String = "",
)

data class AiMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: Role,
    val content: String,
    val sources: List<AiSource> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis(),
) {
    enum class Role(val wire: String) {
        USER("user"),
        ASSISTANT("assistant"),
        ;

        companion object {
            fun fromWire(value: String?): Role =
                entries.firstOrNull { it.wire == value } ?: USER
        }
    }
}

data class AiConversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val messages: List<AiMessage> = emptyList(),
    val pageUrl: String? = null,
    val pageTitle: String? = null,
)

data class AiPageContext(
    val title: String,
    val url: String,
    val text: String,
)

sealed class AiModelState {
    data object NotDownloaded : AiModelState()
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long) : AiModelState()
    data object Ready : AiModelState()
    data class Error(val message: String) : AiModelState()
}
