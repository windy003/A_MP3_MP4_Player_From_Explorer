package com.example.quickplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.quickplayer.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var player: ExoPlayer? = null
    private var pendingUri: Uri? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            pendingUri?.let { preparePlayback(it) }
        } else {
            showStatus(getString(R.string.permission_needed))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        releasePlayer()
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        if (player == null) {
            pendingUri?.let { preparePlayback(it) }
        }
    }

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }

    private fun handleIntent(intent: Intent) {
        val uri = intent.data
        if (uri == null) {
            showStatus(getString(R.string.no_file))
            return
        }
        pendingUri = uri
        if (hasRequiredPermission(uri)) {
            preparePlayback(uri)
        } else {
            requestPermissionFor(uri)
        }
    }

    private fun hasRequiredPermission(uri: Uri): Boolean {
        // content:// URIs from a file manager already carry a read grant.
        if (uri.scheme == "content") return true

        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return needed.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestPermissionFor(uri: Uri) {
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permissionLauncher.launch(needed)
    }

    private fun preparePlayback(uri: Uri) {
        binding.statusText.visibility = android.view.View.GONE
        val exoPlayer = ExoPlayer.Builder(this).build()
        player = exoPlayer
        binding.playerView.player = exoPlayer

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(
                    this@MainActivity,
                    "${getString(R.string.play_error)}: ${error.errorCodeName}",
                    Toast.LENGTH_LONG
                ).show()
                showStatus(getString(R.string.play_error))
            }
        })

        exoPlayer.setMediaItem(MediaItem.fromUri(uri))
        exoPlayer.playWhenReady = true
        exoPlayer.prepare()
    }

    private fun showStatus(message: String) {
        binding.statusText.text = message
        binding.statusText.visibility = android.view.View.VISIBLE
    }

    private fun releasePlayer() {
        player?.release()
        player = null
        binding.playerView.player = null
    }
}
