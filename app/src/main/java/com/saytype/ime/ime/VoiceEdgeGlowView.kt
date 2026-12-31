package com.saytype.ime.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.saytype.ime.R
import com.saytype.ime.ui.ThemePalette
import kotlin.math.cos
import kotlin.math.sin

class VoiceEdgeGlowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var active = false
    private var cancelMode = false
    private var targetLevel = 0f
    private var smoothLevel = 0f
    private var activeAlpha = 0f
    private var phase = 0f
    private var lastFrameNs = 0L

    private val density = resources.displayMetrics.density
    private var cornerRadius = 14f * density
    private val rect = RectF()

    private var accentColor = ContextCompat.getColor(context, R.color.vk_accent)
    private var glowColor = ContextCompat.getColor(context, R.color.vk_accent_glow)
    private var dangerColor = ContextCompat.getColor(context, R.color.vk_danger)

    private val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    fun applyTheme(palette: ThemePalette) {
        accentColor = palette.accent
        glowColor = palette.accentGlow
        dangerColor = palette.danger
        cornerRadius = palette.cardRadiusDp * density
        invalidate()
    }

    fun setListening(isListening: Boolean) {
        if (active == isListening) return
        active = isListening
        if (!isListening) {
            targetLevel = 0f
            cancelMode = false
        }
        lastFrameNs = System.nanoTime()
        postInvalidateOnAnimation()
    }

    fun setCancelMode(canceling: Boolean) {
        if (cancelMode != canceling) {
            cancelMode = canceling
            invalidate()
        }
    }

    fun setAudioLevel(level: Float) {
        targetLevel = level.coerceIn(0f, 1f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.nanoTime()
        val dt = if (lastFrameNs == 0L) 0.016f else ((now - lastFrameNs) / 1e9f).coerceIn(0.001f, 0.05f)
        lastFrameNs = now

        val targetAlpha = if (active) 1f else 0f
        activeAlpha += (targetAlpha - activeAlpha) * (dt * 7f).coerceAtMost(1f)
        smoothLevel += (targetLevel - smoothLevel) * (dt * 12f).coerceAtMost(1f)
        phase += dt * (2.2f + smoothLevel * 3.5f)

        if (activeAlpha < 0.01f && !active) {
            activeAlpha = 0f
            return
        }

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val c1 = if (cancelMode) dangerColor else accentColor
        val c2 = if (cancelMode) dangerColor else glowColor

        val shiftX = w * 0.35f * sin(phase)
        val shiftY = h * 0.4f * cos(phase * 0.7f)
        val shader = LinearGradient(
            shiftX,
            shiftY,
            w + shiftX,
            h - shiftY,
            intArrayOf(c1, c2, c1),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.MIRROR
        )

        val outerWidth = (5.5f + smoothLevel * 5f) * density
        outerPaint.shader = shader
        outerPaint.strokeWidth = outerWidth
        outerPaint.alpha = ((48 + smoothLevel * 75) * activeAlpha).toInt().coerceIn(0, 255)
        val outerInset = outerWidth * 0.5f
        rect.set(outerInset, outerInset, w - outerInset, h - outerInset)
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, outerPaint)

        val innerWidth = (1.6f + smoothLevel * 1.4f) * density
        innerPaint.shader = shader
        innerPaint.strokeWidth = innerWidth
        innerPaint.alpha = ((140 + smoothLevel * 115) * activeAlpha).toInt().coerceIn(0, 255)
        val innerInset = innerWidth * 0.5f + 0.5f * density
        rect.set(innerInset, innerInset, w - innerInset, h - innerInset)
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, innerPaint)

        postInvalidateOnAnimation()
    }
}