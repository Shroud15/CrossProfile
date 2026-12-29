package com.shroud.crossprofile.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.MainActivity
import com.shroud.crossprofile.core.model.TriggerSource
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.pipeline.PipelineController

/**
 * Transparent proxy Activity launched by the Quick Settings Tile or Floating Bubble.
 *
 * Satisfies Android 14/15 restrictions:
 * - TileService cannot start a `mediaProjection` foreground service from the background.
 * - MediaProjection consent must be requested through an ActivityResultLauncher each session.
 *
 * Captures the detected social platform BEFORE requesting consent so dialog focus changes
 * never lose whether the user came from Facebook or Instagram.
 */
class CaptureConsentActivity : ComponentActivity() {

    private var triggerSource: TriggerSource = TriggerSource.QUICK_SETTINGS_TILE
    private var detectedPlatformName: String? = null
    private var hasLaunchedPrompt = false

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_DATA_INTENT, result.data)
                putExtra(ScreenCaptureService.EXTRA_TRIGGER_SOURCE, triggerSource.name)
                putExtra(ScreenCaptureService.EXTRA_DETECTED_PLATFORM, detectedPlatformName)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        } else {
            SafeLogger.w(TAG, "User declined or cancelled MediaProjection screen capture consent")
            PipelineController.reportCaptureCancelledOrDenied()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        triggerSource = intent.getStringExtra(EXTRA_TRIGGER_SOURCE)
            ?.let { runCatching { TriggerSource.valueOf(it) }.getOrNull() }
            ?: TriggerSource.QUICK_SETTINGS_TILE

        // Capture source platform immediately while the underlying social app is still fresh
        val app = application as CrossProfileApp
        val detection = app.platformDetector.detectCurrentOrRecent()
        detectedPlatformName = detection.platform?.name
        SafeLogger.i(TAG, "Consent flow started from ${triggerSource.label}; detected=${detection.platform} (${detection.source})")

        if (!hasLaunchedPrompt) {
            hasLaunchedPrompt = true
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            try {
                projectionLauncher.launch(manager.createScreenCaptureIntent())
            } catch (e: Exception) {
                SafeLogger.e(TAG, "Unable to launch MediaProjection consent prompt", e)
                PipelineController.reportError(
                    title = "Screen capture unavailable",
                    message = "Android could not open the screen capture permission dialog: ${e.message}",
                    hint = "Open CrossProfile and retry, or test using a saved screenshot."
                )
                finish()
            }
        }
    }

    companion object {
        private const val TAG = "CaptureConsentActivity"
        const val EXTRA_TRIGGER_SOURCE = "extra_trigger_source"

        fun createIntent(context: Context, triggerSource: TriggerSource): Intent =
            Intent(context, CaptureConsentActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_TRIGGER_SOURCE, triggerSource.name)
            }
    }
}
