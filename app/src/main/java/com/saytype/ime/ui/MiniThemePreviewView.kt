package com.saytype.ime.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

class MiniThemePreviewView(
    context: Context,
    private val style: UiStyle
) : View(context) {

    private val palette = SayTypeTheme.palette(style)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val density = resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val outerR = 10f * density
        rect.set(0f, 0f, w, h)
        fillPaint.color = palette.bg
        canvas.drawRoundRect(rect, outerR, outerR, fillPaint)

        strokePaint.color = palette.border
        strokePaint.strokeWidth = 1f * density
        canvas.drawRoundRect(rect, outerR, outerR, strokePaint)

        val r = (palette.cardRadiusDp * 0.35f).coerceIn(2f, 8f) * density
        val pad = 7f * density

        when (style) {
            UiStyle.BENTO_DOCK -> {
                fillPaint.color = palette.surface
                rect.set(pad, pad, w * 0.56f, h * 0.62f)
                canvas.drawRoundRect(rect, r, r, fillPaint)
                rect.set(w * 0.60f, pad, w - pad, h * 0.62f)
                canvas.drawRoundRect(rect, r, r, fillPaint)

                strokePaint.strokeWidth = 2.2f * density
                strokePaint.color = palette.accent
                canvas.drawCircle(w * 0.72f, h * 0.35f, 7f * density, strokePaint)
                strokePaint.color = palette.accentGlow
                canvas.drawCircle(w * 0.87f, h * 0.35f, 7f * density, strokePaint)

                fillPaint.color = palette.surfaceElevated
                rect.set(w * 0.18f, h * 0.72f, w * 0.82f, h - pad)
                canvas.drawRoundRect(rect, 10f * density, 10f * density, fillPaint)
                fillPaint.color = palette.accent
                rect.set(w * 0.22f, h * 0.76f, w * 0.45f, h - pad - 3f * density)
                canvas.drawRoundRect(rect, 8f * density, 8f * density, fillPaint)
            }
            UiStyle.COCKPIT -> {
                fillPaint.color = palette.surfaceElevated
                rect.set(pad, pad, w - pad, pad + 11f * density)
                canvas.drawRoundRect(rect, 2f * density, 2f * density, fillPaint)

                fillPaint.color = palette.accent
                rect.set(pad + 3f * density, pad + 3f * density, pad + 26f * density, pad + 8f * density)
                canvas.drawRect(rect, fillPaint)

                fillPaint.color = palette.surface
                rect.set(pad, pad + 15f * density, pad + 12f * density, h - pad)
                canvas.drawRect(rect, fillPaint)

                rect.set(pad + 16f * density, pad + 15f * density, w - pad, h * 0.60f)
                canvas.drawRect(rect, fillPaint)
                rect.set(pad + 16f * density, h * 0.65f, w - pad, h - pad)
                canvas.drawRect(rect, fillPaint)
            }
            UiStyle.ATELIER -> {
                fillPaint.color = palette.surfaceElevated
                rect.set(pad, pad, w * 0.28f, h - pad)
                canvas.drawRoundRect(rect, r, r, fillPaint)

                fillPaint.color = palette.accent
                rect.set(pad + 4f * density, pad + 8f * density, w * 0.28f - 4f * density, pad + 16f * density)
                canvas.drawRoundRect(rect, 4f * density, 4f * density, fillPaint)

                fillPaint.color = palette.surface
                rect.set(w * 0.32f, pad, w - pad, h * 0.54f)
                canvas.drawRoundRect(rect, r, r, fillPaint)
                rect.set(w * 0.32f, h * 0.60f, w - pad, h - pad)
                canvas.drawRoundRect(rect, r, r, fillPaint)
            }
            UiStyle.ORIGINAL -> {
                fillPaint.color = palette.surface
                rect.set(pad, pad, w * 0.26f, h - pad)
                canvas.drawRoundRect(rect, r, r, fillPaint)

                fillPaint.color = palette.accent
                rect.set(pad + 4f * density, pad + 6f * density, w * 0.26f - 4f * density, pad + 14f * density)
                canvas.drawRoundRect(rect, 4f * density, 4f * density, fillPaint)

                fillPaint.color = palette.surfaceElevated
                rect.set(w * 0.31f, pad, w - pad, pad + 12f * density)
                canvas.drawRoundRect(rect, r, r, fillPaint)

                fillPaint.color = palette.surface
                rect.set(w * 0.31f, pad + 16f * density, w * 0.64f, h - pad)
                canvas.drawRoundRect(rect, r, r, fillPaint)
                rect.set(w * 0.68f, pad + 16f * density, w - pad, h - pad)
                canvas.drawRoundRect(rect, r, r, fillPaint)
            }
        }
    }
}