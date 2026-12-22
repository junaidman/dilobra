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

package com.duckduckgo.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.DimenRes
import androidx.core.graphics.drawable.toBitmap
import com.duckduckgo.app.browser.favicon.FaviconPersister
import com.duckduckgo.app.browser.favicon.FileBasedFaviconPersister
import com.duckduckgo.app.global.view.generateDefaultDrawable
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.withContext
import javax.inject.Inject

@SingleIn(AppScope::class)
class WidgetFaviconProvider @Inject constructor(
    private val context: Context,
    private val faviconPersister: FaviconPersister,
    private val dispatcherProvider: DispatcherProvider,
) {

    /** Recent pages must not leave their own domain cache on disk or grant the launcher file access. */
    suspend fun getOrGenerateWidgetFavicon(
        domain: String,
        placeholderSizePx: Int,
        @DimenRes placeholderCornerRadius: Int,
    ): Bitmap = withContext(dispatcherProvider.io()) {
        // Keep the RemoteViews parcel small even when the widget has been expanded.
        val size = placeholderSizePx.coerceIn(1, 64)
        val file = faviconPersister.faviconFile(
            FileBasedFaviconPersister.FAVICON_PERSISTED_DIR,
            FileBasedFaviconPersister.NO_SUBFOLDER,
            domain,
        )
        val icon = file?.let { BitmapFactory.decodeFile(it.absolutePath) }
        if (icon != null) {
            Bitmap.createScaledBitmap(icon, size, size, true)
        } else {
            generateDefaultDrawable(
                context = context,
                domain = domain,
                cornerRadius = placeholderCornerRadius,
            ).toBitmap(size, size)
        }
    }
}
