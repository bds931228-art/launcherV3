package com.chery.eq7.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import com.chery.eq7.launcher.model.AppTheme
import com.chery.eq7.launcher.model.DriveMode
import com.chery.eq7.launcher.model.DriveModeTheme
import com.chery.eq7.launcher.model.GaugeStyle
import com.chery.eq7.launcher.model.UiScale
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class GaugeView(context: Context) : View(context) {

    enum class Kind { SPEED, PEDAL, CHARGE, COMPASS, CLOCK }

    var kind: Kind = Kind.SPEED
    var gaugeStyle: GaugeStyle = GaugeStyle.DIGITAL
    var driveMode: DriveMode = DriveMode.NORMAL
    var appTheme: AppTheme = AppTheme.NIGHT
    var uiScale: UiScale = UiScale.NORMAL

    // Strictly nullable: null means NO REAL DATA (displays "--")
    var value: Float? = null
    var subtitle: String = ""
    var alertThreshold: Float = 120f
    var alertActive: Boolean = false
    var alertPillText: String? = null
    var regenActive: Boolean = false
    var regenLabel: String = "REGEN"
    var noDataLabel: String = "NO SIGNAL"
    var unitLabel: String = ""
    var maxValue: Float = 180f
    var tickCount: Int = 180

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val needlePath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val size = min(w, h)
        if (size < 60f) return

        val cx = w / 2f
        val cy = h / 2f
        val r = size * 0.45f
        val pal = DriveModeTheme.palette(appTheme, driveMode)

        val baseColor = when {
            alertActive -> pal.alertRed
            kind == Kind.CLOCK -> pal.modeAccent
            kind == Kind.CHARGE -> DriveModeTheme.chargeColor(value)
            kind == Kind.PEDAL && regenActive -> pal.regenGreen
            value == null -> if (appTheme == AppTheme.NIGHT) Color.parseColor("#42546A") else Color.parseColor("#92A3B8")
            else -> pal.modeAccent
        }

        // 1. Sphere dark glass interior
        val sphereShader = RadialGradient(
            cx - r * 0.18f,
            cy - r * 0.25f,
            r * 1.15f,
            if (appTheme == AppTheme.NIGHT)
                intArrayOf(Color.parseColor("#182538"), Color.parseColor("#0B111A"), Color.parseColor("#04070B"))
            else
                intArrayOf(Color.parseColor("#FFFFFF"), Color.parseColor("#E9EFF7"), Color.parseColor("#CFD9E6")),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        paint.style = Paint.Style.FILL
        paint.shader = sphereShader
        canvas.drawCircle(cx, cy, r * 0.96f, paint)
        paint.shader = null

        // 2. Subtle specular curved glass sheen on upper hemisphere
        val sheenShader = LinearGradient(
            cx, cy - r * 0.92f, cx, cy,
            intArrayOf(Color.argb(if (appTheme == AppTheme.NIGHT) 40 else 110, 255, 255, 255), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        paint.shader = sheenShader
        rect.set(cx - r * 0.80f, cy - r * 0.90f, cx + r * 0.80f, cy - r * 0.05f)
        canvas.drawOval(rect, paint)
        paint.shader = null

        // 3. Outer glowing orbital glass halo ring
        drawGlowRing(
            canvas, cx, cy, r * 0.96f, baseColor,
            if (value != null || alertActive || kind == Kind.CLOCK) 1f else 0.45f
        )

        // 4. Frosted inner orbital cavity ring
        val innerR = r * 0.50f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.015f
        paint.color = Color.argb(95, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
        canvas.drawCircle(cx, cy, innerR, paint)

        // 5. Mode-specific scale / arcs / needle
        when {
            kind == Kind.COMPASS ->
                drawCompassRing(canvas, cx, cy, r, pal.textPrimary, pal.textSecondary, baseColor)
            kind == Kind.CLOCK ->
                drawClockRing(canvas, cx, cy, r, innerR, baseColor, pal.textPrimary, pal.textSecondary)
            gaugeStyle == GaugeStyle.DIGITAL ->
                drawDigitalScaleAndNeedle(canvas, cx, cy, r, innerR, baseColor, pal.textPrimary, pal.textSecondary, pal.regenGreen, pal.amber, pal.alertRed)
            else ->
                drawNumericArc(canvas, cx, cy, r, baseColor)
        }

        // 6. Center crisp typography (auto-clamped to inner ring for every UiScale)
        drawCenterText(canvas, cx, cy, r, pal.textPrimary, pal.textSecondary, pal.alertRed)
    }

    private fun drawGlowRing(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, intensity: Float) {
        val red = Color.red(color)
        val green = Color.green(color)
        val blue = Color.blue(color)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND

        paint.strokeWidth = radius * 0.09f
        paint.color = Color.argb((34 * intensity).toInt(), red, green, blue)
        canvas.drawCircle(cx, cy, radius, paint)

        paint.strokeWidth = radius * 0.048f
        paint.color = Color.argb((85 * intensity).toInt(), red, green, blue)
        canvas.drawCircle(cx, cy, radius, paint)

        paint.strokeWidth = radius * 0.022f
        paint.color = Color.argb((240 * intensity).toInt(), red, green, blue)
        canvas.drawCircle(cx, cy, radius, paint)
    }

    private fun drawNumericArc(canvas: Canvas, cx: Float, cy: Float, r: Float, accent: Int) {
        val startDeg = if (kind == Kind.PEDAL) 150f else 140f
        val sweepDeg = if (kind == Kind.PEDAL) 240f else 260f
        val arcR = r * 0.80f
        rect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = r * 0.055f
        paint.color = Color.argb(if (appTheme == AppTheme.NIGHT) 45 else 35, 160, 180, 205)
        canvas.drawArc(rect, startDeg, sweepDeg, false, paint)

        val v = value ?: return
        val frac = (v / maxValue).coerceIn(0f, 1f)
        paint.color = accent
        canvas.drawArc(rect, startDeg, sweepDeg * frac, false, paint)
    }

    private fun drawClockRing(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        innerR: Float,
        accent: Int,
        textPrimary: Int,
        textSecondary: Int
    ) {
        val cal = Calendar.getInstance()
        val sec = cal.get(Calendar.SECOND)
        val min = cal.get(Calendar.MINUTE) + sec / 60f
        val hour = (cal.get(Calendar.HOUR) % 12) + min / 60f

        val secRad = Math.toRadians((sec * 6f - 90f).toDouble())
        val minRad = Math.toRadians((min * 6f - 90f).toDouble())
        val hourRad = Math.toRadians((hour * 30f - 90f).toDouble())

        if (gaugeStyle == GaugeStyle.NUMERIC) {
            val arcR = r * 0.80f
            rect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)

            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = r * 0.055f
            paint.color = Color.argb(if (appTheme == AppTheme.NIGHT) 45 else 35, 160, 180, 205)
            canvas.drawCircle(cx, cy, arcR, paint)

            paint.color = accent
            canvas.drawArc(rect, -90f, 360f * (sec / 60f), false, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            canvas.drawCircle(
                cx + (arcR * cos(secRad)).toFloat(),
                cy + (arcR * sin(secRad)).toFloat(),
                r * 0.025f,
                paint
            )
            return
        }

        val outerR = r * 0.87f
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 60) {
            val rad = Math.toRadians((i * 6 - 90).toDouble())
            val isHour = i % 5 == 0
            val len = if (isHour) r * 0.09f else r * 0.032f
            paint.strokeWidth = if (isHour) r * 0.016f else r * 0.008f
            paint.color = if (isHour) {
                textPrimary
            } else {
                Color.argb(
                    if (appTheme == AppTheme.NIGHT) 125 else 110,
                    Color.red(textSecondary),
                    Color.green(textSecondary),
                    Color.blue(textSecondary)
                )
            }
            canvas.drawLine(
                cx + (outerR * cos(rad)).toFloat(),
                cy + (outerR * sin(rad)).toFloat(),
                cx + ((outerR - len) * cos(rad)).toFloat(),
                cy + ((outerR - len) * sin(rad)).toFloat(),
                paint
            )
        }

        // Orbital hour & minute markers kept strictly outside innerR so HH:mm stays crisp
        val markerStart = innerR * 1.04f
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = r * 0.026f
        paint.color = Color.argb(210, Color.red(textPrimary), Color.green(textPrimary), Color.blue(textPrimary))
        canvas.drawLine(
            cx + (markerStart * cos(hourRad)).toFloat(),
            cy + (markerStart * sin(hourRad)).toFloat(),
            cx + (r * 0.72f * cos(hourRad)).toFloat(),
            cy + (r * 0.72f * sin(hourRad)).toFloat(),
            paint
        )

        paint.strokeWidth = r * 0.018f
        paint.color = accent
        canvas.drawLine(
            cx + (markerStart * cos(minRad)).toFloat(),
            cy + (markerStart * sin(minRad)).toFloat(),
            cx + (outerR * 0.94f * cos(minRad)).toFloat(),
            cy + (outerR * 0.94f * sin(minRad)).toFloat(),
            paint
        )

        // Glowing seconds dot orbiting the bezel
        paint.style = Paint.Style.FILL
        paint.color = DriveModeTheme.ALERT_RED
        canvas.drawCircle(
            cx + (outerR * 0.97f * cos(secRad)).toFloat(),
            cy + (outerR * 0.97f * sin(secRad)).toFloat(),
            r * 0.024f,
            paint
        )

        // Cardinal clock numbers drawn on top for readability
        val labels = listOf(0 to "12", 90 to "3", 180 to "6", 270 to "9")
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = (r * 0.105f * uiScale.gaugeTextScale).coerceAtMost(r * 0.132f)
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.color = textPrimary
        for ((deg, lbl) in labels) {
            val rad = Math.toRadians((deg - 90).toDouble())
            canvas.drawText(
                lbl,
                cx + (r * 0.67f * cos(rad)).toFloat(),
                cy + (r * 0.67f * sin(rad)).toFloat() + r * 0.038f,
                paint
            )
        }
    }

    private fun drawDigitalScaleAndNeedle(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        innerR: Float,
        accent: Int,
        textPrimary: Int,
        textSecondary: Int,
        regenColor: Int,
        amberColor: Int,
        redColor: Int
    ) {
        val gt = uiScale.gaugeTextScale
        val startDeg = if (kind == Kind.PEDAL) 155f else 140f
        val sweepDeg = if (kind == Kind.PEDAL) 230f else 260f
        val outerTickR = r * 0.88f

        if (kind == Kind.CHARGE) {
            val zoneR = r * 0.81f
            rect.set(cx - zoneR, cy - zoneR, cx + zoneR, cy + zoneR)
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.BUTT
            paint.strokeWidth = r * 0.025f
            paint.color = redColor
            canvas.drawArc(rect, startDeg, sweepDeg * 0.20f, false, paint)
            paint.color = amberColor
            canvas.drawArc(rect, startDeg + sweepDeg * 0.20f, sweepDeg * 0.20f, false, paint)
            paint.color = regenColor
            canvas.drawArc(rect, startDeg + sweepDeg * 0.40f, sweepDeg * 0.60f, false, paint)
        }

        if (kind == Kind.PEDAL) {
            val regenR = r * 0.83f
            rect.set(cx - regenR, cy - regenR, cx + regenR, cy + regenR)
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = r * 0.036f
            paint.color = regenColor
            canvas.drawArc(rect, 118f, 32f, false, paint)

            paint.style = Paint.Style.FILL
            paint.textSize = (r * 0.068f * gt).coerceAtMost(r * 0.088f)
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.DEFAULT_BOLD
            val ra = Math.toRadians(134.0)
            canvas.drawText(
                regenLabel,
                cx + (r * 0.68f * cos(ra)).toFloat(),
                cy + (r * 0.68f * sin(ra)).toFloat(),
                paint
            )
        }

        val steps = when (kind) {
            Kind.SPEED -> 180
            Kind.PEDAL -> 50
            Kind.CHARGE -> 50
            Kind.COMPASS -> 36
            Kind.CLOCK -> 60
        }
        val majorEvery = when (kind) {
            Kind.SPEED -> 20
            Kind.PEDAL -> 10
            Kind.CHARGE -> 10
            Kind.COMPASS -> 9
            Kind.CLOCK -> 5
        }
        val midEvery = when (kind) {
            Kind.SPEED -> 10
            else -> 5
        }

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        for (i in 0..steps) {
            val deg = startDeg + (sweepDeg * (i.toFloat() / steps))
            val rad = Math.toRadians(deg.toDouble())
            val isMajor = i % majorEvery == 0
            val isMid = i % midEvery == 0
            val isThreshold = (kind == Kind.SPEED && i == alertThreshold.toInt())

            val len = when {
                isThreshold -> r * 0.11f
                isMajor -> r * 0.095f
                isMid -> r * 0.062f
                kind == Kind.SPEED && i % 5 == 0 -> r * 0.048f
                else -> r * 0.032f
            }
            paint.strokeWidth = when {
                isThreshold -> r * 0.022f
                isMajor -> r * 0.015f
                else -> r * 0.008f
            }
            paint.color = when {
                isThreshold -> redColor
                kind == Kind.SPEED && i > alertThreshold.toInt() -> Color.argb(210, 255, 55, 75)
                isMajor -> textPrimary
                else -> Color.argb(if (appTheme == AppTheme.NIGHT) 125 else 110, Color.red(textSecondary), Color.green(textSecondary), Color.blue(textSecondary))
            }
            val x1 = cx + (outerTickR * cos(rad)).toFloat()
            val y1 = cy + (outerTickR * sin(rad)).toFloat()
            val x2 = cx + ((outerTickR - len) * cos(rad)).toFloat()
            val y2 = cy + ((outerTickR - len) * sin(rad)).toFloat()
            canvas.drawLine(x1, y1, x2, y2, paint)

            if (isMajor) {
                val labelVal = when (kind) {
                    Kind.SPEED -> i.toString()
                    else -> ((i.toFloat() / steps) * 100f).toInt().toString()
                }
                val labelR = r * 0.68f
                val tx = cx + (labelR * cos(rad)).toFloat()
                val ty = cy + (labelR * sin(rad)).toFloat() + r * 0.035f
                paint.style = Paint.Style.FILL
                paint.textSize = (r * 0.095f * gt).coerceAtMost(r * 0.122f)
                paint.textAlign = Paint.Align.CENTER
                paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                paint.color = textPrimary
                canvas.drawText(labelVal, tx, ty, paint)
                paint.style = Paint.Style.STROKE
            }
        }

        val v = value ?: return
        val clamped = v.coerceIn(0f, maxValue)
        val needleDeg = startDeg + sweepDeg * (clamped / maxValue)
        val rad = Math.toRadians(needleDeg.toDouble())
        val perp = rad + Math.PI / 2.0

        val nStart = innerR * 0.99f
        val nEnd = outerTickR * 0.98f
        val baseHalf = r * 0.025f
        val tipX = cx + (nEnd * cos(rad)).toFloat()
        val tipY = cy + (nEnd * sin(rad)).toFloat()

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.06f
        paint.color = Color.argb(90, Color.red(accent), Color.green(accent), Color.blue(accent))
        canvas.drawLine(
            cx + (nStart * cos(rad)).toFloat(),
            cy + (nStart * sin(rad)).toFloat(),
            tipX, tipY, paint
        )

        needlePath.reset()
        needlePath.moveTo(
            cx + (nStart * cos(rad) + baseHalf * cos(perp)).toFloat(),
            cy + (nStart * sin(rad) + baseHalf * sin(perp)).toFloat()
        )
        needlePath.lineTo(tipX, tipY)
        needlePath.lineTo(
            cx + (nStart * cos(rad) - baseHalf * cos(perp)).toFloat(),
            cy + (nStart * sin(rad) - baseHalf * sin(perp)).toFloat()
        )
        needlePath.close()
        paint.style = Paint.Style.FILL
        paint.color = accent
        canvas.drawPath(needlePath, paint)

        paint.color = Color.WHITE
        canvas.drawCircle(tipX, tipY, r * 0.018f, paint)
    }

    private fun drawCompassRing(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        textPrimary: Int,
        textSecondary: Int,
        accent: Int
    ) {
        val outerR = r * 0.87f
        val cardinals = listOf(0 to "N", 90 to "E", 180 to "S", 270 to "W")
        for (deg in 0 until 360 step 10) {
            val rad = Math.toRadians((deg - 90).toDouble())
            val len = if (deg % 90 == 0) r * 0.09f else if (deg % 30 == 0) r * 0.06f else r * 0.03f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (deg % 90 == 0) r * 0.018f else r * 0.008f
            paint.color = if (deg == 0) DriveModeTheme.ALERT_RED else textSecondary
            canvas.drawLine(
                cx + (outerR * cos(rad)).toFloat(),
                cy + (outerR * sin(rad)).toFloat(),
                cx + ((outerR - len) * cos(rad)).toFloat(),
                cy + ((outerR - len) * sin(rad)).toFloat(),
                paint
            )
        }
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = (r * 0.11f * uiScale.gaugeTextScale).coerceAtMost(r * 0.138f)
        paint.typeface = Typeface.DEFAULT_BOLD
        for ((deg, lbl) in cardinals) {
            val rad = Math.toRadians((deg - 90).toDouble())
            paint.color = if (deg == 0) DriveModeTheme.ALERT_RED else textPrimary
            canvas.drawText(
                lbl,
                cx + (r * 0.67f * cos(rad)).toFloat(),
                cy + (r * 0.67f * sin(rad)).toFloat() + r * 0.04f,
                paint
            )
        }
        val heading = value ?: return
        val hRad = Math.toRadians((heading - 90f).toDouble())
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.035f
        paint.color = accent
        canvas.drawLine(
            cx + (r * 0.50f * cos(hRad)).toFloat(),
            cy + (r * 0.50f * sin(hRad)).toFloat(),
            cx + (outerR * 0.96f * cos(hRad)).toFloat(),
            cy + (outerR * 0.96f * sin(hRad)).toFloat(),
            paint
        )
    }

    private fun drawCenterText(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        textPrimary: Int,
        textSecondary: Int,
        alertRed: Int
    ) {
        val gt = uiScale.gaugeTextScale
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER

        val v = value
        val displayVal = when {
            kind == Kind.CLOCK -> noDataLabel.ifBlank { "--:--" }
            v == null -> "--"
            kind == Kind.SPEED -> v.toInt().toString()
            kind == Kind.COMPASS -> "${v.toInt()}°"
            else -> "${v.toInt()}%"
        }
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val baseValSize = if (gaugeStyle == GaugeStyle.NUMERIC) r * 0.36f else r * 0.30f
        var valSize = (baseValSize * gt).coerceAtMost(r * 0.42f)
        paint.textSize = valSize
        val maxValWidth = r * 0.84f
        val measuredVal = paint.measureText(displayVal)
        if (measuredVal > maxValWidth && measuredVal > 0f) {
            valSize *= (maxValWidth / measuredVal)
            paint.textSize = valSize
        }
        paint.color = textPrimary
        canvas.drawText(displayVal, cx, cy + r * 0.05f, paint)

        val sub = when {
            kind == Kind.CLOCK -> subtitle
            v == null -> noDataLabel
            else -> subtitle.ifEmpty { unitLabel }
        }
        paint.typeface = Typeface.DEFAULT
        var subSize = (r * 0.095f * gt).coerceAtMost(r * 0.125f)
        paint.textSize = subSize
        val maxSubWidth = r * 0.80f
        val measuredSub = paint.measureText(sub)
        if (measuredSub > maxSubWidth && measuredSub > 0f) {
            subSize *= (maxSubWidth / measuredSub)
            paint.textSize = subSize
        }
        paint.color = textSecondary
        canvas.drawText(sub, cx, cy + r * 0.22f, paint)

        val pill = alertPillText
        if (alertActive && !pill.isNullOrBlank()) {
            paint.typeface = Typeface.DEFAULT_BOLD
            val padX = r * 0.055f
            val maxPillWidth = r * 0.88f
            var pillSize = (r * 0.075f * gt).coerceAtMost(r * 0.098f)
            paint.textSize = pillSize
            var tw = paint.measureText(pill)
            if (tw + padX * 2f > maxPillWidth && tw > 0f) {
                pillSize *= ((maxPillWidth - padX * 2f) / tw).coerceAtLeast(0.6f)
                paint.textSize = pillSize
                tw = paint.measureText(pill)
            }
            val ph = (r * 0.12f * gt).coerceAtMost(r * 0.155f)
            val py = cy + r * 0.35f
            rect.set(cx - tw / 2f - padX, py - ph / 2f, cx + tw / 2f + padX, py + ph / 2f)
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(46, 255, 42, 66)
            canvas.drawRoundRect(rect, ph / 2f, ph / 2f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * 0.010f
            paint.color = alertRed
            canvas.drawRoundRect(rect, ph / 2f, ph / 2f, paint)
            paint.style = Paint.Style.FILL
            paint.color = alertRed
            canvas.drawText(pill, cx, py + pillSize * 0.36f, paint)
        }
    }
}
