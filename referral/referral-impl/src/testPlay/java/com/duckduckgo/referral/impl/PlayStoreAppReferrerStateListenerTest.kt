// Modified for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
/*
 * Copyright (c) 2026 DuckDuckGo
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

package com.duckduckgo.referral.impl

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.installreferrer.api.InstallReferrerClient.InstallReferrerResponse.DEVELOPER_ERROR
import com.android.installreferrer.api.InstallReferrerClient.InstallReferrerResponse.FEATURE_NOT_SUPPORTED
import com.android.installreferrer.api.InstallReferrerClient.InstallReferrerResponse.SERVICE_DISCONNECTED
import com.android.installreferrer.api.InstallReferrerClient.InstallReferrerResponse.SERVICE_UNAVAILABLE
import com.duckduckgo.experiments.api.VariantManager
import com.duckduckgo.referral.api.ParseFailureReason.DeveloperError
import com.duckduckgo.referral.api.ParseFailureReason.FeatureNotSupported
import com.duckduckgo.referral.api.ParseFailureReason.ServiceDisconnected
import com.duckduckgo.referral.api.ParseFailureReason.ServiceUnavailable
import com.duckduckgo.referral.api.ParsedReferrerResult.ParseFailure
import com.duckduckgo.referral.api.ParsedReferrerResult.ReferrerNotFound
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
class PlayStoreAppReferrerStateListenerTest {

    private lateinit var testee: PlayStoreAppReferrerStateListener
    private lateinit var dataStore: FakeAppReferrerDataStore
    private val packageManager: PackageManager = mock()
    private val parser: AppInstallationReferrerParser = mock()
    private val variantManager: VariantManager = mock()

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        dataStore = FakeAppReferrerDataStore()
        testee = PlayStoreAppReferrerStateListener(
            context = context,
            packageManager = packageManager,
            appInstallationReferrerParser = parser,
            appReferrerDataStore = dataStore,
            variantManager = variantManager,
        )
    }

    @Test
    fun whenFeatureNotSupportedThenResultIsParseFailureAndCheckedIsCached() = runTest {
        testee.onInstallReferrerSetupFinished(FEATURE_NOT_SUPPORTED)

        assertTrue(dataStore.referrerCheckedPreviously)
        assertEquals(ParseFailure(FeatureNotSupported), testee.waitForReferrerCode())
    }

    @Test
    fun whenServiceUnavailableThenResultIsParseFailureAndCheckedIsCached() = runTest {
        testee.onInstallReferrerSetupFinished(SERVICE_UNAVAILABLE)

        assertTrue(dataStore.referrerCheckedPreviously)
        assertEquals(ParseFailure(ServiceUnavailable), testee.waitForReferrerCode())
    }

    @Test
    fun whenDeveloperErrorThenResultIsParseFailureAndCheckedIsCached() = runTest {
        testee.onInstallReferrerSetupFinished(DEVELOPER_ERROR)

        assertTrue(dataStore.referrerCheckedPreviously)
        assertEquals(ParseFailure(DeveloperError), testee.waitForReferrerCode())
    }

    @Test
    fun whenServiceDisconnectedThenResultIsParseFailureAndCheckedRemainsFalse() = runTest {
        testee.onInstallReferrerSetupFinished(SERVICE_DISCONNECTED)

        assertFalse(dataStore.referrerCheckedPreviously)
        assertEquals(ParseFailure(ServiceDisconnected), testee.waitForReferrerCode())
    }

    @Test
    fun whenReferrerCheckedPreviouslyThenInitialiseImmediatelyResolvesNotFound() = runTest {
        dataStore.referrerCheckedPreviously = true

        testee.initialiseReferralRetrieval()

        assertEquals(ReferrerNotFound, testee.waitForReferrerCode())
    }

    private class FakeAppReferrerDataStore : AppReferrerDataStore {
        override var referrerCheckedPreviously: Boolean = false
        override var campaignSuffix: String? = null
        override var installedFromEuAuction: Boolean = false
        override var utmOriginAttributeCampaign: String? = null
    }
}
