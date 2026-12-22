// Modified for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
/*
 * Copyright (c) 2019 DuckDuckGo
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

package com.duckduckgo.app.onboarding.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle.State.STARTED
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.duckduckgo.app.browser.BrowserActivity
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ActivityDilobraSetupBinding
import com.duckduckgo.app.browser.databinding.ItemSetupEngineBinding
import com.duckduckgo.app.browser.defaultbrowsing.DefaultBrowserDetector
import com.duckduckgo.app.browser.defaultbrowsing.DefaultBrowserSystemSettings
import com.duckduckgo.app.browser.mode.Onboarding
import com.duckduckgo.app.global.DefaultRoleBrowserDialog
import com.duckduckgo.app.onboarding.orchestrator.DilobraStep
import com.duckduckgo.app.privatesearch.searchengine.SearchEnginePreferences
import com.duckduckgo.app.privatesearch.searchengine.SearchEngineType
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.mobile.android.R as CommonR
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@InjectWith(ActivityScope::class)
class OnboardingActivity : DuckDuckGoActivity() {
    @Inject lateinit var engines: SearchEnginePreferences
    @Inject lateinit var browserDetector: DefaultBrowserDetector
    @Inject lateinit var browserDialog: DefaultRoleBrowserDialog

    private val setup: DilobraSetupViewModel by bindViewModel()
    private val binding: ActivityDilobraSetupBinding by viewBinding()
    private val engineTiles = mutableMapOf<SearchEngineType, ItemSetupEngineBinding>()
    private val notificationRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        setup.next(DilobraStep.WELCOME, granted = it)
    }
    private val defaultRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        setup.next(DilobraStep.DEFAULT_BROWSER, granted = browserDetector.isDefaultBrowser())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContentView(binding.root)
        configureLayout()
        configureEngines()
        configureActions()
        lifecycleScope.launch {
            repeatOnLifecycle(STARTED) {
                launch { setup.page.filterNotNull().collect { render(it) } }
                launch { setup.finish.collect { openBrowser(it.query) } }
            }
        }
        setup.start(savedInstanceState?.getInt(STEP_KEY) ?: 0)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        setup.page.value?.takeUnless { it.migration }?.let { outState.putInt(STEP_KEY, it.step.ordinal) }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun configureLayout() = with(binding) {
        primary.setTextColor(Color.rgb(4, 42, 48))
        secondary.setTextColor(Color.rgb(0, 103, 92))
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> ViewCompat.requestApplyInsets(root) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val bottom = maxOf(safe.bottom, insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
            val wide = view.width > view.height
            // The art occupies the bottom 42% of the PNGs. Only the control viewport responds to the IME.
            val artWidth = if (wide) (view.height * 841f / 1870).roundToInt() else 0
            val contentWidth = (view.width - artWidth - safe.left - safe.right).coerceIn(0, dp(500))
            val contentBottom = if (wide) view.height - bottom else minOf((view.height * .57f).toInt(), view.height - bottom)
            val contentHeight = (contentBottom - safe.top).coerceAtLeast(0)
            val left = safe.left + (view.width - artWidth - safe.left - safe.right - contentWidth) / 2
            val params = controls.layoutParams as FrameLayout.LayoutParams
            if (params.height != contentHeight || params.width != contentWidth || params.leftMargin != left || params.topMargin != safe.top) {
                controls.updateLayoutParams<FrameLayout.LayoutParams> {
                    width = contentWidth
                    height = contentHeight
                    gravity = Gravity.LEFT or Gravity.TOP
                    leftMargin = left
                    topMargin = safe.top
                }
            }
            val align = Gravity.BOTTOM or if (wide) Gravity.RIGHT else Gravity.CENTER_HORIZONTAL
            if ((artwork.layoutParams as FrameLayout.LayoutParams).gravity != align) {
                artwork.updateLayoutParams<FrameLayout.LayoutParams> { gravity = align }
            }
            insets
        }
    }

    private fun configureEngines() {
        val choices = SearchEngineType.entries.filter { it != SearchEngineType.CUSTOM || engines.getCustomUrlTemplate().isNotBlank() }
        if (choices.size % 2 != 0 || resources.configuration.fontScale > 1.3f || resources.configuration.screenWidthDp < 350) {
            binding.engines.columnCount = 1
        }
        for (engine in choices) {
            val tile = ItemSetupEngineBinding.inflate(layoutInflater, binding.engines, false)
            tile.icon.setImageResource(engine.iconRes)
            tile.label.text = if (engine == SearchEngineType.CUSTOM) engines.getCustomName() else engine.displayName
            tile.root.setOnClickListener {
                engines.setSelectedEngine(engine)
                updateSelection()
            }
            engineTiles[engine] = tile
            binding.engines.addView(tile.root)
        }
        updateSelection()
    }

    private fun updateSelection() {
        val selected = engines.getSelectedEngine()
        engineTiles.forEach { (engine, tile) ->
            tile.root.isSelected = selected == engine
            tile.check.isVisible = selected == engine
        }
    }

    private fun configureActions() {
        onBackPressedDispatcher.addCallback(this) {
            val page = setup.page.value
            if (page == null || page.migration || page.step == DilobraStep.WELCOME) finish() else setup.back()
        }
        binding.goBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.query.doOnTextChanged { text, _, _, _ ->
            if (binding.query.isVisible) binding.primary.isEnabled = !text.isNullOrBlank()
        }
        binding.query.setOnEditorActionListener { _, action, key ->
            val submit = action == EditorInfo.IME_ACTION_SEARCH ||
                (key?.keyCode == KeyEvent.KEYCODE_ENTER && key.action == KeyEvent.ACTION_UP)
            if (submit) submitSearch()
            submit
        }
    }

    private fun render(page: DilobraSetupViewModel.Page) = with(binding) {
        val step = page.step
        val searching = step == DilobraStep.SEARCH && !page.migration
        if (!searching && query.hasFocus()) {
            query.clearFocus()
            WindowInsetsControllerCompat(window, root).hide(WindowInsetsCompat.Type.ime())
        }
        goBack.isVisible = !page.migration && step != DilobraStep.WELCOME
        progress.isVisible = !page.migration
        if (!page.migration) renderProgress(step)
        engines.isVisible = step == DilobraStep.ENGINE
        query.isVisible = searching
        primary.isEnabled = !searching || query.text.isNotBlank()
        primary.setText(R.string.preOnboardingImportCompleteCta)
        primary.setOnClickListener { setup.next(step) }
        secondary.isVisible = false

        when (step) {
            DilobraStep.WELCOME -> {
                val ask = Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                content(R.drawable.dilobra_welcome, R.string.dilobraWelcome, if (ask) R.string.dilobraWelcomeBody else R.string.dilobraWelcomeReady)
                if (ask) {
                    primary.setText(R.string.dilobraNotify)
                    primary.setOnClickListener { notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    offerSkip(step)
                }
            }
            DilobraStep.ENGINE -> {
                content(R.drawable.dilobra_engine, R.string.dilobraChooseEngine, R.string.dilobraChooseBody)
                updateSelection()
            }
            DilobraStep.PROTECTION -> content(R.drawable.dilobra_protection, R.string.dilobraBlockAds, R.string.dilobraBlockBody)
            DilobraStep.DEFAULT_BROWSER -> {
                val held = browserDetector.isDefaultBrowser()
                val title = if (held) R.string.dilobraDefaultReady else R.string.dilobraDefault
                content(R.drawable.dilobra_default, title, R.string.dilobraDefaultBody)
                if (!held) {
                    primary.setText(R.string.dilobraSetDefault)
                    primary.setOnClickListener { requestDefaultBrowser() }
                    offerSkip(step)
                }
            }
            DilobraStep.SEARCH -> {
                if (searching) {
                    content(
                        R.drawable.dilobra_search,
                        R.string.dilobraFirstSearch,
                        R.string.dilobraSearchBody,
                        this@OnboardingActivity.engines.getActiveDisplayName(),
                    )
                    primary.setText(CommonR.string.search)
                    primary.setOnClickListener { submitSearch() }
                    offerSkip(step, R.string.dilobraHome)
                } else {
                    content(R.drawable.dilobra_search, R.string.dilobraReady, R.string.dilobraWelcomeReady)
                }
            }
        }
        controls.scrollTo(0, 0)
    }

    private fun renderProgress(step: DilobraStep) = with(binding.progress) {
        contentDescription = getString(R.string.dilobraStep, step.ordinal + 1, DilobraStep.entries.size)
        removeAllViews()
        for (item in DilobraStep.entries) {
            val segment = View(context)
            segment.background = GradientDrawable().apply {
                cornerRadius = dp(4).toFloat()
                setColor(if (item <= step) Color.rgb(0, 138, 123) else Color.rgb(217, 231, 230))
            }
            addView(segment, LinearLayout.LayoutParams(dp(22), dp(5)).apply { marginEnd = dp(4) })
        }
    }

    private fun content(image: Int, title: Int, body: Int, vararg args: String) {
        binding.artwork.setImageResource(image)
        binding.heading.setText(title)
        binding.description.text = getString(body, *args)
    }

    private fun offerSkip(step: DilobraStep, label: Int = R.string.fireproofWebsiteLoginDialogNegative) {
        binding.secondary.isVisible = true
        binding.secondary.setText(label)
        binding.secondary.setOnClickListener { setup.next(step) }
    }

    private fun requestDefaultBrowser() {
        val prompt = browserDialog.createIntent(this)
        try {
            defaultRequest.launch(prompt ?: DefaultBrowserSystemSettings.intent())
            if (prompt != null) browserDialog.dialogShown()
        } catch (_: ActivityNotFoundException) {
            binding.description.setText(R.string.dilobraDefaultUnavailable)
        }
    }

    private fun submitSearch() {
        val text = binding.query.text.trim()
        if (text.isNotEmpty()) finishAndSubmitSearchQuery(text)
    }

    private fun openBrowser(query: String?) {
        if (isFinishing) return
        startActivity(BrowserActivity.intent(this, launchSource = Onboarding, queryExtra = query, newSearch = query == null))
        finish()
    }

    fun onContinueClicked() = setup.page.value?.let { setup.next(it.step) } ?: Unit
    fun onSkipClicked() = onContinueClicked()
    fun handOffToBrowserActivity() = openBrowser(null)
    fun finishAndSubmitSearchQuery(query: String) = setup.next(DilobraStep.SEARCH, engines.buildSearchUrl(query))

    companion object {
        private const val STEP_KEY = "dilobra.step"

        fun intent(context: Context): Intent = Intent(context, OnboardingActivity::class.java)
    }
}
