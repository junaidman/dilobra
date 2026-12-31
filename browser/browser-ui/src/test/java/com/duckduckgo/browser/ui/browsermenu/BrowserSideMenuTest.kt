// Modified for Dilobra on 2026-12-31. See NOTICE for licensing and attribution.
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

import android.app.Application
import android.view.Gravity
import android.view.View
import android.widget.CompoundButton
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.browser.ui.R
import com.duckduckgo.browser.ui.browsermenu.PageContextHeaderState.Visible
import com.duckduckgo.common.ui.view.StatusIndicatorView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import com.duckduckgo.mobile.android.R as MobileR

@RunWith(AndroidJUnit4::class)
class BrowserSideMenuTest {
    private val mockFaviconManager: FaviconManager = mock()
    private lateinit var dialog: BrowserSideMenu

    @Before
    fun setUp() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        appContext.setTheme(MobileR.style.Theme_DuckDuckGo_Light)
        dialog = BrowserSideMenu(appContext, mockFaviconManager, {}, {})
        dialog.show()
    }

    @After
    fun tearDown() {
        if (dialog.isShowing) dialog.dismiss()
    }

    @Test
    fun whenRenderBrowserMenuWithHiddenHeaderThenMenuHeaderIsHidden() {
        val viewState = BrowserMenuViewState.Browser(pageContextHeader = PageContextHeaderState.Hidden)

        dialog.render(viewState)

        assertFalse(menuHeader.isVisible)
    }

    @Test
    fun whenRenderBrowserMenuWithVisibleHeaderThenMenuHeaderIsShown() {
        val viewState = BrowserMenuViewState.Browser(
            pageContextHeader = Visible(
                title = "Test Title",
                shortUrl = "test.com",
                tabId = "tab1",
            ),
        )

        dialog.render(viewState)

        assertTrue(menuHeader.isVisible)
        assertEquals("Test Title", headerTitle.text.toString())
        assertEquals("test.com", headerShortUrl.text.toString())
    }

    @Test
    fun whenRenderBrowserMenuWithVisibleHeaderThenNullTitleRendersEmpty() {
        val viewState = BrowserMenuViewState.Browser(
            pageContextHeader = Visible(
                title = null,
                shortUrl = "test.com",
                tabId = "tab1",
            ),
        )

        dialog.render(viewState)

        assertEquals("", headerTitle.text.toString())
    }

    @Test
    fun whenRenderDuckAiMenuThenMenuHeaderIsShown() {
        val viewState = BrowserMenuViewState.DuckAi(pageContextHeader = PageContextHeaderState.DuckAi(title = "Python help", tabId = "tab1"))

        dialog.render(viewState)

        assertTrue(menuHeader.isVisible)
        assertEquals("Python help", headerTitle.text.toString())
        assertTrue(headerShortUrl.isVisible)
        val expectedShortUrl = dialog.context.getString(R.string.browserMenuDuckChat)
        assertEquals(expectedShortUrl, headerShortUrl.text.toString())
    }

    @Test
    fun whenRenderErrorModeThenMenuHeadIsShownWithShortUrlAndNoTitle() {
        val viewState = BrowserMenuViewState.Browser(
            pageContextHeader = PageContextHeaderState.Error(shortUrl = "test.com"),
        )

        dialog.render(viewState)

        assertTrue(menuHeader.isVisible)
        assertEquals("test.com", headerShortUrl.text.toString())
        assertFalse(headerTitle.isVisible)
    }

    @Test
    fun whenRenderBrowserMenuWithFireMenuItemThenFireMenuItemIsVisible() {
        val viewState = BrowserMenuViewState.Browser(showFireMenuItem = true)

        dialog.render(viewState)

        assertTrue(dialog.fireMenuItem.isVisible)
    }

    @Test
    fun whenRenderBrowserMenuWithoutFireMenuItemThenFireMenuItemIsHidden() {
        val viewState = BrowserMenuViewState.Browser(showFireMenuItem = false)

        dialog.render(viewState)

        assertFalse(dialog.fireMenuItem.isVisible)
    }

    @Test
    fun whenRenderNewTabPageMenuWithFireMenuItemThenFireMenuItemIsVisible() {
        val viewState = BrowserMenuViewState.NewTabPage(showFireMenuItem = true)

        dialog.render(viewState)

        assertTrue(dialog.fireMenuItem.isVisible)
    }

    @Test
    fun whenRenderNewTabPageMenuWithoutFireMenuItemThenFireMenuItemIsHidden() {
        val viewState = BrowserMenuViewState.NewTabPage(showFireMenuItem = false)

        dialog.render(viewState)

        assertFalse(dialog.fireMenuItem.isVisible)
    }

    @Test
    fun whenRenderDuckAiMenuThenFireMenuItemIsHidden() {
        val viewState = BrowserMenuViewState.DuckAi(pageContextHeader = PageContextHeaderState.DuckAi(tabId = "tab1", title = null))

        dialog.render(viewState)

        assertFalse(dialog.fireMenuItem.isVisible)
    }

    @Test
    fun whenRenderBrowserMenuWithVpnMenuItemThenVpnMenuItemIsVisible() {
        val viewState = BrowserMenuViewState.Browser(vpnMenuState = VpnMenuState.Subscribed(isVpnEnabled = true))

        dialog.render(viewState)

        assertTrue(dialog.vpnMenuItem.isVisible)
        assertTrue(dialog.vpnMenuItem.findViewById<StatusIndicatorView>(R.id.statusIndicator).isVisible)
    }

    @Test
    fun whenRenderBrowserMenuWithVpnMenuHiddenStateThenVpnMenuItemIsHidden() {
        val viewState = BrowserMenuViewState.Browser(vpnMenuState = VpnMenuState.Hidden)

        dialog.render(viewState)

        assertFalse(dialog.vpnMenuItem.isVisible)
    }

    @Test
    fun whenRenderBrowserMenuWithInternalFeedbackThenInternalFeedbackMenuItemIsVisible() {
        dialog.render(BrowserMenuViewState.Browser(showInternalFeedback = true))

        assertTrue(dialog.internalFeedbackMenuItem.isVisible)
    }

    @Test
    fun whenRenderBrowserMenuWithoutInternalFeedbackThenInternalFeedbackMenuItemIsHidden() {
        dialog.render(BrowserMenuViewState.Browser(showInternalFeedback = false))

        assertFalse(dialog.internalFeedbackMenuItem.isVisible)
    }

    @Test
    fun whenRenderNewTabPageMenuWithInternalFeedbackThenInternalFeedbackMenuItemIsVisible() {
        dialog.render(BrowserMenuViewState.NewTabPage(showInternalFeedback = true))

        assertTrue(dialog.internalFeedbackMenuItem.isVisible)
    }

    @Test
    fun whenRenderNewTabPageMenuWithoutInternalFeedbackThenInternalFeedbackMenuItemIsHidden() {
        dialog.render(BrowserMenuViewState.NewTabPage(showInternalFeedback = false))

        assertFalse(dialog.internalFeedbackMenuItem.isVisible)
    }

    @Test
    fun whenRenderDuckAiMenuWithVpnMenuItemThenVpnMenuItemIsVisible() {
        dialog.render(BrowserMenuViewState.DuckAi(vpnMenuState = VpnMenuState.Subscribed(isVpnEnabled = false)))

        assertTrue(dialog.vpnMenuItem.isVisible)
    }

    @Test
    fun whenRenderDuckAiMenuWithNotSubscribedVpnStateThenVpnMenuItemIsVisible() {
        dialog.render(BrowserMenuViewState.DuckAi(vpnMenuState = VpnMenuState.NotSubscribed))

        assertTrue(dialog.vpnMenuItem.isVisible)
    }

    @Test
    fun whenRenderDuckAiMenuWithVpnMenuHiddenStateThenVpnMenuItemIsHidden() {
        dialog.render(BrowserMenuViewState.DuckAi(vpnMenuState = VpnMenuState.Hidden))

        assertFalse(dialog.vpnMenuItem.isVisible)
    }

    @Test
    fun whenRenderDuckAiMenuThenInternalFeedbackMenuItemIsHidden() {
        dialog.render(BrowserMenuViewState.DuckAi())

        assertFalse(dialog.internalFeedbackMenuItem.isVisible)
    }

    @Test
    fun whenRenderCustomTabsMenuThenInternalFeedbackMenuItemIsHidden() {
        dialog.render(BrowserMenuViewState.CustomTabs())

        assertFalse(dialog.internalFeedbackMenuItem.isVisible)
    }

    @Test
    fun whenRenderNewTabPageMenuWithEmailSignedInThenCreateAliasMenuItemIsVisible() {
        val viewState = BrowserMenuViewState.NewTabPage(isEmailSignedIn = true)

        dialog.render(viewState)

        assertTrue(dialog.createAliasMenuItem.isVisible)
    }

    @Test
    fun whenRenderNewTabPageMenuWithEmailNotSignedInThenCreateAliasMenuItemIsHidden() {
        val viewState = BrowserMenuViewState.NewTabPage(isEmailSignedIn = false)

        dialog.render(viewState)

        assertFalse(dialog.createAliasMenuItem.isVisible)
    }

    @Test
    fun whenRenderCustomTabsModeThenMenuActionItemsShouldBeUpdated() {
        val viewState = BrowserMenuViewState.CustomTabs()

        dialog.render(viewState)

        assertTrue(dialog.backMenuItem.isVisible)
        assertTrue(dialog.forwardMenuItem.isVisible)
        assertFalse(dialog.newTabMenuItem.isVisible)
        assertFalse(dialog.newDuckChatMenuItem.isVisible)
        assertFalse(dialog.settingsMenuItem.isVisible)
        assertFalse(dialog.refreshMenuItem.isVisible)
        assertTrue(dialog.refreshActionMenuItem.isVisible)
    }

    @Test
    fun whenRenderBrowserModeThenMenuActionItemIsUpdated() {
        val viewState = BrowserMenuViewState.Browser(showDuckChatOption = true)

        dialog.render(viewState)

        assertTrue(dialog.backMenuItem.isVisible)
        assertTrue(dialog.forwardMenuItem.isVisible)
        assertTrue(dialog.newTabMenuItem.isVisible)
        assertTrue(dialog.newDuckChatMenuItem.isVisible)
        assertTrue(dialog.settingsMenuItem.isVisible)
        assertTrue(dialog.refreshMenuItem.isVisible)
        assertFalse(dialog.refreshActionMenuItem.isVisible)
    }

    @Test
    fun whenRenderDuckAIModeThenMenuActionItemIsUpdated() {
        val viewState = BrowserMenuViewState.DuckAi()

        dialog.render(viewState)

        assertFalse(dialog.backMenuItem.isVisible)
        assertFalse(dialog.forwardMenuItem.isVisible)
        assertTrue(dialog.newTabMenuItem.isVisible)
        assertTrue(dialog.newDuckChatMenuItem.isVisible)
        assertTrue(dialog.settingsMenuItem.isVisible)
        assertFalse(dialog.refreshMenuItem.isVisible)
        assertFalse(dialog.refreshActionMenuItem.isVisible)
    }

    @Test
    fun whenRenderNewTabModeThenMenuActionItemIsUpdated() {
        val viewState = BrowserMenuViewState.NewTabPage(showDuckChatOption = true)

        dialog.render(viewState)

        assertTrue(dialog.backMenuItem.isVisible)
        assertTrue(dialog.forwardMenuItem.isVisible)
        assertTrue(dialog.newTabMenuItem.isVisible)
        assertTrue(dialog.newDuckChatMenuItem.isVisible)
        assertTrue(dialog.settingsMenuItem.isVisible)
        assertFalse(dialog.refreshMenuItem.isVisible)
        assertFalse(dialog.refreshActionMenuItem.isVisible)
    }

    @Test
    fun whenRenderBrowserMenuWithNewDownloadsThenDownloadsShowsTheirCount() {
        dialog.render(BrowserMenuViewState.Browser(newDownloadCount = 2))

        val badge = downloadsCountBadge()
        assertTrue(badge.isVisible)
        assertEquals("2", badge.text.toString())
        assertFalse(dialog.downloadsMenuItem.showDotIndicator)
    }

    @Test
    fun whenRenderBrowserMenuWithMoreThan99NewDownloadsThenDownloadsShowsCappedCount() {
        dialog.render(BrowserMenuViewState.Browser(newDownloadCount = 150))

        assertEquals("99+", downloadsCountBadge().text.toString())
    }

    @Test
    fun whenRenderBrowserMenuWithNoNewDownloadsThenDownloadsCountIsHidden() {
        dialog.render(BrowserMenuViewState.Browser(newDownloadCount = 2))
        dialog.render(BrowserMenuViewState.Browser(newDownloadCount = 0))

        assertFalse(downloadsCountBadge().isVisible)
    }

    @Test
    fun whenRenderNewTabPageMenuWithNewDownloadsThenDownloadsShowsTheirCount() {
        dialog.render(BrowserMenuViewState.NewTabPage(newDownloadCount = 4))

        assertEquals("4", downloadsCountBadge().text.toString())
    }

    @Test
    fun whenRenderDuckAiMenuWithNewDownloadsThenDownloadsShowsTheirCount() {
        dialog.render(BrowserMenuViewState.DuckAi(newDownloadCount = 5))

        assertEquals("5", downloadsCountBadge().text.toString())
    }

    private fun downloadsCountBadge(): TextView =
        dialog.downloadsMenuItem.findViewById(MobileR.id.countBadge)

    @Test
    fun menuFloatsOnTheEndEdge() {
        assertEquals(Gravity.END or Gravity.CENTER_VERTICAL, dialog.window!!.attributes.gravity)
    }

    @Test
    fun aWebPageHasHomeAndReaderActionsButNewTabsDoNot() {
        dialog.dismiss()
        val context = ApplicationProvider.getApplicationContext<Application>()
        dialog = BrowserSideMenu(context, mockFaviconManager, {}, {}, currentUrl = android.net.Uri.parse("https://example.org"))
        dialog.render(BrowserMenuViewState.Browser())
        assertTrue(dialog.homeShortcutMenuItem.isVisible)
        assertTrue(dialog.readerMenuItem.isVisible)
        dialog.render(BrowserMenuViewState.NewTabPage())
        assertFalse(dialog.homeShortcutMenuItem.isVisible)
        assertFalse(dialog.readerMenuItem.isVisible)
        assertTrue(dialog.recentTabsMenuItem.isVisible)
    }

    @Test
    fun savedOrderHidesDisabledRowsWithoutEnablingUnavailableActions() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val prefs = context.getSharedPreferences("dilobra_sidebar", 0)
        prefs.edit().putString("rows", "history,tabs,reader").apply()
        try {
            dialog.dismiss()
            dialog = BrowserSideMenu(context, mockFaviconManager, {}, {})
            dialog.render(BrowserMenuViewState.NewTabPage())
            val parent = dialog.historyMenuItem.parent as android.view.ViewGroup
            assertTrue(parent.indexOfChild(dialog.historyMenuItem) < parent.indexOfChild(dialog.recentTabsMenuItem))
            assertFalse(dialog.bookmarksMenuItem.isVisible)
            assertFalse(dialog.readerMenuItem.isVisible)
        } finally {
            prefs.edit().remove("rows").apply()
        }
    }

    @Test
    fun actionEditorShowsRowsAndSavesOnlyEnabledActionsInTheChosenOrder() {
        val choices = linkedMapOf("site" to "Site", "tabs" to "Tabs", "ai" to "Duck.ai")
        var saved: List<String>? = null
        val editor = ActionEditor(choices, listOf("site", "tabs"), choices.keys.toList())
            .show(dialog.context, "Actions") { saved = it }
        val decor = editor.window!!.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(680, View.MeasureSpec.EXACTLY),
        )
        decor.layout(0, 0, 360, 680)
        val first = decor.findViewById<CompoundButton>(R.id.actionSwitch)
        assertTrue(first.height > 0)
        assertTrue(first.isChecked)
        first.performClick()
        editor.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(listOf("tabs"), saved)
    }

    @Test
    fun resetRestoresDefaultsAfterAllActionsWereHidden() {
        val choices = linkedMapOf("ai" to "Duck.ai", "tabs" to "Tabs", "site" to "Site")
        var saved: List<String>? = null
        val editor = ActionEditor(choices, emptyList(), listOf("tabs", "ai"))
            .show(dialog.context, "Actions") { saved = it }
        editor.getButton(AlertDialog.BUTTON_NEUTRAL).performClick()
        editor.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(listOf("tabs", "ai"), saved)
    }

    private val menuHeader: View
        get() = dialog.window!!.decorView.findViewById(R.id.menuHeader)

    private val headerTitle: TextView
        get() = dialog.window!!.decorView.findViewById(R.id.headerTitle)

    private val headerShortUrl: TextView
        get() = dialog.window!!.decorView.findViewById(R.id.headerShortUrl)

    // endregion
}
