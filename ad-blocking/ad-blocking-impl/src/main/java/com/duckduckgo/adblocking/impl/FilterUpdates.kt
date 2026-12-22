package com.duckduckgo.adblocking.impl

import android.content.Context
import androidx.lifecycle.LifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.duckduckgo.adblocking.impl.domain.AdBlockingState
import com.duckduckgo.adblocking.impl.domain.AdBlockingStatusChecker
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.codegen.annotations.ContributesWorker
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.coroutines.coroutineContext

@ContributesIntoSet(scope = AppScope::class, binding = binding<MainProcessLifecycleObserver>())
class FilterUpdateScheduler @Inject constructor(private val workManager: WorkManager) : MainProcessLifecycleObserver {
    override fun onCreate(owner: LifecycleOwner) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .setRequiresBatteryNotLow(true)
            .build()
        val update = PeriodicWorkRequestBuilder<FilterUpdateWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()
        workManager.enqueueUniquePeriodicWork("dilobra.filters.daily", ExistingPeriodicWorkPolicy.KEEP, update)
    }
}

@ContributesWorker(AppScope::class)
class FilterUpdateWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    @Inject lateinit var updates: FilterUpdates
    @Inject lateinit var dispatchers: DispatcherProvider

    override suspend fun doWork(): Result = withContext(dispatchers.io()) {
        try {
            updates.refresh()
            Result.success()
        } catch (_: IOException) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}

@SingleIn(AppScope::class)
class FilterUpdates @Inject constructor(
    private val context: Context,
    private val engine: BraveEngine,
    private val status: AdBlockingStatusChecker,
) {
    // Do not share cookies, identifiers or the browsing cache with filter publishers.
    private val client by lazy {
        OkHttpClient.Builder()
            .cache(Cache(File(context.cacheDir, "dilobra-filter-http"), 24L * 1024 * 1024))
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    suspend fun refresh() {
        if (status.observeState().first() !is AdBlockingState.Enabled) return
        val sources = JSONArray(context.assets.open("dilobra-lists.json").bufferedReader().use { it.readText() })
        val combined = ByteArrayOutputStream(9 * 1024 * 1024)
        val buffer = ByteArray(16384)
        for (index in 0 until sources.length()) {
            coroutineContext.ensureActive()
            val spec = sources.getJSONObject(index)
            val limit = spec.getInt("bytes") * 3 + 32768
            val request = Request.Builder().url(spec.getString("url")).get().build()
            if (!request.isHttps || request.url.host !in SOURCES) throw IOException("Unsupported source")
            if (index != 0) combined.write(0)
            val start = combined.size()
            client.newCall(request).execute().use { response ->
                if (response.code != 200) throw IOException("Filter source unavailable")
                val body = response.body ?: throw IOException("Empty filter response")
                body.byteStream().use { stream ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = stream.read(buffer)
                        if (count == -1) break
                        if (combined.size() + count > MAX_TOTAL || combined.size() - start + count > limit) {
                            throw IOException("Filter source too large")
                        }
                        combined.write(buffer, 0, count)
                    }
                }
            }
        }
        coroutineContext.ensureActive()
        engine.installLists(combined.toByteArray())
    }

    private companion object {
        val SOURCES = setOf("raw.githubusercontent.com", "easylist-downloads.adblockplus.org")
        const val MAX_TOTAL = 16 * 1024 * 1024
    }
}
