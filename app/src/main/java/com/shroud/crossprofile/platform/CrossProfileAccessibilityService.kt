package com.shroud.crossprofile.platform

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.os.Build
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.ImageUtils
import com.shroud.crossprofile.core.util.SafeLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Lightweight AccessibilityService providing three capabilities without reading window text:
 * 1. Automatic foreground app detection (Facebook, FB Lite, Instagram, IG Lite, custom packages).
 * 2. Direct screenshot capture on Android 11+ (API 30+) via `takeScreenshot()` — zero
 *    MediaProjection screen-capture popup!
 * 3. Temporary 1.5s Back-button guard (`onKeyEvent`) right after launching a destination profile
 *    so an accidental Back press doesn't immediately close Facebook or Instagram.
 *
 * `canRetrieveWindowContent="false"` keeps user screen text private.
 */
class CrossProfileAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        _isConnected.value = true
        val app = application as? CrossProfileApp
        if (app != null) {
            scope.launch {
                app.preferences.preferencesFlow.collectLatest { prefs ->
                    customFacebookPkg = prefs.customFacebookPackage.trim()
                    customInstagramPkg = prefs.customInstagramPackage.trim()
                }
            }
        }
        SafeLogger.i(TAG, "AccessibilityService connected (detection + direct screenshot + back guard)")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (shouldIgnorePackage(pkg)) return

        _lastForegroundPackage.value = pkg
        val detected = resolvePlatform(pkg)
        if (detected != null) {
            _lastSocialPlatform.value = detected
            _lastSocialPackage.value = pkg
            _lastSocialSeenAtMs.value = System.currentTimeMillis()
            SafeLogger.d(TAG, "Detected foreground social app: $pkg -> ${detected.displayName}")
        }
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false
        if (event.keyCode == KeyEvent.KEYCODE_BACK && BackButtonGuard.isActive()) {
            SafeLogger.d(TAG, "Blocked accidental Back press during profile-open guard window")
            return true
        }
        return false
    }

    override fun onInterrupt() {
        // No continuous feedback to interrupt
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        _isConnected.value = false
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Captures the current display directly via Android 11+ `AccessibilityService.takeScreenshot`
     * without launching MediaProjection or showing a screen-capture consent dialog.
     */
    private suspend fun takeDirectScreenshotBytes(): Result<ByteArray> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return Result.failure(UnsupportedOperationException("Direct screenshot requires Android 11 (API 30) or higher."))
        }
        return suspendCancellableCoroutine { cont ->
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            scope.launch(Dispatchers.Default) {
                                val buffer = screenshot.hardwareBuffer
                                val colorSpace = screenshot.colorSpace ?: ColorSpace.get(ColorSpace.Named.SRGB)
                                var hwBitmap: Bitmap? = null
                                var swBitmap: Bitmap? = null
                                try {
                                    hwBitmap = Bitmap.wrapHardwareBuffer(buffer, colorSpace)
                                        ?: throw IllegalStateException("HardwareBuffer could not be wrapped into Bitmap.")
                                    swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                        ?: throw IllegalStateException("Could not copy screenshot bitmap.")
                                    val jpeg = ImageUtils.bitmapToCompressedJpeg(
                                        bitmap = swBitmap,
                                        maxDimension = 960,
                                        quality = 68
                                    )
                                    if (cont.isActive) cont.resume(Result.success(jpeg))
                                } catch (e: Exception) {
                                    SafeLogger.e(TAG, "Failed converting direct screenshot", e)
                                    if (cont.isActive) cont.resume(Result.failure(e))
                                } finally {
                                    swBitmap?.recycle()
                                    hwBitmap?.recycle()
                                    runCatching { buffer.close() }
                                }
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            val msg = when (errorCode) {
                                ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR -> "Internal screenshot error"
                                ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS -> "Accessibility screenshot access denied"
                                ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "Screenshot requested too quickly (wait ~1s)"
                                ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY -> "Invalid display"
                                ERROR_TAKE_SCREENSHOT_INVALID_WINDOW -> "Window cannot be captured (possibly protected)"
                                else -> "Screenshot failed (code $errorCode)"
                            }
                            SafeLogger.w(TAG, "Direct takeScreenshot failed: $msg")
                            if (cont.isActive) cont.resume(Result.failure(IllegalStateException(msg)))
                        }
                    }
                )
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(Result.failure(e))
            }
        }
    }

    companion object {
        private const val TAG = "PlatformA11y"

        @Volatile
        private var activeInstance: CrossProfileAccessibilityService? = null

        @Volatile
        var customFacebookPkg: String = ""

        @Volatile
        var customInstagramPkg: String = ""

        private val IGNORED_PACKAGES = setOf(
            "com.shroud.crossprofile",
            "com.android.systemui",
            "android",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
            "com.touchtype.swiftkey",
            "com.microsoft.swiftkey"
        )

        fun shouldIgnorePackage(pkg: String): Boolean {
            if (pkg in IGNORED_PACKAGES) return true
            val lower = pkg.lowercase()
            return lower.contains("inputmethod") ||
                lower.contains(".keyboard") ||
                lower.contains("honeyboard") ||
                lower.contains("gboard")
        }

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _lastForegroundPackage = MutableStateFlow<String?>(null)
        val lastForegroundPackage: StateFlow<String?> = _lastForegroundPackage.asStateFlow()

        private val _lastSocialPlatform = MutableStateFlow<SocialPlatform?>(null)
        val lastSocialPlatform: StateFlow<SocialPlatform?> = _lastSocialPlatform.asStateFlow()

        private val _lastSocialPackage = MutableStateFlow<String?>(null)
        val lastSocialPackage: StateFlow<String?> = _lastSocialPackage.asStateFlow()

        private val _lastSocialSeenAtMs = MutableStateFlow(0L)
        val lastSocialSeenAtMs: StateFlow<Long> = _lastSocialSeenAtMs.asStateFlow()

        fun canTakeDirectScreenshot(): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && activeInstance != null

        /**
         * Collapses the Android notification shade so the underlying app screen is visible
         * before taking a screenshot from the Quick Settings Tile.
         */
        fun dismissNotificationShade(): Boolean {
            val svc = activeInstance ?: return false
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { svc.performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) }
                    .getOrDefault(false)
            } else {
                runCatching { svc.performGlobalAction(GLOBAL_ACTION_BACK) }
                    .getOrDefault(false)
            }
        }

        suspend fun captureScreenshotDirect(): Result<ByteArray> {
            val svc = activeInstance
                ?: return Result.failure(
                    IllegalStateException("CrossProfile Accessibility Service is not enabled. Enable it in Settings for popup-free screenshots.")
                )
            return svc.takeDirectScreenshotBytes()
        }

        fun resolvePlatform(pkg: String?): SocialPlatform? {
            if (pkg.isNullOrBlank()) return null
            if (customFacebookPkg.isNotEmpty() && pkg == customFacebookPkg) return SocialPlatform.FACEBOOK
            if (customInstagramPkg.isNotEmpty() && pkg == customInstagramPkg) return SocialPlatform.INSTAGRAM
            return SocialPlatform.fromPackageName(pkg)
        }
    }
}
