package com.chery.eq7.launcher.model

import android.graphics.Color

data class Palette(
    val bg: Int,
    val panelBg: Int,
    val cardBg: Int,
    val cardBorder: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val modeAccent: Int,
    val alertRed: Int,
    val regenGreen: Int,
    val amber: Int
)

object DriveModeTheme {
    val ALERT_RED: Int = Color.parseColor("#FF2A42")
    val REGEN_GREEN: Int = Color.parseColor("#00E676")
    val AMBER: Int = Color.parseColor("#FFB300")

    fun accentFor(mode: DriveMode): Int = when (mode) {
        DriveMode.ECO -> Color.parseColor("#00E676")
        DriveMode.NORMAL -> Color.parseColor("#00D4FF")
        DriveMode.SPORT -> Color.parseColor("#FF4522")
        DriveMode.ONE_PEDAL -> Color.parseColor("#B36BFF")
    }

    fun palette(theme: AppTheme, mode: DriveMode): Palette {
        val accent = accentFor(mode)
        return if (theme == AppTheme.NIGHT) {
            Palette(
                bg = Color.parseColor("#05080D"),
                panelBg = Color.parseColor("#0A1019"),
                cardBg = Color.parseColor("#101927"),
                cardBorder = Color.parseColor("#1F3047"),
                textPrimary = Color.parseColor("#F5F8FC"),
                textSecondary = Color.parseColor("#8CA0B8"),
                modeAccent = accent,
                alertRed = ALERT_RED,
                regenGreen = REGEN_GREEN,
                amber = AMBER
            )
        } else {
            Palette(
                bg = Color.parseColor("#E6ECF4"),
                panelBg = Color.parseColor("#F2F6FA"),
                cardBg = Color.parseColor("#FFFFFF"),
                cardBorder = Color.parseColor("#C8D4E3"),
                textPrimary = Color.parseColor("#0D1724"),
                textSecondary = Color.parseColor("#4F6278"),
                modeAccent = darkenIfNeeded(mode),
                alertRed = Color.parseColor("#D9162F"),
                regenGreen = Color.parseColor("#00994E"),
                amber = Color.parseColor("#C98300")
            )
        }
    }

    private fun darkenIfNeeded(mode: DriveMode): Int = when (mode) {
        DriveMode.ECO -> Color.parseColor("#009E50")
        DriveMode.NORMAL -> Color.parseColor("#0089B8")
        DriveMode.SPORT -> Color.parseColor("#D93018")
        DriveMode.ONE_PEDAL -> Color.parseColor("#7B35CC")
    }

    fun chargeColor(percent: Float?): Int = when {
        percent == null -> Color.parseColor("#546880")
        percent < 20f -> ALERT_RED
        percent < 40f -> AMBER
        else -> REGEN_GREEN
    }
}
