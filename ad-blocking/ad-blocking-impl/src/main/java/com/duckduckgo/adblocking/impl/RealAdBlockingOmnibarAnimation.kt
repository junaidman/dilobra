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

package com.duckduckgo.adblocking.impl

import com.duckduckgo.adblocking.api.AdBlockingAnimation
import com.duckduckgo.adblocking.api.AdBlockingOmnibarAnimationProvider
import com.duckduckgo.di.scopes.FragmentScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import javax.inject.Inject

@SingleIn(FragmentScope::class)
@ContributesBinding(scope = FragmentScope::class, binding = binding<AdBlockingOmnibarAnimationProvider>())
class RealAdBlockingOmnibarAnimation @Inject constructor() : AdBlockingOmnibarAnimationProvider {
    // Network filtering does not infer ad playback from a video URL.
    override suspend fun getAnimation(url: String, pageChanged: Boolean): AdBlockingAnimation = AdBlockingAnimation.Skip
}
