package com.example.quickplayer

import android.app.PendingIntent
import android.content.Intent
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.content.IntentCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Foreground service that owns the ExoPlayer instance. Keeping playback here
 * (instead of inside the Activity) is what allows audio/video to keep playing
 * once the screen locks and the Activity's onStop() runs.
 */
class PlaybackService : MediaSessionService() {

    companion object {
        // Same-process reference so the Activity and accessibility service can
        // toggle playback synchronously, with no controller/media-key round trip.
        private var instance: PlaybackService? = null

        fun togglePlayback() {
            instance?.togglePlayPause()
        }
    }

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        val player = ExoPlayer.Builder(this)
            // Remote seek (DPAD left/right or MEDIA_REWIND/FAST_FORWARD media keys)
            // jumps 5 seconds per press.
            .setSeekBackIncrementMs(5_000L)
            .setSeekForwardIncrementMs(5_000L)
            .build()
            .apply {
                // No network streaming here, only local/content files, so a plain
                // CPU wake lock is enough to keep decoding while the screen is off.
                setWakeMode(C.WAKE_MODE_LOCAL)
                // Default to looping the current media item. The user can still
                // change this from the repeat button in the player controls.
                repeatMode = Player.REPEAT_MODE_ONE
            }

        val sessionActivityIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            sessionActivityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(MediaButtonCallback())
            .build()
    }

    /**
     * Toggles play/pause on the service's own ExoPlayer. All toggle requests go
     * through here: Bluetooth/headset media buttons (below), screen taps, and
     * remote keys from the Activity/accessibility service, so they share one
     * source of truth.
     */
    private fun togglePlayPause() {
        val player = mediaSession?.player ?: return
        if (player.mediaItemCount == 0) return
        if (player.playWhenReady) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED || player.playbackState == Player.STATE_IDLE) {
                player.seekTo(0)
            }
            player.play()
        }
    }

    /**
     * Handles Bluetooth/headset media buttons directly.
     *
     * Media3's default handling delays KEYCODE_MEDIA_PLAY_PAUSE by the double-tap
     * timeout (and turns a second press in that window into "next track"). When the
     * player is paused the device can also suspend, freezing that delayed toggle so
     * a single press to resume appears to do nothing. Toggling immediately here
     * makes pause and resume both respond to one press.
     */
    private inner class MediaButtonCallback : MediaSession.Callback {
        @OptIn(UnstableApi::class)
        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean {
            val event = IntentCompat.getParcelableExtra(
                intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java
            ) ?: return super.onMediaButtonEvent(session, controllerInfo, intent)
            // Ignore key-up and long-press repeats so one press is one action.
            if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) {
                return true
            }
            val player = session.player
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_HEADSETHOOK -> {
                    togglePlayPause()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    if (!player.playWhenReady) togglePlayPause()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    if (player.playWhenReady) togglePlayPause()
                    return true
                }
            }
            return super.onMediaButtonEvent(session, controllerInfo, intent)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    // If the user swipes the app away from recents while nothing is actively
    // playing, stop the service instead of leaving an orphaned notification.
    override fun onTaskRemoved(rootIntent: Intent?) {
        val session = mediaSession ?: return
        if (!session.player.playWhenReady || session.player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        instance = null
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
