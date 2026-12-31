/*
 * Copyright (c) 2023 DuckDuckGo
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

package com.duckduckgo.app.appearance

import android.animation.ValueAnimator
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import com.duckduckgo.app.browser.menu.BrowserPages
import com.duckduckgo.app.browser.newtab.HomeEditor
import com.duckduckgo.browser.ui.browsermenu.ActionEditor
import com.duckduckgo.browser.ui.browsermenu.BrowserSideMenu
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.browser.ui.R as MenuR
import android.os.Bundle
import android.view.ViewGroup
import android.view.ViewGroup.MarginLayoutParams
import android.widget.CompoundButton
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.appearance.AppearanceScreen.Default
import com.duckduckgo.app.appearance.AppearanceScreen.HighlightedItem
import com.duckduckgo.app.appearance.AppearanceViewModel.Command
import com.duckduckgo.app.appearance.AppearanceViewModel.Command.LaunchAppIcon
import com.duckduckgo.app.appearance.AppearanceViewModel.Command.LaunchOmnibarTypeSettings
import com.duckduckgo.app.appearance.AppearanceViewModel.Command.LaunchThemeSettings
import com.duckduckgo.app.appearance.AppearanceViewModel.Command.UpdateTheme
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ActivityAppearanceBinding
import com.duckduckgo.app.fire.FireActivity
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.DuckDuckGoTheme
import com.duckduckgo.common.ui.DuckDuckGoTheme.DARK
import com.duckduckgo.common.ui.DuckDuckGoTheme.LIGHT
import com.duckduckgo.common.ui.DuckDuckGoTheme.SYSTEM_DEFAULT
import com.duckduckgo.common.ui.sendThemeChangedBroadcast
import com.duckduckgo.common.ui.view.dialog.RadioListAlertDialogBuilder
import com.duckduckgo.common.ui.view.dialog.TextAlertDialogBuilder
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.navigation.api.getActivityParams
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import logcat.logcat
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(Default::class, screenName = "appearance")
@ContributeToActivityStarter(HighlightedItem::class, screenName = "appearance")
class AppearanceActivity : DuckDuckGoActivity() {
    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    @Inject
    lateinit var dispatchers: DispatcherProvider

    private val back: OnBackPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            pages.back()
        }
    }
    private val pages: BrowserPages by lazy {
        BrowserPages(findViewById<ViewGroup>(android.R.id.content)) { back.isEnabled = it }
    }
    private val picker = registerForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) home.importWallpaper(uri)
    }
    private val home: HomeEditor by lazy {
        HomeEditor(this, pages, lifecycleScope, dispatchers, {
            picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        }, {})
    }

    private val viewModel: AppearanceViewModel by bindViewModel()
    private val binding: ActivityAppearanceBinding by viewBinding()

    private val forceDarkModeToggleListener =
        CompoundButton.OnCheckedChangeListener { _, isChecked ->
            viewModel.onForceDarkModeSettingChanged(isChecked)

            TextAlertDialogBuilder(this)
                .setTitle(R.string.appearanceNightModeDialogTitle)
                .setMessage(R.string.appearanceNightModeDialogMessage)
                .setPositiveButton(R.string.appearanceNightModeDialogPrimaryCTA)
                .setNegativeButton(R.string.appearanceNightModeDialogSecondaryCTA)
                .addEventListener(
                    object : TextAlertDialogBuilder.EventListener() {
                        override fun onPositiveButtonClicked() {
                            FireActivity.triggerRestart(baseContext, false)
                        }

                        override fun onNegativeButtonClicked() {
                            // no-op
                        }
                    },
                ).show()
        }

    private val showFullUrlToggleListener =
        CompoundButton.OnCheckedChangeListener { _, isChecked ->
            viewModel.onFullUrlSettingChanged(isChecked)
        }

    private val showTrackersCountInTabSwitcher =
        CompoundButton.OnCheckedChangeListener { _, isChecked ->
            viewModel.onShowTrackersCountInTabSwitcherChanged(isChecked)
        }

    private val showTrackersCountInAddressBar =
        CompoundButton.OnCheckedChangeListener { _, isChecked ->
            viewModel.onShowTrackersCountInAddressBarChanged(isChecked)
        }

    private val changeIconFlow =
        registerForActivityResult(ChangeIconContract()) { resultOk ->
            if (resultOk) {
                logcat { "Icon changed." }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableTransparentEdgeToEdge()

        setContentView(binding.root)
        setupToolbar(binding.includeToolbar.toolbar)

        configureEdgeToEdgeInsets()

        onBackPressedDispatcher.addCallback(this, back)
        configureUiEventHandlers()
        observeViewModel()
        scrollToHighlightedItem()
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyNavigationBarInsets(binding.scrollView, drawBehindGestureNav = true)
    }

    private fun configureUiEventHandlers() {
        binding.editHome.setClickListener { home.customize() }
        binding.editNavigation.setClickListener { navigation() }
        binding.selectedThemeSetting.setClickListener { viewModel.userRequestedToChangeTheme() }
        binding.changeAppIconSetting.setOnClickListener { viewModel.userRequestedToChangeIcon() }
        val prefs = getSharedPreferences("dilobra_browser", MODE_PRIVATE)
        binding.tabStripSetting.quietlySetIsChecked(prefs.getBoolean("strip", true)) { _, checked ->
            prefs.edit().putBoolean("strip", checked).apply()
        }
        binding.translateSetting.quietlySetIsChecked(prefs.getBoolean("auto", true)) { _, checked ->
            prefs.edit().putBoolean("auto", checked).apply()
        }
    }

    private fun navigation() {
        val prefs = getSharedPreferences("dilobra_sidebar", MODE_PRIVATE)
        fun edit(title: Int, key: String, editor: ActionEditor) {
            val panel = editor.content(this)
            pages.show(
                title, panel,
                pages.action(getString(MenuR.string.dilobraActionReset)) { editor.reset(panel) },
                pages.action(getString(MenuR.string.dilobraActionSave)) {
                    prefs.edit().putString(key, editor.selection().joinToString(",")).apply()
                    pages.back()
                },
                scroll = false,
            )
        }
        val content = pages.column()
        content.addView(pages.action(getString(R.string.navigationToolbar)) {
            val labels = linkedMapOf(
                "add" to getString(MenuR.string.browserMenuNewTab) + " / " + getString(MenuR.string.browserMenuAutofill),
                "bookmarks" to getString(MenuR.string.browserMenuBookmarks),
                "fire" to getString(MenuR.string.browserMenuFireTabsData),
                "tabs" to getString(MenuR.string.dilobraMenuRecent),
            )
            val defaults = labels.keys.toList()
            val selected = prefs.getString("toolbar", null)?.split(',')?.filter { it in labels } ?: defaults
            edit(R.string.navigationToolbar, "toolbar", ActionEditor(labels, selected, defaults))
        })
        content.addView(pages.action(getString(R.string.appearanceMenu)) {
            edit(R.string.appearanceMenu, "rows", BrowserSideMenu.menuEditor(this))
        })
        pages.show(R.string.appearanceNavigation, content)
    }

    private fun observeViewModel() {
        viewModel
            .viewState()
            .flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
            .onEach { viewState ->
                viewState.let {
                    updateSelectedTheme(it.theme)
                    binding.changeAppIcon.setImageResource(it.appIcon.icon)
                    if (it.showAppIconSettingFirst) {
                        moveAppIconSettingFirst()
                    }
                    binding.experimentalNightMode.quietlySetIsChecked(viewState.forceDarkModeEnabled, forceDarkModeToggleListener)
                    binding.experimentalNightMode.isVisible = viewState.supportsForceDarkMode && viewState.canForceDarkMode
                    binding.showFullUrlSetting.quietlySetIsChecked(viewState.isFullUrlEnabled, showFullUrlToggleListener)
                    binding.showTrackersCountInTabSwitcher.quietlySetIsChecked(
                        viewState.isTrackersCountInTabSwitcherEnabled,
                        showTrackersCountInTabSwitcher,
                    )
                    binding.showTrackersCountInAddressBar.quietlySetIsChecked(
                        viewState.isAddressBarTrackersAnimationEnabled,
                        showTrackersCountInAddressBar,
                    )
                }
            }.launchIn(lifecycleScope)

        viewModel
            .commands()
            .flowWithLifecycle(lifecycle, Lifecycle.State.CREATED)
            .onEach { processCommand(it) }
            .launchIn(lifecycleScope)
    }

    private fun updateSelectedTheme(selectedTheme: DuckDuckGoTheme) {
        val subtitle =
            getString(
                when (selectedTheme) {
                    DARK -> R.string.settingsDarkTheme
                    LIGHT -> R.string.settingsLightTheme
                    SYSTEM_DEFAULT -> R.string.settingsSystemTheme
                },
            )
        binding.selectedThemeSetting.setSecondaryText(subtitle)
    }

    private fun processCommand(it: Command) {
        when (it) {
            is LaunchAppIcon -> launchAppIconChange()
            is UpdateTheme -> sendThemeChangedBroadcast()
            is LaunchThemeSettings -> launchThemeSelector(it.theme)
            is LaunchOmnibarTypeSettings -> scrollToAddressBarOption()
        }
    }

    private fun launchAppIconChange() {
        changeIconFlow.launch(null)
    }

    /** Reordered here rather than in the layout so the screen is untouched when the flag is off. */
    private fun moveAppIconSettingFirst() {
        val container = binding.changeAppIconSetting.parent as ViewGroup
        if (container.indexOfChild(binding.changeAppIconSetting) == 0) return

        container.removeView(binding.changeAppIconSetting)
        container.addView(binding.changeAppIconSetting, 0)
        binding.changeAppIconSetting.updateLayoutParams<MarginLayoutParams> {
            topMargin = resources.getDimensionPixelSize(CommonR.dimen.keyline_4)
        }
        binding.selectedThemeSetting.updateLayoutParams<MarginLayoutParams> { topMargin = 0 }
    }

    private fun launchThemeSelector(theme: DuckDuckGoTheme) {
        val currentTheme = theme.getOptionIndex()
        RadioListAlertDialogBuilder(this)
            .setTitle(R.string.settingsTheme)
            .setOptions(
                listOf(
                    R.string.settingsSystemTheme,
                    R.string.settingsLightTheme,
                    R.string.settingsDarkTheme,
                ),
                currentTheme,
            ).setPositiveButton(R.string.settingsThemeDialogSave)
            .setNegativeButton(R.string.cancel)
            .addEventListener(
                object : RadioListAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked(selectedItem: Int) {
                        val selectedTheme =
                            when (selectedItem) {
                                2 -> LIGHT
                                3 -> DARK
                                else -> SYSTEM_DEFAULT
                            }
                        viewModel.onThemeSelected(selectedTheme)
                    }
                },
            ).show()
    }

    private fun scrollToHighlightedItem() {
        intent.getActivityParams(HighlightedItem::class.java)?.let { params ->
            if (params.highlightedItem == ADDRESS_BAR) {
                binding.tabStripSetting.post {
                    scrollToAddressBarOption()
                    highlightAddressBarOption()
                }
            }
        }
    }

    private fun scrollToAddressBarOption() {
        val scrollTo = binding.tabStripSetting.top
        binding.scrollView.smoothScrollTo(0, scrollTo)
    }

    private fun highlightAddressBarOption() {
        val highlightColor = getColorFromAttr(com.duckduckgo.mobile.android.R.attr.daxColorContainer)
        val transparentColor = ContextCompat.getColor(applicationContext, android.R.color.transparent)

        val totalAnimationDuration = FADE_DURATION * TRANSITIONS

        val colorAnimator = ValueAnimator.ofArgb(transparentColor, highlightColor, transparentColor, highlightColor, transparentColor, highlightColor)
        colorAnimator.duration = totalAnimationDuration
        colorAnimator.addUpdateListener { animator ->
            binding.tabStripSetting.setBackgroundColor(animator.animatedValue as Int)
        }
        colorAnimator.start()
    }

    companion object {
        private const val ADDRESS_BAR = "addressBar"
        private const val FADE_DURATION = 300L
        private const val TRANSITIONS = 5
    }
}
