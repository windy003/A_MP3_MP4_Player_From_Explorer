package com.example.quickplayer

import android.accessibilityservice.AccessibilityService
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Turns the Bluetooth remote's OK / play-pause keys into the same play/pause
 * toggle as tapping the center of the screen, while QuickPlayer is in the
 * foreground. Toggling happens directly in PlaybackService instead of
 * injecting a synthetic tap, which avoids Android's media-key routing and
 * its gesture-injection latency.
 *
 * Only intercepts keys when QuickPlayer is the foreground app; otherwise keys
 * pass through to the system untouched.
 */
class RemoteTapAccessibilityService : AccessibilityService() {

    private var foregroundPackage: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        foregroundPackage = rootInActiveWindow?.packageName?.toString()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.let { foregroundPackage = it.toString() }
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode !in TOGGLE_KEY_CODES) return false
        if (!isOwnAppForeground()) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            PlaybackService.togglePlayback()
        }
        // Consume both key-down and key-up so nothing else toggles a second time.
        return true
    }

    private fun isOwnAppForeground(): Boolean {
        val active = foregroundPackage ?: rootInActiveWindow?.packageName?.toString()
        return active == packageName
    }

    override fun onInterrupt() {}

    companion object {
        private val TOGGLE_KEY_CODES = setOf(
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK
        )
    }
}
