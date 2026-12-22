// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.localai

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Downloads and SHA-256-verifies LiquidAI/LFM2.5-350M-GGUF directly into no-backup app storage.
 */
class LocalAiModelManager(context: Context) {
    private val modelDir = File(context.noBackupFilesDir, "dilobra-ai")
    val modelFile: File = File(modelDir, LocalAiSpec.MODEL_FILENAME)
    private val tempFile: File = File(modelDir, "${LocalAiSpec.MODEL_FILENAME}.part")

    private val client by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<AiModelState> = _state.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    private fun initialState(): AiModelState =
        if (modelFile.isFile && modelFile.length() == LocalAiSpec.MODEL_SIZE_BYTES) {
            AiModelState.Ready
        } else {
            AiModelState.NotDownloaded
        }

    fun refreshState() {
        if (_state.value !is AiModelState.Downloading) {
            _state.value = initialState()
        }
    }

    fun isModelDownloaded(): Boolean =
        modelFile.isFile && modelFile.length() == LocalAiSpec.MODEL_SIZE_BYTES

    suspend fun downloadModel() = withContext(Dispatchers.IO) {
        if (isModelDownloaded()) {
            _state.value = AiModelState.Ready
            return@withContext
        }
        modelDir.mkdirs()
        if (tempFile.exists()) tempFile.delete()
        activeJob = coroutineContext[Job]
        _state.value = AiModelState.Downloading(0L, LocalAiSpec.MODEL_SIZE_BYTES)

        try {
            val request = Request.Builder()
                .url(LocalAiSpec.MODEL_URL)
                .header("User-Agent", "DilobraBrowser/1.0")
                .build()
            val digest = MessageDigest.getInstance("SHA-256")

            client.newCall(request).execute().use { response ->
                val finalHost = response.request.url.host.lowercase()
                if (!response.request.isHttps || !isAllowedModelHost(finalHost)) {
                    throw IOException("Blocked unexpected download host: $finalHost")
                }
                if (!response.isSuccessful) {
                    throw IOException("Download failed (HTTP ${response.code})")
                }
                val body = response.body ?: throw IOException("Empty download response")
                val total = if (body.contentLength() > 0) body.contentLength() else LocalAiSpec.MODEL_SIZE_BYTES
                var written = 0L
                val buffer = ByteArray(64 * 1024)
                var lastEmitMs = 0L

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            if (count == -1) break
                            if (written + count > LocalAiSpec.MODEL_SIZE_BYTES + 1024) {
                                throw IOException("Model file exceeded expected size")
                            }
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            written += count
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 120L || written == total) {
                                lastEmitMs = now
                                _state.value = AiModelState.Downloading(written, total)
                            }
                        }
                    }
                }
                if (written != LocalAiSpec.MODEL_SIZE_BYTES) {
                    throw IOException("Incomplete download ($written / ${LocalAiSpec.MODEL_SIZE_BYTES} bytes)")
                }
            }

            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (actualSha != LocalAiSpec.MODEL_SHA256) {
                throw IOException("Checksum mismatch — download rejected")
            }

            if (modelFile.exists()) modelFile.delete()
            if (!tempFile.renameTo(modelFile)) {
                throw IOException("Could not save verified model file")
            }
            _state.value = AiModelState.Ready
        } catch (_: CancellationException) {
            tempFile.delete()
            _state.value = initialState()
        } catch (e: Exception) {
            tempFile.delete()
            _state.value = AiModelState.Error(e.message ?: "Download failed")
        } finally {
            activeJob = null
        }
    }

    fun cancelDownload() {
        activeJob?.cancel()
    }

    fun deleteModel() {
        cancelDownload()
        tempFile.delete()
        modelFile.delete()
        LocalAiNative.safeUnload()
        _state.value = AiModelState.NotDownloaded
    }

    companion object {
        fun isAllowedModelHost(host: String): Boolean {
            val h = host.lowercase().trimEnd('.')
            return h == "huggingface.co" ||
                h.endsWith(".huggingface.co") ||
                h.endsWith(".hf.co")
        }
    }
}
