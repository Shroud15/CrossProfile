package com.shroud.crossprofile.capture

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.MainActivity
import com.shroud.crossprofile.R
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.model.TriggerSource
import com.shroud.crossprofile.core.util.ImageUtils
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.pipeline.PipelineController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android 14/15 compliant MediaProjection Foreground Service.
 * Captures ONE screenshot frame after the system permission dialog dismisses,
 * immediately tears down VirtualDisplay/ImageReader/MediaProjection, compresses to JPEG,
 * and hands the bytes off to the unified [IdentificationPipeline].
 */
class ScreenCaptureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val capturedOnce = AtomicBoolean(false)

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            SafeLogger.i(TAG, "MediaProjection session stopped / revoked by system")
            cleanupCaptureResources()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildCaptureNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val dataIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_DATA_INTENT, Intent::class.java)
        } else {
            intent?.getParcelableExtra(EXTRA_DATA_INTENT)
        }
        val triggerSource = intent?.getStringExtra(EXTRA_TRIGGER_SOURCE)
            ?.let { runCatching { TriggerSource.valueOf(it) }.getOrNull() }
            ?: TriggerSource.QUICK_SETTINGS_TILE
        val platformHint = intent?.getStringExtra(EXTRA_DETECTED_PLATFORM)
            ?.let { SocialPlatform.fromString(it) }

        if (resultCode != Activity.RESULT_OK || dataIntent == null) {
            PipelineController.reportError(
                title = "Screen capture permission missing",
                message = "No valid MediaProjection consent token was provided.",
                hint = "Tap the Quick Settings Tile or Floating Bubble and allow screen capture."
            )
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        capturedOnce.set(false)
        serviceScope.launch {
            // Brief wait lets the system consent dialog fully animate away so we capture the profile
            delay(550L)
            mainHandler.post {
                startOneShotCapture(resultCode, dataIntent, triggerSource, platformHint)
            }
        }

        return START_NOT_STICKY
    }

    private fun startOneShotCapture(
        resultCode: Int,
        dataIntent: Intent,
        triggerSource: TriggerSource,
        platformHint: SocialPlatform?
    ) {
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = manager.getMediaProjection(resultCode, dataIntent)
            if (projection == null) {
                PipelineController.reportError(
                    title = "Capture session failed",
                    message = "Android returned a null MediaProjection session (it may have expired).",
                    hint = "Tap CrossProfile again to grant a fresh capture session."
                )
                stopSelfCleanly()
                return
            }
            mediaProjection = projection
            projection.registerCallback(projectionCallback, mainHandler)

            val (width, height, density) = readCurrentDisplayMetrics()
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader

            reader.setOnImageAvailableListener({ ir ->
                if (!capturedOnce.compareAndSet(false, true)) return@setOnImageAvailableListener
                val image = runCatching { ir.acquireLatestImage() }.getOrNull()
                if (image == null) {
                    capturedOnce.set(false)
                    return@setOnImageAvailableListener
                }
                val jpegBytes = try {
                    ImageUtils.imageToCompressedJpeg(image, maxDimension = 960, quality = 68)
                } catch (e: Exception) {
                    SafeLogger.e(TAG, "Failed to encode captured frame", e)
                    null
                } finally {
                    image.close()
                    cleanupCaptureResources()
                }

                if (jpegBytes == null || jpegBytes.size < 1_000) {
                    PipelineController.reportError(
                        title = "Invalid screenshot",
                        message = "Captured screen frame was empty or corrupted.",
                        hint = "Ensure the profile screen is visible and retry."
                    )
                } else {
                    SafeLogger.i(TAG, "Captured screenshot (${jpegBytes.size / 1024} KB)")
                    val app = application as CrossProfileApp
                    app.pipeline.startWithScreenshot(
                        screenshotBytes = jpegBytes,
                        triggerSource = triggerSource,
                        platformHint = platformHint
                    )
                }
                stopSelfCleanly()
            }, mainHandler)

            virtualDisplay = projection.createVirtualDisplay(
                "CrossProfileCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler
            )

            // Safety timeout if no frame arrives
            mainHandler.postDelayed({
                if (capturedOnce.compareAndSet(false, true)) {
                    SafeLogger.w(TAG, "Timed out waiting for MediaProjection frame")
                    cleanupCaptureResources()
                    PipelineController.reportError(
                        title = "Screen capture timed out",
                        message = "Android did not deliver a display frame in time (screen may be protected or locked).",
                        hint = "Make sure the screen is unlocked and showing a Facebook or Instagram profile."
                    )
                    stopSelfCleanly()
                }
            }, 5_000L)
        } catch (e: SecurityException) {
            SafeLogger.e(TAG, "SecurityException starting MediaProjection", e)
            cleanupCaptureResources()
            PipelineController.reportError(
                title = "Screen capture permission revoked",
                message = "Android denied screen capture: ${e.message}",
                hint = "Grant screen capture permission again when prompted."
            )
            stopSelfCleanly()
        } catch (e: Exception) {
            SafeLogger.e(TAG, "Unexpected capture error", e)
            cleanupCaptureResources()
            PipelineController.reportError(
                title = "Screen capture error",
                message = e.message ?: "Unable to capture the current screen.",
                hint = "Retry from the Quick Settings Tile or Floating Bubble."
            )
            stopSelfCleanly()
        }
    }

    private fun readCurrentDisplayMetrics(): Triple<Int, Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            Triple(bounds.width().coerceAtLeast(360), bounds.height().coerceAtLeast(640), density)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            Triple(dm.widthPixels.coerceAtLeast(360), dm.heightPixels.coerceAtLeast(640), dm.densityDpi)
        }
    }

    private fun cleanupCaptureResources() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        }
        imageReader = null
        runCatching {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        }
        mediaProjection = null
    }

    private fun stopSelfCleanly() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildCaptureNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CrossProfileApp.CHANNEL_CAPTURE)
            .setSmallIcon(R.drawable.ic_qs_crossprofile)
            .setContentTitle("CrossProfile")
            .setContentText("Capturing profile screenshot…")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .build()
    }

    override fun onDestroy() {
        cleanupCaptureResources()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ScreenCaptureService"
        private const val NOTIFICATION_ID = 4101
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_DATA_INTENT = "extra_data_intent"
        const val EXTRA_TRIGGER_SOURCE = "extra_trigger_source"
        const val EXTRA_DETECTED_PLATFORM = "extra_detected_platform"
    }
}
