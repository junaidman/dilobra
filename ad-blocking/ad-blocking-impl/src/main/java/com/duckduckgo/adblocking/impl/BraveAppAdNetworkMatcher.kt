package com.duckduckgo.adblocking.impl

import android.content.Context
import com.duckduckgo.adblocking.api.AppAdNetworkMatcher
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import java.io.IOException
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class BraveAppAdNetworkMatcher @Inject constructor(private val context: Context) : AppAdNetworkMatcher {
    private val ready by lazy {
        try {
            System.loadLibrary("dilobra_adblock")
            context.assets.open("dilobra-app-ads.dat").use { BraveNative.initializeAppAds(it.readBytes()) }
        } catch (_: IOException) {
            false
        } catch (_: LinkageError) {
            false
        }
    }

    override fun matches(domain: String): Boolean = domain.length in 3..254 && ready && BraveNative.shouldBlockAppDomain(domain)
}
