package com.solforge.wallet.security

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PersistableBundle
import android.view.Display
import android.view.WindowManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ScreenShieldState(
    val flagSecureEnabled: Boolean = true,
    val recentsPreviewBlocked: Boolean = true,
    val externalDisplayMirroring: Boolean = false,
    val isAppInBackground: Boolean = false,
    val screenshotAttemptCount: Int = 0,
    val lastAlertMessage: String? = null,
    val clipboardClearCountdownSec: Int = 0
) {
    val shouldMaskSecretsOverlay: Boolean
        get() = isAppInBackground || externalDisplayMirroring
}

/**
 * Multi-layer Android screenshot, screen-recording, recent-app snapshot,
 * external-mirroring, and sensitive-clipboard protection controller.
 */
class ScreenShieldManager(
    private val activity: Activity,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(ScreenShieldState())
    val state: StateFlow<ScreenShieldState> = _state.asStateFlow()

    private val displayManager =
        activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val clipboardManager =
        activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private var clipboardWipeJob: Job? = null
    private var screenCaptureCallback: Any? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = checkExternalDisplays()
        override fun onDisplayRemoved(displayId: Int) = checkExternalDisplays()
        override fun onDisplayChanged(displayId: Int) = checkExternalDisplays()
    }

    /**
     * Enables hardware-enforced FLAG_SECURE and disables recent-apps preview thumbnails.
     */
    fun enforceWindowProtection() {
        activity.window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.setRecentsScreenshotEnabled(false)
        }
        checkExternalDisplays()
        _state.update {
            it.copy(
                flagSecureEnabled = true,
                recentsPreviewBlocked = true
            )
        }
    }

    /**
     * Registers OS-level display mirroring monitor and API 34+ ScreenCaptureCallback.
     */
    fun startMonitoring(onSensitiveCaptureDetected: () -> Unit) {
        enforceWindowProtection()
        displayManager.registerDisplayListener(displayListener, null)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val cb = Activity.ScreenCaptureCallback {
                _state.update {
                    it.copy(
                        screenshotAttemptCount = it.screenshotAttemptCount + 1,
                        lastAlertMessage = "OS screen capture attempt blocked — secrets masked."
                    )
                }
                onSensitiveCaptureDetected()
            }
            screenCaptureCallback = cb
            activity.registerScreenCaptureCallback(activity.mainExecutor, cb)
        }
    }

    fun stopMonitoring() {
        displayManager.unregisterDisplayListener(displayListener)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val cb = screenCaptureCallback as? Activity.ScreenCaptureCallback
            if (cb != null) {
                runCatching { activity.unregisterScreenCaptureCallback(cb) }
            }
        }
    }

    fun onAppBackgrounded() {
        _state.update { it.copy(isAppInBackground = true) }
    }

    fun onAppForegrounded() {
        enforceWindowProtection()
        _state.update { it.copy(isAppInBackground = false) }
    }

    fun dismissAlert() {
        _state.update { it.copy(lastAlertMessage = null) }
    }

    private fun checkExternalDisplays() {
        val displays = displayManager.displays
        val hasMirrorOrVirtual = displays.any { display ->
            display.displayId != Display.DEFAULT_DISPLAY &&
                (display.flags and Display.FLAG_SECURE) == 0
        }
        _state.update {
            it.copy(
                externalDisplayMirroring = hasMirrorOrVirtual,
                lastAlertMessage = if (hasMirrorOrVirtual) {
                    "Unsecured external or virtual display detected — sensitive keys masked."
                } else {
                    it.lastAlertMessage
                }
            )
        }
    }

    /**
     * Copies text to clipboard. If [isSensitive] is true (seed phrase / private key),
     * flags ClipData with EXTRA_IS_SENSITIVE (API 33+) and auto-wipes after 45 seconds.
     */
    fun copyWithProtection(label: String, value: String, isSensitive: Boolean) {
        val clip = ClipData.newPlainText(label, value)
        if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboardManager.setPrimaryClip(clip)

        clipboardWipeJob?.cancel()
        if (!isSensitive) {
            _state.update { it.copy(clipboardClearCountdownSec = 0) }
            return
        }

        clipboardWipeJob = scope.launch {
            for (sec in 45 downTo 1) {
                _state.update { it.copy(clipboardClearCountdownSec = sec) }
                delay(1_000L)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                clipboardManager.clearPrimaryClip()
            } else {
                clipboardManager.setPrimaryClip(ClipData.newPlainText("", ""))
            }
            _state.update { it.copy(clipboardClearCountdownSec = 0) }
        }
    }
}
