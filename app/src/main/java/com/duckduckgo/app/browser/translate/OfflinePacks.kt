package com.duckduckgo.app.browser.translate

import android.content.Context
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal class OfflinePacks(context: Context) {
    private val assets = context.assets
    private val folder = File(context.noBackupFilesDir, "bergamot")
    private val catalog = JSONObject(script("packs.json"))
    private val bundled = assets.list("bergamot").orEmpty().toSet()
    val languages = catalog.keys().asSequence().map { it.substringBefore('_') }.toSet()

    fun script(name: String) = assets.open("bergamot/$name").bufferedReader().use { it.readText() }

    private data class Part(val path: String, val size: Long, val digest: String)
    private val allowed = mutableMapOf<String, Part>()
    val models = JSONArray()

    fun prepare(from: String, to: String): Long {
        allowed.clear()
        while (models.length() > 0) models.remove(0)
        if (from == to) return 0L
        val chain = if (from == "en" || to == "en") listOf(from, to) else listOf(from, "en", to)
        chain.zipWithNext().forEach { (source, target) ->
            val files = JSONObject()
            val model = catalog.getJSONObject("${source}_$target")
            model.keys().forEach { key ->
                val record = model.getJSONArray(key)
                val part = Part(record.getString(0), record.getLong(1), record.getString(2))
                allowed[part.digest] = part
                files.put(key, part.digest)
            }
            models.put(JSONObject().put("from", source).put("to", target).put("files", files))
        }
        return allowed.values.filterNot(::installed).sumOf { it.size }
    }

    private fun installed(part: Part) = part.digest in bundled || File(folder, part.digest).length() == part.size

    fun open(name: String): InputStream? = when {
        name in RUNTIME || (name in allowed && name in bundled) -> assets.open("bergamot/$name")
        name in allowed -> File(folder, name).inputStream()
        else -> null
    }

    suspend fun download() {
        folder.mkdirs()
        for (part in allowed.values.filterNot(::installed)) {
            currentCoroutineContext().ensureActive()
            val tmp = File.createTempFile("pack-", ".part", folder)
            try {
                val request = Request.Builder().url(CDN + part.path).build()
                val hash = MessageDigest.getInstance("SHA-256")
                client.newCall(request).execute().use { response ->
                    check(response.isSuccessful)
                    val input = requireNotNull(response.body).byteStream()
                    tmp.outputStream().buffered().use { output ->
                        val chunk = ByteArray(64 * 1024)
                        var count = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(chunk)
                            if (read < 0) break
                            count += read
                            check(count <= part.size)
                            hash.update(chunk, 0, read)
                            output.write(chunk, 0, read)
                        }
                        check(count == part.size)
                    }
                }
                check(hash.digest().joinToString("") { "%02x".format(it) } == part.digest)
                check(tmp.renameTo(File(folder, part.digest)) || installed(part))
            } finally {
                tmp.delete()
            }
        }
    }

    private companion object {
        const val CDN = "https://firefox-settings-attachments.cdn.mozilla.net/"
        val RUNTIME = setOf("translator-worker.js", "bergamot-translator-worker.js", "bergamot-translator-worker.wasm")
        val client by lazy {
            OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                .readTimeout(45, TimeUnit.SECONDS).build()
        }
    }
}
