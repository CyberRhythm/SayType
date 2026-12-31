package com.saytype.ime.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.DrawableCompat
import com.saytype.ime.R
import com.saytype.ime.ui.ThemePalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class MicPulseButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var listening = false
    private var loading = false
    private var pressedState = false
    private var targetLevel = 0f
    private var smoothLevel = 0f
    private var expandFactor = 0f
    private var cancelProgress = 0f
    private var phase = 0f
    private var lastFrameNs = 0L

    private val density = resources.displayMetrics.density
    private var accentColor = ContextCompat.getColor(context, R.color.vk_accent)
    private var accentPressedColor = ContextCompat.getColor(context, R.color.vk_accent_pressed)
    private var glowColor = ContextCompat.getColor(context, R.color.vk_accent_glow)
    private var onAccentColor = ContextCompat.getColor(context, R.color.vk_on_accent)
    private var dangerColor = ContextCompat.getColor(context, R.color.vk_danger)

    private val micDrawable = ContextCompat.getDrawable(context, R.drawable.ic_mic_key)?.mutate()
    private val stopDrawable = ContextCompat.getDrawable(context, R.drawable.ic_stop_key)?.mutate()

    private val blobPaintOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = glowColor
        style = Paint.Style.FILL
    }
    private val blobPaintInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accentColor
        style = Paint.Style.FILL
    }
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accentColor
        style = Paint.Style.FILL
    }
    private val spinnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = onAccentColor
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
        strokeCap = Paint.Cap.ROUND
    }

    private val blobPath = Path()

    init {
        isClickable = true
        isFocusable = true
    }

    fun applyTheme(palette: ThemePalette) {
        accentColor = palette.accent
        accentPressedColor = palette.accentPressed
        glowColor = palette.accentGlow
        onAccentColor = palette.onAccent
        dangerColor = palette.danger

        spinnerPaint.color = onAccentColor
        micDrawable?.let { DrawableCompat.setTint(it, onAccentColor) }
        stopDrawable?.let { DrawableCompat.setTint(it, onAccentColor) }
        invalidate()
    }

    fun setListening(isListening: Boolean) {
        if (listening == isListening) return
        listening = isListening
        if (!isListening) {
            targetLevel = 0f
            cancelProgress = 0f
        }
        lastFrameNs = System.nanoTime()
        postInvalidateOnAnimation()
    }

    fun setLoading(isLoading: Boolean) {
        if (loading == isLoading) return
        loading = isLoading
        lastFrameNs = System.nanoTime()
        postInvalidateOnAnimation()
    }

    fun setAudioLevel(level: Float) {
        targetLevel = level.coerceIn(0f, 1f)
    }

    fun setCancelProgress(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        if (cancelProgress != clamped) {
            cancelProgress = clamped
            invalidate()
        }
    }

    fun setPressedVisual(pressed: Boolean) {
        if (pressedState != pressed) {
            pressedState = pressed
            invalidate()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedState = true
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pressedState = false
                invalidate()
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.nanoTime()
        val dt = if (lastFrameNs == 0L) 0.016f else ((now - lastFrameNs) / 1e9f).coerceIn(0.001f, 0.05f)
        lastFrameNs = now

        val targetExpand = if (listening) 1f else 0f
        expandFactor += (targetExpand - expandFactor) * (dt * 9f).coerceAtMost(1f)
        smoothLevel += (targetLevel - smoothLevel) * (dt * 14f).coerceAtMost(1f)
        phase += dt * (2.6f + smoothLevel * 4.2f)

        val cx = width * 0.5f - (cancelProgress * 12f * density)
        val cy = height * 0.5f
        val maxR = min(width * 0.5f, cy)
        val baseRadius = (33f * density).coerceAtMost(maxR * 0.66f)
        val scale = if (pressedState) 0.93f else 1f
        val btnRadius = baseRadius * scale

        val activeAccent = if (cancelProgress > 0.01f) {
            ColorUtils.blendARGB(accentColor, dangerColor, cancelProgress)
        } else {
            accentColor
        }
        val activePressed = if (cancelProgress > 0.01f) {
            ColorUtils.blendARGB(accentPressedColor, dangerColor, cancelProgress)
        } else {
            accentPressedColor
        }
        val activeGlow = if (cancelProgress > 0.01f) {
            ColorUtils.blendARGB(glowColor, dangerColor, cancelProgress)
        } else {
            glowColor
        }

        if (expandFactor > 0.01f) {
            val maxWaveGain = (maxR - baseRadius).coerceAtLeast(10f * density)
            val outerR = baseRadius + (4f * density + maxWaveGain * (0.28f + smoothLevel * 0.70f)) * expandFactor
            val innerR = baseRadius + (2f * density + maxWaveGain * (0.16f + smoothLevel * 0.45f)) * expandFactor

            blobPaintOuter.color = activeGlow
            blobPaintOuter.alpha = ((42 + smoothLevel * 48) * expandFactor).toInt().coerceIn(0, 255)
            drawOrganicBlob(canvas, cx, cy, outerR, (2.2f + smoothLevel * 3.8f) * density, phase, blobPaintOuter)

            blobPaintInner.color = activeAccent
            blobPaintInner.alpha = ((65 + smoothLevel * 60) * expandFactor).toInt().coerceIn(0, 255)
            drawOrganicBlob(canvas, cx, cy, innerR, (1.6f + smoothLevel * 2.6f) * density, -phase * 1.25f + 1.1f, blobPaintInner)
        }

        circlePaint.color = if (pressedState) activePressed else activeAccent
        canvas.drawCircle(cx, cy, btnRadius, circlePaint)

        if (loading) {
            val arcR = btnRadius * 0.42f
            val startDeg = (phase * 140f) % 360f
            canvas.drawArc(
                cx - arcR, cy - arcR, cx + arcR, cy + arcR,
                startDeg, 250f, false, spinnerPaint
            )
        } else {
            val icon = if (listening) stopDrawable else micDrawable
            icon?.let {
                val half = (14f * density * scale).toInt()
                it.setBounds(
                    (cx - half).toInt(),
                    (cy - half).toInt(),
                    (cx + half).toInt(),
                    (cy + half).toInt()
                )
                it.draw(canvas)
            }
        }

        if (listening || loading || expandFactor > 0.01f) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawOrganicBlob(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        wobble: Float,
        angleOffset: Float,
        paint: Paint
    ) {
        blobPath.reset()
        val steps = 36
        for (i in 0..steps) {
            val theta = (i.toFloat() / steps) * (2.0 * PI).toFloat()
            val wave = sin(theta * 3f + angleOffset) * 0.55f +
                cos(theta * 4f - angleOffset * 1.3f) * 0.45f
            val r = radius + wobble * wave
            val x = cx + r * cos(theta)
            val y = cy + r * sin(theta)
            if (i == 0) blobPath.moveTo(x, y) else blobPath.lineTo(x, y)
        }
        blobPath.close()
        canvas.drawPath(blobPath, paint)
    }
}