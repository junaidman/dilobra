// Modified for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
/*
 * Copyright (c) 2021 DuckDuckGo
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

package com.duckduckgo.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.coroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.history.api.NavigationHistory
import com.duckduckgo.widget.SearchAndFavoritesWidget
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

@SingleIn(AppScope::class)
class FavoritesObserver @Inject constructor(
    private val context: Context,
    private val navigationHistory: NavigationHistory,
    private val dispatcherProvider: DispatcherProvider,
) : MainProcessLifecycleObserver {

    private val appWidgetManager: AppWidgetManager? by lazy {
        AppWidgetManager.getInstance(context)
    }
    private val componentName = ComponentName(context, SearchAndFavoritesWidget::class.java)

    private var observation: Job? = null

    override fun onStart(owner: LifecycleOwner) {
        // Recheck the history preference on each foreground. Keep observing clears in the background.
        observation?.cancel()
        observation = owner.lifecycle.coroutineScope.launch(dispatcherProvider.io()) {
            val manager = appWidgetManager ?: return@launch
            if (manager.getAppWidgetIds(componentName).isEmpty()) return@launch
            navigationHistory.getHistory().collect { updateWidgets(manager) }
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        // A preference change without a database write does not emit a history update.
        owner.lifecycle.coroutineScope.launch(dispatcherProvider.io()) {
            val manager = appWidgetManager ?: return@launch
            if (manager.getAppWidgetIds(componentName).isNotEmpty() && !navigationHistory.isHistoryUserEnabled()) {
                updateWidgets(manager)
            }
        }
    }

    private fun updateWidgets(manager: AppWidgetManager) {
        val ids = manager.getAppWidgetIds(componentName)
        if (ids.isEmpty()) return
        val update = Intent(context, SearchAndFavoritesWidget::class.java)
            .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        context.sendBroadcast(update)
    }
}
