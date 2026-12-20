package com.chery.eq7.launcher.media

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.view.KeyEvent
import com.chery.eq7.launcher.model.MediaTrackInfo

/**
 * Reads active MediaSession metadata & playback controls when NotificationListener access
 * is granted on Android 9; falls back gracefully to system media key dispatch otherwise.
 */
class MediaControlManager(private val context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val sessionManager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager

    fun currentTrack(): MediaTrackInfo {
        val enabled = MediaNotificationListener.isEnabled(context)
        if (!enabled) return MediaTrackInfo(listenerEnabled = false)

        return try {
            val sessions = sessionManager.getActiveSessions(MediaNotificationListener.componentName(context))
            if (sessions.isEmpty()) {
                return MediaTrackInfo(activeSessionCount = 0, listenerEnabled = true)
            }
            val controller = pickBestController(sessions)
            val meta = controller.metadata
            val pb = controller.playbackState
            val pkg = controller.packageName
            val appLabel = runCatching {
                val ai = context.packageManager.getApplicationInfo(pkg, 0)
                context.packageManager.getApplicationLabel(ai).toString()
            }.getOrDefault(pkg)

            MediaTrackInfo(
                title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
                album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM),
                appLabel = appLabel,
                packageName = pkg,
                isPlaying = pb?.state == PlaybackState.STATE_PLAYING,
                albumArt = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART),
                activeSessionCount = sessions.size,
                listenerEnabled = true
            )
        } catch (_: SecurityException) {
            MediaTrackInfo(listenerEnabled = false)
        } catch (_: Throwable) {
            MediaTrackInfo(listenerEnabled = true)
        }
    }

    fun playPause() {
        val ctrl = activeControllerOrNull()
        if (ctrl != null) {
            val playing = ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
            if (playing) ctrl.transportControls.pause() else ctrl.transportControls.play()
        } else {
            dispatchKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        }
    }

    fun next() {
        val ctrl = activeControllerOrNull()
        if (ctrl != null) ctrl.transportControls.skipToNext()
        else dispatchKey(KeyEvent.KEYCODE_MEDIA_NEXT)
    }

    fun previous() {
        val ctrl = activeControllerOrNull()
        if (ctrl != null) ctrl.transportControls.skipToPrevious()
        else dispatchKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    fun openListenerSettings() {
        runCatching {
            val i = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        }
    }

    private fun activeControllerOrNull(): MediaController? {
        if (!MediaNotificationListener.isEnabled(context)) return null
        return runCatching {
            val list = sessionManager.getActiveSessions(MediaNotificationListener.componentName(context))
            if (list.isEmpty()) null else pickBestController(list)
        }.getOrNull()
    }

    private fun pickBestController(list: List<MediaController>): MediaController {
        return list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.first()
    }

    private fun dispatchKey(code: Int) {
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}
