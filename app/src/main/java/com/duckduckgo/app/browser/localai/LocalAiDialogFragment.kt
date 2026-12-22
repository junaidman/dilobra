// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.localai

import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.browser.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * Clean local AI chat surface backed by LiquidAI/LFM2.5-350M-GGUF.
 * Opens full-screen from the Home AI pill and as a sheet over websites from the toolbar sparkle icon.
 */
class LocalAiDialogFragment : DialogFragment() {

    private lateinit var modelManager: LocalAiModelManager
    private lateinit var engine: LocalAiEngine
    private lateinit var historyStore: LocalAiHistoryStore

    private var isFullScreen: Boolean = true
    private var isPrivate: Boolean = false
    private var pageContext: AiPageContext? = null
    private var currentConversation: AiConversation = AiConversation(title = "New chat")
    private var webSearchEnabled: Boolean = false
    private var generationJob: Job? = null
    private var downloadJob: Job? = null

    private lateinit var messagesContainer: LinearLayout
    private lateinit var scrollView: ScrollView
    private lateinit var composerContainer: View
    private lateinit var inputField: EditText
    private lateinit var sendButton: ImageView
    private lateinit var webChip: LinearLayout
    private lateinit var webChipLabel: TextView
    private lateinit var setupContainer: LinearLayout
    private lateinit var setupTitle: TextView
    private lateinit var setupBody: TextView
    private lateinit var setupProgress: ProgressBar
    private lateinit var setupProgressText: TextView
    private lateinit var setupActionBtn: Button
    private var showingDoneStep: Boolean = false
    private var wasDownloading: Boolean = false
    private var pendingAutoSummarize: Boolean = false

    private var streamingBodyContainer: LinearLayout? = null
    private var isDark = false
    private var bgColor = Color.WHITE
    private var surfaceColor = Color.parseColor("#F2F3F5")
    private var borderColor = Color.parseColor("#E0E2E6")
    private var primaryText = Color.parseColor("#181A1F")
    private var secondaryText = Color.parseColor("#5F6368")
    private var accentColor = Color.parseColor("#2B6CB0")
    private var linkColor = Color.parseColor("#1A73E8")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val args = arguments
        isFullScreen = args?.getBoolean(ARG_FULL_SCREEN, true) ?: true
        isPrivate = args?.getBoolean(ARG_PRIVATE, false) ?: false
        val pageTitle = args?.getString(ARG_PAGE_TITLE)
        val pageUrl = args?.getString(ARG_PAGE_URL)
        val pageText = args?.getString(ARG_PAGE_TEXT)
        if (!pageUrl.isNullOrBlank() && !pageText.isNullOrBlank()) {
            pageContext = AiPageContext(
                title = pageTitle.orEmpty().ifBlank { pageUrl },
                url = pageUrl,
                text = pageText.take(LocalAiSpec.MAX_PAGE_CONTEXT_CHARS),
            )
            currentConversation = AiConversation(
                title = pageContext?.title?.take(48) ?: "Page summary",
                pageUrl = pageUrl,
                pageTitle = pageTitle,
            )
        }
        val ctx = requireContext().applicationContext
        modelManager = LocalAiModelManager(ctx)
        engine = LocalAiEngine(modelManager)
        historyStore = LocalAiHistoryStore(ctx)
        setStyle(STYLE_NO_TITLE, 0)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return super.onCreateDialog(savedInstanceState).apply {
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            if (isFullScreen) {
                win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                win.setGravity(Gravity.CENTER)
            } else {
                val sheetHeight = (resources.displayMetrics.heightPixels * 0.80f).toInt()
                win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, sheetHeight)
                win.setGravity(Gravity.BOTTOM)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val ctx = requireContext()
        isDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        if (isDark) {
            bgColor = Color.parseColor("#141518")
            surfaceColor = Color.parseColor("#22252B")
            borderColor = Color.parseColor("#32363F")
            primaryText = Color.parseColor("#F1F3F5")
            secondaryText = Color.parseColor("#A4AAB4")
            accentColor = Color.parseColor("#4D8DF6")
            linkColor = Color.parseColor("#7AB0FF")
        }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(bgColor)
                if (!isFullScreen) {
                    val r = dp(20).toFloat()
                    cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                }
            }
        }

        // Sheet drag handle when opened over a website
        if (!isFullScreen) {
            val handle = View(ctx).apply {
                background = GradientDrawable().apply {
                    setColor(borderColor)
                    cornerRadius = dp(3).toFloat()
                }
            }
            root.addView(
                handle,
                LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(8)
                    bottomMargin = dp(4)
                },
            )
        }

        // Top bar: History (left) | Title (center) | Close (right)
        root.addView(buildTopBar(ctx))

        // Thin divider
        root.addView(View(ctx).apply { setBackgroundColor(borderColor) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))

        // Private mode notice if opened from Fire tab
        if (isPrivate) {
            root.addView(
                TextView(ctx).apply {
                    text = getString(R.string.dilobraAiPrivateNotice)
                    setTextColor(secondaryText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                    setBackgroundColor(surfaceColor)
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }

        // Optional attached webpage chip
        pageContext?.let { page ->
            val host = LocalAiWebSearch.extractDomain(page.url) ?: page.url
            val chip = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(6), dp(12), dp(6))
                background = roundedDrawable(surfaceColor, borderColor, 16)
            }
            chip.addView(
                ImageView(ctx).apply {
                    setImageResource(R.drawable.dilobra_ai_globe_24)
                    setColorFilter(secondaryText)
                },
                LinearLayout.LayoutParams(dp(16), dp(16)),
            )
            chip.addView(
                TextView(ctx).apply {
                    text = "Reading: ${page.title.take(42)} ($host)"
                    setTextColor(primaryText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    maxLines = 1
                    setPadding(dp(8), 0, 0, 0)
                },
            )
            root.addView(
                chip,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(14), dp(8), dp(14), dp(2))
                },
            )
        }

        // Simple centered setup flow shown before the model is downloaded:
        // Install -> Progress -> Done -> Chat
        setupContainer = buildSetupView(ctx)
        root.addView(setupContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Messages area
        scrollView = ScrollView(ctx).apply {
            isFillViewport = true
            clipToPadding = false
        }
        messagesContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }
        scrollView.addView(messagesContainer, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scrollView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Clean bottom composer (NO image attachment button)
        composerContainer = buildComposer(ctx)
        root.addView(composerContainer)

        pendingAutoSummarize = pageContext != null && currentConversation.messages.isEmpty()
        observeModelState()
        renderMessages()

        // If the model is already ready and opened from a website's AI icon, summarize right away.
        if (pendingAutoSummarize && modelManager.isModelDownloaded()) {
            pendingAutoSummarize = false
            val summarizePrompt = getString(R.string.dilobraAiSummarizePrompt)
            root.post { sendMessage(summarizePrompt) }
        }

        return root
    }

    private fun buildTopBar(ctx: Context): View {
        val bar = FrameLayout(ctx).apply {
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val historyBtn = ImageView(ctx).apply {
            setImageResource(R.drawable.dilobra_ai_history_24)
            setColorFilter(primaryText)
            contentDescription = getString(R.string.dilobraAiHistory)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { showHistoryDialog() }
        }
        bar.addView(historyBtn, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.START or Gravity.CENTER_VERTICAL))

        val titleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.dilobra_ai_sparkle_24)
                setColorFilter(accentColor)
            },
            LinearLayout.LayoutParams(dp(18), dp(18)),
        )
        titleRow.addView(
            TextView(ctx).apply {
                text = getString(R.string.dilobraAiTitle)
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(6), 0, 0, 0)
            },
        )
        bar.addView(
            titleRow,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )

        val closeBtn = ImageView(ctx).apply {
            setImageResource(R.drawable.dilobra_media_close_24)
            setColorFilter(primaryText)
            contentDescription = getString(R.string.dilobraAiClose)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { dismissAllowingStateLoss() }
        }
        bar.addView(closeBtn, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.END or Gravity.CENTER_VERTICAL))
        return bar
    }

    private fun buildSetupView(ctx: Context): LinearLayout {
        val wrapper = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(24), dp(32), dp(24))
        }
        val iconCircle = FrameLayout(ctx).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(surfaceColor)
                setStroke(dp(1), borderColor)
            }
        }
        iconCircle.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.dilobra_ai_sparkle_24)
                setColorFilter(accentColor)
            },
            FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER),
        )
        wrapper.addView(iconCircle, LinearLayout.LayoutParams(dp(68), dp(68)).apply { bottomMargin = dp(20) })

        setupTitle = TextView(ctx).apply {
            text = getString(R.string.dilobraAiSetupTitle)
            setTextColor(primaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        wrapper.addView(setupTitle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        setupBody = TextView(ctx).apply {
            text = getString(R.string.dilobraAiSetupBody)
            setTextColor(secondaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            gravity = Gravity.CENTER
            setLineSpacing(dp(3).toFloat(), 1.2f)
        }
        wrapper.addView(
            setupBody,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
            },
        )

        setupProgress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        wrapper.addView(
            setupProgress,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)).apply {
                topMargin = dp(22)
            },
        )

        setupProgressText = TextView(ctx).apply {
            setTextColor(secondaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        wrapper.addView(
            setupProgressText,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            },
        )

        setupActionBtn = Button(ctx).apply {
            text = getString(R.string.dilobraAiDownloadAction)
            isAllCaps = false
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = roundedDrawable(accentColor, accentColor, 24)
            setPadding(dp(28), dp(12), dp(28), dp(12))
            minHeight = dp(48)
            setOnClickListener { onSetupActionClicked() }
        }
        wrapper.addView(
            setupActionBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(24)
            },
        )
        return wrapper
    }

    private fun buildComposer(ctx: Context): View {
        val outer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(12))
            setBackgroundColor(bgColor)
        }
        // Compact web-search toggle chip (no image attachment button anywhere)
        webChip = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setOnClickListener {
                webSearchEnabled = !webSearchEnabled
                updateWebChip()
            }
        }
        webChip.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.dilobra_ai_globe_24)
            },
            LinearLayout.LayoutParams(dp(15), dp(15)),
        )
        webChipLabel = TextView(ctx).apply {
            text = getString(R.string.dilobraAiWebSearch)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(dp(6), 0, 0, 0)
        }
        webChip.addView(webChipLabel)
        updateWebChip()
        outer.addView(
            webChip,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            },
        )

        val pill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedDrawable(surfaceColor, borderColor, 26)
            setPadding(dp(16), dp(4), dp(6), dp(4))
        }
        inputField = EditText(ctx).apply {
            hint = getString(R.string.dilobraAiHint)
            setHintTextColor(secondaryText)
            setTextColor(primaryText)
            textSize = 15f
            background = null
            maxLines = 4
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEND ||
                    (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN && !event.isShiftPressed)
                ) {
                    handleSendOrStop()
                    true
                } else {
                    false
                }
            }
        }
        sendButton = ImageView(ctx).apply {
            setImageResource(R.drawable.dilobra_ai_send_24)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(accentColor)
            }
            setOnClickListener { handleSendOrStop() }
        }
        pill.addView(inputField, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pill.addView(sendButton, LinearLayout.LayoutParams(dp(40), dp(40)).apply { leftMargin = dp(6) })
        outer.addView(pill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return outer
    }

    private fun updateWebChip() {
        val color = if (webSearchEnabled) accentColor else secondaryText
        webChip.background = roundedDrawable(
            if (webSearchEnabled) (if (isDark) Color.parseColor("#1D2E4A") else Color.parseColor("#E8F0FE")) else Color.TRANSPARENT,
            if (webSearchEnabled) accentColor else borderColor,
            16,
        )
        (webChip.getChildAt(0) as? ImageView)?.setColorFilter(color)
        webChipLabel.setTextColor(color)
    }

    private fun observeModelState() {
        viewLifecycleOwner.lifecycleScope.launch {
            modelManager.state.collectLatest { st ->
                when (st) {
                    AiModelState.NotDownloaded -> {
                        wasDownloading = false
                        showingDoneStep = false
                        showSetupStep(
                            title = getString(R.string.dilobraAiSetupTitle),
                            body = getString(R.string.dilobraAiSetupBody),
                            buttonText = getString(R.string.dilobraAiDownloadAction),
                            showProgress = false,
                        )
                    }
                    is AiModelState.Downloading -> {
                        wasDownloading = true
                        showingDoneStep = false
                        val pct = if (st.totalBytes > 0) ((st.downloadedBytes * 100) / st.totalBytes).toInt() else 0
                        val mbDone = st.downloadedBytes / (1024 * 1024)
                        val mbTotal = st.totalBytes / (1024 * 1024)
                        showSetupStep(
                            title = getString(R.string.dilobraAiDownloading),
                            body = getString(R.string.dilobraAiSetupBody),
                            buttonText = getString(R.string.dilobraAiDownloadCancel),
                            showProgress = true,
                            progress = pct,
                            progressLabel = "$pct%  ·  $mbDone / $mbTotal MB",
                        )
                    }
                    AiModelState.Ready -> {
                        if (wasDownloading) {
                            wasDownloading = false
                            showingDoneStep = true
                            showSetupStep(
                                title = getString(R.string.dilobraAiDoneTitle),
                                body = getString(R.string.dilobraAiDoneBody),
                                buttonText = getString(R.string.dilobraAiStartChat),
                                showProgress = false,
                            )
                        } else if (!showingDoneStep) {
                            showChatStep()
                        }
                    }
                    is AiModelState.Error -> {
                        wasDownloading = false
                        showingDoneStep = false
                        showSetupStep(
                            title = getString(R.string.dilobraAiSetupTitle),
                            body = st.message,
                            buttonText = getString(R.string.dilobraAiRetry),
                            showProgress = false,
                        )
                    }
                }
            }
        }
    }

    private fun showSetupStep(
        title: String,
        body: String,
        buttonText: String,
        showProgress: Boolean,
        progress: Int = 0,
        progressLabel: String = "",
    ) {
        setupContainer.visibility = View.VISIBLE
        scrollView.visibility = View.GONE
        composerContainer.visibility = View.GONE
        setupTitle.text = title
        setupBody.text = body
        setupActionBtn.text = buttonText
        setupProgress.visibility = if (showProgress) View.VISIBLE else View.GONE
        setupProgressText.visibility = if (showProgress) View.VISIBLE else View.GONE
        if (showProgress) {
            setupProgress.progress = progress
            setupProgressText.text = progressLabel
        }
    }

    private fun showChatStep() {
        setupContainer.visibility = View.GONE
        scrollView.visibility = View.VISIBLE
        composerContainer.visibility = View.VISIBLE
        if (pendingAutoSummarize) {
            pendingAutoSummarize = false
            val summarizePrompt = getString(R.string.dilobraAiSummarizePrompt)
            view?.post { sendMessage(summarizePrompt) }
        }
    }

    private fun onSetupActionClicked() {
        when {
            showingDoneStep -> {
                showingDoneStep = false
                showChatStep()
            }
            modelManager.state.value is AiModelState.Downloading -> {
                modelManager.cancelDownload()
            }
            else -> {
                downloadJob?.cancel()
                downloadJob = viewLifecycleOwner.lifecycleScope.launch {
                    modelManager.downloadModel()
                }
            }
        }
    }

    private fun handleSendOrStop() {
        if (generationJob?.isActive == true) {
            engine.cancel()
            generationJob?.cancel()
            updateSendButton(streaming = false)
            return
        }
        val text = inputField.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        inputField.setText("")
        sendMessage(text)
    }

    private fun sendMessage(prompt: String, regenerateLast: Boolean = false) {
        generationJob?.cancel()
        val existing = currentConversation.messages.toMutableList()
        if (!regenerateLast) {
            existing.add(AiMessage(role = AiMessage.Role.USER, content = prompt))
            if (currentConversation.title == "New chat") {
                currentConversation = currentConversation.copy(title = prompt.take(48))
            }
        } else if (existing.lastOrNull()?.role == AiMessage.Role.ASSISTANT) {
            existing.removeAt(existing.lastIndex)
        }
        val assistantMsg = AiMessage(role = AiMessage.Role.ASSISTANT, content = "")
        existing.add(assistantMsg)
        currentConversation = currentConversation.copy(messages = existing)
        renderMessages()
        updateSendButton(streaming = true)

        val useSearch = LocalAiWebSearch.shouldUseWebSearch(prompt, webSearchEnabled)
        generationJob = viewLifecycleOwner.lifecycleScope.launch {
            var sources: List<AiSource> = emptyList()
            if (useSearch) {
                updateStreamingBody("Searching the web for the latest info…")
                sources = LocalAiWebSearch.search(prompt)
            }
            val buffer = StringBuilder()
            val historyForPrompt = currentConversation.messages.dropLast(1)
            engine.streamReply(
                history = historyForPrompt,
                pageContext = pageContext,
                webSources = sources,
            ) { token ->
                buffer.append(token)
                activity?.runOnUiThread {
                    if (isAdded) updateStreamingBody(buffer.toString())
                }
            }
            val finalContent = buffer.toString().ifBlank { "No response generated. Please try again." }
            val updated = currentConversation.messages.toMutableList()
            if (updated.isNotEmpty()) {
                updated[updated.lastIndex] = updated.last().copy(content = finalContent, sources = sources)
            }
            currentConversation = currentConversation.copy(messages = updated, updatedAtMs = System.currentTimeMillis())
            persistIfAllowed()
            updateSendButton(streaming = false)
            renderMessages()
        }
    }

    private fun updateStreamingBody(text: String) {
        val target = streamingBodyContainer ?: return
        LocalAiMarkdown.renderInto(
            container = target,
            markdown = text,
            primaryTextColor = primaryText,
            secondaryTextColor = secondaryText,
            surfaceColor = surfaceColor,
            borderColor = borderColor,
            linkColor = linkColor,
            onOpenUrl = ::openUrl,
        )
        scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
    }

    private fun updateSendButton(streaming: Boolean) {
        sendButton.setImageResource(if (streaming) R.drawable.dilobra_ai_stop_24 else R.drawable.dilobra_ai_send_24)
    }

    private fun renderMessages() {
        val ctx = requireContext()
        messagesContainer.removeAllViews()
        streamingBodyContainer = null

        val msgs = currentConversation.messages
        if (msgs.isEmpty()) {
            messagesContainer.addView(
                TextView(ctx).apply {
                    text = getString(R.string.dilobraAiEmptyState)
                    setTextColor(secondaryText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    gravity = Gravity.CENTER
                    setPadding(dp(24), dp(48), dp(24), dp(24))
                },
            )
            return
        }

        msgs.forEachIndexed { index, msg ->
            if (msg.role == AiMessage.Role.USER) {
                // User message inside clean soft rounded block (like Chrome screenshot)
                val wrapper = FrameLayout(ctx)
                val bubble = TextView(ctx).apply {
                    text = msg.content
                    setTextColor(primaryText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    background = roundedDrawable(surfaceColor, borderColor, 18)
                    setPadding(dp(16), dp(11), dp(16), dp(11))
                    setTextIsSelectable(true)
                }
                val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END).apply {
                    leftMargin = dp(48)
                }
                wrapper.addView(bubble, lp)
                messagesContainer.addView(
                    wrapper,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = if (index == 0) 0 else dp(16)
                    },
                )
            } else {
                // AI response rendered DIRECTLY without any bubble/box
                val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                val isLastStreaming = index == msgs.lastIndex && generationJob?.isActive == true
                if (isLastStreaming) streamingBodyContainer = body
                LocalAiMarkdown.renderInto(
                    container = body,
                    markdown = if (msg.content.isEmpty() && isLastStreaming) "Thinking…" else msg.content,
                    primaryTextColor = primaryText,
                    secondaryTextColor = secondaryText,
                    surfaceColor = surfaceColor,
                    borderColor = borderColor,
                    linkColor = linkColor,
                    onOpenUrl = ::openUrl,
                )
                messagesContainer.addView(
                    body,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(12)
                    },
                )

                // Footer row: Sources pill (small circular badges) + Copy + Regenerate
                if (!isLastStreaming && msg.content.isNotBlank()) {
                    messagesContainer.addView(buildAssistantActions(ctx, msg, index))
                }
            }
        }
        scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
    }

    private fun buildAssistantActions(ctx: Context, msg: AiMessage, index: Int): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(4))
        }

        // Copy button
        val copyBtn = ImageView(ctx).apply {
            setImageResource(R.drawable.dilobra_ai_copy_24)
            setColorFilter(secondaryText)
            contentDescription = getString(R.string.dilobraAiCopy)
            setPadding(dp(6), dp(6), dp(10), dp(6))
            setOnClickListener {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Dilobra AI", LocalAiMarkdown.toPlainText(msg.content)))
                Toast.makeText(ctx, R.string.dilobraAiCopied, Toast.LENGTH_SHORT).show()
            }
        }
        row.addView(copyBtn, LinearLayout.LayoutParams(dp(34), dp(32)))

        // Regenerate button (on last assistant message)
        if (index == currentConversation.messages.lastIndex) {
            val regenBtn = ImageView(ctx).apply {
                setImageResource(R.drawable.dilobra_ai_regen_24)
                setColorFilter(secondaryText)
                contentDescription = getString(R.string.dilobraAiRegenerate)
                setPadding(dp(6), dp(6), dp(10), dp(6))
                setOnClickListener {
                    val userPrompt = currentConversation.messages.lastOrNull { it.role == AiMessage.Role.USER }?.content
                        ?: return@setOnClickListener
                    sendMessage(userPrompt, regenerateLast = true)
                }
            }
            row.addView(regenBtn, LinearLayout.LayoutParams(dp(34), dp(32)))
        }

        // Sources pill with small circular site-letter logo badges
        if (msg.sources.isNotEmpty()) {
            val pill = buildSourcesPill(ctx, msg.sources)
            row.addView(
                pill,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    leftMargin = dp(8)
                },
            )
        }
        return row
    }

    private fun buildSourcesPill(ctx: Context, sources: List<AiSource>): View {
        val pill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedDrawable(surfaceColor, borderColor, 16)
            setPadding(dp(8), dp(4), dp(10), dp(4))
            setOnClickListener { showSourcesDialog(sources) }
        }
        val palette = intArrayOf(
            Color.parseColor("#1A73E8"),
            Color.parseColor("#0F9D58"),
            Color.parseColor("#E37400"),
            Color.parseColor("#9334E6"),
        )
        sources.take(3).forEachIndexed { idx, src ->
            val badge = TextView(ctx).apply {
                text = src.domain.firstOrNull()?.uppercaseChar()?.toString() ?: "•"
                setTextColor(Color.WHITE)
                textSize = 9.5f
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(palette[abs(src.domain.hashCode()) % palette.size])
                    setStroke(dp(1), bgColor)
                }
            }
            pill.addView(
                badge,
                LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                    if (idx > 0) leftMargin = -dp(5)
                },
            )
        }
        pill.addView(
            TextView(ctx).apply {
                text = "${sources.size} ${getString(R.string.dilobraAiSources).lowercase(Locale.ROOT)}"
                setTextColor(secondaryText)
                textSize = 11.5f
                setPadding(dp(6), 0, 0, 0)
            },
        )
        return pill
    }

    private fun showSourcesDialog(sources: List<AiSource>) {
        val labels = sources.map { "${it.title}\n${it.domain}" }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.dilobraAiSources)
            .setItems(labels) { _, which -> openUrl(sources[which].url) }
            .setNegativeButton(R.string.dilobraAiClose, null)
            .show()
    }

    private fun showHistoryDialog() {
        val ctx = requireContext()
        val saved = historyStore.list()
        val options = mutableListOf("+ ${getString(R.string.dilobraAiNewChat)}")
        saved.forEach { options.add(it.title) }
        val builder = AlertDialog.Builder(ctx).setTitle(R.string.dilobraAiHistory)
        if (saved.isEmpty()) {
            builder.setMessage(R.string.dilobraAiNoHistory)
                .setPositiveButton(R.string.dilobraAiNewChat) { _, _ -> startNewChat() }
                .setNegativeButton(R.string.dilobraAiClose, null)
        } else {
            builder.setItems(options.toTypedArray()) { _, which ->
                if (which == 0) {
                    startNewChat()
                } else {
                    generationJob?.cancel()
                    currentConversation = saved[which - 1]
                    renderMessages()
                }
            }
            builder.setNeutralButton(R.string.dilobraAiClearHistory) { _, _ ->
                historyStore.clearAll()
                startNewChat()
            }
            builder.setNegativeButton(R.string.dilobraAiClose, null)
        }
        if (modelManager.isModelDownloaded()) {
            builder.setPositiveButton(R.string.dilobraAiDeleteModel) { _, _ ->
                modelManager.deleteModel()
            }
        }
        builder.show()
    }

    private fun startNewChat() {
        generationJob?.cancel()
        currentConversation = AiConversation(title = "New chat")
        updateSendButton(streaming = false)
        renderMessages()
    }

    private fun persistIfAllowed() {
        if (isPrivate) return
        if (currentConversation.messages.isEmpty()) return
        historyStore.save(currentConversation)
    }

    private fun openUrl(url: String) {
        if (!LocalAiWebSearch.isSafePublicUrl(url)) return
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    override fun onDestroyView() {
        generationJob?.cancel()
        engine.cancel()
        streamingBodyContainer = null
        super.onDestroyView()
    }

    private fun roundedDrawable(fill: Int, stroke: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    companion object {
        private const val TAG = "DilobraLocalAi"
        private const val ARG_FULL_SCREEN = "full_screen"
        private const val ARG_PRIVATE = "is_private"
        private const val ARG_PAGE_TITLE = "page_title"
        private const val ARG_PAGE_URL = "page_url"
        private const val ARG_PAGE_TEXT = "page_text"

        fun showFullScreen(fragmentManager: FragmentManager) {
            if (fragmentManager.findFragmentByTag(TAG) != null) return
            LocalAiDialogFragment().apply {
                arguments = Bundle().apply { putBoolean(ARG_FULL_SCREEN, true) }
            }.show(fragmentManager, TAG)
        }

        fun showForPage(
            fragmentManager: FragmentManager,
            pageTitle: String,
            pageUrl: String,
            pageText: String,
            isPrivate: Boolean,
        ) {
            if (fragmentManager.findFragmentByTag(TAG) != null) return
            LocalAiDialogFragment().apply {
                arguments = Bundle().apply {
                    putBoolean(ARG_FULL_SCREEN, false)
                    putBoolean(ARG_PRIVATE, isPrivate)
                    putString(ARG_PAGE_TITLE, pageTitle)
                    putString(ARG_PAGE_URL, pageUrl)
                    putString(ARG_PAGE_TEXT, pageText.take(LocalAiSpec.MAX_PAGE_CONTEXT_CHARS))
                }
            }.show(fragmentManager, TAG)
        }
    }
}
