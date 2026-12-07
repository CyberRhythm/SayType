package com.saytype.ime.ime

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.saytype.ime.R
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
        fun onClearClipboardHistory()
        fun onSwitchToVoice()
        fun onTextLanguageChanged(lang: String)
        fun onSwitchPreviousIme()
        fun onOpenSettings()
        fun onKeyHaptic()
    }

    private enum class ActivePanel { KEYBOARD, EMOJI, CLIPBOARD }

    var listener: Listener? = null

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

    private val rowsContainer: LinearLayout
    private val extraPanelContainer: LinearLayout
    private val btnLangToggle: TextView
    private val btnEmoji: ImageButton
    private val btnClipboard: ImageButton
    private val quickPasteChip: TextView
    private val density = resources.displayMetrics.density

    init {
        orientation = VERTICAL
        layoutDirection = LAYOUT_DIRECTION_LTR
        setBackgroundColor(ContextCompat.getColor(context, R.color.vk_ime_bg))
        setPadding(dp(4), dp(4), dp(4), dp(8))

        // Top Toolbar: [Voice] [FA/EN] [QuickPasteChip] [Emoji] [Clipboard] [PrevIME] [Settings]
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

        val btnVoice = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            background = keyDrawable(
                ContextCompat.getColor(context, R.color.vk_accent),
                0,
                dp(18).toFloat()
            )
            setPadding(dp(10), 0, dp(12), 0)
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(34)).apply {
                marginEnd = dp(5)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                listener?.onKeyHaptic()
                listener?.onSwitchToVoice()
            }
        }
        btnVoice.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_mic_key)
            setColorFilter(ContextCompat.getColor(context, R.color.vk_on_accent))
            layoutParams = LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(4) }
        })
        btnVoice.addView(TextView(context).apply {
            text = context.getString(R.string.mode_voice_short)
            setTextColor(ContextCompat.getColor(context, R.color.vk_on_accent))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
        })
        toolbar.addView(btnVoice)

        btnLangToggle = TextView(context).apply {
            gravity = Gravity.CENTER
            background = ContextCompat.getDrawable(context, R.drawable.bg_key_secondary)
            setTextColor(ContextCompat.getColor(context, R.color.vk_text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(9), 0, dp(9), 0)
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(34)).apply {
                marginEnd = dp(5)
            }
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
            layoutParams = LayoutParams(0, dp(34), 1f).apply {
                marginEnd = dp(5)
            }
        }
        quickPasteChip = TextView(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            background = ContextCompat.getDrawable(context, R.drawable.bg_lang_chip)
            setTextColor(ContextCompat.getColor(context, R.color.vk_accent))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(dp(8), 0, dp(8), 0)
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(30),
                Gravity.CENTER_VERTICAL or Gravity.START
            )
            setOnClickListener {
                val first = clipboardItems.firstOrNull() ?: return@setOnClickListener
                listener?.onKeyHaptic()
                listener?.onCommitChar(first)
            }
        }
        middleBox.addView(quickPasteChip)
        toolbar.addView(middleBox)

        btnEmoji = ImageButton(context).apply {
            setImageResource(R.drawable.ic_emoji)
            setColorFilter(ContextCompat.getColor(context, R.color.vk_text_secondary))
            background = ContextCompat.getDrawable(context, R.drawable.bg_key_secondary)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = context.getString(R.string.cd_emoji)
            layoutParams = LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(4) }
            setOnClickListener {
                listener?.onKeyHaptic()
                activePanel = if (activePanel == ActivePanel.EMOJI) ActivePanel.KEYBOARD else ActivePanel.EMOJI
                updateActivePanelUi()
            }
        }
        toolbar.addView(btnEmoji)

        btnClipboard = ImageButton(context).apply {
            setImageResource(R.drawable.ic_clipboard)
            setColorFilter(ContextCompat.getColor(context, R.color.vk_text_secondary))
            background = ContextCompat.getDrawable(context, R.drawable.bg_key_secondary)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = context.getString(R.string.cd_clipboard)
            layoutParams = LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(4) }
            setOnClickListener {
                listener?.onKeyHaptic()
                activePanel = if (activePanel == ActivePanel.CLIPBOARD) ActivePanel.KEYBOARD else ActivePanel.CLIPBOARD
                updateActivePanelUi()
            }
        }
        toolbar.addView(btnClipboard)

        val btnPrevIme = ImageButton(context).apply {
            setImageResource(R.drawable.ic_return_ime)
            setColorFilter(ContextCompat.getColor(context, R.color.vk_text_secondary))
            background = ContextCompat.getDrawable(context, R.drawable.bg_key_secondary)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = context.getString(R.string.cd_prev_ime)
            layoutParams = LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(4) }
            setOnClickListener {
                listener?.onKeyHaptic()
                listener?.onSwitchPreviousIme()
            }
        }
        toolbar.addView(btnPrevIme)

        val btnSettings = ImageButton(context).apply {
            setImageResource(R.drawable.ic_settings)
            setColorFilter(ContextCompat.getColor(context, R.color.vk_text_secondary))
            background = ContextCompat.getDrawable(context, R.drawable.bg_key_secondary)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = context.getString(R.string.cd_settings)
            layoutParams = LayoutParams(dp(34), dp(34))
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
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(199))
        }
        addView(extraPanelContainer)

        renderKeys()
    }

    fun setLanguage(lang: String) {
        setInitialMode(lang, numbersFirst = false)
    }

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
        if (activePanel == ActivePanel.CLIPBOARD) {
            renderClipboardPanel()
        }
    }

    fun resetStopLoops() {
        backspaceHeld = false
        handler.removeCallbacks(backspaceRepeat)
        activeLongPress?.let { handler.removeCallbacks(it) }
        activeLongPress = null
    }

    private fun updateActivePanelUi() {
        resetStopLoops()
        val accent = ContextCompat.getColor(context, R.color.vk_accent)
        val secondary = ContextCompat.getColor(context, R.color.vk_text_secondary)
        btnEmoji.setColorFilter(if (activePanel == ActivePanel.EMOJI) accent else secondary)
        btnClipboard.setColorFilter(if (activePanel == ActivePanel.CLIPBOARD) accent else secondary)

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
        val accent = ContextCompat.getColor(context, R.color.vk_accent)
        val textSecondary = ContextCompat.getColor(context, R.color.vk_text_secondary)
        val surface = ContextCompat.getColor(context, R.color.vk_surface)
        val border = ContextCompat.getColor(context, R.color.vk_border)

        val tabsRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(34)).apply {
                bottomMargin = dp(4)
            }
        }

        EMOJI_CATEGORIES.forEachIndexed { idx, (icon, _) ->
            val selected = idx == emojiCategoryIndex
            tabsRow.addView(TextView(context).apply {
                text = icon
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                background = if (selected) ContextCompat.getDrawable(context, R.drawable.bg_lang_chip) else null
                layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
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
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(40))
            }
            for (c in 0 until cols) {
                val idx = i + c
                val item = emojis.getOrNull(idx)
                row.addView(TextView(context).apply {
                    text = item ?: ""
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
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

        // Bottom control row: [ABC / ابج] + [Backspace]
        val bottom = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(36)).apply {
                topMargin = dp(4)
            }
        }
        bottom.addView(TextView(context).apply {
            text = if (baseLang == "fa") "ابج" else "ABC"
            gravity = Gravity.CENTER
            setTextColor(accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(null, Typeface.BOLD)
            background = keyDrawable(surface, border, dp(8).toFloat())
            layoutParams = LayoutParams(dp(64), LayoutParams.MATCH_PARENT)
            setOnClickListener {
                listener?.onKeyHaptic()
                activePanel = ActivePanel.KEYBOARD
                updateActivePanelUi()
            }
        })
        bottom.addView(View(context).apply { layoutParams = LayoutParams(0, 1, 1f) })
        val bsFrame = FrameLayout(context).apply {
            background = keyDrawable(surface, border, dp(8).toFloat())
            layoutParams = LayoutParams(dp(56), LayoutParams.MATCH_PARENT)
        }
        bsFrame.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_backspace)
            setColorFilter(textSecondary)
            layoutParams = FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER)
        })
        attachBackspaceTouch(bsFrame, surface, border)
        bottom.addView(bsFrame)
        extraPanelContainer.addView(bottom)
    }

    private fun renderClipboardPanel() {
        extraPanelContainer.removeAllViews()
        val surface = ContextCompat.getColor(context, R.color.vk_surface)
        val border = ContextCompat.getColor(context, R.color.vk_border)
        val textPrimary = ContextCompat.getColor(context, R.color.vk_text_primary)
        val textSecondary = ContextCompat.getColor(context, R.color.vk_text_secondary)
        val accent = ContextCompat.getColor(context, R.color.vk_accent)

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(34)).apply {
                bottomMargin = dp(4)
                marginStart = dp(4)
                marginEnd = dp(4)
            }
        }
        header.addView(TextView(context).apply {
            text = context.getString(R.string.cd_clipboard)
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        if (clipboardItems.isNotEmpty()) {
            header.addView(TextView(context).apply {
                text = context.getString(R.string.clipboard_clear)
                setTextColor(ContextCompat.getColor(context, R.color.vk_danger))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setOnClickListener {
                    listener?.onKeyHaptic()
                    listener?.onClearClipboardHistory()
                }
            })
        }
        header.addView(TextView(context).apply {
            text = if (baseLang == "fa") "ابج" else "ABC"
            setTextColor(accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            background = ContextCompat.getDrawable(context, R.drawable.bg_lang_chip)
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
                setTextColor(textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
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
                setTextColor(textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                background = keyDrawable(surface, border, dp(8).toFloat())
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(5)
                    marginStart = dp(2)
                    marginEnd = dp(2)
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
        val keyBgNormal = ContextCompat.getColor(context, R.color.vk_surface)
        val keyBgFunc = ContextCompat.getColor(context, R.color.vk_surface_elevated)
        val keyBgAccent = ContextCompat.getColor(context, R.color.vk_accent)
        val keyBorder = ContextCompat.getColor(context, R.color.vk_border)
        val textPrimary = ContextCompat.getColor(context, R.color.vk_text_primary)
        val textSecondary = ContextCompat.getColor(context, R.color.vk_text_secondary)
        val textOnAccent = ContextCompat.getColor(context, R.color.vk_on_accent)

        rows.forEachIndexed { rowIdx, row ->
            val rowLayout = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutDirection = LAYOUT_DIRECTION_LTR
                gravity = Gravity.CENTER
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(46)).apply {
                    bottomMargin = if (rowIdx < rows.lastIndex) dp(5) else 0
                }
                if (mode == LayoutMode.EN && rowIdx == 1) {
                    setPadding(dp(16), 0, dp(16), 0)
                }
            }

            for (spec in row) {
                val isEnter = spec.action == KeyAction.ENTER
                val isShiftActive = spec.action == KeyAction.SHIFT && shiftState != ShiftState.OFF
                val bgColor = when {
                    isEnter || isShiftActive -> keyBgAccent
                    spec.isFunctional -> keyBgFunc
                    else -> keyBgNormal
                }
                val fgColor = if (isEnter || isShiftActive) textOnAccent else textPrimary

                val keyFrame = FrameLayout(context).apply {
                    background = keyDrawable(bgColor, keyBorder, dp(8).toFloat())
                    layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, spec.weight).apply {
                        marginStart = dp(2)
                        marginEnd = dp(2)
                    }
                    isClickable = true
                    isFocusable = true
                }

                when (spec.action) {
                    KeyAction.BACKSPACE -> {
                        keyFrame.addView(ImageView(context).apply {
                            setImageResource(R.drawable.ic_backspace)
                            setColorFilter(fgColor)
                            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
                        })
                        attachBackspaceTouch(keyFrame, bgColor, keyBorder)
                    }
                    KeyAction.ENTER -> {
                        keyFrame.addView(ImageView(context).apply {
                            setImageResource(R.drawable.ic_return)
                            setColorFilter(fgColor)
                            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
                        })
                        attachSimplePressEffect(keyFrame, bgColor, keyBorder)
                        keyFrame.setOnClickListener {
                            listener?.onKeyHaptic()
                            listener?.onEnter()
                        }
                    }
                    KeyAction.SHIFT -> {
                        keyFrame.addView(ImageView(context).apply {
                            setImageResource(R.drawable.ic_shift)
                            setColorFilter(fgColor)
                            layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
                        })
                        if (shiftState == ShiftState.LOCKED) {
                            keyFrame.addView(View(context).apply {
                                background = keyDrawable(textOnAccent, 0, dp(2).toFloat())
                                layoutParams = FrameLayout.LayoutParams(dp(12), dp(2), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                                    bottomMargin = dp(5)
                                }
                            })
                        }
                        attachSimplePressEffect(keyFrame, bgColor, keyBorder)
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
                            setTextColor(textSecondary)
                            gravity = Gravity.CENTER
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                            layoutParams = FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT
                            )
                        })
                        attachSpaceCursorTouch(keyFrame, bgColor, keyBorder)
                    }
                    else -> {
                        val tv = TextView(context).apply {
                            text = spec.label
                            setTextColor(fgColor)
                            gravity = Gravity.CENTER
                            val sp = when {
                                spec.action == KeyAction.ZWNJ -> 14f
                                spec.label.length > 1 -> 13f
                                else -> 19f
                            }
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
                            if (spec.isFunctional) setTypeface(null, Typeface.BOLD)
                            layoutParams = FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT
                            )
                        }
                        keyFrame.addView(tv)

                        if (!spec.hint.isNullOrEmpty()) {
                            keyFrame.addView(TextView(context).apply {
                                text = spec.hint
                                setTextColor(textSecondary)
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                                layoutParams = FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.WRAP_CONTENT,
                                    FrameLayout.LayoutParams.WRAP_CONTENT,
                                    Gravity.TOP or Gravity.END
                                ).apply {
                                    topMargin = dp(2)
                                    marginEnd = dp(3)
                                }
                            })
                        }

                        attachCharTouch(keyFrame, spec, bgColor, keyBorder)
                    }
                }

                rowLayout.addView(keyFrame)
            }
            rowsContainer.addView(rowLayout)
        }
    }

    private fun attachSpaceCursorTouch(view: View, normalBg: Int, border: Int) {
        val pressedBg = ContextCompat.getColor(context, R.color.vk_accent_soft)
        val stepPx = dp(15).toFloat()
        var lastX = 0f
        var cursorSwiped = false

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = event.x
                    cursorSwiped = false
                    v.background = keyDrawable(pressedBg, border, dp(8).toFloat())
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - lastX
                    if (abs(dx) >= stepPx) {
                        cursorSwiped = true
                        val steps = (dx / stepPx).toInt()
                        val dir = if (steps > 0) 1 else -1
                        repeat(abs(steps)) {
                            listener?.onMoveCursor(dir)
                        }
                        listener?.onKeyHaptic()
                        lastX += steps * stepPx
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.background = keyDrawable(normalBg, border, dp(8).toFloat())
                    if (!cursorSwiped) {
                        listener?.onKeyHaptic()
                        listener?.onCommitChar(" ")
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.background = keyDrawable(normalBg, border, dp(8).toFloat())
                    true
                }
                else -> false
            }
        }
    }

    private fun isInsideSlop(v: View, event: MotionEvent): Boolean {
        val slop = dp(12).toFloat()
        return event.x >= -slop && event.x <= v.width + slop &&
            event.y >= -slop && event.y <= v.height + slop
    }

    private fun attachCharTouch(view: View, spec: KeySpec, normalBg: Int, border: Int) {
        val pressedBg = ContextCompat.getColor(context, R.color.vk_accent_soft)
        var longPressed = false
        var draggedOut = false
        val lpRunnable = Runnable {
            if (!draggedOut && !spec.longPressOutput.isNullOrEmpty()) {
                longPressed = true
                listener?.onKeyHaptic()
                listener?.onCommitChar(spec.longPressOutput)
            }
        }

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressed = false
                    draggedOut = false
                    v.background = keyDrawable(pressedBg, border, dp(8).toFloat())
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
                        v.background = keyDrawable(normalBg, border, dp(8).toFloat())
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(lpRunnable)
                    if (activeLongPress === lpRunnable) activeLongPress = null
                    v.background = keyDrawable(normalBg, border, dp(8).toFloat())
                    if (!longPressed && !draggedOut && isInsideSlop(v, event)) {
                        handleKeyTap(spec)
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(lpRunnable)
                    if (activeLongPress === lpRunnable) activeLongPress = null
                    v.background = keyDrawable(normalBg, border, dp(8).toFloat())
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
            KeyAction.MODE_SYM1 -> {
                mode = if (baseLang == "fa") LayoutMode.SYM1_FA else LayoutMode.SYM1_EN
                renderKeys()
            }
            KeyAction.MODE_SYM2 -> {
                mode = LayoutMode.SYM2
                renderKeys()
            }
            KeyAction.MODE_ALPHA -> {
                mode = if (baseLang == "fa") LayoutMode.FA else LayoutMode.EN
                renderKeys()
            }
            else -> Unit
        }
    }

    private fun attachBackspaceTouch(view: View, normalBg: Int, border: Int) {
        val pressedBg = ContextCompat.getColor(context, R.color.vk_accent_soft)
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.background = keyDrawable(pressedBg, border, dp(8).toFloat())
                    listener?.onKeyHaptic()
                    listener?.onBackspace()
                    backspaceHeld = true
                    handler.removeCallbacks(backspaceRepeat)
                    handler.postDelayed(backspaceRepeat, 380L)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.background = keyDrawable(normalBg, border, dp(8).toFloat())
                    backspaceHeld = false
                    handler.removeCallbacks(backspaceRepeat)
                    true
                }
                else -> false
            }
        }
    }

    private fun attachSimplePressEffect(view: View, normalBg: Int, border: Int) {
        val pressedBg = ContextCompat.getColor(context, R.color.vk_accent_pressed)
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.background = keyDrawable(pressedBg, border, dp(8).toFloat())
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.background = keyDrawable(normalBg, border, dp(8).toFloat())
            }
            false
        }
    }

    private fun keyDrawable(fill: Int, stroke: Int, radius: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(fill)
            if (stroke != 0) setStroke(dp(1), stroke)
        }
    }

    private fun dp(v: Int): Int = (v * density).toInt()

    companion object {
        private val EMOJI_CATEGORIES = listOf(
            "😀" to listOf(
                "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣",
                "😊", "😇", "🙂", "😉", "😌", "😍", "🥰", "😘",
                "😋", "😜", "🤪", "🤨", "🧐", "🤓", "😎", "🥳",
                "😏", "😒", "😞", "😔", "😟", "😕", "🙁", "😢",
                "😭", "😤", "😠", "😡", "🤯", "😳", "🥺", "😱",
                "🤔", "🤭", "🤫", "🤐", "😴", "🤒", "🤕", "🤗"
            ),
            "❤️" to listOf(
                "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
                "💔", "❤️‍🔥", "💕", "💖", "💘", "👍", "👎", "👌",
                "✌️", "🤞", "🤟", "🤘", "👏", "🙌", "🙏", "🤝",
                "💪", "👋", "🫶", "👀", "🔥", "✨", "⭐", "💯"
            ),
            "🎉" to listOf(
                "🎉", "🎊", "🎈", "🎁", "🏆", "🥇", "🎯", "🎮",
                "🎵", "🎶", "🎙️", "🎧", "📱", "💻", "⌨️", "📷",
                "💡", "📌", "📎", "📝", "📚", "🔒", "🔑", "⚙️"
            ),
            "🌿" to listOf(
                "🌹", "🌷", "🌸", "🌺", "🌻", "🌼", "🌿", "🍀",
                "☀️", "🌙", "⭐", "🌈", "🌧️", "❄️", "☕", "🍵",
                "🍕", "🍔", "🍟", "🌮", "🍰", "🍩", "🍎", "🍉"
            ),
            "🚀" to listOf(
                "🚀", "✈️", "🚗", "🚕", "🚆", "🏠", "🏢", "🌍",
                "⏰", "📅", "✅", "❌", "⚠️", "❓", "❗", "💬",
                "🇮🇷", "🇺🇸", "🇬🇧", "🇩🇪", "🇫🇷", "🇹🇷", "🇦🇪", "🇷🇺"
            )
        )
    }
}