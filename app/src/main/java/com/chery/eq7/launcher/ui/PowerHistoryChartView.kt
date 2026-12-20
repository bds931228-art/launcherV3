package com.chery.eq7.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import com.chery.eq7.launcher.model.AppTheme
import com.chery.eq7.launcher.model.DriveMode
import com.chery.eq7.launcher.model.DriveModeTheme
import kotlin.math.abs
import kotlin.math.max

/**
 * Renders live rolling kW power history (positive = discharge, negative = regen).
 * Displays a neutral placeholder when no real power samples exist.
 */
class PowerHistoryChartView(context: Context) : View(context) {
    var samples: List<Float> = emptyList()
    var appTheme: AppTheme = AppTheme.NIGHT
    var driveMode: DriveMode = DriveMode.NORMAL
    var emptyLabel: String = "NO POWER DATA"

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val segPath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 40f || h < 40f) return

        val pal = DriveModeTheme.palette(appTheme, driveMode)
        rect.set(2f, 2f, w - 2f, h - 2f)
        paint.style = Paint.Style.FILL
        paint.color = pal.cardBg
        canvas.drawRoundRect(rect, 18f, 18f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = pal.cardBorder
        canvas.drawRoundRect(rect, 18f, 18f, paint)

        val padX = 20f
        val padY = 24f
        val midY = h / 2f
        paint.strokeWidth = 1.5f
        paint.color = Color.argb(95, Color.red(pal.textSecondary), Color.green(pal.textSecondary), Color.blue(pal.textSecondary))
        canvas.drawLine(padX, midY, w - padX, midY, paint)

        if (samples.size < 2) {
            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 20f
            paint.typeface = Typeface.DEFAULT_BOLD
            paint.color = pal.textSecondary
            canvas.drawText(emptyLabel, w / 2f, midY + 7f, paint)
            return
        }

        val maxAbs = max(20f, samples.maxOf { abs(it) } * 1.15f)
        val usableW = w - padX * 2f
        val halfH = (h / 2f) - padY
        val stepX = usableW / (samples.size - 1).coerceAtLeast(1)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND

        // Draw smooth color-coded segments (discharge = modeAccent, regen = regenGreen)
        for (i in 0 until samples.size - 1) {
            val k0 = samples[i]
            val k1 = samples[i + 1]
            val x0 = padX + i * stepX
            val x1 = padX + (i + 1) * stepX
            val y0 = midY - ((k0 / maxAbs) * halfH)
            val y1 = midY - ((k1 / maxAbs) * halfH)

            if ((k0 >= 0f && k1 >= 0f) || (k0 <= 0f && k1 <= 0f)) {
                paint.color = if ((k0 + k1) >= 0f) pal.modeAccent else pal.regenGreen
                canvas.drawLine(x0, y0, x1, y1, paint)
            } else {
                // Zero-crossing split for crisp color transition
                val frac = (0f - k0) / (k1 - k0)
                val xCross = x0 + frac * (x1 - x0)
                paint.color = if (k0 >= 0f) pal.modeAccent else pal.regenGreen
                canvas.drawLine(x0, y0, xCross, midY, paint)
                paint.color = if (k1 >= 0f) pal.modeAccent else pal.regenGreen
                canvas.drawLine(xCross, midY, x1, y1, paint)
            }
        }

        // Subtle fill under curve relative to zero line
        segPath.reset()
        paint.style = Paint.Style.FILL
        for (i in 0 until samples.size - 1) {
            val k0 = samples[i]
            val k1 = samples[i + 1]
            val x0 = padX + i * stepX
            val x1 = padX + (i + 1) * stepX
            val y0 = midY - ((k0 / maxAbs) * halfH)
            val y1 = midY - ((k1 / maxAbs) * halfH)
            val c = if ((k0 + k1) >= 0f) pal.modeAccent else pal.regenGreen
            paint.color = Color.argb(38, Color.red(c), Color.green(c), Color.blue(c))
            segPath.reset()
            segPath.moveTo(x0, midY)
            segPath.lineTo(x0, y0)
            segPath.lineTo(x1, y1)
            segPath.lineTo(x1, midY)
            segPath.close()
            canvas.drawPath(segPath, paint)
        }

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 16f
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.color = pal.textSecondary
        canvas.drawText("+${maxAbs.toInt()} kW", padX, padY + 2f, paint)
        canvas.drawText("-${maxAbs.toInt()} kW", padX, h - 8f, paint)
    }
}
