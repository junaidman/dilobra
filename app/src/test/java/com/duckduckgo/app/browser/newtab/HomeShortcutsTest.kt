package com.duckduckgo.app.browser.newtab

import com.duckduckgo.app.browser.newtab.HomeShortcuts.Result
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeShortcutsTest {
    private val prefs = InMemorySharedPreferences()
    private val shortcuts = HomeShortcuts(prefs)

    @Test
    fun restoresNamesAndNormalizesHostWithoutLosingPathOrQuery() {
        assertEquals(Result.SAVED, shortcuts.save("  News  ", "Example.com/a?q=B#story"))
        assertEquals(Result.SAVED, shortcuts.save("Local", "http://localhost:8000/"))
        assertEquals(
            listOf(HomeSite("News", "https://example.com/a?q=B#story"), HomeSite("Local", "http://localhost:8000/")),
            HomeShortcuts(prefs).sites(),
        )
        assertTrue(prefs.getBoolean(HomeShortcuts.SHOW_SITES, false))
    }

    @Test
    fun rejectsInvalidOrUnsafeShortcuts() {
        listOf(
            "", "words", "not a.url", "file:///etc", "ftp://example.org", "javascript:alert(1)",
            "data:text/html,abc", "https://user:password@web.test", "https://@web.test",
        ).forEach { assertEquals(it, Result.INVALID_ADDRESS, shortcuts.save("Invalid", it)) }
        assertEquals(Result.INVALID_NAME, shortcuts.save("  ", "web.test"))
        assertTrue(shortcuts.sites().isEmpty())
    }

    @Test
    fun duplicatesAndEditsDoNotOverwriteAnotherSite() {
        shortcuts.save("First", "example.org")
        shortcuts.save("Other", "example.net")
        assertEquals(Result.DUPLICATE, shortcuts.save("Duplicate", "https://EXAMPLE.org/"))
        assertEquals(Result.DUPLICATE, shortcuts.save("Other", "example.org", "https://example.net/"))
        assertEquals(listOf("First", "Other"), shortcuts.sites().map { it.name })
    }

    @Test
    fun atTwentyCanEditInPlaceAndFreeOneSlot() {
        repeat(20) { assertEquals(Result.SAVED, shortcuts.save("Page $it", "example.org/$it")) }
        assertEquals(Result.LIMIT, shortcuts.save("Extra", "example.org/20"))
        assertEquals(Result.SAVED, shortcuts.save("Updated", "example.net", shortcuts.sites()[3].url))
        assertEquals(HomeSite("Updated", "https://example.net/"), shortcuts.sites()[3])
        shortcuts.remove(shortcuts.sites().first())
        assertEquals(Result.SAVED, shortcuts.save("Extra", "example.org/20"))
        assertEquals(20, HomeShortcuts(prefs).sites().size)
    }

    @Test
    fun recoversFromInvalidStoredJson() {
        prefs.edit().putString("sites", "{broken").apply()
        assertTrue(shortcuts.sites().isEmpty())
        assertEquals(Result.SAVED, shortcuts.save("One", "web.test"))
        assertEquals(1, shortcuts.sites().size)
    }
}
