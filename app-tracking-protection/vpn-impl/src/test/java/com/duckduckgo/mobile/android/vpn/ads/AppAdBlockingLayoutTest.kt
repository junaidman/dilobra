package com.duckduckgo.mobile.android.vpn.ads

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.mobile.android.R
import com.duckduckgo.mobile.android.vpn.databinding.ActivityAppAdBlockingBinding
import com.duckduckgo.mobile.android.vpn.databinding.HeaderAppAdBlockingBinding
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment

@RunWith(AndroidJUnit4::class)
class AppAdBlockingLayoutTest {
    @Test
    fun headerCanInflateBeforeTheAppListAdapterIsAttached() {
        listOf(R.style.Theme_DuckDuckGo_Light, R.style.Theme_DuckDuckGo_Dark).forEach { theme ->
            val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), theme)
            val inflater = LayoutInflater.from(context)
            val screen = ActivityAppAdBlockingBinding.inflate(inflater)

            // RecyclerView delegates layout params to its layout manager even when attachToParent is false.
            val header = HeaderAppAdBlockingBinding.inflate(inflater, screen.apps, false)

            assertTrue(header.root.layoutParams is RecyclerView.LayoutParams)
            assertNull(header.root.parent)
        }
    }
}
