package com.example.quickplayer

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.quickplayer.databinding.ActivityMainBinding
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors

class MainActivity : AppCompatActivity() {

    companion object {
        private const val SEEK_STEP_MS = 5_000L
        private const val PROGRESS_UPDATE_INTERVAL_MS = 200L
    }

    private lateinit var binding: ActivityMainBinding

    private val progressHandler = Handler(Looper.getMainLooper())
    private val progressRunnable = object : Runnable {
        override fun run() {
            updateTopProgress()
            progressHandler.postDelayed(this, PROGRESS_UPDATE_INTERVAL_MS)
        }
    }

    // The controller talks to the ExoPlayer that lives in PlaybackService, so
    // playback keeps running (and stays controllable from the lock screen)
    // even after this Activity stops, e.g. when the screen locks.
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private var pendingUri: Uri? = null
    private var loadedUri: Uri? = null

    private val playerListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            Toast.makeText(
                this@MainActivity,
                "${getString(R.string.play_error)}: ${error.errorCodeName}",
                Toast.LENGTH_LONG
            ).show()
            showStatus(getString(R.string.play_error))
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            pendingUri?.let { playUri(it) }
        } else {
            showStatus(getString(R.string.permission_needed))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // Douyin-style: no control overlay, a tap on the video toggles
        // play/pause. The always-visible top progress bar shows position.
        binding.playerView.useController = false
        setupTapToToggle()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        loadedUri = null
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        initializeController()
        progressHandler.post(progressRunnable)
    }

    override fun onStop() {
        super.onStop()
        progressHandler.removeCallbacks(progressRunnable)
        // Only detaches this Activity's controller; PlaybackService and its
        // ExoPlayer keep running in the background so playback continues.
        releaseController()
    }

    // Bluetooth remote controls: left/right seeks backward/forward 5 seconds,
    // OK/play-pause toggles playback. Handled before the views so it works
    // regardless of which control (e.g. the settings button) has focus.
    private fun setupTapToToggle() {
        // Toggle on finger-down so the response is immediate instead of waiting
        // for the tap gesture to be recognized on finger-up.
        binding.playerView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                togglePlayPause()
            }
            true
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    seekBy(-SEEK_STEP_MS)
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    seekBy(SEEK_STEP_MS)
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_SELECT,
            KeyEvent.KEYCODE_BUTTON_START,
            60, 13, 28, 158, 352 -> {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    togglePlayPause()
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun togglePlayPause() {
        // Same-process direct call: PlaybackService owns the player and decides
        // from its authoritative state, so there's no controller round trip and
        // no stale playWhenReady.
        PlaybackService.togglePlayback()
    }

    private fun seekBy(deltaMs: Long) {
        val controller = mediaController ?: return
        var target = controller.currentPosition + deltaMs
        if (target < 0) target = 0
        val duration = controller.duration
        if (duration != C.TIME_UNSET && duration > 0 && target > duration) target = duration
        controller.seekTo(target)
    }

    private fun handleIntent(intent: Intent) {
        val uri = intent.data
        if (uri == null) {
            showStatus(getString(R.string.no_file))
            return
        }
        pendingUri = uri
        if (hasRequiredPermission(uri)) {
            playUri(uri)
        } else {
            requestPermissionFor(uri)
        }
    }

    private fun hasRequiredPermission(uri: Uri): Boolean {
        // content:// URIs from a file manager already carry a read grant.
        if (uri.scheme == "content") return true
        return requiredPermissions().all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestPermissionFor(uri: Uri) {
        permissionLauncher.launch(requiredPermissions())
    }

    private fun requiredPermissions(): Array<String> {
        val storage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Needed so the playback notification (and its lock-screen controls)
            // is actually visible to the user.
            storage + Manifest.permission.POST_NOTIFICATIONS
        } else {
            storage
        }
    }

    private fun initializeController() {
        if (controllerFuture != null) return
        val sessionToken = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener({
            val controller = future.get()
            mediaController = controller
            binding.playerView.player = controller
            controller.addListener(playerListener)
            pendingUri?.let { playUri(it) }
        }, MoreExecutors.directExecutor())
    }

    private fun releaseController() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController?.removeListener(playerListener)
        mediaController = null
        binding.playerView.player = null
    }

    private fun playUri(uri: Uri) {
        val controller = mediaController ?: return
        if (loadedUri == uri && controller.mediaItemCount > 0) return
        binding.statusText.visibility = View.GONE
        loadedUri = uri
        pendingUri = null
        controller.setMediaItem(MediaItem.fromUri(uri))
        controller.playWhenReady = true
        controller.prepare()
    }

    private fun updateTopProgress() {
        val controller = mediaController
        if (controller == null || controller.mediaItemCount == 0) {
            binding.topProgressTrack.visibility = View.GONE
            return
        }
        binding.topProgressTrack.visibility = View.VISIBLE
        val duration = controller.duration
        if (duration == C.TIME_UNSET || duration <= 0) {
            binding.topProgressFill.scaleX = 0f
            return
        }
        val position = controller.currentPosition.coerceIn(0L, duration)
        binding.topProgressFill.scaleX = position.toFloat() / duration
    }

    private fun showStatus(message: String) {
        binding.statusText.text = message
        binding.statusText.visibility = View.VISIBLE
    }
}
