// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.localai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local-only JSON persistence for regular-tab AI chat history (never used for Fire/private tabs).
 */
class LocalAiHistoryStore(context: Context) {
    private val dir = File(context.noBackupFilesDir, "dilobra-ai")
    private val file = File(dir, "chats.json")

    @Synchronized
    fun list(): List<AiConversation> {
        if (!file.isFile) return emptyList()
        return try {
            decodeConversations(file.readText())
                .sortedByDescending { it.updatedAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun save(conversation: AiConversation) {
        val current = list().filterNot { it.id == conversation.id }.toMutableList()
        val trimmed = conversation.copy(
            title = conversation.title.trim().take(80).ifEmpty { "New chat" },
            messages = conversation.messages.takeLast(LocalAiSpec.MAX_MESSAGES_PER_CONVERSATION),
            updatedAtMs = System.currentTimeMillis(),
        )
        current.add(0, trimmed)
        write(current.take(LocalAiSpec.MAX_HISTORY_CONVERSATIONS))
    }

    @Synchronized
    fun delete(conversationId: String) {
        write(list().filterNot { it.id == conversationId })
    }

    @Synchronized
    fun clearAll() {
        if (file.exists()) file.delete()
    }

    private fun write(items: List<AiConversation>) {
        dir.mkdirs()
        val tmp = File(dir, "chats.json.tmp")
        tmp.writeText(encodeConversations(items))
        if (file.exists()) file.delete()
        tmp.renameTo(file)
    }

    companion object {
        fun encodeConversations(items: List<AiConversation>): String {
            val arr = JSONArray()
            for (c in items) {
                val obj = JSONObject()
                obj.put("id", c.id)
                obj.put("title", c.title)
                obj.put("updatedAtMs", c.updatedAtMs)
                if (c.pageUrl != null) obj.put("pageUrl", c.pageUrl)
                if (c.pageTitle != null) obj.put("pageTitle", c.pageTitle)
                val msgs = JSONArray()
                for (m in c.messages) {
                    val mo = JSONObject()
                    mo.put("id", m.id)
                    mo.put("role", m.role.wire)
                    mo.put("content", m.content)
                    mo.put("timestampMs", m.timestampMs)
                    val srcs = JSONArray()
                    for (s in m.sources) {
                        srcs.put(
                            JSONObject()
                                .put("title", s.title)
                                .put("url", s.url)
                                .put("domain", s.domain)
                                .put("snippet", s.snippet),
                        )
                    }
                    mo.put("sources", srcs)
                    msgs.put(mo)
                }
                obj.put("messages", msgs)
                arr.put(obj)
            }
            return arr.toString()
        }

        fun decodeConversations(raw: String): List<AiConversation> {
            val arr = JSONArray(raw)
            val out = mutableListOf<AiConversation>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val msgsArr = obj.optJSONArray("messages") ?: JSONArray()
                val msgs = mutableListOf<AiMessage>()
                for (j in 0 until msgsArr.length()) {
                    val mo = msgsArr.optJSONObject(j) ?: continue
                    val srcsArr = mo.optJSONArray("sources") ?: JSONArray()
                    val srcs = mutableListOf<AiSource>()
                    for (k in 0 until srcsArr.length()) {
                        val so = srcsArr.optJSONObject(k) ?: continue
                        srcs.add(
                            AiSource(
                                title = so.optString("title", ""),
                                url = so.optString("url", ""),
                                domain = so.optString("domain", ""),
                                snippet = so.optString("snippet", ""),
                            ),
                        )
                    }
                    msgs.add(
                        AiMessage(
                            id = mo.optString("id"),
                            role = AiMessage.Role.fromWire(mo.optString("role")),
                            content = mo.optString("content", ""),
                            sources = srcs,
                            timestampMs = mo.optLong("timestampMs", 0L),
                        ),
                    )
                }
                out.add(
                    AiConversation(
                        id = obj.optString("id"),
                        title = obj.optString("title", "New chat"),
                        updatedAtMs = obj.optLong("updatedAtMs", 0L),
                        messages = msgs,
                        pageUrl = obj.optString("pageUrl").takeIf { it.isNotBlank() },
                        pageTitle = obj.optString("pageTitle").takeIf { it.isNotBlank() },
                    ),
                )
            }
            return out
        }
    }
}
