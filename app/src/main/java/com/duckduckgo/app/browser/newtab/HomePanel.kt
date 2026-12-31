package com.duckduckgo.app.browser.newtab

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.AtomicFile
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.Toast
import com.duckduckgo.app.browser.menu.BrowserPages
import com.duckduckgo.browser.ui.databinding.RowDilobraActionBinding
import androidx.core.content.edit
import androidx.core.view.isVisible
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.signature.ObjectKey
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.DialogHomeWebsiteBinding
import com.duckduckgo.app.browser.databinding.ItemHomeWebsiteBinding
import com.duckduckgo.app.browser.databinding.ViewHomeShortcutsBinding
import com.duckduckgo.app.browser.favicon.FaviconDownloader
import com.duckduckgo.sync.api.favicons.FaviconsFetchingStore
import com.duckduckgo.common.utils.faviconLocation
import com.duckduckgo.common.utils.touchFaviconLocation
import androidx.core.net.toUri
import com.duckduckgo.browser.ui.browsermenu.ActionEditor
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.utils.DispatcherProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import com.duckduckgo.browser.ui.R as MenuR
import com.duckduckgo.mobile.android.R as CommonR

internal enum class HomeAction(val label: Int, val icon: Int) {
    AI(R.string.dilobraAiPillLabel, CommonR.drawable.ic_ai_chat_24),
    FIRE(R.string.dilobraFirePillLabel, CommonR.drawable.ic_fire_24),
    BOOKMARKS(MenuR.string.browserMenuBookmarks, CommonR.drawable.ic_bookmarks_24),
    RECENT(MenuR.string.dilobraMenuRecent, CommonR.drawable.ic_tabs_24),
    HISTORY(MenuR.string.browserMenuHistory, CommonR.drawable.ic_history_24),
    DOWNLOADS(MenuR.string.browserMenuDownloads, CommonR.drawable.ic_downloads_24),
    TAB(MenuR.string.browserMenuNewTab, CommonR.drawable.ic_add_24),
    SETTINGS(MenuR.string.browserMenuSettings, CommonR.drawable.ic_settings_24),
}

internal class HomePanel(
    private val pages: BrowserPages,
    private val binding: ViewHomeShortcutsBinding,
    private val scope: CoroutineScope,
    dispatchers: DispatcherProvider,
    private val shortcutIcon: suspend (String) -> android.graphics.Bitmap?,
    private val downloader: FaviconDownloader,
    private val fetching: FaviconsFetchingStore,
    private val open: (String) -> Unit,
    private val invoke: (HomeAction) -> Unit,
    private val available: (HomeAction) -> Boolean,
) {
    private val context = binding.root.context
    private val inflater = LayoutInflater.from(context)
    private val prefs = context.getSharedPreferences("dilobra_home", Context.MODE_PRIVATE)
    private val shortcuts = HomeShortcuts(prefs)
    private val wallpaper = File(context.noBackupFilesDir, "home-wallpaper.jpg")
    private val defaults = listOf(HomeAction.AI.name, HomeAction.FIRE.name)
    private var icons: Job? = null
    private var loaded: Map<String, *>? = null
    private var lastActions = emptyList<String>()
    private val columns get() = prefs.getInt("columns", 4).coerceIn(3, 5)
    private val showNames get() = prefs.getBoolean("names", false)
    private val showSites get() = prefs.getBoolean(HomeShortcuts.SHOW_SITES, true)

    private fun selected() = prefs.getString("actions", null)?.split(',')?.filter { it.isNotBlank() } ?: defaults

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    fun refresh() {
        val actions = HomeAction.entries.filter(available).associateBy { it.name }
        val enabled = selected().mapNotNull { actions[it] }
        val values = prefs.all
        if (loaded == values && lastActions == enabled.map { it.name }) return
        lastActions = enabled.map { it.name }
        loaded = values
        binding.root.isVisible = true
        binding.quickActions.removeAllViews()
        enabled.chunked(columns).forEach { group ->
            val row = row(binding.quickActions)
            group.forEach { action ->
                val tile = ItemHomeWebsiteBinding.inflate(inflater, row, true)
                tile.websiteName.isVisible = false
                tile.root.contentDescription = context.getString(action.label)
                tile.root.tooltipText = tile.root.contentDescription
                tile.favicon.apply {
                    setImageResource(action.icon)
                    if (action != HomeAction.AI) setColorFilter(context.getColorFromAttr(CommonR.attr.daxColorPrimaryIcon))
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    setBackgroundResource(R.drawable.dilobra_home_pill_bg)
                }
                tile.root.setOnClickListener { invoke(action) }
            }
            repeat(columns - group.size) { row.addView(Space(context), LinearLayout.LayoutParams(0, 1, 1f)) }
        }
        val sites = shortcuts.sites()
        binding.shortcutGrid.removeAllViews()
        binding.shortcutGrid.isVisible = showSites
        icons?.cancel()
        if (!binding.shortcutGrid.isVisible) return
        val images = mutableListOf<Pair<HomeSite, ImageView>>()
        val count = columns
        val cells = sites.toMutableList<HomeSite?>()
        if (cells.size < HomeShortcuts.LIMIT) cells.add(null)
        cells.chunked(count).forEach { group ->
            val row = row(binding.shortcutGrid)
            group.forEach { site ->
                val tile = ItemHomeWebsiteBinding.inflate(inflater, row, true)
                if (site == null) {
                    tile.websiteName.isVisible = false
                    tile.root.contentDescription = context.getString(R.string.homeSiteAdd)
                    tile.favicon.setImageResource(CommonR.drawable.ic_add_24)
                    tile.favicon.setPadding(dp(9), dp(9), dp(9), dp(9))
                    tile.favicon.setColorFilter(context.getColorFromAttr(CommonR.attr.daxColorPrimaryText))
                    tile.favicon.setBackgroundResource(R.drawable.dilobra_home_pill_bg)
                    tile.root.setOnClickListener { editShortcut() }
                    return@forEach
                }
                tile.websiteName.text = site.name
                tile.websiteName.isVisible = showNames
                tile.root.contentDescription = site.name
                tile.root.setOnClickListener { open(site.url) }
                tile.root.setOnLongClickListener {
                    editShortcut(site.name, site.url)
                    true
                }
                images.add(site to tile.favicon)
            }
            repeat(count - group.size) { row.addView(Space(context), LinearLayout.LayoutParams(0, 1, 1f)) }
        }
        icons = scope.launch {
            images.forEach { (site, image) ->
                launch {
                    val icon = shortcutIcon(site.url) ?: if (fetching.isFaviconsFetchingEnabled) {
                        val origin = site.url.toUri().buildUpon().scheme("https").path("").clearQuery().fragment(null).build()
                        origin.touchFaviconLocation()?.let { downloader.getFaviconFromUrl(it) }
                            ?: origin.faviconLocation()?.let { downloader.getFaviconFromUrl(it) }
                    } else null
                    if (icon != null) image.setImageBitmap(icon)
                }
            }
        }
    }

    private fun row(parent: LinearLayout) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        parent.addView(this, LinearLayout.LayoutParams(-1, -2))
    }

    private val editor = HomeEditor(context, pages, scope, dispatchers, {}, ::refresh)

    fun editShortcut(name: String = "", url: String = "") = editor.editShortcut(name, url)

    fun showWallpaper(target: ImageView): Boolean {
        val preset = prefs.getInt("preset", -1)
        HomeEditor.wallpapers.getOrNull(preset)?.let {
            target.isVisible = true
            Glide.with(target).load(it).centerCrop().into(target)
            return true
        }
        val version = prefs.getLong("wallpaper", 0)
        if (version == 0L) {
            Glide.with(target).clear(target)
            return false
        }
        target.isVisible = true
        Glide.with(target).load(wallpaper)
            .signature(ObjectKey(version))
            .diskCacheStrategy(DiskCacheStrategy.NONE)
            .centerCrop()
            .into(target)
        return true
    }

    fun release() {
        icons?.cancel()
    }
}

internal class HomeEditor(
    private val context: Context,
    private val pages: BrowserPages,
    private val scope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val chooseImage: () -> Unit,
    private val refresh: () -> Unit,
) {
    companion object {
        val wallpapers = listOf(
            R.drawable.dilobra_wall_mist,
            R.drawable.dilobra_wall_moon,
            R.drawable.dilobra_wall_silk,
            R.drawable.dilobra_wall_tide,
            R.drawable.dilobra_wall_dunes,
        )
    }

    private val inflater = LayoutInflater.from(context)
    private val prefs = context.getSharedPreferences("dilobra_home", Context.MODE_PRIVATE)
    private val shortcuts = HomeShortcuts(prefs)
    private val wallpaper = File(context.noBackupFilesDir, "home-wallpaper.jpg")
    private val defaults = listOf(HomeAction.AI.name, HomeAction.FIRE.name)
    private val columns get() = prefs.getInt("columns", 4).coerceIn(3, 5)
    private val showNames get() = prefs.getBoolean("names", false)
    private val showSites get() = prefs.getBoolean(HomeShortcuts.SHOW_SITES, true)

    private fun selected() = prefs.getString("actions", null)?.split(',')?.filter { it.isNotBlank() } ?: defaults

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private fun row(parent: LinearLayout) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        parent.addView(this, LinearLayout.LayoutParams(-1, -2))
    }

    private var refreshSettings: (() -> Unit)? = null

    fun customize() {
        val body = pages.column()
        val label = { id: Int -> context.getString(id) }
        fun section(id: Int) {
            body.addView(pages.text(label(id), 14, true).apply { setPadding(dp(8), dp(18), dp(8), dp(6)) })
        }
        fun option(title: String, switch: Boolean? = null, clicked: () -> Unit) {
            if (switch != null) {
                val option = RowDilobraActionBinding.inflate(inflater, body, true)
                option.dragHandle.isVisible = false
                option.actionLabel.text = title
                option.actionLabel.textSize = 16f
                option.actionSwitch.contentDescription = title
                option.actionSwitch.isChecked = switch
                option.actionSwitch.setOnCheckedChangeListener { _, _ -> clicked() }
                option.root.setOnClickListener { option.actionSwitch.toggle() }
                return
            }
            val line = row(body)
            line.minimumHeight = dp(54)
            line.setPadding(dp(8), 0, dp(8), 0)
            line.setBackgroundResource(CommonR.drawable.selectable_item_rounded_corner_background)
            line.addView(pages.text(title), LinearLayout.LayoutParams(0, -2, 1f))
            line.addView(ImageView(context).apply {
                setImageResource(CommonR.drawable.ic_arrow_right_24)
                setColorFilter(context.getColorFromAttr(CommonR.attr.daxColorSecondaryIcon))
            })
            line.setOnClickListener { clicked() }
        }
        fun redraw() {
            body.removeAllViews()
            section(R.string.homeAppearance)
            option(label(R.string.homeWallpapers)) { wallpapersPage() }
            if (prefs.contains("wallpaper") || prefs.contains("preset")) {
                option(label(R.string.homeClearWallpaper)) {
                    prefs.edit {
                        remove("wallpaper")
                        remove("preset")
                    }
                    refresh()
                    scope.launch(dispatchers.io()) { AtomicFile(wallpaper).delete() }
                    redraw()
                }
            }
            option(label(R.string.homeActions)) {
                val labels = HomeAction.entries.associate { it.name to label(it.label) }
                val editor = ActionEditor(labels, selected(), defaults)
                val panel = editor.content(context)
                pages.show(
                    R.string.homeActions, panel,
                    pages.action(label(MenuR.string.dilobraActionReset)) { editor.reset(panel) },
                    pages.action(label(MenuR.string.dilobraActionSave)) {
                        prefs.edit { putString("actions", editor.selection().joinToString(",")) }
                        refresh()
                        pages.back()
                    },
                    scroll = false,
                )
            }
            section(R.string.homeWebsites)
            option(label(R.string.homeSitesShow), showSites) {
                prefs.edit { putBoolean(HomeShortcuts.SHOW_SITES, !showSites) }
                refresh()
                redraw()
            }
            if (showSites) {
                option(label(R.string.homeLabelShow), showNames) {
                    prefs.edit { putBoolean("names", !showNames) }
                    refresh()
                }
                val layout = row(body)
                layout.addView(pages.text(label(R.string.homeColumns)).apply {
                    setPadding(dp(8), 0, 0, 0)
                }, LinearLayout.LayoutParams(0, -2, 1f))
                for (count in 3..5) {
                    layout.addView(pages.action(count.toString()) {
                        prefs.edit { putInt("columns", count) }
                        refresh()
                        redraw()
                    }.apply {
                        isSelected = count == columns
                        contentDescription = context.getString(R.string.homeColumnOption, count)
                        if (isSelected) setBackgroundResource(R.drawable.dilobra_home_pill_bg)
                    }, dp(48), dp(48))
                }
            }
            val sites = shortcuts.sites()
            if (sites.size < HomeShortcuts.LIMIT) option(label(R.string.homeSiteAdd)) { editShortcut() }
            sites.forEach { site -> option(site.name) { editShortcut(site.name, site.url) } }
        }
        refreshSettings = { if (body.isAttachedToWindow) redraw() }
        redraw()
        pages.show(R.string.homeEditLayout, body)
    }

    fun editShortcut(name: String = "", url: String = "") {
        val sites = shortcuts.sites()
        val original = HomeShortcuts.address(url)
        val old = sites.firstOrNull { it.url == original }
        if (old == null && sites.size >= HomeShortcuts.LIMIT) {
            Toast.makeText(context, R.string.homeSiteLimit, Toast.LENGTH_LONG).show()
            return
        }
        val form = DialogHomeWebsiteBinding.inflate(inflater)
        val suggestedName = name.ifBlank { original?.let { Uri.parse(it).host }.orEmpty() }
        form.websiteName.setText(old?.name ?: suggestedName.take(60))
        form.websiteUrl.setText(old?.url ?: url)
        fun finish() {
            pages.back()
            refresh()
            refreshSettings?.invoke()
        }
        if (old != null) {
            form.root.addView(pages.action(context.getString(R.string.homeSiteRemove)) {
                shortcuts.remove(old)
                finish()
            }.apply { setTextColor(context.getColorFromAttr(CommonR.attr.daxColorDestructive)) })
        }
        val save = pages.action(context.getString(R.string.homeSiteSave)) {
            val result = shortcuts.save(form.websiteName.text.toString(), form.websiteUrl.text.toString(), old?.url)
            when (result) {
                HomeShortcuts.Result.INVALID_NAME -> form.websiteName.error = context.getString(R.string.homeSiteNameError)
                HomeShortcuts.Result.INVALID_ADDRESS -> form.websiteUrl.error = context.getString(R.string.homeSiteAddressError)
                HomeShortcuts.Result.DUPLICATE -> form.websiteUrl.error = context.getString(R.string.homeSiteDuplicate)
                HomeShortcuts.Result.LIMIT -> form.websiteUrl.error = context.getString(R.string.homeSiteLimit)
                HomeShortcuts.Result.SAVED -> finish()
            }
        }
        form.websiteUrl.setOnEditorActionListener { _, action, _ ->
            action == android.view.inputmethod.EditorInfo.IME_ACTION_DONE && save.performClick()
        }
        pages.show(if (old == null) R.string.homeSiteAdd else R.string.homeSiteEdit, form.root, save)
    }

    private fun wallpapersPage() {
        val body = pages.column()
        val names = context.resources.getStringArray(R.array.wallpaperNames)
        val active = prefs.getInt("preset", -1)
        body.addView(pages.action(context.getString(R.string.homeChooseWallpaper)) {
            pages.back()
            chooseImage()
        })
        wallpapers.indices.chunked(2).forEach { pair ->
            val line = row(body)
            pair.forEach { index ->
                val tile = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    isSelected = active == index
                    setBackgroundResource(R.drawable.dilobra_strip_tab)
                    contentDescription = names[index]
                    isFocusable = true
                    setOnClickListener {
                        prefs.edit { putInt("preset", index) }
                        refresh()
                        pages.back()
                        refreshSettings?.invoke()
                    }
                }
                val cover = ImageView(context).apply {
                    background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(context.getColorFromAttr(CommonR.attr.daxColorSurface))
                    }
                    clipToOutline = true
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                Glide.with(cover).load(wallpapers[index]).centerCrop().into(cover)
                tile.addView(cover, -1, dp(200))
                tile.addView(pages.text(names[index], 14, active == index).apply {
                    gravity = Gravity.CENTER
                    minimumHeight = dp(36)
                }, -1, -2)
                line.addView(tile, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
            if (pair.size == 1) line.addView(Space(context), LinearLayout.LayoutParams(0, 1, 1f))
        }
        pages.show(R.string.homeWallpapers, body)
    }

    fun importWallpaper(uri: Uri) {
        scope.launch {
            try {
                withContext(dispatchers.io()) {
                    require(uri.scheme == "content")
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val size = info.size
                        val largest = maxOf(size.width, size.height)
                        if (largest > 2048) {
                            decoder.setTargetSize(
                                maxOf(1, (size.width.toLong() * 2048 / largest).toInt()),
                                maxOf(1, (size.height.toLong() * 2048 / largest).toInt()),
                            )
                        }
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                    val output = AtomicFile(wallpaper)
                    val stream = output.startWrite()
                    try {
                        if (!bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, stream)) throw IOException()
                        output.finishWrite(stream)
                    } catch (error: Exception) {
                        output.failWrite(stream)
                        throw error
                    } finally {
                        bitmap.recycle()
                    }
                }
                prefs.edit {
                    remove("preset")
                    putLong("wallpaper", System.currentTimeMillis())
                }
                refresh()
                refreshSettings?.invoke()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(context, R.string.homeImageFailure, Toast.LENGTH_LONG).show()
            }
        }
    }

}
