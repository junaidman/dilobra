package com.duckduckgo.app.browser.newtab

import android.content.SharedPreferences
import androidx.core.content.edit
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class HomeSite(val name: String, val url: String)

internal class HomeShortcuts(private val prefs: SharedPreferences) {
    enum class Result { SAVED, LIMIT, DUPLICATE, INVALID_ADDRESS, INVALID_NAME }

    fun sites(): List<HomeSite> {
        val data = try {
            JSONArray(prefs.getString(SITES, "[]"))
        } catch (_: JSONException) {
            return emptyList()
        }
        return buildList {
            for (index in 0 until minOf(data.length(), LIMIT)) {
                val item = data.optJSONObject(index) ?: continue
                val url = address(item.optString("url")) ?: continue
                val name = item.optString("name").trim()
                if (name.isNotBlank()) add(HomeSite(name, url))
            }
        }
    }

    fun save(name: String, input: String, original: String? = null): Result {
        val url = address(input) ?: return Result.INVALID_ADDRESS
        if (name.isBlank() || name.length > 60) return Result.INVALID_NAME
        val sites = sites().toMutableList()
        val index = sites.indexOfFirst { it.url == original }
        if (sites.any { it.url == url && it.url != original }) return Result.DUPLICATE
        val site = HomeSite(name.trim(), url)
        when {
            index >= 0 -> sites[index] = site
            sites.size >= LIMIT -> return Result.LIMIT
            else -> sites.add(site)
        }
        write(sites)
        prefs.edit { putBoolean(SHOW_SITES, true) }
        return Result.SAVED
    }

    fun remove(site: HomeSite) = write(sites().filterNot { it.url == site.url })

    private fun write(sites: List<HomeSite>) {
        val data = JSONArray()
        sites.forEach { data.put(JSONObject().put("name", it.name).put("url", it.url)) }
        prefs.edit { putString(SITES, data.toString()) }
    }

    companion object {
        const val LIMIT = 20
        const val SHOW_SITES = "visible"
        private const val SITES = "sites"

        fun address(input: String): String? {
            val raw = input.trim()
            if (raw.length !in 1..4096 || raw.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return null
            val value = if ("://" in raw) raw else "https://$raw"
            if (value.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').contains('@')) return null
            val url = value.toHttpUrlOrNull() ?: return null
            if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
            if (url.host != "localhost" && '.' !in url.host && ':' !in url.host) return null
            return url.toString().takeIf { it.length <= 4096 }
        }
    }
}
