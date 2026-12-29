package com.shroud.crossprofile.platform

import android.os.SystemClock

/**
 * Short-lived Back-button guard activated when CrossProfile automatically launches a
 * Facebook or Instagram profile from the background.
 *
 * Prevents an accidental Back press right as the target app opens from immediately closing
 * the newly opened profile. Automatically expires after [durationMs] (default 1.5 seconds).
 */
object BackButtonGuard {

    private const val DEFAULT_GUARD_MS = 1_500L

    @Volatile
    private var guardedUntilElapsedMs: Long = 0L

    fun activate(durationMs: Long = DEFAULT_GUARD_MS) {
        val safeDuration = durationMs.coerceIn(500L, 2_500L)
        guardedUntilElapsedMs = SystemClock.elapsedRealtime() + safeDuration
    }

    fun isActive(): Boolean = SystemClock.elapsedRealtime() < guardedUntilElapsedMs

    fun clear() {
        guardedUntilElapsedMs = 0L
    }
}
