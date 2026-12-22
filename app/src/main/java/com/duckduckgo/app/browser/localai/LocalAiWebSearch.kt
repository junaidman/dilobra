// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.localai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * Privacy-respecting live web search and SSRF-safe page crawler for Dilobra AI.
 * Uses zero-cookie OkHttp requests and always enriches time-sensitive queries with today's date.
 */
object LocalAiWebSearch {
    private const val MAX_RESULTS = 5
    private const val MAX_HTML_BYTES = 512 * 1024
    private const val MAX_PAGE_SNIPPET_CHARS = 1800

    private val client by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val ddgResultPattern = Pattern.compile(
        "<a[^>]+class=\"result__a\"[^>]+href=\"([^\"]+)\"[^>]*>(.*?)</a>(?:.*?<a[^>]+class=\"result__snippet\"[^>]*>(.*?)</a>)?",
        Pattern.DOTALL or Pattern.CASE_INSENSITIVE,
    )

    private val timeSensitiveTerms = listOf(
        "latest", "today", "news", "now", "current", "recent", "update", "price",
        "weather", "score", "match", "release", "live", "2025", "2026", "2027",
        "this week", "this month", "yesterday", "tomorrow", "right now", "breaking",
    )

    fun shouldUseWebSearch(prompt: String, explicitToggle: Boolean): Boolean {
        if (explicitToggle) return true
        val lower = prompt.lowercase(Locale.ROOT)
        return timeSensitiveTerms.any { lower.contains(it) }
    }

    fun buildDatedQuery(rawQuery: String, today: LocalDate = LocalDate.now()): String {
        val clean = rawQuery.trim().take(180)
        if (clean.isEmpty()) return ""
        val lower = clean.lowercase(Locale.ROOT)
        val hasYear = Regex("\\b20\\d{2}\\b").containsMatchIn(lower)
        val wantsFresh = listOf("latest", "today", "news", "current", "recent", "breaking").any { lower.contains(it) }
        return if (!hasYear && wantsFresh) {
            val monthYear = today.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
            "$clean $monthYear"
        } else {
            clean
        }
    }

    suspend fun search(query: String, today: LocalDate = LocalDate.now()): List<AiSource> = withContext(Dispatchers.IO) {
        val datedQuery = buildDatedQuery(query, today)
        if (datedQuery.isEmpty()) return@withContext emptyList()
        val encoded = URLEncoder.encode(datedQuery, StandardCharsets.UTF_8.name())
        val searchUrl = "https://html.duckduckgo.com/html/?q=$encoded"
        val html = fetchTextSafe(searchUrl, allowSearchEngineHost = true) ?: return@withContext emptyList()
        val parsed = parseDdgHtmlResults(html).take(MAX_RESULTS)
        if (parsed.isEmpty()) return@withContext emptyList()

        // Crawl top 2 safe public result pages for richer, fresher context.
        parsed.mapIndexed { index, source ->
            if (index >= 2 || !isSafePublicUrl(source.url)) return@mapIndexed source
            val body = fetchTextSafe(source.url, allowSearchEngineHost = false)
            val text = body?.let { stripHtmlToText(it).take(MAX_PAGE_SNIPPET_CHARS) }.orEmpty()
            if (text.length > source.snippet.length) source.copy(snippet = text) else source
        }
    }

    internal fun parseDdgHtmlResults(html: String): List<AiSource> {
        val out = mutableListOf<AiSource>()
        val matcher = ddgResultPattern.matcher(html)
        val seenHosts = mutableSetOf<String>()
        while (matcher.find() && out.size < MAX_RESULTS * 2) {
            val rawHref = decodeHtmlEntities(matcher.group(1).orEmpty())
            val resolvedUrl = unwrapRedirectUrl(rawHref) ?: continue
            if (!isSafePublicUrl(resolvedUrl)) continue
            val domain = extractDomain(resolvedUrl) ?: continue
            val title = stripHtmlToText(matcher.group(2).orEmpty()).take(120)
            val snippet = stripHtmlToText(matcher.group(3).orEmpty()).take(400)
            if (title.isBlank()) continue
            if (seenHosts.add(domain) || out.size < MAX_RESULTS) {
                out.add(AiSource(title = title, url = resolvedUrl, domain = domain, snippet = snippet))
            }
            if (out.size >= MAX_RESULTS) break
        }
        return out
    }

    internal fun unwrapRedirectUrl(rawHref: String): String? {
        val normalized = if (rawHref.startsWith("//")) "https:$rawHref" else rawHref
        val uri = try {
            URI(normalized)
        } catch (_: Exception) {
            return null
        }
        if (uri.host?.contains("duckduckgo.com", ignoreCase = true) == true && uri.rawQuery != null) {
            for (part in uri.rawQuery.split('&')) {
                if (part.startsWith("uddg=")) {
                    return try {
                        URLDecoder.decode(part.removePrefix("uddg="), StandardCharsets.UTF_8.name())
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        }
        return normalized
    }

    fun extractDomain(rawUrl: String): String? {
        return try {
            URI(rawUrl).host?.lowercase(Locale.ROOT)?.removePrefix("www.")?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Blocks non-HTTP(S) schemes, localhost, link-local, and private network addresses (SSRF defense).
     */
    fun isSafePublicUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = try {
            URI(rawUrl)
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        if (host.isEmpty()) return false
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal") || host.endsWith(".localhost")) {
            return false
        }
        if (isPrivateOrLocalIpLiteral(host)) return false
        return true
    }

    private fun isPrivateOrLocalIpLiteral(host: String): Boolean {
        val stripped = host.removePrefix("[").removeSuffix("]")
        val isIpv4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(stripped)
        val isIpv6 = stripped.contains(':')
        if (!isIpv4 && !isIpv6) return false
        return try {
            val addr = InetAddress.getByName(stripped)
            addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress || addr.isMulticastAddress
        } catch (_: Exception) {
            true
        }
    }

    private fun fetchTextSafe(url: String, allowSearchEngineHost: Boolean): String? {
        if (!allowSearchEngineHost && !isSafePublicUrl(url)) return null
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "DilobraBrowser/1.0")
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val finalUrl = resp.request.url.toString()
                if (!allowSearchEngineHost && !isSafePublicUrl(finalUrl)) return null
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                if (contentType.isNotEmpty() && !contentType.contains("html") && !contentType.contains("text")) {
                    return null
                }
                val stream = resp.body?.byteStream() ?: return null
                val buf = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                var total = 0
                while (total < MAX_HTML_BYTES) {
                    val read = stream.read(buf, 0, minOf(buf.size, MAX_HTML_BYTES - total))
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    total += read
                }
                out.toString(StandardCharsets.UTF_8.name())
            }
        } catch (_: Exception) {
            null
        }
    }

    fun stripHtmlToText(html: String): String {
        val cleaned = html
            .replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
            .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
            .replace(Regex("(?is)<noscript[^>]*>.*?</noscript>"), " ")
            .replace(Regex("(?is)<nav[^>]*>.*?</nav>"), " ")
            .replace(Regex("(?is)<footer[^>]*>.*?</footer>"), " ")
            .replace(Regex("(?is)<!--.*?-->"), " ")
            .replace(Regex("<[^>]+>"), " ")
        return decodeHtmlEntities(cleaned)
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun decodeHtmlEntities(input: String): String = input
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")
        .replace(Regex("&#(\\d+);")) { m ->
            m.groupValues[1].toIntOrNull()?.takeIf { it in 32..0x10FFFF }?.toChar()?.toString() ?: ""
        }
}
