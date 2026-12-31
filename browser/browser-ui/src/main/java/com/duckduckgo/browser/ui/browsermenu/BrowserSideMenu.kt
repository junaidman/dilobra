// Modified for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
/*
 * Copyright (c) 2025 DuckDuckGo
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.duckduckgo.browser.ui.browsermenu

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.Window
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatDialog
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.lifecycle.coroutineScope
import com.bumptech.glide.Glide
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.menu.TopInContextSection
import com.duckduckgo.browser.ui.R
import com.duckduckgo.browser.ui.databinding.BrowserSideMenuBinding
import com.duckduckgo.common.ui.view.MenuActionButtonView
import com.duckduckgo.common.ui.view.MenuItemView
import com.duckduckgo.common.ui.view.MenuItemViewSize
import com.duckduckgo.common.ui.view.StatusIndicatorView
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.mobile.android.R.drawable
import kotlinx.coroutines.launch

class BrowserSideMenu(
    private val context: Context,
    private val faviconManager: FaviconManager,
    private val onDismissListener: () -> Unit,
    private val onMenuItemClickListener: () -> Unit,
    private val topInContextSections: Collection<TopInContextSection> = emptyList(),
    private val currentUrl: Uri? = null,
) : AppCompatDialog(context) {
    private val binding = BrowserSideMenuBinding.inflate(LayoutInflater.from(context))
    private val prefs = context.getSharedPreferences("dilobra_sidebar", Context.MODE_PRIVATE)
    private val savedOrder = prefs.getString("rows", null)?.split(',')?.filter { it.isNotEmpty() }

    init {
        supportRequestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(binding.root)
        setCanceledOnTouchOutside(true)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.END or Gravity.CENTER_VERTICAL)
            setDimAmount(0.34f)
            setWindowAnimations(R.style.DilobraSidePanelAnimation)
        }
        binding.includeVpnMenuItem.vpnMenuItem.findViewById<MenuItemView>(R.id.menuItemView)
            .setSize(MenuItemViewSize.MEDIUM)
        addTopInContextSections()
        setOnCancelListener { onDismissListener() }
    }

    override fun onStart() {
        super.onStart()
        val metrics = context.resources.displayMetrics
        val config = context.resources.configuration
        val width = (config.screenWidthDp * metrics.density).toInt().takeIf { it > 0 } ?: metrics.widthPixels
        val height = (config.screenHeightDp * metrics.density).toInt().takeIf { it > 0 } ?: metrics.heightPixels
        window?.apply {
            attributes = attributes.apply { x = (12 * metrics.density).toInt() }
            setLayout(minOf((300 * metrics.density).toInt(), (width * 0.76f).toInt()), (height * 0.88f).toInt())
        }
    }

    private val menuItemsContainer: LinearLayout
        get() = binding.menuItemsContainer

    private val menuActionItemsContainer: LinearLayout
        get() = binding.menuActionItemsContainer

    val backMenuItem: MenuActionButtonView
        get() = binding.backMenuItem

    val forwardMenuItem: MenuActionButtonView
        get() = binding.forwardMenuItem

    val newTabMenuItem: MenuActionButtonView
        get() = binding.newTabMenuItem

    val newDuckChatMenuItem: MenuItemView
        get() = binding.newDuckChatMenuItem

    val settingsMenuItem: MenuActionButtonView
        get() = binding.settingsMenuItem

    val refreshActionMenuItem: MenuActionButtonView
        get() = binding.refreshActionMenuItem

    val defaultBrowserMenuItem: View
        get() = binding.includeDefaultBrowserMenuItem.defaultBrowserMenuItem

    val printPageMenuItem: MenuItemView
        get() = binding.printPageMenuItem

    val downloadPdfMenuItem: MenuItemView
        get() = binding.downloadPdfMenuItem

    val vpnMenuItem: View
        get() = binding.includeVpnMenuItem.vpnMenuItem

    val bookmarksMenuItem: MenuItemView
        get() = binding.bookmarksMenuItem

    val historyMenuItem: MenuItemView
        get() = binding.historyMenuItem

    val addBookmarksMenuItem: MenuItemView
        get() = binding.addBookmarksMenuItem

    val fireproofWebsiteMenuItem: MenuItemView
        get() = binding.fireproofWebsiteMenuItem

    val findInPageMenuItem: MenuItemView
        get() = binding.findInPageMenuItem

    val autofillMenuItem: MenuItemView
        get() = binding.autofillMenuItem

    val createAliasMenuItem: MenuItemView
        get() = binding.createAliasMenuItem

    val downloadsMenuItem: MenuItemView
        get() = binding.downloadsMenuItem

    val homeShortcutMenuItem get() = binding.homeShortcutMenuItem
    val translateMenuItem get() = binding.translateMenuItem
    val readerMenuItem get() = binding.readerMenuItem
    val recentTabsMenuItem get() = binding.recentTabsMenuItem

    val sharePageMenuItem: MenuItemView
        get() = binding.sharePageMenuItem

    val addToHomeMenuItem: MenuItemView
        get() = binding.addToHomeMenuItem

    val privacyProtectionMenuItem: MenuItemView
        get() = binding.privacyProtectionMenuItem

    val changeBrowserModeMenuItem: MenuItemView
        get() = binding.changeBrowsingModeMenuItem

    val refreshMenuItem: MenuItemView
        get() = binding.refreshMenuItem

    val openInAppMenuItem: MenuItemView
        get() = binding.openInAppMenuItem

    val openInDdgBrowserMenuItem: MenuItemView
        get() = binding.openInDdgBrowserMenuItem

    val runningInDdgBrowserMenuItem: MenuItemView
        get() = binding.runningInDdgBrowserMenuItem

    val privateTabMenuItem: MenuItemView
        get() = binding.privateTabMenuItem

    val fireMenuItem: MenuItemView
        get() = binding.fireMenuItem

    val internalFeedbackMenuItem: MenuItemView
        get() = binding.internalFeedbackMenuItem

    fun render(viewState: BrowserMenuViewState, showPrivateTab: Boolean = false, regularTab: Boolean = true) {
        hideAllMenuItems()
        showCommonItems()
        when (viewState) {
            is BrowserMenuViewState.Browser -> renderBrowserMenu(viewState)
            is BrowserMenuViewState.NewTabPage -> renderNewTabPageMenu(viewState)
            is BrowserMenuViewState.CustomTabs -> renderCustomTabsMenu(viewState)
            is BrowserMenuViewState.DuckAi -> renderDuckAiMenu(viewState)
        }

        val custom = viewState is BrowserMenuViewState.CustomTabs
        val webPage = viewState is BrowserMenuViewState.Browser && !viewState.isSSLError &&
            (currentUrl?.scheme == "https" || currentUrl?.scheme == "http")
        privateTabMenuItem.isVisible = !custom && showPrivateTab
        readerMenuItem.isVisible = webPage && viewState is BrowserMenuViewState.Browser && !viewState.showDownloadPdfMenuItem
        translateMenuItem.isVisible = readerMenuItem.isVisible
        homeShortcutMenuItem.isVisible = webPage && regularTab
        recentTabsMenuItem.isVisible = !custom
        if (!custom && savedOrder != null) {
            editable.forEach { (key, row) -> if (key !in savedOrder) row.gone() }
            binding.librarySectionDivider.gone()
            binding.privacyToolsSectionDivider.gone()
            binding.utilitiesSectionDivider.gone()
            binding.urlPageActionsSectionDivider.isVisible = true
        }
    }

    // Stable names are persisted independently of translations and generated resource IDs.
    private val editable by lazy {
        linkedMapOf(
            "default" to defaultBrowserMenuItem,
            "translate" to translateMenuItem,
            "reader" to readerMenuItem,
            "home" to homeShortcutMenuItem,
            "pdf" to downloadPdfMenuItem,
            "refresh" to refreshMenuItem,
            "save" to addBookmarksMenuItem,
            "share" to sharePageMenuItem,
            "pin" to addToHomeMenuItem,
            "find" to findInPageMenuItem,
            "desktop" to changeBrowserModeMenuItem,
            "open" to openInAppMenuItem,
            "tabs" to recentTabsMenuItem,
            "ai" to newDuckChatMenuItem,
            "private" to privateTabMenuItem,
            "bookmarks" to bookmarksMenuItem,
            "history" to historyMenuItem,
            "passwords" to autofillMenuItem,
            "downloads" to downloadsMenuItem,
            "vpn" to vpnMenuItem,
            "alias" to createAliasMenuItem,
            "fireproof" to fireproofWebsiteMenuItem,
            "fire" to fireMenuItem,
            "protection" to privacyProtectionMenuItem,
            "print" to printPageMenuItem,
        )
    }

    init {
        savedOrder?.distinct()?.mapNotNull { editable[it] }?.let { rows ->
            rows.forEach(menuItemsContainer::removeView)
            val first = menuItemsContainer.indexOfChild(binding.topInContextSectionDivider) + 1
            rows.forEachIndexed { index, row -> menuItemsContainer.addView(row, first + index) }
        }
    }

    fun release() = dismiss()

    companion object {
        private val labels = linkedMapOf(
            "default" to R.string.browserMenuSetAsDefaultBrowser,
            "translate" to R.string.dilobraMenuTranslate,
            "reader" to R.string.dilobraMenuReader,
            "home" to R.string.dilobraMenuAddHome,
            "pdf" to R.string.browserMenuDownloadPdf,
            "refresh" to R.string.browserMenuRefresh,
            "save" to R.string.browserMenuAddBookmark,
            "share" to R.string.browserMenuShare,
            "pin" to R.string.dilobraMenuPinDevice,
            "find" to R.string.browserMenuFindInPage,
            "desktop" to R.string.browserMenuDesktopSite,
            "open" to R.string.browserMenuOpenAppLink,
            "tabs" to R.string.dilobraMenuRecent,
            "ai" to R.string.browserMenuDuckChat,
            "private" to R.string.dilobraOpenPrivateTab,
            "bookmarks" to R.string.browserMenuBookmarks,
            "history" to R.string.browserMenuHistory,
            "passwords" to R.string.browserMenuAutofill,
            "downloads" to R.string.browserMenuDownloads,
            "vpn" to R.string.browserMenuVPN,
            "alias" to R.string.browserMenuEmailAlias,
            "fireproof" to R.string.browserMenuFireproofSite,
            "fire" to R.string.browserMenuFireTabsData,
            "protection" to R.string.browserMenuDisablePrivacyProtection,
            "print" to R.string.browserMenuPrintSite,
        )

        fun menuEditor(context: Context): ActionEditor {
            val defaults = labels.keys.toList()
            val selected = context.getSharedPreferences("dilobra_sidebar", Context.MODE_PRIVATE)
                .getString("rows", null)?.split(',')?.filter { it in labels } ?: defaults
            return ActionEditor(labels.mapValues { context.getString(it.value) }, selected, defaults)
        }
    }

    /**
     * Adds the contributed top-of-menu sections (if any) into their container, and keeps the single
     * trailing divider shown only while at least one section is visible.
     */
    private fun addTopInContextSections() {
        val url = currentUrl ?: return
        topInContextSections.forEach { section ->
            binding.topInContextSection.addView(section.getView(url, context) { onContributedItemClicked() })
        }
        binding.topInContextSection.viewTreeObserver.addOnGlobalLayoutListener {
            val shouldShow = binding.topInContextSection.isVisible && binding.topInContextSection.children.any { it.isVisible }
            if (binding.topInContextSectionDivider.isVisible != shouldShow) {
                binding.topInContextSectionDivider.isVisible = shouldShow
            }
        }
    }

    private fun onContributedItemClicked() {
        onMenuItemClickListener()
        dismiss()
    }

    fun onMenuItemClicked(view: View, onClick: () -> Unit) {
        view.setOnClickListener {
            onMenuItemClickListener()
            onClick()
            dismiss()
        }
    }

    fun onMenuItemLongClicked(menuView: View, onClick: () -> Unit) {
        menuView.setOnLongClickListener {
            onClick()
            dismiss()
            true
        }
    }

    private fun hideAllMenuItems() {
        menuItemsContainer.children.forEach { menuItem ->
            menuItem.gone()
        }
    }

    private fun showCommonItems() {
        menuActionItemsContainer.isVisible = true
        newTabMenuItem.isVisible = true
        newDuckChatMenuItem.isVisible = true
        settingsMenuItem.isVisible = true
        refreshActionMenuItem.isVisible = false
        bookmarksMenuItem.isVisible = true
        historyMenuItem.isVisible = true
        downloadsMenuItem.isVisible = true
    }

    private fun renderBrowserMenu(viewState: BrowserMenuViewState.Browser) {
        binding.topInContextSection.isVisible = true
        backMenuItem.isEnabled = viewState.canGoBack
        forwardMenuItem.isEnabled = viewState.canGoForward
        newDuckChatMenuItem.isEnabled = viewState.showDuckChatOption || viewState.showDuckAiSection
        newDuckChatMenuItem.isVisible = newDuckChatMenuItem.isEnabled
        newTabMenuItem.isEnabled = true
        settingsMenuItem.isEnabled = true

        refreshMenuItem.isVisible = true
        defaultBrowserMenuItem.isVisible = viewState.showSelectDefaultBrowserMenuItem
        printPageMenuItem.isVisible = viewState.canPrintPage
        downloadPdfMenuItem.isVisible = viewState.showDownloadPdfMenuItem
        sharePageMenuItem.isVisible = viewState.canSharePage
        openInAppMenuItem.isVisible = viewState.hasPreviousAppLink
        openInDdgBrowserMenuItem.isVisible = false
        runningInDdgBrowserMenuItem.isVisible = false

        addBookmarksMenuItem.isVisible = viewState.canSaveSite
        val bookmarkLabel = context.getString(if (viewState.isBookmark) R.string.browserMenuEditBookmark else R.string.browserMenuAddBookmark)
        addBookmarksMenuItem.label(bookmarkLabel)
        addBookmarksMenuItem.setIcon(if (viewState.isBookmark) drawable.ic_bookmark_solid_24 else drawable.ic_bookmark_24)

        fireproofWebsiteMenuItem.isVisible = viewState.canFireproofSite
        val fireproofLabel = context.getString(
            if (viewState.isFireproofWebsite) {
                R.string.browserMenuRemoveFireproofing
            } else {
                R.string.browserMenuFireproofSite
            },
        )
        fireproofWebsiteMenuItem.label(fireproofLabel)
        fireproofWebsiteMenuItem.setIcon(if (viewState.isFireproofWebsite) drawable.ic_fireproof_solid_24 else drawable.ic_fireproof_24)

        createAliasMenuItem.isVisible = viewState.isEmailSignedIn

        changeBrowserModeMenuItem.isVisible = viewState.canChangeBrowsingMode
        val changeBrowserLabel = context.getString(
            if (viewState.isDesktopBrowsingMode) {
                R.string.browserMenuMobileSite
            } else {
                R.string.browserMenuDesktopSite
            },
        )
        changeBrowserModeMenuItem.label(changeBrowserLabel)
        changeBrowserModeMenuItem.setIcon(
            if (viewState.isDesktopBrowsingMode) drawable.ic_device_mobile_24 else drawable.ic_device_desktop_24,
        )

        findInPageMenuItem.isVisible = viewState.canFindInPage
        addToHomeMenuItem.isVisible = viewState.addToHomeVisible && viewState.addToHomeEnabled
        privacyProtectionMenuItem.isVisible = viewState.canChangePrivacyProtection
        val privacyProtectionLabel = context.getText(
            if (viewState.isPrivacyProtectionDisabled) {
                R.string.browserMenuEnablePrivacyProtection
            } else {
                R.string.browserMenuDisablePrivacyProtection
            },
        ).toString()
        privacyProtectionMenuItem.label(privacyProtectionLabel)
        privacyProtectionMenuItem.setIcon(
            if (viewState.isPrivacyProtectionDisabled) drawable.ic_shield_24 else drawable.ic_shield_disabled_24,
        )

        autofillMenuItem.isVisible = viewState.showAutofill

        renderPageContextHeader(viewState.pageContextHeader)
        renderVpnMenu(viewState.vpnMenuState)
        fireMenuItem.isVisible = viewState.showFireMenuItem
        downloadsMenuItem.badgeCount = viewState.newDownloadCount
        renderInternalFeedbackSection(viewState.showInternalFeedback)

        binding.urlPageActionsSectionDivider.isVisible = true
        binding.librarySectionDivider.isVisible = true
        val hasMinOnePrivacyItem =
            viewState.showFireMenuItem || viewState.canFireproofSite || viewState.isEmailSignedIn || viewState.vpnMenuState != VpnMenuState.Hidden
        binding.privacyToolsSectionDivider.isVisible = hasMinOnePrivacyItem
        binding.utilitiesSectionDivider.isVisible = true
        binding.customTabsMenuDivider.isVisible = false
    }

    private fun renderNewTabPageMenu(viewState: BrowserMenuViewState.NewTabPage) {
        binding.menuHeader.root.isVisible = false

        backMenuItem.isEnabled = false
        forwardMenuItem.isEnabled = viewState.canGoForward
        newTabMenuItem.isEnabled = true
        newDuckChatMenuItem.isEnabled = viewState.showDuckChatOption || viewState.showDuckAiSection
        newDuckChatMenuItem.isVisible = newDuckChatMenuItem.isEnabled
        settingsMenuItem.isEnabled = true

        refreshMenuItem.isVisible = false
        autofillMenuItem.isVisible = viewState.showAutofill
        downloadsMenuItem.isVisible = true
        downloadsMenuItem.badgeCount = viewState.newDownloadCount
        renderVpnMenu(viewState.vpnMenuState)
        createAliasMenuItem.isVisible = viewState.isEmailSignedIn
        fireMenuItem.isVisible = viewState.showFireMenuItem
        renderInternalFeedbackSection(viewState.showInternalFeedback)

        binding.urlPageActionsSectionDivider.isVisible = false
        binding.librarySectionDivider.isVisible = true
        binding.privacyToolsSectionDivider.isVisible =
            viewState.showFireMenuItem || viewState.isEmailSignedIn || viewState.vpnMenuState != VpnMenuState.Hidden
        binding.utilitiesSectionDivider.isVisible = false
        binding.customTabsMenuDivider.isVisible = false
    }

    private fun renderCustomTabsMenu(viewState: BrowserMenuViewState.CustomTabs) {
        binding.topInContextSection.isVisible = true
        backMenuItem.isEnabled = viewState.canGoBack
        forwardMenuItem.isEnabled = viewState.canGoForward
        newTabMenuItem.isVisible = false
        newDuckChatMenuItem.isVisible = false
        settingsMenuItem.isVisible = false
        refreshActionMenuItem.isVisible = true

        refreshMenuItem.isVisible = false
        printPageMenuItem.isVisible = true
        sharePageMenuItem.isVisible = viewState.canSharePage
        findInPageMenuItem.isVisible = viewState.canFindInPage
        openInDdgBrowserMenuItem.isVisible = true
        runningInDdgBrowserMenuItem.isVisible = true

        val changeBrowserLabel = context.getString(
            if (viewState.isDesktopBrowsingMode) {
                R.string.browserMenuMobileSite
            } else {
                R.string.browserMenuDesktopSite
            },
        )
        changeBrowserModeMenuItem.label(changeBrowserLabel)
        changeBrowserModeMenuItem.isVisible = viewState.canChangeBrowsingMode

        bookmarksMenuItem.isVisible = false
        historyMenuItem.isVisible = false
        downloadsMenuItem.isVisible = false

        privacyProtectionMenuItem.isVisible = viewState.canChangePrivacyProtection
        val privacyProtectionLabel = context.getText(
            if (viewState.isPrivacyProtectionDisabled) {
                R.string.browserMenuEnablePrivacyProtection
            } else {
                R.string.browserMenuDisablePrivacyProtection
            },
        ).toString()
        privacyProtectionMenuItem.label(privacyProtectionLabel)
        privacyProtectionMenuItem.setIcon(
            if (viewState.isPrivacyProtectionDisabled) drawable.ic_shield_24 else drawable.ic_shield_disabled_24,
        )

        renderPageContextHeader(viewState.pageContextHeader)

        binding.urlPageActionsSectionDivider.isVisible = true
        binding.librarySectionDivider.isVisible = false
        binding.privacyToolsSectionDivider.isVisible = false
        binding.utilitiesSectionDivider.isVisible = true
        binding.customTabsMenuDivider.isVisible = true
    }

    private fun renderDuckAiMenu(viewState: BrowserMenuViewState.DuckAi) {
        backMenuItem.isVisible = false
        forwardMenuItem.isVisible = false
        newTabMenuItem.isEnabled = true
        newDuckChatMenuItem.isEnabled = true
        newDuckChatMenuItem.isVisible = true
        settingsMenuItem.isEnabled = true

        refreshMenuItem.isVisible = false
        // Duck.ai issues aren't site breakage, they go through the feedback flow instead
        privateTabMenuItem.isVisible = false
        printPageMenuItem.isVisible = viewState.canPrintPage
        autofillMenuItem.isVisible = viewState.showAutofill
        downloadsMenuItem.isVisible = true
        downloadsMenuItem.badgeCount = viewState.newDownloadCount
        renderPageContextHeader(viewState.pageContextHeader)

        renderVpnMenu(viewState.vpnMenuState)

        binding.urlPageActionsSectionDivider.isVisible = true
        binding.librarySectionDivider.isVisible = false
        binding.privacyToolsSectionDivider.isVisible = viewState.vpnMenuState != VpnMenuState.Hidden
        binding.utilitiesSectionDivider.isVisible = true
        binding.customTabsMenuDivider.isVisible = false
    }

    private fun renderInternalFeedbackSection(showInternalFeedback: Boolean) {
        binding.internalFeedbackSectionDivider.isVisible = showInternalFeedback
        internalFeedbackMenuItem.isVisible = showInternalFeedback
    }

    private fun renderPageContextHeader(pageContextHeaderState: PageContextHeaderState) {
        when (pageContextHeaderState) {
            is PageContextHeaderState.Visible -> {
                binding.menuHeader.root.isVisible = true
                binding.menuHeader.headerTitle.isVisible = !pageContextHeaderState.title.isNullOrBlank()
                binding.menuHeader.headerTitle.text = pageContextHeaderState.title
                binding.menuHeader.headerShortUrl.isVisible = true
                binding.menuHeader.headerShortUrl.text = pageContextHeaderState.shortUrl
                val serpLogoUrl = pageContextHeaderState.serpLogoUrl
                if (serpLogoUrl != null) {
                    Glide.with(binding.menuHeader.headerFavicon)
                        .asBitmap()
                        .load(serpLogoUrl)
                        .placeholder(drawable.ic_dax_icon)
                        .error(drawable.ic_dax_icon)
                        .into(binding.menuHeader.headerFavicon)
                } else if (pageContextHeaderState.isDuckDuckGo) {
                    binding.menuHeader.headerFavicon.setImageResource(drawable.ic_dax_icon)
                } else {
                    lifecycle.coroutineScope.launch {
                        faviconManager.loadToViewFromLocalWithPlaceholder(
                            tabId = pageContextHeaderState.tabId,
                            url = pageContextHeaderState.shortUrl,
                            view = binding.menuHeader.headerFavicon,
                        )
                    }
                }
                binding.menuHeader.headerCloseButton.setOnClickListener { performDismiss() }
            }
            is PageContextHeaderState.DuckAi -> {
                binding.menuHeader.root.isVisible = true
                binding.menuHeader.headerTitle.isVisible = !pageContextHeaderState.title.isNullOrBlank()
                binding.menuHeader.headerTitle.text = pageContextHeaderState.title
                binding.menuHeader.headerShortUrl.isVisible = true
                binding.menuHeader.headerShortUrl.text = context.getString(R.string.browserMenuDuckChat)
                binding.menuHeader.headerFavicon.setImageResource(drawable.ic_duck_ai_color_24)
                binding.menuHeader.headerCloseButton.setOnClickListener { performDismiss() }
            }
            is PageContextHeaderState.Error -> {
                binding.menuHeader.root.isVisible = true
                binding.menuHeader.headerTitle.isVisible = false
                binding.menuHeader.headerShortUrl.isVisible = true
                binding.menuHeader.headerShortUrl.text = pageContextHeaderState.shortUrl
                binding.menuHeader.headerFavicon.setImageResource(drawable.ic_globe_24)
                binding.menuHeader.headerCloseButton.setOnClickListener { performDismiss() }
            }
            PageContextHeaderState.Hidden -> {
                binding.menuHeader.root.isVisible = false
            }
        }
    }

    private fun renderVpnMenu(viewState: VpnMenuState) {
        when (viewState) {
            VpnMenuState.Hidden -> {
                vpnMenuItem.isVisible = false
            }
            VpnMenuState.NotSubscribed -> {
                vpnMenuItem.isVisible = true
                configureVpnMenuItemForNotSubscribed(
                    binding.includeVpnMenuItem.tryForFreePill,
                    binding.includeVpnMenuItem.statusIndicator,
                    binding.includeVpnMenuItem.menuItemView,
                )
            }
            VpnMenuState.NotSubscribedNoPill -> {
                vpnMenuItem.isVisible = true
                configureVpnMenuItemForNotSubscribedNoPill(
                    binding.includeVpnMenuItem.tryForFreePill,
                    binding.includeVpnMenuItem.statusIndicator,
                    binding.includeVpnMenuItem.menuItemView,
                )
            }
            is VpnMenuState.Subscribed -> {
                vpnMenuItem.isVisible = true
                configureVpnMenuItemForSubscribed(
                    binding.includeVpnMenuItem.tryForFreePill,
                    binding.includeVpnMenuItem.statusIndicator,
                    binding.includeVpnMenuItem.menuItemView,
                    viewState.isVpnEnabled,
                )
            }
        }
    }

    private fun configureVpnMenuItemForNotSubscribed(
        tryForFreePill: View,
        statusIndicator: StatusIndicatorView,
        menuItemView: MenuItemView,
    ) {
        tryForFreePill.isVisible = true
        statusIndicator.isVisible = false
        menuItemView.setIcon(drawable.ic_vpn_unlocked_24)
    }

    private fun configureVpnMenuItemForNotSubscribedNoPill(
        tryForFreePill: View,
        statusIndicator: StatusIndicatorView,
        menuItemView: MenuItemView,
    ) {
        tryForFreePill.isVisible = false
        statusIndicator.isVisible = false
        menuItemView.setIcon(drawable.ic_vpn_unlocked_24)
    }

    private fun configureVpnMenuItemForSubscribed(
        tryForFreePill: View,
        statusIndicator: StatusIndicatorView,
        menuItemView: MenuItemView,
        isVpnEnabled: Boolean,
    ) {
        tryForFreePill.isVisible = false
        statusIndicator.isVisible = true
        statusIndicator.setStatus(isVpnEnabled)

        val iconRes = if (isVpnEnabled) drawable.ic_vpn_24 else drawable.ic_vpn_unlocked_24
        menuItemView.setIcon(iconRes)
    }

    private fun performDismiss() {
        onDismissListener()
        dismiss()
    }
}
