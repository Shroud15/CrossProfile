package com.shroud.crossprofile.platform

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.provider.Settings
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.SafeLogger

/**
 * Automatic source platform detector for:
 * - Facebook: com.facebook.katana, com.facebook.lite
 * - Instagram: com.instagram.android, com.instagram.lite
 *
 * Uses AccessibilityService first, then UsageStatsManager if permitted.
 * Never assumes unrestricted foreground access; returns null if detection is unreliable
 * so the pipeline can ask the user to confirm the platform rather than guessing blindly.
 */
class SocialPlatformDetector(private val context: Context) {

    data class DetectionResult(
        val platform: SocialPlatform?,
        val packageName: String?,
        val source: String
    )

    fun detectCurrentOrRecent(maxAgeMs: Long = 120_000L): DetectionResult {
        val now = System.currentTimeMillis()

        // Strategy 1: AccessibilityService active window tracking
        if (CrossProfileAccessibilityService.isConnected.value) {
            val currentPkg = CrossProfileAccessibilityService.lastForegroundPackage.value
            if (!currentPkg.isNullOrBlank()) {
                val currentPlatform = CrossProfileAccessibilityService.resolvePlatform(currentPkg)
                // Return strictly what is currently in front! If the user is in another app
                // (e.g. Chrome, Gallery, YouTube), do NOT fall back to a stale FB/IG app.
                return if (currentPlatform != null) {
                    DetectionResult(currentPlatform, currentPkg, "AccessibilityService (active)")
                } else {
                    DetectionResult(null, currentPkg, "Other app ($currentPkg)")
                }
            }
            val recentPlatform = CrossProfileAccessibilityService.lastSocialPlatform.value
            val recentPkg = CrossProfileAccessibilityService.lastSocialPackage.value
            val recentAge = now - CrossProfileAccessibilityService.lastSocialSeenAtMs.value
            if (recentPlatform != null && recentAge in 0..maxAgeMs) {
                return DetectionResult(recentPlatform, recentPkg, "AccessibilityService (recent)")
            }
        }

        // Strategy 2: UsageStatsManager fallback (requires user-granted Usage Access)
        if (hasUsageStatsPermission(context)) {
            val latestPkg = queryRecentUsagePackage(maxAgeMs)
            if (latestPkg != null) {
                val platform = CrossProfileAccessibilityService.resolvePlatform(latestPkg)
                return if (platform != null) {
                    DetectionResult(platform, latestPkg, "UsageStatsManager")
                } else {
                    DetectionResult(null, latestPkg, "UsageStatsManager (other: $latestPkg)")
                }
            }
        }

        return DetectionResult(null, null, "Unavailable")
    }

    private fun queryRecentUsagePackage(maxAgeMs: Long): String? {
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return null
            val end = System.currentTimeMillis()
            val start = end - maxAgeMs.coerceAtLeast(30_000L)
            val events = usm.queryEvents(start, end)
            val event = UsageEvents.Event()
            var latestPkg: String? = null
            var latestTs = 0L

            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                ) {
                    val pkg = event.packageName ?: continue
                    if (CrossProfileAccessibilityService.shouldIgnorePackage(pkg)) continue
                    if (event.timeStamp >= latestTs) {
                        latestPkg = pkg
                        latestTs = event.timeStamp
                    }
                }
            }
            latestPkg
        } catch (e: Exception) {
            SafeLogger.w(TAG, "UsageStats query failed: ${e.message}")
            null
        }
    }

    companion object {
        private const val TAG = "SocialPlatformDetector"

        fun isAccessibilityServiceEnabled(context: Context): Boolean {
            if (CrossProfileAccessibilityService.isConnected.value) return true
            val expected = ComponentName(context, CrossProfileAccessibilityService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
        }

        fun hasUsageStatsPermission(context: Context): Boolean {
            return try {
                val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
                val mode = appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
                if (mode == AppOpsManager.MODE_DEFAULT) {
                    context.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) ==
                        PackageManager.PERMISSION_GRANTED
                } else {
                    mode == AppOpsManager.MODE_ALLOWED
                }
            } catch (_: Exception) {
                false
            }
        }
    }
}
