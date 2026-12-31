package com.saytype.ime.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import com.saytype.ime.R
import com.saytype.ime.ui.KeyboardHeightPreset
import com.saytype.ime.ui.SayTypeTheme
import com.saytype.ime.ui.ThemePalette
import com.saytype.ime.ui.UiStyle
import kotlin.math.abs

class SoftKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    interface Listener {
        fun onCommitChar(text: String)
        fun onBackspace()
        fun onEnter()
        fun onMoveCursor(delta: Int)
        fun onSelectAll()
        fun onClearClipboardHistory()
        fun onSwitchToVoice()
        fun onTextLanguageChanged(lang: String)
        fun onSwitchPreviousIme()
        fun onOpenSettings()
        fun onKeyHaptic()
    }

    private enum class ActivePanel { KEYBOARD, EMOJI, CLIPBOARD }

    var listener: Listener? = null

    private var palette: ThemePalette = SayTypeTheme.palette(UiStyle.ORIGINAL)
    private var heightPreset: KeyboardHeightPreset = KeyboardHeightPreset.NORMAL

    private var baseLang: String = "fa"
    private var mode: LayoutMode = LayoutMode.FA
    private var shiftState: ShiftState = ShiftState.OFF
    private var lastShiftTapMs: Long = 0L
    private var activePanel: ActivePanel = ActivePanel.KEYBOARD
    private var emojiCategoryIndex: Int = 0
    private var clipboardItems: List<String> = emptyList()

    private val handler = Handler(Looper.getMainLooper())
    private var activeLongPress: Runnable? = null
    private var backspaceHeld = false
    private val backspaceRepeat = object : Runnable {
        override fun run() {
            if (backspaceHeld) {
                listener?.onBackspace()
                handler.postDelayed(this, 55L)
            }
        }
    }

    private var keyPopup: PopupWindow? = null
    private var keyPopupText: TextView? = null

    private val btnVoice: LinearLayout
    private val ivVoiceMic: ImageView
    private val tvVoiceLabel: TextView
    private val btnLangToggle: TextView
    private val quickPasteChip: TextView
    private val btnSelectAll: ImageButton
    private val btnEmoji: ImageButton
    private val btnClipboard: ImageButton
    private val btnPrevIme: ImageButton
    private val btnSettings: ImageButton
    private val rowsContainer: LinearLayout
    private val extraPanelContainer: LinearLayout
    private val density = resources.displayMetrics.density

    init {
        orientation = VERTICAL
        layoutDirection = LAYOUT_DIRECTION_LTR
        setPadding(dp(2), dp(4), dp(2), dp(8))

        val toolbar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = LAYOUT_DIRECTION_LTR
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(40)).apply {
                bottomMargin = dp(4)
                marginStart = dp(2)
                marginEnd = dp(2)
            }
        }

        btnVoice = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(12), 0)
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(34)).apply { marginEnd = dp(4) }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                listener?.onKeyHaptic()
                listener?.onSwitchToVoice()
            }
        }
        ivVoiceMic = ImageView(context).apply {
            setImageResource(R.drawable.ic_mic_key)
            layoutParams = LayoutParams(dp(15), dp(15)).apply { marginEnd = dp(4) }
        }
        tvVoiceLabel = TextView(context).apply {
            text = context.getString(R.string.mode_voice_short)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
        }
        btnVoice.addView(ivVoiceMic)
        btnVoice.addView(tvVoiceLabel)
        toolbar.addView(btnVoice)

        btnLangToggle = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(8), 0, dp(8), 0)
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(34)).apply { marginEnd = dp(4) }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                listener?.onKeyHaptic()
                activePanel = ActivePanel.KEYBOARD
                val next = if (baseLang == "fa") "en" else "fa"
                setLanguage(next)
                listener?.onTextLanguageChanged(next)
            }
        }
        toolbar.addView(btnLangToggle)

        val middleBox = FrameLayout(context).apply {
            layoutParams = LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
        }
        quickPasteChip = TextView(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(dp(8), 0, dp(8), 0)
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, dp(30), Gravity.CENTER_VERTICAL or Gravity.START
            )
            setOnClickListener {
                val first = clipboardItems.firstOrNull() ?: return@setOnClickListener
                listener?.onKeyHaptic()
                listener?.onCommitChar(first)
            }
        }
        middleBox.addView(quickPasteChip)
        toolbar.addView(middleBox)

        btnSelectAll = ImageButton(context).apply {
            setImageResource(R.drawable.ic_select_all)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(6), dp(6), dp(6), dp(6))
            contentDescription = "Select all"
            layoutParams = LayoutParams(dp(33), dp(34)).apply { marginEnd = dp(3) }
            setOnClickListener {
                listener?.onKeyHaptic()
                listener?.onSelectAll()
            }
        }
        toolbar.addView(btnSelectAll)

        btnEmoji = ImageButton(context).apply {
            setImageResource(R.drawable.ic_emoji)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = context.getString(R.string.cd_emoji)
            layoutParams = LayoutParams(dp(33), dp(34)).apply { marginEnd = dp(3) }
            setOnClickListener {
                listener?.onKeyHaptic()
                activePanel = if (activePanel == ActivePanel.EMOJI) ActivePanel.KEYBOARD else ActivePanel.EMOJI
                updateActivePanelUi()
            }
        }
        toolbar.addView(btnEmoji)

        btnClipboard = ImageButton(context).apply {
            setImageResource(R.drawable.ic_clipboard)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = context.getString(R.string.cd_clipboard)
            layoutParams = LayoutParams(dp(33), dp(34)).apply { marginEnd = dp(3) }
            setOnClickListener {
                listener?.onKeyHaptic()
                activePanel = if (activePanel == ActivePanel.CLIPBOARD) ActivePanel.KEYBOARD else ActivePanel.CLIPBOARD
                updateActivePanelUi()
            }
        }
        toolbar.addView(btnClipboard)

        btnPrevIme = ImageButton(context).apply {
            setImageResource(R.drawable.ic_return_ime)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = context.getString(R.string.cd_prev_ime)
            layoutParams = LayoutParams(dp(33), dp(34)).apply { marginEnd = dp(3) }
            setOnClickListener {
                listener?.onKeyHaptic()
                listener?.onSwitchPreviousIme()
            }
        }
        toolbar.addView(btnPrevIme)

        btnSettings = ImageButton(context).apply {
            setImageResource(R.drawable.ic_settings)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = context.getString(R.string.cd_settings)
            layoutParams = LayoutParams(dp(33), dp(34))
            setOnClickListener {
                listener?.onKeyHaptic()
                listener?.onOpenSettings()
            }
        }
        toolbar.addView(btnSettings)
        addView(toolbar)

        rowsContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = LAYOUT_DIRECTION_LTR
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        addView(rowsContainer)

        extraPanelContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = LAYOUT_DIRECTION_LTR
            visibility = View.GONE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(heightPreset.rowHeightDp * 4))
        }
        addView(extraPanelContainer)

        applyTheme(palette)
    }

    fun applyTheme(newPalette: ThemePalette) {
        palette = newPalette
        setBackgroundColor(palette.imeBg)

        val r = dpF(palette.keyRadiusDp)
        val pillR = if (palette.style == UiStyle.COCKPIT) dpF(3f) else dpF(17f)
        val labelTf = if (palette.useMonospaceLabels) Typeface.MONOSPACE else Typeface.DEFAULT

        btnVoice.background = solidDrawable(palette.accent, 0, pillR)
        ivVoiceMic.setColorFilter(palette.onAccent)
        tvVoiceLabel.setTextColor(palette.onAccent)
        tvVoiceLabel.setTypeface(labelTf, Typeface.BOLD)

        btnLangToggle.background = solidDrawable(palette.surfaceElevated, palette.border, r)
        btnLangToggle.setTextColor(palette.textPrimary)
        btnLangToggle.setTypeface(labelTf, Typeface.BOLD)

        quickPasteChip.background = solidDrawable(palette.accentSoft, palette.accent, pillR)
        quickPasteChip.setTextColor(palette.accent)

        listOf(btnSelectAll, btnEmoji, btnClipboard, btnPrevIme, btnSettings).forEach { btn ->
            btn.background = solidDrawable(palette.surfaceElevated, palette.border, r)
            btn.setColorFilter(palette.textSecondary)
        }
        updateActivePanelUi()
    }

    fun applyHeightPreset(preset: KeyboardHeightPreset) {
        if (heightPreset == preset) return
        heightPreset = preset
        extraPanelContainer.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(heightPreset.rowHeightDp * 4))
        if (activePanel == ActivePanel.KEYBOARD) renderKeys()
    }

    fun setLanguage(lang: String) = setInitialMode(lang, numbersFirst = false)

    fun setInitialMode(lang: String, numbersFirst: Boolean) {
        resetStopLoops()
        activePanel = ActivePanel.KEYBOARD
        baseLang = if (lang == "en") "en" else "fa"
        mode = when {
            numbersFirst && baseLang == "fa" -> LayoutMode.SYM1_FA
            numbersFirst -> LayoutMode.SYM1_EN
            baseLang == "fa" -> LayoutMode.FA
            else -> LayoutMode.EN
        }
        shiftState = ShiftState.OFF
        updateActivePanelUi()
    }

    fun getLanguage(): String = baseLang

    fun updateClipboardHistory(items: List<String>) {
        clipboardItems = items
        val latest = items.firstOrNull()?.replace("\n", " ")?.trim()
        if (!latest.isNullOrEmpty()) {
            quickPasteChip.text = latest
            quickPasteChip.visibility = View.VISIBLE
        } else {
            quickPasteChip.visibility = View.GONE
        }
        if (activePanel == ActivePanel.CLIPBOARD) renderClipboardPanel()
    }

    fun resetStopLoops() {
        backspaceHeld = false
        handler.removeCallbacks(backspaceRepeat)
        activeLongPress?.let { handler.removeCallbacks(it) }
        activeLongPress = null
        dismissKeyPopup()
    }

    override fun onDetachedFromWindow() {
        resetStopLoops()
        super.onDetachedFromWindow()
    }

    private fun showKeyPopup(anchor: View, label: String) {
        if (label.isBlank() || label.length > 3) return
        try {
            if (keyPopup == null) {
                val tv = TextView(context).apply {
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                    setTypeface(null, Typeface.BOLD)
                    elevation = dpF(6f)
                }
                keyPopupText = tv
                keyPopup = PopupWindow(tv, dp(48), dp(52), false).apply {
                    isTouchable = false
                    isFocusable = false
                    isClippingEnabled = true
                }
            }
            val tv = keyPopupText ?: return
            val pop = keyPopup ?: return
            tv.text = label
            tv.setTextColor(palette.textPrimary)
            tv.background = solidDrawable(palette.surfaceElevated, palette.accent, dpF(palette.keyRadiusDp + 2f))

            val popW = maxOf(dp(46), anchor.width + dp(12))
            val popH = dp(52)
            pop.width = popW
            pop.height = popH

            val loc = IntArray(2)
            anchor.getLocationInWindow(loc)
            val x = (loc[0] + (anchor.width - popW) / 2).coerceAtLeast(dp(2))
            val y = (loc[1] - popH - dp(4)).coerceAtLeast(dp(2))

            if (pop.isShowing) pop.update(x, y, popW, popH)
            else pop.showAtLocation(this, Gravity.NO_GRAVITY, x, y)
        } catch (_: Exception) {}
    }

    private fun dismissKeyPopup() {
        try { if (keyPopup?.isShowing == true) keyPopup?.dismiss() } catch (_: Exception) {}
    }

    private fun updateActivePanelUi() {
        resetStopLoops()
        btnEmoji.setColorFilter(if (activePanel == ActivePanel.EMOJI) palette.accent else palette.textSecondary)
        btnClipboard.setColorFilter(if (activePanel == ActivePanel.CLIPBOARD) palette.accent else palette.textSecondary)

        when (activePanel) {
            ActivePanel.KEYBOARD -> {
                extraPanelContainer.visibility = View.GONE
                rowsContainer.visibility = View.VISIBLE
                renderKeys()
            }
            ActivePanel.EMOJI -> {
                rowsContainer.visibility = View.GONE
                extraPanelContainer.visibility = View.VISIBLE
                renderEmojiPanel()
            }
            ActivePanel.CLIPBOARD -> {
                rowsContainer.visibility = View.GONE
                extraPanelContainer.visibility = View.VISIBLE
                renderClipboardPanel()
            }
        }
    }

    private fun renderEmojiPanel() {
        extraPanelContainer.removeAllViews()
        val r = dpF(palette.keyRadiusDp)

        val tabsRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(36)).apply { bottomMargin = dp(4) }
        }
        EMOJI_CATEGORIES.forEachIndexed { idx, (icon, _) ->
            val selected = idx == emojiCategoryIndex
            tabsRow.addView(TextView(context).apply {
                text = icon
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                background = if (selected) solidDrawable(palette.accentSoft, palette.accent, r) else null
                layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
                    marginStart = dp(2); marginEnd = dp(2)
                }
                setOnClickListener {
                    listener?.onKeyHaptic()
                    emojiCategoryIndex = idx
                    renderEmojiPanel()
                }
            })
        }
        extraPanelContainer.addView(tabsRow)

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val grid = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        val emojis = EMOJI_CATEGORIES[emojiCategoryIndex].second
        val cols = 8
        for (i in emojis.indices step cols) {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(42))
            }
            for (c in 0 until cols) {
                val item = emojis.getOrNull(i + c)
                row.addView(TextView(context).apply {
                    text = item ?: ""
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
                    layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
                    if (item != null) {
                        setOnClickListener {
                            listener?.onKeyHaptic()
                            listener?.onCommitChar(item)
                        }
                    }
                })
            }
            grid.addView(row)
        }
        scroll.addView(grid)
        extraPanelContainer.addView(scroll)

        val bottom = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(38)).apply { topMargin = dp(4) }
        }
        bottom.addView(TextView(context).apply {
            text = if (baseLang == "fa") "ابج" else "ABC"
            gravity = Gravity.CENTER
            setTextColor(palette.accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(null, Typeface.BOLD)
            background = solidDrawable(palette.surface, palette.border, r)
            layoutParams = LayoutParams(dp(68), LayoutParams.MATCH_PARENT)
            setOnClickListener {
                listener?.onKeyHaptic()
                activePanel = ActivePanel.KEYBOARD
                updateActivePanelUi()
            }
        })
        bottom.addView(View(context).apply { layoutParams = LayoutParams(0, 1, 1f) })
        val bsFrame = FrameLayout(context).apply {
            background = insetKeyDrawable(palette.surface, palette.border, r, dp(1), dp(1))
            layoutParams = LayoutParams(dp(58), LayoutParams.MATCH_PARENT)
        }
        bsFrame.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_backspace)
            setColorFilter(palette.textSecondary)
            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
        })
        attachBackspaceTouch(bsFrame, palette.surface, palette.border, r, dp(1), dp(1))
        bottom.addView(bsFrame)
        extraPanelContainer.addView(bottom)
    }

    private fun renderClipboardPanel() {
        extraPanelContainer.removeAllViews()
        val r = dpF(palette.keyRadiusDp)

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(36)).apply {
                bottomMargin = dp(4); marginStart = dp(4); marginEnd = dp(4)
            }
        }
        header.addView(TextView(context).apply {
            text = context.getString(R.string.cd_clipboard)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        if (clipboardItems.isNotEmpty()) {
            header.addView(TextView(context).apply {
                text = context.getString(R.string.clipboard_clear)
                setTextColor(palette.danger)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setOnClickListener {
                    listener?.onKeyHaptic()
                    listener?.onClearClipboardHistory()
                }
            })
        }
        header.addView(TextView(context).apply {
            text = if (baseLang == "fa") "ابج" else "ABC"
            setTextColor(palette.accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            background = solidDrawable(palette.accentSoft, palette.accent, r)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener {
                listener?.onKeyHaptic()
                activePanel = ActivePanel.KEYBOARD
                updateActivePanelUi()
            }
        })
        extraPanelContainer.addView(header)

        if (clipboardItems.isEmpty()) {
            extraPanelContainer.addView(TextView(context).apply {
                text = context.getString(R.string.clipboard_empty)
                gravity = Gravity.CENTER
                setTextColor(palette.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            })
            return
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val list = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        for (clip in clipboardItems) {
            list.addView(TextView(context).apply {
                text = clip.trim()
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                background = solidDrawable(palette.surface, palette.border, r)
                setPadding(dp(12), dp(9), dp(12), dp(9))
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(5); marginStart = dp(2); marginEnd = dp(2)
                }
                setOnClickListener {
                    listener?.onKeyHaptic()
                    listener?.onCommitChar(clip)
                    activePanel = ActivePanel.KEYBOARD
                    updateActivePanelUi()
                }
            })
        }
        scroll.addView(list)
        extraPanelContainer.addView(scroll)
    }

    private fun renderKeys() {
        btnLangToggle.text = if (baseLang == "fa") "FA" else "EN"
        rowsContainer.removeAllViews()

        val rows = KeyboardLayouts.rowsFor(mode, shiftState, baseLang)
        val r = dpF(palette.keyRadiusDp)
        val rowHeightPx = dp(heightPreset.rowHeightDp)
        val labelTf = if (palette.useMonospaceLabels) Typeface.MONOSPACE else Typeface.DEFAULT

        rows.forEachIndexed { rowIdx, row ->
            val isDenseRow = row.size >= 11
            val insetH = if (isDenseRow) dp(1) else dp(2)
            val insetV = dp(2)

            val rowLayout = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutDirection = LAYOUT_DIRECTION_LTR
                gravity = Gravity.CENTER
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, rowHeightPx)
                if (mode == LayoutMode.EN && rowIdx == 1) setPadding(dp(14), 0, dp(14), 0)
            }

            for (spec in row) {
                val isEnter = spec.action == KeyAction.ENTER
                val isShiftActive = spec.action == KeyAction.SHIFT && shiftState != ShiftState.OFF
                val bgColor = when {
                    isEnter || isShiftActive -> palette.accent
                    spec.isFunctional -> palette.surfaceElevated
                    else -> palette.surface
                }
                val fgColor = if (isEnter || isShiftActive) palette.onAccent else palette.textPrimary
                val strokeColor = if (isEnter || isShiftActive) 0 else palette.border

                val keyFrame = FrameLayout(context).apply {
                    background = insetKeyDrawable(bgColor, strokeColor, r, insetH, insetV)
                    layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, spec.weight)
                    isClickable = true
                    isFocusable = true
                }

                when (spec.action) {
                    KeyAction.BACKSPACE -> {
                        keyFrame.addView(ImageView(context).apply {
                            setImageResource(R.drawable.ic_backspace)
                            setColorFilter(fgColor)
                            layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
                        })
                        attachBackspaceTouch(keyFrame, bgColor, strokeColor, r, insetH, insetV)
                    }
                    KeyAction.ENTER -> {
                        keyFrame.addView(ImageView(context).apply {
                            setImageResource(R.drawable.ic_return)
                            setColorFilter(fgColor)
                            layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
                        })
                        attachSimplePressEffect(keyFrame, bgColor, strokeColor, r, insetH, insetV)
                        keyFrame.setOnClickListener {
                            listener?.onKeyHaptic()
                            listener?.onEnter()
                        }
                    }
                    KeyAction.SHIFT -> {
                        keyFrame.addView(ImageView(context).apply {
                            setImageResource(R.drawable.ic_shift)
                            setColorFilter(fgColor)
                            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
                        })
                        if (shiftState == ShiftState.LOCKED) {
                            keyFrame.addView(View(context).apply {
                                background = solidDrawable(palette.onAccent, 0, dpF(2f))
                                layoutParams = FrameLayout.LayoutParams(
                                    dp(14), dp(2), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                                ).apply { bottomMargin = dp(6) }
                            })
                        }
                        attachSimplePressEffect(keyFrame, bgColor, strokeColor, r, insetH, insetV)
                        keyFrame.setOnClickListener {
                            listener?.onKeyHaptic()
                            val now = System.currentTimeMillis()
                            val dbl = (now - lastShiftTapMs) < 340L
                            lastShiftTapMs = now
                            shiftState = KeyboardLayouts.nextShiftOnTap(shiftState, dbl)
                            renderKeys()
                        }
                    }
                    KeyAction.SPACE -> {
                        keyFrame.addView(TextView(context).apply {
                            text = spec.label
                            setTextColor(palette.textSecondary)
                            gravity = Gravity.CENTER
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                            typeface = labelTf
                            layoutParams = FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                            )
                        })
                        attachSpaceCursorTouch(keyFrame, bgColor, strokeColor, r, insetH, insetV)
                    }
                    else -> {
                        keyFrame.addView(TextView(context).apply {
                            text = spec.label
                            setTextColor(fgColor)
                            gravity = Gravity.CENTER
                            val sp = when {
                                spec.action == KeyAction.ZWNJ -> 15f
                                spec.label.length > 1 -> 14f
                                isDenseRow -> heightPreset.textSizeSp - 1.5f
                                else -> heightPreset.textSizeSp
                            }
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
                            if (spec.isFunctional) setTypeface(labelTf, Typeface.BOLD)
                            layoutParams = FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                            )
                        })

                        if (!spec.hint.isNullOrEmpty()) {
                            keyFrame.addView(TextView(context).apply {
                                text = spec.hint
                                setTextColor(palette.textSecondary)
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                                layoutParams = FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.WRAP_CONTENT,
                                    FrameLayout.LayoutParams.WRAP_CONTENT,
                                    Gravity.TOP or Gravity.END
                                ).apply { topMargin = dp(4); marginEnd = dp(4) }
                            })
                        }
                        attachCharTouch(keyFrame, spec, bgColor, strokeColor, r, insetH, insetV)
                    }
                }
                rowLayout.addView(keyFrame)
            }
            rowsContainer.addView(rowLayout)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachSpaceCursorTouch(view: View, normalBg: Int, border: Int, radius: Float, insetH: Int, insetV: Int) {
        val stepPx = dp(15).toFloat()
        var lastX = 0f
        var cursorSwiped = false
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = event.x; cursorSwiped = false
                    v.background = insetKeyDrawable(palette.accentSoft, palette.accent, radius, insetH, insetV)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - lastX
                    if (abs(dx) >= stepPx) {
                        cursorSwiped = true
                        val steps = (dx / stepPx).toInt()
                        val dir = if (steps > 0) 1 else -1
                        repeat(abs(steps)) { listener?.onMoveCursor(dir) }
                        listener?.onKeyHaptic()
                        lastX += steps * stepPx
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.background = insetKeyDrawable(normalBg, border, radius, insetH, insetV)
                    if (!cursorSwiped) { listener?.onKeyHaptic(); listener?.onCommitChar(" ") }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.background = insetKeyDrawable(normalBg, border, radius, insetH, insetV)
                    true
                }
                else -> false
            }
        }
    }

    private fun isInsideSlop(v: View, event: MotionEvent): Boolean {
        val slop = dp(14).toFloat()
        return event.x >= -slop && event.x <= v.width + slop && event.y >= -slop && event.y <= v.height + slop
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachCharTouch(view: View, spec: KeySpec, normalBg: Int, border: Int, radius: Float, insetH: Int, insetV: Int) {
        var longPressed = false
        var draggedOut = false
        val lpRunnable = Runnable {
            if (!draggedOut && !spec.longPressOutput.isNullOrEmpty()) {
                longPressed = true
                showKeyPopup(view, spec.longPressOutput)
                listener?.onKeyHaptic()
                listener?.onCommitChar(spec.longPressOutput)
            }
        }
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressed = false; draggedOut = false
                    v.background = insetKeyDrawable(palette.accentSoft, palette.accent, radius, insetH, insetV)
                    if (spec.action == KeyAction.CHAR && !spec.isFunctional) showKeyPopup(v, spec.label)
                    activeLongPress?.let { handler.removeCallbacks(it) }
                    if (!spec.longPressOutput.isNullOrEmpty()) {
                        activeLongPress = lpRunnable
                        handler.postDelayed(lpRunnable, 360L)
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!isInsideSlop(v, event) && !draggedOut) {
                        draggedOut = true
                        handler.removeCallbacks(lpRunnable)
                        dismissKeyPopup()
                        v.background = insetKeyDrawable(normalBg, border, radius, insetH, insetV)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(lpRunnable)
                    if (activeLongPress === lpRunnable) activeLongPress = null
                    dismissKeyPopup()
                    v.background = insetKeyDrawable(normalBg, border, radius, insetH, insetV)
                    if (!longPressed && !draggedOut && isInsideSlop(v, event)) handleKeyTap(spec)
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(lpRunnable)
                    if (activeLongPress === lpRunnable) activeLongPress = null
                    dismissKeyPopup()
                    v.background = insetKeyDrawable(normalBg, border, radius, insetH, insetV)
                    true
                }
                else -> false
            }
        }
    }

    private fun handleKeyTap(spec: KeySpec) {
        listener?.onKeyHaptic()
        when (spec.action) {
            KeyAction.CHAR, KeyAction.SPACE, KeyAction.ZWNJ -> {
                listener?.onCommitChar(spec.output)
                if (mode == LayoutMode.EN && shiftState == ShiftState.ONCE) {
                    shiftState = KeyboardLayouts.shiftAfterChar(shiftState)
                    renderKeys()
                }
            }
            KeyAction.MODE_SYM1 -> { mode = if (baseLang == "fa") LayoutMode.SYM1_FA else LayoutMode.SYM1_EN; renderKeys() }
            KeyAction.MODE_SYM2 -> { mode = LayoutMode.SYM2; renderKeys() }
            KeyAction.MODE_ALPHA -> { mode = if (baseLang == "fa") LayoutMode.FA else LayoutMode.EN; renderKeys() }
            else -> Unit
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachBackspaceTouch(view: View, normalBg: Int, border: Int, radius: Float, insetH: Int, insetV: Int) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.background = insetKeyDrawable(palette.accentSoft, palette.accent, radius, insetH, insetV)
                    listener?.onKeyHaptic()
                    listener?.onBackspace()
                    backspaceHeld = true
                    handler.removeCallbacks(backspaceRepeat)
                    handler.postDelayed(backspaceRepeat, 380L)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.background = insetKeyDrawable(normalBg, border, radius, insetH, insetV)
                    backspaceHeld = false
                    handler.removeCallbacks(backspaceRepeat)
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachSimplePressEffect(view: View, normalBg: Int, border: Int, radius: Float, insetH: Int, insetV: Int) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.background = insetKeyDrawable(palette.accentPressed, border, radius, insetH, insetV)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.background = insetKeyDrawable(normalBg, border, radius, insetH, insetV)
            }
            false
        }
    }

    private fun solidDrawable(fill: Int, stroke: Int, radius: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radius
        setColor(fill)
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    private fun insetKeyDrawable(fill: Int, stroke: Int, radius: Float, insetH: Int, insetV: Int) =
        InsetDrawable(solidDrawable(fill, stroke, radius), insetH, insetV, insetH, insetV)

    private fun dp(v: Int): Int = (v * density).toInt()
    private fun dpF(v: Float): Float = v * density

    companion object {
        private val EMOJI_CATEGORIES = listOf(
            "😀" to listOf("😀","😃","😄","😁","😆","😅","😂","🤣","😊","😇","🙂","😉","😌","😍","🥰","😘","😋","😜","🤪","🤨","🧐","🤓","😎","🥳","😏","😒","😞","😔","😟","😕","🙁","😢","😭","😤","😠","😡","🤯","😳","🥺","😱","🤔","🤭","🤫","🤐","😴","🤒","🤕","🤗"),
            "❤️" to listOf("❤️","🧡","💛","💚","💙","💜","🖤","🤍","💔","❤️‍🔥","💕","💖","💘","👍","👎","👌","✌️","🤞","🤟","🤘","👏","🙌","🙏","🤝","💪","👋","🫶","👀","🔥","✨","⭐","💯"),
            "🎉" to listOf("🎉","🎊","🎈","🎁","🏆","🥇","🎯","🎮","🎵","🎶","🎙️","🎧","📱","💻","⌨️","📷","💡","📌","📎","📝","📚","🔒","🔑","⚙️"),
            "🌿" to listOf("🌹","🌷","🌸","🌺","🌻","🌼","🌿","🍀","☀️","🌙","⭐","🌈","🌧️","❄️","☕","🍵","🍕","🍔","🍟","🌮","🍰","🍩","🍎","🍉"),
            "🚀" to listOf("🚀","✈️","🚗","🚕","🚆","🏠","🏢","🌍","⏰","📅","✅","❌","⚠️","❓","❗","💬","🇮🇷","🇺🇸","🇬🇧","🇩🇪","🇫🇷","🇹🇷","🇦🇪","🇷🇺")
        )
    }
}