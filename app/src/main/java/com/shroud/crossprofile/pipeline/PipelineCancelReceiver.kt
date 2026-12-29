package com.shroud.crossprofile.pipeline

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.core.util.SafeLogger

/**
 * Handles the Cancel (×) action button inside the dynamic multi-dot notification.
 */
class PipelineCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_CANCEL_PIPELINE) return
        SafeLogger.i(TAG, "Pipeline cancel requested from notification")
        val app = context.applicationContext as? CrossProfileApp
        app?.pipeline?.cancelActive()
        runCatching {
            NotificationManagerCompat.from(context).cancel(PipelineNotificationHelper.NOTIFICATION_ID)
        }
    }

    companion object {
        private const val TAG = "PipelineCancelReceiver"
        const val ACTION_CANCEL_PIPELINE = "com.shroud.crossprofile.ACTION_CANCEL_PIPELINE"
    }
}
