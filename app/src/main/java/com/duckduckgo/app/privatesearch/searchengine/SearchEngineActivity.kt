package com.duckduckgo.app.privatesearch.searchengine

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.setPadding
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ActivitySearchEngineBinding
import com.duckduckgo.app.browser.databinding.ItemSearchEngineBinding
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.di.scopes.ActivityScope
import javax.inject.Inject

@InjectWith(ActivityScope::class)
class SearchEngineActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var searchEnginePreferences: SearchEnginePreferences

    private val binding: ActivitySearchEngineBinding by viewBinding()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        renderEngines()
    }

    private fun renderEngines() {
        val container = binding.enginesContainer
        container.removeAllViews()
        val inflater = LayoutInflater.from(this)
        val selected = searchEnginePreferences.getSelectedEngine()

        SearchEngineType.entries.forEach { engine ->
            val itemBinding = ItemSearchEngineBinding.inflate(inflater, container, false)
            itemBinding.engineIcon.setImageResource(engine.iconRes)
            if (engine == SearchEngineType.CUSTOM) {
                val customUrl = searchEnginePreferences.getCustomUrlTemplate()
                itemBinding.engineName.text = if (customUrl.isNotBlank()) {
                    searchEnginePreferences.getCustomName()
                } else {
                    getString(R.string.searchEngineCustomTitle)
                }
                itemBinding.engineSubtitle.text = customUrl.ifBlank {
                    getString(R.string.searchEngineCustomSubtitle)
                }
            } else {
                itemBinding.engineName.text = if (engine == SearchEngineType.BRAVE) {
                    getString(R.string.searchEngineBraveDefault)
                } else {
                    engine.displayName
                }
                itemBinding.engineSubtitle.text = engine.domainLabel
            }

            itemBinding.engineRadio.isChecked = engine == selected

            itemBinding.root.setOnClickListener {
                if (engine == SearchEngineType.CUSTOM) {
                    showCustomEngineDialog()
                } else {
                    searchEnginePreferences.setSelectedEngine(engine)
                    renderEngines()
                }
            }

            container.addView(itemBinding.root)
        }
    }

    private fun showCustomEngineDialog() {
        val pad = (20 * resources.displayMetrics.density).toInt()
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad)
        }
        val nameInput = EditText(this).apply {
            hint = getString(R.string.searchEngineCustomNameHint)
            setText(searchEnginePreferences.getCustomName().takeIf { it != "Custom" }.orEmpty())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        val urlInput = EditText(this).apply {
            hint = getString(R.string.searchEngineCustomUrlHint)
            setText(searchEnginePreferences.getCustomUrlTemplate())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        form.addView(nameInput)
        form.addView(urlInput)

        AlertDialog.Builder(this)
            .setTitle(R.string.searchEngineCustomDialogTitle)
            .setMessage(R.string.searchEngineCustomDialogMessage)
            .setView(form)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val url = urlInput.text?.toString()?.trim().orEmpty()
                val name = nameInput.text?.toString()?.trim().orEmpty().ifBlank { "Custom" }
                if (url.startsWith("https://") || url.startsWith("http://")) {
                    searchEnginePreferences.saveCustomEngine(name, url)
                    renderEngines()
                } else {
                    Toast.makeText(this, R.string.searchEngineCustomInvalidUrl, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, SearchEngineActivity::class.java)
    }
}
