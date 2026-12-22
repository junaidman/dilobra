package com.duckduckgo.app.privatesearch.searchengine

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.content.edit
import com.duckduckgo.app.browser.R
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import javax.inject.Inject

enum class SearchEngineType(
    val id: String,
    val displayName: String,
    val urlTemplate: String,
    val domainLabel: String,
    val iconRes: Int,
) {
    BRAVE(
        id = "brave",
        displayName = "Brave",
        urlTemplate = "https://search.brave.com/search?q={query}",
        domainLabel = "search.brave.com",
        iconRes = R.drawable.ic_search_engine_brave,
    ),
    GOOGLE(
        id = "google",
        displayName = "Google",
        urlTemplate = "https://www.google.com/search?q={query}",
        domainLabel = "google.com",
        iconRes = R.drawable.ic_search_engine_google,
    ),
    BING(
        id = "bing",
        displayName = "Bing",
        urlTemplate = "https://www.bing.com/search?q={query}",
        domainLabel = "bing.com",
        iconRes = R.drawable.ic_search_engine_bing,
    ),
    CUSTOM(
        id = "custom",
        displayName = "Custom",
        urlTemplate = "",
        domainLabel = "Custom search URL",
        iconRes = com.duckduckgo.mobile.android.R.drawable.ic_globe_24,
    ),
    ;

    companion object {
        val DEFAULT: SearchEngineType = BRAVE
        // Includes the retired "duckduckgo" ID stored by earlier versions.
        fun fromId(id: String?): SearchEngineType = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

@SingleIn(AppScope::class)
class SearchEnginePreferences @Inject constructor(
    context: Context,
) {
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getSelectedEngine(): SearchEngineType {
        val selected = SearchEngineType.fromId(prefs.getString(KEY_ENGINE_ID, null))
        return if (selected == SearchEngineType.CUSTOM && getCustomUrlTemplate().isBlank()) SearchEngineType.DEFAULT else selected
    }

    fun setSelectedEngine(engine: SearchEngineType) {
        prefs.edit { putString(KEY_ENGINE_ID, engine.id) }
    }

    fun getCustomName(): String {
        return prefs.getString(KEY_CUSTOM_NAME, "").orEmpty().ifBlank { "Custom" }
    }

    fun getCustomUrlTemplate(): String {
        return prefs.getString(KEY_CUSTOM_URL, "").orEmpty()
    }

    fun saveCustomEngine(name: String, urlTemplate: String) {
        prefs.edit {
            putString(KEY_CUSTOM_NAME, name.trim())
            putString(KEY_CUSTOM_URL, urlTemplate.trim())
            putString(KEY_ENGINE_ID, SearchEngineType.CUSTOM.id)
        }
    }

    fun getActiveDisplayName(): String {
        val engine = getSelectedEngine()
        return if (engine == SearchEngineType.CUSTOM) getCustomName() else engine.displayName
    }

    fun getActiveIconRes(): Int {
        return getSelectedEngine().iconRes
    }

    fun buildSearchUrl(query: String): String {
        val encoded = Uri.encode(query)
        val engine = getSelectedEngine()
        val template = when (engine) {
            SearchEngineType.CUSTOM -> getCustomUrlTemplate().ifBlank { SearchEngineType.BRAVE.urlTemplate }
            else -> engine.urlTemplate
        }
        return when {
            template.contains("{query}") -> template.replace("{query}", encoded)
            template.contains("%s") -> template.replace("%s", encoded)
            template.contains("?") -> "$template&q=$encoded"
            else -> "$template?q=$encoded"
        }
    }

    companion object {
        private const val PREFS_NAME = "com.dilobra.search_engine"
        private const val KEY_ENGINE_ID = "selected_engine_id"
        private const val KEY_CUSTOM_NAME = "custom_engine_name"
        private const val KEY_CUSTOM_URL = "custom_engine_url"
    }
}
