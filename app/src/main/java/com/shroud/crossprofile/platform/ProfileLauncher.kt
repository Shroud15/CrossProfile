package com.shroud.crossprofile.platform

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.core.util.UsernameValidator
import com.shroud.crossprofile.core.util.ValidatedProfileTarget

/**
 * Safely launches validated HTTPS social profile links across all supported platforms.
 * Prefers the installed native app (custom override or package list), then falls back to browser.
 */
object ProfileLauncher {

    private const val TAG = "ProfileLauncher"

    data class LaunchResult(
        val success: Boolean,
        val openedNativeApp: Boolean,
        val targetPackage: String?,
        val message: String
    )

    fun launch(
        context: Context,
        target: ValidatedProfileTarget,
        customPackageName: String? = null
    ): LaunchResult {
        if (!UsernameValidator.isSafeProfileUrl(target.canonicalUrl, target.platform)) {
            return LaunchResult(
                success = false,
                openedNativeApp = false,
                targetPackage = null,
                message = "Refused to open an unvalidated URL for ${target.platform.displayName}."
            )
        }

        val uri = Uri.parse(target.canonicalUrl)
        val pm = context.packageManager

        // 1. If the user configured a custom package name, try it FIRST directly (works on
        //    Android 11+ even when the custom package is not listed in <queries>).
        val customPkg = customPackageName?.trim().orEmpty()
        if (customPkg.isNotEmpty()) {
            val customIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(customPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                // Guard accidental Back presses for 1.5s while the target profile finishes opening
                BackButtonGuard.activate(1_500L)
                context.startActivity(customIntent)
                SafeLogger.i(TAG, "Opened ${target.canonicalUrl} in custom package $customPkg")
                return LaunchResult(
                    success = true,
                    openedNativeApp = true,
                    targetPackage = customPkg,
                    message = "Opened ${target.platform.displayName} profile in custom app ($customPkg)."
                )
            } catch (e: Exception) {
                BackButtonGuard.clear()
                SafeLogger.w(TAG, "Custom package launch failed for $customPkg: ${e.message}")
                // Fall through to default native packages & browser
            }
        }

        // 2. Prefer installed default native social app using standard HTTPS link intent
        for (pkg in target.platform.packageNames) {
            if (!isPackageInstalled(pm, pkg)) continue
            val nativeIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (nativeIntent.resolveActivity(pm) != null) {
                return try {
                    BackButtonGuard.activate(1_500L)
                    context.startActivity(nativeIntent)
                    SafeLogger.i(TAG, "Opened ${target.canonicalUrl} in native package $pkg")
                    LaunchResult(
                        success = true,
                        openedNativeApp = true,
                        targetPackage = pkg,
                        message = "Opened ${target.platform.displayName} profile in $pkg."
                    )
                } catch (e: Exception) {
                    BackButtonGuard.clear()
                    SafeLogger.w(TAG, "Native launch failed for $pkg: ${e.message}")
                    continue
                }
            }
        }

        // 3. Fallback: default browser / App Links handler
        val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            BackButtonGuard.activate(1_500L)
            context.startActivity(browserIntent)
            SafeLogger.i(TAG, "Opened ${target.canonicalUrl} in default browser fallback")
            LaunchResult(
                success = true,
                openedNativeApp = false,
                targetPackage = null,
                message = "${target.platform.displayName} app unavailable; opened profile in browser."
            )
        } catch (e: Exception) {
            BackButtonGuard.clear()
            SafeLogger.e(TAG, "Browser launch failed for ${target.canonicalUrl}", e)
            LaunchResult(
                success = false,
                openedNativeApp = false,
                targetPackage = null,
                message = "Could not open ${target.platform.displayName} or a web browser: ${e.message}"
            )
        }
    }

    fun isAnyAppInstalled(context: Context, platform: SocialPlatform): Boolean =
        platform.packageNames.any { isPackageInstalled(context.packageManager, it) }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return try {
            pm.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
