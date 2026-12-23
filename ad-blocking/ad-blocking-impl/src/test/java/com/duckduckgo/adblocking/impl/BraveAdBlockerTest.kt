package com.duckduckgo.adblocking.impl

import android.net.Uri
import android.webkit.WebResourceRequest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.adblocking.impl.domain.AdBlockingState
import com.duckduckgo.adblocking.impl.domain.AdBlockingStatusChecker
import com.duckduckgo.app.privacy.db.UserAllowListRepository
import com.duckduckgo.privacy.config.api.UnprotectedTemporary
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class BraveAdBlockerTest {
    private val status = mock<AdBlockingStatusChecker>()
    private val allowList = mock<UserAllowListRepository>()
    private val exceptions = mock<UnprotectedTemporary>()
    private val engine = mock<BraveEngine>()
    private val counter = BlockedRequestCounter()
    private val blocker = BraveAdBlocker(status, allowList, exceptions, engine, counter)
    private val page = Uri.parse("https://news.example/story")
    private val ad = Uri.parse("https://ads.example/loader")
    private val request = mock<WebResourceRequest>().apply {
        whenever(url).thenReturn(ad)
        whenever(method).thenReturn("GET")
        whenever(requestHeaders).thenReturn(mapOf("sec-fetch-dest" to "script"))
    }

    @Test
    fun firstPageUsesStoredSettingAndPassesThePageAndResourceType() = runTest {
        whenever(status.currentState()).thenReturn(AdBlockingState.Uninitialized)
        whenever(status.observeState()).thenReturn(flowOf(AdBlockingState.Enabled.Default))
        whenever(engine.shouldBlock(ad.toString(), page.toString(), "script", "GET")).thenReturn(true)
        assertTrue(blocker.shouldBlock(request, page))
        assertEquals(1L, counter.totals.value.scripts)
    }

    @Test
    fun ignoresAllowedRequestsAndGroupsOnlyPositiveDecisions() = runTest {
        whenever(status.currentState()).thenReturn(AdBlockingState.Enabled.Default)
        assertFalse(blocker.shouldBlock(request, page))
        for (kind in listOf("image", "media", "font")) {
            whenever(request.requestHeaders).thenReturn(mapOf("Sec-Fetch-Dest" to if (kind == "media") "audio" else kind))
            whenever(engine.shouldBlock(ad.toString(), page.toString(), kind, "GET")).thenReturn(true)
            assertTrue(blocker.shouldBlock(request, page))
        }
        val totals = counter.totals.value
        assertEquals(0L, totals.scripts)
        assertEquals(1L, totals.images)
        assertEquals(1L, totals.media)
        assertEquals(1L, totals.other)
    }

    @Test
    fun neverFiltersMainFrameOrNonWebRequests() = runTest {
        whenever(request.isForMainFrame).thenReturn(true)
        assertFalse(blocker.shouldBlock(request, page))
        whenever(request.isForMainFrame).thenReturn(false)
        assertFalse(blocker.shouldBlock(request, Uri.parse("about:blank")))
        whenever(request.url).thenReturn(Uri.parse("data:text/plain,hello"))
        assertFalse(blocker.shouldBlock(request, page))
        verifyNoInteractions(engine)
    }

    @Test
    fun cosmeticRulesUseTheCurrentPageAndSelectorNames() = runTest {
        whenever(status.currentState()).thenReturn(AdBlockingState.Enabled.Default)
        val tokens = """[["adslot"],[]]"""
        whenever(engine.pageScript(page.toString(), tokens)).thenReturn("hideAd()")
        assertEquals("hideAd()", blocker.pageScript(page, tokens))
    }

    @Test
    fun respectsUserAndTemporaryExceptions() = runTest {
        whenever(status.currentState()).thenReturn(AdBlockingState.Enabled.Default)
        whenever(allowList.isUriInUserAllowList(page)).thenReturn(true)
        assertFalse(blocker.shouldBlock(request, page))
        assertNull(blocker.pageScript(page, "[]"))
        whenever(allowList.isUriInUserAllowList(page)).thenReturn(false)
        whenever(exceptions.isAnException(page.toString())).thenReturn(true)
        assertFalse(blocker.shouldBlock(request, page))
        assertNull(blocker.pageScript(page, "[]"))
        verifyNoInteractions(engine)
    }

    @Test
    fun disabledAndPausedStatesSkipTheEngine() = runTest {
        whenever(status.currentState()).thenReturn(AdBlockingState.Disabled.Permanent)
        assertFalse(blocker.shouldBlock(request, page))
        assertNull(blocker.pageScript(page, "[]"))
        whenever(status.currentState()).thenReturn(AdBlockingState.Disabled.UntilRelaunch)
        assertFalse(blocker.shouldBlock(request, page))
        assertNull(blocker.pageScript(page, "[]"))
        verifyNoInteractions(engine)
    }

    @Test
    fun headersTakePrecedenceOverTheFilename() {
        assertEquals("subdocument", resourceType(mapOf("SEC-FETCH-DEST" to "iframe"), "x.js"))
        assertEquals("image", resourceType(mapOf("accept" to "image/avif,image/*"), "x.js"))
        assertEquals("stylesheet", resourceType(emptyMap(), "style.CSS"))
        assertEquals("script", resourceType(emptyMap(), "index.mjs"))
        assertEquals("other", resourceType(emptyMap(), "resource"))
    }

    @Test
    fun youtubeFiltersOnlyApplyOnProtectedYoutubePages() = runTest {
        val youtube = Uri.parse("https://m.youtube.com/watch?v=123")
        whenever(status.currentState()).thenReturn(AdBlockingState.Enabled.Default)
        whenever(engine.pageScript(youtube.toString(), "[]")).thenReturn("brave();")
        val script = blocker.pageScript(youtube, "[]").orEmpty()
        assertTrue(script.contains("brave();"))
        assertTrue(script.contains("ytm-ad-slot-renderer"))
        assertTrue(blocker.pageScript(Uri.parse("https://youtube.com.example/"), "[]") == null)
        whenever(allowList.isUriInUserAllowList(youtube)).thenReturn(true)
        assertTrue(blocker.pageScript(youtube, "[]") == null)
    }
}
