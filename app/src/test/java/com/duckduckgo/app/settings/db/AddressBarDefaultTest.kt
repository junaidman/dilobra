package com.duckduckgo.app.settings.db

import android.content.Context
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class AddressBarDefaultTest {
    @Test
    fun newInstallsUseSplitAndSavedChoicesArePreserved() {
        val context = mock<Context>()
        val preferences = InMemorySharedPreferences()
        whenever(context.getSharedPreferences(SettingsSharedPreferences.FILENAME, Context.MODE_PRIVATE)).thenReturn(preferences)
        val settings = SettingsSharedPreferences(context, mock())
        assertEquals(OmnibarType.SPLIT, settings.omnibarType)
        for (type in OmnibarType.entries) {
            settings.omnibarType = type
            assertEquals(type, SettingsSharedPreferences(context, mock()).omnibarType)
        }
    }
}
