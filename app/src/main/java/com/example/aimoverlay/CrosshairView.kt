package com.example.aimoverlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import kotlin.math.max

/** Shared renderer for the editor preview and the game overlay. */
class CrosshairView(context: Context, private val previewMode: Boolean = false) : View(context) {
    var config: CrosshairConfig = CrosshairConfig()
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (previewMode) drawPreviewBackground(canvas)
        drawReticle(canvas)
    }

    private fun drawPreviewBackground(canvas: Canvas) {
        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                Color.rgb(24, 34, 43), Color.rgb(13, 19, 27), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), background)
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(30, 170, 195, 210)
            strokeWidth = density
        }
        val step = 28f * density
        var x = 0f
        while (x < width) {
            canvas.drawLine(x, 0f, x, height.toFloat(), grid)
            x += step
        }
        var y = 0f
        while (y < height) {
            canvas.drawLine(0f, y, width.toFloat(), y, grid)
            y += step
        }
        val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(55, 130, 247, 166)
            strokeWidth = density
        }
        canvas.drawLine(width / 2f, 0f, width / 2f, height.toFloat(), guide)
        canvas.drawLine(0f, height / 2f, width.toFloat(), height / 2f, guide)
    }

    private fun drawReticle(canvas: Canvas) {
        val previewOffsetX = if (previewMode) config.offsetXDp * density else 0f
        val previewOffsetY = if (previewMode) config.offsetYDp * density else 0f
        val cx = width / 2f + previewOffsetX
        val cy = height / 2f + previewOffsetY
        val length = config.sizeDp * density
        val gap = config.gapDp * density
        val stroke = max(1f, config.thicknessDp * density)
        val alpha = (config.opacity * 2.55f).toInt().coerceIn(0, 255)

        fun drawSegments(color: Int, strokeWidth: Float) {
            paint.shader = null
            paint.color = color
            paint.alpha = alpha
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = strokeWidth
            paint.strokeCap = Paint.Cap.ROUND
            if (!config.dotOnly) {
                canvas.drawLine(cx - gap - length, cy, cx - gap, cy, paint)
                canvas.drawLine(cx + gap, cy, cx + gap + length, cy, paint)
                canvas.drawLine(cx, cy - gap - length, cx, cy - gap, paint)
                canvas.drawLine(cx, cy + gap, cx, cy + gap + length, paint)
            }
            if (config.circle) {
                canvas.drawCircle(cx, cy, max(4f * density, length * 0.78f), paint)
            }
        }

        if (config.outline) drawSegments(Color.BLACK, stroke + 2.4f * density)
        drawSegments(config.color, stroke)

        if (config.centerDot || config.dotOnly) {
            paint.shader = null
            paint.style = Paint.Style.FILL
            paint.color = if (config.outline) Color.BLACK else config.color
            paint.alpha = alpha
            canvas.drawCircle(cx, cy, max(stroke * 0.95f, 2.1f * density), paint)
            if (config.outline) {
                paint.color = config.color
                paint.alpha = alpha
                canvas.drawCircle(cx, cy, max(stroke * 0.55f, 1.25f * density), paint)
            }
        }
    }
}
