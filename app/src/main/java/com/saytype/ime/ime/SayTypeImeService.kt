package com.saytype.ime.ime

import android.Manifest
import android.annotation.SuppressLint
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
import com.saytype.ime.ui.MainActivity
import java.util.Locale

class SayTypeImeService : InputMethodService(), AsrEngine.Listener {

    private lateinit var repo: ModelRepository
    private lateinit var engine: AsrEngine
    private val mainHandler = Handler(Looper.getMainLooper())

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
        engine = AsrEngine(repo).also { it.setListener(this) }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        val root = layoutInflater.inflate(R.layout.view_keyboard, null)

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
            engine.stopRecording()
            val switched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                switchToNextInputMethod(false)
            } else {
                false
            }
            if (!switched) {
                showKeyboardPicker()
            }
        }
        btnSwitch.setOnLongClickListener {
            vibrateKey(strong = true)
            engine.stopRecording()
            showKeyboardPicker()
            true
        }

        // Single-character Backspace: tap deletes 1 char, hold repeats single-char delete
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
            performEnterOrSend()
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

        if (repo.getAutoStartOnOpen()) {
            startListeningInternal()
        } else {
            engine.preloadModel(modelId)
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        backspaceHeld = false
        mainHandler.removeCallbacks(backspaceRepeatRunnable)
        mainHandler.removeCallbacks(timerRunnable)
        engine.stopRecording()
        finishComposingSafely()
        edgeGlow?.setListening(false)
        btnMic?.setListening(false)
        btnMic?.setLoading(false)
        redDot?.visibility = View.GONE
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        engine.setListener(null)
        engine.release()
        super.onDestroy()
    }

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

        for (model in installed) {
            for (lang in model.languages) {
                val selected = (model.id == activeModelId && lang.code == activeLang)
                val chip = TextView(this).apply {
                    text = lang.nativeName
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
                        repo.setActiveModelId(model.id)
                        repo.setActiveLanguage(lang.code)
                        refreshLanguageUi()
                        langPickerBar?.visibility = View.GONE
                        if (wasListening) {
                            mainHandler.postDelayed({ startListeningInternal() }, 180L)
                        } else {
                            engine.preloadModel(model.id)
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

    private fun performEnterOrSend() {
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
        val isMultiLine = ((info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0

        if (!noEnterAction && action in listOf(
                EditorInfo.IME_ACTION_SEND,
                EditorInfo.IME_ACTION_SEARCH,
                EditorInfo.IME_ACTION_GO,
                EditorInfo.IME_ACTION_DONE,
                EditorInfo.IME_ACTION_NEXT
            )
        ) {
            ic.performEditorAction(action)
        } else if (isMultiLine) {
            ic.commitText("\n", 1)
        } else {
            ic.commitText("\n", 1)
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

    // --- AsrEngine.Listener callbacks (dispatched to main thread) ---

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

            // Crisp open words + soft faded tail words in the preview strip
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
            val ic = currentInputConnection
            if (ic != null) {
                val needsSpace = if (composingActive) composingNeedsSpace else needsLeadingSpaceNow()
                val prefix = if (needsSpace) " " else ""
                ic.commitText(prefix + text, 1)
            }
            composingActive = false
            composingNeedsSpace = false
            lastCommittedSnippet = text
            tvLivePreview?.setTextColor(ContextCompat.getColor(this, R.color.vk_text_primary))
            tvLivePreview?.text = text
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
}