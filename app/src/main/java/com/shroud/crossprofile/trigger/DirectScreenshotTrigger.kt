package com.shroud.crossprofile.trigger

import android.content.Context
import android.os.Build
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.capture.CaptureConsentActivity
import com.shroud.crossprofile.core.model.TriggerSource
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.pipeline.PipelineController
import com.shroud.crossprofile.pipeline.PipelineNotificationHelper
import com.shroud.crossprofile.platform.CrossProfileAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Unified direct-capture trigger shared by BOTH Quick Settings Tile and Floating Bubble.
 *
 * Uses Android 11+ `AccessibilityService.takeScreenshot()` DIRECTLY — NO MediaProjection
 * screen-capture consent dialog or recording session!
 * If the AccessibilityService is not yet enabled (or on Android 9-10), prompts the user
 * honestly via notification to enable CrossProfile Platform Detector in Accessibility Settings.
 */
object DirectScreenshotTrigger {

    private const val TAG = "DirectScreenshotTrigger"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun trigger(context: Context, triggerSource: TriggerSource) {
        if (PipelineController.state.value.isRunning) {
            SafeLogger.i(TAG, "Ignoring trigger while identification is already running")
            return
        }

        val app = context.applicationContext as CrossProfileApp
        // Capture detected source platform immediately while the underlying social app is visible
        val detection = app.platformDetector.detectCurrentOrRecent()
        val platformHint = detection.platform

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            SafeLogger.i(TAG, "Android < 11: falling back to MediaProjection consent flow")
            val started = runCatching {
                app.startActivity(CaptureConsentActivity.createIntent(app, triggerSource))
            }.isSuccess
            if (!started) {
                PipelineNotificationHelper.showStep(
                    context = app,
                    activeStepIndex = 0,
                    title = "Screen capture unavailable",
                    detail = "Could not open screen capture prompt on this Android version. Pick a screenshot from Home instead.",
                    badgeText = "Error",
                    ongoing = false,
                    failed = true
                )
            }
            return
        }

        if (!CrossProfileAccessibilityService.canTakeDirectScreenshot()) {
            val msg = "Enable CrossProfile Platform Detector in Accessibility Settings to capture screenshots directly without screen-capture popups."
            PipelineController.reportError(
                title = "Accessibility service needed",
                message = msg,
                hint = "Go to Settings → Accessibility → CrossProfile Platform Detector and turn it on."
            )
            PipelineNotificationHelper.showStep(
                context = app,
                activeStepIndex = 0,
                title = "Enable Accessibility for direct capture",
                detail = msg,
                badgeText = "Setup",
                ongoing = false,
                failed = true
            )
            return
        }

        // Dynamic multi-dot notification dot 0 active immediately!
        PipelineNotificationHelper.showStep(
            context = app,
            activeStepIndex = 0,
            title = "CrossProfile",
            detail = "Capturing screenshot directly…",
            ongoing = true
        )

        scope.launch {
            val result = CrossProfileAccessibilityService.captureScreenshotDirect()
            result.onSuccess { jpegBytes ->
                SafeLogger.i(TAG, "Direct screenshot captured (${jpegBytes.size / 1024} KB), platformHint=$platformHint")
                app.pipeline.startWithScreenshot(
                    screenshotBytes = jpegBytes,
                    triggerSource = triggerSource,
                    platformHint = platformHint
                )
            }.onFailure { err ->
                val msg = err.message ?: "Unable to capture screenshot directly."
                SafeLogger.e(TAG, "Direct screenshot failed: $msg")
                PipelineController.reportError(
                    title = "Direct screenshot failed",
                    message = msg,
                    hint = "Ensure the screen isn't protected (FLAG_SECURE) and wait ~1s between captures."
                )
                PipelineNotificationHelper.showStep(
                    context = app,
                    activeStepIndex = 0,
                    title = "Screenshot failed",
                    detail = msg,
                    badgeText = "Error",
                    ongoing = false,
                    failed = true
                )
            }
        }
    }
}
