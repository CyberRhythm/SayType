package com.saytype.ime.ime

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.saytype.ime.R
import com.saytype.ime.asr.AsrEngine
import com.saytype.ime.models.ModelCatalog
import com.saytype.ime.models.ModelRepository
import com.saytype.ime.models.ReplacementEngine
import com.saytype.ime.models.ReplacementRepository
import com.saytype.ime.ui.MainActivity
import java.util.Locale

class SayTypeImeService : InputMethodService(), AsrEngine.Listener, SoftKeyboardView.Listener {

    private enum class ForcedInputMode { NONE, NUMBERS, ENGLISH }

    private lateinit var repo: ModelRepository
    private lateinit var replacementRepo: ReplacementRepository
    private lateinit var engine: AsrEngine
    private val mainHandler = Handler(Looper.getMainLooper())

    private var clipboardManager: ClipboardManager? = null
    private val clipboardHistory = ArrayDeque<String>()
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        captureCurrentClipboard()
    }

    private var voicePanel: View? = null
    private var textKeyboardView: SoftKeyboardView? = null
    private var tvStatus: TextView? = null
    private var redDot: View? = null
    private var tvLangChip: TextView? = null
    private var langPickerBar: HorizontalScrollView? = null
    private var langPickerContainer: LinearLayout? = null
    private var tvLivePreview: TextView? = null
    private var edgeGlow: VoiceEdgeGlowView? = null
    private var btnMic: MicPulseButtonView? = null
    private var btnPunct1: TextView? = null
    private var btnPunct2: TextView? = null
    private var btnPunct3: TextView? = null

    private var isTextMode = false
    private var composingActive = false
    private var composingNeedsSpace = false
    private var recordStartMs = 0L
    private var dotPulseOn = true
    private var lastCommittedSnippet = ""

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (!engine.isListening()) return
            val elapsedSec = ((System.currentTimeMillis() - recordStartMs) / 1000L).coerceAtLeast(0L)
            val mm = elapsedSec / 60L
            val ss = elapsedSec % 60L
            tvStatus?.text = String.format(Locale.US, "%d:%02d", mm, ss)
            dotPulseOn = !dotPulseOn
            redDot?.animate()?.alpha(if (dotPulseOn) 1f else 0.25f)?.setDuration(420L)?.start()
            mainHandler.postDelayed(this, 500L)
        }
    }

    private var backspaceHeld = false
    private val backspaceRepeatRunnable = object : Runnable {
        override fun run() {
            if (!backspaceHeld) return
            deleteSingleCharacter(vibrate = false)
            mainHandler.postDelayed(this, 55L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        repo = ModelRepository(applicationContext)
        replacementRepo = ReplacementRepository(applicationContext)
        engine = AsrEngine(repo).also { it.setListener(this) }
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        try {
            clipboardManager?.addPrimaryClipChangedListener(clipListener)
        } catch (_: Exception) {
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        val root = layoutInflater.inflate(R.layout.view_keyboard, null)

        voicePanel = root.findViewById(R.id.voicePanel)
        textKeyboardView = root.findViewById(R.id.textKeyboardView)
        textKeyboardView?.listener = this
        textKeyboardView?.setLanguage(repo.getTextKeyboardLang())
        textKeyboardView?.updateClipboardHistory(clipboardHistory.toList())

        tvStatus = root.findViewById(R.id.tvStatus)
        redDot = root.findViewById(R.id.redDot)
        tvLangChip = root.findViewById(R.id.tvLangChip)
        langPickerBar = root.findViewById(R.id.langPickerBar)
        langPickerContainer = root.findViewById(R.id.langPickerContainer)
        tvLivePreview = root.findViewById(R.id.tvLivePreview)
        edgeGlow = root.findViewById(R.id.edgeGlow)
        btnMic = root.findViewById(R.id.btnMic)
        btnPunct1 = root.findViewById(R.id.btnPunct1)
        btnPunct2 = root.findViewById(R.id.btnPunct2)
        btnPunct3 = root.findViewById(R.id.btnPunct3)

        root.findViewById<View>(R.id.btnLangChip).setOnClickListener {
            vibrateKey()
            toggleLangPicker()
        }

        val btnReturnPrev = root.findViewById<ImageButton>(R.id.btnReturnPrevIme)
        btnReturnPrev.setOnClickListener {
            vibrateKey()
            engine.stopRecording()
            switchToPreviousIme()
        }
        btnReturnPrev.setOnLongClickListener {
            vibrateKey(strong = true)
            engine.stopRecording()
            showKeyboardPicker()
            true
        }

        root.findViewById<ImageButton>(R.id.btnSettings).setOnClickListener {
            vibrateKey()
            openSettingsApp()
        }

        root.findViewById<View>(R.id.previewCard).setOnClickListener {
            if (!hasMicPermission() || repo.getActiveModelId() == null) {
                openSettingsApp()
            }
        }

        btnMic?.setOnClickListener {
            vibrateKey(strong = true)
            toggleRecording()
        }

        val btnSwitch = root.findViewById<ImageButton>(R.id.btnSwitchKeyboard)
        btnSwitch.setOnClickListener {
            vibrateKey()
            showTextPanel(ForcedInputMode.NONE)
        }
        btnSwitch.setOnLongClickListener {
            vibrateKey(strong = true)
            engine.stopRecording()
            showKeyboardPicker()
            true
        }

        val btnBackspace = root.findViewById<ImageButton>(R.id.btnBackspace)
        btnBackspace.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    backspaceHeld = true
                    deleteSingleCharacter(vibrate = true)
                    mainHandler.removeCallbacks(backspaceRepeatRunnable)
                    mainHandler.postDelayed(backspaceRepeatRunnable, 380L)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    backspaceHeld = false
                    mainHandler.removeCallbacks(backspaceRepeatRunnable)
                    true
                }
                else -> false
            }
        }

        root.findViewById<TextView>(R.id.btnSpace).setOnClickListener {
            vibrateKey()
            insertDirectText(" ")
        }

        btnPunct1?.setOnClickListener {
            vibrateKey()
            insertDirectText((it as TextView).text.toString() + " ")
        }
        btnPunct2?.setOnClickListener {
            vibrateKey()
            insertDirectText((it as TextView).text.toString() + " ")
        }
        btnPunct3?.setOnClickListener {
            vibrateKey()
            insertDirectText((it as TextView).text.toString() + " ")
        }
        root.findViewById<TextView>(R.id.btnPunct4)?.setOnClickListener {
            vibrateKey()
            insertDirectText("! ")
        }

        root.findViewById<ImageButton>(R.id.btnEnter).setOnClickListener {
            vibrateKey(strong = true)
            performEnterOrSend(fromVoice = true)
        }

        refreshLanguageUi()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        composingActive = false
        composingNeedsSpace = false
        lastCommittedSnippet = ""
        langPickerBar?.visibility = View.GONE
        captureCurrentClipboard()
        refreshLanguageUi()

        val forced = detectForcedInputMode(info)
        if (forced != ForcedInputMode.NONE || repo.getDefaultTextMode()) {
            showTextPanel(forced)
            repo.getActiveModelId()?.let { engine.preloadModel(it) }
        } else {
            showVoicePanel(autoListen = repo.getAutoStartOnOpen())
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        backspaceHeld = false
        mainHandler.removeCallbacks(backspaceRepeatRunnable)
        mainHandler.removeCallbacks(timerRunnable)
        textKeyboardView?.resetStopLoops()
        engine.stopRecording()
        finishComposingSafely()
        edgeGlow?.setListening(false)
        btnMic?.setListening(false)
        btnMic?.setLoading(false)
        redDot?.visibility = View.GONE
    }

    override fun onDestroy() {
        try {
            clipboardManager?.removePrimaryClipChangedListener(clipListener)
        } catch (_: Exception) {
        }
        mainHandler.removeCallbacksAndMessages(null)
        textKeyboardView?.resetStopLoops()
        engine.setListener(null)
        engine.release()
        super.onDestroy()
    }

    private fun captureCurrentClipboard() {
        try {
            val clip = clipboardManager?.primaryClip ?: return
            if (clip.itemCount <= 0) return
            val text = clip.getItemAt(0)?.coerceToText(this)?.toString()?.trim() ?: return
            if (text.isEmpty() || text.length > 1500) return
            clipboardHistory.remove(text)
            clipboardHistory.addFirst(text)
            while (clipboardHistory.size > 15) {
                clipboardHistory.removeLast()
            }
            mainHandler.post {
                textKeyboardView?.updateClipboardHistory(clipboardHistory.toList())
            }
        } catch (_: Exception) {
        }
    }

    private fun detectForcedInputMode(info: EditorInfo?): ForcedInputMode {
        val inputType = info?.inputType ?: return ForcedInputMode.NONE
        val cls = inputType and InputType.TYPE_MASK_CLASS
        if (cls == InputType.TYPE_CLASS_NUMBER ||
            cls == InputType.TYPE_CLASS_PHONE ||
            cls == InputType.TYPE_CLASS_DATETIME
        ) {
            return ForcedInputMode.NUMBERS
        }
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (variation) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI -> ForcedInputMode.ENGLISH
            else -> ForcedInputMode.NONE
        }
    }

    private fun showTextPanel(forced: ForcedInputMode = ForcedInputMode.NONE) {
        isTextMode = true
        langPickerBar?.visibility = View.GONE
        if (engine.isListening()) {
            engine.stopRecording()
        }
        finishComposingSafely()
        voicePanel?.visibility = View.GONE
        when (forced) {
            ForcedInputMode.NUMBERS -> textKeyboardView?.setInitialMode(repo.getTextKeyboardLang(), numbersFirst = true)
            ForcedInputMode.ENGLISH -> textKeyboardView?.setInitialMode("en", numbersFirst = false)
            ForcedInputMode.NONE -> textKeyboardView?.setInitialMode(repo.getTextKeyboardLang(), numbersFirst = false)
        }
        textKeyboardView?.updateClipboardHistory(clipboardHistory.toList())
        textKeyboardView?.visibility = View.VISIBLE
    }

    private fun showVoicePanel(autoListen: Boolean) {
        isTextMode = false
        textKeyboardView?.resetStopLoops()
        textKeyboardView?.visibility = View.GONE
        voicePanel?.visibility = View.VISIBLE
        refreshLanguageUi()

        val modelId = repo.getActiveModelId()
        if (!hasMicPermission()) {
            showActionPrompt(getString(R.string.ime_mic_needed))
            return
        }
        if (modelId == null) {
            showActionPrompt("${getString(R.string.ime_no_model)} — ${getString(R.string.ime_open_models)}")
            return
        }

        tvLivePreview?.setTextColor(ContextCompat.getColor(this, R.color.vk_text_secondary))
        tvLivePreview?.text = getString(R.string.ime_tap_to_speak)
        tvStatus?.text = getString(R.string.ime_tap_to_speak)

        if (autoListen) {
            startListeningInternal()
        } else {
            engine.preloadModel(modelId)
        }
    }

    private fun applyAutoReplacementBeforeDelimiter() {
        val ic = currentInputConnection ?: return
        val rules = replacementRepo.getRules()
        if (rules.isEmpty()) return
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
        val match = ReplacementEngine.findTriggerReplacement(before, rules) ?: return
        ic.deleteSurroundingText(match.first, 0)
        ic.commitText(match.second, 1)
    }

    // --- SoftKeyboardView.Listener ---

    override fun onCommitChar(text: String) {
        if (text in DELIMITERS) {
            applyAutoReplacementBeforeDelimiter()
        }
        insertDirectText(text)
    }

    override fun onBackspace() {
        deleteSingleCharacter(vibrate = false)
    }

    override fun onEnter() {
        applyAutoReplacementBeforeDelimiter()
        performEnterOrSend(fromVoice = false)
    }

    override fun onMoveCursor(delta: Int) {
        val ic = currentInputConnection ?: return
        finishComposingSafely()
        val keyCode = if (delta > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    override fun onClearClipboardHistory() {
        clipboardHistory.clear()
        textKeyboardView?.updateClipboardHistory(emptyList())
    }

    override fun onSwitchToVoice() {
        showVoicePanel(autoListen = true)
    }

    override fun onTextLanguageChanged(lang: String) {
        repo.setTextKeyboardLang(lang)
    }

    override fun onSwitchPreviousIme() {
        switchToPreviousIme()
    }

    override fun onOpenSettings() {
        openSettingsApp()
    }

    override fun onKeyHaptic() {
        vibrateKey()
    }

    // --- Voice & Editing Core ---

    private fun toggleRecording() {
        if (engine.isListening()) {
            engine.stopRecording()
        } else {
            startListeningInternal()
        }
    }

    private fun startListeningInternal() {
        if (!hasMicPermission()) {
            showActionPrompt(getString(R.string.ime_mic_needed))
            openSettingsApp()
            return
        }
        val modelId = repo.getActiveModelId()
        if (modelId == null) {
            showActionPrompt("${getString(R.string.ime_no_model)} — ${getString(R.string.ime_open_models)}")
            openSettingsApp()
            return
        }
        val lang = repo.getActiveLanguage()
        composingActive = false
        composingNeedsSpace = false
        lastCommittedSnippet = ""
        engine.startRecording(modelId, lang)
    }

    private fun showActionPrompt(message: String) {
        tvStatus?.text = message
        tvLivePreview?.setTextColor(ContextCompat.getColor(this, R.color.vk_accent))
        tvLivePreview?.text = message
    }

    private fun refreshLanguageUi() {
        val activeModelId = repo.getActiveModelId()
        val activeLang = repo.getActiveLanguage()
        val label = if (activeModelId == null) {
            getString(R.string.ime_open_models)
        } else if (activeLang == "auto") {
            getString(R.string.lang_auto)
        } else {
            ModelCatalog.displayNameForLang(activeLang)
        }
        tvLangChip?.text = label

        val isRtl = ModelCatalog.isRtlLanguage(activeLang)
        btnPunct1?.text = if (isRtl) "،" else ","
        btnPunct2?.text = if (isRtl) "؟" else "?"
        btnPunct3?.text = "."
        tvLivePreview?.textDirection = if (isRtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        tvLivePreview?.gravity = Gravity.CENTER_VERTICAL or if (isRtl) Gravity.END else Gravity.START
    }

    private fun toggleLangPicker() {
        val bar = langPickerBar ?: return
        if (bar.visibility == View.VISIBLE) {
            bar.visibility = View.GONE
            return
        }
        populateLangPicker()
        bar.visibility = View.VISIBLE
    }

    private fun populateLangPicker() {
        val container = langPickerContainer ?: return
        container.removeAllViews()
        val installed = repo.getInstalledModels()
        if (installed.isEmpty()) {
            openSettingsApp()
            langPickerBar?.visibility = View.GONE
            return
        }

        val activeModelId = repo.getActiveModelId()
        val activeLang = repo.getActiveLanguage()
        val density = resources.displayMetrics.density

        fun addLangChip(modelId: String, langCode: String, label: String) {
            val selected = (modelId == activeModelId && langCode == activeLang)
            val chip = TextView(this).apply {
                text = label
                textSize = 12.5f
                setPadding(
                    (12 * density).toInt(),
                    (5 * density).toInt(),
                    (12 * density).toInt(),
                    (5 * density).toInt()
                )
                background = ContextCompat.getDrawable(
                    this@SayTypeImeService,
                    if (selected) R.drawable.bg_lang_chip else R.drawable.bg_key_pill
                )
                setTextColor(
                    ContextCompat.getColor(
                        this@SayTypeImeService,
                        if (selected) R.color.vk_accent else R.color.vk_text_primary
                    )
                )
                setOnClickListener {
                    vibrateKey()
                    val wasListening = engine.isListening()
                    if (wasListening) engine.stopRecording()
                    repo.setActiveModelId(modelId)
                    repo.setActiveLanguage(langCode)
                    refreshLanguageUi()
                    langPickerBar?.visibility = View.GONE
                    if (wasListening) {
                        mainHandler.postDelayed({ startListeningInternal() }, 180L)
                    } else {
                        engine.preloadModel(modelId)
                    }
                }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = (6 * density).toInt()
            }
            container.addView(chip, lp)
        }

        for (model in installed) {
            for (lang in model.languages) {
                addLangChip(model.id, lang.code, lang.nativeName)
            }
            if (model.languages.size > 1) {
                addLangChip(model.id, "auto", getString(R.string.lang_auto))
            }
        }
    }

    private fun deleteSingleCharacter(vibrate: Boolean) {
        val ic = currentInputConnection ?: return
        if (vibrate) vibrateKey()
        if (composingActive) {
            ic.finishComposingText()
            composingActive = false
            composingNeedsSpace = false
        }
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }
        val before = ic.getTextBeforeCursor(2, 0)
        if (before.isNullOrEmpty()) return
        val deleteCount = if (before.length >= 2 && Character.isLowSurrogate(before[before.length - 1])) {
            2
        } else {
            1
        }
        ic.deleteSurroundingText(deleteCount, 0)
    }

    private fun insertDirectText(text: String) {
        val ic = currentInputConnection ?: return
        if (composingActive) {
            ic.finishComposingText()
            composingActive = false
            composingNeedsSpace = false
        }
        ic.commitText(text, 1)
    }

    private fun performEnterOrSend(fromVoice: Boolean) {
        val ic = currentInputConnection ?: return
        if (composingActive) {
            ic.finishComposingText()
            composingActive = false
            composingNeedsSpace = false
        }
        val info = currentInputEditorInfo
        val imeOptions = info?.imeOptions ?: 0
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnterAction = (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0

        if (!noEnterAction && action in listOf(
                EditorInfo.IME_ACTION_SEND,
                EditorInfo.IME_ACTION_SEARCH,
                EditorInfo.IME_ACTION_GO,
                EditorInfo.IME_ACTION_DONE,
                EditorInfo.IME_ACTION_NEXT
            )
        ) {
            ic.performEditorAction(action)
        } else {
            ic.commitText("\n", 1)
        }

        if (fromVoice && repo.getAutoReturnToPrevIme()) {
            engine.stopRecording()
            mainHandler.postDelayed({ switchToPreviousIme() }, 120L)
        }
    }

    @Suppress("DEPRECATION")
    private fun switchToPreviousIme() {
        val switched = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                switchToPreviousInputMethod() || switchToNextInputMethod(false)
            } else {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                val token = window?.window?.attributes?.token
                token != null && (imm?.switchToLastInputMethod(token) == true)
            }
        } catch (_: Exception) {
            false
        }
        if (!switched) {
            showKeyboardPicker()
        }
    }

    private fun needsLeadingSpaceNow(): Boolean {
        val ic = currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(1, 0) ?: return false
        if (before.isEmpty()) return false
        val ch = before[0]
        return !ch.isWhitespace() && ch != '(' && ch != '[' && ch != '«' && ch != '"'
    }

    private fun finishComposingSafely() {
        if (composingActive) {
            currentInputConnection?.finishComposingText()
            composingActive = false
            composingNeedsSpace = false
        }
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun showKeyboardPicker() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    private fun openSettingsApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    @Suppress("DEPRECATION")
    private fun vibrateKey(strong: Boolean = false) {
        if (!repo.getHapticsEnabled()) return
        val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (!vibrator.hasVibrator()) return
        val ms = if (strong) 18L else 10L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val amp = if (strong) 120 else 65
            vibrator.vibrate(VibrationEffect.createOneShot(ms, amp))
        } else {
            vibrator.vibrate(ms)
        }
    }

    // --- AsrEngine.Listener callbacks ---

    override fun onModelLoading(modelId: String) {
        mainHandler.post {
            btnMic?.setLoading(true)
            tvStatus?.text = getString(R.string.ime_loading_model)
        }
    }

    override fun onModelReady(modelId: String, languages: List<String>) {
        mainHandler.post {
            btnMic?.setLoading(false)
            if (!engine.isListening()) {
                tvStatus?.text = getString(R.string.ime_tap_to_speak)
            }
        }
    }

    override fun onRecordingStarted() {
        mainHandler.post {
            recordStartMs = System.currentTimeMillis()
            btnMic?.setLoading(false)
            btnMic?.setListening(true)
            edgeGlow?.setListening(true)
            redDot?.visibility = View.VISIBLE
            redDot?.alpha = 1f
            tvStatus?.text = "0:00"
            tvLivePreview?.setTextColor(ContextCompat.getColor(this, R.color.vk_text_secondary))
            tvLivePreview?.text = getString(R.string.ime_listening)
            mainHandler.removeCallbacks(timerRunnable)
            mainHandler.postDelayed(timerRunnable, 500L)
        }
    }

    override fun onRecordingStopped() {
        mainHandler.post {
            mainHandler.removeCallbacks(timerRunnable)
            finishComposingSafely()
            btnMic?.setListening(false)
            btnMic?.setLoading(false)
            edgeGlow?.setListening(false)
            redDot?.visibility = View.GONE
            tvStatus?.text = getString(R.string.ime_tap_to_speak)
            if (lastCommittedSnippet.isEmpty()) {
                tvLivePreview?.setTextColor(ContextCompat.getColor(this, R.color.vk_text_secondary))
                tvLivePreview?.text = getString(R.string.ime_tap_to_speak)
            }
        }
    }

    override fun onAudioLevel(level: Float) {
        mainHandler.post {
            btnMic?.setAudioLevel(level)
            edgeGlow?.setAudioLevel(level)
        }
    }

    override fun onPartialText(openText: String, tailText: String) {
        mainHandler.post {
            if (isTextMode) return@post
            val combined = when {
                openText.isEmpty() -> tailText
                tailText.isEmpty() -> openText
                else -> "$openText $tailText"
            }
            if (combined.isEmpty()) return@post

            val ic = currentInputConnection
            if (ic != null) {
                if (!composingActive) {
                    composingNeedsSpace = needsLeadingSpaceNow()
                    composingActive = true
                }
                val prefix = if (composingNeedsSpace) " " else ""
                ic.setComposingText(prefix + combined, 1)
            }

            val primaryColor = ContextCompat.getColor(this, R.color.vk_text_primary)
            val mutedColor = ContextCompat.getColor(this, R.color.vk_text_secondary)
            val ssb = SpannableStringBuilder()
            if (openText.isNotEmpty()) {
                val start = ssb.length
                ssb.append(openText)
                ssb.setSpan(ForegroundColorSpan(primaryColor), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (tailText.isNotEmpty()) {
                if (ssb.isNotEmpty()) ssb.append(' ')
                val start = ssb.length
                ssb.append(tailText)
                ssb.setSpan(ForegroundColorSpan(mutedColor), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            tvLivePreview?.text = ssb
        }
    }

    override fun onCommitText(text: String) {
        mainHandler.post {
            if (isTextMode) return@post
            val processed = ReplacementEngine.applyToText(text, replacementRepo.getRules())
            val ic = currentInputConnection
            if (ic != null) {
                val needsSpace = if (composingActive) composingNeedsSpace else needsLeadingSpaceNow()
                val prefix = if (needsSpace) " " else ""
                ic.commitText(prefix + processed, 1)
            }
            composingActive = false
            composingNeedsSpace = false
            lastCommittedSnippet = processed
            tvLivePreview?.setTextColor(ContextCompat.getColor(this, R.color.vk_text_primary))
            tvLivePreview?.text = processed
        }
    }

    override fun onLanguageDetected(lang: String) {
        mainHandler.post {
            if (repo.getActiveLanguage() == "auto") {
                tvLangChip?.text = ModelCatalog.displayNameForLang(lang)
            }
        }
    }

    override fun onError(message: String) {
        mainHandler.post {
            btnMic?.setLoading(false)
            btnMic?.setListening(false)
            edgeGlow?.setListening(false)
            redDot?.visibility = View.GONE
            tvStatus?.text = message
            tvLivePreview?.setTextColor(ContextCompat.getColor(this, R.color.vk_danger))
            tvLivePreview?.text = message
        }
    }

    companion object {
        private val DELIMITERS = setOf(" ", ".", ",", "،", "?", "؟", "!", ";", "؛", ":")
    }
}