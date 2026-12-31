package com.duckduckgo.app.browser.newtab

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.text.TextUtils
import android.util.AtomicFile
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.core.view.isVisible
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.signature.ObjectKey
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.DialogHomeWebsiteBinding
import com.duckduckgo.app.browser.databinding.ItemHomeWebsiteBinding
import com.duckduckgo.app.browser.databinding.ViewHomeShortcutsBinding
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.browser.ui.browsermenu.ActionEditor
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.text.DaxTextView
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
    private val binding: ViewHomeShortcutsBinding,
    private val scope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val favicons: FaviconManager,
    private val open: (String) -> Unit,
    private val invoke: (HomeAction) -> Unit,
    private val available: (HomeAction) -> Boolean,
    private val chooseImage: () -> Unit,
    private val updateArtwork: () -> Unit,
) {
    private val context = binding.root.context
    private val inflater = LayoutInflater.from(context)
    private val prefs = context.getSharedPreferences("dilobra_home", Context.MODE_PRIVATE)
    private val shortcuts = HomeShortcuts(prefs)
    private val wallpaper = File(context.noBackupFilesDir, "home-wallpaper.jpg")
    private val defaults = listOf(HomeAction.AI.name, HomeAction.FIRE.name)
    private var icons: Job? = null
    private var dialog: AlertDialog? = null
    private var loaded: Map<String, *>? = null
    private var lastActions = emptyList<String>()
    private val columns get() = prefs.getInt("columns", 4).coerceIn(3, 5)
    private val showNames get() = prefs.getBoolean("names", true)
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
        binding.customizeHome.setOnClickListener { customize() }
        binding.quickActions.removeAllViews()
        enabled.chunked(2).forEach { pair ->
            val row = row(binding.quickActions)
            pair.forEach { action ->
                row.addView(DaxTextView(context).apply {
                    setText(action.label)
                    textSize = 14f
                    gravity = Gravity.CENTER
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    minimumHeight = dp(48)
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    setBackgroundResource(R.drawable.dilobra_home_pill_bg)
                    val icon = context.getDrawable(action.icon)?.mutate()
                    if (action != HomeAction.AI) icon?.setTint(context.getColorFromAttr(CommonR.attr.daxColorPrimaryText))
                    icon?.setBounds(0, 0, dp(21), dp(21))
                    setCompoundDrawablesRelative(icon, null, null, null)
                    compoundDrawablePadding = dp(6)
                    setOnClickListener { invoke(action) }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
        }
        val sites = shortcuts.sites()
        binding.addSite.setText(if (sites.size == HomeShortcuts.LIMIT) R.string.homeSiteEdit else R.string.homeSiteAdd)
        binding.addSite.setOnClickListener {
            if (sites.size == HomeShortcuts.LIMIT) manageSites(sites) else editShortcut()
        }
        binding.shortcutGrid.removeAllViews()
        binding.shortcutGrid.isVisible = showSites && sites.isNotEmpty()
        icons?.cancel()
        if (!binding.shortcutGrid.isVisible) return
        val images = mutableListOf<Pair<HomeSite, ImageView>>()
        val count = columns
        sites.chunked(count).forEach { group ->
            val row = row(binding.shortcutGrid)
            group.forEach { site ->
                val tile = ItemHomeWebsiteBinding.inflate(inflater, row, true)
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
                launch { favicons.loadToViewMaybeFromRemoteWithPlaceholder(site.url, image, site.name) }
            }
        }
    }

    private fun row(parent: LinearLayout) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        parent.addView(this, LinearLayout.LayoutParams(-1, -2))
    }

    fun customize() {
        val sites = shortcuts.sites()
        val options = buildList<Pair<String, () -> Unit>> {
            add(context.getString(R.string.homeActions) to {
                val labels = HomeAction.entries.associate { it.name to context.getString(it.label) }
                dialog = ActionEditor(labels, selected(), defaults).show(context, context.getString(R.string.homeActions)) { items ->
                    prefs.edit { putString("actions", items.joinToString(",")) }
                    refresh()
                }
            })
            add(context.getString(R.string.homeChooseWallpaper) to chooseImage)
            if (prefs.contains("wallpaper")) {
                add(context.getString(R.string.homeClearWallpaper) to {
                    prefs.edit { remove("wallpaper") }
                    updateArtwork()
                    scope.launch(dispatchers.io()) { AtomicFile(wallpaper).delete() }
                })
            }
            if (sites.isNotEmpty()) add(context.getString(R.string.homeSiteEdit) to { manageSites(sites) })
            add(context.getString(R.string.homeColumnSetting, columns) to { chooseColumns() })
            add(context.getString(if (showNames) R.string.homeLabelHide else R.string.homeLabelShow) to {
                prefs.edit { putBoolean("names", !showNames) }
                refresh()
            })
            add(context.getString(if (showSites) R.string.homeSitesHide else R.string.homeSitesShow) to {
                prefs.edit { putBoolean(HomeShortcuts.SHOW_SITES, !showSites) }
                refresh()
            })
        }
        dialog = AlertDialog.Builder(context).setTitle(R.string.homeEditLayout)
            .setItems(options.map { it.first }.toTypedArray()) { _, index -> options[index].second() }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun manageSites(sites: List<HomeSite>) {
        dialog = AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.homeSiteCount, sites.size))
            .setItems(sites.map { it.name }.toTypedArray()) { _, index -> editShortcut(sites[index].name, sites[index].url) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun chooseColumns() {
        dialog = AlertDialog.Builder(context)
            .setSingleChoiceItems((3..5).map { context.getString(R.string.homeColumnOption, it) }.toTypedArray(), columns - 3) { d, i ->
                prefs.edit { putInt("columns", i + 3) }
                refresh()
                d.dismiss()
            }.show()
    }

    fun editShortcut(name: String = "", url: String = "") {
        val sites = shortcuts.sites()
        val original = HomeShortcuts.address(url)
        val old = sites.firstOrNull { it.url == original }
        if (old == null && sites.size >= HomeShortcuts.LIMIT) {
            Toast.makeText(context, R.string.homeSiteLimit, Toast.LENGTH_LONG).show()
            manageSites(sites)
            return
        }
        val form = DialogHomeWebsiteBinding.inflate(inflater)
        val suggestedName = name.ifBlank { original?.let { Uri.parse(it).host }.orEmpty() }
        form.websiteName.setText(old?.name ?: suggestedName.take(60))
        form.websiteUrl.setText(old?.url ?: url)
        val editor = AlertDialog.Builder(context)
            .setTitle(if (old == null) R.string.homeSiteAdd else R.string.homeSiteEdit)
            .setView(form.root)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.homeSiteSave, null)
        if (old != null) {
            editor.setNeutralButton(R.string.homeSiteRemove) { _, _ ->
                shortcuts.remove(old)
                refresh()
            }
        }
        val shown = editor.show()
        dialog = shown
        shown.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val result = shortcuts.save(form.websiteName.text.toString(), form.websiteUrl.text.toString(), old?.url)
            when (result) {
                HomeShortcuts.Result.INVALID_NAME -> form.websiteName.error = context.getString(R.string.homeSiteNameError)
                HomeShortcuts.Result.INVALID_ADDRESS -> form.websiteUrl.error = context.getString(R.string.homeSiteAddressError)
                HomeShortcuts.Result.DUPLICATE -> form.websiteUrl.error = context.getString(R.string.homeSiteDuplicate)
                HomeShortcuts.Result.LIMIT -> form.websiteUrl.error = context.getString(R.string.homeSiteLimit)
                HomeShortcuts.Result.SAVED -> {
                    shown.dismiss()
                    refresh()
                    Toast.makeText(context, R.string.homeSiteSaved, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun showWallpaper(target: ImageView): Boolean {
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
                prefs.edit { putLong("wallpaper", System.currentTimeMillis()) }
                updateArtwork()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(context, R.string.homeImageFailure, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun release() {
        icons?.cancel()
        dialog?.dismiss()
    }
}
