package com.example.quickplayer

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Foreground service that owns the ExoPlayer instance. Keeping playback here
 * (instead of inside the Activity) is what allows audio/video to keep playing
 * once the screen locks and the Activity's onStop() runs.
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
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
            .build()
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
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
