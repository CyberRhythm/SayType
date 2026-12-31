package com.saytype.ime.ime

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import android.widget.ImageView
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
import com.saytype.ime.ui.SayTypeTheme
import com.saytype.ime.ui.ThemePalette
import com.saytype.ime.ui.UiStyle
import java.util.Locale

class SayTypeImeService : InputMethodService(), AsrEngine.Listener, SoftKeyboardView.Listener {

    private enum class ForcedInputMode { NONE, NUMBERS, ENGLISH }

    private lateinit var repo: ModelRepository
    private lateinit var replacementRepo: ReplacementRepository
    private lateinit var engine: AsrEngine
    private val mainHandler = Handler(Looper.getMainLooper())
    private var palette: ThemePalette = SayTypeTheme.palette(UiStyle.ORIGINAL)

    private var clipboardManager: ClipboardManager? = null
    private val clipboardHistory = ArrayDeque<String>()
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { captureCurrentClipboard() }

    private var imeRoot: View? = null
    private var voicePanel: View? = null
    private var textKeyboardView: SoftKeyboardView? = null
    private var tvStatus: TextView? = null
    private var redDot: View? = null
    private var btnLangChip: View? = null
    private var ivLangIcon: ImageView? = null
    private var tvLangChip: TextView? = null
    private var btnSelectAllVoice: ImageButton? = null
    private var btnReturnPrevIme: ImageButton? = null
    private var btnSettings: ImageButton? = null
    private var langPickerBar: HorizontalScrollView? = null
    private var langPickerContainer: LinearLayout? = null
    private var previewCard: View? = null
    private var tvLivePreview: TextView? = null
    private var edgeGlow: VoiceEdgeGlowView? = null
    private var btnSwitchKeyboard: ImageButton? = null
    private var btnMic: MicPulseButtonView? = null
    private var btnBackspace: ImageButton? = null
    private var btnPunct1: TextView? = null
    private var btnPunct2: TextView? = null
    private var btnSpace: TextView? = null
    private var btnPunct3: TextView? = null
    private var btnPunct4: TextView? = null
    private var btnEnter: ImageButton? = null

    private var isTextMode = false
    private var composingActive = false
    private var composingNeedsSpace = false
    private var recordStartMs = 0L
    private var dotPulseOn = true
    private var lastCommittedSnippet = ""
    private val sessionCommittedBuilder = StringBuilder()

    @Volatile private var activeSessionToken: Long = 0L
    @Volatile private var sessionCanceled: Boolean = false
    private var swipeCancelActive = false

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (!engine.isListening()) return
            if (!swipeCancelActive) {
                val elapsedSec = ((System.currentTimeMillis() - recordStartMs) / 1000L).coerceAtLeast(0L)
                tvStatus?.setTextColor(palette.textSecondary)
                tvStatus?.text = String.format(Locale.US, "%d:%02d  •  %s", elapsedSec / 60L, elapsedSec % 60L, slideCancelHintText())
            }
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
        try { clipboardManager?.addPrimaryClipChangedListener(clipListener) } catch (_: Exception) {}
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        val root = layoutInflater.inflate(R.layout.view_keyboard, null)

        imeRoot = root.findViewById(R.id.imeRoot)
        voicePanel = root.findViewById(R.id.voicePanel)
        textKeyboardView = root.findViewById(R.id.textKeyboardView)
        textKeyboardView?.listener = this
        textKeyboardView?.setLanguage(repo.getTextKeyboardLang())
        textKeyboardView?.updateClipboardHistory(clipboardHistory.toList())

        tvStatus = root.findViewById(R.id.tvStatus)
        redDot = root.findViewById(R.id.redDot)
        btnLangChip = root.findViewById(R.id.btnLangChip)
        ivLangIcon = root.findViewById(R.id.ivLangIcon)
        tvLangChip = root.findViewById(R.id.tvLangChip)
        btnSelectAllVoice = root.findViewById(R.id.btnSelectAllVoice)
        btnReturnPrevIme = root.findViewById(R.id.btnReturnPrevIme)
        btnSettings = root.findViewById(R.id.btnSettings)
        langPickerBar = root.findViewById(R.id.langPickerBar)
        langPickerContainer = root.findViewById(R.id.langPickerContainer)
        previewCard = root.findViewById(R.id.previewCard)
        tvLivePreview = root.findViewById(R.id.tvLivePreview)
        edgeGlow = root.findViewById(R.id.edgeGlow)
        btnSwitchKeyboard = root.findViewById(R.id.btnSwitchKeyboard)
        btnMic = root.findViewById(R.id.btnMic)
        btnBackspace = root.findViewById(R.id.btnBackspace)
        btnPunct1 = root.findViewById(R.id.btnPunct1)
        btnPunct2 = root.findViewById(R.id.btnPunct2)
        btnSpace = root.findViewById(R.id.btnSpace)
        btnPunct3 = root.findViewById(R.id.btnPunct3)
        btnPunct4 = root.findViewById(R.id.btnPunct4)
        btnEnter = root.findViewById(R.id.btnEnter)

        btnLangChip?.setOnClickListener { vibrateKey(); toggleLangPicker() }
        btnSelectAllVoice?.setOnClickListener { vibrateKey(); selectAllText() }
        btnReturnPrevIme?.setOnClickListener {
            vibrateKey()
            cancelCurrentVoiceSession(clearComposing = false)
            switchToPreviousIme()
        }
        btnReturnPrevIme?.setOnLongClickListener {
            vibrateKey(strong = true)
            cancelCurrentVoiceSession(clearComposing = false)
            showKeyboardPicker()
            true
        }
        btnSettings?.setOnClickListener { vibrateKey(); openSettingsApp() }
        previewCard?.setOnClickListener {
            if (!hasMicPermission() || repo.getActiveModelId() == null) openSettingsApp()
        }

        setupMicTouchGestures()

        btnSwitchKeyboard?.setOnClickListener { vibrateKey(); showTextPanel(ForcedInputMode.NONE) }
        btnSwitchKeyboard?.setOnLongClickListener {
            vibrateKey(strong = true)
            cancelCurrentVoiceSession(clearComposing = false)
            showKeyboardPicker()
            true
        }

        btnBackspace?.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true; backspaceHeld = true
                    deleteSingleCharacter(vibrate = true)
                    mainHandler.removeCallbacks(backspaceRepeatRunnable)
                    mainHandler.postDelayed(backspaceRepeatRunnable, 380L)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false; backspaceHeld = false
                    mainHandler.removeCallbacks(backspaceRepeatRunnable)
                    true
                }
                else -> false
            }
        }

        btnSpace?.setOnClickListener { vibrateKey(); insertDirectText(" ") }
        btnPunct1?.setOnClickListener { vibrateKey(); insertDirectText((it as TextView).text.toString() + " ") }
        btnPunct2?.setOnClickListener { vibrateKey(); insertDirectText((it as TextView).text.toString() + " ") }
        btnPunct3?.setOnClickListener { vibrateKey(); insertDirectText((it as TextView).text.toString() + " ") }
        btnPunct4?.setOnClickListener { vibrateKey(); insertDirectText("! ") }
        btnEnter?.setOnClickListener { vibrateKey(strong = true); performEnterOrSend(fromVoice = true) }

        applyCurrentTheme()
        refreshLanguageUi()
        return root
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupMicTouchGestures() {
        val mic = btnMic ?: return
        val density = resources.displayMetrics.density
        val deadZonePx = 12f * density
        val cancelRangePx = 88f * density

        var downX = 0f
        var downTime = 0L
        var wasListeningAtDown = false
        var swipedToCancel = false

        mic.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downTime = SystemClock.uptimeMillis()
                    wasListeningAtDown = engine.isListening()
                    swipedToCancel = false
                    swipeCancelActive = false
                    mic.setPressedVisual(true)
                    vibrateKey(strong = true)
                    if (!wasListeningAtDown) startListeningInternal()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!swipedToCancel && engine.isListening()) {
                        val dxLeft = downX - event.x
                        if (dxLeft > deadZonePx) {
                            swipeCancelActive = true
                            val progress = ((dxLeft - deadZonePx) / cancelRangePx).coerceIn(0f, 1f)
                            mic.setCancelProgress(progress)
                            edgeGlow?.setCancelMode(progress > 0.5f)
                            tvStatus?.setTextColor(palette.danger)
                            tvStatus?.text = if (progress > 0.7f) releaseCancelHintText() else slideCancelHintText()
                            if (progress >= 0.88f) {
                                swipedToCancel = true
                                swipeCancelActive = false
                                vibrateKey(strong = true)
                                cancelCurrentVoiceSession(clearComposing = true)
                            }
                        } else if (swipeCancelActive) {
                            swipeCancelActive = false
                            mic.setCancelProgress(0f)
                            edgeGlow?.setCancelMode(false)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mic.setPressedVisual(false)
                    mic.setCancelProgress(0f)
                    edgeGlow?.setCancelMode(false)
                    swipeCancelActive = false
                    if (swipedToCancel) return@setOnTouchListener true

                    val heldMs = SystemClock.uptimeMillis() - downTime
                    if (wasListeningAtDown || heldMs >= 420L) {
                        engine.stopRecording()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun applyCurrentTheme() {
        palette = SayTypeTheme.palette(repo.getUiStyle())
        val density = resources.displayMetrics.density
        val keyR = palette.keyRadiusDp * density
        val cardR = palette.cardRadiusDp * density
        val pillR = if (palette.style == UiStyle.COCKPIT) 3f * density else 18f * density
        val labelTf = if (palette.useMonospaceLabels) Typeface.MONOSPACE else Typeface.DEFAULT

        imeRoot?.setBackgroundColor(palette.imeBg)
        tvStatus?.setTextColor(palette.textSecondary)
        tvStatus?.typeface = labelTf

        btnLangChip?.background = makeRect(palette.accentSoft, palette.accent, pillR)
        ivLangIcon?.setColorFilter(palette.accent)
        tvLangChip?.setTextColor(palette.accent)
        tvLangChip?.setTypeface(labelTf, Typeface.BOLD)

        listOf(btnSelectAllVoice, btnReturnPrevIme, btnSettings).forEach { b ->
            b?.background = makeRect(palette.surfaceElevated, palette.border, keyR)
            b?.setColorFilter(palette.textSecondary)
        }

        previewCard?.background = makeRect(palette.surface, palette.border, cardR)
        tvLivePreview?.setTextColor(palette.textSecondary)
        btnMic?.applyTheme(palette)
        edgeGlow?.applyTheme(palette)

        listOf(btnSwitchKeyboard, btnBackspace).forEach { b ->
            b?.background = makeRect(palette.surface, palette.border, pillR)
            b?.setColorFilter(palette.textPrimary)
        }
        listOf(btnPunct1, btnPunct2, btnPunct3, btnPunct4).forEach { tv ->
            tv?.background = makeRect(palette.surfaceElevated, palette.border, keyR)
            tv?.setTextColor(palette.textPrimary)
        }
        btnSpace?.background = makeRect(palette.surface, palette.border, keyR)
        btnSpace?.setTextColor(palette.textSecondary)
        btnSpace?.typeface = labelTf

        btnEnter?.background = makeRect(palette.accent, 0, keyR)
        btnEnter?.setColorFilter(palette.onAccent)

        textKeyboardView?.applyTheme(palette)
        textKeyboardView?.applyHeightPreset(repo.getKeyboardHeight())
    }

    private fun makeRect(fill: Int, stroke: Int, radiusPx: Float): GradientDrawable {
        val density = resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fill)
            if (stroke != 0) setStroke((1f * density).toInt().coerceAtLeast(1), stroke)
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        applyCurrentTheme()
        composingActive = false
        composingNeedsSpace = false
        lastCommittedSnippet = ""
        sessionCommittedBuilder.clear()
        sessionCanceled = false
        swipeCancelActive = false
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
        finishComposingSafely()
        cancelCurrentVoiceSession(clearComposing = false)
    }

    override fun onDestroy() {
        try { clipboardManager?.removePrimaryClipChangedListener(clipListener) } catch (_: Exception) {}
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
            while (clipboardHistory.size > 15) clipboardHistory.removeLast()
            mainHandler.post { textKeyboardView?.updateClipboardHistory(clipboardHistory.toList()) }
        } catch (_: Exception) {}
    }

    private fun detectForcedInputMode(info: EditorInfo?): ForcedInputMode {
        val inputType = info?.inputType ?: return ForcedInputMode.NONE
        val cls = inputType and InputType.TYPE_MASK_CLASS
        if (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME) {
            return ForcedInputMode.NUMBERS
        }
        return when (inputType and InputType.TYPE_MASK_VARIATION) {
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
        finishComposingSafely()
        if (engine.isListening()) cancelCurrentVoiceSession(clearComposing = false)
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
            showActionPrompt(getString(R.string.ime_mic_needed)); return
        }
        if (modelId == null) {
            showActionPrompt("${getString(R.string.ime_no_model)} — ${getString(R.string.ime_open_models)}"); return
        }

        tvLivePreview?.setTextColor(palette.textSecondary)
        tvLivePreview?.text = getString(R.string.ime_tap_to_speak)
        tvStatus?.setTextColor(palette.textSecondary)
        tvStatus?.text = getString(R.string.ime_tap_to_speak)

        if (autoListen) startListeningInternal() else engine.preloadModel(modelId)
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

    private fun selectAllText() {
        val ic = currentInputConnection ?: return
        finishComposingSafely()
        ic.performContextMenuAction(android.R.id.selectAll)
    }

    override fun onCommitChar(text: String) {
        if (text in DELIMITERS) applyAutoReplacementBeforeDelimiter()
        insertDirectText(text)
    }
    override fun onBackspace() = deleteSingleCharacter(vibrate = false)
    override fun onEnter() { applyAutoReplacementBeforeDelimiter(); performEnterOrSend(fromVoice = false) }
    override fun onMoveCursor(delta: Int) {
        val ic = currentInputConnection ?: return
        finishComposingSafely()
        val keyCode = if (delta > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }
    override fun onSelectAll() = selectAllText()
    override fun onClearClipboardHistory() { clipboardHistory.clear(); textKeyboardView?.updateClipboardHistory(emptyList()) }
    override fun onSwitchToVoice() = showVoicePanel(autoListen = true)
    override fun onTextLanguageChanged(lang: String) = repo.setTextKeyboardLang(lang)
    override fun onSwitchPreviousIme() = switchToPreviousIme()
    override fun onOpenSettings() = openSettingsApp()
    override fun onKeyHaptic() = vibrateKey()

    private fun startListeningInternal() {
        if (!hasMicPermission()) { showActionPrompt(getString(R.string.ime_mic_needed)); openSettingsApp(); return }
        val modelId = repo.getActiveModelId()
        if (modelId == null) {
            showActionPrompt("${getString(R.string.ime_no_model)} — ${getString(R.string.ime_open_models)}")
            openSettingsApp(); return
        }
        val lang = repo.getActiveLanguage()
        sessionCanceled = false
        swipeCancelActive = false
        composingActive = false
        composingNeedsSpace = false
        lastCommittedSnippet = ""
        sessionCommittedBuilder.clear()
        activeSessionToken++
        engine.startRecording(modelId, lang, replacementRepo.buildContextBiasText())
    }

    private fun cancelCurrentVoiceSession(clearComposing: Boolean) {
        sessionCanceled = true
        swipeCancelActive = false
        activeSessionToken++
        mainHandler.removeCallbacks(timerRunnable)
        engine.cancelRecording()

        if (clearComposing && composingActive) {
            currentInputConnection?.setComposingText("", 1)
            currentInputConnection?.finishComposingText()
            composingActive = false
            composingNeedsSpace = false
        } else if (!clearComposing) {
            finishComposingSafely()
        }

        btnMic?.setListening(false)
        btnMic?.setLoading(false)
        btnMic?.setCancelProgress(0f)
        edgeGlow?.setListening(false)
        edgeGlow?.setCancelMode(false)
        redDot?.visibility = View.GONE
        tvStatus?.setTextColor(palette.textSecondary)
        tvStatus?.text = if (clearComposing) canceledStatusText() else getString(R.string.ime_tap_to_speak)
        if (clearComposing) {
            tvLivePreview?.setTextColor(palette.textSecondary)
            tvLivePreview?.text = getString(R.string.ime_tap_to_speak)
        }
    }

    private fun showActionPrompt(message: String) {
        tvStatus?.setTextColor(palette.accent)
        tvStatus?.text = message
        tvLivePreview?.setTextColor(palette.accent)
        tvLivePreview?.text = message
    }

    private fun refreshLanguageUi() {
        val activeModelId = repo.getActiveModelId()
        val activeLang = repo.getActiveLanguage()
        tvLangChip?.text = when {
            activeModelId == null -> getString(R.string.ime_open_models)
            activeLang == "auto" -> getString(R.string.lang_auto)
            else -> ModelCatalog.displayNameForLang(activeLang)
        }
        val isRtl = ModelCatalog.isRtlLanguage(activeLang)
        btnPunct1?.text = if (isRtl) "،" else ","
        btnPunct2?.text = if (isRtl) "؟" else "?"
        btnPunct3?.text = "."
        tvLivePreview?.textDirection = if (isRtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        tvLivePreview?.gravity = Gravity.CENTER_VERTICAL or if (isRtl) Gravity.END else Gravity.START
    }

    private fun toggleLangPicker() {
        val bar = langPickerBar ?: return
        if (bar.visibility == View.VISIBLE) { bar.visibility = View.GONE; return }
        populateLangPicker()
        bar.visibility = View.VISIBLE
    }

    private fun populateLangPicker() {
        val container = langPickerContainer ?: return
        container.removeAllViews()
        val installed = repo.getInstalledModels()
        if (installed.isEmpty()) { openSettingsApp(); langPickerBar?.visibility = View.GONE; return }

        val activeModelId = repo.getActiveModelId()
        val activeLang = repo.getActiveLanguage()
        val density = resources.displayMetrics.density
        val r = palette.keyRadiusDp * density

        fun addLangChip(modelId: String, langCode: String, label: String) {
            val selected = (modelId == activeModelId && langCode == activeLang)
            val chip = TextView(this).apply {
                text = label
                textSize = 12.5f
                setPadding((12 * density).toInt(), (5 * density).toInt(), (12 * density).toInt(), (5 * density).toInt())
                background = if (selected) makeRect(palette.accentSoft, palette.accent, r) else makeRect(palette.surface, palette.border, r)
                setTextColor(if (selected) palette.accent else palette.textPrimary)
                setOnClickListener {
                    vibrateKey()
                    val wasListening = engine.isListening()
                    if (wasListening) cancelCurrentVoiceSession(clearComposing = false)
                    repo.setActiveModelId(modelId)
                    repo.setActiveLanguage(langCode)
                    refreshLanguageUi()
                    langPickerBar?.visibility = View.GONE
                    if (wasListening) mainHandler.postDelayed({ startListeningInternal() }, 180L)
                    else engine.preloadModel(modelId)
                }
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = (6 * density).toInt()
            }
            container.addView(chip, lp)
        }

        for (model in installed) {
            for (lang in model.languages) addLangChip(model.id, lang.code, lang.nativeName)
            if (model.languages.size > 1) addLangChip(model.id, "auto", getString(R.string.lang_auto))
        }
    }

    private fun deleteSingleCharacter(vibrate: Boolean) {
        val ic = currentInputConnection ?: return
        if (vibrate) vibrateKey()
        if (composingActive) { ic.finishComposingText(); composingActive = false; composingNeedsSpace = false }
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) { ic.commitText("", 1); return }
        val before = ic.getTextBeforeCursor(2, 0)
        if (before.isNullOrEmpty()) return
        val deleteCount = if (before.length >= 2 && Character.isLowSurrogate(before[before.length - 1])) 2 else 1
        ic.deleteSurroundingText(deleteCount, 0)
    }

    private fun insertDirectText(text: String) {
        val ic = currentInputConnection ?: return
        if (composingActive) { ic.finishComposingText(); composingActive = false; composingNeedsSpace = false }
        ic.commitText(text, 1)
    }

    private fun performEnterOrSend(fromVoice: Boolean) {
        val ic = currentInputConnection ?: return
        if (composingActive) { ic.finishComposingText(); composingActive = false; composingNeedsSpace = false }
        if (fromVoice && engine.isListening()) cancelCurrentVoiceSession(clearComposing = false)
        lastCommittedSnippet = ""
        sessionCommittedBuilder.clear()

        val info = currentInputEditorInfo
        val imeOptions = info?.imeOptions ?: 0
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnterAction = (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0

        if (!noEnterAction && action in listOf(
                EditorInfo.IME_ACTION_SEND, EditorInfo.IME_ACTION_SEARCH,
                EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_NEXT
            )
        ) {
            ic.performEditorAction(action)
        } else {
            ic.commitText("\n", 1)
        }

        if (fromVoice && repo.getAutoReturnToPrevIme()) {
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
        } catch (_: Exception) { false }
        if (!switched) showKeyboardPicker()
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

    private fun isPersianLocale(): Boolean = resources.configuration.locales[0]?.language == "fa"
    private fun slideCancelHintText(): String = if (isPersianLocale()) "← بکشید برای لغو" else "← Slide to cancel"
    private fun releaseCancelHintText(): String = if (isPersianLocale()) "رها کنید برای لغو" else "Release to cancel"
    private fun canceledStatusText(): String = if (isPersianLocale()) "لغو شد" else "Canceled"

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun showKeyboardPicker() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.showInputMethodPicker()
    }

    private fun openSettingsApp() {
        startActivity(Intent(this, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }

    @Suppress("DEPRECATION")
    private fun vibrateKey(strong: Boolean = false) {
        if (!repo.getHapticsEnabled()) return
        val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (!vibrator.hasVibrator()) return
        val ms = if (strong) 18L else 10L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(ms, if (strong) 120 else 65))
        } else vibrator.vibrate(ms)
    }

    override fun onModelLoading(modelId: String) {
        val token = activeSessionToken
        mainHandler.post {
            if (token != activeSessionToken) return@post
            btnMic?.setLoading(true)
            tvStatus?.setTextColor(palette.textSecondary)
            tvStatus?.text = getString(R.string.ime_loading_model)
        }
    }

    override fun onModelReady(modelId: String, languages: List<String>) {
        mainHandler.post {
            btnMic?.setLoading(false)
            if (!engine.isListening()) {
                tvStatus?.setTextColor(palette.textSecondary)
                tvStatus?.text = getString(R.string.ime_tap_to_speak)
            }
        }
    }

    override fun onRecordingStarted() {
        val token = activeSessionToken
        mainHandler.post {
            if (sessionCanceled || token != activeSessionToken) return@post
            recordStartMs = System.currentTimeMillis()
            btnMic?.setLoading(false)
            btnMic?.setListening(true)
            edgeGlow?.setListening(true)
            redDot?.visibility = View.VISIBLE
            redDot?.alpha = 1f
            tvStatus?.setTextColor(palette.textSecondary)
            tvStatus?.text = "0:00  •  ${slideCancelHintText()}"
            tvLivePreview?.setTextColor(palette.textSecondary)
            tvLivePreview?.text = getString(R.string.ime_listening)
            mainHandler.removeCallbacks(timerRunnable)
            mainHandler.postDelayed(timerRunnable, 500L)
        }
    }

    override fun onRecordingStopped() {
        val token = activeSessionToken
        mainHandler.post {
            if (token != activeSessionToken) return@post
            mainHandler.removeCallbacks(timerRunnable)
            if (!sessionCanceled) finishComposingSafely()
            btnMic?.setListening(false)
            btnMic?.setLoading(false)
            btnMic?.setCancelProgress(0f)
            edgeGlow?.setListening(false)
            edgeGlow?.setCancelMode(false)
            redDot?.visibility = View.GONE
            tvStatus?.setTextColor(palette.textSecondary)
            tvStatus?.text = getString(R.string.ime_tap_to_speak)
            if (lastCommittedSnippet.isEmpty()) {
                tvLivePreview?.setTextColor(palette.textSecondary)
                tvLivePreview?.text = getString(R.string.ime_tap_to_speak)
            }
        }
    }

    override fun onAudioLevel(level: Float) {
        val token = activeSessionToken
        mainHandler.post {
            if (sessionCanceled || token != activeSessionToken) return@post
            btnMic?.setAudioLevel(level)
            edgeGlow?.setAudioLevel(level)
        }
    }

    override fun onPartialText(openText: String, tailText: String) {
        val token = activeSessionToken
        if (sessionCanceled) return
        mainHandler.post {
            if (isTextMode || sessionCanceled || token != activeSessionToken) return@post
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
                ic.setComposingText((if (composingNeedsSpace) " " else "") + combined, 1)
            }

            val ssb = SpannableStringBuilder()
            if (openText.isNotEmpty()) {
                val s = ssb.length; ssb.append(openText)
                ssb.setSpan(ForegroundColorSpan(palette.textPrimary), s, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (tailText.isNotEmpty()) {
                if (ssb.isNotEmpty()) ssb.append(' ')
                val s = ssb.length; ssb.append(tailText)
                ssb.setSpan(ForegroundColorSpan(palette.textSecondary), s, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            tvLivePreview?.text = ssb
        }
    }

    override fun onCommitText(text: String) {
        val token = activeSessionToken
        if (sessionCanceled) return
        mainHandler.post {
            if (isTextMode || sessionCanceled || token != activeSessionToken) return@post
            val processed = ReplacementEngine.applyToText(text, replacementRepo.getRules())
            val ic = currentInputConnection
            if (ic != null) {
                val needsSpace = if (composingActive) composingNeedsSpace else needsLeadingSpaceNow()
                val full = (if (needsSpace) " " else "") + processed
                ic.commitText(full, 1)
                sessionCommittedBuilder.append(full)
            }
            composingActive = false
            composingNeedsSpace = false
            lastCommittedSnippet = processed
            tvLivePreview?.setTextColor(palette.textPrimary)
            tvLivePreview?.text = processed
        }
    }

    override fun onReplaceText(text: String) {
        val token = activeSessionToken
        if (sessionCanceled) return
        mainHandler.post {
            if (isTextMode || sessionCanceled || token != activeSessionToken) return@post
            val prev = sessionCommittedBuilder.toString()
            if (prev.isEmpty()) return@post
            val processed = ReplacementEngine.applyToText(text, replacementRepo.getRules())
            val ic = currentInputConnection ?: return@post
            val replacement = (if (prev.startsWith(" ")) " " else "") + processed
            if (replacement == prev) return@post
            if (ic.getTextBeforeCursor(prev.length, 0)?.toString() == prev) {
                ic.deleteSurroundingText(prev.length, 0)
                ic.commitText(replacement, 1)
                sessionCommittedBuilder.clear()
                sessionCommittedBuilder.append(replacement)
                lastCommittedSnippet = processed
                tvLivePreview?.text = processed
            }
        }
    }

    override fun onLanguageDetected(lang: String) {
        val token = activeSessionToken
        mainHandler.post {
            if (token != activeSessionToken) return@post
            if (repo.getActiveLanguage() == "auto") tvLangChip?.text = ModelCatalog.displayNameForLang(lang)
        }
    }

    override fun onError(message: String) {
        val token = activeSessionToken
        mainHandler.post {
            if (token != activeSessionToken) return@post
            btnMic?.setLoading(false); btnMic?.setListening(false); edgeGlow?.setListening(false)
            redDot?.visibility = View.GONE
            tvStatus?.setTextColor(palette.danger); tvStatus?.text = message
            tvLivePreview?.setTextColor(palette.danger); tvLivePreview?.text = message
        }
    }

    companion object {
        private val DELIMITERS = setOf(" ", ".", ",", "،", "?", "؟", "!", ";", "؛", ":")
    }
}