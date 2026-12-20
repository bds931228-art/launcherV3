package com.chery.eq7.launcher.util

import android.media.AudioManager
import android.media.ToneGenerator

/**
 * Cooldown-throttled alert tone player so vehicle warnings chime politely without spamming.
 */
class AlertAudioPlayer {
    enum class AlertKind { SPEED, PEDAL, TPMS }

    private var toneGen: ToneGenerator? = null
    private val lastPlayedMs = mutableMapOf<AlertKind, Long>()
    private val wasActive = mutableMapOf<AlertKind, Boolean>()
    private val cooldownMs = 15_000L

    private fun ensureTone(): ToneGenerator? {
        if (toneGen == null) {
            toneGen = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75) }.getOrNull()
        }
        return toneGen
    }

    fun updateState(kind: AlertKind, active: Boolean, enabled: Boolean) {
        val prev = wasActive[kind] ?: false
        wasActive[kind] = active
        if (!active || !enabled) return

        val now = System.currentTimeMillis()
        val last = lastPlayedMs[kind] ?: 0L
        val shouldPlay = (!prev) || (now - last >= cooldownMs)
        if (!shouldPlay) return

        lastPlayedMs[kind] = now
        val tg = ensureTone() ?: return
        val toneType = when (kind) {
            AlertKind.SPEED -> ToneGenerator.TONE_PROP_BEEP2
            AlertKind.PEDAL -> ToneGenerator.TONE_PROP_BEEP
            AlertKind.TPMS -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD
        }
        val duration = if (kind == AlertKind.TPMS) 260 else 160
        runCatching { tg.startTone(toneType, duration) }
    }

    fun release() {
        runCatching { toneGen?.release() }
        toneGen = null
    }
}
